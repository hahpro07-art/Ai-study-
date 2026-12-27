import SwiftUI
import QuickLook

struct LibraryView: View {
    private let store = LibraryStore(root: URL.documentsDirectory.appendingPathComponent("Knowra", isDirectory: true))
    @State private var terms: [Semester] = []
    @State private var selected: UUID?
    @State private var settings = false
    @State private var backups = false
    @State private var solver = false
    @State private var adding = false
    @State private var parent: UUID?
    @State private var name = ""
    @State private var importing = false
    @State private var importDestination: UUID?
    @State private var busy = false
    @State private var ready = false
    @State private var issue: String?
    @State private var query = ""
    @State private var preview: URL?
    @State private var reading: StudyFile?
    @State private var columns = NavigationSplitViewVisibility.all

    var subject: Subject? { terms.flatMap(\.subjects).first { $0.id == selected } }

    var body: some View {
        NavigationSplitView(columnVisibility: $columns) {
            List(selection: $selected) {
                ForEach(terms) { term in
                    Section {
                        ForEach(term.subjects) { course in
                            NavigationLink(value: course.id) {
                                Label(course.name, systemImage: "books.vertical")
                                    .badge(course.files.count)
                            }
                        }
                        Button { startAdd(term.id) } label: { Label("مادة جديدة", systemImage: "plus") }
                    } header: { Label(term.name, systemImage: "folder") }
                }
            }
            .overlay {
                if terms.isEmpty && ready {
                    ContentUnavailableView {
                        Label("مكتبتك الدراسية", systemImage: "books.vertical")
                    } description: { EmptyView() } actions: { Button("إنشاء مجلد للفصل") { startAdd(nil) }.buttonStyle(.borderedProminent) }
                }
            }
            .navigationTitle("KNOWRA")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { backups = true } label: { Label("النسخ الاحتياطية", systemImage: "externaldrive") }.disabled(busy)
                    Button { settings = true } label: { Label("الإعدادات", systemImage: "gearshape") }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button { solver = true } label: { Label("حل المسائل", systemImage: "function") }
                    Button { startAdd(nil) } label: { Label("مجلد جديد", systemImage: "folder.badge.plus") }
                }
            }
            .disabled(!ready)
        } detail: {
            if let course = subject {
                List(course.files.filter { query.isEmpty || $0.name.localizedCaseInsensitiveContains(query) }) { file in
                    Button {
                        if file.filename.hasSuffix(".pdf") { reading = file }
                        else { preview = store.url(for: file) }
                    } label: {
                        Label(file.name, systemImage: file.filename.hasSuffix(".pdf") ? "doc.richtext" : "doc")
                            .foregroundStyle(.primary)
                    }
                }
                .overlay {
                    if busy { ProgressView() }
                    else if course.files.isEmpty {
                        ContentUnavailableView {
                            Label("لا توجد ملفات", systemImage: "doc")
                        } description: { EmptyView() } actions: { Button("استيراد ملف") { pick(course.id) }.buttonStyle(.borderedProminent) }
                    }
                }
                .searchable(text: $query, prompt: "بحث في الملفات")
                .navigationTitle(course.name)
                .toolbar { Button { pick(course.id) } label: { Label("استيراد", systemImage: "square.and.arrow.down") }.disabled(busy) }
            } else {
                ContentUnavailableView("اختر مادة", systemImage: "books.vertical")
            }
        }
        .sheet(isPresented: $settings) { KeySettings() }
        .sheet(isPresented: $solver) { Tutor() }
        .sheet(isPresented: $backups) {
            BackupView(backup: LibraryBackup(store: store)) { restored in
                selected = nil
                terms = restored
            }
        }
        .quickLookPreview($preview)
        .fullScreenCover(item: $reading) { file in PDFReader(url: store.url(for: file), title: file.name) }
        .task {
            guard !ready else { return }
            do { terms = try store.load(); ready = true } catch { issue = LibraryError.corrupt.localizedDescription }
        }
        .onChange(of: selected) { _,_ in query = "" }
        .alert(parent == nil ? "مجلد جديد" : "مادة جديدة", isPresented: $adding) {
            TextField("الاسم", text: $name)
            Button("إضافة", action: add)
            Button("إلغاء", role: .cancel) {}
        }
        .alert("تعذر إكمال العملية", isPresented: Binding(get: { issue != nil }, set: { if !$0 { issue = nil } })) {
            Button("حسنًا") { issue = nil }
        } message: { Text(issue ?? "") }
        .fileImporter(isPresented: $importing, allowedContentTypes: LibraryStore.types, allowsMultipleSelection: true) { result in
            guard let destination = importDestination else { return }
            do {
                let urls = try result.get()
                busy = true
                Task { @MainActor in
                    defer { busy = false }
                    for url in urls {
                        do {
                            let disk = store
                            let file = try await Task.detached { try disk.importFile(url) }.value
                            do {
                                var updated = terms
                                guard let i = updated.firstIndex(where: { $0.subjects.contains { $0.id == destination } }),
                                      let j = updated[i].subjects.firstIndex(where: { $0.id == destination })
                                else { throw LibraryError.missingSubject }
                                updated[i].subjects[j].files.append(file)
                                try store.save(updated)
                                terms = updated
                            } catch {
                                try? FileManager.default.removeItem(at: store.url(for: file))
                                throw error
                            }
                        } catch { issue = error.localizedDescription }
                    }
                }
            } catch { issue = error.localizedDescription }
        }
    }

    private func pick(_ id: UUID) { importDestination = id; importing = true }
    private func startAdd(_ id: UUID?) { parent = id; name = ""; adding = true }
    private func add() {
        var updated = terms
        let clean = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { issue = LibraryError.duplicate.localizedDescription; return }
        var next = selected
        do {
            if let parent, let i = updated.firstIndex(where: { $0.id == parent }) {
                guard !updated[i].subjects.contains(where: { $0.name == clean }) else { throw LibraryError.duplicate }
                let course = Subject(name: clean)
                updated[i].subjects.append(course)
                next = course.id
            } else {
                guard !updated.contains(where: { $0.name == clean }) else { throw LibraryError.duplicate }
                updated.append(Semester(name: clean))
            }
            try store.save(updated)
            terms = updated
            selected = next
        } catch { issue = error.localizedDescription }
    }
}
