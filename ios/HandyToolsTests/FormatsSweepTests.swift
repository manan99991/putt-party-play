import XCTest
@testable import HandyTools

/// formats-100 (26 Dec, owner: "almost every file type, especially the top 100"): one sample of each kind in docs/FORMATS.md
/// that the other sweeps don't carry (Fixtures/fmt-*, made by .github/tools/formats/make-formats.py, nothing downloaded).
/// Each goes through landing and the file reader with a time limit, must come back with a real page (never the
/// "details only" page for a kind Tenzy reads), and the kinds with their own view are checked for what they show.
final class FormatsSweepTests: XCTestCase {
    private let tmp = FileManager.default.temporaryDirectory.appendingPathComponent("formats-sweep", isDirectory: true)
    override func setUp() { try? FileManager.default.createDirectory(at: tmp, withIntermediateDirectories: true) }
    override func tearDown() { try? FileManager.default.removeItem(at: tmp) }

    /// Kinds that may honestly get the plain "details" page (a stand-in file or a format no phone opens).
    private let mayBeDetails: Set<String> = ["dmg", "rar", "apk", "ipa", "cr2"]

    private func samples() throws -> [URL] {
        let b = Bundle(for: Self.self)
        let all = (try FileManager.default.contentsOfDirectory(at: b.bundleURL, includingPropertiesForKeys: nil)).filter { $0.lastPathComponent.hasPrefix("fmt-") }
        XCTAssertGreaterThanOrEqual(all.count, 30, "the fmt-* samples are missing from the test bundle")
        return try all.map { src in
            let u = tmp.appendingPathComponent(String(src.lastPathComponent.dropFirst(4)))
            try? FileManager.default.removeItem(at: u)
            try FileManager.default.copyItem(at: src, to: u)
            return u
        }
    }

    func testEverySampleOpensWithARealPage() async throws {
        for u in try samples().sorted(by: { $0.lastPathComponent < $1.lastPathComponent }) {
            let name = u.lastPathComponent, ext = u.pathExtension.lowercased(), t = Date()
            let landed = await Deadline.run(30) { () -> Bool in _ = FileLanding.given(for: u); return true }
            XCTAssertNotNil(landed, "\(name): landing didn't answer")
            guard let reading = await Deadline.run(30, { FileReaders.read(u) }) else { XCTFail("\(name): the reader didn't answer"); continue }
            let secs = Date().timeIntervalSince(t)
            var what = ""
            switch reading {
            case .info(let kind, _, _): what = "details (\(kind))"
                if !mayBeDetails.contains(ext) { XCTFail("\(name): only a details page (\(kind)); Tenzy reads this kind") }
            case .notYet(let kind): what = "not yet (\(kind))"
                if !mayBeDetails.contains(ext) { XCTFail("\(name): 'not yet' for a kind Tenzy reads") }
            case .image(let img): what = "picture \(Int(img.size.width))x\(Int(img.size.height))"
            case .archive(let e, let kind): what = "\(kind), \(e.count) inside"
            case .text(let s, _): what = "text, \(s.count) chars"
            case .quickLook: what = "Apple's viewer"
            case .book(let b): what = "book \(b.title)"
            case .email: what = "mail"
            case .database(let d): what = "database, \(d.count) tables"
            case .table(let r, _): what = "table, \(r.count) rows"
            default: what = "\(reading)".prefix(40).description
            }
            print("AUDIT| formats \(name): \(what) in \(String(format: "%.2f", secs)) s")
        }
    }

    func testFontsShowThemselves() throws {
        for n in ["sample.ttf", "sample.otf", "sample.woff"] {
            let u = try XCTUnwrap(try samples().first { $0.lastPathComponent == n })
            guard case .image(let img) = FileReaders.read(u) else { XCTFail("\(n): no font picture"); continue }
            XCTAssertGreaterThan(img.size.height, 200, n)
        }
        let woff = try Data(contentsOf: try XCTUnwrap(try samples().first { $0.pathExtension == "woff" }))
        let sfnt = try XCTUnwrap(FormatExtras.woffToSfnt(woff))
        XCTAssertEqual(Array(sfnt.prefix(4)), [0, 1, 0, 0])
        XCTAssertNil(FormatExtras.woffToSfnt(Data("wOFF".utf8) + Data(repeating: 7, count: 100)))
    }

    func testIsoListsItsFiles() throws {
        let u = try XCTUnwrap(try samples().first { $0.pathExtension == "iso" })
        guard case .archive(let e, _) = FileReaders.read(u) else { return XCTFail("the ISO isn't listed") }
        XCTAssertEqual(e.map(\.name), ["README.TXT"])
        XCTAssertEqual(e.first?.data().map { String(decoding: $0, as: UTF8.self) }, "Tenzy disc sample\n")
    }

    func testPhotoshopAndIconArePictures() throws {
        for ext in ["psd", "ico", "tif"] {
            let u = try XCTUnwrap(try samples().first { $0.pathExtension == ext })
            guard case .image = FileReaders.read(u) else { XCTFail("\(ext) isn't a picture"); continue }
        }
    }

    func testVagueNamesFoundByBytes() throws {
        for (n, want) in [("sample.ttf", "ttf"), ("sample.otf", "otf"), ("sample.woff", "woff"), ("tune.mid", "mid"), ("pack4.rar", "rar"), ("pack5.rar", "rar"),
                          ("note.txt.bz2", "bz2"), ("note.txt.xz", "xz"), ("bundle.tgz", "gz"), ("shop.sqlite", "sqlite"), ("meetings.ics", "ics"),
                          ("contacts.vcf", "vcf"), ("book.mobi", "mobi")] {
            let u = try XCTUnwrap(try samples().first { $0.lastPathComponent == n })
            let bin = tmp.appendingPathComponent("download-\(n).bin")
            try? FileManager.default.removeItem(at: bin); try FileManager.default.copyItem(at: u, to: bin)
            XCTAssertEqual(FileSniff.ext(of: bin), want, n)
        }
    }
}
