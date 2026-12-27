import SwiftUI
import UniformTypeIdentifiers

struct StudyPreferences: Codable, Equatable {
    let language: String
    let memory: String
    let night: Bool
}

struct LibraryBackup {
    let store: LibraryStore
    private let fm = FileManager.default
    private var directory: URL { store.root.deletingLastPathComponent().appendingPathComponent("KnowraBackups") }

    func list() throws -> [URL] {
        try fm.createDirectory(at: directory, withIntermediateDirectories: true)
        return try fm.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil, options: .skipsHiddenFiles)
            .filter { $0.lastPathComponent.hasPrefix("KNOWRA-") }
            .sorted { $0.lastPathComponent > $1.lastPathComponent }
    }

    private func regular(_ url: URL) throws -> URL {
        let values = try url.resourceValues(forKeys: [.isRegularFileKey, .isSymbolicLinkKey])
        guard values.isRegularFile == true, values.isSymbolicLink != true else { throw LibraryError.corrupt }
        return url
    }

    private func copy(_ source: LibraryStore, to target: LibraryStore, terms: [Semester]) throws {
        var ids = Set<UUID>()
        for term in terms {
            guard ids.insert(term.id).inserted else { throw LibraryError.corrupt }
            for course in term.subjects {
                guard ids.insert(course.id).inserted else { throw LibraryError.corrupt }
                for file in course.files {
                    guard ids.insert(file.id).inserted, !file.name.contains("/"),
                          LibraryStore.allowed.contains((file.name as NSString).pathExtension.lowercased())
                    else { throw LibraryError.corrupt }
                    let original = try regular(source.url(for: file))
                    try fm.copyItem(at: original, to: target.url(for: file))
                    let deck = ReviewDeck(document: original)
                    if fm.fileExists(atPath: deck.url.path) {
                        _ = try regular(deck.url)
                        try ReviewDeck(document: target.url(for: file)).save(deck.load())
                    }
                }
            }
        }
        try target.save(terms)
    }

    func create(_ preferences: StudyPreferences) throws -> URL {
        _ = try list()
        let stage = directory.appendingPathComponent("." + UUID().uuidString)
        try fm.createDirectory(at: stage, withIntermediateDirectories: false)
        defer { try? fm.removeItem(at: stage) }
        let terms = try store.load()
        try copy(store, to: LibraryStore(root: stage), terms: terms)
        try JSONEncoder().encode(preferences).write(to: stage.appendingPathComponent("settings.json"), options: .atomic)
        let name = "KNOWRA-" + String(Int64(Date().timeIntervalSince1970 * 1000000))
        let output = directory.appendingPathComponent(name)
        try fm.moveItem(at: stage, to: output)
        for old in try list().dropFirst(3) { try fm.removeItem(at: old) }
        return output
    }

    func restore(_ source: URL, current: StudyPreferences) throws -> ([Semester], StudyPreferences) {
        let access = source.startAccessingSecurityScopedResource()
        defer { if access { source.stopAccessingSecurityScopedResource() } }
        let stage = store.root.deletingLastPathComponent().appendingPathComponent("." + UUID().uuidString)
        try fm.createDirectory(at: stage, withIntermediateDirectories: false)
        defer { try? fm.removeItem(at: stage) }
        let index = try regular(source.appendingPathComponent("library.json"))
        let settings = try regular(source.appendingPathComponent("settings.json"))
        let terms = try JSONDecoder().decode([Semester].self, from: Data(contentsOf: index))
        let preferences = try JSONDecoder().decode(StudyPreferences.self, from: Data(contentsOf: settings))
        guard ["Arabic", "English", "Arabic and English"].contains(preferences.language) else { throw LibraryError.corrupt }
        try copy(LibraryStore(root: source), to: LibraryStore(root: stage), terms: terms)
        // Stage before rotating snapshots, so restoring the oldest one also works.
        _ = try create(current)
        _ = try fm.replaceItemAt(store.root, withItemAt: stage)
        return (terms, preferences)
    }
}

private struct ExportFolder: UIViewControllerRepresentable {
    let url: URL
    func makeUIViewController(context: Context) -> UIDocumentPickerViewController {
        UIDocumentPickerViewController(forExporting: [url], asCopy: true)
    }
    func updateUIViewController(_ uiViewController: UIDocumentPickerViewController, context: Context) {}
}

struct BackupView: View {
    let backup: LibraryBackup
    let restored: ([Semester]) -> Void
    @AppStorage("studyLanguage") private var language = "Arabic"
    @AppStorage("studyMemory") private var memory = ""
    @AppStorage("nightPDF") private var night = false
    @State private var items: [URL] = []
    @State private var busy = false
    @State private var issue = ""
    @State private var source: URL?
    @State private var removing: URL?
    @State private var exporting: URL?
    @State private var importing = false
    @State private var showingExport = false
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button("إنشاء نسخة محلية") { run(nil) }
                    Button("استعادة مجلد من الملفات") { importing = true }
                } footer: {
                    Text("نحتفظ بآخر ٣ نسخ محلية. تشمل الملفات والإعدادات وذاكرة المعلّم دون مفتاح Gemini. احفظ نسخة في مكان خاص خارج التطبيق قبل حذفه.")
                }
                if busy { ProgressView() }
                if !issue.isEmpty { Text(issue).foregroundStyle(.red) }
                ForEach(items, id: \.self) { url in
                    let time = (Double(url.lastPathComponent.dropFirst(7)) ?? 0) / 1000000
                    HStack {
                        Text(Date(timeIntervalSince1970: time).formatted())
                        Spacer()
                        Menu {
                            Button("حفظ في الملفات") { exporting = url; showingExport = true }
                            Button("استعادة") { source = url }
                            Button("حذف", role: .destructive) { removing = url }
                        } label: { Label("إدارة", systemImage: "ellipsis.circle").labelStyle(.iconOnly) }
                    }
                }
            }.disabled(busy)
            .navigationTitle("النسخ الاحتياطية")
            .toolbar { Button("تم") { dismiss() }.disabled(busy) }
            .sheet(isPresented: $showingExport) { if let exporting { ExportFolder(url: exporting) } }
            .fileImporter(isPresented: $importing, allowedContentTypes: [.folder]) { result in
                do { source = try result.get() } catch { issue = error.localizedDescription }
            }
            .alert("استبدال المكتبة والإعدادات؟", isPresented: pending($source), presenting: source) { url in
                Button("استعادة", role: .destructive) { run(url) }
                Button("إلغاء", role: .cancel) {}
            } message: { _ in Text("سنحفظ النسخة الحالية أولًا. قد تُحذف أقدم نسخة محلية.") }
            .alert("حذف هذه النسخة؟", isPresented: pending($removing), presenting: removing) { url in
                Button("حذف", role: .destructive) {
                    do { try FileManager.default.removeItem(at: url); items = try backup.list() }
                    catch { issue = error.localizedDescription }
                }
                Button("إلغاء", role: .cancel) {}
            }
        }.interactiveDismissDisabled(busy)
        .task { do { items = try backup.list() } catch { issue = error.localizedDescription } }
    }

    private func pending(_ target: Binding<URL?>) -> Binding<Bool> {
        Binding(get: { target.wrappedValue != nil }, set: { if !$0 { target.wrappedValue = nil } })
    }

    private func run(_ url: URL?) {
        busy = true
        issue = ""
        let prefs = StudyPreferences(language: language, memory: memory, night: night)
        let disk = backup
        Task { @MainActor in
            defer { busy = false }
            do {
                if let url {
                    let (terms, saved) = try await Task.detached { try disk.restore(url, current: prefs) }.value
                    language = saved.language
                    memory = saved.memory
                    night = saved.night
                    restored(terms)
                } else {
                    _ = try await Task.detached { try disk.create(prefs) }.value
                }
                items = try disk.list()
            } catch { issue = error.localizedDescription }
        }
    }
}
