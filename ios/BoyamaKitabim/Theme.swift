import SwiftUI
import UIKit

extension UIColor {
    convenience init(hex: UInt32) {
        self.init(red: CGFloat(hex >> 16 & 0xFF) / 255, green: CGFloat(hex >> 8 & 0xFF) / 255,
                  blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
    }
}

extension Color {
    init(hex: UInt32) { self.init(UIColor(hex: hex)) }
}

/// The paper colour scheme of the Android app.
enum Theme {
    static let primary = adaptive(0x215F53, 0x98D5C2)
    static let onPrimary = adaptive(0xFFFFFF, 0x073B30)
    static let primaryContainer = adaptive(0xD7EFE3, 0x235246)
    static let onPrimaryContainer = adaptive(0x123C31, 0xD7EFE3)
    static let surface = adaptive(0xFFFBF5, 0x151C19)
    static let surfaceLow = adaptive(0xF1F1E8, 0x212B25)
    static let onSurface = adaptive(0x20302B, 0xE0E8DF)
    static let onSurfaceVariant = adaptive(0x50625A, 0xB9C9BD)
    static let outline = adaptive(0xC5CFC5, 0x46564B)
    static let error = adaptive(0xBA1A1A, 0xFFB4AB)

    private static func adaptive(_ light: UInt32, _ dark: UInt32) -> Color {
        Color(UIColor { $0.userInterfaceStyle == .dark ? UIColor(hex: dark) : UIColor(hex: light) })
    }
}

struct BookButtonStyle: ButtonStyle {
    enum Kind { case filled, tonal, outlined, text }
    var kind = Kind.filled
    var onDark = false

    func makeBody(configuration: Configuration) -> some View { Styled(style: self, configuration: configuration) }

    private struct Styled: View {
        let style: BookButtonStyle
        let configuration: Configuration
        @Environment(\.isEnabled) private var enabled

        var body: some View {
            let foreground: Color = switch style.kind {
            case .filled: Theme.onPrimary
            case .tonal: Theme.onPrimaryContainer
            case .outlined, .text: style.onDark ? .white : Theme.primary
            }
            let background: Color = switch style.kind {
            case .filled: Theme.primary
            case .tonal: Theme.primaryContainer
            case .outlined, .text: .clear
            }
            configuration.label
                .font(.body.weight(.semibold))
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .padding(.horizontal, 20)
                .frame(minHeight: 52)
                .foregroundStyle(foreground)
                .background(background, in: Capsule())
                .overlay {
                    if style.kind == .outlined {
                        Capsule().strokeBorder(style.onDark ? Color.white : Theme.outline, lineWidth: 1)
                    }
                }
                .contentShape(Capsule())
                .opacity(enabled ? (configuration.isPressed ? 0.75 : 1) : 0.4)
        }
    }
}

struct BookTopBar: View {
    var title: String?
    var enabled = true
    let onBack: () -> Void

    var body: some View {
        HStack(spacing: 4) {
            Button(action: onBack) {
                Image(systemName: "arrow.left").font(.title3).frame(width: 52, height: 52)
            }
            .accessibilityLabel(t("go_back"))
            .disabled(!enabled)
            if let title { Text(title).font(.title2.weight(.semibold)).accessibilityAddTraits(.isHeader) }
            Spacer()
        }
        .foregroundStyle(Theme.onSurface)
        .padding(.horizontal, 4)
    }
}
