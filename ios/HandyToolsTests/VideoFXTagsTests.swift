import XCTest
@testable import HandyTools

/// 11 Dec (Manan): Video Studio effects piled up with no way to see or take one off. Every effect that is on shows as a
/// tag, and taking one off leaves every other effect exactly as it was.
final class VideoFXTagsTests: XCTestCase {
    func testAPlainVideoShowsNoTags() {
        XCTAssertTrue(VideoFX.applied(VideoFX.Recipe()).isEmpty)
    }

    func testEveryEffectThatIsOnShowsOnce() {
        var r = VideoFX.Recipe()
        r.look = "cinema"; r.light = "glow"; r.motion = VideoFX.motions[1].id; r.texture = VideoFX.textures[1].id
        r.sparkle = "confetti"; r.funny = VideoFX.funnies[1].id; r.background = "blur"; r.era = TimeMachine.eras[1].id
        r.music = "none"
        let keys = VideoFX.applied(r).map(\.key)
        XCTAssertEqual(Set(keys), ["look", "light", "motion", "texture", "sparkle", "funny", "background", "era", "music"])
        XCTAssertEqual(keys.count, Set(keys).count, "no effect listed twice")
    }

    func testRemovingOneKeepsTheRest() {
        var r = VideoFX.Recipe()
        r.look = "cinema"; r.sparkle = "hearts"; r.funny = VideoFX.funnies[1].id
        let after = VideoFX.removing("sparkle", from: r)
        XCTAssertEqual(after.sparkle, "none")
        XCTAssertEqual(after.look, "cinema")
        XCTAssertEqual(after.funny, r.funny)
        XCTAssertEqual(VideoFX.applied(after).map(\.key).sorted(), ["funny", "look"])
    }

    func testRemovingYourPhotoAndSongClearsTheFilesToo() {
        var r = VideoFX.Recipe()
        r.background = "photo"; r.backdrop = URL(fileURLWithPath: "/tmp/b.jpg")
        r.music = "file"; r.song = URL(fileURLWithPath: "/tmp/s.m4a")
        XCTAssertEqual(VideoFX.applied(r, songName: "Holiday").first { $0.key == "music" }?.name, "Holiday")
        var n = VideoFX.removing("background", from: r); n = VideoFX.removing("music", from: n)
        XCTAssertNil(n.backdrop); XCTAssertNil(n.song); XCTAssertTrue(n.isPlain)
    }

    func testAFestivalShowsByItsName() {
        var r = VideoFX.Recipe(); let t = Celebrate.themes[0]; r.sparkle = "fest:" + t.id
        XCTAssertEqual(VideoFX.applied(r).first?.name, t.name)
    }
}
