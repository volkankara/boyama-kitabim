import SwiftUI
import UIKit

struct PaintCanvas: UIViewRepresentable {
    @ObservedObject var document: PaintDocument
    let tool: PaintTool
    let color: UInt32
    let thickness: Int

    func makeUIView(context: Context) -> PaintCanvasView { PaintCanvasView() }

    func updateUIView(_ view: PaintCanvasView, context: Context) {
        view.document = document
        view.tool = tool
        view.color = color
        view.thickness = thickness
        view.setNeedsDisplay()
    }
}

/// One finger fills or draws. Two fingers zoom up to eight times and move the page.
final class PaintCanvasView: UIView {
    var document: PaintDocument?
    var tool = PaintTool.fill
    var color: UInt32 = 0
    var thickness = 1

    private var zoom: CGFloat = 1
    private var origin = CGPoint.zero
    private var stroke: [CGPoint] = []
    private var finger: UITouch?
    private var pinchCentre = CGPoint.zero

    override init(frame: CGRect) {
        super.init(frame: frame)
        backgroundColor = UIColor(Theme.surfaceLow)
        contentMode = .redraw
        isMultipleTouchEnabled = true
        isAccessibilityElement = true
        accessibilityLabel = t("paint_area")
        addGestureRecognizer(UIPinchGestureRecognizer(target: self, action: #selector(pinch)))
    }

    required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

    private var scale: CGFloat {
        guard let document, bounds.width > 0, bounds.height > 0 else { return 1 }
        return min(bounds.width / CGFloat(document.width), bounds.height / CGFloat(document.height)) * zoom
    }

    private var strokeWidth: CGFloat {
        CGFloat(document?.width ?? 0) * [0.008, 0.022, 0.047][min(max(thickness, 0), 2)]
    }

    /// Centres a page that fits and keeps a zoomed page against the edges.
    private func page() -> CGRect {
        guard let document else { return .zero }
        let size = CGSize(width: CGFloat(document.width) * scale, height: CGFloat(document.height) * scale)
        func place(_ value: CGFloat, _ available: CGFloat, _ extent: CGFloat) -> CGFloat {
            extent <= available ? (available - extent) / 2 : min(max(value, available - extent), 0)
        }
        origin = CGPoint(x: place(origin.x, bounds.width, size.width), y: place(origin.y, bounds.height, size.height))
        return CGRect(origin: origin, size: size)
    }

    private func pagePoint(_ touch: UITouch) -> CGPoint {
        let frame = page(), location = touch.location(in: self)
        return CGPoint(x: (location.x - frame.minX) / scale, y: (location.y - frame.minY) / scale)
    }

    override func draw(_ rect: CGRect) {
        guard let document, let context = UIGraphicsGetCurrentContext() else { return }
        let frame = page()
        UIColor.white.setFill()
        context.fill(frame)
        if let colors = document.colors { UIImage(cgImage: colors).draw(in: frame) }
        if !stroke.isEmpty {
            context.saveGState()
            context.clip(to: frame)
            context.translateBy(x: frame.minX, y: frame.minY)
            context.scaleBy(x: scale, y: scale)
            context.setLineCap(.round)
            context.setLineJoin(.round)
            let preview = tool == .eraser ? UIColor.white : UIColor(hex: color)
            drawStroke(stroke, width: strokeWidth, color: preview.cgColor, in: context)
            context.restoreGState()
        }
        UIImage(cgImage: document.lines).draw(in: frame)
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard finger == nil, event?.allTouches?.count == 1, let touch = touches.first else {
            cancelStroke()
            return
        }
        finger = touch
        stroke = tool == .fill ? [] : [pagePoint(touch)]
        setNeedsDisplay()
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let finger, touches.contains(finger), tool != .fill else { return }
        stroke.append(pagePoint(finger))
        setNeedsDisplay()
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let finger, touches.contains(finger), let document else { return }
        let point = pagePoint(finger)
        self.finger = nil
        if tool == .fill {
            document.fill(x: Int(point.x.rounded(.down)), y: Int(point.y.rounded(.down)), color: color)
        } else {
            document.stroke(stroke, width: strokeWidth, color: color, erase: tool == .eraser)
        }
        stroke = []
        setNeedsDisplay()
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) { cancelStroke() }

    private func cancelStroke() {
        finger = nil
        stroke = []
        setNeedsDisplay()
    }

    @objc private func pinch(_ gesture: UIPinchGestureRecognizer) {
        guard gesture.numberOfTouches >= 2 || gesture.state == .ended else { return }
        let centre = gesture.location(in: self)
        if gesture.state == .began {
            cancelStroke()
        } else if gesture.state == .changed {
            let before = scale
            zoom = min(max(zoom * gesture.scale, 1), 8)
            let ratio = scale / before
            // The page point under the fingers stays under them while they zoom and move.
            origin = CGPoint(x: centre.x - (pinchCentre.x - origin.x) * ratio,
                             y: centre.y - (pinchCentre.y - origin.y) * ratio)
            setNeedsDisplay()
        }
        gesture.scale = 1
        pinchCentre = centre
    }
}
