import XCTest
import AVFoundation
@testable import HandyTools

/// Sleep's night listening: what it records over a whole night, and that a clip really plays back.
final class NightListenTests: XCTestCase {
    /// Feeds a night, ten levels a second, and returns the clips.
    private func night(_ minutes: Int, _ level: (Double) -> Double) -> SoundEventDetector {
        var d = SoundEventDetector()
        for i in 0..<(minutes * 600) { let t = Double(i) / 10; _ = d.feed(db: level(t), at: t) }
        return d
    }

    /// A fan coming on after ten minutes is one clip, not one a minute until morning.
    func testAFanIsNotRecordedAllNight() {
        let d = night(480) { $0 < 600 ? 34 : 52 + sin($0) }
        XCTAssertLessThanOrEqual(d.events.count, 2)
        XCTAssertFalse(d.recording)
        XCTAssertGreaterThan(d.baselineDB, 48)
    }

    /// Something loud over the fan is still heard.
    func testANoiseOverTheFanIsStillCaught() {
        let d = night(60) { t in t < 600 ? 34 : (t > 2400 && t < 2403 ? 75 : 52) }
        XCTAssertEqual(d.events.last?.peakDB, 75)
        XCTAssertEqual(d.events.last?.start ?? 0, 2400, accuracy: 1)
    }

    /// Snoring (loud, then quiet, over and over) goes on being recorded: it isn't taken for the room's own sound.
    func testSnoringKeepsBeingRecorded() {
        let d = night(30) { t in t < 300 ? 34 : (t.truncatingRemainder(dividingBy: 5) < 2 ? 58 : 35) }
        XCTAssertGreaterThan(d.events.count, 15)
        XCTAssertLessThan(d.baselineDB, 40)
    }

    /// Stopping (or a call) in the middle of a clip keeps it.
    func testStoppingMidClipKeepsIt() {
        var d = SoundEventDetector()
        for i in 0..<30 { _ = d.feed(db: i < 10 ? 34 : 60, at: Double(i) / 10) }
        XCTAssertTrue(d.recording)
        XCTAssertTrue(d.close(at: 3))
        XCTAssertEqual(d.events.count, 1)
        XCTAssertEqual(d.events[0].end, 3)
        XCTAssertFalse(d.close(at: 4), "nothing left to keep")
    }

    /// The clip's file opens, lasts as long as what was recorded, holds the sound, and is far smaller than raw audio.
    func testTheClipPlaysBackAndIsSmall() throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("night-\(UUID().uuidString)")
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }
        let fmt = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: 48_000, channels: 1))
        var file = NightClip.open(in: dir, format: fmt)
        let url = try XCTUnwrap(file?.url)
        for k in 0..<120 {                                     // about ten seconds, in the microphone's own piece size
            let b = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: fmt, frameCapacity: 4096)); b.frameLength = 4096
            for i in 0..<4096 { b.floatChannelData![0][i] = 0.4 * sinf(Float(k * 4096 + i) * 2 * .pi * 220 / 48_000) }
            try file?.write(from: b)
        }
        file = nil
        let back = try AVAudioFile(forReading: url)
        XCTAssertEqual(Double(back.length) / back.processingFormat.sampleRate, 10.24, accuracy: 0.2)
        let mid = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: back.processingFormat, frameCapacity: 48_000))
        back.framePosition = 96_000; try back.read(into: mid, frameCount: 48_000)
        let p = mid.floatChannelData![0]
        let rms = sqrt((0..<Int(mid.frameLength)).reduce(Float(0)) { $0 + p[$1] * p[$1] } / Float(mid.frameLength))
        XCTAssertEqual(rms, 0.283, accuracy: 0.05)
        XCTAssertLessThan(try Data(contentsOf: url).count, 10 * 48_000 * 4 / 5)
    }
}
