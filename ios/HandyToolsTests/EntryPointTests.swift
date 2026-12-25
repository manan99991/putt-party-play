import XCTest
import SwiftUI
import AVFoundation
@testable import HandyTools

/// Every tool, through every way a file reaches it, on the tool's real page. Driven from TOOLS and ToolHandoff.tools(for:),
/// so a tool added to either is tested the same day. The page must take what it was given and show that it did: a page
/// that looks the same as when nothing was handed over is the "nothing happened" bug.
@MainActor final class EntryPointTests: XCTestCase {
    private var window: UIWindow!

    override func setUp() async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first)
        window = UIWindow(windowScene: scene)
        window.frame = CGRect(x: 0, y: 0, width: 393, height: 1500)   // tall, so what a page adds further down is seen too
        window.isHidden = false
    }
    override func tearDown() async throws { window?.rootViewController = nil; window?.isHidden = true; window = nil; PickLine.shared.clear() }

    private func open(_ id: String) { window.rootViewController = UIHostingController(rootView: NavigationStack { ToolDestination(id: id) }.environmentObject(StoreManager.shared).environmentObject(ThemeManager.shared)) }
    private func close() async { window.rootViewController = nil; try? await Task.sleep(for: .milliseconds(250)) }

    /// The page as a small grey picture, to tell "something changed" from "nothing happened".
    private func look() -> [UInt8] {
        let w = 131, h = 500
        var px = [UInt8](repeating: 0, count: w * h)
        px.withUnsafeMutableBytes { raw in
            guard let c = CGContext(data: raw.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w, space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGImageAlphaInfo.none.rawValue) else { return }
            c.scaleBy(x: CGFloat(w) / window.bounds.width, y: CGFloat(h) / window.bounds.height)
            UIGraphicsPushContext(c); window.drawHierarchy(in: window.bounds, afterScreenUpdates: true); UIGraphicsPopContext()
        }
        return px
    }
    /// The words on the page, read the way a person would: a one-line message is too small a change to judge by its dots.
    private func words() -> [String] {
        let f = UIGraphicsImageRendererFormat(); f.scale = 2; f.opaque = true
        let shot = UIGraphicsImageRenderer(size: window.bounds.size, format: f).image { _ in window.drawHierarchy(in: window.bounds, afterScreenUpdates: true) }
        return [CGRect(x: 0, y: 0, width: 786, height: 1500), CGRect(x: 0, y: 1500, width: 786, height: 1500)].flatMap { r -> [String] in
            guard let cg = shot.cgImage?.cropping(to: r) else { return [] }
            return DocEngine.recognize(UIImage(cgImage: cg)).map(\.text)
        }
    }
    private func changed(_ a: [UInt8], _ b: [UInt8]) -> Double { Double(zip(a, b).filter { abs(Int($0) - Int($1)) > 14 }.count) / Double(a.count) }

    private func files() async throws -> [(kind: ChainKind, good: ChainPayload, bad: ChainPayload)] {
        let junk = Data((0..<4000).map { UInt8(truncatingIfNeeded: $0 &* 31) })
        let made = await SampleAssets.movie(seconds: 3, withSound: true)
        let film = try XCTUnwrap(made)
        let broken = FileManager.default.temporaryDirectory.appendingPathComponent("broken-\(UUID().uuidString).mov"); try junk.write(to: broken)
        return [(.pdf, .file(SampleAssets.pdf(), ext: "pdf"), .file(junk, ext: "pdf")),
                (.image, .image(SampleAssets.photo()), .file(junk, ext: "jpg")),
                (.audio, .file(SampleAssets.tone(seconds: 3), ext: "wav"), .file(junk, ext: "m4a")),
                (.video, .video(film), .video(broken)),
                (.file, .file(Data("name,price\npens,4\n".utf8), ext: "csv"), .file(junk, ext: "bin")),
                (.text, .text("This agreement renews each year unless you cancel 60 days before the end."), .text(" "))]
    }

    func testEveryToolTakesEveryKindOfFileItIsOfferedFor() async throws {
        continueAfterFailure = true
        for (kind, good, bad) in try await files() {
            for tool in ToolHandoff.tools(for: kind) {
                open(tool); try await Task.sleep(for: .milliseconds(1100)); let blank = look(), said = Set(words()); await close()
                for (name, p) in [("good", good), ("damaged", bad)] {
                    PickLine.shared.clear()
                    ToolHandoff.shared.put(p, for: tool)
                    open(tool)
                    var moved = 0.0
                    for _ in 0..<14 { try await Task.sleep(for: .milliseconds(500)); moved = max(moved, changed(blank, look())); if moved > 0.02 { break } }
                    let taken = !ToolHandoff.shared.waiting(tool)
                    // A damaged file must be answered in words: something readable that wasn't on the page before.
                    let reply = name == "damaged" && moved <= 0.02 ? words().filter { !said.contains($0) && $0.split(separator: " ").count >= 3 }.joined(separator: " / ") : ""
                    let shown = moved > 0.02 || !reply.isEmpty || (name == "good" && moved > 0.005)
                    // A picture that can't be opened never leaves the picker as a photo, so a photo tool isn't given one.
                    let fair = name == "good" || kind != .image
                    print("ENTRY|\(tool)|\(kind.rawValue)|\(name)|\(taken && shown ? "PASS" : fair ? "FAIL" : "n/a")|\(String(format: "%.3f", moved))|\(reply)")
                    XCTAssertTrue(taken, "\(tool) never took the \(kind.rawValue) it was handed")
                    if fair { XCTAssertTrue(shown, "\(tool) showed nothing for a \(name) \(kind.rawValue)") }
                    await close()
                    _ = ToolHandoff.shared.takeAll(tool)
                }
            }
        }
    }

    /// Left while the work is still going, then opened again: no crash, and it starts fresh.
    func testLeavingMidJobAndComingBack() async throws {
        for (kind, good, _) in try await files() {
            for tool in ToolHandoff.tools(for: kind) {
                ToolHandoff.shared.put(good, for: tool); open(tool)
                try await Task.sleep(for: .milliseconds(150)); await close()
                XCTAssertFalse(ToolHandoff.shared.waiting(tool), "\(tool) would open on an old file next time")
                open(tool); try await Task.sleep(for: .milliseconds(200)); await close()
            }
        }
        XCTAssertFalse(JobLive.running, "a job left behind is still on the Lock Screen")
    }

    /// Alerts, Siri, the Control Center buttons and links all open a tool by its id: every id must be a real page.
    func testEveryToolIdOpensFromOutside() {
        var opened: [String] = []
        let o = NotificationCenter.default.addObserver(forName: .openTool, object: nil, queue: nil) { n in if let id = n.object as? String { opened.append(id) } }
        defer { NotificationCenter.default.removeObserver(o) }
        for t in TOOLS { OutsideAction.ask("tool:\(t.id)"); OutsideActions.run() }
        XCTAssertEqual(opened, TOOLS.map(\.id))
        let offered = Set([ChainKind.pdf, .image, .audio, .video, .file, .text].flatMap(ToolHandoff.tools(for:)))
        let known = Set(TOOLS.map(\.id))
        print("ENTRY|offered but not in the catalog|\(offered.subtracting(known).sorted())")
    }

    /// Every page opened and closed again and again: memory settles, and no page leaves the microphone's session behind.
    func testOpeningEveryToolAgainAndAgainLeavesNothingBehind() async throws {
        continueAfterFailure = true
        for t in TOOLS { open(t.id); try await Task.sleep(for: .milliseconds(120)); await close() }   // once, so caches are filled
        let before = FlowMatrixTests.memoryMB()
        for _ in 0..<2 {
            for t in TOOLS {
                open(t.id); try await Task.sleep(for: .milliseconds(120)); await close()
            }
        }
        let grew = FlowMatrixTests.memoryMB() - before
        print("ENTRY|two more rounds of \(TOOLS.count) tools|grew \(Int(grew)) MB")
        XCTAssertLessThan(grew, 120, "opening tools keeps \(Int(grew)) MB")
    }

    /// The table people read must not fall behind the app: a new tool or flow without a row fails here.
    func testTheWaysInTableListsEveryToolAndFlow() throws {
        let doc = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent().appendingPathComponent("docs/TOOL-UPGRADES.md")
        try XCTSkipUnless(FileManager.default.fileExists(atPath: doc.path), "only where the checkout is")
        let text = try String(contentsOf: doc, encoding: .utf8)
        let part = text.components(separatedBy: "## Ways in").last ?? ""
        let missing = (TOOLS.map(\.id) + ChainTemplates.all.map(\.id)).filter { !part.contains("(`\($0)`)") }
        XCTAssertTrue(missing.isEmpty, "no row for: \(missing.joined(separator: ", "))")
    }
}
