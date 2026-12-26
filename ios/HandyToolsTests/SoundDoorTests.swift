import XCTest
import AVFoundation
@testable import HandyTools

/// An old phone's voice note closed the whole app (24 Dec), so every way into a tool that takes sound is given the files people really have: old phones'
/// notes, empty and cut-off ones, and ones with the wrong ending. None may close the app, hang, or hand over an empty file as if it were done.
@MainActor final class SoundDoorTests: XCTestCase {
    private func files() throws -> [(String, URL)] {
        let b = Bundle(for: Self.self), dir = FileManager.default.temporaryDirectory.appendingPathComponent("door-\(UUID().uuidString)", isDirectory: true); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        func own(_ n: String, _ e: String) throws -> Data { try Data(contentsOf: try XCTUnwrap(b.url(forResource: "door-" + n, withExtension: e) ?? b.url(forResource: "door-" + n, withExtension: e, subdirectory: "Sounds"), n)) }
        let amr = try own("phone", "amr"), old = try own("nokia", "3gp"), memo = try own("memo", "m4a")
        let list: [(String, Data)] = [("old phone.amr", amr), ("old phone.3gp", old), ("amr as.m4a", amr), ("amr as.mp3", amr), ("amr as.wav", amr), ("3gp as.amr", old), ("memo.m4a", memo), ("memo as.amr", memo), ("memo as.mp3", memo), ("empty.m4a", Data()), ("empty.amr", Data()), ("header only.amr", Data("#!AMR\n".utf8)),
            ("cut off.amr", amr.prefix(301)), ("cut off.m4a", memo.prefix(memo.count / 2)), ("cut off.3gp", old.prefix(old.count / 2)), ("words as.mp3", Data("This is a page of words, not a sound.".utf8)), ("noise as.m4a", Data((0..<4_000).map { UInt8(truncatingIfNeeded: $0 &* 197 &+ 91) })), ("no ending", amr)]
        return try list.map { n, d in let u = dir.appendingPathComponent(n); try d.write(to: u); return (n, u) }
    }
    private func ok<T>(_ r: Result<T, some Error>) -> T? { if case .success(let v) = r { return v }; return nil }

    func testNoSoundFileClosesATool() async throws {
        for (name, raw) in try files() {
            print("AUDIT| DOOR begins \(name)")       // the last one named is the one that closed the app
            guard let u = AudioIntake.local(raw)?.url else { print("AUDIT| DOOR \(name): not taken"); continue }
            let info = await AudioStream.info(u), real = (info?.duration ?? 0) > 0.05; var said: [String] = []
            func note(_ tool: String, _ out: URL?) async { if let out { let s = await AudioStream.info(out)?.duration ?? 0; said.append("\(tool) \(String(format: "%.1f", s)) s"); XCTAssertGreaterThan(s, 0.02, "\(name), \(tool): an empty file came out as if it were done") } else { said.append("\(tool) no") } }
            // The steps under every page that takes sound, and under Make it, the Share sheet's hand-over and built tools.
            await note("convert", ok(await AudioConvert.convert(u, to: .m4a))); await note("convert wav", ok(await AudioConvert.convert(u, to: .wav))); await note("shrink", ok(await AudioConvert.compress(u, level: AudioConvert.Level.allCases[0]))?.url); await note("ringtone", ok(await AudioConvert.ringtone(u, start: 0, length: 2)))
            await note("clean", ok(await AudioClean.clean(u, options: .init()))); await note("edit", ok(await AudioEdit.edit(u, options: .init(start: 0, end: 1)))); await note("join", ok(await AudioMix.merge([u, u]))); await note("speed", ok(await AudioMix.speed(u, rate: 2)))
            _ = await AudioEdit.analyze(u); _ = await RingtoneSmart.levels(u); _ = await AudioTags.read(u); _ = MusicTrack.envelope(u); _ = await MusicTrack.describe(u); _ = ChainMedia.seconds(u); _ = await VideoEngine.duration(u); _ = FileReaders.read(raw); _ = FormatFix.entry(raw)
            await note("soundtrack", MusicTrack.soundtrack(MusicTrack.Pick(song: MusicTrack.Song(id: "t", title: "t", artist: "", seconds: 1, url: u), file: u), length: 1))
            // Every voice's road: as it is, by pitch, and in parts.
            let src = await ChainMedia.voiceSource(u); for v in ["chipmunk", "robot", "autotune"] { if let src, let made = await ChainMedia.voiced(src, voice: v) { XCTAssertGreaterThan(made.0.count, 100, "\(name), \(v)") } }
            if src != nil { await note("in parts", await ChainMedia.longVoice(u, voice: "deep", part: 0.4)) }
            // What writing out does before it listens.
            let opens = await Transcriber.opens(u), ready = await Transcriber.readableAudioURL(for: u); if opens, let f = SoundFile.open(ready) { _ = f.length; _ = f.framePosition; let p = AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: 4_000)!; try? f.read(into: p); said.append("listen \(f.length > 0 ? "yes" : "no")") } else { said.append("listen no") }
            // As a step, the way a built tool and the Share sheet run it.
            let d = try Data(contentsOf: raw), ext = raw.pathExtension; if case .success(let p) = await ChainRunner.apply(ChainStep(block: .voiceChange, settings: ["voice": "deep"]), to: .file(d, ext: ext)) { said.append("step yes"); if case .file(let out, _) = p { XCTAssertGreaterThan(out.count, 100, name) } } else { said.append("step no") }
            let heard = await AudioStream.plays(raw); if !heard { print("AUDIT| DOOR \(name) says: \(AudioStream.whyNot(raw))") }; if name.hasPrefix("memo") { XCTAssertTrue(heard, name) }
            print("AUDIT| DOOR \(name) (\(real ? String(format: "%.1f s", info?.duration ?? 0) : "nothing to hear")): \(said.joined(separator: ", "))")
            if name == "memo.m4a" || name == "memo as.mp3" { XCTAssertTrue(real); XCTAssertFalse(said.contains("step no"), name) }
        }
    }
}
