import AVFoundation
import Foundation

/// A second, plain copy of whatever is being recorded, written as it's spoken. The recording itself can only be played once it's finished; if
/// iPhone closes Tenzy in the middle, that file is lost. This one (AAC in its bare form, where every fraction of a second stands on its own)
/// plays up to the last moment written, and is made into a proper recording the next time Tenzy opens. Removed when all went well.
enum RecordingSafety {
    static var folder: URL {
        let f = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("Recording", isDirectory: true)
        try? FileManager.default.createDirectory(at: f, withIntermediateDirectories: true)
        return f
    }
    /// Files of this run of the app are still being written; only older ones are looked at.
    private static let opened = Date()

    /// `tag` says where it belongs: "sound", or "diary-good" / "diary-bad". nil when it can't be made: the recording goes on without it.
    static func begin(tag: String) -> AVAudioRecorder? {
        let u = folder.appendingPathComponent("\(Int(Date().timeIntervalSince1970))_\(tag)_\(UUID().uuidString.prefix(6)).aac")
        let settings: [String: Any] = [AVFormatIDKey: Int(kAudioFormatMPEG4AAC), AVSampleRateKey: 44100, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 64_000]
        guard let r = try? AVAudioRecorder(url: u, settings: settings), r.record() else { try? FileManager.default.removeItem(at: u); return nil }
        return r
    }
    static func end(_ r: AVAudioRecorder?) { guard let r else { return }; r.stop(); try? FileManager.default.removeItem(at: r.url) }

    struct Rescued: Equatable { let began: Date; let tag: String; let file: URL; let seconds: Double }

    /// What was left behind by a run that didn't end by itself, as playable .m4a files.
    static func leftovers(in dir: URL = folder, before: Date = opened) async -> [Rescued] {
        var out: [Rescued] = []
        for u in ((try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []).filter({ $0.pathExtension == "aac" }).sorted(by: { $0.path < $1.path }) {
            let p = u.deletingPathExtension().lastPathComponent.split(separator: "_").map(String.init)
            guard p.count >= 2, let t = Double(p[0]), t < before.timeIntervalSince1970 else { continue }
            guard let f = try? AVAudioFile(forReading: u), f.fileFormat.sampleRate > 0, case let s = Double(f.length) / f.fileFormat.sampleRate, s > 1 else { continue }
            let began = Date(timeIntervalSince1970: t), time = DateFormatter(); time.locale = Locale(identifier: "en_US_POSIX"); time.dateFormat = "yyyy-MM-dd HH.mm"
            let m4a = FileManager.default.temporaryDirectory.appendingPathComponent("\(L("Recording")) \(time.string(from: began)).m4a")
            try? FileManager.default.removeItem(at: m4a)
            var made = u
            if let x = AVAssetExportSession(asset: AVURLAsset(url: u, options: [AVURLAssetPreferPreciseDurationAndTimingKey: true]), presetName: AVAssetExportPresetAppleM4A) {
                x.outputURL = m4a; x.outputFileType = .m4a
                if await ExportGuard.run(x) { made = m4a }
            }
            out.append(Rescued(began: began, tag: p[1], file: made, seconds: s))
        }
        return out
    }

    /// Run once after Tenzy opens: each is put where it belongs, and said.
    @MainActor static func rescue() async {
        for r in await leftovers() {
            var words = "", ok = true
            let time = r.began.formatted(date: Calendar.current.isDateInToday(r.began) ? .omitted : .abbreviated, time: .shortened)
            if r.tag.hasPrefix("diary-"), let mood = DayDiary.Mood(rawValue: String(r.tag.dropFirst(6))) {
                let n = DayDiary.Note(at: r.began, mood: mood, audio: DiaryStore.shared.storeAudio(r.file, keepOriginal: true), seconds: r.seconds)
                ok = n.audio != nil && DiaryStore.shared.log(mood, at: r.began, note: n) != nil
                words = String(format: L("Your recording from %@ was kept. It's in your diary."), time)
            } else {
                RunHistory.add(Outbox(files: [r.file]), tool: L("Recording"))
                words = String(format: L("Your recording from %@ was kept. It's in My stuff, under Results."), time)
            }
            // The safety copy goes only once the recording is safely somewhere else.
            guard ok else { continue }
            for u in (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? [] where u.lastPathComponent.hasPrefix("\(Int(r.began.timeIntervalSince1970))_\(r.tag)_") { try? FileManager.default.removeItem(at: u) }
            NotificationCenter.default.post(name: .recordingKept, object: words)
        }
    }
}

extension Notification.Name { static let recordingKept = Notification.Name("handytools.recordingKept") }
