import AVFoundation
import PDFKit
import UIKit
import XCTest
@testable import HandyTools

/// Free up space, Files (25 Dec): a video with sound, a scanned PDF and a recording made smaller, each copy read back, and the originals
/// gone from the folder but recoverable.
final class WowFilesTests: XCTestCase {
    private func folder() -> URL { let u = FileManager.default.temporaryDirectory.appendingPathComponent("files-\(UUID().uuidString)", isDirectory: true); try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true); return u }
    private func item(_ u: URL, _ k: FileRules.Kind) -> FileSpace.Item { FileSpace.Item(url: u, kind: k, bytes: SizeTarget.fileSize(u) ?? 0, lastOpened: nil, folder: 1) }

    /// A scan-like PDF: 6 pages of a full-colour photo at 300 dpi.
    private func scan(_ to: URL) throws {
        let photo = SampleAssets.photo(CGSize(width: 2480, height: 3508))
        let r = UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 595, height: 842))
        let d = r.pdfData { c in for _ in 0..<6 { c.beginPage(); photo.draw(in: CGRect(x: 0, y: 0, width: 595, height: 842)) } }
        try d.write(to: to)
    }

    func testAScannedPDFKeepsEveryPageAndGetsSmaller() async throws {
        let dir = folder(), u = dir.appendingPathComponent("Lease.pdf"); try scan(u)
        let it = item(u, .pdf); print("DIAG|files pdf \(it.bytes) bytes")
        let m = await FileSpace.shrink(it, roots: [FileSpace.own, dir]), made = try XCTUnwrap(m, FileSpace.why)
        XCTAssertEqual(PDFDocument(url: made.copy)?.pageCount, 6); XCTAssertTrue(FileRules.worthIt(it.bytes, made.after)); print("DIAG|files pdf \(it.bytes) -> \(made.after)")
    }
    func testARecordingKeepsItsLength() async throws {
        let dir = folder(), rate = Synth.rate, seconds = 60.0
        let x = (0..<Int(seconds * rate)).map { i -> Float in let t = Double(i) / rate; return Float(0.3 * sin(2 * .pi * 220 * t) * (0.6 + 0.4 * sin(2 * .pi * 0.5 * t))) }
        let made0 = try XCTUnwrap(Synth.file(x, name: "voice memo")), u = dir.appendingPathComponent("Voice memo.wav"); try FileManager.default.moveItem(at: made0, to: u)
        let it = item(u, .audio); print("DIAG|files audio \(it.bytes) bytes")
        let m = await FileSpace.shrink(it, roots: [FileSpace.own, dir]), made = try XCTUnwrap(m, FileSpace.why)
        let was = await VideoEngine.duration(u), now = await VideoEngine.duration(made.copy)
        XCTAssertEqual(now, was, accuracy: 0.5); XCTAssertLessThan(made.after, it.bytes / 3); print("DIAG|files audio \(it.bytes) -> \(made.after), \(now) s")
    }
    func testAVideoWithSoundAndTheOriginalIsRecoverable() async throws {
        let dir = folder(), made0 = await SampleAssets.movie(seconds: 20, size: CGSize(width: 1920, height: 1080), withSound: true), clip = try XCTUnwrap(made0), u = dir.appendingPathComponent("Party.mov")
        try FileManager.default.copyItem(at: clip, to: u)
        let it = item(u, .video), m = await FileSpace.shrink(it, roots: [FileSpace.own, dir])
        print("DIAG|files video \(it.bytes) -> \(m?.after ?? 0), \(m == nil ? FileSpace.why + " / " + SmallerVideo.why : m!.note)")
        guard let made = m else { if FileSpace.why == "It saved too little." { throw XCTSkip("the sample clip is already small") }; return XCTFail(FileSpace.why) }
        let s = try await AVURLAsset(url: made.copy).loadTracks(withMediaType: .audio); XCTAssertFalse(s.isEmpty, "the copy lost its sound")
        let r = FileSpace.keep([made], roots: [FileSpace.own, dir])
        XCTAssertEqual(r.kept, 1); XCTAssertEqual(r.failed, 0); XCTAssertFalse(FileManager.default.fileExists(atPath: u.path), "the original is still there")
        XCTAssertTrue(FileManager.default.fileExists(atPath: dir.appendingPathComponent("Party (smaller).mov").path), "the copy isn't next to where it was")
        if r.inTenzyBin == 1 { XCTAssertTrue(AppBin.all().contains { $0.title == "Party.mov" }, "the original can't be got back") }
        print("DIAG|files kept: Files' Recently Deleted \(r.kept - r.inTenzyBin), Tenzy's \(r.inTenzyBin)")
    }
    func testOnlyBigFilesAreFound() throws {
        let dir = folder()
        try Data(count: 3_000_000).write(to: dir.appendingPathComponent("big.pdf")); try Data(count: 500_000).write(to: dir.appendingPathComponent("small.pdf"))
        try Data(count: 6_000_000).write(to: dir.appendingPathComponent("talk.m4a")); try Data(count: 2_000_000).write(to: dir.appendingPathComponent("notes.txt"))
        let old = dir.appendingPathComponent("old.zip"); try Data(count: 2_000_000).write(to: old)
        try (old as NSURL).setResourceValue(Date(timeIntervalSinceNow: -120 * 86_400), forKey: .contentAccessDateKey)
        let f = FileSpace.scan([dir]).map { "\($0.url.lastPathComponent) \($0.kind.rawValue)" }
        XCTAssertTrue(f.contains("big.pdf pdf")); XCTAssertTrue(f.contains("talk.m4a audio")); XCTAssertFalse(f.contains { $0.hasPrefix("small.pdf") }); XCTAssertFalse(f.contains { $0.hasPrefix("notes.txt") })
        print("DIAG|files found \(f)")
    }
}
