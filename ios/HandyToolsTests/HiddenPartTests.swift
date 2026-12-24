import XCTest
import AVFoundation
@testable import HandyTools

/// A film of two seconds red (with a tone), two green (kept) and two blue (with a tone), and one key picture at its very start: cut by copying,
/// the red stays in the file. Every finished file is read twice: as it plays, and with its edit list taken away, so everything in it shows.
final class HiddenPartTests: XCTestCase {
    private struct Seen { var red = 0, green = 0, blue = 0, loud = 0.0, seconds = 0.0; var clean: Bool { red <= 1 && blue <= 1 && green > 0 } }
    private func film(_ n: String, _ e: String) throws -> URL {
        let b = Bundle(for: HiddenPartTests.self)
        return try XCTUnwrap(b.url(forResource: n, withExtension: e) ?? b.url(forResource: n, withExtension: e, subdirectory: "Samples"), "\(n).\(e) is missing")
    }
    /// The same file without its edit list.
    private func bare(_ u: URL) throws -> URL {
        var d = try Data(contentsOf: u); let to = FileManager.default.temporaryDirectory.appendingPathComponent("bare-\(UUID().uuidString).\(u.pathExtension)")
        // Only inside `moov`: "edts" becomes "free".
        let moov = try XCTUnwrap(d.range(of: Data("moov".utf8), options: .backwards)); var at = moov.lowerBound
        while let r = d.range(of: Data("edts".utf8), in: at..<d.count) { d.replaceSubrange(r, with: Data("free".utf8)); at = r.upperBound }
        try d.write(to: to); return to
    }
    private func look(_ u: URL) async throws -> Seen {
        let a = AVURLAsset(url: u); var s = Seen(); s.seconds = try await a.load(.duration).seconds
        if let v = try await a.loadTracks(withMediaType: .video).first {
            let r = try AVAssetReader(asset: a), o = AVAssetReaderTrackOutput(track: v, outputSettings: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA]); r.add(o); r.startReading()
            while let b = o.copyNextSampleBuffer() {
                guard let p = CMSampleBufferGetImageBuffer(b) else { continue }
                CVPixelBufferLockBaseAddress(p, .readOnly); defer { CVPixelBufferUnlockBaseAddress(p, .readOnly) }
                let q = CVPixelBufferGetBaseAddress(p)!.assumingMemoryBound(to: UInt8.self) + CVPixelBufferGetHeight(p) / 2 * CVPixelBufferGetBytesPerRow(p) + CVPixelBufferGetWidth(p) / 2 * 4
                let (b, g, r) = (Int(q[0]), Int(q[1]), Int(q[2])); if r > g + 60 { s.red += 1 } else if b > g + 60 { s.blue += 1 } else { s.green += 1 }
            }
            XCTAssertEqual(r.status, .completed, "\(u.lastPathComponent) can't be read to its end")
        }
        if let t = try await a.loadTracks(withMediaType: .audio).first {
            let r = try AVAssetReader(asset: a), o = AVAssetReaderTrackOutput(track: t, outputSettings: [AVFormatIDKey: kAudioFormatLinearPCM, AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false, AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false, AVNumberOfChannelsKey: 1, AVSampleRateKey: 44_100]); r.add(o); r.startReading(); var n = 0
            while let b = o.copyNextSampleBuffer(), let k = CMSampleBufferGetDataBuffer(b) { var x = [Int16](repeating: 0, count: CMBlockBufferGetDataLength(k) / 2); CMBlockBufferCopyDataBytes(k, atOffset: 0, dataLength: x.count * 2, destination: &x); n += x.filter { abs(Int($0)) > 6_000 }.count }
            s.loud = Double(n) / 44_100      // the tone is over this for about 0.75 of its length
        }
        return s
    }
    private func check(_ u: URL?, _ what: String, hidden: Bool = true, longer: ClosedRange<Double>? = nil, soft: Bool = false, line: UInt = #line) async throws {      // soft: this film has one tone all through
        guard let u else { return XCTFail("\(what): nothing made", line: line) }
        let shown = try await look(u), all = try await look(try bare(u))
        print("AUDIT| CUT \(what): shown red \(shown.red) green \(shown.green) blue \(shown.blue) tone \(String(format: "%.2f", shown.loud)) s of \(String(format: "%.2f", shown.seconds)) s; everything in the file red \(all.red) green \(all.green) blue \(all.blue) tone \(String(format: "%.2f", all.loud)) s")
        XCTAssertTrue(shown.clean && (soft || shown.loud < 0.1), "\(what): the cut-off part shows", line: line)
        if hidden { XCTAssertTrue(all.clean && (soft || all.loud < 0.15), "\(what): the cut-off part is still in the file (red \(all.red), blue \(all.blue), tone \(all.loud) s)", line: line) }
        if let longer { XCTAssertTrue(longer.contains(shown.seconds), "\(what): \(shown.seconds) s long", line: line) }
        let own = await HiddenPart.inFile(u); if hidden { XCTAssertFalse(own, "\(what): the app's own look says something is hidden", line: line) }
    }
    /// Cut the way Photos does it: copied, with the red in front only hidden.
    private func copied(_ u: URL, _ kind: AVFileType, from: Double = 2.3, to: Double = 3.7) async throws -> URL {
        let s = try XCTUnwrap(AVAssetExportSession(asset: AVURLAsset(url: u), presetName: AVAssetExportPresetPassthrough)), out = FileManager.default.temporaryDirectory.appendingPathComponent("photos-\(UUID().uuidString).\(kind == .mov ? "mov" : "mp4")")
        s.timeRange = CMTimeRange(start: CMTime(seconds: from, preferredTimescale: 600), end: CMTime(seconds: to, preferredTimescale: 600)); s.outputURL = out; s.outputFileType = kind; await s.export()
        XCTAssertEqual(s.status, .completed); return out
    }

    func testEveryCutLeavesNothingBehind() async throws {
        for (n, e) in [("smp-redfilm", "mp4"), ("smp-redfilm-hevc", "mov")] {
            let f = try film(n, e), whole = try await look(f); XCTAssertTrue(whole.red > 50 && whole.blue > 50 && whole.loud > 2, "the film itself is wrong: \(whole)")
            let plain = await HiddenPart.inFile(f); XCTAssertFalse(plain, "\(n): nothing is hidden in the film itself")
            try await check(await VideoEngine.trim(f, start: 2.3, end: 3.7), "\(n), Trim", longer: 1.3...1.6)
            let step = ChainStep(block: .videoTrim, settings: ["start": "2.3", "end": "3.7"])
            if case .success(.video(let u)) = await ChainRunner.apply(step, to: .video(f)) { try await check(u, "\(n), the cutting step", longer: 1.3...1.6) } else { XCTFail("the cutting step") }
            let parts = await SendOn.make(f, plan: SendOn.Plan(pieces: [2.3...3.7], targetBytes: nil, lines: []), duration: 6, progress: { _ in })
            try await check(parts.first, "\(n), sent in parts")
        }
    }
    func testAClipThatWasCutAlreadyNeverShowsTheRest() async throws {
        // The third was cut by another program (Android's test clip): four green seconds shown, two red ones hidden.
        for (n, e, kind) in [("smp-redfilm", "mp4", AVFileType.mp4), ("smp-redfilm-hevc", "mov", .mov), ("smp-redtrim", "mp4", .mp4)] {
            let own = n == "smp-redtrim", cut = own ? try film(n, e) : try await copied(try film(n, e), kind), raw = try await look(try bare(cut)); print("AUDIT| CUT \(n) copied the way Photos does it: in the file red \(raw.red) blue \(raw.blue)")
            XCTAssertGreaterThan(raw.red, 10, "this clip hides nothing, so the test proves nothing"); let seen = await HiddenPart.inFile(cut); XCTAssertTrue(seen, "the app doesn't see it")
            if own {
                let long = 3.8...4.2
                for r in [10, 2, 0.5, 0.1] { try await check(await Respeed.make(cut, rate: r), "\(n), \(r)x", longer: 4 / r * 0.9...4 / r * 1.1 + 0.1, soft: true) }
                try await check(await VideoEngine.mute(cut), "\(n), sound off", longer: long, soft: true); try await check(await VideoEngine.toMP4(cut), "\(n), To MP4", longer: long, soft: true); try await check(await VideoEngine.trim(cut, start: 0, end: 4), "\(n), all of it cut out", longer: long, soft: true)
                try await check(await VideoJoin.join([cut, cut]), "\(n), joined twice", longer: 7.6...8.4, soft: true); if let s = await SizeTarget.video(url: cut, targetBytes: 5_000_000) { try await check(s, "\(n), under 5 MB", longer: long, soft: true) }
                continue
            }
            for r in [2.0, 0.5, 8, 1.5] { try await check(await Respeed.make(cut, rate: r), "\(n) cut, \(r)x", longer: 1.4 / r * 0.8...1.4 / r * 1.2 + 0.1) }
            try await check(await VideoEngine.mute(cut), "\(n) cut, sound off", longer: 1.3...1.6)
            try await check(await VideoEngine.toMP4(cut), "\(n) cut, To MP4", longer: 1.3...1.6)
            try await check(await VideoEngine.convertContainer(cut, type: .mov, ext: "mov"), "\(n) cut, to MOV", longer: 1.3...1.6)
            try await check(await VideoJoin.join([cut, cut]), "\(n) cut, joined twice", longer: 2.6...3.2)
            try await check(await VideoEngine.trim(cut, start: 0.2, end: 1.0), "\(n) cut, cut again", longer: 0.7...1.0)
            if case .success(.video(let u)) = await ChainRunner.apply(ChainStep(block: .videoRotate), to: .video(cut)) { try await check(u, "\(n) cut, turned", longer: 1.3...1.6) } else { XCTFail("\(n): not turned") }
            if case .success(let p) = await ChainRunner.apply(ChainStep(block: .stripLocation), to: .video(cut)) { if case .video(let u) = p { try await check(u, "\(n) cut, safe to share", longer: 1.3...1.6) } }
            let alone = await VideoEngine.extractAudio(cut), sound = try XCTUnwrap(alone), heard = try await look(try bare(sound)); XCTAssertLessThan(heard.loud, 0.15, "\(n): the sound alone holds \(heard.loud) s of the cut-off tone")
            try await check(await VideoEngine.layAudio(sound, under: cut), "\(n) cut, other sound", longer: 1.3...1.6)
            try await check(await VideoEngine.replaceAudio(video: cut, with: sound), "\(n) cut, voice changed", longer: 1.3...1.6)
            let sent = await SendOn.make(cut, plan: SendOn.Plan(pieces: [0...1.4], targetBytes: nil, lines: []), duration: 1.4, progress: { _ in }); try await check(sent.first, "\(n) cut, sent on whole", longer: 1.3...1.6)
            try await check(await VideoJoin.ramp(cut, moment: 0.4...0.9, rate: 0.5), "\(n) cut, slow moment")
            if let small = await SizeTarget.video(url: cut, targetBytes: 5_000_000) { try await check(small, "\(n) cut, under 5 MB") }
        }
    }
}
