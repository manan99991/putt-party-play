import AVFoundation
import Foundation
import PDFKit

/// The one door to Apple's file frameworks that can stop the app on a bad file (26 Dec, owner: never a crash on any format).
/// Each opener checks the file before the framework sees it — it exists, it isn't empty, it isn't absurdly large, its first bytes
/// can be what it claims — and hands back nil or throws a plain error instead. Model calls go through ModelLine; Vision through
/// VNImageRequestHandler.look (Deadline.swift); long waits through Deadline.
enum Guarded {
    struct Refused: LocalizedError {
        let why: String
        var errorDescription: String? { why }
    }
    /// Bigger than any real document or recording a phone holds: a damaged size field, not a file.
    static let maxBytes: Int64 = 64 * 1024 * 1024 * 1024

    static func size(_ url: URL) -> Int64? {
        guard url.isFileURL else { return nil }
        return (try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value
    }
    /// The file is there, has something in it, and isn't a lying size.
    static func usable(_ url: URL) -> Bool {
        guard url.isFileURL else { return true }        // a remote or security-scoped address: the framework asks for itself
        guard let n = size(url) else { return false }
        return n > 0 && n < maxBytes
    }
    static func head(_ url: URL, _ n: Int = 1024) -> Data {
        guard let h = try? FileHandle(forReadingFrom: url) else { return Data() }
        defer { try? h.close() }
        return (try? h.read(upToCount: n)) ?? Data()
    }

    // MARK: PDFKit
    static func pdf(url: URL) -> PDFDocument? {
        guard usable(url) else { return nil }
        if url.isFileURL { guard looksLikePDF(head(url)) else { return nil } }
        return PDFDocument(url: url)
    }
    static func pdf(data: Data) -> PDFDocument? {
        guard !data.isEmpty, looksLikePDF(data.prefix(1024)) else { return nil }
        return PDFDocument(data: data)
    }
    /// "%PDF" within the first kilobyte (some writers put junk before it, which PDFKit accepts).
    static func looksLikePDF(_ d: Data) -> Bool { d.range(of: Data("%PDF".utf8)) != nil }

    // MARK: AVFoundation
    static func audioFile(forReading url: URL) throws -> AVAudioFile {
        guard usable(url) else { throw Refused(why: "That recording is empty or can't be read.") }
        return try AVAudioFile(forReading: url)
    }
    static func audioFile(forReading url: URL, commonFormat: AVAudioCommonFormat, interleaved: Bool) throws -> AVAudioFile {
        guard usable(url) else { throw Refused(why: "That recording is empty or can't be read.") }
        return try AVAudioFile(forReading: url, commonFormat: commonFormat, interleaved: interleaved)
    }
    static func reader(asset: AVAsset) throws -> AVAssetReader {
        if let u = (asset as? AVURLAsset)?.url, !usable(u) { throw Refused(why: "That file is empty or can't be read.") }
        return try AVAssetReader(asset: asset)
    }
    /// A pattern compiled once, without `try!`: a pattern that won't compile matches nothing (and says so in the log)
    /// instead of stopping the app. Same labels as NSRegularExpression(pattern:options:).
    static func regex(pattern: String, options: NSRegularExpression.Options = []) -> NSRegularExpression {
        if let r = try? NSRegularExpression(pattern: pattern, options: options) { return r }
        NSLog("Guarded.regex: pattern didn't compile, matching nothing: %@", String(pattern.prefix(80)))
        return never
    }
    private static let never: NSRegularExpression = {
        // "(?!)" always compiles; the fallback only exists so the line stays free of crash points.
        (try? NSRegularExpression(pattern: "(?!)")) ?? NSRegularExpression()
    }()
}
