import XCTest
@testable import HandyTools

/// 23 Dec (Manan): four receipt photos were shared to Tenzy and all it offered was Open, Share and a list of names. Four small receipts
/// (JPEG, PNG and two WebP, 14 to 32 KB) through every way in, read, looked over, and out as an Excel file that is opened and read back.
@MainActor final class ManyReceiptsTests: XCTestCase {
    static let names = ["harbour-cafe.jpg", "pine-hardware.png", "lakeside-books.webp", "corner-market.webp"]
    static let right: [(shop: String, date: String, total: String, tax: String)] =
        [("HARBOUR CAFE", "2026-12-14", "8.93", "0.68"), ("PINE HARDWARE", "2026-12-16", "22.44", "1.71"), ("LAKESIDE BOOKS", "2026-12-18", "21.43", "1.63"), ("CORNER MARKET", "2026-12-19", "14.16", "0.41")]

    private func fixtures() throws -> [URL] {
        let b = Bundle(for: ManyReceiptsTests.self)
        return try Self.names.map { n in
            let p = n as NSString
            let u = try XCTUnwrap(b.url(forResource: p.deletingPathExtension, withExtension: p.pathExtension) ?? b.url(forResource: p.deletingPathExtension, withExtension: p.pathExtension, subdirectory: "Fixtures"), n)
            let size = try XCTUnwrap(u.resourceValues(forKeys: [.fileSizeKey]).fileSize); XCTAssertTrue((14_000...32_000).contains(size), "\(n) \(size)")
            return u
        }
    }
    private func read(_ all: [ChainPayload]) async throws -> ManyReceipts {
        let m = ManyReceipts(); m.start(all)
        for _ in 0..<1200 where m.reading { try await Task.sleep(for: .milliseconds(100)) }
        XCTAssertFalse(m.reading, "still reading after two minutes")
        return m
    }
    private func check(_ m: ManyReceipts, _ door: String) throws {
        XCTAssertEqual(m.count, 4, door); XCTAssertEqual(m.ready.count, 4, "\(door): held back \(m.entries.compactMap(\.block))")
        let x = try XCTUnwrap(ManyReceipts.excel(m.ready), door); XCTAssertEqual(x.pathExtension, "xlsx")
        guard case .text(let t)? = Given.from(file: x)?.payload else { return XCTFail("\(door): the Excel file didn't open again") }
        let rows = t.components(separatedBy: "\n").filter { !$0.isEmpty }.map { $0.components(separatedBy: "\t") }
        XCTAssertEqual(rows.count, 5, "\(door): \(t)")
        XCTAssertEqual(rows.first?.prefix(4).joined(separator: "|"), "Date|Merchant|Total|Tax", door)
        for (row, r) in zip(rows.dropFirst(), Self.right) {
            XCTAssertEqual(row[0], r.date, door); XCTAssertEqual(row[1].uppercased(), r.shop, door)
            XCTAssertEqual(Double(row[2]) ?? 0, Double(r.total)!, accuracy: 0.001, "\(door) \(r.shop)"); XCTAssertEqual(Double(row[3]) ?? 0, Double(r.tax)!, accuracy: 0.001, "\(door) \(r.shop)")
        }
    }

    func testFromFilesOrOpenInToAnExcelFile() async throws {
        let g = FileLanding.given(for: try fixtures())
        XCTAssertEqual(g.count, 4); XCTAssertEqual(g.files.count, 4)
        try check(try await read(g.all), "Files / Open in")
    }
    func testFromTheShareSheetToAnExcelFile() async throws {
        XCTAssertEqual(SharedFileInbox.put(try fixtures()), 4)
        SharedFileInbox.wantReceipts()
        let g = FileLanding.given(for: SharedFileInbox.takeNewest())
        XCTAssertEqual(g.count, 4)
        XCTAssertTrue(SharedFileInbox.takeWantsReceipts()); XCTAssertFalse(SharedFileInbox.takeWantsReceipts(), "it opens on the list once, not for ever")
        try check(try await read(g.all), "Share sheet")
    }
    /// Home and Build your own hand pictures over opened or as their bytes.
    func testFromThePhotoPickerToAnExcelFile() async throws {
        let all = try fixtures().map { u -> ChainPayload in
            let d = try Data(contentsOf: u); return ChainPayload.isPhoto(u.pathExtension) ? .file(d, ext: u.pathExtension) : .image(try XCTUnwrap(UIImage(data: d)))
        }
        try check(try await read(all), "Photo picker")
    }
    /// An app that hands over bare bytes: ".img", ".bin", no ending, or the wrong one.
    func testWhatAFileIsComesFromTheFileNotItsName() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("names-\(UUID().uuidString)"); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let named = try zip(fixtures(), ["in-1.img", "scan.bin", "receipt", "photo.jpg"]).map { u, n in let t = dir.appendingPathComponent(n); try FileManager.default.copyItem(at: u, to: t); return t }
        XCTAssertEqual(named.map(FileSniff.pictureExt), ["jpg", "png", "webp", "webp"])
        let one = FileLanding.given(for: [named[0]]); XCTAssertTrue(one.payload.kind == .image || one.payload.kind == .photoFile, "\(one.payload.kind)")
        try check(try await read(FileLanding.given(for: named).all), "bare bytes")
        XCTAssertEqual(FileSniff.ext(head: Array("%PDF-1.7 ......".utf8)), "pdf")
        XCTAssertEqual(FileSniff.ext(head: [0, 0, 0, 24] + Array("ftypM4A ....".utf8)), "m4a"); XCTAssertEqual(FileSniff.ext(head: [0, 0, 0, 24] + Array("ftypqt  ....".utf8)), "mov")
        XCTAssertEqual(FileSniff.ext(head: Array("RIFF....WAVEfmt ".utf8)), "wav"); XCTAssertNil(FileSniff.ext(head: Array("just some words".utf8)))
    }
    func testEveryKindOfPictureIsAPhoto() throws {
        let img = SampleAssets.receipt(), dir = FileManager.default.temporaryDirectory.appendingPathComponent("kinds-\(UUID().uuidString)"); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        var made: [URL] = []
        for (id, e) in [("public.jpeg", "jpg"), ("public.png", "png"), ("public.tiff", "tiff"), ("com.compuserve.gif", "gif"), ("com.microsoft.bmp", "bmp"), ("public.heic", "heic"), ("public.avif", "avif")] {
            let u = dir.appendingPathComponent("a.\(e)")
            guard let d = CGImageDestinationCreateWithURL(u as CFURL, id as CFString, 1, nil), let cg = img.cgImage else { print("DIAG| can't write \(e) here"); continue }
            CGImageDestinationAddImage(d, cg, nil); guard CGImageDestinationFinalize(d) else { print("DIAG| can't write \(e) here"); continue }
            made.append(u)
        }
        XCTAssertGreaterThanOrEqual(made.count, 5)
        let g = FileLanding.given(for: made); XCTAssertEqual(g.count, made.count)
        XCTAssertTrue(g.all.allSatisfy { ToolHandoff.image($0) != nil })
    }
    func testOnlyTheReceiptsAreListedAndTheRestIsCounted() async throws {
        var all = FileLanding.given(for: Array(try fixtures().prefix(2))).all
        all.append(.image(SampleAssets.photo())); all.append(all[0])
        let m = try await read(all)
        XCTAssertEqual(m.count, 2); XCTAssertEqual(m.others, 1); XCTAssertEqual(m.twice, 1); XCTAssertEqual(m.unread, 0)
        let out = try XCTUnwrap(m.drop(m.entries[0].id)); XCTAssertEqual(m.count, 1); m.putBack(out.0, at: out.1); XCTAssertEqual(m.entries.first?.id, out.0.id)
        var e = m.entries[0]; e.total = 9.5; m.change(e); XCTAssertEqual(m.entries[0].total, 9.5)
    }
    /// The phone's reader says nothing: that's "couldn't be read", never "not a receipt", and it can be tried again.
    func testASilentReaderIsNotCalledNoReceipts() async throws {
        let was = Deadline.scale; Deadline.scale = 0.1; Deadline.hanging = [.vision]
        defer { Deadline.scale = was; Deadline.hanging = []; Deadline.Pause.shared.clear() }
        let m = try await read(FileLanding.given(for: Array(try fixtures().prefix(2))).all)
        XCTAssertEqual(m.unread, 2); XCTAssertEqual(m.others, 0)
        Deadline.scale = was; Deadline.hanging = []; Deadline.Pause.shared.clear()
        m.tryAgain(); for _ in 0..<600 where m.reading { try await Task.sleep(for: .milliseconds(100)) }
        XCTAssertEqual(m.count, 2)
    }
    func testIntoTheExpenseSheetOnce() async throws {
        let file = RunningList.target(pattern: RunningList.defaultName), before = RunningList.read(file)
        defer { _ = RunningList.write(file, before) }
        _ = RunningList.write(file, "")
        let m = try await read(FileLanding.given(for: try fixtures()).all)
        XCTAssertEqual(SmartReceipts.add(m.ready).added, 4)
        let again = SmartReceipts.add(m.ready); XCTAssertEqual(again.added, 0); XCTAssertEqual(again.already, 4)
        XCTAssertEqual(RunningList.rowCount(RunningList.read(file)), 4)
    }
    func testSeveralPhotosHideNothingBehindSomethingElse() {
        let tools = ToolHandoff.tools(for: .image), chains = ChainStore.offers(for: .image, mine: [], last: nil)
        let all = Guide.sort(kind: .image, count: 4, tools: tools, chains: chains, voices: false)
        XCTAssertGreaterThan(all.count, 3); XCTAssertEqual(all.first?.goal, "together")
    }
    func testAMixIsGroupedByKind() {
        let u = ["a.jpg", "b.webp", "c.pdf", "d.pdf", "e.zip"].map { URL(fileURLWithPath: "/tmp/\($0)") }
        XCTAssertEqual(ManyFiles.groups(u).map { "\($0.kind.rawValue) \($0.files.count)" }, ["image 2", "document 2"])
    }

    /// A damaged photo among good ones is named by its place, so it can be found again; the others are read all the same. (23 Dec)
    func testThePhotoThatCouldntBeReadIsNamed() async throws {
        let good = try XCTUnwrap(SampleAssets.receipt().jpegData(compressionQuality: 0.9))
        let m = ManyReceipts(); m.start([.file(good, ext: "jpg"), .file(good.prefix(300), ext: "jpg")])
        let end = Date().addingTimeInterval(90); while m.reading, Date() < end { try await Task.sleep(for: .milliseconds(200)) }
        XCTAssertFalse(m.reading); XCTAssertEqual(m.entries.count, 1); XCTAssertEqual(m.unreadPhotos, [2])
    }
}
