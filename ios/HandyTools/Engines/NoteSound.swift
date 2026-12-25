import AVFoundation
import Foundation
import NaturalLanguage

/// One stretch of a note or a meeting: what was said, when it began in the recording, and who said it when that has been filled in.
struct NoteLine: Codable, Equatable, Hashable {
    var at: Double?
    var text: String
    var who: String?

    static func text(_ lines: [NoteLine]) -> String { lines.map(\.text).joined(separator: "\n") }
    /// To send: with the time and the name where there is one.
    static func script(_ lines: [NoteLine]) -> String {
        lines.map { l in [l.at.map { "[\(RecordingClock.text($0))]" }, l.who.map { $0 + ":" }, l.text].compactMap { $0 }.joined(separator: " ") }.joined(separator: "\n")
    }

    /// The words were changed by hand: every line keeps its moment and its name, a new line gets the moment of the one before it. Pure.
    static func rejoined(_ old: [NoteLine], _ text: String) -> [NoteLine] {
        let new = text.components(separatedBy: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        func bag(_ s: String) -> Set<String> { Set(s.lowercased().split { !$0.isLetter && !$0.isNumber }.map(String.init)) }
        func near(_ a: String, _ b: String) -> Double { let x = bag(a), y = bag(b); return x.isEmpty || y.isEmpty ? 0 : Double(x.intersection(y).count) / Double(max(x.count, y.count)) }
        var out: [NoteLine] = [], next = 0
        for t in new {
            let rest = old.indices.dropFirst(next)
            let hit = rest.first { old[$0].text == t } ?? rest.first { near(old[$0].text, t) > 0.5 } ?? (new.count == old.count ? out.count : nil)
            if let hit { out.append(NoteLine(at: old[hit].at, text: t, who: old[hit].who)); next = hit + 1 }
            else { out.append(NoteLine(at: out.last?.at ?? old.first?.at, text: t, who: out.last?.who)) }
        }
        return out
    }

    /// The line being said at a moment.
    static func playing(_ lines: [NoteLine], at t: Double) -> Int? { lines.lastIndex { ($0.at ?? .infinity) <= t + 0.05 } }

    static func matching(_ lines: [NoteLine], _ find: String) -> [Int] {
        let f = find.trimmingCharacters(in: .whitespaces)
        return lines.indices.filter { f.isEmpty || lines[$0].text.localizedStandardContains(f) || (lines[$0].who?.localizedStandardContains(f) ?? false) }
    }
}

/// When each finished stretch of listening began. It watches the words as they come in. Pure.
struct SpokenTimes: Equatable {
    private(set) var starts: [Double] = []
    private var began: Double?
    mutating func saw(_ w: HeardWords, at t: Double, exact: Double? = nil) {
        if !w.live.isEmpty, began == nil { began = t }
        while starts.count < w.committed.count { starts.append(max(starts.last ?? 0, exact ?? began ?? t)); began = w.live.isEmpty ? nil : t }
        if starts.count > w.committed.count { starts.removeLast(starts.count - w.committed.count) }
    }
    func lines(_ words: [String]) -> [NoteLine] { words.enumerated().map { NoteLine(at: starts.indices.contains($0) ? starts[$0] : starts.last, text: $1) } }
}

/// The sound of a spoken note, kept beside its words. Written as it's spoken in AAC's bare form: it plays up to the last moment even if Tenzy
/// is closed in the middle, and a next stretch can be put behind it as it is.
final class SoundKeeper: @unchecked Sendable {
    let url: URL
    private var file: AVAudioFile?
    private let lock = NSLock()

    init?(_ url: URL, format: AVAudioFormat) {
        self.url = url
        let s: [String: Any] = [AVFormatIDKey: Int(kAudioFormatMPEG4AAC), AVSampleRateKey: format.sampleRate, AVNumberOfChannelsKey: Int(format.channelCount), AVEncoderAudioQualityKey: AVAudioQuality.high.rawValue]
        guard let f = try? AVAudioFile(forWriting: url, settings: s, commonFormat: format.commonFormat, interleaved: format.isInterleaved) else { return nil }
        file = f
    }
    /// From the microphone's own thread.
    func write(_ b: AVAudioPCMBuffer) { lock.lock(); try? file?.write(from: b); lock.unlock() }
    func close() { lock.lock(); file = nil; lock.unlock() }

    static var folder: URL {
        let f = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("VoiceNotes", isDirectory: true)
        try? FileManager.default.createDirectory(at: f, withIntermediateDirectories: true)
        return f
    }
    static func url(_ name: String) -> URL { folder.appendingPathComponent(name) }

    /// Puts a later stretch behind the first. The part goes only once it's in.
    static func add(_ part: URL, to base: URL) {
        guard part != base else { return }
        guard FileManager.default.fileExists(atPath: base.path) else { try? FileManager.default.moveItem(at: part, to: base); return }
        guard let d = try? Data(contentsOf: part), let h = try? FileHandle(forWritingTo: base) else { return }
        defer { try? h.close() }
        guard (try? h.seekToEnd()) != nil, (try? h.write(contentsOf: d)) != nil else { return }
        try? FileManager.default.removeItem(at: part)
    }

    /// An ordinary recording to send: the same sound, in the wrapping every phone and computer opens (.m4a).
    static func sendable(_ url: URL, name: String) async -> URL? {
        let clean = String(name.components(separatedBy: CharacterSet(charactersIn: "/\\:?%*|\"<>\n")).joined(separator: " ").prefix(60)).trimmingCharacters(in: .whitespaces)
        if url.pathExtension.lowercased() != "aac" {
            let to = FileManager.default.temporaryDirectory.appendingPathComponent((clean.isEmpty ? L("Recording") : clean) + "." + url.pathExtension); try? FileManager.default.removeItem(at: to)
            return (try? FileManager.default.copyItem(at: url, to: to)) == nil ? nil : to
        }
        let out = FileManager.default.temporaryDirectory.appendingPathComponent((clean.isEmpty ? L("Recording") : clean) + ".m4a")
        try? FileManager.default.removeItem(at: out)
        let asset = AVURLAsset(url: url, options: [AVURLAssetPreferPreciseDurationAndTimingKey: true])
        for preset in [AVAssetExportPresetPassthrough, AVAssetExportPresetAppleM4A] {
            guard let x = AVAssetExportSession(asset: asset, presetName: preset) else { continue }
            x.outputURL = out; x.outputFileType = .m4a
            if await ExportGuard.run(x) { return out }
            try? FileManager.default.removeItem(at: out)
        }
        return nil
    }

    /// The sound of a picked recording, kept with a meeting's notes: a recording as it is, of a video only its sound.
    static func keep(_ picked: URL) async -> String? {
        let name = UUID().uuidString
        let asset = AVURLAsset(url: picked)
        if let v = try? await asset.loadTracks(withMediaType: .video), !v.isEmpty {
            guard let x = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetAppleM4A) else { return nil }
            let to = url(name + ".m4a"); x.outputURL = to; x.outputFileType = .m4a
            return await ExportGuard.run(x) ? to.lastPathComponent : nil
        }
        let to = url(name + "." + (picked.pathExtension.isEmpty ? "m4a" : picked.pathExtension))
        return (try? FileManager.default.copyItem(at: picked, to: to)) == nil ? nil : to.lastPathComponent
    }
    static func size(_ name: String) -> String? {
        ((try? FileManager.default.attributesOfItem(atPath: url(name).path))?[.size] as? Int64).map { ByteCountFormatter.string(fromByteCount: $0, countStyle: .file) }
    }
}
