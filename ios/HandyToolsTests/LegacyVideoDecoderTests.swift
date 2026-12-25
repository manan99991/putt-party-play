import XCTest
import AVFoundation
import CoreMedia
@testable import HandyTools

/// 18 Dec (Manan's .vob that sat on "converting…"): opening an old video must PLAY straight away, decoding on the fly, with
/// NO full-file transcode first. These prove the streaming decoder behind the player: the first picture comes out fast and
/// from the start of the file (not after the whole thing is processed), picture and sound both stream, and simply viewing
/// writes no MP4 — converting only happens when the person saves. Made-up fixtures only (FFmpeg colour bars + a tone).
final class LegacyVideoDecoderTests: XCTestCase {
    private var vob: URL { Bundle(for: Self.self).url(forResource: "dvd-sample", withExtension: "vob")! }
    private var wmv: URL { Bundle(for: Self.self).url(forResource: "clip", withExtension: "wmv")! }

    /// (a) The .vob starts playing without a full-file transcode: the first picture is out in a moment, from the start of
    /// the file (the reader has barely moved through it), and more pictures follow.
    func testVobStartsPlayingWithoutAFullTranscodeFirst() throws {
        let dec = try LegacyVideoDecoder(url: vob)
        let begin = Date()
        var firstVideoAt: TimeInterval?
        var progressAtFirst = 1.0
        var videos = 0
        loop: for _ in 0..<2000 {
            switch dec.next() {
            case .video:
                videos += 1
                if firstVideoAt == nil { firstVideoAt = Date().timeIntervalSince(begin); progressAtFirst = dec.progress }
                if videos >= 10 { break loop }
            case .audio: break
            case .end: break loop
            }
        }
        let t = try XCTUnwrap(firstVideoAt, "no picture ever came out of the reader")
        XCTAssertLessThan(t, 3.0, "the first picture took too long to decode (\(t)s)")
        // The first picture came from the start of the file — nowhere near the whole thing was processed first.
        XCTAssertLessThan(progressAtFirst, 0.5, "the first picture only appeared after most of the file was read (\(progressAtFirst))")
        XCTAssertGreaterThanOrEqual(videos, 10, "the reader didn't keep streaming pictures")
    }

    /// (a) The .wmv plays on the fly too.
    func testWmvStartsPlayingOnTheFly() throws {
        let dec = try LegacyVideoDecoder(url: wmv)
        var videos = 0
        let begin = Date()
        loop: for _ in 0..<2000 {
            switch dec.next() {
            case .video: videos += 1; if videos >= 5 { break loop }
            case .audio: break
            case .end: break loop
            }
        }
        XCTAssertGreaterThanOrEqual(videos, 5, "the WMV never produced pictures")
        XCTAssertLessThan(Date().timeIntervalSince(begin), 3.0)
    }

    /// Picture AND sound both stream out, each as a ready `CMSampleBuffer` with a sensible time.
    func testPictureAndSoundBothStream() throws {
        let dec = try LegacyVideoDecoder(url: vob)
        XCTAssertTrue(dec.hasAudio, "the DVD sample has a sound track")
        XCTAssertGreaterThan(dec.outW, 0); XCTAssertGreaterThan(dec.outH, 0)
        var video = 0, audio = 0
        var lastVideoPts = CMTime.negativeInfinity
        loop: for _ in 0..<4000 {
            switch dec.next() {
            case .video(let s):
                video += 1
                let pts = CMSampleBufferGetPresentationTimeStamp(s)
                XCTAssertTrue(pts.isValid && pts.seconds >= 0)
                XCTAssertGreaterThan(pts, lastVideoPts, "picture times must move forward")
                lastVideoPts = pts
            case .audio(let s):
                audio += 1
                XCTAssertTrue(CMSampleBufferGetPresentationTimeStamp(s).isValid)
            case .end: break loop
            }
            if video >= 20 && audio >= 5 { break loop }
        }
        XCTAssertGreaterThanOrEqual(video, 20, "too few pictures")
        XCTAssertGreaterThanOrEqual(audio, 5, "sound never streamed")
    }

    /// (c) No "converting" blocks viewing: a convertible old video is offered as `.convertible` (the player), and simply
    /// viewing it (making a decoder, pulling frames) writes no MP4 — converting is a separate, save-only job.
    func testViewingNeverTriggersAConvert() throws {
        guard case .convertible = FileReaders.read(vob) else { return XCTFail("a .vob should be played, not shown blank") }
        let cached = LegacyVideo.cachedOutput(for: vob)
        try? FileManager.default.removeItem(at: cached)
        let dec = try LegacyVideoDecoder(url: vob)
        var got = false
        for _ in 0..<500 { if case .video = dec.next() { got = true; break } }
        XCTAssertTrue(got, "viewing produced no picture")
        XCTAssertFalse(FileManager.default.fileExists(atPath: cached.path), "viewing wrote an MP4 — convert must be save-only")
    }

    /// 21 Dec: the bar under a .vob. A jump lands on the moment asked for, forwards and back, picture and sound together.
    func testAJumpLandsWhereItWasAsked() throws {
        let dec = try LegacyVideoDecoder(url: vob)
        XCTAssertGreaterThan(dec.duration, 1)
        for part in [0.6, 0.2, 0.0] {
            let want = dec.duration * part
            dec.seek(to: want)
            var v: Double?, a: Double?
            for _ in 0..<4000 where v == nil || a == nil {
                switch dec.next() {
                case .video(let s): if v == nil { v = CMSampleBufferGetPresentationTimeStamp(s).seconds }
                case .audio(let s): if a == nil { a = CMSampleBufferGetPresentationTimeStamp(s).seconds }
                case .end: break
                }
            }
            XCTAssertEqual(try XCTUnwrap(v, "no picture after a jump to \(want)"), want, accuracy: 0.25)
            XCTAssertEqual(try XCTUnwrap(a, "no sound after a jump to \(want)"), want, accuracy: 0.25)
        }
    }

    /// Pause, jump and play answer while the video is running, not after it ends.
    @MainActor func testPauseAndJumpAnswerWhileItPlays() async throws {
        let p = LegacyPlayer(url: vob); p.start()
        func wait(_ s: LegacyPlayer.State) async { for _ in 0..<40 where p.state != s { try? await Task.sleep(nanoseconds: 50_000_000) } }
        await wait(.playing); XCTAssertEqual(p.state, .playing)
        p.toggle(); await wait(.paused); XCTAssertEqual(p.state, .paused)
        let here = p.position; try await Task.sleep(nanoseconds: 400_000_000)
        XCTAssertEqual(p.position, here, accuracy: 0.05, "it kept playing while paused")
        p.seek(to: p.duration * 0.5); try await Task.sleep(nanoseconds: 500_000_000)
        XCTAssertEqual(p.position, p.duration * 0.5, accuracy: 0.2); XCTAssertEqual(p.state, .paused, "a jump shouldn't start it")
        p.toggle(); await wait(.playing); XCTAssertEqual(p.state, .playing); p.stop()
    }
}
