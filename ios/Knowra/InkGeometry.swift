import UIKit
#if KNOWRA_NATIVE
import KnowraCore
#endif

enum DrawingShape: String, CaseIterable {
    case line = "LINE", rectangle = "RECTANGLE", triangle = "TRIANGLE", ellipse = "ELLIPSE"
    var label: String {
        switch self {
        case .line: return "مسطرة"
        case .rectangle: return "مستطيل"
        case .triangle: return "مثلث"
        case .ellipse: return "دائرة"
        }
    }

    func path(from start: CGPoint, to end: CGPoint, on box: CGRect) -> UIBezierPath {
        let path = UIBezierPath()
        #if KNOWRA_NATIVE
        guard box.width > 0, box.height > 0 else { return path }
        func normalized(_ point: CGPoint) -> NormalizedStrokePoint {
            NormalizedStrokePoint(x: Float((point.x - box.minX) / box.width),
                                  y: Float((box.maxY - point.y) / box.height), pressure: 1, tilt: 0)
        }
        let kind: ShapeToolKind
        switch self {
        case .line: kind = .line
        case .triangle: kind = .triangle
        case .rectangle: kind = .rectangle
        case .ellipse: kind = .ellipse
        }
        let points = ShapeRecognitionEngine.shared.generateShapePoints(
            kind: kind,
            start: normalized(start), end: normalized(end), pageAspectRatio: Float(box.width / box.height))
        for (index, point) in points.enumerated() {
            let p = CGPoint(x: box.minX + CGFloat(point.x) * box.width, y: box.maxY - CGFloat(point.y) * box.height)
            if index == 0 { path.move(to: p) } else { path.addLine(to: p) }
        }
        #else
        let rect = CGRect(x: min(start.x, end.x), y: min(start.y, end.y), width: abs(end.x - start.x), height: abs(end.y - start.y))
        switch self {
        case .line: path.move(to: start); path.addLine(to: end)
        case .rectangle: return UIBezierPath(rect: rect)
        case .ellipse: return UIBezierPath(ovalIn: rect)
        case .triangle:
            path.move(to: CGPoint(x: rect.midX, y: rect.maxY))
            path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
            path.addLine(to: CGPoint(x: rect.minX, y: rect.minY))
            path.close()
        }
        #endif
        return path
    }
}
