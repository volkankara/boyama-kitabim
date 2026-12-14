import SwiftUI

@main
struct BoyamaKitabimApp: App {
    var body: some Scene {
        WindowGroup {
            ConsentGate { BookRoot() }
                .tint(Theme.primary)
        }
    }
}

/// The photo leaves the phone in this version, so the first launch says where it goes.
struct ConsentGate<Content: View>: View {
    @AppStorage(Resources.localServer ? "photo_consent.local.v1" : "photo_consent.server.v2") private var accepted = false
    @ViewBuilder let content: () -> Content

    var body: some View {
        if accepted {
            content()
        } else {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Image(systemName: "book.pages.fill")
                        .font(.system(size: 40))
                        .foregroundStyle(Theme.onPrimary)
                        .frame(width: 80, height: 80)
                        .background(Theme.primary, in: RoundedRectangle(cornerRadius: 16))
                        .accessibilityHidden(true)
                    Text(t("app_name")).font(.largeTitle.weight(.semibold))
                    Text(t(Resources.localServer ? "consent_local" : "consent_server")).font(.body)
                    Button { accepted = true } label: { Text(t("consent_accept")).frame(maxWidth: .infinity) }
                        .buttonStyle(BookButtonStyle())
                }
                .padding(28)
                .frame(maxWidth: 440)
                .frame(maxWidth: .infinity)
            }
            .scrollBounceBehavior(.basedOnSize)
            .defaultScrollAnchor(.center)
            .foregroundStyle(Theme.onSurface)
            .background(Theme.surface)
        }
    }
}

struct BookRoot: View {
    @StateObject private var book = BookModel()

    var body: some View {
        NavigationStack(path: $book.path) {
            CameraScreen()
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: Route.self) { route in
                    Group {
                        switch route {
                        case .templates: TemplateLibraryScreen(category: nil)
                        case let .category(category): TemplateLibraryScreen(category: category)
                        case .conversion: ConversionScreen()
                        case .coloring: if let document = book.document { ColoringScreen(document: document) }
                        case .finish: if let document = book.document { FinishScreen(document: document) }
                        }
                    }
                    .toolbar(.hidden, for: .navigationBar)
                }
        }
        .environmentObject(book)
        .overlay(alignment: .bottom) {
            if let toast = book.toast {
                Text(t(toast))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 12)
                    .background(.black.opacity(0.8), in: Capsule())
                    .padding(.bottom, 40)
                    .transition(.opacity)
                    .task {
                        try? await Task.sleep(for: .seconds(2.5))
                        withAnimation { book.toast = nil }
                    }
            }
        }
    }
}
