import SwiftUI
import QuickLook
import PDFKit
import UniformTypeIdentifiers

private enum LibraryScope: String { case standalone, courses, trash }
private enum EditKind { case semester, course, renameCourse, renameSemester }

struct LibraryView: View {
    private let store = LibraryStore(root: URL.documentsDirectory.appendingPathComponent("Knowra", isDirectory: true))
    @State private var terms: [Semester] = []
    @State private var tab = 0
    @State private var semester: UUID?
    @State private var selected: UUID?
    @State private var scope = LibraryScope.standalone
    @State private var name = ""
    @State private var edit = EditKind.semester
    @State private var adding = false
    @State private var importing = false
    @State private var importTypes = LibraryStore.types
    @State private var destination = Subject.inbox
    @State private var images = false
    @State private var busy = false
    @State private var ready = false
    @State private var issue: String?
    @State private var query = ""
    @State private var preview: URL?
    @State private var reading: StudyFile?
    @State private var backups = false
    @State private var showPaper = false
    @State private var board = false
    @State private var filters = false
    @State private var fileType = 0
    @State private var order = 0
    @State private var matches = Set<UUID>()
    @State private var searching = false
    @State private var purge: [StudyFile] = []
    @State private var removeCourse = false
    @State private var exams = false
    @State private var review: StudyFile?
    @State private var startPage = 1
    @State private var revision = 0
    @AppStorage("libraryGrid") private var grid = true
    @AppStorage("lastCourse") private var lastCourse = ""
    @AppStorage("lastSemester") private var lastSemester = ""
    @AppStorage("libraryScope") private var lastScope = ""
    @AppStorage("appearance") private var appearance = 0
    private var all: [Subject] { terms.flatMap(\.subjects) }
    private var courses: [Subject] {
        terms.filter { semester == nil || $0.id == semester }.flatMap(\.subjects).filter { $0.id != Subject.inbox }
    }
    private var current: Subject? { scope == .courses ? courses.first { $0.id == selected } : nil }
    private var inbox: [StudyFile] { all.first { $0.id == Subject.inbox }?.active ?? [] }
    private var trash: [StudyFile] { all.flatMap(\.files).filter { $0.deleted == true } }
    private var files: [StudyFile] {
        switch scope {
        case .standalone: return inbox
        case .courses: return current?.active ?? courses.flatMap(\.active)
        case .trash: return trash
        }
    }
    private var title: String { scope == .trash ? "سلة المحذوفات" : (scope == .standalone ? "غير موزع" : current?.name ?? "موادي") }
    private var filtered: [StudyFile] {
        let chosen = files.filter { file in
            let pdf = file.filename.hasSuffix(".pdf")
            return (fileType == 0 || (fileType == 1 ? pdf : !pdf)) &&
                (query.isEmpty || file.name.localizedCaseInsensitiveContains(query) || matches.contains(file.id))
        }
        if order == 2 { return chosen.sorted { $0.name.localizedStandardCompare($1.name) == .orderedAscending } }
        return chosen.sorted { a, b in
            let x = a.created ?? .distantPast, y = b.created ?? .distantPast
            return order == 0 ? x > y : x < y
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            Group {
                switch tab {
                case 1: Tutor(onBack: { tab = 0 })
                case 2: StudySettings(back: { tab = 0 }, backups: { backups = true })
                default: library
                }
            }.frame(maxWidth: .infinity, maxHeight: .infinity)
            Divider()
            HStack(spacing: 0) {
                nav(0, "موادي", "folder.fill")
                nav(1, "حل المسائل", "doc.viewfinder")
                nav(2, "الإعدادات", "gearshape.fill")
            }.padding(.vertical, 7).background(StudyStyle.surface).disabled(busy || !ready)
        }
        .background(StudyStyle.canvas).foregroundStyle(StudyStyle.ink)
        .preferredColorScheme(appearance == 0 ? nil : (appearance == 1 ? .light : .dark))
        .sheet(isPresented: $backups) {
            BackupView(backup: LibraryBackup(store: store)) { restored in setup(restored) }
        }
        .sheet(isPresented: $showPaper) {
            PaperEditor(board: board) { title, pages, paper in make(title, pages, paper, board) }
        }
        .quickLookPreview($preview)
        .fullScreenCover(item: $reading, onDismiss: { revision += 1; startPage = 1 }) { file in
            PDFReader(url: store.url(for: file), title: file.name, startPage: startPage)
        }
        .sheet(item: $review) { file in
            let url = store.url(for: file)
            StudyReview(url: url, count: PDFDocument(url: url)?.pageCount ?? 0) { number in
                startPage = number
                review = nil
                reading = file
            }
        }
        .task {
            guard !ready else { return }
            do { setup(try store.load()) } catch { issue = LibraryError.corrupt.localizedDescription }
        }
        .alert(editTitle, isPresented: $adding) {
            TextField("الاسم", text: $name)
            Button("حفظ", action: saveName)
            Button("إلغاء", role: .cancel) {}
        }
        .alert("تعذر إكمال العملية", isPresented: Binding(get: { issue != nil }, set: { if !$0 { issue = nil } })) {
            Button("حسنًا") { issue = nil }
        } message: { Text(issue ?? "") }
        .fileImporter(isPresented: $importing, allowedContentTypes: importTypes, allowsMultipleSelection: true, onCompletion: receive)
    }

    private func nav(_ id: Int, _ label: String, _ symbol: String) -> some View {
        Button { withAnimation(.easeOut(duration: 0.16)) { tab = id } } label: {
            VStack(spacing: 3) {
                Image(systemName: symbol).font(.system(size: 19)).frame(width: 64, height: 31)
                    .background(tab == id ? StudyStyle.selected : Color.clear, in: Capsule())
                Text(label).font(.caption.weight(tab == id ? .bold : .regular))
            }.foregroundStyle(tab == id ? StudyStyle.primary : Color.secondary).frame(maxWidth: .infinity)
        }.accessibilityAddTraits(tab == id ? .isSelected : [])
    }

    private var library: some View {
        GeometryReader { size in
            let wide = size.size.width >= 840 && size.size.height >= 440
            HStack(spacing: 0) {
                if wide { sidebar }
                ScrollView {
                    VStack(alignment: .leading, spacing: 10) {
                        semesterBar
                        header
                        if !wide { phoneFilters }
                        if let current { banner(current) }
                        searchBar
                        if filters { sortControls }
                        if busy || searching || !ready { ProgressView().frame(maxWidth: .infinity) }
                        if ready && !busy { documents }
                    }.padding(.horizontal, 16).padding(.vertical, 10)
                }.scrollDismissesKeyboard(.interactively)
            }
        }.disabled(!ready || busy)
        .task(id: SearchKey(text: query, files: files.map(\.id), revision: revision)) { await search() }
        .alert("حذف نهائي؟", isPresented: Binding(get: { !purge.isEmpty }, set: { if !$0 { purge = [] } }), presenting: purge) { items in
            Button("حذف", role: .destructive) { erase(items) }
            Button("إلغاء", role: .cancel) {}
        } message: { items in Text("سيُحذف \(items.count) ملف مع بطاقات المراجعة من هذا الجهاز.") }
        .alert("حذف المادة الدراسية؟", isPresented: $removeCourse) {
            Button("حذف", role: .destructive) { deleteSubject() }
            Button("إلغاء", role: .cancel) {}
        } message: { Text("ستُنقل الملفات إلى الملفات المستقلة.") }
        .confirmationDialog("اختر ملف الاختبار", isPresented: $exams) {
            ForEach(files.filter { $0.filename.hasSuffix(".pdf") }) { file in Button(file.name) { review = file } }
        }
    }

    private var semesterBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Button { choose(nil) } label: { Text("كل المواد").chip(semester == nil) }
                ForEach(terms.filter { $0.id != Semester.general }) { term in
                    Button { choose(term.id) } label: { Label(term.name, systemImage: "folder").chip(semester == term.id) }
                    if semester == term.id { Button { editName(.renameSemester, term.name) } label: { Image(systemName: "pencil").frame(width: 32, height: 38) } }
                }
                Button { editName(.semester) } label: { Label("مجلد فصل دراسي", systemImage: "folder.badge.plus").labelStyle(.iconOnly).frame(width: 40, height: 40) }
            }
        }
    }

    private var header: some View {
        HStack(spacing: 10) {
            Text(title).font(.title2.bold()).lineLimit(1).minimumScaleFactor(0.72)
            Spacer(minLength: 2)
            if scope == .trash && !trash.isEmpty {
                Button("إفراغ السلة", role: .destructive) { purge = trash }.font(.caption.bold())
            }
            Button { grid.toggle() } label: { Image(systemName: grid ? "list.bullet" : "square.grid.2x2").frame(width: 40, height: 44) }
                .accessibilityLabel(grid ? "عرض كقائمة" : "عرض كشبكة")
            Menu {
                Button { make("ملاحظة سريعة", 1, .blank, false) } label: { Label("ملاحظة سريعة", systemImage: "square.and.pencil") }
                Button { board = true; showPaper = true } label: { Label("سبورة جديدة", systemImage: "rectangle.on.rectangle") }
                Button { board = false; showPaper = true } label: { Label("دفتر ملاحظات جديد", systemImage: "book.closed") }
                Button { editName(.course) } label: { Label("مجلد مادة جديد", systemImage: "folder.badge.plus") }
                Divider()
                Button { pick([.image], convert: true) } label: { Label("استيراد صور كـ PDF", systemImage: "photo.on.rectangle") }
                Button { pick([.pdf]) } label: { Label("استيراد ملف PDF", systemImage: "doc.richtext") }
                Button { pick(LibraryStore.types) } label: { Label("استيراد مستند", systemImage: "doc.badge.plus") }
            } label: {
                Label("إضافة", systemImage: "plus").font(.subheadline.bold()).padding(.horizontal, 14).frame(height: 44)
                    .background(StudyStyle.primary, in: RoundedRectangle(cornerRadius: 12)).foregroundStyle(StudyStyle.surface)
            }
        }
    }

    private var scopes: some View {
        Group {
            Button { select(.standalone) } label: { Text("ملفات مستقلة (\(inbox.count))").chip(scope == .standalone) }
            Button { select(.courses, courses.first?.id) } label: { Text("المواد (\(courses.count))").chip(scope == .courses) }
            Button { select(.trash) } label: { Text("السلة (\(trash.count))").chip(scope == .trash) }
        }
    }

    private var courseButtons: some View {
        ForEach(Array(courses.enumerated()), id: \.element.id) { index, course in
            Button { select(.courses, course.id) } label: {
                HStack(spacing: 6) {
                    Circle().fill(StudyStyle.accent(index)).frame(width: 9, height: 9)
                    Text("\(course.name) (\(course.active.count))")
                }.chip(current?.id == course.id)
            }
        }
        Button { editName(.course) } label: { Label("مجلد جديد", systemImage: "folder.badge.plus").chip(false) }
    }

    private var phoneFilters: some View {
        VStack(spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) { HStack(spacing: 7) { scopes } }
            if scope == .courses || !courses.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) { HStack(spacing: 8) { courseButtons } }
            }
        }
    }

    private var sidebar: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Text("موادي").font(.title2.bold())
                scopes
                Divider()
                Text("المواد الدراسية").font(.headline)
                courseButtons
            }.padding().frame(maxWidth: .infinity, alignment: .leading)
        }.frame(width: 248).background(StudyStyle.low)
    }

    private func banner(_ course: Subject) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 12) {
                Image(systemName: "folder.fill").foregroundStyle(StudyStyle.blue)
                VStack(alignment: .leading) {
                    Text(course.name).bold()
                    Text("\(course.active.count) ملف").font(.caption)
                }
                Button { if let first = course.active.first { open(first) } else { pick(LibraryStore.types) } } label: {
                    Label("دراسة", systemImage: "arrow.forward").chip(true)
                }
                Button { exams = true } label: { Label("الاختبارات", systemImage: "graduationcap").chip(false) }
                    .disabled(!course.active.contains { $0.filename.hasSuffix(".pdf") })
                Button { editName(.renameCourse, course.name) } label: { Image(systemName: "pencil") }.accessibilityLabel("تعديل المادة")
                Button(role: .destructive) { removeCourse = true } label: { Image(systemName: "trash") }.accessibilityLabel("حذف المادة")
            }.padding(12)
        }.panel()
    }

    private var searchBar: some View {
        HStack(spacing: 8) {
            HStack {
                Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                TextField("ابحث في الملفات ومحتوى الصفحات...", text: $query).font(.subheadline)
                if !query.isEmpty { Button { query = "" } label: { Image(systemName: "xmark.circle.fill") } }
            }.padding(.horizontal, 12).frame(height: 46).panel(radius: 14)
            Button { filters.toggle() } label: { Label("فرز", systemImage: "arrow.up.arrow.down").chip(filters || fileType != 0 || order != 0) }
        }
    }

    private var sortControls: some View {
        VStack {
            Picker("النوع", selection: $fileType) {
                Text("الكل").tag(0); Text("PDF").tag(1); Text("أخرى").tag(2)
            }.pickerStyle(.segmented)
            Picker("ترتيب", selection: $order) {
                Text("الأحدث").tag(0); Text("الأقدم").tag(1); Text("الاسم").tag(2)
            }.pickerStyle(.segmented)
        }
    }

    @ViewBuilder private var documents: some View {
        let results = filtered
        if results.isEmpty && !searching {
            VStack(spacing: 12) {
                Image(systemName: scope == .trash ? "trash" : "tray").font(.title)
                    .frame(width: 64, height: 64).background(StudyStyle.selected, in: Circle())
                Text(emptyTitle).font(.headline)
                if !query.isEmpty || fileType != 0 { Button("إزالة الفلاتر") { query = ""; fileType = 0 } }
                else if scope != .trash {
                    Text("استورد ملف PDF أو مستند Word أو أنشئ دفترًا وابدأ الدراسة.").font(.subheadline).foregroundStyle(.secondary)
                    HStack {
                        Button("استيراد PDF") { pick([.pdf]) }.buttonStyle(.borderedProminent)
                        Button("مادة جديدة") { editName(.course) }.buttonStyle(.bordered)
                    }
                }
            }.multilineTextAlignment(.center).padding(24).frame(maxWidth: .infinity).panel(StudyStyle.low, radius: 22).padding(.top, 14)
        } else {
            LazyVGrid(columns: [GridItem(grid ? .adaptive(minimum: 158) : .flexible(), spacing: 12)], spacing: 12) {
                ForEach(results) { file in
                    DocumentTile(file: file, url: store.url(for: file), subject: owner(file)?.name ?? "", grid: grid, open: { open(file) }) {
                        fileActions(file)
                    }.id("\(file.id)-\(revision)")
                }
            }
        }
    }

    private var emptyTitle: String {
        if !query.isEmpty || fileType != 0 { return "لا توجد نتائج مطابقة" }
        if scope == .trash { return "سلة المحذوفات فارغة" }
        if let current { return "المجلد «\(current.name)» فارغ" }
        return scope == .standalone ? "لا توجد ملفات غير موزعة" : "لا توجد مستندات بعد"
    }

    @ViewBuilder private func fileActions(_ file: StudyFile) -> some View {
        if scope == .trash {
            Button("استعادة") { setTrash(file, false) }
            Button("حذف نهائي", role: .destructive) { purge = [file] }
        } else {
            Button("فتح المستند") { open(file) }
            Menu("نقل إلى مادة") {
                ForEach(all.filter { $0.id != owner(file)?.id }) { subject in
                    Button(subject.name) { change { try $0.put(file, in: subject.id) } }
                }
            }
            ShareLink(item: store.url(for: file))
            Button("نقل إلى السلة", role: .destructive) { setTrash(file, true) }
        }
    }
}

private struct SearchKey: Equatable {
    let text: String
    let files: [UUID]
    let revision: Int
}

private extension LibraryView {
    func setup(_ restored: [Semester]) {
        terms = restored
        terms.prepareInbox()
        semester = terms.first { $0.id.uuidString == lastSemester }?.id
        let saved = courses.first { $0.id.uuidString == lastCourse } ?? courses.first
        select(LibraryScope(rawValue: lastScope) ?? (saved == nil ? .standalone : .courses), saved?.id)
        ready = true
    }

    func owner(_ file: StudyFile) -> Subject? { all.first { $0.files.contains { $0.id == file.id } } }

    func select(_ mode: LibraryScope, _ id: UUID? = nil) {
        scope = mode
        selected = mode == .courses ? id : nil
        lastCourse = selected?.uuidString ?? ""
        lastScope = mode.rawValue
        lastSemester = semester?.uuidString ?? ""
        query = ""
        fileType = 0
    }

    func choose(_ id: UUID?) {
        semester = id
        select(.courses, courses.first?.id)
    }

    @discardableResult func change(_ edit: (inout [Semester]) throws -> Void) -> Bool {
        do {
            var updated = terms
            try edit(&updated)
            try store.save(updated)
            terms = updated
            return true
        } catch { issue = error.localizedDescription; return false }
    }

    func setTrash(_ file: StudyFile, _ deleted: Bool) {
        guard let owner = owner(file) else { return }
        var copy = file
        copy.deleted = deleted
        change { try $0.put(copy, in: owner.id) }
    }

    func erase(_ items: [StudyFile]) {
        let ids = Set(trash.map(\.id)).intersection(items.map(\.id))
        guard change({ $0.removeFiles(ids) }) else { return }
        for file in items where ids.contains(file.id) {
            let url = store.url(for: file)
            for target in [url, ReviewDeck(document: url).url] where FileManager.default.fileExists(atPath: target.path) {
                do { try FileManager.default.removeItem(at: target) } catch { issue = error.localizedDescription }
            }
        }
    }

    func deleteSubject() {
        guard let current else { return }
        if change({ data in
            for file in current.files { try data.put(file, in: Subject.inbox) }
            for i in data.indices { data[i].subjects.removeAll { $0.id == current.id } }
        }) { select(.standalone) }
    }

    var editTitle: String {
        switch edit {
        case .semester: return "مجلد فصل دراسي"
        case .course: return "مجلد مادة جديد"
        case .renameCourse: return "تعديل المادة"
        case .renameSemester: return "تعديل الفصل"
        }
    }

    func editName(_ kind: EditKind, _ value: String = "") {
        edit = kind
        name = value
        adding = true
    }

    func saveName() {
        let value = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !value.isEmpty else { issue = LibraryError.duplicate.localizedDescription; return }
        let id = UUID()
        guard change({ data in
            if edit == .semester || edit == .renameSemester {
                guard !data.contains(where: { $0.name == value && (edit == .semester || $0.id != semester) }) else { throw LibraryError.duplicate }
                if edit == .semester { data.append(Semester(id: id, name: value)) }
                else if let i = data.firstIndex(where: { $0.id == semester }) { data[i].name = value }
            } else {
                guard let i = data.firstIndex(where: { term in
                    edit == .course ? term.id == (semester ?? Semester.general) : term.subjects.contains { $0.id == selected }
                }) else { throw LibraryError.missingSubject }
                guard !data[i].subjects.contains(where: { $0.name == value && (edit == .course || $0.id != selected) }) else { throw LibraryError.duplicate }
                if edit == .course { data[i].subjects.append(Subject(id: id, name: value)) }
                else if let j = data[i].subjects.firstIndex(where: { $0.id == selected }) { data[i].subjects[j].name = value }
            }
        }) else { return }
        if edit == .semester { choose(id) }
        if edit == .course { select(.courses, id) }
    }

    func open(_ file: StudyFile) {
        if file.deleted == true { return }
        if file.filename.hasSuffix(".pdf") { reading = file }
        else { preview = store.url(for: file) }
    }

    func pick(_ types: [UTType], convert: Bool = false) {
        destination = current?.id ?? Subject.inbox
        importTypes = types
        images = convert
        importing = true
    }

    func attach(_ file: StudyFile, to id: UUID) -> Bool {
        guard change({ try $0.put(file, in: id) }) else {
            try? FileManager.default.removeItem(at: store.url(for: file))
            return false
        }
        if id == Subject.inbox { select(.standalone) } else { select(.courses, id) }
        return true
    }

    func receive(_ result: Result<[URL], Error>) {
        do {
            let urls = try result.get()
            guard !urls.isEmpty else { return }
            if images { make("صور", 1, .blank, false, urls); return }
            let target = destination, disk = store
            busy = true
            Task { @MainActor in
                defer { busy = false }
                for url in urls {
                    do {
                        let file = try await Task.detached { try disk.importFile(url) }.value
                        _ = attach(file, to: target)
                    } catch { issue = error.localizedDescription }
                }
            }
        } catch { issue = error.localizedDescription }
    }

    func make(_ title: String, _ pages: Int, _ paper: Paper, _ board: Bool, _ urls: [URL] = []) {
        let disk = store, target = current?.id ?? Subject.inbox
        busy = true
        Task { @MainActor in
            defer { busy = false }
            do {
                let file = try await Task.detached {
                    try disk.createPDF(title: title.replacingOccurrences(of: "/", with: "-"), pages: pages, paper: paper, board: board, images: urls)
                }.value
                if attach(file, to: target) { reading = file }
            } catch { issue = error.localizedDescription }
        }
    }

    func search() async {
        matches = []
        searching = !query.isEmpty
        let keyword = query
        guard !keyword.isEmpty else { return }
        do { try await Task.sleep(for: .milliseconds(350)) } catch { return }
        for file in files where file.filename.hasSuffix(".pdf") && !file.name.localizedCaseInsensitiveContains(keyword) {
            let url = store.url(for: file)
            let task = Task.detached(priority: .utility) {
                guard let doc = PDFDocument(url: url), doc.allowsCopying else { return false }
                for i in 0..<doc.pageCount {
                    if Task.isCancelled { return false }
                    if doc.page(at: i)?.string?.localizedCaseInsensitiveContains(keyword) == true { return true }
                }
                return false
            }
            let found = await withTaskCancellationHandler(operation: { await task.value }, onCancel: { task.cancel() })
            guard !Task.isCancelled else { return }
            if found { matches.insert(file.id) }
        }
        if !Task.isCancelled { searching = false }
    }
}
