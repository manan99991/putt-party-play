import XCTest
import PDFKit
@testable import HandyTools

/// "Only if…", "unless…", "on every page" and "line by line" in own tools: what comes out, in every way of running one.
final class StepRuleTests: XCTestCase {
    private func photo(_ w: Int, _ h: Int, noise: Bool = true) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: f).image { c in
            var seed: UInt64 = 7
            func next() -> CGFloat { seed = seed &* 6364136223846793005 &+ 1442695040888963407; return CGFloat(seed >> 40) / CGFloat(1 << 24) }
            let step = noise ? 6 : 200
            for y in stride(from: 0, to: h, by: step) { for x in stride(from: 0, to: w, by: step) {
                UIColor(red: next(), green: next(), blue: next(), alpha: 1).setFill(); c.fill(CGRect(x: x, y: y, width: step, height: step))
            } }
        }
    }
    private func pdf(_ pages: [String]) -> Data {
        UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 612, height: 792)).pdfData { c in
            for p in pages { c.beginPage(); (p as NSString).draw(in: CGRect(x: 50, y: 60, width: 500, height: 600), withAttributes: [.font: UIFont.systemFont(ofSize: 26), .foregroundColor: UIColor.black]) }
        }
    }
    private func tool(_ s: [ChainStep]) -> Chain { Chain(id: "t", name: "T", steps: s) }

    func testAStepRunsOnlyWhenItsRuleHolds() async throws {
        let big = try XCTUnwrap(photo(2400, 1800).jpegData(compressionQuality: 1)), small = try XCTUnwrap(photo(600, 400, noise: false).jpegData(compressionQuality: 0.8))
        XCTAssertGreaterThan(big.count, 1_000_000); XCTAssertLessThan(small.count, 1_000_000)
        let c = tool([ChainStep(block: .shrinkImage, settings: ["mb": "1"], only: StepRule(test: .overMB, value: "1"))])
        let a = await ChainRunner.runReport(c, input: .file(big, ext: "jpg"))
        guard case .file(let d, _)? = a.result else { return XCTFail("no result") }
        XCTAssertTrue(a.completed); XCTAssertLessThanOrEqual(d.count, 1_000_000); XCTAssertEqual(a.lines.map(\.mark), [.ran])
        let b = await ChainRunner.runReport(c, input: .file(small, ext: "jpg"))
        guard case .file(let same, _)? = b.result else { return XCTFail("no result") }
        XCTAssertTrue(b.completed); XCTAssertEqual(same, small, "left exactly as it was")
        XCTAssertEqual(b.lines.map(\.mark), [.notNeeded(StepRule(test: .overMB, value: "1"))])
    }

    func testSaysMeansTheWholeWordHoweverItIsWritten() async {
        func says(_ w: String, not: Bool? = nil, _ t: String) async -> Bool { await ChainRunner.holds(StepRule(test: .says, value: w, not: not), .text(t)) }
        var r = await says("invoice", "Your INVOICE is attached"); XCTAssertTrue(r)
        r = await says("tax", "Take a taxi"); XCTAssertFalse(r)
        r = await says("cafe", "Meet at the Café."); XCTAssertTrue(r)
        r = await says("paid", not: true, "Amount due"); XCTAssertTrue(r)
        r = await says("a+b", "total a+b (net)"); XCTAssertTrue(r, "marks in the word are taken as they are")
        r = await says("请假", "我想请假一天"); XCTAssertTrue(r)
    }

    /// The word is looked for in what the picture or the page says, too.
    func testSaysReadsAPhotoAndAPDF() async throws {
        let doc = pdf(["Rent receipt", "Total paid 900"])
        var r = await ChainRunner.holds(StepRule(test: .says, value: "receipt"), .file(doc, ext: "pdf")); XCTAssertTrue(r)
        r = await ChainRunner.holds(StepRule(test: .overPages, value: "1"), .file(doc, ext: "pdf")); XCTAssertTrue(r)
        r = await ChainRunner.holds(StepRule(test: .overPages, value: "2"), .file(doc, ext: "pdf")); XCTAssertFalse(r)
        let page = DocEngine.renderPage(try XCTUnwrap(PDFDocument(data: doc)?.page(at: 0)), maxWidth: 1400)
        r = await ChainRunner.holds(StepRule(test: .says, value: "receipt"), .image(page)); XCTAssertTrue(r)
        r = await ChainRunner.holds(StepRule(test: .tall), .image(page)); XCTAssertTrue(r)
        r = await ChainRunner.holds(StepRule(test: .tall, not: true), .image(page)); XCTAssertFalse(r)
    }

    func testAPhotoStepOnEveryPageOfAPDF() async throws {
        let c = tool([ChainStep(block: .watermark, settings: ["text": "SPECIMEN"], each: true)])
        XCTAssertEqual(c.startsWith, .pdf); XCTAssertNil(c.problem(starting: .pdf))
        let r = await ChainRunner.runReport(c, input: .file(pdf(["Monday report", "Tuesday report", "Friday report"]), ext: "pdf"))
        guard case .file(let d, let ext)? = r.result, ext == "pdf", let out = PDFDocument(data: d) else { return XCTFail("no PDF came out") }
        XCTAssertEqual(out.pageCount, 3)
        for (i, word) in ["Monday", "Tuesday", "Friday"].enumerated() {
            let page = try XCTUnwrap(out.page(at: i))
            XCTAssertTrue(page.string?.contains(word) == true, "page \(i + 1) keeps its words: \(page.string ?? "none")")
            let read = DocEngine.recognize(DocEngine.renderPage(page, maxWidth: 1700)).map(\.text).joined(separator: " ")
            XCTAssertTrue(read.uppercased().contains("SPECIMEN"), "page \(i + 1) is marked: \(read)")
        }
    }

    func testLineByLineKeepsTheLines() async {
        let c = tool([ChainStep(block: .cleanLinks, each: true)])
        let r = await ChainRunner.run(c, input: .text("https://shop.example/a?utm_source=x\n\nNo link on this line\nhttps://shop.example/b?utm_medium=y"))
        guard case .success(.text(let t)) = r else { return XCTFail("nothing came out") }
        let lines = t.components(separatedBy: "\n")
        XCTAssertEqual(lines.count, 4, t)
        XCTAssertFalse(t.contains("utm_"), t)
        XCTAssertEqual(lines[2], "No link on this line", "a line with nothing to do stays")
    }

    /// Steps that only fit when an earlier one ran are refused before saving, in plain words.
    func testAToolThatCouldGetStuckIsRefused() {
        let bad = tool([ChainStep(block: .readText, only: StepRule(test: .tall)), ChainStep(block: .summarize)])
        XCTAssertEqual(bad.problem(starting: .image), "Step 1 only runs sometimes. When it doesn't, step 2, Summarize, gets a photo but needs text.")
        let good = tool([ChainStep(block: .enhance, only: StepRule(test: .tall)), ChainStep(block: .shrinkImage, settings: ["mb": "1"])])
        XCTAssertNil(good.problem(starting: .image))
    }

    /// Tools saved before this existed still open, exactly as they were; new ones survive saving and a link.
    func testOldAndNewToolsBothOpen() throws {
        let old = #"[{"id":"a","name":"Old","steps":[{"block":"shrinkImage","settings":{"mb":"2"}}]}]"#
        let tools = try SafeList.decode([Chain].self, from: Data(old.utf8), aside: nil)
        XCTAssertEqual(tools.first?.steps, [ChainStep(block: .shrinkImage, settings: ["mb": "2"])])
        let new = tool([ChainStep(block: .shrinkImage, settings: ["mb": "2"], only: StepRule(test: .overMB, value: "2")), ChainStep(block: .stripLocation)])
        XCTAssertEqual(try JSONDecoder().decode(Chain.self, from: JSONEncoder().encode(new)), new)
        XCTAssertEqual(ToolLink.chain(from: try XCTUnwrap(ToolLink.link(for: new)))?.steps, new.steps)
    }

    /// What's described is what's built (the same list is scored on every planner change).
    func testDescribedConditions() {
        for r in RuleRequests.all { XCTAssertEqual(ChainPlanner.guess(r.ask).map { RuleRequests.told($0.chain) }, r.want, r.ask) }
    }
    func testANameMatchesTheChoicesInside() {
        XCTAssertEqual(ChainPlanner.keywordPlan("translate this pdf to spanish please my friend")?.name.contains("English"), false)
        XCTAssertEqual(ChainText.autoName(tool([ChainStep(block: .voiceChange, settings: ["voice": "robot"])])).lowercased().contains("robot"), true)
        XCTAssertEqual(ChainText.autoName(tool([ChainStep(block: .hideSensitive, each: true)])), "Hide faces and numbers on every page")
    }

    /// Every step, every "only if" and the tool's own name in each of the app's languages; nothing left in English or half filled in.
    func testStepsRulesAndNamesAreInEveryLanguage() {
        let before = Localizer.chosen; defer { Localizer.shared.use(before) }
        Localizer.shared.use("en")
        let rules = [ChainKind.text, .image, .pdf, .video].flatMap { StepRule.tests(for: $0) }.flatMap { [StepRule(test: $0, value: "7"), StepRule(test: $0, value: "7", not: true)] }
        let english = rules.map(\.label)
        for code in ["es", "fr", "de", "it", "pt", "hi", "ja", "zh"] {
            Localizer.shared.use(code)
            for b in Block.allCases { XCTAssertTrue(L(b.title) != b.title || b.title == "Sticker", "\(code): \(b.title)") }
            for (r, e) in zip(rules, english) {
                XCTAssertNotEqual(r.label, e, code); XCTAssertFalse(r.label.contains("%"), "\(code): \(r.label)")
                if r.test != .tall { XCTAssertTrue(r.label.contains("7"), "\(code): \(r.label)") }
            }
            let t = tool([ChainStep(block: .pdfText), ChainStep(block: .translate, settings: ["to": "es"], only: rules.first { $0.test == .says })])
            let name = ChainText.autoName(t)
            XCTAssertFalse(name.contains("Read the PDF") || name.contains("only if"), "\(code): \(name)")
            var other = t; other.steps[1].settings["to"] = "fr"
            XCTAssertFalse(ChainText.outdated(name, t)); XCTAssertTrue(ChainText.outdated(name, other), "\(code): \(name) no longer says what it does")
        }
        Localizer.shared.use("es")
        XCTAssertEqual(ChainText.autoName(tool([ChainStep(block: .hideSensitive, each: true)])), "Ocultar caras y números (cada página)")
    }
}
