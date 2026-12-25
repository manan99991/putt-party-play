import UIKit
import AVFoundation
import ShazamKit

/// "Name my audio" — listens to a file and fills in its name, artist, album and cover by itself.
///
/// 4 Dec (Manan: the blank tag form was "clearly useless… lacks the wow factor"):
/// 1. A song is recognised with Shazam — real title and artist, the album and official cover from Apple's catalog.
/// 2. Anything else (a voice note, a meeting, a lecture) is named from what's said in its first minute and a half, plus
///    when it was recorded, so it can be found again later.
/// 3. Every result gets a cover: the official one for songs, otherwise one drawn from the recording's own waveform.
/// Nothing is ever a dead end: no network → it still names it from the words; no words → from the date.
enum AudioNamer {

    enum Source: Equatable { case song, speech, date }

    struct Guess {
        var tags: AudioTags.Tags
        var source: Source
        var heard: String = ""          // the words it was named from (speech)
    }

    /// Fill in everything we can for `url`. `step` reports what it's doing, for the screen.
    static func guess(_ url: URL, fileName: String, step: @escaping (String) -> Void) async -> Guess {
        let existing = await AudioTags.read(url)
        let created = await recordedDate(url)
        let analysis = await AudioEdit.analyze(url)

        step("Listening for a song…")
        if let song = await recogniseSong(url, duration: analysis?.duration ?? 0) {
            var t = song
            if t.artwork == nil { t.artwork = existing.artwork ?? cover(title: t.title, subtitle: t.artist, bars: analysis?.bars(48) ?? []) }
            return Guess(tags: t, source: .song)
        }

        step("Listening to what's said…")
        let words = await firstWords(url)
        if words.split(separator: " ").count >= 5 {
            let title = await titleFromWords(words)
            var t = AudioTags.Tags(title: title, artist: existing.artist.isEmpty ? L("Voice recording") : existing.artist,
                                   album: existing.album.isEmpty ? albumName(for: created) : existing.album)
            t.artwork = cover(title: title, subtitle: dayLine(created), bars: analysis?.bars(48) ?? [])
            return Guess(tags: t, source: .speech, heard: words)
        }

        // No song, no words: keep any real name the file had, otherwise name it from the day.
        let raw = existing.title.isEmpty ? fileName : existing.title
        let title = looksMachineMade(raw) ? "\(L("Recording")) · \(dayLine(created))" : raw
        var t = AudioTags.Tags(title: title, artist: existing.artist.isEmpty ? L("Recording") : existing.artist,
                               album: existing.album.isEmpty ? albumName(for: created) : existing.album)
        t.artwork = existing.artwork ?? cover(title: title, subtitle: dayLine(created), bars: analysis?.bars(48) ?? [])
        return Guess(tags: t, source: .date)
    }

    // MARK: Song

    /// Shazam on a 12-second stretch from a third of the way in (past any intro), then Apple's catalog for the album
    /// and a full-size cover. Nil when it isn't a known song, there's no internet, or Shazam isn't switched on.
    static func recogniseSong(_ url: URL, duration: Double) async -> AudioTags.Tags? {
        let asset = AVURLAsset(url: url)
        let comp = AVMutableComposition()
        guard let track = try? await asset.loadTracks(withMediaType: .audio).first,
              let dest = comp.addMutableTrack(withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid) else { return nil }
        let len = min(12, max(3, duration))
        let start = duration > 20 ? duration / 3 : 0
        let range = CMTimeRange(start: CMTime(seconds: start, preferredTimescale: 600), duration: CMTime(seconds: len, preferredTimescale: 600))
        guard (try? dest.insertTimeRange(range, of: track, at: .zero)) != nil,
              let sig = try? await SHSignatureGenerator.signature(from: comp) else { return nil }
        let session = SHSession()
        let result = await withTaskGroup(of: SHMatchedMediaItem?.self) { g -> SHMatchedMediaItem? in
            g.addTask {
                let r = await session.result(from: sig)
                if case .match(let m) = r { return m.mediaItems.first }
                return nil
            }
            g.addTask { try? await Task.sleep(nanoseconds: 15_000_000_000); return nil }
            let first = await g.next() ?? nil
            g.cancelAll()
            return first
        }
        guard let item = result, let title = item.title, !title.isEmpty else { return nil }
        var t = AudioTags.Tags(title: title, artist: item.artist ?? "", album: "")
        var art = item.artworkURL
        if let id = item.appleMusicID, let info = await catalog(id) {
            t.album = info.album
            art = info.art ?? art
        }
        if let a = art, let (d, _) = await Deadline.wait(for: .network, 12, { try? await URLSession.shared.data(from: a) }) ?? nil, let img = UIImage(data: d) {
            t.artwork = AudioTags.coverJPEG(from: img)
        }
        return t
    }

    /// Album name and a 1000 px cover from Apple's public catalog lookup.
    private static func catalog(_ id: String) async -> (album: String, art: URL?)? {
        guard let u = URL(string: "https://itunes.apple.com/lookup?id=\(id)"),
              let (d, _) = await Deadline.wait(for: .network, 12, { try? await URLSession.shared.data(from: u) }) ?? nil,
              let j = try? JSONSerialization.jsonObject(with: d) as? [String: Any],
              let r = (j["results"] as? [[String: Any]])?.first else { return nil }
        let album = (r["collectionName"] as? String) ?? ""
        let art = (r["artworkUrl100"] as? String).flatMap { URL(string: $0.replacingOccurrences(of: "100x100", with: "1000x1000")) }
        return (album, art)
    }

    // MARK: Speech

    /// The words in the first 90 seconds, using the phone's best on-device transcriber.
    static func firstWords(_ url: URL) async -> String {
        var o = AudioEdit.Options(); o.end = 90
        guard case .success(let clip) = await AudioEdit.edit(url, options: o, format: .wav) else { return "" }
        defer { try? FileManager.default.removeItem(at: clip) }
        return (await BestSpeech.transcribe(clip))?.text.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    }

    /// A short, plain title for what was said: Apple Intelligence when the phone has it, otherwise the opening words.
    static func titleFromWords(_ words: String) async -> String {
        if AIEngine.isAvailable,
           let t = try? await AIEngine.run(
               instructions: "You name audio recordings. Reply with only a title of 2 to 6 words saying what the recording is about, like 'Plumber quote for kitchen sink' or 'Team standup about launch'. No quotes, no date.",
               prompt: String(words.prefix(1500)), timeout: 20, cloud: false) {
            let clean = t.trimmingCharacters(in: CharacterSet(charactersIn: "\"'“”.\n ")).components(separatedBy: "\n").first ?? ""
            if (2...8).contains(clean.split(separator: " ").count) { return clean }
        }
        return openingWords(words)
    }

    /// Fallback title: the first sentence, cut to about six words, with filler ("um", "so", "okay") taken off the front.
    static func openingWords(_ words: String) -> String {
        let first = words.components(separatedBy: CharacterSet(charactersIn: ".?!\n")).first ?? words
        var w = first.split(separator: " ").map(String.init)
        let filler: Set<String> = ["um", "uh", "so", "okay", "ok", "well", "hi", "hey", "hello", "right", "yeah", "and"]
        while let f = w.first, filler.contains(f.lowercased().trimmingCharacters(in: .punctuationCharacters)) { w.removeFirst() }
        let t = w.prefix(6).joined(separator: " ").trimmingCharacters(in: .punctuationCharacters)
        guard !t.isEmpty else { return L("Voice recording") }
        return t.prefix(1).uppercased() + t.dropFirst() + (w.count > 6 ? "…" : "")
    }

    // MARK: Save

    /// The file with its name, artist, album and cover written in, called by that name, in a place of its own.
    /// Videos and formats that can't carry a name are turned into M4A first (AudioTags handles the rest).
    static func save(_ src: URL, tags: AudioTags.Tags) async -> Result<URL, AudioTags.Failure> {
        var input = src
        if AudioTags.route(for: src) == .convert, case .success(let m4a) = await AudioEdit.edit(src, options: AudioEdit.Options(), format: .m4a) { input = m4a }
        return await AudioTags.write(input, tags: tags).map { ResultFile.place($0, as: "\(fileName(tags)).\($0.pathExtension)") }
    }

    // MARK: Names, dates, cover

    /// True for names a phone or app made up ("Shared-C14AB7", "IMG_4788", "New Recording 12", a UUID).
    static func looksMachineMade(_ s: String) -> Bool {
        let t = s.trimmingCharacters(in: .whitespaces)
        if t.isEmpty { return true }
        let patterns = ["^(shared|img|vid|audio|recording|new recording|voice|track|file|untitled)[-_ ]?[0-9a-f]*\\s*\\d*$",
                        "^[0-9a-f]{6,}(-[0-9a-f]+)*$", "^[\\d_\\- .]+$", "^tenzy-"]
        return patterns.contains { t.range(of: $0, options: [.regularExpression, .caseInsensitive]) != nil }
    }

    /// "Artist - Title" (or just the title), safe for Files.
    static func fileName(_ t: AudioTags.Tags) -> String {
        let base = t.artist.isEmpty || ["Voice recording", "Recording", L("Voice recording"), L("Recording")].contains(t.artist) ? t.title : "\(t.artist) - \(t.title)"
        let safe = base.components(separatedBy: CharacterSet(charactersIn: "/\\:?*\"<>|")).joined(separator: "-")
            .trimmingCharacters(in: .whitespaces)
        return safe.isEmpty ? "Audio" : String(safe.prefix(80))
    }

    /// A file with no date in it often says 1904 or 1970, the day its clock starts from.
    static func real(_ d: Date) -> Bool { d.timeIntervalSince1970 > 631_152_000 && d.timeIntervalSinceNow < 2 * 86_400 }
    private static func recordedDate(_ url: URL) async -> Date {
        let items = (try? await AVURLAsset(url: url).load(.commonMetadata)) ?? []
        if let d = items.first(where: { $0.commonKey == .commonKeyCreationDate }),
           let v = try? await d.load(.dateValue), real(v) { return v }
        return (try? url.resourceValues(forKeys: [.creationDateKey]).creationDate).flatMap { real($0) ? $0 : nil } ?? Date()
    }

    static func dayLine(_ d: Date) -> String {
        let f = DateFormatter(); f.setLocalizedDateFormatFromTemplate("d MMM yyyy"); return f.string(from: d)
    }

    static func albumName(for d: Date) -> String {
        let f = DateFormatter(); f.setLocalizedDateFormatFromTemplate("MMMM yyyy")
        return "\(L("Recordings")) · \(f.string(from: d))"
    }

    /// A 1000 px square cover: a warm two-tone gradient picked from the title, the recording's own waveform across the
    /// middle, and the title in large type. Every recording gets a cover that looks like it belongs to it.
    static func cover(title: String, subtitle: String, bars: [Float]) -> Data? {
        let side: CGFloat = 1000
        let palettes: [(UInt32, UInt32)] = [(0x8B5CF6, 0x4C1D95), (0xEA580C, 0x9A3412), (0x0EA5E9, 0x1E3A8A),
                                            (0x10B981, 0x064E3B), (0xE11D48, 0x7F1D1D), (0xF59E0B, 0xB45309)]
        let pick = palettes[abs(title.unicodeScalars.reduce(0) { $0 &* 31 &+ Int($1.value) }) % palettes.count]
        let c = { (h: UInt32) in UIColor(red: CGFloat((h >> 16) & 0xFF) / 255, green: CGFloat((h >> 8) & 0xFF) / 255, blue: CGFloat(h & 0xFF) / 255, alpha: 1) }
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1
        let img = UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: f).image { ctx in
            let cg = ctx.cgContext
            if let grad = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: [c(pick.0).cgColor, c(pick.1).cgColor] as CFArray, locations: [0, 1]) {
                cg.drawLinearGradient(grad, start: .zero, end: CGPoint(x: side, y: side), options: [])
            }
            // Waveform band.
            let shown = bars.isEmpty ? (0..<48).map { i in Float(0.3 + 0.5 * abs(sin(Double(i) * 0.7))) } : bars
            let n = CGFloat(shown.count), band: CGFloat = 300, mid: CGFloat = 430
            let step = (side - 160) / n
            UIColor.white.withAlphaComponent(0.85).setFill()
            for (i, v) in shown.enumerated() {
                let h = max(10, CGFloat(v) * band)
                let r = CGRect(x: 80 + CGFloat(i) * step + step * 0.2, y: mid - h / 2, width: step * 0.6, height: h)
                UIBezierPath(roundedRect: r, cornerRadius: r.width / 2).fill()
            }
            // Title + subtitle.
            let p = NSMutableParagraphStyle(); p.lineBreakMode = .byTruncatingTail
            let titleAttrs: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 78, weight: .heavy),
                                                             .foregroundColor: UIColor.white, .paragraphStyle: p]
            let subAttrs: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 40, weight: .semibold),
                                                           .foregroundColor: UIColor.white.withAlphaComponent(0.8), .paragraphStyle: p]
            (title as NSString).draw(with: CGRect(x: 80, y: 660, width: side - 160, height: 190),
                                     options: [.usesLineFragmentOrigin, .truncatesLastVisibleLine], attributes: titleAttrs, context: nil)
            (subtitle as NSString).draw(in: CGRect(x: 80, y: 870, width: side - 160, height: 56), withAttributes: subAttrs)
        }
        return img.jpegData(compressionQuality: 0.88)
    }
}
