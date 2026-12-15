import UIKit

private let undoLimit = 32
private let inkThreshold = 160

private func bitmap(_ width: Int, _ height: Int) -> CGContext? {
    CGContext(data: nil, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
              space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
}

/// A black and white drawing whose black pixels are the walls of the areas to colour.
struct ColoringPage {
    let width: Int
    let height: Int
    let ink: [Bool]

    /// Same rule as the Android app: luma below 160 on a white sheet is ink.
    init?(width: Int, height: Int, draw: (CGContext) -> Void) {
        guard width > 0, height > 0, let context = bitmap(width, height), let data = context.data else { return nil }
        context.setFillColor(UIColor.white.cgColor)
        context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        draw(context)
        let pixels = data.bindMemory(to: UInt8.self, capacity: width * height * 4)
        self.width = width
        self.height = height
        ink = (0..<width * height).map { i in
            (299 * Int(pixels[i * 4]) + 587 * Int(pixels[i * 4 + 1]) + 114 * Int(pixels[i * 4 + 2]) + 500) / 1000
                < inkThreshold
        }
    }

    init?(png: Data) {
        guard let image = UIImage(data: png)?.cgImage else { return nil }
        var scale = 1
        while image.width / scale * (image.height / scale) > 2 * 1024 * 1024 { scale *= 2 }
        let size = CGRect(x: 0, y: 0, width: image.width / scale, height: image.height / scale)
        self.init(width: Int(size.width), height: Int(size.height)) { $0.draw(image, in: size) }
    }

    init?(template: VectorDrawable) {
        self.init(width: 768, height: 1024) { context in
            context.translateBy(x: 0, y: 1024)
            context.scaleBy(x: 1, y: -1)
            template.draw(in: context, size: CGSize(width: 768, height: 1024))
        }
    }

    /// Black lines; the paper is white for a preview and transparent for the layer above the colours.
    func image(paper: Bool) -> CGImage? {
        guard let context = bitmap(width, height), let data = context.data else { return nil }
        let pixels = data.bindMemory(to: UInt32.self, capacity: width * height)
        let blank: UInt32 = paper ? 0xFFFF_FFFF : 0
        for i in 0..<width * height { pixels[i] = ink[i] ? 0xFF00_0000 : blank }
        return context.makeImage()
    }
}

enum PaintTool: CaseIterable {
    case fill, brush, eraser
}

/// Colours under a line drawing, with tap to fill, strokes and an undo history.
final class PaintDocument: ObservableObject {
    let width: Int
    let height: Int
    let lines: CGImage
    private let walls: [Bool]
    private let context: CGContext
    private var history: [Data] = []
    private var cursor = 0
    @Published private(set) var revision = 0

    var canUndo: Bool { cursor > 0 }
    var canRedo: Bool { cursor + 1 < history.count }
    var colors: CGImage? { context.makeImage() }

    init?(page: ColoringPage) {
        guard let lines = page.image(paper: false), let context = bitmap(page.width, page.height) else { return nil }
        width = page.width
        height = page.height
        self.lines = lines
        self.context = context
        walls = sealInkGaps(page.ink, width: width, height: height)
        // Edits use the pixel coordinates of the page, whose first row is at the top.
        context.translateBy(x: 0, y: CGFloat(height))
        context.scaleBy(x: 1, y: -1)
        context.setLineCap(.round)
        context.setLineJoin(.round)
        history = [snapshot()]
    }

    private var pixels: UnsafeMutablePointer<UInt32> {
        context.data!.bindMemory(to: UInt32.self, capacity: width * height)
    }

    private func snapshot() -> Data {
        let raw = NSData(bytes: context.data, length: width * height * 4)
        return ((try? raw.compressed(using: .lzfse)) ?? raw) as Data
    }

    private func commit() {
        history = Array((history.prefix(cursor + 1) + [snapshot()]).suffix(undoLimit + 1))
        cursor = history.count - 1
        revision += 1
    }

    func fill(x: Int, y: Int, color: UInt32) {
        guard let seed = openPixel(nearX: x, y: y) else { return }
        // The bitmap stores red first, so 0xRRGGBB becomes an opaque 0xAABBGGRR word.
        let pixel = 0xFF00_0000 | (color & 0xFF) << 16 | (color & 0xFF00) | (color >> 16 & 0xFF)
        if scanlineFill(pixels, walls: walls, width: width, height: height, seed: seed, color: pixel) { commit() }
    }

    /// A tap on a line colours the area next to it.
    private func openPixel(nearX x: Int, y: Int) -> Int? {
        guard x >= 0, x < width, y >= 0, y < height else { return nil }
        if !walls[y * width + x] { return y * width + x }
        var best: (distance: Int, pixel: Int)?
        for ny in max(0, y - 4)...min(height - 1, y + 4) {
            for nx in max(0, x - 4)...min(width - 1, x + 4) where !walls[ny * width + nx] {
                let distance = (nx - x) * (nx - x) + (ny - y) * (ny - y)
                if distance < best?.distance ?? .max { best = (distance, ny * width + nx) }
            }
        }
        return best?.pixel
    }

    func stroke(_ points: [CGPoint], width: CGFloat, color: UInt32, erase: Bool) {
        guard !points.isEmpty else { return }
        context.setBlendMode(erase ? .clear : .normal)
        drawStroke(points, width: width, color: UIColor(hex: color).cgColor, in: context)
        context.setBlendMode(.normal)
        commit()
    }

    func clear() {
        pixels.update(repeating: 0, count: width * height)
        commit()
    }

    func undo() { step(-1) }
    func redo() { step(1) }

    private func step(_ delta: Int) {
        let next = cursor + delta
        guard history.indices.contains(next) else { return }
        let stored = history[next] as NSData
        let raw = (try? stored.decompressed(using: .lzfse)) ?? stored
        guard raw.length == width * height * 4 else { return }
        raw.getBytes(context.data!, length: raw.length)
        cursor = next
        revision += 1
    }

    func merged() -> UIImage {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let bounds = CGRect(x: 0, y: 0, width: width, height: height)
        return UIGraphicsImageRenderer(bounds: bounds, format: format).image { renderer in
            UIColor.white.setFill()
            renderer.fill(bounds)
            if let colors { UIImage(cgImage: colors).draw(in: bounds) }
            UIImage(cgImage: lines).draw(in: bounds)
        }
    }
}

func drawStroke(_ points: [CGPoint], width: CGFloat, color: CGColor, in context: CGContext) {
    guard let first = points.first else { return }
    if points.count == 1 {
        context.setFillColor(color)
        context.fillEllipse(in: CGRect(x: first.x - width / 2, y: first.y - width / 2, width: width, height: width))
    } else {
        context.setStrokeColor(color)
        context.setLineWidth(width)
        context.beginPath()
        context.addLines(between: points)
        context.strokePath()
    }
}

/// Completes short breaks in horizontal, vertical and diagonal pen strokes without widening a wall.
func sealInkGaps(_ ink: [Bool], width: Int, height: Int, gap: Int = 2) -> [Bool] {
    var sealed = ink
    for i in ink.indices where ink[i] {
        let x = i % width, y = i / width
        for (dx, dy) in [(1, 0), (0, 1), (1, 1), (-1, 1)] {
            let step = dy * width + dx
            for k in 1...gap + 1 {
                guard (0..<width).contains(x + k * dx), y + k * dy < height else { break }
                guard ink[i + k * step] else { continue }
                for distance in 1..<k { sealed[i + distance * step] = true }
                break
            }
        }
    }
    return sealed
}

/// The walls alone define an area, so brush marks inside it are recoloured as well.
func scanlineFill(_ pixels: UnsafeMutablePointer<UInt32>, walls: [Bool], width: Int, height: Int, seed: Int,
                  color: UInt32) -> Bool {
    var seen = walls
    var seeds = [seed]
    var changed = false
    let count = width * height
    while let seed = seeds.popLast() {
        if seen[seed] { continue }
        let rowStart = seed / width * width
        let rowEnd = rowStart + width
        var left = seed, right = seed + 1
        while left > rowStart, !seen[left - 1] { left -= 1 }
        while right < rowEnd, !seen[right] { right += 1 }
        for i in left..<right {
            if pixels[i] != color { changed = true; pixels[i] = color }
            seen[i] = true
        }
        func enqueueRuns(_ start: Int, _ end: Int) {
            var p = start
            while p < end {
                while p < end, seen[p] { p += 1 }
                if p == end { break }
                seeds.append(p)
                repeat { p += 1 } while p < end && !seen[p]
            }
        }
        if rowStart > 0 { enqueueRuns(left - width, right - width) }
        if rowEnd < count { enqueueRuns(left + width, right + width) }
    }
    return changed
}
