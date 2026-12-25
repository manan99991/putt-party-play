import XCTest
import PDFKit
import AVFoundation
@testable import HandyTools

/// 22 Dec: "Open it again from My stuff". Each kind of result is kept, listed and opened again, whole.
@MainActor
final class KeptResultsTests: XCTestCase {
    private var made: [URL] = []
    override func tearDown() async throws {
        for i in RunHistory.all() where i.tool.hasPrefix("KRT ") { RunHistory.remove(i) }
        for u in made { try? FileManager.default.removeItem(at: u) }
        made = []
    }
    private func file(_ name: String, _ d: Data) throws -> URL {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("krt-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true); made.append(dir)
        let u = dir.appendingPathComponent(name); try d.write(to: u); return u
    }
    private func kept(_ tool: String) -> HistoryItem? { RunHistory.all().first { $0.tool == tool } }

    func testEveryKindOfResultOpensAgain() async throws {
        let film = await SampleAssets.movie(seconds: 2)
        let video = try XCTUnwrap(film)
        let photo = try XCTUnwrap(SampleAssets.photo().jpegData(compressionQuality: 0.9))
        let given: [(String, Data)] = [("photo.jpg", photo), ("page.pdf", SampleAssets.pdf()), ("sound.wav", SampleAssets.tone(seconds: 2)), ("clip.mov", try Data(contentsOf: video)),
                                       ("rows.csv", Data("Item,Price\nPens,2.50\n".utf8))]
        for (name, data) in given {
            let u = try file(name, data)
            RunHistory.add(Outbox(files: [u]), tool: "KRT \(name)")
            try FileManager.default.removeItem(at: u)   // the tool's own temporary copy goes; the kept one must not depend on it
            let item = try XCTUnwrap(kept("KRT \(name)")), again = try XCTUnwrap(RunHistory.urls(item).first, name)
            XCTAssertEqual(try Data(contentsOf: again), data, name)
            switch name {
            case "photo.jpg": XCTAssertEqual(UIImage(contentsOfFile: again.path)?.size, UIImage(data: photo)?.size)
            case "page.pdf": XCTAssertGreaterThan(PDFDocument(url: again)?.pageCount ?? 0, 0)
            case "sound.wav": XCTAssertEqual(try AVAudioPlayer(contentsOf: again).duration, 2, accuracy: 0.1)
            case "clip.mov": let s = try await AVURLAsset(url: again).load(.duration).seconds; XCTAssertEqual(s, 2, accuracy: 0.2)
            default: break
            }
        }
    }

    /// A long lecture is more than 50,000 characters, where it used to be cut without a word.
    func testALongTextIsKeptWhole() throws {
        let text = String(repeating: "The next part of the lecture is about tides. ", count: 4_000) + "The end."
        RunHistory.add(Outbox(text: text), tool: "KRT text")
        XCTAssertEqual(kept("KRT text")?.text, text)
    }

    func testTwoResultsWithOneNameAreBothKept() throws {
        let a = try file("IMG_1.jpg", Data("first".utf8)), b = try file("IMG_1.jpg", Data("second".utf8))
        RunHistory.add(Outbox(files: [a, b]), tool: "KRT twins")
        let urls = RunHistory.urls(try XCTUnwrap(kept("KRT twins")))
        XCTAssertEqual(try urls.map { try String(contentsOf: $0, encoding: .utf8) }, ["first", "second"])
        XCTAssertEqual(urls.map(\.pathExtension), ["jpg", "jpg"])
    }

    /// Several jobs finishing at once each keep their entry.
    func testResultsFinishingTogetherAreAllKept() async throws {
        await withTaskGroup(of: Void.self) { g in for n in 0..<12 { g.addTask { RunHistory.add(Outbox(text: "result \(n)"), tool: "KRT \(n)") } } }
        XCTAssertEqual(Set(RunHistory.all().filter { $0.tool.hasPrefix("KRT ") }.compactMap(\.text)), Set((0..<12).map { "result \($0)" }))
    }

    func testAResultTooBigToKeepSaysSo() throws {
        let u = try file("film.mov", Data())
        let h = try FileHandle(forWritingTo: u); try h.truncate(atOffset: UInt64(RunHistory.biggest) + 1); try h.close()   // takes no room on disk
        RunHistory.add(Outbox(files: [u]), tool: "KRT big")
        let item = try XCTUnwrap(kept("KRT big"), "Its alert leads to this list, so it can't be missing from it")
        XCTAssertTrue(item.files.isEmpty); XCTAssertEqual(RunHistory.summary(item), L("Too big to keep a copy here. It's where you saved or sent it."))
    }

    /// Results kept by the version in the App Store still open.
    func testOlderEntriesStillOpen() throws {
        let old = Data(#"[{"id":"1","tool":"T","when":700000000,"files":["a.jpg"]},{"id":"2","tool":"U","when":700000001,"files":[],"text":"hello"}]"#.utf8)
        XCTAssertEqual(try JSONDecoder().decode([HistoryItem].self, from: old).map(\.text), [nil, "hello"])
    }

    func testASheetThatCantBeReadIsNeverReplaced() throws {
        let name = "KRT-\(UUID().uuidString.prefix(6)).csv"
        defer { RunningList.delete(name) }
        XCTAssertTrue(RunningList.write(name, "Item,Price\nPens,2.50"))
        XCTAssertTrue(RunningList.write(name, "Item,Price\nPens,2.50\nPaper,7.25"))
        let bad = Data([0xFF, 0xFE, 0xFD, 0x80, 0x81])
        try bad.write(to: RunningList.url(name))
        XCTAssertFalse(RunningList.write(name, "Item,Price\nInk,9.00"))
        XCTAssertEqual(try Data(contentsOf: RunningList.url(name)), bad)
    }

    /// A lint on the checkout: a view that reads its lists as its first value reads them on the main thread while it's being
    /// drawn. Home did, and one launch on the build Mac waited 14 seconds for it.
    func testNoViewReadsTheListsWhileItIsBeingMade() throws {
        let tools = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("HandyTools/Tools")
        try XCTSkipUnless(FileManager.default.fileExists(atPath: tools.path), "source tree not present on this test runner")
        for f in try FileManager.default.contentsOfDirectory(at: tools, includingPropertiesForKeys: nil) where f.pathExtension == "swift" {
            for line in try String(contentsOf: f, encoding: .utf8).components(separatedBy: .newlines) where line.contains("@State") {
                XCTAssertNil(line.range(of: #"= *(RunningList|RunHistory|ContactsBin|AppBin)\.(all|bins)\("#, options: .regularExpression), "\(f.lastPathComponent): \(line)")
            }
        }
    }
}
