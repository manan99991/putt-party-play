import SwiftUI
import PhotosUI
import PDFKit
import UniformTypeIdentifiers
import VisionKit

/// One way in for every tool that reads something real (a statement, a menu, a letter, a pill bottle): pick from Photos,
/// take a photo, or open a file (a picture or a PDF). Paper goes through Apple's document camera, which finds the page
/// edges and flattens it; a scene (a plant, a dashboard) uses the plain camera. Every route hands back the same thing:
/// the pictures, upright, ready to read. (13 Dec, on Manan's iPhone: "Shouldn't tools like this have the camera?")
struct PictureIn: View {
    enum Camera { case document, scene }
    /// The main button: what the tool wants most, in its own words ("Pick statement screenshots").
    let title: String
    /// Prefix for the three buttons' test ids: <id>-pick, <id>-camera, <id>-files.
    let id: String
    var camera: Camera = .document
    var maxCount: Int = 12
    var allowPDF: Bool = true
    /// False where the page already has its own Photos button: show only "Take a photo" and "Open a file".
    var pickToo: Bool = true
    /// False where the page already has its own camera button: show only "Open a file" (never two cameras).
    var cameraToo: Bool = true
    let got: ([UIImage]) -> Void

    @State private var picks: [PhotosPickerItem] = []
    @State private var showCam = false
    @State private var showFiles = false

    var body: some View {
        VStack(spacing: 10) {
            if pickToo {
                TenzyPhotosPicker(selection: $picks, maxSelectionCount: maxCount, matching: .images) {
                    Label(L(title), systemImage: "photo.stack").frame(maxWidth: .infinity)
                }
                .primaryButton().accessibilityIdentifier(id + "-pick")
                PickUpTo(maxCount)
            }
            HStack(spacing: 10) {
                if cameraToo {
                    Button { showCam = true } label: {
                        Label(L("Take a photo"), systemImage: "camera.fill").lineLimit(1).frame(maxWidth: .infinity)
                    }
                    .secondaryButton().accessibilityIdentifier(id + "-camera")
                }
                Button { showFiles = true } label: {
                    Label(L("Open a file"), systemImage: "folder.fill").lineLimit(1).frame(maxWidth: .infinity)
                }
                .secondaryButton().accessibilityIdentifier(id + "-files")
            }
        }
        .onChange(of: picks) { _, items in
            guard !items.isEmpty else { return }
            picks = []
            Task {
                var out: [UIImage] = []
                for it in items { if let d = await it.loadData(), let img = BigPhoto.open(d, limit: BigPhoto.many) { out.append(img.normalizedUp()) } }
                if !out.isEmpty { got(out) }
            }
        }
        .fullScreenCover(isPresented: $showCam) {
            Group {
                if camera == .document, VNDocumentCameraViewController.isSupported {
                    DocCameraSheet { pages in showCam = false; if !pages.isEmpty { got(pages) } }
                } else {
                    CameraShot { img in showCam = false; if let img { got([img]) } }
                }
            }
            .ignoresSafeArea()
        }
        .fileImporter(isPresented: $showFiles, allowedContentTypes: allowPDF ? [.image, .pdf] : [.image],
                      allowsMultipleSelection: true) { result in
            guard case .success(let urls) = result, !urls.isEmpty else { return }
            let cap = maxCount
            // Reading a long PDF off the main thread, so the page never freezes.
            Task.detached(priority: .userInitiated) {
                let imgs = PictureIn.images(from: urls, cap: max(cap, 20))
                await MainActor.run { if !imgs.isEmpty { got(imgs) } }
            }
        }
    }

    /// Pictures from files: an image as itself, a PDF as one picture per page (sharp enough to read small print).
    nonisolated static func images(from urls: [URL], cap: Int) -> [UIImage] {
        var out: [UIImage] = []
        for url in urls {
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            if url.pathExtension.lowercased() == "pdf" || UTType(filenameExtension: url.pathExtension)?.conforms(to: .pdf) == true {
                guard let doc = PDFDocument(url: url) else { continue }
                for i in 0..<doc.pageCount where out.count < cap {
                    guard let page = doc.page(at: i) else { continue }
                    let box = page.bounds(for: .mediaBox)
                    let scale = min(2.5, 1800 / max(box.width, 1))
                    out.append(page.thumbnail(of: CGSize(width: box.width * scale, height: box.height * scale), for: .mediaBox))
                }
            } else if let d = try? Data(contentsOf: url), let img = BigPhoto.open(d) {
                out.append(img.normalizedUp())
            }
            if out.count >= cap { break }
        }
        return out
    }
}
