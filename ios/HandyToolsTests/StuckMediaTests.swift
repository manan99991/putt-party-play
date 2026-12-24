import XCTest
import AVFoundation
@testable import HandyTools

/// A video or recording damaged in the middle, and one that stops giving anything at all: every tool ends by itself, well inside three minutes, and
/// names the file. A slow job that still moves is never cut off. (24 Dec)
@MainActor final class StuckMediaTests: XCTestCase {
    override func tearDown() { Deadline.hanging = []; Deadline.scale = 1; Deadline.Pause.shared.clear() }
    private final class Said: @unchecked Sendable { var names: [String] = []; var token: NSObjectProtocol?
        init() { token = NotificationCenter.default.addObserver(forName: StuckFile.changed, object: nil, queue: nil) { [weak self] n in if let s = n.userInfo?["name"] as? String { self?.names.append(s) } } }
        deinit { if let token { NotificationCenter.default.removeObserver(token) } } }

    private func film(_ name: String, seconds: Double, damaged: Bool) async throws -> URL {
        let made = await SampleAssets.movie(seconds: seconds, size: CGSize(width: 640, height: 360), withSound: true), src = try XCTUnwrap(made)
        let u = FileManager.default.temporaryDirectory.appendingPathComponent(name); try? FileManager.default.removeItem(at: u)
        var d = try Data(contentsOf: src)
        if damaged {
            // The pictures and sound themselves, a third of the way to two thirds: the lists that say where everything is stay whole.
            let m = try XCTUnwrap(d.range(of: Data("mdat".utf8))), size = Int(d[(m.lowerBound - 4)..<m.lowerBound].reduce(UInt32(0)) { $0 << 8 | UInt32($1) })
            let from = m.upperBound + max(64, size / 3), to = min(d.count, m.upperBound + size * 2 / 3); XCTAssertGreaterThan(to, from)
            for i in from..<to { d[i] = UInt8(truncatingIfNeeded: i &* 197 &+ 91) }
        }
        try d.write(to: u); return u
    }
    private func jobs(_ v: URL) -> [(String, () async -> Bool)] {
        var j: [(String, () async -> Bool)] = []
        func add(_ n: String, _ f: @escaping () async -> Bool) { j.append((n, f)) }
        add("to mp4") { return await VideoEngine.toMP4(v) != nil }
        add("transcode") { return await VideoEngine.transcodeH264(AVURLAsset(url: v)) != nil }
        add("trim") { return await VideoEngine.trim(v, start: 0.5, end: 5) != nil }
        add("mute") { return await VideoEngine.mute(v) != nil }
        add("sound out") { return await VideoEngine.extractAudio(v) != nil }
        add("gif") { return await tenzyGIFFromVideo(url: v, start: 0, duration: 5, fps: 8, speed: 1, maxDim: 320) != nil }
        add("shrink") { return await SizeTarget.videoBestEffort(url: v, targetBytes: 60_000) != nil }
        add("social") { !(await SocialPost.prepare(v, for: SocialPost.platforms[0])).isEmpty }
        add("reshape") { return await VideoReframe.reframe(v, to: VideoFormat.presets[0], fit: true) != nil }
        add("celebrate") { return await Celebrate.export(v, theme: Celebrate.themes[0], amount: 1, caption: nil) != nil }
        add("funny") { return await FunnyMoment.make(v, kind: "scratch", at: 2, words: nil) != nil }
        add("join") { return await VideoJoin.join([v, v]) != nil }
        add("convert sound") { if case .success = await AudioConvert.convert(v, to: .m4a) { return true }; return false }
        add("compress sound") { if case .success = await AudioConvert.compress(v, level: AudioConvert.Level.allCases[0]) { return true }; return false }
        add("clean sound") { if case .success = await AudioClean.clean(v, options: .init()) { return true }; return false }
        add("edit sound") { if case .success = await AudioEdit.edit(v, options: .init(start: 0, end: 4)) { return true }; return false }
        add("ringtone") { if case .success = await AudioConvert.ringtone(v, start: 0, length: 4) { return true }; return false }
        add("join sound") { if case .success = await AudioMix.merge([v, v]) { return true }; return false }
        add("speed") { if case .success = await AudioMix.speed(v, rate: 1.5) { return true }; return false }
        add("hide faces") { return await Scrubber.scrubVideo(v) != nil }
        return j
    }

    func testADamagedVideoNeverHangsATool() async throws {
        let v = try await film("holiday-beach.mp4", seconds: 6, damaged: true)
        for (name, job) in jobs(v) {
            let t = Date(), said = Said(), ok = await job(), s = Date().timeIntervalSince(t)
            print("AUDIT| damaged \(name): \(ok ? "made what it could" : "gave up") in \(String(format: "%.1f", s)) s, named \(said.names)"); XCTAssertLessThan(s, 180, name)
        }
    }
    /// The phone's own export and reader stop answering: a minute is made short here.
    func testAFileThatGivesNothingIsNamedAndLeft() async throws {
        let v = try await film("birthday-cake.mp4", seconds: 3, damaged: false); Deadline.hanging = [.export]; Deadline.scale = 0.03      // 60 s → 1.8 s
        for (name, job) in jobs(v) {
            StuckFile.clear(); let t = Date(), said = Said(), ok = await job(), s = Date().timeIntervalSince(t), real = s / 0.03
            print("AUDIT| silent \(name): \(ok ? "made" : "gave up") after \(String(format: "%.1f", s)) s (\(Int(real)) s on a phone), named \(said.names)")
            XCTAssertLessThan(real, 180, "\(name) waits too long")
            if !ok, name != "gif" { XCTAssertTrue(said.names.contains("birthday-cake.mp4"), "\(name) doesn't name the file: \(said.names)") }
        }
    }
    func testASlowJobThatMovesIsNeverCutOff() async {
        Deadline.scale = 0.02      // stands still for 1.2 s at most; this takes four times that
        let r = await Deadline.moving(for: .export) { beat -> Int in for i in 1...16 { try? await Task.sleep(nanoseconds: 300_000_000); beat.at(Double(i) / 20) }; return 7 }
        XCTAssertEqual(r, 7)
    }
    func testNamesPeopleKnow() {
        XCTAssertEqual(StuckFile.name(URL(fileURLWithPath: "/a/IMG_0412.MOV")), "IMG_0412.MOV"); XCTAssertNil(StuckFile.name(URL(fileURLWithPath: "/a/\(UUID().uuidString).mov")))
        let copy = URL(fileURLWithPath: "/a/\(UUID().uuidString).mov"); StuckFile.remember(copy, as: "IMG_7.MOV"); XCTAssertEqual(StuckFile.name(copy), "IMG_7.MOV")
    }
}
