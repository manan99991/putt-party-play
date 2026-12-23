import XCTest
import AVFoundation
@testable import HandyTools

/// What the audio tools really hand back, measured from the files: noise under a voice, loudness across clips, what was cut out.
final class StrengthAudioTests: XCTestCase {
    private var made: [URL] = []
    override func tearDown() { made.forEach { try? FileManager.default.removeItem(at: $0) }; made = [] }

    private func file(_ x: [Float], rate: Double = 44_100, channels: Int = 1) throws -> URL {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("strength-\(UUID().uuidString).wav"); made.append(u)
        let w = try XCTUnwrap(AudioStream.Writer(url: u, settings: AudioStream.settings(.wav, rate: rate, channels: channels), channels: channels))
        var f = [Float](repeating: 0, count: channels)
        for v in x { for c in 0..<channels { f[c] = v }; f.withUnsafeBufferPointer { w.push($0.baseAddress!) } }
        XCTAssertTrue(w.finish()); return u
    }
    private func sound(_ u: URL, rate: Double = 44_100) async -> [Float] {
        made.append(u); var out: [Float] = []
        _ = await AudioStream.read(u, rate: rate, channels: 1) { c, _ in out.append(contentsOf: c); return true }
        return out
    }
    private func dB(_ x: ArraySlice<Float>) -> Double { 10 * log10(Double(x.reduce(0) { $0 + $1 * $1 }) / Double(max(1, x.count)) + 1e-12) }
    private func tone(_ hz: Double, _ seconds: Double, _ level: Float, rate: Double = 44_100) -> [Float] { (0..<Int(seconds * rate)).map { level * Float(sin(2 * .pi * hz * Double($0) / rate)) } }
    private func hiss(_ n: Int, _ level: Float) -> [Float] {
        var s: UInt64 = 7; return (0..<n).map { _ in s = s &* 6364136223846793005 &+ 1442695040888963407; return level * (Float(s >> 40) / Float(1 << 23) - 1) }
    }
    /// How much of `x` is not these pitches, in dB: the noise left under the "voice".
    private func rest(_ x: ArraySlice<Float>, _ hz: [Double], rate: Double = 44_100) -> Double {
        var y = Array(x); let n = Double(y.count)
        for f in hz { for (a, b) in [(sin as (Double) -> Double, 0), (cos as (Double) -> Double, 0)] {
            _ = b; let k = y.indices.reduce(0.0) { $0 + Double(y[$1]) * a(2 * .pi * f * Double($1) / rate) } * 2 / n
            for i in y.indices { y[i] -= Float(k * a(2 * .pi * f * Double(i) / rate)) }
        } }
        return dB(y[...])
    }

    // MARK: Audio Cleanup

    func testNoiseIsTakenOutFromUnderTheVoiceToo() async throws {
        let rate = 44_100.0, n = Int(8 * rate), pitches = [220.0, 440, 660, 880]
        var x = hiss(n, 0.05)
        func speaking(_ i: Int) -> Bool { let t = Double(i) / rate; return t > 0.8 && t.truncatingRemainder(dividingBy: 1.6) < 1.0 }
        for f in pitches { let t = tone(f, 8, 0.09); for i in 0..<n where speaking(i) { x[i] += t[i] } }
        var o = AudioClean.Options(); o.normalize = false; o.highPass = false
        guard case .success(let u) = await AudioClean.clean(try file(x), options: o, format: .wav) else { return XCTFail("nothing came out") }
        let y = await sound(u); XCTAssertEqual(y.count, n, accuracy: 2_000, "the length changed")
        let word = Int(3.4 * rate)..<Int(4.1 * rate), gap = Int(4.35 * rate)..<Int(4.7 * rate)
        XCTAssertLessThan(dB(y[gap]), dB(x[gap]) - 10, "the gaps are quieter")
        XCTAssertLessThan(rest(y[word], pitches), rest(x[word], pitches) - 6, "the hiss is still there under the words")
        XCTAssertEqual(dB(y[word]), dB(x[word]), accuracy: 1.5, "the voice itself is as loud as it was")
    }
    func testASongWithNoNoiseIsLeftAlone() async throws {
        let song = zip(tone(220, 5, 0.12), tone(330, 5, 0.12)).map { $0 + $1 }
        var o = AudioClean.Options(); o.normalize = false; o.highPass = false
        let both = try file(song, channels: 2)
        guard case .success(let u) = await AudioClean.clean(both, options: o, format: .wav) else { return XCTFail() }
        // Both read the same way: two channels heard as one are 3 dB louder than either.
        let y = await sound(u), was = await sound(both); XCTAssertEqual(dB(y[20_000..<180_000]), dB(was[20_000..<180_000]), accuracy: 0.3)
    }

    // MARK: Join

    func testAQuietClipIsAsLoudAsTheOthersAndTheyFollowInOrder() async throws {
        let a = try file(tone(300, 3, 0.4)), b = try file(tone(600, 3, 0.03))
        guard case .success(let u) = await AudioMix.merge([a, b], gap: 1) else { return XCTFail() }
        let y = await sound(u); XCTAssertEqual(Double(y.count) / 44_100, 7, accuracy: 0.2)
        let one = y[44_100..<88_200], two = y[220_500..<264_600]
        XCTAssertEqual(dB(one), dB(two), accuracy: 2.5, "one clip is louder than the other")
        XCTAssertLessThan(rest(one, [300]), dB(one) - 15, "the first clip comes first"); XCTAssertLessThan(rest(two, [600]), dB(two) - 15, "then the second")
        XCTAssertLessThan(dB(y[145_000..<165_000]), -55, "the pause is silent")
        guard case .success(let as_is) = await AudioMix.merge([a, b], even: false) else { return XCTFail() }
        let z = await sound(as_is); XCTAssertGreaterThan(dB(z[44_100..<88_200]) - dB(z[180_000..<220_000]), 18, "left alone when that is asked for")
    }
    func testBlendedClipsOverlapWithoutAHoleOrABump() async throws {
        let a = try file(tone(300, 6, 0.2)), b = try file(tone(500, 6, 0.2))
        guard case .success(let u) = await AudioMix.merge([a, b], blend: 2) else { return XCTFail() }
        let y = await sound(u); XCTAssertEqual(Double(y.count) / 44_100, 10, accuracy: 0.2)
        var levels: [Double] = []
        for half in 2..<18 { let from = half * 22_050; levels.append(dB(y[from..<(from + 17_640)])) }
        XCTAssertLessThan((levels.max() ?? 0) - (levels.min() ?? 0), 2.5, "\(levels)")
    }

    // MARK: Trim & Fade

    func testTheMiddleCanBeCutOut() async throws {
        let src = try file(tone(300, 3, 0.2) + tone(900, 2, 0.2) + tone(500, 3, 0.2))
        var o = AudioEdit.Options(); o.start = 3; o.end = 5; o.cutOut = true
        guard case .success(let u) = await AudioEdit.edit(src, options: o, format: .wav) else { return XCTFail() }
        let y = await sound(u); XCTAssertEqual(Double(y.count) / 44_100, 6, accuracy: 0.05)
        XCTAssertLessThan(rest(y[44_100..<110_250], [300]), -45, "the start is untouched"); XCTAssertLessThan(rest(y[154_350..<242_550], [500]), -45, "the end follows straight on")
        o.start = 0; o.end = 8
        if case .success = await AudioEdit.edit(src, options: o) { XCTFail("cutting out everything can't make a clip") }
    }

    // MARK: Convert, Compress, Ringtone

    func testFLACIsExactlyTheSameSoundAndSmaller() async throws {
        let x = zip(tone(300, 4, 0.2), hiss(176_400, 0.002)).map { $0 + $1 }, wav = try file(x)
        guard case .success(let u) = await AudioConvert.convert(wav, to: .flac) else { return XCTFail("no FLAC") }
        XCTAssertEqual(try Data(contentsOf: u).prefix(4), Data("fLaC".utf8)); let y = await sound(u), was = await sound(wav)
        XCTAssertEqual(y.count, was.count); XCTAssertLessThan(zip(y, was).map { abs($0 - $1) }.max() ?? 1, 0.0001, "something was lost")
        XCTAssertLessThan(SizeTarget.fileSize(u) ?? .max, (SizeTarget.fileSize(wav) ?? 0) * 8 / 10)
    }
    func testAVeryLongRecordingFitsAnEmail() async throws {
        let three = AudioConvert.level(fitting: 25_000_000, seconds: 3 * 3600); XCTAssertEqual(three.level, .tiny); XCTAssertTrue(three.fits)
        guard case .success(let r) = await AudioConvert.compress(try file(tone(500, 20, 0.2)), level: .tiny) else { return XCTFail() }
        made.append(r.url); XCTAssertEqual(r.level, .tiny, "this phone's encoder refused it")
        XCTAssertLessThan(SizeTarget.fileSize(r.url) ?? .max, AudioConvert.Level.tiny.estimatedBytes(seconds: 20) * 13 / 10, "bigger than promised")
        let y = await sound(r.url, rate: 16_000); XCTAssertEqual(Double(y.count) / 16_000, 20, accuracy: 0.3); XCTAssertLessThan(rest(y[32_000..<48_000], [500], rate: 16_000), dB(y[32_000..<48_000]) - 12, "you can't hear what it was")
    }
    func testARingtoneIsOneiPhoneTakes() async throws {
        guard case .success(let u) = await AudioConvert.ringtone(try file(tone(400, 45, 0.2)), start: 3, length: 30, fade: 1) else { return XCTFail() }
        made.append(u); XCTAssertEqual(u.pathExtension, "m4a")
        let s = try await AVURLAsset(url: u).load(.duration).seconds; XCTAssertLessThanOrEqual(s, 30.0); XCTAssertGreaterThan(s, 29.3)
        let y = await sound(u); XCTAssertLessThan(dB(y[0..<2_000]), dB(y[88_200..<90_200]) - 15, "it starts softly")
    }
}
