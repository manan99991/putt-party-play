import Foundation
import AVFoundation
import ImageIO
import PDFKit
import UniformTypeIdentifiers

/// Whether a file that was handed over can be opened at all. 24 Dec: an empty or half-downloaded file got the whole list of tools, and each
/// of them failed. Only a kind Tenzy knows how to open is judged; anything else isn't called damaged, because we can't tell.
enum FileHealth {
    enum Fault: Equatable { case empty, damaged }

    nonisolated static func fault(_ u: URL) -> Fault? {
        guard let h = try? FileHandle(forReadingFrom: u) else { return nil }
        defer { try? h.close() }
        let size = Int((try? h.seekToEnd()) ?? 0)
        if size == 0 { return .empty }
        // What the bytes say, not the name (26 Dec): a misnamed file is checked as what it is.
        let named = u.pathExtension.lowercased(), real = RealType.of(u).ext
        let ext = real.isEmpty ? named : real, type = UTType(filenameExtension: ext)
        if FileReaders.legacyVideoExts.contains(ext) { return nil }
        if ["jpg", "jpeg", "png", "heic", "heif", "gif", "webp", "tif", "tiff", "bmp"].contains(ext) {
            guard let s = CGImageSourceCreateWithURL(u as CFURL, [kCGImageSourceShouldCache: false] as CFDictionary) else { return .damaged }
            let small = [kCGImageSourceCreateThumbnailFromImageAlways: true, kCGImageSourceThumbnailMaxPixelSize: 64] as CFDictionary
            return CGImageSourceGetCount(s) == 0 || CGImageSourceCreateThumbnailAtIndex(s, 0, small) == nil ? .damaged : nil
        }
        if ext == "pdf" {
            guard let d = PDFDocument(url: u) else { return .damaged }
            return !d.isLocked && d.pageCount == 0 ? .damaged : nil
        }
        if ["mp4", "mov", "m4v", "m4a", "mp3", "wav", "aac", "aif", "aiff", "caf"].contains(ext) || type?.conforms(to: .mpeg4Movie) == true {
            let a = AVURLAsset(url: u); return a.isPlayable || a.isReadable ? nil : .damaged
        }
        // Office files, e-books and ZIPs are all one kind of box: its first bytes, and the list of contents at its very end (missing when the
        // download stopped early).
        if ["zip", "docx", "xlsx", "pptx", "epub", "pages", "numbers", "key", "odt", "ods", "odp", "cbz"].contains(ext) {
            try? h.seek(toOffset: 0)
            let head = [UInt8]((try? h.read(upToCount: 4)) ?? Data())
            if head == [0xD0, 0xCF, 0x11, 0xE0] { return nil }                          // an older or a locked Office file
            guard head.starts(with: [0x50, 0x4B]) else { return .damaged }
            try? h.seek(toOffset: UInt64(max(0, size - 66_000)))
            let tail = (try? h.readToEnd()) ?? Data()
            return tail.range(of: Data([0x50, 0x4B, 0x05, 0x06])) == nil ? .damaged : nil
        }
        return nil
    }
}
