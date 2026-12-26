import Foundation
import ImageIO
import UniformTypeIdentifiers

/// What a file really is, read from the file itself. A name can be wrong or say nothing: another app hands over ".img", ".bin" or no
/// ending at all, and a "photo.jpg" can be a WebP (23 Dec: four receipts, one of them WebP, opened as a bare list of files).
enum FileSniff {
    /// Endings that say nothing about what's inside.
    static let vague: Set<String> = ["", "img", "image", "bin", "dat", "data", "tmp", "file", "download", "part"]

    /// A picture iPhone can open, whatever it's called: JPEG, PNG, HEIC, WebP, GIF, TIFF, BMP, AVIF, camera RAW.
    static func pictureExt(_ url: URL) -> String? {
        CGImageSourceCreateWithURL(url as CFURL, [kCGImageSourceShouldCache: false] as CFDictionary).flatMap(pictureExt)
    }
    static func pictureExt(_ data: Data) -> String? {
        CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary).flatMap(pictureExt)
    }
    private static func pictureExt(_ s: CGImageSource) -> String? {
        guard CGImageSourceGetCount(s) > 0, let id = CGImageSourceGetType(s) as String?, let t = UTType(id), t.conforms(to: .image),
              CGImageSourceCopyPropertiesAtIndex(s, 0, nil) != nil else { return nil }
        let e = t.preferredFilenameExtension?.lowercased() ?? "img"
        return e == "jpeg" ? "jpg" : e
    }

    /// The name says one kind and the bytes say another (an MP4 called .webm, a PNG called .jpg is fine: same family).
    static func contradicts(name was: String, content real: String) -> Bool {
        let was = was.lowercased(), real = real.lowercased()
        guard !was.isEmpty, was != real else { return false }
        let families: [Set<String>] = [["jpg", "jpeg", "jpe"], ["mp4", "m4v", "mov", "qt"], ["tif", "tiff"], ["aif", "aiff", "aifc"], ["m4a", "m4b", "aac"], ["mkv", "webm"], ["3gp", "3g2"], ["wma", "wmv", "asf"], ["zip", "docx", "xlsx", "pptx", "epub", "cbz", "apk", "ipa", "pages", "numbers", "key", "odt", "ods", "odp", "jar", "xpi"]]
        if families.contains(where: { $0.contains(was) && $0.contains(real) }) { return false }
        // Pictures: any picture name for a picture is fine (the photo tools open them all the same).
        if UTType(filenameExtension: was)?.conforms(to: .image) == true, UTType(filenameExtension: real)?.conforms(to: .image) == true { return false }
        // Only names Tenzy knows as another kind of media or paper.
        let known: Set<String> = ["mp4", "m4v", "mov", "webm", "mkv", "avi", "3gp", "mp3", "m4a", "wav", "aiff", "ogg", "opus", "flac", "caf", "amr", "aac", "wma", "wmv", "pdf", "zip"]
        return known.contains(was) || UTType(filenameExtension: was)?.conforms(to: .image) == true
    }

    /// The ending this file should have, from its first bytes. nil when they aren't known.
    static func ext(of url: URL) -> String? {
        if let p = pictureExt(url) { return p }
        guard let h = try? FileHandle(forReadingFrom: url) else { return nil }
        defer { try? h.close() }
        guard let d = try? h.read(upToCount: 128), d.count >= 12 else { return nil }
        guard let e = ext(head: [UInt8](d)) else { return nil }
        // 26 Dec: a sound-only MP4 (a voice memo saved as .mp4) is a recording, not a video.
        if e == "mp4" || e == "mov", !hasVideoTrack(url) { return "m4a" }
        return e
    }

    /// Whether an MP4/MOV holds a picture track: a "hdlr" box whose handler is "vide", looked for in the first and last 4 MB
    /// (the index sits at either end). Unknown counts as yes, so nothing is wrongly turned into sound.
    static func hasVideoTrack(_ url: URL) -> Bool {
        guard let h = try? FileHandle(forReadingFrom: url) else { return true }
        defer { try? h.close() }
        let span = 4 << 20
        let size = (try? h.seekToEnd()) ?? 0
        var chunks: [Data] = []
        try? h.seek(toOffset: 0); if let d = try? h.read(upToCount: span) { chunks.append(d) }
        if size > UInt64(span) { try? h.seek(toOffset: size - UInt64(span)); if let d = try? h.read(upToCount: span) { chunks.append(d) } }
        let hdlr = Data("hdlr".utf8)
        var sawHandler = false
        for d in chunks {
            var from = d.startIndex
            while let r = d.range(of: hdlr, in: from..<d.endIndex) {
                sawHandler = true
                let at = r.upperBound + 8
                if at + 4 <= d.endIndex, d[at..<(at + 4)] == Data("vide".utf8) { return true }
                from = r.upperBound
            }
        }
        return !sawHandler
    }
    static func ext(head b: [UInt8]) -> String? {
        func word(_ from: Int, _ n: Int) -> String { b.count >= from + n ? String(decoding: b[from..<(from + n)], as: UTF8.self) : "" }
        if word(0, 4) == "%PDF" { return "pdf" }
        if b.starts(with: [0x50, 0x4B, 0x03, 0x04]) || b.starts(with: [0x50, 0x4B, 0x05, 0x06]) { return "zip" }
        if b.starts(with: [0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11]) { return "wma" }
        if word(4, 4) == "ftyp" {
            let brand = word(8, 4)
            if brand.hasPrefix("M4A") || brand.hasPrefix("M4B") { return "m4a" }
            if brand.hasPrefix("3g") { return "3gp" }
            return brand == "qt  " ? "mov" : "mp4"
        }
        if word(0, 4) == "RIFF" { return word(8, 4) == "WAVE" ? "wav" : word(8, 4) == "AVI " ? "avi" : nil }
        if word(0, 4) == "FORM", word(8, 3) == "AIF" { return "aiff" }
        if word(0, 4) == "OggS" { return "ogg" }
        if word(0, 4) == "fLaC" { return "flac" }
        if word(0, 4) == "caff" { return "caf" }
        if word(0, 5) == "#!AMR" { return "amr" }
        if word(0, 3) == "ID3" { return "mp3" }
        if b.starts(with: [0x1A, 0x45, 0xDF, 0xA3]) { return String(decoding: b, as: UTF8.self).contains("webm") ? "webm" : "mkv" }
        if b.count > 1, b[0] == 0xFF { if [0xF1, 0xF9].contains(b[1]) { return "aac" }; if [0xFB, 0xF3, 0xF2, 0xFA].contains(b[1]) { return "mp3" } }
        // 26 Dec (formats-100): archives, fonts, music, databases, calendars and contacts sent with a vague name.
        if word(0, 4) == "Rar!" { return "rar" }
        if b.starts(with: [0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C]) { return "7z" }
        if b.starts(with: [0xFD, 0x37, 0x7A, 0x58, 0x5A, 0x00]) { return "xz" }
        if word(0, 3) == "BZh" { return "bz2" }
        if b.starts(with: [0x1F, 0x8B]) { return "gz" }
        if word(0, 4) == "MThd" { return "mid" }
        if word(0, 4) == "OTTO" { return "otf" }
        if word(0, 4) == "wOFF" { return "woff" }
        if b.starts(with: [0x00, 0x01, 0x00, 0x00, 0x00]) || word(0, 4) == "true" { return "ttf" }
        if word(0, 15) == "SQLite format 3" { return "sqlite" }
        if word(0, 15) == "BEGIN:VCALENDAR" { return "ics" }
        if word(0, 11) == "BEGIN:VCARD" { return "vcf" }
        if word(60, 8) == "BOOKMOBI" { return "mobi" }
        return nil
    }
}
