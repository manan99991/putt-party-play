import XCTest
@testable import HandyTools

/// Every tool says what it does on the first visit, and the two-line ones say what they can't do, in short plain words.
final class ToolGuideTests: XCTestCase {
    /// Tools whose own page has a step-by-step "How to use".
    private let ownSteps: Set<String> = ["accident", "audioconvert", "audiolab", "billsplit", "brief", "cleaner", "colorvision", "contacts", "datagrab", "fileviewer",
        "findphone", "fitit", "fixit", "formatfix", "gpsdash", "identify", "inventory", "invoice", "light", "meetingnotes", "memory", "mileage", "parksign", "pdfconvert",
        "pdfpages", "pricecheck", "pricelist", "pricewatch", "procam", "qrwifi", "reclaim", "rest", "scan", "scrub", "shield", "shrinkphotos", "shrinkvideos", "sorted",
        "stitch", "subfinder", "terms", "textstudio", "thinking", "translate", "vault", "video", "voicenotes", "warranty"]
    /// Pages that are only a list of tools, each described on its own row.
    private let lists: Set<String> = ["speechnotes", "audiostudio"]

    func testEveryToolExplainsItself() {
        let missing = TOOLS.map(\.id).filter { ToolGuide.all[$0] == nil && !ownSteps.contains($0) && !lists.contains($0) }
        XCTAssertEqual(missing, [], "these tools open with no explanation")
        XCTAssertTrue(ownSteps.isDisjoint(with: ToolGuide.all.keys), "explained twice on one page")
        XCTAssertTrue(Set(ToolGuide.all.keys).isSubset(of: Set(TOOLS.map(\.id))), "explains a tool that isn't there")
    }
    func testTheWordsAreShort() {
        for (id, g) in ToolGuide.all { for s in [g.can, g.cannot] { XCTAssertLessThanOrEqual(s.count, 100, "\(id): \(s)"); XCTAssertTrue(s.hasSuffix("."), "\(id): \(s)") } }
    }
}
