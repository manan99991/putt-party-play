import Foundation

/// Which files are worth making smaller, and when a smaller copy is worth keeping. Only numbers, so it's tested on any machine.
enum FileRules {
    enum Kind: String, Codable, CaseIterable { case video, pdf, audio, old }
    /// Big enough to bother: videos 25 MB, PDFs 2 MB, recordings and audio 5 MB. Anything else of 1 MB or more not opened for 90 days is "old".
    static let least: [Kind: Int] = [.video: 25_000_000, .pdf: 2_000_000, .audio: 5_000_000, .old: 1_000_000]
    static let oldDays = 90.0
    static let videoTypes: Set<String> = ["mov", "mp4", "m4v", "3gp", "avi", "mkv"]
    static let audioTypes: Set<String> = ["m4a", "mp3", "wav", "aif", "aiff", "caf", "aac", "flac"]

    static func kind(ext: String, bytes: Int, lastOpened: Date?, now: Date = Date()) -> Kind? {
        let e = ext.lowercased()
        // UI tests (-seedfileclip) bring a real clip of a few MB; on a phone the floor is 25 MB.
        let videoFloor = Launch.uitest && Launch.args.contains("-seedfileclip") ? 1_000_000 : least[.video]!
        if videoTypes.contains(e) { return bytes >= videoFloor ? .video : nil }
        if e == "pdf" { return bytes >= least[.pdf]! ? .pdf : nil }
        if audioTypes.contains(e) { return bytes >= least[.audio]! ? .audio : nil }
        guard bytes >= least[.old]!, let d = lastOpened, now.timeIntervalSince(d) >= oldDays * 86_400 else { return nil }
        return .old
    }
    /// A copy is offered only when it saves real space: a fifth of the file and 300 KB.
    static func worthIt(_ before: Int, _ after: Int) -> Bool { after > 0 && after < before && Double(before - after) >= max(300_000, Double(before) * 0.2) }
    /// Speech gets mono at 64 kbit/s; music keeps stereo. Speech: one channel, or a voice-memo name, or a low sample rate.
    static func isSpeech(channels: Int, sampleRate: Double, name: String) -> Bool {
        channels == 1 || sampleRate <= 24_000 || ["memo", "recording", "voice", "meeting", "lecture", "call"].contains { name.lowercased().contains($0) }
    }
}
