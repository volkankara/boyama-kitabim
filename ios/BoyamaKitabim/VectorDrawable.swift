import CoreGraphics
import Foundation

/// Draws the Android vector drawings of the template library.
final class VectorDrawable: NSObject, XMLParserDelegate {
    private indirect enum Node {
        case group(CGAffineTransform, [Node])
        case path(CGPath, fill: CGColor?, stroke: CGColor?, width: CGFloat)
    }

    private(set) var viewport = CGSize(width: 1, height: 1)
    private var open: [(CGAffineTransform, [Node])] = [(.identity, [])]

    init?(contentsOf url: URL) {
        super.init()
        guard let parser = XMLParser(contentsOf: url) else { return nil }
        parser.delegate = self
        guard parser.parse(), open.count == 1 else { return nil }
    }

    /// Expects a context whose origin is the top left corner.
    func draw(in context: CGContext, size: CGSize) {
        context.saveGState()
        context.scaleBy(x: size.width / viewport.width, y: size.height / viewport.height)
        context.setLineCap(.round)
        context.setLineJoin(.round)
        draw(open[0].1, in: context)
        context.restoreGState()
    }

    private func draw(_ nodes: [Node], in context: CGContext) {
        for node in nodes {
            switch node {
            case let .group(transform, children):
                context.saveGState()
                context.concatenate(transform)
                draw(children, in: context)
                context.restoreGState()
            case let .path(path, fill, stroke, width):
                if let fill {
                    context.addPath(path)
                    context.setFillColor(fill)
                    context.fillPath()
                }
                if let stroke, width > 0 {
                    context.addPath(path)
                    context.setStrokeColor(stroke)
                    context.setLineWidth(width)
                    context.strokePath()
                }
            }
        }
    }

    func parser(_ parser: XMLParser, didStartElement name: String, namespaceURI: String?, qualifiedName: String?,
                attributes: [String: String]) {
        func number(_ key: String, _ fallback: CGFloat = 0) -> CGFloat {
            attributes["android:" + key].flatMap(Double.init).map { CGFloat($0) } ?? fallback
        }
        switch name {
        case "vector":
            viewport = CGSize(width: number("viewportWidth", 1), height: number("viewportHeight", 1))
        case "group":
            let pivot = CGPoint(x: number("pivotX"), y: number("pivotY"))
            let transform = CGAffineTransform(translationX: -pivot.x, y: -pivot.y)
                .concatenating(CGAffineTransform(scaleX: number("scaleX", 1), y: number("scaleY", 1)))
                .concatenating(CGAffineTransform(rotationAngle: number("rotation") * .pi / 180))
                .concatenating(CGAffineTransform(translationX: number("translateX") + pivot.x,
                                                 y: number("translateY") + pivot.y))
            open.append((transform, []))
        case "path":
            let path = pathFrom(attributes["android:pathData"] ?? "")
            open[open.count - 1].1.append(.path(path, fill: color(attributes["android:fillColor"]),
                                                stroke: color(attributes["android:strokeColor"]),
                                                width: number("strokeWidth")))
        default:
            break
        }
    }

    func parser(_ parser: XMLParser, didEndElement name: String, namespaceURI: String?, qualifiedName: String?) {
        guard name == "group", open.count > 1 else { return }
        let (transform, children) = open.removeLast()
        open[open.count - 1].1.append(.group(transform, children))
    }

    private func color(_ text: String?) -> CGColor? {
        guard let text, text.hasPrefix("#"), var value = UInt32(text.dropFirst(), radix: 16) else { return nil }
        if text.count <= 7 { value |= 0xFF00_0000 }
        return CGColor(srgbRed: CGFloat(value >> 16 & 0xFF) / 255, green: CGFloat(value >> 8 & 0xFF) / 255,
                       blue: CGFloat(value & 0xFF) / 255, alpha: CGFloat(value >> 24) / 255)
    }
}

/// Builds a path from SVG path data, the format Android uses for `pathData`.
func pathFrom(_ data: String) -> CGPath {
    let path = CGMutablePath()
    let text = Array(data.utf8)
    var index = 0
    var command: UInt8 = 0
    var current = CGPoint.zero
    var start = CGPoint.zero
    var control: CGPoint?

    func skipSeparators() {
        while index < text.count, text[index] == 32 || text[index] == 44 || (9...13).contains(text[index]) { index += 1 }
    }
    func number() -> CGFloat? {
        skipSeparators()
        let from = index
        if index < text.count, text[index] == 45 || text[index] == 43 { index += 1 }
        var dot = false
        while index < text.count {
            let c = text[index]
            if (48...57).contains(c) { index += 1 }
            else if c == 46, !dot { dot = true; index += 1 }
            else if c == 101 || c == 69 {
                index += 1
                if index < text.count, text[index] == 45 || text[index] == 43 { index += 1 }
            } else { break }
        }
        guard index > from, let value = Double(String(decoding: text[from..<index], as: UTF8.self)) else { return nil }
        return CGFloat(value)
    }
    func flag() -> Bool? {
        skipSeparators()
        guard index < text.count, text[index] == 48 || text[index] == 49 else { return nil }
        index += 1
        return text[index - 1] == 49
    }
    func point(_ relative: Bool) -> CGPoint? {
        guard let x = number(), let y = number() else { return nil }
        return relative ? CGPoint(x: current.x + x, y: current.y + y) : CGPoint(x: x, y: y)
    }

    while true {
        skipSeparators()
        guard index < text.count else { break }
        if (65...90).contains(text[index]) || (97...122).contains(text[index]) {
            command = text[index]
            index += 1
        } else if command == 0 { break }
        let relative = command >= 97
        var nextControl: CGPoint?
        switch command | 32 {
        case UInt8(ascii: "m"):
            guard let p = point(relative) else { return path }
            path.move(to: p)
            current = p; start = p
            command = relative ? UInt8(ascii: "l") : UInt8(ascii: "L")
        case UInt8(ascii: "l"):
            guard let p = point(relative) else { return path }
            path.addLine(to: p); current = p
        case UInt8(ascii: "h"):
            guard let x = number() else { return path }
            current.x = relative ? current.x + x : x
            path.addLine(to: current)
        case UInt8(ascii: "v"):
            guard let y = number() else { return path }
            current.y = relative ? current.y + y : y
            path.addLine(to: current)
        case UInt8(ascii: "c"):
            guard let a = point(relative), let b = point(relative), let p = point(relative) else { return path }
            path.addCurve(to: p, control1: a, control2: b)
            nextControl = b; current = p
        case UInt8(ascii: "s"):
            let a = control.map { CGPoint(x: 2 * current.x - $0.x, y: 2 * current.y - $0.y) } ?? current
            guard let b = point(relative), let p = point(relative) else { return path }
            path.addCurve(to: p, control1: a, control2: b)
            nextControl = b; current = p
        case UInt8(ascii: "q"):
            guard let a = point(relative), let p = point(relative) else { return path }
            path.addQuadCurve(to: p, control: a)
            nextControl = a; current = p
        case UInt8(ascii: "t"):
            let a = control.map { CGPoint(x: 2 * current.x - $0.x, y: 2 * current.y - $0.y) } ?? current
            guard let p = point(relative) else { return path }
            path.addQuadCurve(to: p, control: a)
            nextControl = a; current = p
        case UInt8(ascii: "a"):
            guard let rx = number(), let ry = number(), let rotation = number(), let large = flag(), let sweep = flag(),
                  let p = point(relative) else { return path }
            addArc(to: path, from: current, to: p, rx: abs(rx), ry: abs(ry), rotation: rotation * .pi / 180,
                   large: large, sweep: sweep)
            current = p
        case UInt8(ascii: "z"):
            path.closeSubpath()
            current = start
            command = 0
        default:
            return path
        }
        control = nextControl
    }
    return path
}

/// Endpoint to centre conversion from the SVG implementation notes.
private func addArc(to path: CGMutablePath, from p0: CGPoint, to p1: CGPoint, rx: CGFloat, ry: CGFloat,
                    rotation: CGFloat, large: Bool, sweep: Bool) {
    if p0 == p1 { return }
    if rx == 0 || ry == 0 { path.addLine(to: p1); return }
    var rx = rx, ry = ry
    let cosR = cos(rotation), sinR = sin(rotation)
    let dx = (p0.x - p1.x) / 2, dy = (p0.y - p1.y) / 2
    let x = cosR * dx + sinR * dy, y = -sinR * dx + cosR * dy
    let excess = x * x / (rx * rx) + y * y / (ry * ry)
    if excess > 1 { rx *= sqrt(excess); ry *= sqrt(excess) }
    let numerator = rx * rx * ry * ry - rx * rx * y * y - ry * ry * x * x
    let denominator = rx * rx * y * y + ry * ry * x * x
    let factor = (large == sweep ? -1 : 1) * sqrt(max(0, numerator / denominator))
    let cx = factor * rx * y / ry, cy = -factor * ry * x / rx
    let centre = CGPoint(x: cosR * cx - sinR * cy + (p0.x + p1.x) / 2, y: sinR * cx + cosR * cy + (p0.y + p1.y) / 2)
    let from = atan2((y - cy) / ry, (x - cx) / rx)
    var delta = atan2((-y - cy) / ry, (-x - cx) / rx) - from
    if sweep, delta < 0 { delta += 2 * .pi }
    if !sweep, delta > 0 { delta -= 2 * .pi }
    let ellipse = CGAffineTransform(scaleX: rx, y: ry)
        .concatenating(CGAffineTransform(rotationAngle: rotation))
        .concatenating(CGAffineTransform(translationX: centre.x, y: centre.y))
    path.addArc(center: .zero, radius: 1, startAngle: from, endAngle: from + delta, clockwise: delta < 0,
                transform: ellipse)
}
