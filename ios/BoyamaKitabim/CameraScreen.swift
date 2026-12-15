import AVFoundation
import PhotosUI
import SwiftUI

final class CameraController: NSObject, ObservableObject, AVCapturePhotoCaptureDelegate {
    let session = AVCaptureSession()
    @Published private(set) var front = false
    @Published private(set) var unavailable = false
    var onPhoto: (Data?) -> Void = { _ in }
    private let output = AVCapturePhotoOutput()
    private let queue = DispatchQueue(label: "com.boyamakitabim.camera")

    func start() {
        let front = front
        queue.async { [self] in
            session.beginConfiguration()
            session.inputs.forEach(session.removeInput)
            session.sessionPreset = .photo
            let camera = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: front ? .front : .back)
            let input = camera.flatMap { try? AVCaptureDeviceInput(device: $0) }
            if let input, session.canAddInput(input) { session.addInput(input) }
            if session.outputs.isEmpty, session.canAddOutput(output) { session.addOutput(output) }
            session.commitConfiguration()
            let ready = !session.inputs.isEmpty && !session.outputs.isEmpty
            if ready, !session.isRunning { session.startRunning() }
            DispatchQueue.main.async { self.unavailable = !ready }
        }
    }

    func stop() {
        queue.async { [self] in if session.isRunning { session.stopRunning() } }
    }

    func switchCamera() {
        front.toggle()
        start()
    }

    func capture() {
        queue.async { [self] in
            guard session.isRunning else { return DispatchQueue.main.async { self.onPhoto(nil) } }
            output.capturePhoto(with: AVCapturePhotoSettings(), delegate: self)
        }
    }

    func photoOutput(_ output: AVCapturePhotoOutput, didFinishProcessingPhoto photo: AVCapturePhoto, error: Error?) {
        let data = error == nil ? photo.fileDataRepresentation() : nil
        DispatchQueue.main.async { self.onPhoto(data) }
    }
}

private struct CameraPreview: UIViewRepresentable {
    let session: AVCaptureSession

    final class Preview: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
    }

    func makeUIView(context: Context) -> Preview {
        let view = Preview()
        let layer = view.layer as? AVCaptureVideoPreviewLayer
        layer?.session = session
        layer?.videoGravity = .resizeAspectFill
        return view
    }

    func updateUIView(_ view: Preview, context: Context) {}
}

/// The system picker gives the app only the chosen picture.
struct GalleryPicker<Label: View>: View {
    @EnvironmentObject private var book: BookModel
    @State private var item: PhotosPickerItem?
    @ViewBuilder let label: () -> Label

    var body: some View {
        PhotosPicker(selection: $item, matching: .images, label: label)
            .onChange(of: item) { _, picked in
                guard let picked else { return }
                item = nil
                Task { book.importPhoto(try? await picked.loadTransferable(type: Data.self), fromGallery: true) }
            }
    }
}

struct CameraScreen: View {
    @EnvironmentObject private var book: BookModel
    @Environment(\.scenePhase) private var phase
    @StateObject private var camera = CameraController()
    @State private var access = AVCaptureDevice.authorizationStatus(for: .video)

    var body: some View {
        Group {
            if let photo = book.photo {
                PhotoReview(photo: photo)
            } else if access == .authorized {
                liveCamera
            } else {
                accessScreen
            }
        }
        .task {
            if access == .notDetermined {
                _ = await AVCaptureDevice.requestAccess(for: .video)
                access = AVCaptureDevice.authorizationStatus(for: .video)
            }
        }
        .onChange(of: phase) { _, _ in access = AVCaptureDevice.authorizationStatus(for: .video) }
    }

    private var galleryButton: some View {
        GalleryPicker {
            HStack(spacing: 8) {
                if book.preparing { ProgressView().tint(Theme.onPrimary) } else { Image(systemName: "photo.on.rectangle") }
                Text(t("pick_from_gallery"))
            }
        }
        .buttonStyle(BookButtonStyle())
        .disabled(book.preparing)
    }

    private var liveCamera: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            CameraPreview(session: camera.session).ignoresSafeArea()
            VStack(alignment: .leading, spacing: 8) {
                galleryButton
                TemplateButton()
                PhotoNotice(message: camera.unavailable ? "camera_unavailable" : book.notice)
                Spacer()
                ZStack {
                    Button { book.preparing = true; camera.capture() } label: {
                        Circle().fill(.white).frame(width: 68, height: 68)
                            .overlay { Circle().strokeBorder(.white, lineWidth: 4).frame(width: 82, height: 82) }
                            .frame(width: 84, height: 84)
                    }
                    .accessibilityLabel(t("take_photo"))
                    .disabled(book.preparing || camera.unavailable)
                    HStack {
                        Spacer()
                        Button(action: camera.switchCamera) {
                            Image(systemName: "arrow.triangle.2.circlepath.camera.fill").font(.title2)
                                .foregroundStyle(.white).frame(width: 56, height: 56)
                                .background(.black.opacity(0.45), in: Circle())
                        }
                        .accessibilityLabel(t(camera.front ? "switch_to_back" : "switch_to_front"))
                    }
                }
                .padding(.bottom, 12)
            }
            .padding(16)
        }
        .onAppear {
            camera.onPhoto = { book.importPhoto($0, fromGallery: false) }
            camera.start()
        }
        .onDisappear(perform: camera.stop)
    }

    private var accessScreen: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Image(systemName: "camera.fill").font(.system(size: 32)).foregroundStyle(Theme.primary)
                Text(t("permission_title")).font(.title.weight(.semibold))
                Text(t("permission_explanation"))
                TemplateButton()
                galleryButton
                Button(t("open_settings"), action: openSettings).buttonStyle(BookButtonStyle(kind: .outlined))
                PhotoNotice(message: book.notice)
            }
            .padding(24)
            .frame(maxWidth: 480, alignment: .leading)
            .frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .defaultScrollAnchor(.center)
        .foregroundStyle(Theme.onSurface)
        .background(Theme.surface)
    }
}

struct TemplateButton: View {
    @EnvironmentObject private var book: BookModel

    var body: some View {
        Button { book.path.append(.templates) } label: {
            Label(t("template_library"), systemImage: "books.vertical.fill")
        }
        .buttonStyle(BookButtonStyle(kind: .tonal))
        .disabled(book.preparing)
    }
}

private struct PhotoNotice: View {
    let message: String?

    var body: some View {
        if let message {
            Text(t(message))
                .foregroundStyle(.white)
                .padding(12)
                .background(.black.opacity(0.8), in: RoundedRectangle(cornerRadius: 12))
        }
    }
}

private struct PhotoReview: View {
    @EnvironmentObject private var book: BookModel
    let photo: Photo

    var body: some View {
        VStack(spacing: 0) {
            HStack { TemplateButton(); Spacer() }
                .padding(.leading, 12)
                .padding(.top, 4)
            Image(uiImage: photo.image).resizable().scaledToFit()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .accessibilityLabel(t(photo.fromGallery ? "picked_photo_preview" : "photo_preview"))
            PhotoNotice(message: book.notice)
            HStack(spacing: 12) {
                Group {
                    if photo.fromGallery {
                        GalleryPicker { Text(t("pick_another_photo")).frame(maxWidth: .infinity) }
                    } else {
                        Button(action: book.discardPhoto) { Text(t("retake")).frame(maxWidth: .infinity) }
                    }
                }
                .buttonStyle(BookButtonStyle(kind: .outlined, onDark: true))
                Button {
                    book.convert()
                    book.path.append(.conversion)
                } label: { Text(t("convert_photo")).frame(maxWidth: .infinity) }
                    .buttonStyle(BookButtonStyle())
            }
            .disabled(book.preparing)
            .padding(16)
        }
        .background(Color.black.ignoresSafeArea())
    }
}
