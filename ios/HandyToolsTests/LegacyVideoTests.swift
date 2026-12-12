import XCTest
import AVFoundation
@testable import HandyTools

/// 12 Dec (Manan's .vob from Files): a real DVD-style file (MPEG-2 video + MP2 sound in an MPEG program stream, 1 s,
/// 720×576, made with FFmpeg) must open in File Opener as a converted MP4 that plays, with picture and sound.
final class LegacyVideoTests: XCTestCase {
    private var vob: URL { Bundle(for: Self.self).url(forResource: "dvd-sample", withExtension: "vob")! }

    func testADVDFileIsOfferedAsConvertibleNotABlankPlayer() throws {
        let copy = FileManager.default.temporaryDirectory.appendingPathComponent("VTS_01_1.VOB")
        try? FileManager.default.removeItem(at: copy)
        try FileManager.default.copyItem(at: vob, to: copy)
        XCTAssertTrue(LegacyVideo.canConvert(copy))
        guard case .convertible(let kind) = FileReaders.read(copy) else { return XCTFail("a real .vob should be converted, not shown blank") }
        XCTAssertEqual(kind, "DVD video (VOB)")
    }

    func testTheVOBBecomesAPlayableMP4WithPictureAndSound() async throws {
        let out = FileManager.default.temporaryDirectory.appendingPathComponent("dvd-sample-test.mp4")
        var last = 0.0
        try LegacyVideo.convert(vob, to: out, progress: { last = $0 }, cancelled: { false })
        XCTAssertEqual(last, 1, accuracy: 0.001, "progress ends at 100%")
        let asset = AVURLAsset(url: out)
        let playable = try await asset.load(.isPlayable)
        XCTAssertTrue(playable)
        let seconds = try await asset.load(.duration).seconds
        XCTAssertEqual(seconds, 1, accuracy: 0.3)
        let video = try await asset.loadTracks(withMediaType: .video)
        let audio = try await asset.loadTracks(withMediaType: .audio)
        XCTAssertEqual(video.count, 1); XCTAssertEqual(audio.count, 1)
        let size = try await video[0].load(.naturalSize)
        XCTAssertEqual(size.height, 576)
        XCTAssertGreaterThanOrEqual(size.width, 720)
    }

    func testCancellingStopsAndLeavesNoHalfFile() {
        let out = FileManager.default.temporaryDirectory.appendingPathComponent("dvd-cancel.mp4")
        XCTAssertThrowsError(try LegacyVideo.convert(vob, to: out, progress: { _ in }, cancelled: { true }))
        XCTAssertFalse(FileManager.default.fileExists(atPath: out.path))
    }
}
