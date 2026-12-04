import XCTest
import UIKit
@testable import HandyTools

/// 4 Dec: Name My Audio — the parts that decide the name and draw the cover, checked without Shazam or a network.
final class AudioNamerTests: XCTestCase {
    func testMachineMadeNamesAreSpotted() {
        for s in ["Shared-C14AB7", "IMG_4788", "New Recording 12", "3F2A9C1D-77B0", "20261204_101500", "Audio", ""] {
            XCTAssertTrue(AudioNamer.looksMachineMade(s), "\(s) should be renamed")
        }
        for s in ["Plumber quote", "Blinding Lights", "Mom birthday song"] {
            XCTAssertFalse(AudioNamer.looksMachineMade(s), "\(s) is a real name and stays")
        }
    }

    func testOpeningWordsMakeAShortTitle() {
        XCTAssertEqual(AudioNamer.openingWords("Um so okay the plumber says the kitchen sink needs a new trap. It costs two hundred."),
                       "The plumber says the kitchen sink…")
        XCTAssertEqual(AudioNamer.openingWords("Team standup."), "Team standup")
        XCTAssertEqual(AudioNamer.openingWords("um uh"), "Voice recording")
    }

    func testFileNameReadsLikeAMusicLibrary() {
        XCTAssertEqual(AudioNamer.fileName(AudioTags.Tags(title: "Blinding Lights", artist: "The Weeknd", album: "After Hours")),
                       "The Weeknd - Blinding Lights")
        XCTAssertEqual(AudioNamer.fileName(AudioTags.Tags(title: "Plumber quote: sink", artist: "Voice recording", album: "")),
                       "Plumber quote- sink")
    }

    func testEveryRecordingGetsASquareCover() throws {
        let d = try XCTUnwrap(AudioNamer.cover(title: "Plumber quote", subtitle: "4 Dec 2026", bars: [0.2, 0.8, 0.5, 1, 0.3]))
        let img = try XCTUnwrap(UIImage(data: d))
        XCTAssertEqual(img.size.width * img.scale, 1000, accuracy: 1)
        XCTAssertEqual(img.size.height * img.scale, 1000, accuracy: 1)
    }
}
