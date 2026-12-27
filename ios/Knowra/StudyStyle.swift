import SwiftUI
import PDFKit

enum StudyStyle {
    static func color(_ light: Int, _ dark: Int) -> Color {
        Color(uiColor: UIColor { traits in
            let value = traits.userInterfaceStyle == .dark ? dark : light
            return UIColor(red: CGFloat(value >> 16) / 255, green: CGFloat((value >> 8) & 255) / 255,
                           blue: CGFloat(value & 255) / 255, alpha: 1)
        })
    }
    static let canvas = color(0xF7F9FC, 0x0B1730)
    static let surface = color(0xFFFFFF, 0x101F3D)
    static let low = color(0xF1F5FA, 0x081226)
    static let ink = color(0x14233D, 0xF1F5FA)
    static let primary = color(0x0B1730, 0x65D5F5)
    static let blue = color(0x1A6FC4, 0x65D5F5)
    static let selected = color(0xE6EFFA, 0x15345B)
    static let border = color(0xE5EAF2, 0x223759)
    static func accent(_ index: Int) -> Color {
        let colors = [0x1A6FC4, 0x0B1730, 0x0D6E52, 0x15345B, 0x0E7490, 0x3B5B8C, 0x9A6700, 0x8F3D4B]
        return color(colors[index % colors.count], [0x65D5F5,0x4FA8F5,0x60D5B1,0x98C9FF,0x51C6D9,0xA3BFF2,0xEBBD64,0xF796AF][index % colors.count])
    }
}

extension View {
    func panel(_ fill: Color = StudyStyle.surface, radius: CGFloat = 16) -> some View {
        background(fill, in: RoundedRectangle(cornerRadius: radius))
            .overlay(RoundedRectangle(cornerRadius: radius).stroke(StudyStyle.border, lineWidth: 0.8).allowsHitTesting(false))
    }
    func chip(_ active: Bool) -> some View {
        font(.subheadline.weight(active ? .semibold : .regular)).lineLimit(1)
            .foregroundStyle(active ? StudyStyle.primary : StudyStyle.ink)
            .padding(.horizontal, 12).frame(minHeight: 36)
            .panel(active ? StudyStyle.selected : StudyStyle.surface, radius: 10)
            .accessibilityAddTraits(active ? .isSelected : [])
    }
}

struct DocumentTile<Options: View>: View {
    let file: StudyFile
    let url: URL
    let subject: String
    let grid: Bool
    let open: () -> Void
    @ViewBuilder var options: () -> Options
    @State private var image: UIImage?
    @State private var count = 0
    var body: some View {
        let layout = grid ? AnyLayout(VStackLayout(spacing: 8)) : AnyLayout(HStackLayout(spacing: 12))
        layout {
            Button(action: open) {
                ZStack {
                    StudyStyle.low
                    if let image { Image(uiImage: image).resizable().scaledToFit() }
                    else { Image(systemName: "doc.richtext").font(.title).foregroundStyle(StudyStyle.blue) }
                }.frame(width: grid ? nil : 48, height: grid ? 132 : 62).clipShape(RoundedRectangle(cornerRadius: 9))
            }.accessibilityLabel(file.name)
            HStack(spacing: 4) {
                Button(action: open) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(file.name).font(.subheadline.bold()).lineLimit(2).multilineTextAlignment(.leading)
                        Text([url.pathExtension.uppercased(), count > 0 ? "\(count) ص" : "", subject].filter { !$0.isEmpty }.joined(separator: " • "))
                            .font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }.frame(maxWidth: .infinity, alignment: .leading)
                }
                Menu(content: options) { Image(systemName: "ellipsis").frame(width: 36, height: 42) }.accessibilityLabel("خيارات المستند")
            }
        }.padding(10).panel().buttonStyle(.plain)
        .task(id: url) {
            guard url.pathExtension == "pdf" else { return }
            let source = url
            let result = await Task.detached(priority: .utility) { () -> (UIImage?, Int) in
                let doc = PDFDocument(url: source)
                return (doc?.page(at: 0)?.thumbnail(of: CGSize(width: 200, height: 240), for: .cropBox), doc?.pageCount ?? 0)
            }.value
            if !Task.isCancelled { image = result.0; count = result.1 }
        }
    }
}
