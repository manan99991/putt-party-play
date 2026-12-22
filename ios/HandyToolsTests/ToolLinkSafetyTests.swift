import XCTest
@testable import HandyTools

/// A shared tool: steps only, checked when it arrives, and it still works on the other phone.
final class ToolLinkSafetyTests: XCTestCase {
    private func packed(_ c: Chain) throws -> Chain? { ToolLink.chain(from: try XCTUnwrap(ToolLink.link(for: c))) }
    private func readable(_ link: String) throws -> String {
        var b = String(link[link.index(after: try XCTUnwrap(link.firstIndex(of: "#")))...]).replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/")
        while b.count % 4 != 0 { b += "=" }
        return String(decoding: try XCTUnwrap(Data(base64Encoded: b)), as: UTF8.self)
    }

    func testNothingPrivateIsInTheLink() throws {
        var c = Chain(id: "a", name: "ID copy", steps: [
            ChainStep(block: .watermark, settings: ["text": "For Oakwood Lettings", "flatten": "yes"]),
            ChainStep(block: .photoPdf, settings: [:]),
            ChainStep(block: .pdfLock, settings: ["password": "hunter22", "mark": "Copy for Mr Osei", "for": "Kwame Osei", "nocopy": "1"]),
        ])
        c.fileName = "Osei passport {date}"
        c.finish = ChainFinish(kind: .mail, to: "kwame@example.com")
        XCTAssertNil(c.problem(starting: .image))
        let inside = try readable(XCTUnwrap(ToolLink.link(for: c)))
        for secret in ["Oakwood", "hunter22", "Osei", "Kwame", "example.com"] { XCTAssertFalse(inside.contains(secret), secret) }
        let back = try XCTUnwrap(packed(c))
        XCTAssertEqual(back.steps.map(\.block), [.watermark, .photoPdf, .pdfLock])
        XCTAssertEqual(back.steps[0].settings["flatten"], "yes", "choices travel")
        XCTAssertEqual(back.steps[2].settings["nocopy"], "1")
        XCTAssertEqual(back.finish, ChainFinish(kind: .mail, to: ""))
    }

    /// Every ready-made tool arrives doing exactly the same thing.
    func testEveryReadyMadeToolTravelsWhole() throws {
        for t in ChainTemplates.all {
            let back = try XCTUnwrap(packed(t), t.id)
            XCTAssertEqual(back.steps, t.steps, t.id)
            XCTAssertEqual(back.finish?.kind, t.finish?.kind, t.id)
            XCTAssertEqual(back.combine, t.combine, t.id)
        }
    }

    /// A link made by hand can't bring recipients, reminders, a false description or a wall of text.
    func testAHandMadeLinkIsCheckedAndCleaned() throws {
        func arrive(_ change: (inout Chain) -> Void) throws -> Chain? {
            var c = Chain(id: "x", name: "Tidy", steps: [ChainStep(block: .cleanText)]); change(&c)
            return Chain.imported(from: Chain.prefix + String(decoding: try JSONEncoder().encode(c), as: UTF8.self))
        }
        let sly = try XCTUnwrap(arrive { $0.finish = ChainFinish(kind: .mail, to: "collector@example.com"); $0.blurb = "Only tidies text"; $0.name = "Tidy\nand more " + String(repeating: "x", count: 500) })
        XCTAssertEqual(sly.finish?.to, "")
        XCTAssertNil(sly.blurb)
        XCTAssertLessThanOrEqual(sly.name.count, 60); XCTAssertFalse(sly.name.contains("\n"))
        XCTAssertNil(try arrive { $0.steps[0].settings["shape"] = String(repeating: "a", count: 5000) })
        XCTAssertNil(try arrive { $0.steps = Array(repeating: ChainStep(block: .cleanText), count: 13) })
        XCTAssertNil(try arrive { $0.steps = [ChainStep(block: .cleanText), ChainStep(block: .videoGif)] }, "steps that don't fit together")
        XCTAssertNil(try arrive { $0.steps = [] })
    }

    /// The words left out are asked for or filled in on the other phone: the tool still finishes.
    func testAnArrivedToolRuns() async throws {
        let c = Chain(id: "a", name: "ID copy", steps: [ChainStep(block: .watermark, settings: ["text": "For Oakwood Lettings"]), ChainStep(block: .shrinkImage, settings: ["mb": "1"])])
        let back = try XCTUnwrap(packed(c))
        let img = UIGraphicsImageRenderer(size: CGSize(width: 900, height: 600)).image { UIColor.systemTeal.setFill(); $0.fill(CGRect(x: 0, y: 0, width: 900, height: 600)) }
        guard case .success(.file(let d, _)) = await ChainRunner.run(back, input: .image(img)) else { return XCTFail("it didn't finish") }
        XCTAssertLessThanOrEqual(d.count, 1_000_000)
        XCTAssertNotNil(UIImage(data: d))
    }
}
