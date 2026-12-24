import XCTest
import SwiftUI
@testable import HandyTools

/// The map from kind to jobs, held both ways round, and pictures of the page for different things.
@MainActor final class WhatIsItPageTests: XCTestCase {
    private var photo: ChainPayload { .image(UIGraphicsImageRenderer(size: CGSize(width: 20, height: 20)).image { _ in }) }
    private func payloads() -> [(RealType, ChainPayload)] {
        [(.photo, photo), (.gif, photo), (.pdf, .file(SampleAssets.pdf(), ext: "pdf")), (.video, .video(URL(fileURLWithPath: "/a.mov"))), (.audio, .file(Data([1]), ext: "m4a")), (.text, .text("Dinner with Sam on Friday at 7:30 pm. Call +1 212 555 0123 or see https://example.com/a?utm_source=x"))]
    }

    func testEveryJobOnTheMapIsRealAndCanBeOpened() {
        for (type, p) in payloads() {
            for s in [nil] + WhatIsIt.Subject.allCases.map(Optional.init) {
                for sure in [true, false] {
                    var a = WhatIsIt.Answer(type: type); a.subject = s; a.sure = sure && s != nil; a.maybe = sure ? [] : [s].compactMap { $0 }
                    for id in WhatIsItJobs.jobs(a) {
                        XCTAssertFalse(WhatIsItJobs.title(id, a).isEmpty, "\(id) has no short name")
                        if id.hasPrefix("tool-") { let t = String(id.dropFirst(5)); XCTAssertTrue(TOOLS.contains { $0.id == t }, "\(t) isn't a tool"); XCTAssertTrue(ToolHandoff.takes(t, p), "\(t) doesn't take \(type.rawValue) (\(s?.rawValue ?? "-"))") }
                        else if id.hasPrefix("chain-") { let c = String(id.dropFirst(6)); XCTAssertFalse(ChainTemplates.retired.contains(c), "\(c) is retired"); XCTAssertNotNil((OwnFlows.all + ChainTemplates.all).first { $0.id == c }, "\(c) isn't a flow") }
                    }
                    let jobs = PageJobs.list(a, p)
                    XCTAssertTrue((4...6).contains(jobs.count), "\(type.rawValue) \(s?.rawValue ?? "-"): \(jobs.count) jobs")
                    XCTAssertEqual(Set(jobs.map(\.title)).count, jobs.count, "a name twice for \(type.rawValue) \(s?.rawValue ?? "-")")
                    if let s, sure { XCTAssertFalse(WhatIsItJobs.called(s).isEmpty); XCTAssertFalse(WhatIsItJobs.short(s).isEmpty) }
                }
            }
        }
    }

    /// "All tools for photos": every tool that takes the type is there once, whatever the kind.
    func testEveryToolThatTakesATypeIsReachableOnce() {
        for (type, p) in payloads() {
            let k: ChainKind = p.kind == .photoFile ? .image : p.kind, tools = ToolHandoff.tools(for: k).filter { $0 != "fileviewer" }
            XCTAssertEqual(Set(tools).count, tools.count)
            let all = Guide.sort(kind: k, count: 1, tools: tools, chains: ChainStore.offers(for: k, mine: [], last: nil), voices: k == .audio).flatMap(\.options).map(\.id)
            XCTAssertEqual(Set(all).count, all.count, "twice in all tools for \(type.rawValue)")
            for t in tools { XCTAssertTrue(all.contains("tool-" + t), "\(t) missing for \(type.rawValue)") }
        }
    }

    func testAPhotoBecomesAPageForPDFToolsAndAPDFBecomesWords() async {
        let page = await ToolHandoff.suited("pdfsign", photo); XCTAssertEqual(page.first?.kind, .pdf)
        let words = await ToolHandoff.suited("terms", .file(SampleAssets.pdf(), ext: "pdf")); XCTAssertEqual(words.first?.kind, .text)
        let picture = await ToolHandoff.suited("datagrab", .file(SampleAssets.pdf(), ext: "pdf")); XCTAssertNotNil(picture.first.flatMap(ToolHandoff.image))
    }

    func testPagePictures() async throws {
        guard let dir = WhatIsItScoreTests.folder else { throw XCTSkip("no test set here") }
        let out = dir.appendingPathComponent("shots"); try FileManager.default.createDirectory(at: out, withIntermediateDirectories: true)
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first as? UIWindowScene)
        func shoot(_ name: String, _ files: [String], big: Bool = false, language: String? = nil, height: CGFloat = 852) async throws {
            let urls = files.map { dir.appendingPathComponent($0) }; guard urls.allSatisfy({ FileManager.default.fileExists(atPath: $0.path) }) else { print("SHOW|\(name)|missing"); return }
            let was = Localizer.chosen; if let language { Localizer.shared.use(language) }
            let g = await Task.detached { FileLanding.given(for: urls) }.value
            let w = UIWindow(windowScene: scene); w.frame = CGRect(x: 0, y: 0, width: 393, height: height)
            let page = GuideView(given: g, mine: []).environmentObject(StoreManager.shared).environmentObject(ThemeManager.shared).environment(\.dynamicTypeSize, big ? .accessibility5 : .large)
            w.rootViewController = UIHostingController(rootView: page); w.isHidden = false
            let t0 = Date()
            // The page as it stands at once, and when it knows.
            try await Task.sleep(for: .milliseconds(350)); if name == "bill" { try save(w, out.appendingPathComponent(name + "-first.jpg")) }
            try await Task.sleep(for: .seconds(12)); try save(w, out.appendingPathComponent(name + ".jpg"))
            print("SHOW|\(name)|\(Int(Date().timeIntervalSince(t0) * 1000))")
            w.isHidden = true; w.rootViewController = nil; Localizer.shared.use(was)
        }
        try await shoot("bill", ["bill1.jpg"]); try await shoot("contract", ["files/words.pdf"]); try await shoot("scam", ["scam1.png"]); try await shoot("video", ["files/clip.mp4"]); try await shoot("sound", ["files/memo.m4a"])
        try await shoot("menu-de", ["menu1.jpg"], language: "de"); try await shoot("contract-ja", ["con1.jpg"], language: "ja"); try await shoot("bill-large-text", ["bill1.jpg"], big: true, height: 1700); try await shoot("receipts", ["rec1.jpg", "rec2.jpg"])
    }
    private func save(_ w: UIWindow, _ u: URL) throws {
        let f = UIGraphicsImageRendererFormat(); f.scale = 2; f.opaque = true
        let img = UIGraphicsImageRenderer(size: w.bounds.size, format: f).image { _ in w.drawHierarchy(in: w.bounds, afterScreenUpdates: true) }
        try XCTUnwrap(img.jpegData(compressionQuality: 0.8)).write(to: u)
    }
}
