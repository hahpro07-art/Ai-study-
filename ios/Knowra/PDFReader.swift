import SwiftUI
import PDFKit
import UIKit

enum InkTool { case move, pen, highlighter, eraser, shape }

@MainActor
final class ReaderState: NSObject, ObservableObject, UIGestureRecognizerDelegate {
    let view = PDFView()
    private let url: URL
    private var page: PDFPage?
    private var path: UIBezierPath?
    private var live: PDFAnnotation?
    private typealias Edit = (page: PDFPage, mark: PDFAnnotation, added: Bool)
    private var history: [Edit] = []
    private var future: [Edit] = []
    @Published var canRedo = false
    @Published var color = Color.blue
    @Published var width: Double = 2
    @Published var stabilizer = true
    @Published var shape = DrawingShape.line
    private var origin = CGPoint.zero
    private var previous: CGPoint?
    var pageNumber: Int {
        guard let page = view.currentPage, let doc = view.document else { return 1 }
        return doc.index(for: page) + 1
    }
    private lazy var stroke = UIPanGestureRecognizer(target: self, action: #selector(draw(_:)))
    @Published var tool = InkTool.move { didSet { updateTool() } }
    @Published var canUndo = false
    @Published var message: String?
    @Published var dirty = false
    @Published var loaded = false
    @Published var position = ""

    init(url: URL) {
        self.url = url
        super.init()
        width = UserDefaults.standard.object(forKey: "penWidth") as? Double ?? 2
        stabilizer = UserDefaults.standard.object(forKey: "steady") as? Bool ?? true
        view.displayMode = .singlePageContinuous
        view.displayDirection = .vertical
        view.autoScales = true
        view.maxScaleFactor = 15
        stroke.maximumNumberOfTouches = 1
        stroke.delegate = self
        view.addGestureRecognizer(stroke)
        updateTool()
        NotificationCenter.default.addObserver(self, selector: #selector(pageChanged),
            name: .PDFViewPageChanged, object: view)
    }

    func load() async {
        guard !loaded else { return }
        let source = url
        let document = await Task.detached { PDFDocument(url: source) }.value
        guard let document, !document.isLocked, document.pageCount > 0 else {
            message = "تعذّر فتح المستند. قد يكون تالفًا أو محميًا بكلمة مرور."
            return
        }
        view.document = document
        loaded = true
        pageChanged()
    }

    @objc func pageChanged() {
        guard let page = view.currentPage, let doc = view.document else { return }
        position = "\(doc.index(for: page) + 1) / \(doc.pageCount)"
    }

    private func updateTool() {
        stroke.isEnabled = tool != .move
        if let scroll = view.subviews.compactMap({ $0 as? UIScrollView }).first {
            scroll.panGestureRecognizer.minimumNumberOfTouches = tool == .move ? 1 : 2
        }
    }

    func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        tool != .move && view.document?.allowsCommenting == true
    }

    @objc private func draw(_ sender: UIPanGestureRecognizer) {
        let point = sender.location(in: view)
        if tool == .eraser {
            guard let target = view.page(for: point, nearest: false) else { return }
            let hit = view.convert(point, to: target)
            if let mark = target.annotations.reversed().first(where: { annotation in
                guard annotation.userName == "KNOWRA", annotation.bounds.contains(hit) else { return false }
                let local = CGPoint(x: hit.x - annotation.bounds.minX, y: hit.y - annotation.bounds.minY)
                return annotation.paths?.contains(where: {
                    $0.cgPath.copy(strokingWithWidth: max(12, annotation.border?.lineWidth ?? 2), lineCap: .round, lineJoin: .round, miterLimit: 1).contains(local)
                }) == true
            }) {
                target.removeAnnotation(mark)
                record(target, mark, added: false)
            }
            return
        }
        if sender.state == .began {
            previous = nil
            guard let target = view.page(for: point, nearest: false) else { return }
            page = target
            let line = UIBezierPath()
            origin = view.convert(point, to: target)
            line.move(to: origin)
            path = line
        }
        guard let target = page, var path = self.path else { return }
        if let live { target.removeAnnotation(live); self.live = nil }
        if sender.state == .cancelled || sender.state == .failed {
            page = nil; self.path = nil
            return
        }
        let location = view.convert(point, to: target)
        if tool == .shape {
            path = shape.path(from: origin, to: location, on: target.bounds(for: .cropBox))
        } else if target.bounds(for: .cropBox).contains(location) {
            if stabilizer, let previous, sender.state != .ended {
                path.addQuadCurve(to: CGPoint(x: (location.x + previous.x) / 2, y: (location.y + previous.y) / 2), controlPoint: previous)
            } else { path.addLine(to: location) }
            previous = location
        }
        let width: CGFloat = tool == .highlighter ? 14 : CGFloat(self.width)
        let bounds = path.bounds.insetBy(dx: -width, dy: -width)
        let local = UIBezierPath(cgPath: path.cgPath)
        local.apply(CGAffineTransform(translationX: -bounds.minX, y: -bounds.minY))
        let mark = PDFAnnotation(bounds: bounds, forType: .ink, withProperties: nil)
        let border = PDFBorder()
        border.lineWidth = width
        mark.border = border
        mark.userName = "KNOWRA"
        mark.color = tool == .highlighter ? UIColor.systemYellow.withAlphaComponent(0.38) : UIColor(color)
        mark.add(local)
        target.addAnnotation(mark)
        if sender.state == .ended {
            record(target, mark, added: true)
            self.path = nil
            page = nil
        } else { live = mark }
    }

    func record(_ page: PDFPage, _ mark: PDFAnnotation, added: Bool) {
        history.append((page, mark, added))
        future.removeAll()
        canUndo = true
        canRedo = false
        dirty = true
    }

    func undo() {
        guard let edit = history.popLast() else { return }
        if edit.added { edit.page.removeAnnotation(edit.mark) } else { edit.page.addAnnotation(edit.mark) }
        future.append(edit)
        canUndo = !history.isEmpty
        canRedo = true
        dirty = true
    }

    func redo() {
        guard let edit = future.popLast() else { return }
        if edit.added { edit.page.addAnnotation(edit.mark) } else { edit.page.removeAnnotation(edit.mark) }
        history.append(edit)
        canUndo = true
        canRedo = !future.isEmpty
        dirty = true
    }

    func printDocument(_ title: String) {
        guard let doc = view.document, doc.allowsPrinting, save(),
              UIPrintInteractionController.canPrint(url) else {
            message = "لا تتوفر الطباعة لهذا الملف."
            return
        }
        let controller = UIPrintInteractionController.shared
        let info = UIPrintInfo(dictionary: nil)
        info.jobName = title
        info.outputType = .general
        controller.printInfo = info
        controller.printingItem = url
        controller.present(from: CGRect(x: view.bounds.midX, y: 0, width: 1, height: 1), in: view, animated: true)
    }

    func save() -> Bool {
        guard dirty else { return true }
        guard let doc = view.document, let data = doc.dataRepresentation(),
              let check = PDFDocument(data: data), check.pageCount == doc.pageCount else {
            message = "تعذّر حفظ التعديلات. ما زالت النسخة السابقة محفوظة."
            return false
        }
        do {
            try data.write(to: url, options: .atomic)
            dirty = false
            return true
        } catch { message = error.localizedDescription; return false }
    }
}

struct PDFSurface: UIViewRepresentable {
    let view: PDFView
    func makeUIView(context: Context) -> PDFView { view }
    func updateUIView(_ uiView: PDFView, context: Context) {}
}

struct PDFReader: View {
    let startPage: Int
    let url: URL
    let title: String
    @StateObject private var state: ReaderState
    @State private var tutor = false
    @State private var review = false
    @State private var penSettings = false
    @AppStorage("nightPDF") private var night = false
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase

    init(url: URL, title: String, startPage: Int = 1) {
        self.startPage = startPage
        self.url = url
        self.title = title
        _state = StateObject(wrappedValue: ReaderState(url: url))
    }

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                PDFSurface(view: state.view)
                    .overlay { if night { Color.white.blendMode(.difference).allowsHitTesting(false) } }
                    .compositingGroup()
                HStack(spacing: 10) {
                    tool(.move, "hand.draw", "تنقل")
                    tool(.pen, "pencil.tip", "قلم")
                    tool(.highlighter, "highlighter", "تظليل")
                    Menu {
                        ForEach(DrawingShape.allCases, id: \.self) { shape in
                            Button(shape.label) { state.shape = shape; state.tool = .shape }
                        }
                    } label: {
                        Label("الأشكال", systemImage: "ruler")
                            .foregroundStyle(state.tool == .shape ? Color.accentColor : Color.primary)
                    }.disabled(state.view.document?.allowsCommenting != true)
                    tool(.eraser, "eraser", "ممحاة")
                    Button { state.undo() } label: { Label("تراجع", systemImage: "arrow.uturn.backward") }.disabled(!state.canUndo)
                    Button { state.redo() } label: { Label("إعادة", systemImage: "arrow.uturn.forward") }.disabled(!state.canRedo)
                    Text(state.position).font(.caption.monospacedDigit()).environment(\.layoutDirection, .leftToRight)
                }
                .labelStyle(.iconOnly).font(.title3).padding(.horizontal, 18).frame(height: 52)
                .background(.regularMaterial, in: Capsule()).shadow(radius: 4).padding(.bottom, 12)
                .disabled(!state.loaded)
            }
            .navigationTitle(title).navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("تم") { if state.save() { dismiss() } }
                }
                ToolbarItemGroup(placement: .primaryAction) {
                    Button { tutor = true } label: { Label("المعلّم", systemImage: "graduationcap") }.disabled(!state.loaded)
                    Menu {
                        Button { review = true } label: { Label("قاعدة المعرفة والاختبارات", systemImage: "books.vertical") }
                        Button { state.printDocument(title) } label: { Label("طباعة", systemImage: "printer") }
                        Toggle("قراءة ليلية", isOn: $night)
                    } label: { Label("المزيد", systemImage: "ellipsis.circle") }.disabled(!state.loaded)
                    if state.dirty {
                        Button { _ = state.save() } label: { Label("حفظ", systemImage: "square.and.arrow.down") }
                    } else {
                        ShareLink(item: url).disabled(!state.loaded)
                    }
                }
            }
        }
        .task { await state.load(); if startPage > 1, let page = state.view.document?.page(at: startPage - 1) { state.view.go(to: page) } }
        .sheet(isPresented: $tutor) { Tutor(url: url, number: state.pageNumber) }
        .sheet(isPresented: $review) {
            StudyReview(url: url, count: state.view.document?.pageCount ?? 0) { number in
                if let page = state.view.document?.page(at: number - 1) { state.view.go(to: page) }
            }
        }
        .onDisappear { Task { await StudyIndex.shared.close(url) } }
        .interactiveDismissDisabled(state.dirty)
        .onChange(of: scenePhase) { _, phase in if phase == .background { _ = state.save() } }
        .alert("المستند", isPresented: Binding(get: { state.message != nil }, set: { if !$0 { state.message = nil } })) {
            Button("حسنًا") { state.message = nil }
        } message: { Text(state.message ?? "") }
    }

    func tool(_ choice: InkTool, _ icon: String, _ name: String) -> some View {
        Button {
            if choice == .pen && state.tool == .pen { penSettings = true }
            state.tool = choice
        } label: { Label(name, systemImage: icon) }
            .foregroundStyle(state.tool == choice ? Color.accentColor : Color.primary)
            .popover(isPresented: Binding(get: { choice == .pen && penSettings }, set: { if !$0 { penSettings = false } })) {
                VStack {
                    ColorPicker("اللون", selection: $state.color, supportsOpacity: false)
                    Slider(value: $state.width, in: 0.5...10, step: 0.5) { Text("السمك") }
                    Toggle("تثبيت الخط", isOn: $state.stabilizer)
                }.padding().frame(width: 260).presentationCompactAdaptation(.popover)
            }
            .disabled(choice != .move && state.view.document?.allowsCommenting != true)
    }
}
