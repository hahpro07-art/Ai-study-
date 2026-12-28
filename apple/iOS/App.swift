import UIKit
import FirebaseCore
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
    private var selection = UUID()
    private lazy var db = Firestore.firestore(database: "ai-studio-android-aistudy-a3321980-094a-4876-9933-4571184c008b")

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let window = UIWindow(frame: UIScreen.main.bounds)
        self.window = window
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
        subjects?.remove()
        details?.remove()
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
        details?.remove()
        selection = UUID()
        let uid = owner
        guard !uid.isEmpty, !subject.isEmpty, Auth.auth().currentUser?.uid == uid else { return }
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
                    var order = (d["createdAt"] as? Timestamp)?.seconds ?? 0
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
                let reader = UIViewController()
                let pdf = PDFView()
                reader.view = pdf
                pdf.document = document
                pdf.autoScales = true
                reader.title = url.lastPathComponent
                reader.navigationItem.rightBarButtonItem = UIBarButtonItem(systemItem: .done,
                    primaryAction: UIAction { [weak reader] _ in reader?.dismiss(animated: true) })
                self.window?.rootViewController?.present(UINavigationController(rootViewController: reader), animated: true)
            }
        }
    }
}
