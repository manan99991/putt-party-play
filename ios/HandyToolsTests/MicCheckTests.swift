import XCTest
import AVFoundation
@testable import HandyTools

/// 24 Dec (App Review, guideline 5): no call list any more. A microphone something else holds shows in three ways: iPhone refuses it, takes it away in the
/// middle, or gives nothing but dead silence. None of them may end in a recording of nothing without a word.
@MainActor final class MicCheckTests: XCTestCase {
    func testRefused() async throws {
        MicCheck.refuses = true; defer { MicCheck.refuses = false }
        XCTAssertFalse(MicCheck.open(options: []))
        XCTAssertEqual(MicCheck.diagnose(), MicCheck.denied ? .denied : .busy)
        let rec = QuickRecorder(); var why: MicCheck.Problem?; rec.start { why = $0 }
        for _ in 0..<50 where why == nil { try await Task.sleep(nanoseconds: 100_000_000) }
        XCTAssertNotNil(why, "refused without a word"); XCTAssertFalse(rec.running)
        XCTAssertTrue(MicCheck.text(.busy).contains("a call"), "the words name a call")
        let s = SpeechStream(); s.level(-160); XCTAssertNil(s.errorText)
    }
    func testInterrupted() async throws {
        let rec = QuickRecorder(); var why: MicCheck.Problem?; rec.start { why = $0 }
        for _ in 0..<50 where why == nil && !rec.running { try await Task.sleep(nanoseconds: 100_000_000) }
        try XCTSkipIf(!rec.running, "no microphone on this machine: \(String(describing: why))")
        try await Task.sleep(nanoseconds: 1_200_000_000)
        NotificationCenter.default.post(name: AVAudioSession.interruptionNotification, object: nil, userInfo: [AVAudioSessionInterruptionTypeKey: AVAudioSession.InterruptionType.began.rawValue])
        try await Task.sleep(nanoseconds: 300_000_000)
        XCTAssertFalse(rec.running); XCTAssertTrue(rec.interrupted); let f = try XCTUnwrap(rec.stop()); XCTAssertGreaterThan((try? Data(contentsOf: f).count) ?? 0, 500, "what was said before is gone")
    }
    func testSilentInputIsSaid() {
        var h = MicCheck.Hush(); let t = Date(timeIntervalSince1970: 1000)
        XCTAssertFalse(h.hears(-160, at: t)); XCTAssertFalse(h.hears(-160, at: t.addingTimeInterval(2.9))); XCTAssertTrue(h.hears(-160, at: t.addingTimeInterval(3.1))); XCTAssertFalse(h.hears(-160, at: t.addingTimeInterval(9)), "said once")
        XCTAssertFalse(h.hears(-85, at: t.addingTimeInterval(10))); XCTAssertFalse(h.hears(-120, at: t.addingTimeInterval(11))); XCTAssertTrue(h.hears(-120, at: t.addingTimeInterval(14.1)), "again after sound came back")
        var quiet = MicCheck.Hush(); for k in 0..<40 { XCTAssertFalse(quiet.hears(-92, at: t.addingTimeInterval(Double(k)))) }     // a quiet room isn't a dead microphone
        let rec = QuickRecorder(); rec.heard(-160, at: t); XCTAssertFalse(rec.silent); rec.heard(-160, at: t.addingTimeInterval(4)); XCTAssertTrue(rec.silent); rec.heard(-40, at: t.addingTimeInterval(5)); XCTAssertFalse(rec.silent)
        let s = SpeechStream(); s.level(-160, at: t); s.level(-160, at: t.addingTimeInterval(4)); XCTAssertEqual(s.errorText, MicCheck.text(.silent)); s.level(-30, at: t.addingTimeInterval(5)); XCTAssertNil(s.errorText)
        let f = AVAudioFormat(standardFormatWithSampleRate: 44_100, channels: 1)!, b = AVAudioPCMBuffer(pcmFormat: f, frameCapacity: 100)!; b.frameLength = 100; for i in 0..<100 { b.floatChannelData![0][i] = 0 }
        XCTAssertEqual(MicCheck.loudest(b), -160); b.floatChannelData![0][50] = 0.1; XCTAssertEqual(MicCheck.loudest(b), -20, accuracy: 0.1)
    }
}
