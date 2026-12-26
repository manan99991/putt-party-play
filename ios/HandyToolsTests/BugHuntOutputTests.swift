import XCTest
import AVFoundation
import Photos
@testable import HandyTools

/// The output half of the bug hunt (26 Dec): tools run on a filled photo library and real files, and what they make is printed,
/// measured and drawn as frame sheets (BUGHUNT_SHOTS) so a person can judge it by eye. Only with BUGHUNT=1.
final class BugHuntOutputTests: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }
    private func onlyInHunt() throws { if env["BUGHUNT"] != "1" { throw XCTSkip("bug hunt only") } }
    private func fail(_ what: String, _ why: String) { print("BUGHUNT|FAIL|wrong-answer|\(what)|\(why)") }
    private var corpus: URL { URL(fileURLWithPath: env["BUGHUNT_CORPUS"] ?? "/tmp") }

    /// Free up space › duplicates on the library the workflow filled (120 photos, 20 exact copies, 20 re-saved smaller copies, 6 videos).
    func testDuplicatesInAFilledLibrary() async throws {
        try onlyInHunt()
        _ = await PhotoCleaner.authorize()
        let t0 = Date(); let scan = await PhotoCleaner.duplicates(progress: { _ in }); let took = Date().timeIntervalSince(t0)
        let inGroups = scan.groups.map(\.count).reduce(0, +)
        print("BUGHUNT|AUDIT|duplicates|library|\(scan.photos) photos, \(scan.videos) videos checked in \(Int(took)) s · \(scan.groups.count) groups, \(inGroups) items, \(scan.skipped) skipped · sizes \(scan.groups.map(\.count))")
        if scan.groups.count < 30 { fail("Free up space / duplicates", "found \(scan.groups.count) groups; the library holds 40 copied photos (20 exact, 20 re-saved smaller)") }
        if scan.groups.contains(where: { $0.count > 3 }) { fail("Free up space / duplicates", "a group holds \(scan.groups.map(\.count).max() ?? 0) photos — different photos joined") }
        if took > 60 { fail("Free up space / duplicates", "took \(Int(took)) s for \(scan.photos) photos") }
    }

    /// Pick a moment: a 40 s clip that is still and quiet except 24–30 s.
    func testPickAMomentFindsTheAction() async throws {
        try onlyInHunt()
        let url = corpus.appendingPathComponent("highlight.mp4")
        let t0 = Date(); let got = await BestPart.find(url, length: 6); let took = Date().timeIntervalSince(t0)
        print("BUGHUNT|AUDIT|moment|highlight.mp4|picked \(got.map { "\(String(format: "%.1f", $0.0))–\(String(format: "%.1f", $0.1)) s" } ?? "nothing") in \(String(format: "%.1f", took)) s (action is 24–30 s)")
        guard let g = got else { return fail("Pick a moment / highlight.mp4", "picked nothing") }
        if abs(g.0 - 24) > 2 { fail("Pick a moment / highlight.mp4", String(format: "picked %.1f s; the only action is 24–30 s", g.0)) }
    }

    /// Contacts clean-up on a realistic address book: the same people written different ways, families on one landline, look-alike names.
    func testContactsCleanupGroups() throws {
        try onlyInHunt()
        let r = { (id: String, n: String, p: [String], m: [String]) in ContactRec(id: id, name: n, numbers: p, emails: m) }
        let book = [
            r("1", "Priya Patel", ["+1 (630) 555-0101"], []), r("2", "Priya P", ["6305550101"], []),                       // same person
            r("3", "Raj Shah", [], ["raj.shah@example.com"]), r("4", "Rajesh Shah", [], ["Raj.Shah@example.com"]),       // same email
            r("5", "Mom", ["+91 98200 12345"], []), r("6", "Asha Shah", ["09820012345"], []),                            // same mobile, nickname
            r("7", "John Smith", ["(630) 555-0100"], []), r("8", "Jane Smith", ["630-555-0100"], []),                    // family landline: never
            r("9", "Dr. Anil Mehta", ["312 555 0199"], []), r("10", "Anil Mehta", ["+13125550199"], []),                 // title
            r("11", "Pizza Hut", ["800 555 0000"], []), r("12", "Pizza Hut Naperville", ["8005550000"], []),
            r("13", "Chris Lee", ["630 555 0111"], []), r("14", "Christine Lee", ["630 555 0112"], []),                 // look-alike, different numbers: never
            r("15", "", ["6305550101"], []),                                                                             // blank card on Priya's number
        ]
        let groups = ContactsEngine.groups(book).map { Set($0.map(\.id)) }
        print("BUGHUNT|AUDIT|contacts|book|groups \(groups.map { $0.sorted().joined(separator: "+") })")
        for must in [Set(["1", "2"]), Set(["3", "4"]), Set(["9", "10"])] where !groups.contains(where: { must.isSubset(of: $0) }) {
            fail("Contacts clean-up", "didn't join \(must.sorted().map { i in book.first { $0.id == i }!.name }.joined(separator: " + "))")
        }
        for never in [Set(["7", "8"]), Set(["13", "14"])] where groups.contains(where: { never.isSubset(of: $0) }) {
            fail("Contacts clean-up", "joined \(never.sorted().map { i in book.first { $0.id == i }!.name }.joined(separator: " + ")) — different people")
        }
    }

    /// Reel, Trailer: made from the library videos and photos; length checked and a frame sheet drawn for a person to judge.
    func testReelAndTrailerFrameSheets() async throws {
        try onlyInHunt()
        let lib = corpus.appendingPathComponent("library")
        let vids = (try FileManager.default.contentsOfDirectory(at: lib, includingPropertiesForKeys: nil)).filter { $0.pathExtension == "mp4" }.sorted { $0.path < $1.path }
        let real = [corpus.appendingPathComponent("h264.mp4"), corpus.appendingPathComponent("rotated-90.mp4"), corpus.appendingPathComponent("hevc-hdr-hlg.mov")]
        let clips = Array((vids + real).filter { FileManager.default.fileExists(atPath: $0.path) }.prefix(6))
        for style in ["upbeat", "epic"] {
            let t0 = Date(); let out = await BeatReel.make(clips, style: style); let took = Date().timeIntervalSince(t0)
            try await judge("Reel \(style)", out, took: took, want: 8...60)
        }
        let t0 = Date(); let tr = await Trailer.make(clips, title: "Our Summer", lines: ["This summer", "One family", "No limits"]); let took = Date().timeIntervalSince(t0)
        try await judge("Trailer", tr, took: took, want: 10...90)
    }

    private func judge(_ what: String, _ url: URL?, took: Double, want: ClosedRange<Double>) async throws {
        guard let url else { return fail(what, "made nothing (\(BeatReel.lastProblem ?? "no reason given"))") }
        let a = AVURLAsset(url: url), secs = try await a.load(.duration).seconds
        let g = AVAssetImageGenerator(asset: a); g.appliesPreferredTrackTransform = true; g.maximumSize = CGSize(width: 360, height: 640)
        g.requestedTimeToleranceBefore = .zero; g.requestedTimeToleranceAfter = .zero
        var frames: [CGImage] = []; var dark = 0
        for i in 0..<12 { if let im = try? await g.image(at: CMTime(seconds: secs * (Double(i) + 0.5) / 12, preferredTimescale: 600)).image { frames.append(im); if Self.brightness(im) < 0.04 { dark += 1 } } }
        print("BUGHUNT|AUDIT|video|\(what)|\(String(format: "%.1f", secs)) s made in \(Int(took)) s · \(frames.count) frames read, \(dark) black")
        if !want.contains(secs) { fail(what, String(format: "%.1f s long", secs)) }
        if dark > 2 { fail(what, "\(dark) of 12 frames are black") }
        if let dir = env["BUGHUNT_SHOTS"], !frames.isEmpty {
            let w = frames[0].width, h = frames[0].height
            let sheet = UIGraphicsImageRenderer(size: CGSize(width: w * 4, height: h * 3)).image { _ in
                for (i, f) in frames.enumerated() { UIImage(cgImage: f).draw(in: CGRect(x: (i % 4) * w, y: (i / 4) * h, width: w, height: h)) }
            }
            try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
            try? sheet.jpegData(compressionQuality: 0.7)?.write(to: URL(fileURLWithPath: dir).appendingPathComponent("frames-\(what.replacingOccurrences(of: " ", with: "-")).jpg"))
        }
    }
    private static func brightness(_ cg: CGImage) -> Double {
        let ctx = CGContext(data: nil, width: 8, height: 8, bitsPerComponent: 8, bytesPerRow: 32, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)!
        ctx.draw(cg, in: CGRect(x: 0, y: 0, width: 8, height: 8))
        let p = ctx.data!.bindMemory(to: UInt8.self, capacity: 256)
        return (0..<64).reduce(0.0) { $0 + Double(p[$1 * 4]) + Double(p[$1 * 4 + 1]) + Double(p[$1 * 4 + 2]) } / (64 * 765)
    }
}
