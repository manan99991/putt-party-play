import XCTest
@testable import HandyTools

/// 18 Dec (Manan's .vob report): a DVD/MPEG-2/old video handed to File Opener must land somewhere sensible — a
/// convert card when the phone can convert it, a kind "not yet" card when it can't — and never a blank player or a
/// crash, and the decision must be cheap (it runs off the main thread, so it can never freeze the UI). This gate
/// locks the file-open landing for old video so the regression can't come back.
final class LegacyVideoLandingTests: XCTestCase {

    private func tempFile(_ name: String, _ bytes: [UInt8]) -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("vobtest-\(UUID().uuidString.prefix(6))", isDirectory: true)
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent(name)
        try? Data(bytes).write(to: u)
        return u
    }

    func testOldVideoExtensionsAreVideoKind() {
        for ext in ["vob", "mpg", "mpeg", "m2v", "wmv", "asf", "flv", "rm", "rmvb", "divx", "mod", "tod", "mts", "m2ts"] {
            XCTAssertEqual(FileKind.of(ext: ext), .video, "\(ext) should be treated as video")
        }
    }

    /// An unreadable .vob must land on the kind "not yet" reading — never QuickLook (a blank player) and never a crash.
    func testUnreadableVobLandsOnNotYetNotABlankPlayer() {
        let u = tempFile("movie.vob", Array("not a real mpeg stream".utf8))
        let r = FileReaders.read(u)
        switch r {
        case .notYet, .convertible, .info:
            break   // all honest landings; .quickLook on an unplayable file would be the blank-player bug
        default:
            XCTFail("an unreadable .vob landed on \(r) instead of a 'not yet' / convert card")
        }
    }

    /// Reading must not depend on the main thread (it is called from a detached task in File Opener); calling it
    /// from a background thread must give the same answer and never deadlock.
    func testReadingWorksOffTheMainThread() async {
        let u = tempFile("clip.mpg", Array(repeating: 0, count: 2048))
        let r = await Task.detached { FileReaders.read(u) }.value
        if case .quickLook = r { XCTFail("an empty .mpg should not open a blank player") }
    }
}
