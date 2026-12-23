import AVFoundation
import CoreTransferable
import ImageIO
import UIKit
import UniformTypeIdentifiers

/// Format Fixer's work, away from the page so it can be tested on real files. Everything picked stays on disk and is opened
/// one at a time (a batch of 200 photos used to be held in memory as pictures), keeps its own name, and may be a moving GIF.
enum FormatFix {
    /// Photo formats, each with a real encoder on the phone.
    enum ImageOut: String, CaseIterable, Identifiable {
        case jpg = "JPG", png = "PNG", heic = "HEIC", tiff = "TIFF", gif = "GIF", pdf = "PDF"
        var id: String { rawValue }
        var ext: String { rawValue.lowercased() }
        var note: String {
            switch self {
            case .jpg:  return "smallest, opens anywhere"
            case .png:  return "lossless, keeps transparency"
            case .heic: return "Apple's compact format"
            case .tiff: return "uncompressed, for print/editing"
            case .gif:  return "simple, widely shareable"
            case .pdf:  return "a document page"
            }
        }
    }
    /// Video formats: MP4, MOV and M4V put it in another container, GIF makes a silent loop, Audio takes the sound out.
    enum VideoOut: String, CaseIterable, Identifiable {
        case mp4 = "MP4", mov = "MOV", m4v = "M4V", gif = "GIF", audio = "Audio"
        var id: String { rawValue }
        var note: String {
            switch self {
            case .mp4:   return "plays on Windows, Android, the web"
            case .mov:   return "Apple-native video"
            case .m4v:   return "Apple/iTunes video"
            case .gif:   return "short silent loop"
            case .audio: return "pull out just the sound (M4A)"
            }
        }
    }
    enum Kind { case image, video, movingGIF }
    struct Entry: Equatable { var kind: Kind; var url: URL; var name: String }
    struct Look { var image: ImageOut = .jpg; var video: VideoOut = .mp4; var gifSide: CGFloat = 480; var onePDF = true }

    /// What a file is, from its bytes: a GIF that moves is treated as a clip, so it can become a video.
    static func entry(_ url: URL, name: String? = nil) -> Entry? {
        let called = name ?? url.deletingPathExtension().lastPathComponent
        if let src = CGImageSourceCreateWithURL(url as CFURL, nil), CGImageSourceGetCount(src) > 0, let type = CGImageSourceGetType(src) as String? {
            let moving = UTType(type)?.conforms(to: .gif) == true && CGImageSourceGetCount(src) > 1
            return Entry(kind: moving ? .movingGIF : .image, url: url, name: called)
        }
        return AVURLAsset(url: url).isPlayable ? Entry(kind: .video, url: url, name: called) : nil
    }

    /// The whole batch, in order. A file that can't be made is left out, so the page can say how many were.
    static func run(_ batch: [Entry], look: Look, progress: @escaping (Int, Double) -> Void = { _, _ in }) async -> [URL] {
        var out: [URL] = [], pages: [Entry] = [], pdfAt = 0
        let total = Double(max(1, batch.count))
        for (i, e) in batch.enumerated() {
            if Task.isCancelled { return [] }
            progress(i, Double(i) / total)
            if e.kind == .image, look.image == .pdf, look.onePDF, batch.filter({ $0.kind == .image }).count > 1 {
                if pages.isEmpty { pdfAt = out.count }
                pages.append(e); continue
            }
            if let u = await one(e, look: look, progress: { progress(i, (Double(i) + $0) / total) }) { out.append(u) }
        }
        if !pages.isEmpty, let u = await offMain({ onePDF(pages) }) { out.insert(u, at: min(pdfAt, out.count)) }
        progress(max(0, batch.count - 1), 1)
        return Task.isCancelled ? [] : out
    }

    static func one(_ e: Entry, look: Look, progress: @escaping (Double) -> Void = { _ in }) async -> URL? {
        let made: URL?
        switch e.kind {
        case .image: return await offMain { still(e, as: look.image) }
        case .movingGIF:
            switch look.video {
            case .gif: made = copy(e.url)
            case .mp4, .audio: made = await video(fromGIF: e.url)
            case .mov, .m4v:
                guard let mp4 = await video(fromGIF: e.url) else { return nil }
                made = await VideoEngine.convertContainer(mp4, type: look.video == .mov ? .mov : .m4v, ext: look.video == .mov ? "mov" : "m4v")
            }
        case .video:
            switch look.video {
            case .mp4:   made = await VideoEngine.toMP4(e.url, progress: progress)
            case .mov:   made = await VideoEngine.convertContainer(e.url, type: .mov, ext: "mov")
            case .m4v:   made = await VideoEngine.convertContainer(e.url, type: .m4v, ext: "m4v")
            case .gif:   made = await tenzyGIFFromVideo(url: e.url, start: 0, duration: await VideoEngine.duration(e.url), fps: 12, speed: 1, maxDim: look.gifSide)
            case .audio: made = await VideoEngine.extractAudio(e.url)
            }
        }
        return made.map { ResultFile.place($0, as: "\(e.name).\($0.pathExtension)") }
    }

    private static func copy(_ u: URL) -> URL? {
        let to = VideoEngine.tempURL("gif"); return (try? FileManager.default.copyItem(at: u, to: to)) != nil ? to : nil
    }

    // MARK: pictures

    private static func still(_ e: Entry, as f: ImageOut) -> URL? {
        autoreleasepool {
            guard let d = try? Data(contentsOf: e.url, options: .mappedIfSafe), let img = BigPhoto.open(d), let out = data(img, as: f) else { return nil }
            let to = ResultFile.spot("\(e.name).\(f.ext)")
            return (try? out.write(to: to)) != nil ? to : nil
        }
    }
    static func data(_ img: UIImage, as f: ImageOut) -> Data? {
        switch f {
        case .jpg:  return ImageStudio.encode(onWhite(img), as: .jpg, quality: 0.9)
        case .png:  return ImageStudio.encode(img, as: .png, quality: 1)
        case .heic: return ImageStudio.encode(img, as: .heic, quality: 0.9)
        case .gif:  return img.normalizedUp().cgImage.flatMap(FormatFixView.gifData)
        case .pdf:
            let up = img.normalizedUp(), box = CGRect(origin: .zero, size: up.size)
            guard box.width > 0, box.height > 0 else { return nil }
            return UIGraphicsPDFRenderer(bounds: box).pdfData { ctx in ctx.beginPage(); up.draw(in: box) }
        case .tiff:
            let out = NSMutableData()
            guard let cg = img.normalizedUp().cgImage, let dest = CGImageDestinationCreateWithData(out, UTType.tiff.identifier as CFString, 1, nil) else { return nil }
            CGImageDestinationAddImage(dest, cg, nil)
            return CGImageDestinationFinalize(dest) ? out as Data : nil
        }
    }
    /// A JPG has no see-through parts: they become white paper, never black.
    private static func onWhite(_ img: UIImage) -> UIImage {
        guard let a = img.cgImage?.alphaInfo, ![.none, .noneSkipFirst, .noneSkipLast].contains(a) else { return img }
        let f = UIGraphicsImageRendererFormat.default(); f.scale = img.scale; f.opaque = true
        return UIGraphicsImageRenderer(size: img.size, format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(origin: .zero, size: img.size)); img.draw(in: CGRect(origin: .zero, size: img.size))
        }
    }

    /// Every photo on a page of its own, all in one document. Pages are drawn one at a time.
    static func onePDF(_ entries: [Entry]) -> URL? {
        var drawn = 0
        let data = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 842)).pdfData { ctx in
            for e in entries {
                if Task.isCancelled { return }
                autoreleasepool {
                    guard let d = try? Data(contentsOf: e.url, options: .mappedIfSafe), let img = BigPhoto.open(d, limit: BigPhoto.many)?.normalizedUp(), img.size.width > 0, img.size.height > 0 else { return }
                    // As wide as a sheet of paper, turned with the photo, so it prints one photo a page.
                    let k = (img.size.width > img.size.height ? 842 : 595) / img.size.width
                    let box = CGRect(x: 0, y: 0, width: img.size.width * k, height: img.size.height * k)
                    // Kept as a JPEG at 250 dots to the inch: drawn as it was, 30 photos made a PDF of hundreds of megabytes.
                    let page = img.resized(maxDimension: 2_900).jpegData(compressionQuality: 0.8).flatMap(UIImage.init(data:)) ?? img
                    ctx.beginPage(withBounds: box, pageInfo: [:]); page.draw(in: box); drawn += 1
                }
            }
        }
        guard drawn == entries.count, !Task.isCancelled else { return nil }
        let to = ResultFile.spot("\(entries[0].name).pdf")
        return (try? data.write(to: to)) != nil ? to : nil
    }

    // MARK: a moving GIF as a video

    /// WhatsApp, Instagram and most players take a video where a GIF is refused. Frames keep their own timing.
    static func video(fromGIF url: URL) async -> URL? {
        guard let src = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let n = CGImageSourceGetCount(src); guard n > 0, let first = CGImageSourceCreateImageAtIndex(src, 0, nil) else { return nil }
        let k = min(1, 1280 / CGFloat(max(first.width, first.height)))
        let size = CGSize(width: max(2, Int(CGFloat(first.width) * k) / 2 * 2), height: max(2, Int(CGFloat(first.height) * k) / 2 * 2))
        let fps = 30.0
        var frames: [Int] = []
        for i in 0..<n {
            let p = (CGImageSourceCopyPropertiesAtIndex(src, i, nil) as? [CFString: Any])?[kCGImagePropertyGIFDictionary] as? [CFString: Any]
            let d = (p?[kCGImagePropertyGIFUnclampedDelayTime] as? Double).flatMap { $0 > 0 ? $0 : nil } ?? (p?[kCGImagePropertyGIFDelayTime] as? Double) ?? 0.1
            frames += Array(repeating: i, count: max(1, Int(((d < 0.011 ? 0.1 : d) * fps).rounded())))
        }
        // A one-second loop is over before anyone sees it: short loops play again until they last about three seconds.
        let once = frames; while Double(frames.count) / fps < 3, frames.count + once.count <= 180 { frames += once }
        return await ChainMotion.framesToMP4(Array(frames.prefix(3600)), fps: fps, size: size) { i in CGImageSourceCreateImageAtIndex(src, i, nil) }
    }
}

/// A picked photo as the file it is, under its own name, without holding it in memory.
struct PhotoFileImport: Transferable {
    let url: URL
    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(contentType: .image) { SentTransferredFile($0.url) } importing: { got in
            let to = ResultFile.spot(got.file.lastPathComponent)
            try FileManager.default.copyItem(at: got.file, to: to)
            return PhotoFileImport(url: to)
        }
    }
}
