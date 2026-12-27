import SwiftUI
import PDFKit
import UIKit

enum InkTool { case move, pen, highlighter }

@MainActor
final class ReaderState: NSObject, ObservableObject, UIGestureRecognizerDelegate {
    let view = PDFView()
    private let url: URL
    private var page: PDFPage?
    private var path: UIBezierPath?
    private var live: PDFAnnotation?
    private var history: [(PDFPage, PDFAnnotation)] = []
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
        if sender.state == .began {
            guard let target = view.page(for: point, nearest: false) else { return }
            page = target
            let line = UIBezierPath()
            line.move(to: view.convert(point, to: target))
            path = line
        }
        guard let target = page, let path else { return }
        if let live { target.removeAnnotation(live); self.live = nil }
        if sender.state == .cancelled || sender.state == .failed {
            page = nil; self.path = nil
            return
        }
        let location = view.convert(point, to: target)
        if target.bounds(for: .cropBox).contains(location) { path.addLine(to: location) }
        let width: CGFloat = tool == .pen ? 2 : 14
        let bounds = path.bounds.insetBy(dx: -width, dy: -width)
        let local = UIBezierPath(cgPath: path.cgPath)
        local.apply(CGAffineTransform(translationX: -bounds.minX, y: -bounds.minY))
        let mark = PDFAnnotation(bounds: bounds, forType: .ink, withProperties: nil)
        let border = PDFBorder()
        border.lineWidth = width
        mark.border = border
        mark.color = tool == .pen ? .systemBlue : UIColor.systemYellow.withAlphaComponent(0.38)
        mark.add(local)
        target.addAnnotation(mark)
        if sender.state == .ended {
            history.append((target, mark))
            canUndo = true
            dirty = true
            self.path = nil
            page = nil
        } else { live = mark }
    }

    func undo() {
        guard let (page, mark) = history.popLast() else { return }
        page.removeAnnotation(mark)
        canUndo = !history.isEmpty
        dirty = true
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
    let url: URL
    let title: String
    @StateObject private var state: ReaderState
    @State private var tutor = false
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase

    init(url: URL, title: String) {
        self.url = url
        self.title = title
        _state = StateObject(wrappedValue: ReaderState(url: url))
    }

    var body: some View {
        NavigationStack {
            ZStack(alignment: .bottom) {
                PDFSurface(view: state.view)
                HStack(spacing: 14) {
                    tool(.move, "hand.draw", "تنقل")
                    tool(.pen, "pencil.tip", "قلم")
                    tool(.highlighter, "highlighter", "تظليل")
                    Button { state.undo() } label: { Label("تراجع", systemImage: "arrow.uturn.backward") }.disabled(!state.canUndo)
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
                    if state.dirty {
                        Button { _ = state.save() } label: { Label("حفظ", systemImage: "square.and.arrow.down") }
                    } else {
                        ShareLink(item: url).disabled(!state.loaded)
                    }
                }
            }
        }
        .task { await state.load() }
        .sheet(isPresented: $tutor) { Tutor(pageText: state.view.currentPage?.string ?? "") }
        .interactiveDismissDisabled(state.dirty)
        .onChange(of: scenePhase) { _, phase in if phase == .background { _ = state.save() } }
        .alert("المستند", isPresented: Binding(get: { state.message != nil }, set: { if !$0 { state.message = nil } })) {
            Button("حسنًا") { state.message = nil }
        } message: { Text(state.message ?? "") }
    }

    func tool(_ choice: InkTool, _ icon: String, _ name: String) -> some View {
        Button { state.tool = choice } label: { Label(name, systemImage: icon) }
            .foregroundStyle(state.tool == choice ? Color.accentColor : Color.primary)
            .disabled(choice != .move && state.view.document?.allowsCommenting != true)
    }
}
