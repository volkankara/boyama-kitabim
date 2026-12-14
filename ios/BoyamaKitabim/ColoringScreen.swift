import Photos
import SwiftUI

private let palette: [UInt32] = [
    0xE63743, 0xFF6B60, 0xFF821A, 0xFFAA66, 0xFFCB28, 0xE1E92F, 0x97D737, 0x41AA50,
    0x19774D, 0x67D9AB, 0x16BDB8, 0x007E99, 0x48B9F3, 0x3479ED, 0x233B85, 0x544EC9,
    0x923DCC, 0xBD8FE4, 0xDC359B, 0xF789B6, 0xC77984, 0x902E51, 0xFF9E00, 0x71C900,
    0x004EFF, 0xAD28EC, 0x855432, 0x849396,
    0x171C20, 0xFFFFFF, 0xFFEBDB, 0xFBD4B5, 0xEDBE9D, 0xD5A176, 0xBE865F, 0xA36F4E,
    0x80543D, 0x50352D,
]

struct ColoringScreen: View {
    @EnvironmentObject private var book: BookModel
    @ObservedObject var document: PaintDocument
    @State private var tool = PaintTool.fill
    @State private var tone = 0
    @State private var thickness = 1
    @State private var confirmLeave = false
    @State private var confirmClear = false

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                icon("arrow.left", "go_back") { confirmLeave = true }
                Spacer()
                icon("arrow.uturn.backward", "undo", enabled: document.canUndo, action: document.undo)
                icon("arrow.uturn.forward", "redo", enabled: document.canRedo, action: document.redo)
                icon("trash", "clear") { confirmClear = true }
                Button(t("done")) { book.path.append(.finish) }
                    .buttonStyle(BookButtonStyle())
                    .padding(.leading, 4)
            }
            .padding(.leading, 4)
            .padding(.trailing, 12)
            .frame(minHeight: 54)
            PaintCanvas(document: document, tool: tool, color: palette[tone], thickness: thickness)
            tools
            colours
        }
        .background(Theme.surface)
        .foregroundStyle(Theme.onSurface)
        .alert(t("confirm_leave"), isPresented: $confirmLeave) {
            Button(t("delete_painting"), role: .destructive) { book.leavePainting() }
            Button(t("cancel"), role: .cancel) {}
        }
        .alert(t("confirm_clear"), isPresented: $confirmClear) {
            Button(t("clear"), role: .destructive) { document.clear() }
            Button(t("cancel"), role: .cancel) {}
        }
    }

    private func icon(_ symbol: String, _ label: String, enabled: Bool = true, action: @escaping () -> Void) -> some View {
        Button(action: action) { Image(systemName: symbol).font(.title3).frame(width: 48, height: 48) }
            .accessibilityLabel(t(label))
            .disabled(!enabled)
            .opacity(enabled ? 1 : 0.35)
    }

    private var tools: some View {
        VStack(spacing: 4) {
            HStack(spacing: 6) {
                ForEach(PaintTool.allCases, id: \.self) { item in
                    let selected = tool == item
                    Button { tool = item } label: {
                        VStack(spacing: 2) {
                            Image(systemName: item.symbol)
                            Text(t(item.title)).font(.subheadline.weight(.medium))
                        }
                        .frame(maxWidth: .infinity, minHeight: 52)
                        .background(selected ? Theme.primaryContainer : Theme.surface, in: RoundedRectangle(cornerRadius: 12))
                        .overlay {
                            RoundedRectangle(cornerRadius: 12).strokeBorder(selected ? Theme.primary : Theme.outline)
                        }
                    }
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
            if tool != .fill {
                HStack {
                    ForEach(Array(["width_thin", "width_medium", "width_thick"].enumerated()), id: \.offset) { index, name in
                        let selected = thickness == index
                        Button(t(name)) { thickness = index }
                            .font(.subheadline.weight(.medium))
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .background(selected ? Theme.primaryContainer : .clear, in: Capsule())
                            .overlay { Capsule().strokeBorder(selected ? Theme.primary : Theme.outline) }
                            .accessibilityAddTraits(selected ? .isSelected : [])
                    }
                }
            }
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 4)
    }

    private var colours: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 0) {
                ForEach(palette.indices, id: \.self) { index in
                    Button { tone = index } label: {
                        ZStack {
                            if tone == index { Circle().strokeBorder(Theme.onSurface, lineWidth: 3).frame(width: 44, height: 44) }
                            Circle().fill(Color(hex: palette[index])).frame(width: 34, height: 34)
                                .overlay { Circle().strokeBorder(.black.opacity(0.2)) }
                        }
                        .frame(width: 48, height: 48)
                    }
                    .accessibilityLabel(Resources.palette.indices.contains(index) ? Resources.palette[index] : "")
                    .accessibilityAddTraits(tone == index ? .isSelected : [])
                }
            }
            .padding(.horizontal, 6)
            .padding(.vertical, 3)
        }
    }
}

private extension PaintTool {
    var title: String {
        switch self {
        case .fill: "tool_fill"
        case .brush: "tool_brush"
        case .eraser: "tool_eraser"
        }
    }

    var symbol: String {
        switch self {
        case .fill: "drop.fill"
        case .brush: "paintbrush.pointed.fill"
        case .eraser: "eraser.fill"
        }
    }
}

struct FinishScreen: View {
    @EnvironmentObject private var book: BookModel
    let document: PaintDocument
    @State private var image: UIImage?
    @State private var saving = false
    @State private var denied = false
    @State private var failed = false

    var body: some View {
        VStack(spacing: 0) {
            BookTopBar(title: t("finish_title"), enabled: !saving) { book.path.removeLast() }
            ZStack {
                Color.white
                if let image {
                    Image(uiImage: image).resizable().scaledToFit().accessibilityLabel(t("finished_art"))
                } else {
                    ProgressView()
                }
            }
            VStack(spacing: 10) {
                if denied {
                    Text(t("gallery_permission"))
                    Button(t("open_settings")) { openSettings() }.buttonStyle(BookButtonStyle(kind: .text))
                }
                if failed { Text(t("gallery_failed")).foregroundStyle(Theme.error) }
                Button { save() } label: {
                    Label(t("save_to_gallery"), systemImage: "photo.on.rectangle").frame(maxWidth: .infinity)
                }
                .buttonStyle(BookButtonStyle())
                .disabled(image == nil || saving)
                Button { book.finishPainting(saved: false) } label: { Text(t("skip_save")).frame(maxWidth: .infinity) }
                    .buttonStyle(BookButtonStyle(kind: .outlined))
                    .disabled(saving)
            }
            .padding(16)
        }
        .background(Theme.surface)
        .foregroundStyle(Theme.onSurface)
        .onAppear { image = document.merged() }
    }

    private func save() {
        guard let png = image?.pngData() else { return }
        saving = true
        denied = false
        failed = false
        Task {
            let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
            guard status == .authorized || status == .limited else {
                saving = false
                denied = true
                return
            }
            do {
                try await PHPhotoLibrary.shared().performChanges {
                    PHAssetCreationRequest.forAsset().addResource(with: .photo, data: png, options: nil)
                }
                book.finishPainting(saved: true)
            } catch {
                saving = false
                failed = true
            }
        }
    }
}

func openSettings() {
    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
}
