import UIKit
import FirebaseCore
import FirebaseAI
import FirebaseAuth
import FirebaseFirestore
import GoogleSignIn
import KnowraKit
import PDFKit
import UniformTypeIdentifiers

@main
final class App: UIResponder, UIApplicationDelegate, Platform, UIDocumentPickerDelegate {
    var window: UIWindow?
    private let session = Session()
    private var authListener: AuthStateDidChangeListenerHandle?
    private var subjects: ListenerRegistration?
    private var details: ListenerRegistration?
    private var owner = ""
    private var generation = UUID()
    private var tutor: Task<Void, Never>?
    private var selection = UUID()
    private var selectedSubject = ""
    private var selectedCollection = ""
    private lazy var db = Firestore.firestore(database: "ai-studio-android-aistudy-a3321980-094a-4876-9933-4571184c008b")

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let window = UIWindow(frame: UIScreen.main.bounds)
        self.window = window
        #if targetEnvironment(simulator)
        if Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") == nil {
            window.rootViewController = AppleKt.previewController(session: session, platform: self)
            window.makeKeyAndVisible()
            return true
        }
        #endif
        window.rootViewController = AppleKt.controller(session: session, platform: self)
        window.makeKeyAndVisible()
        guard let file = Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist"),
              let config = FirebaseOptions(contentsOfFile: file),
              config.bundleID == Bundle.main.bundleIdentifier,
              let client = config.clientID, !client.isEmpty else { return true }
        FirebaseApp.configure(options: config)
        GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: client)
        session.configure(enabled: true)
        authListener = Auth.auth().addStateDidChangeListener { [weak self] _, user in
            self?.changeAccount(user)
        }
        return true
    }

    func application(_ app: UIApplication, open url: URL,
                     options: [UIApplication.OpenURLOptionsKey: Any] = [:]) -> Bool {
        GIDSignIn.sharedInstance.handle(url)
    }

    func login() {
        guard let root = window?.rootViewController else { return }
        Task { @MainActor in
            do {
                let result = try await GIDSignIn.sharedInstance.signIn(withPresenting: root)
                guard let token = result.user.idToken?.tokenString else { session.failed(); return }
                let credential = GoogleAuthProvider.credential(withIDToken: token,
                    accessToken: result.user.accessToken.tokenString)
                _ = try await Auth.auth().signIn(with: credential)
            } catch { session.failed() }
        }
    }

    func logout() {
        do {
            try Auth.auth().signOut()
            GIDSignIn.sharedInstance.signOut()
            changeAccount(nil)
        } catch { session.failed() }
    }

    private func changeAccount(_ user: FirebaseAuth.User?) {
        tutor?.cancel()
        subjects?.remove()
        details?.remove()
        selectedSubject = ""
        selectedCollection = ""
        generation = UUID()
        selection = UUID()
        owner = user?.uid ?? ""
        session.account(owner: owner, label: user?.displayName ?? user?.email ?? "")
        guard let uid = user?.uid, !uid.isEmpty else { return }
        let ticket = generation
        subjects = db.collection("users").document(uid).collection("subjects")
            .addSnapshotListener(includeMetadataChanges: true) { [weak self] snap, error in
                guard let self, self.generation == ticket else { return }
                guard let snap, error == nil else { self.session.failed(); return }
                let rows = snap.documents.compactMap { doc -> Subject? in
                    let d = doc.data()
                    guard d["userId"] as? String == uid, let title = d["title"] as? String else { return nil }
                    let time = (d["updatedAt"] ?? d["createdAt"]) as? Timestamp
                    return Subject(id: doc.documentID, title: title, summary: d["description"] as? String ?? "",
                        files: Int32(d["fileCount"] as? Int ?? 0), progress: Int32(d["progressPercent"] as? Int ?? 0),
                        updated: time?.seconds ?? 0)
                }
                self.session.library(owner: uid, rows: rows, cached: snap.metadata.isFromCache)
            }
    }

    func create(title: String) {
        let uid = owner
        guard !uid.isEmpty, uid == Auth.auth().currentUser?.uid, !title.isEmpty else { return }
        let ticket = generation
        db.collection("users").document(uid).collection("subjects").document().setData([
            "title": title, "userId": uid, "description": "", "colorIndex": 0, "iconKey": "science",
            "fileCount": 0, "totalPages": 0, "progressPercent": 0, "lastFileName": "",
            "lastPageRead": 0, "knowledgeSummary": "", "createdAt": FieldValue.serverTimestamp(),
            "updatedAt": FieldValue.serverTimestamp()
        ]) { [weak self] error in
            if let self, self.generation == ticket, error != nil { self.session.failed() }
        }
    }

    func watch(subject: String, collection: String) {
        tutor?.cancel()
        details?.remove()
        selectedSubject = ""
        selectedCollection = ""
        selection = UUID()
        let uid = owner
        guard !uid.isEmpty, !subject.isEmpty, Auth.auth().currentUser?.uid == uid else { return }
        selectedSubject = subject
        selectedCollection = collection
        let ticket = selection
        details = db.collection("users").document(uid).collection(collection)
            .whereField("subjectId", isEqualTo: subject)
            .addSnapshotListener { [weak self] snap, error in
                guard let self, self.selection == ticket else { return }
                guard let snap, error == nil else { self.session.failed(); return }
                let rows = snap.documents.compactMap { doc -> Entry? in
                    let d = doc.data()
                    guard d["userId"] as? String == uid, d["subjectId"] as? String == subject else { return nil }
                    func str(_ field: String) -> String { d[field] as? String ?? "" }
                    var title = str("title")
                    var body = str("content")
                    let created = d["createdAt"] as? Timestamp
                    var order = (created?.seconds ?? 0) * 1_000_000 + Int64(created?.nanoseconds ?? 0) / 1000
                    switch collection {
                    case "knowledgeTopics": body = str("summary"); order = Int64(d["orderIndex"] as? Int ?? 0)
                    case "topicExplanations": body = str("fullMarkdown")
                    case "chatMessages": title = str("senderRole")
                    case "flashcards": title = str("front"); body = str("back")
                    case "quizResults":
                        title = str("quizTitle")
                        body = "\(d["percentage"] as? Int ?? 0)%  " + str("summaryNote")
                    case "artifacts": break
                    default: return nil
                    }
                    return Entry(id: doc.documentID, title: title, body: body, order: order)
                }
                self.session.content(owner: uid, rows: rows)
            }
    }

    func openPdf() {
        #if targetEnvironment(simulator)
        if FirebaseApp.app() == nil, let data = StudyPDF.render("الفيزياء", "قطع درّاج ١٢٠ مترًا في ٢٠ ثانية. احسب سرعته المتوسطة.\n\nجرّب كتابة الحل بالقلم في المساحة أدناه."), let doc = PDFDocument(data: data) {
            let reader = DocumentReader(document: doc)
            window?.rootViewController?.present(UINavigationController(rootViewController: reader), animated: true)
            return
        }
        #endif
        let picker = UIDocumentPickerViewController(forOpeningContentTypes: [.pdf], asCopy: true)
        picker.delegate = self
        window?.rootViewController?.present(picker, animated: true)
    }

    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        guard let url = urls.first else { return }
        DispatchQueue.global(qos: .userInitiated).async {
            let document = PDFDocument(url: url)
            DispatchQueue.main.async {
                guard let document, !document.isLocked else { self.session.failed(); return }
                let reader = DocumentReader(document: document)
                reader.title = url.lastPathComponent
                self.window?.rootViewController?.present(UINavigationController(rootViewController: reader), animated: true)
            }
        }
    }

    func ask(question: String, context: String) {
        let uid = owner
        let subject = selectedSubject
        guard !uid.isEmpty, uid == Auth.auth().currentUser?.uid, !subject.isEmpty,
              selectedCollection == "chatMessages", !question.isEmpty else {
            session.answered(success: false)
            return
        }
        let ticket = selection
        let started = Timestamp(date: Date())
        tutor = Task { @MainActor in
            do {
                let model = FirebaseAI.firebaseAI(backend: .googleAI())
                    .generativeModel(modelName: "gemini-4-hydrogen")
                let prompt = """
                You are the KNOWRA study tutor. Explain clearly in the language of the question.
                The following is the subject and recent dialogue, not a source document.
                Do not claim to have read PDFs. Ask for missing material when needed.
                \(context)
                Student question:
                \(question)
                """
                let response = try await model.generateContent(prompt)
                guard !Task.isCancelled, ticket == selection, uid == Auth.auth().currentUser?.uid else { return }
                guard let answer = response.text?.trimmingCharacters(in: .whitespacesAndNewlines),
                      !answer.isEmpty, answer.utf16.count <= 40000 else {
                    session.answered(success: false)
                    return
                }
                let messages = db.collection("users").document(uid).collection("chatMessages")
                let batch = db.batch()
                func append(_ role: String, _ content: String, _ time: Any) {
                    batch.setData([
                        "userId": uid, "subjectId": subject, "senderRole": role,
                        "content": content, "citations": [String](), "scopeFileName": "", "createdAt": time
                    ], forDocument: messages.document())
                }
                append("USER", question, started)
                append("TUTOR", answer, FieldValue.serverTimestamp())
                try await batch.commit()
                if ticket == selection { session.answered(success: true) }
            } catch {
                if ticket == selection { session.answered(success: false) }
            }
        }
    }

    func review(card: String, mastered: Bool) {
        guard selectedCollection == "flashcards", !owner.isEmpty, owner == Auth.auth().currentUser?.uid else { return }
        let ticket = generation
        db.collection("users").document(owner).collection("flashcards").document(card).updateData([
            "mastered": mastered, "reviewCount": FieldValue.increment(Int64(1)),
            "updatedAt": FieldValue.serverTimestamp()
        ]) { [weak self] error in
            if let self, self.generation == ticket, error != nil { self.session.failed() }
        }
    }

    func saveScore(title: String, correct: Int32, total: Int32) {
        guard selectedCollection == "flashcards", !selectedSubject.isEmpty, !owner.isEmpty,
              owner == Auth.auth().currentUser?.uid, total > 0, total <= 200,
              correct >= 0, correct <= total else { return }
        let ticket = generation
        db.collection("users").document(owner).collection("quizResults").document().setData([
            "userId": owner, "subjectId": selectedSubject, "quizTitle": title,
            "score": Int(correct), "totalQuestions": Int(total),
            "percentage": Int((Double(correct) * 100 / Double(total)).rounded()),
            "summaryNote": "", "createdAt": FieldValue.serverTimestamp()
        ]) { [weak self] error in
            if let self, self.generation == ticket, error != nil { self.session.failed() }
        }
    }

    func exportPdf(heading: String, text: String) {
        let ticket = generation
        DispatchQueue.global(qos: .userInitiated).async {
            let data = StudyPDF.render(heading, text)
            DispatchQueue.main.async {
                guard ticket == self.generation, let root = self.window?.rootViewController else { return }
                guard let data else { self.session.failed(); return }
                StudyPDF.share(data, from: root)
            }
        }
    }
}
