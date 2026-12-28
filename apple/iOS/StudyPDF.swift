import UIKit
import CoreText
import PDFKit

enum StudyPDF {
    static func render(_ heading: String, _ body: String) -> Data? {
        let paper = CGRect(x: 0, y: 0, width: 595, height: 842)
        let style = NSMutableParagraphStyle()
        style.lineSpacing = 5
        style.alignment = .natural
        let content = NSMutableAttributedString(string: heading + "\n\n", attributes: [
            .font: UIFont.boldSystemFont(ofSize: 22), .foregroundColor: UIColor.systemBlue,
            .paragraphStyle: style
        ])
        content.append(NSAttributedString(string: body, attributes: [
            .font: UIFont.systemFont(ofSize: 15), .foregroundColor: UIColor.black, .paragraphStyle: style
        ]))
        let frames = CTFramesetterCreateWithAttributedString(content)
        let area = CGPath(rect: paper.insetBy(dx: 44, dy: 52), transform: nil)
        var start = 0
        let pdf = UIGraphicsPDFRenderer(bounds: paper).pdfData { context in
            while start < content.length {
                let frame = CTFramesetterCreateFrame(frames, CFRange(location: start, length: 0), area, nil)
                let count = CTFrameGetVisibleStringRange(frame).length
                guard count > 0 else { return }
                context.beginPage()
                let cg = context.cgContext
                cg.saveGState()
                cg.translateBy(x: 0, y: paper.height)
                cg.scaleBy(x: 1, y: -1)
                CTFrameDraw(frame, cg)
                cg.restoreGState()
                start += count
            }
        }
        return start == content.length ? pdf : nil
    }

    static func share(_ data: Data, from view: UIViewController) {
        let file = FileManager.default.temporaryDirectory
            .appendingPathComponent("KNOWRA-\(UUID().uuidString).pdf")
        DispatchQueue.global(qos: .userInitiated).async {
            do {
                try data.write(to: file, options: [.atomic, .completeFileProtection])
                DispatchQueue.main.async {
                    let panel = UIActivityViewController(activityItems: [file], applicationActivities: nil)
                    panel.popoverPresentationController?.sourceView = view.view
                    panel.popoverPresentationController?.sourceRect = CGRect(x: view.view.bounds.midX,
                        y: view.view.bounds.midY, width: 1, height: 1)
                    panel.completionWithItemsHandler = { _,_,_,_ in
                        DispatchQueue.global().async { try? FileManager.default.removeItem(at: file) }
                    }
                    view.present(panel, animated: true)
                }
            } catch {
                DispatchQueue.main.async { view.reportPDFError() }
            }
        }
    }
}

private extension UIViewController {
    func reportPDFError() {
        let alert = UIAlertController(title: "تعذّر حفظ الملف / PDF export failed", message: nil, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "OK", style: .default))
        present(alert, animated: true)
    }
}

final class DocumentReader: UIViewController {
    private let pdf = PDFView()
    private let ink = UIView()
    private var history: [(PDFPage, PDFAnnotation)] = []
    private var active: PDFPage?
    private var path = UIBezierPath()
    private let trace = CAShapeLayer()
    private var marker = false
    private var writing = false
    private lazy var pen = UIBarButtonItem(image: UIImage(systemName: "pencil.tip"),
                                          style: .plain, target: self, action: #selector(togglePen))
    private lazy var highlighter = UIBarButtonItem(image: UIImage(systemName: "highlighter"),
                                          style: .plain, target: self, action: #selector(toggleMarker))

    init(document: PDFDocument) {
        super.init(nibName: nil, bundle: nil)
        pdf.document = document
    }
    required init?(coder: NSCoder) { fatalError("Programmatic reader") }

    override func viewDidLoad() {
        super.viewDidLoad()
        for child in [pdf as UIView, ink] {
            child.frame = view.bounds
            child.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            view.addSubview(child)
        }
        pdf.autoScales = true
        ink.isHidden = true
        ink.layer.addSublayer(trace)
        trace.fillColor = UIColor.clear.cgColor
        trace.lineCap = .round
        ink.addGestureRecognizer(UIPanGestureRecognizer(target: self, action: #selector(draw(_:))))
        navigationItem.leftBarButtonItem = UIBarButtonItem(barButtonSystemItem: .done, target: self, action: #selector(close))
        navigationItem.rightBarButtonItems = [
            UIBarButtonItem(barButtonSystemItem: .action, target: self, action: #selector(exportCopy)),
            UIBarButtonItem(barButtonSystemItem: .undo, target: self, action: #selector(undoStroke)),
            highlighter, pen
        ]
    }

    @objc private func close() {
        guard !history.isEmpty else { dismiss(animated: true); return }
        let alert = UIAlertController(title: "حفظ نسخة؟ / Save a copy?", message: nil, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "PDF", style: .default) { [weak self] _ in self?.exportCopy() })
        alert.addAction(UIAlertAction(title: "تجاهل / Discard", style: .destructive) { [weak self] _ in self?.dismiss(animated: true) })
        alert.addAction(UIAlertAction(title: "إلغاء / Cancel", style: .cancel))
        present(alert, animated: true)
    }

    @objc private func togglePen() { select(false) }
    @objc private func toggleMarker() { select(true) }
    private func select(_ highlight: Bool) {
        writing = !writing || marker != highlight
        marker = highlight
        ink.isHidden = !writing
        pen.tintColor = writing && !marker ? .systemGreen : nil
        highlighter.tintColor = writing && marker ? .systemOrange : nil
    }

    @objc private func draw(_ gesture: UIPanGestureRecognizer) {
        let point = gesture.location(in: ink)
        let color = marker ? UIColor.systemYellow.withAlphaComponent(0.38) : UIColor.systemBlue
        let width: CGFloat = marker ? 14 : 2
        switch gesture.state {
        case .began:
            active = pdf.page(for: point, nearest: false)
            path = UIBezierPath()
            path.move(to: point)
            trace.strokeColor = color.cgColor
            trace.lineWidth = width
        case .changed:
            path.addLine(to: point)
            trace.path = path.cgPath
        case .ended:
            defer { trace.path = nil; active = nil }
            guard let page = active else { return }
            path.addLine(to: point)
            let bounds = page.bounds(for: pdf.displayBox)
            let local = UIBezierPath()
            path.cgPath.applyWithBlock { element in
                let converted = self.pdf.convert(element.pointee.points[0], to: page)
                let p = CGPoint(x: converted.x - bounds.minX, y: converted.y - bounds.minY)
                if element.pointee.type == .moveToPoint { local.move(to: p) }
                else { local.addLine(to: p) }
            }
            let annotation = PDFAnnotation(bounds: bounds, forType: .ink, withProperties: nil)
            annotation.color = color
            let border = PDFBorder()
            border.lineWidth = width / max(pdf.scaleFactor, 0.01)
            annotation.border = border
            annotation.add(local)
            page.addAnnotation(annotation)
            history.append((page, annotation))
            navigationController?.isModalInPresentation = true
        default: trace.path = nil; active = nil
        }
    }

    @objc private func undoStroke() {
        guard let (page, annotation) = history.popLast() else { return }
        page.removeAnnotation(annotation)
        navigationController?.isModalInPresentation = !history.isEmpty
    }

    @objc private func exportCopy() {
        guard let data = pdf.document?.dataRepresentation() else { reportPDFError(); return }
        StudyPDF.share(data, from: self)
    }
}
