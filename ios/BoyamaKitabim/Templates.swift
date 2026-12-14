import SwiftUI

enum TemplateCategory: String, CaseIterable, Hashable {
    case ANIMALS, NATURE, DINOSAURS, SPACE, VEHICLES

    var title: String { t("category_" + rawValue.lowercased()) }
    var pages: [ColoringTemplate] { Resources.catalog.filter { $0.category == rawValue } }

    var cover: Color {
        switch self {
        case .ANIMALS: Color(hex: 0xD8EFF7)
        case .NATURE: Color(hex: 0xFFE7BA)
        case .DINOSAURS: Color(hex: 0xD4EEDC)
        case .SPACE: Color(hex: 0xE7E1FA)
        case .VEHICLES: Color(hex: 0xFFDECF)
        }
    }
}

struct ColoringTemplate: Decodable, Identifiable, Hashable {
    let id: String
    let category: String
    let title: String
    let drawing: String
    let detailed: Bool

    var vector: VectorDrawable? {
        Resources.url(drawing, "xml", in: "templates").flatMap(VectorDrawable.init(contentsOf:))
    }

    private static let thumbnails = NSCache<NSString, UIImage>()

    /// The drawing on white paper, three quarters as wide as it is tall.
    var thumbnail: UIImage? {
        if let cached = Self.thumbnails.object(forKey: id as NSString) { return cached }
        guard let vector else { return nil }
        let size = CGSize(width: 300, height: 400)
        let image = UIGraphicsImageRenderer(size: size).image { renderer in
            UIColor.white.setFill()
            renderer.fill(CGRect(origin: .zero, size: size))
            vector.draw(in: renderer.cgContext, size: size)
        }
        Self.thumbnails.setObject(image, forKey: id as NSString)
        return image
    }
}

struct TemplateLibraryScreen: View {
    @EnvironmentObject private var book: BookModel
    let category: TemplateCategory?
    @State private var detailed = false
    @State private var failed = false

    var body: some View {
        VStack(spacing: 0) {
            BookTopBar(title: category?.title ?? t("template_library")) { book.path.removeLast() }
            if category != nil {
                Picker("", selection: $detailed) {
                    Text(t("template_simple")).tag(false)
                    Text(t("template_detailed")).tag(true)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.bottom, 8)
            }
            ScrollView {
                if let category {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 148), spacing: 12)], spacing: 12) {
                        ForEach(category.pages.filter { $0.detailed == detailed }) { page in
                            Button { open(page) } label: { PageCard(page: page) }
                        }
                    }
                    .padding(EdgeInsets(top: 6, leading: 16, bottom: 20, trailing: 16))
                } else {
                    LazyVStack(spacing: 12) {
                        ForEach(TemplateCategory.allCases, id: \.self) { item in
                            Button { book.path.append(.category(item)) } label: { CategoryCard(category: item) }
                        }
                    }
                    .padding(EdgeInsets(top: 6, leading: 16, bottom: 20, trailing: 16))
                }
            }
        }
        .foregroundStyle(Theme.onSurface)
        .background(Theme.surface)
        .alert(t("template_open_failed"), isPresented: $failed) {}
    }

    private func open(_ page: ColoringTemplate) {
        if let drawing = page.vector.flatMap(ColoringPage.init(template:)) {
            book.paint(drawing, fromPhoto: false)
        } else {
            failed = true
        }
    }
}

private struct CategoryCard: View {
    let category: TemplateCategory

    var body: some View {
        HStack(spacing: 15) {
            if let cover = category.pages.first?.thumbnail {
                Image(uiImage: cover).resizable().scaledToFill()
                    .frame(width: 92, height: 92)
                    .clipShape(RoundedRectangle(cornerRadius: 14))
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(category.title).font(.title2.weight(.semibold))
                Text(String(format: t("template_page_count"), category.pages.count)).font(.subheadline)
            }
            Spacer()
        }
        .padding(12)
        .frame(minHeight: 112)
        .foregroundStyle(Color(hex: 0x213931))
        .background(category.cover, in: RoundedRectangle(cornerRadius: 20))
    }
}

private struct PageCard: View {
    let page: ColoringTemplate

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                Color.white
                if let image = page.thumbnail { Image(uiImage: image).resizable().scaledToFit() }
            }
            .aspectRatio(0.94, contentMode: .fit)
            Text(page.title)
                .font(.headline)
                .multilineTextAlignment(.leading)
                .lineLimit(2, reservesSpace: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(Theme.surfaceLow)
        }
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .overlay { RoundedRectangle(cornerRadius: 18).strokeBorder(Theme.outline) }
    }
}
