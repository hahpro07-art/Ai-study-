import SwiftUI
import PDFKit
import ImageIO

enum Paper: String, CaseIterable {
    case blank = "فارغ", lined = "مسطّر", squares = "مربعات"
}

extension LibraryStore {
    func createPDF(title: String, pages: Int, paper: Paper, board: Bool, images: [URL] = []) throws -> StudyFile {
        let file = StudyFile(id: UUID(), name: title + ".pdf", created: Date())
        let target = url(for: file)
        let size = board ? CGSize(width: 1200, height: 800) : CGSize(width: 612, height: 792)
        let box = CGRect(origin: .zero, size: size)
        let renderer = UIGraphicsPDFRenderer(bounds: box)
        var failed = false
        do {
            try renderer.writePDF(to: target) { context in
                for i in 0..<(images.isEmpty ? pages : images.count) {
                    context.beginPage()
                    if images.isEmpty {
                        let ctx = context.cgContext
                        ctx.setStrokeColor(UIColor(red: 0.78, green: 0.84, blue: 0.92, alpha: 1).cgColor)
                        ctx.setLineWidth(0.5)
                        if paper != .blank {
                            for y in stride(from: CGFloat(36), to: size.height - 24, by: paper == .lined ? 24 : 18) {
                                ctx.move(to: CGPoint(x: 24, y: y)); ctx.addLine(to: CGPoint(x: size.width - 24, y: y))
                            }
                            if paper == .squares {
                                for x in stride(from: CGFloat(24), to: size.width - 23, by: 18) {
                                    ctx.move(to: CGPoint(x: x, y: 36)); ctx.addLine(to: CGPoint(x: x, y: size.height - 36))
                                }
                            }
                            ctx.strokePath()
                        }
                    } else {
                        autoreleasepool {
                            let url = images[i]
                            let access = url.startAccessingSecurityScopedResource()
                            defer { if access { url.stopAccessingSecurityScopedResource() } }
                            let options: [CFString: Any] = [kCGImageSourceCreateThumbnailFromImageAlways: true,
                                kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceThumbnailMaxPixelSize: 3200]
                            guard let source = CGImageSourceCreateWithURL(url as CFURL, nil),
                                  let cg = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else { failed = true; return }
                            let image = UIImage(cgImage: cg)
                            let scale = min(size.width / image.size.width, size.height / image.size.height)
                            let w = image.size.width * scale, h = image.size.height * scale
                            image.draw(in: CGRect(x: (size.width-w)/2, y: (size.height-h)/2, width: w, height: h))
                        }
                    }
                }
            }
            guard !failed, PDFDocument(url: target)?.pageCount == (images.isEmpty ? pages : images.count) else { throw LibraryError.unsupported }
            return file
        } catch { try? FileManager.default.removeItem(at: target); throw error }
    }
}

struct PaperEditor: View {
    let board: Bool
    let create: (String, Int, Paper) -> Void
    @State private var title = ""
    @State private var pages = 10
    @State private var paper = Paper.lined
    @Environment(\.dismiss) private var dismiss
    var body: some View {
        NavigationStack {
            Form {
                TextField("اسم الدفتر أو السبورة", text: $title)
                Picker("نمط الصفحة", selection: $paper) {
                    ForEach(Paper.allCases, id: \.self) { Text($0.rawValue) }
                }.pickerStyle(.segmented)
                if !board { Stepper("عدد الصفحات  \(pages)", value: $pages, in: 1...100) }
            }.navigationTitle(board ? "سبورة جديدة" : "دفتر ملاحظات جديد")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) { Button("إلغاء") { dismiss() } }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("إنشاء") { dismiss(); create(title, board ? 1 : pages, paper) }
                            .disabled(title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }
                }
        }.onAppear { if board { paper = .blank } }
    }
}
