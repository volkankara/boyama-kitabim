import SwiftUI

enum Route: Hashable {
    case templates, category(TemplateCategory), conversion, coloring, finish
}

struct Photo {
    let jpeg: Data
    let image: UIImage
    let fromGallery: Bool

    /// An upright JPEG copy whose longer edge is at most 1536 pixels, as on Android.
    init?(data: Data, fromGallery: Bool) {
        guard let source = UIImage(data: data), source.size.width > 0, source.size.height > 0 else { return nil }
        let scale = min(1, 1536 / max(source.size.width, source.size.height) / source.scale)
        let size = CGSize(width: max(1, (source.size.width * source.scale * scale).rounded()),
                          height: max(1, (source.size.height * source.scale * scale).rounded()))
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = true
        let upright = UIGraphicsImageRenderer(size: size, format: format).image { renderer in
            UIColor.white.setFill()
            renderer.fill(CGRect(origin: .zero, size: size))
            source.draw(in: CGRect(origin: .zero, size: size))
        }
        guard let jpeg = upright.jpegData(compressionQuality: 0.9) else { return nil }
        self.jpeg = jpeg
        image = upright
        self.fromGallery = fromGallery
    }
}

enum ConversionState {
    case loading
    case failed(ConversionProblem)
    case ready(ColoringPage, UIImage)
}

@MainActor
final class BookModel: ObservableObject {
    @Published var path: [Route] = []
    @Published var photo: Photo?
    @Published var preparing = false
    @Published var notice: String?
    @Published var conversion = ConversionState.loading
    @Published var document: PaintDocument?
    @Published var toast: String?
    private var paintingPhoto = false
    private var conversionTask: Task<Void, Never>?

    func importPhoto(_ data: Data?, fromGallery: Bool) {
        preparing = true
        notice = nil
        Task {
            let photo = await Task.detached { data.flatMap { Photo(data: $0, fromGallery: fromGallery) } }.value
            preparing = false
            if let photo { self.photo = photo } else { notice = fromGallery ? "gallery_import_failed" : "capture_failed" }
        }
    }

    func discardPhoto() {
        conversionTask?.cancel()
        photo = nil
        notice = nil
    }

    func convert() {
        guard let jpeg = photo?.jpeg else { return }
        conversionTask?.cancel()
        conversion = .loading
        conversionTask = Task {
            do {
                let png = try await ServerConverter.shared.convert(jpeg: jpeg)
                let page = await Task.detached { ColoringPage(png: png) }.value
                guard !Task.isCancelled else { return }
                if let page, let preview = page.image(paper: true) {
                    conversion = .ready(page, UIImage(cgImage: preview))
                } else {
                    conversion = .failed(.invalidImage)
                }
            } catch let problem as ConversionProblem {
                if !Task.isCancelled { conversion = .failed(problem) }
            } catch {}
        }
    }

    func cancelConversion() {
        conversionTask?.cancel()
        path.removeAll { $0 == .conversion }
    }

    func paint(_ page: ColoringPage, fromPhoto: Bool) {
        guard let document = PaintDocument(page: page) else {
            notice = "template_open_failed"
            return
        }
        self.document = document
        paintingPhoto = fromPhoto
        path.append(.coloring)
    }

    /// Deletes the painting and returns to the drawing or to the template list.
    func leavePainting() {
        path.removeAll { $0 == .coloring || $0 == .finish }
        document = nil
    }

    func finishPainting(saved: Bool) {
        path = []
        document = nil
        if paintingPhoto { discardPhoto() }
        if saved { toast = "saved" }
    }
}
