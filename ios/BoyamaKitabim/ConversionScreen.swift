import SwiftUI

struct ConversionScreen: View {
    @EnvironmentObject private var book: BookModel

    var body: some View {
        VStack(spacing: 0) {
            BookTopBar(onBack: book.cancelConversion)
            switch book.conversion {
            case let .ready(page, drawing): ready(page, drawing)
            case let .failed(problem): centred { failed(problem) }
            case .loading:
                centred {
                    ProgressView().controlSize(.large)
                    Text(t("conversion_loading"))
                }
            }
        }
        .foregroundStyle(Theme.onSurface)
        .background(Theme.surface)
    }

    private func centred(@ViewBuilder content: () -> some View) -> some View {
        VStack(spacing: 20) {
            Spacer()
            Text(t("conversion_title")).font(.title.weight(.semibold))
            content()
            Spacer()
        }
        .multilineTextAlignment(.center)
        .padding(24)
        .frame(maxWidth: 440)
    }

    private var newPhotoButton: some View {
        Button {
            book.cancelConversion()
            book.discardPhoto()
        } label: {
            Text(t(book.photo?.fromGallery == true ? "back_to_photo_selection" : "new_photo")).frame(maxWidth: .infinity)
        }
        .buttonStyle(BookButtonStyle(kind: .outlined))
    }

    @ViewBuilder private func failed(_ problem: ConversionProblem) -> some View {
        Text(t(problem.message))
        Button(action: book.convert) { Text(t("try_again")).frame(maxWidth: .infinity) }.buttonStyle(BookButtonStyle())
        newPhotoButton
    }

    private func ready(_ page: ColoringPage, _ drawing: UIImage) -> some View {
        VStack(spacing: 12) {
            Text(t("comparison_ready")).font(.title2.weight(.semibold)).accessibilityAddTraits(.isHeader)
            HStack(alignment: .top, spacing: 12) {
                if let photo = book.photo { sheet(photo.image, "comparison_original").frame(maxWidth: 110) }
                sheet(drawing, "comparison_drawing")
            }
            .frame(maxHeight: .infinity)
            Button { book.paint(page, fromPhoto: true) } label: { Text(t("open_coloring")).frame(maxWidth: .infinity) }
                .buttonStyle(BookButtonStyle())
            newPhotoButton
        }
        .padding(16)
    }

    private func sheet(_ image: UIImage, _ caption: String) -> some View {
        VStack(spacing: 6) {
            Image(uiImage: image).resizable().scaledToFit()
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .overlay { RoundedRectangle(cornerRadius: 12).strokeBorder(Theme.outline) }
            Text(t(caption)).font(.footnote).foregroundStyle(Theme.onSurfaceVariant)
        }
    }
}
