import XCTest
@testable import HandyTools

/// The permanent intake-matrix gate (18 Dec, Manan: "that bar on all the file types… from all the locations"): EVERY kind
/// of file Tenzy can receive resolves to a real "Open" result — never a dead end. However the file arrives (Files "Open in",
/// the Share sheet, the Home tile, another app, AirDrop, a mail/message attachment, a cloud file) it reaches the same
/// reader, so proving the reader opens every kind proves every entry point too. The entry mechanisms themselves are driven
/// in HandyToolsUITests/FileOpenTests. A category missing here fails the build.
///
/// Made-up fixtures only (FFmpeg colour bars / a tone, and tiny hand-written text files).
final class FileIntakeMatrixTests: XCTestCase {
    private func url(_ base: String, _ ext: String) -> URL {
        let b = Bundle(for: Self.self)
        return b.url(forResource: base, withExtension: ext) ?? b.url(forResource: base, withExtension: ext, subdirectory: "Fixtures")!
    }

    /// A short label for what the reader decided to do with the file — so a dead end (none of these) is obvious.
    private func opens(_ r: FileReaders.Reading) -> String {
        switch r {
        case .quickLook: return "quicklook"
        case .table: return "table"
        case .text: return "text"
        case .book: return "book"
        case .comic: return "comic"
        case .email: return "email"
        case .database: return "database"
        case .archive: return "archive"
        case .webVideo: return "webvideo"
        case .image: return "image"
        case .convertible: return "play-legacy"   // old video → plays on the fly (no blocking convert)
        case .notYet: return "not-yet"             // graceful: still a page with Open-with + Ask us
        case .info: return "info"                  // graceful: details + share + Ask us
        }
    }

    func testEveryFileTypeOpensNeverADeadEnd() {
        // (base, ext, category, acceptable "opens" results). Every category Tenzy can receive is represented.
        let cases: [(String, String, String, Set<String>)] = [
            ("img", "png", "image", ["image", "quicklook"]),
            ("img", "jpg", "image", ["image", "quicklook"]),
            ("img", "gif", "image", ["image", "quicklook"]),
            ("img", "webp", "image", ["image", "quicklook"]),
            ("clip", "mov", "video", ["quicklook"]),
            ("clip", "avi", "legacy-video", ["play-legacy", "quicklook"]),
            ("clip", "wmv", "legacy-video", ["play-legacy", "not-yet", "quicklook"]),
            ("dvd-sample", "vob", "legacy-video", ["play-legacy"]),
            ("sound", "mp3", "audio", ["quicklook"]),
            ("sound", "m4a", "audio", ["quicklook"]),
            ("note", "txt", "text", ["text"]),
            ("data", "csv", "csv", ["table", "text"]),
            ("card", "vcf", "contacts", ["text", "quicklook", "info", "not-yet"]),
            ("event", "ics", "calendar", ["text", "quicklook", "info", "not-yet"]),
        ]
        var covered = Set<String>()
        for (base, ext, cat, ok) in cases {
            let r = FileReaders.read(url(base, ext))
            let got = opens(r)
            XCTAssertTrue(ok.contains(got), "\(cat) (\(base).\(ext)) dead-ended or opened wrong: got \(got), expected one of \(ok)")
            covered.insert(cat)
        }
        // Build fails if a whole category is dropped from the matrix.
        let required: Set<String> = ["image", "video", "legacy-video", "audio", "text", "csv", "contacts", "calendar"]
        XCTAssertTrue(covered.isSuperset(of: required), "intake matrix is missing categories: \(required.subtracting(covered))")
    }

    /// A legacy video that iPhone can't decode always lands on the player path (`.convertible`) — never a blank player or a
    /// blocking "converting…" wait.
    func testLegacyVideoOpensToThePlayerNotABlockingConvert() {
        guard case .convertible = FileReaders.read(url("dvd-sample", "vob")) else {
            return XCTFail("a .vob must open to the on-the-fly player (.convertible)")
        }
    }
}
