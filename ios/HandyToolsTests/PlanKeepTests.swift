import XCTest
@testable import HandyTools

/// The last check on every plan, both ways round: it starts with what was named, keeps to every "don't", has every size, speed and language in it or says
/// which is missing, sends nothing unasked, and what it shows is what runs. Then a stand-in for Apple's model: right, wrong, slow, silent and against a
/// "don't". And what may go to Apple's cloud. (24 Dec)
@MainActor final class PlanKeepTests: XCTestCase {
    override func tearDown() async throws { PlanModel.standIn = nil; PlanModel.seconds = (6, 8) }
    private struct No: Error {}
    private func plan(_ s: String, line: UInt = #line) throws -> Describe.Plan {
        if case .plan(let p) = Describe.read(s) { return p }
        XCTFail("no plan for: \(s), but \(Describe.read(s))", line: line); throw No()
    }
    private func blocks(_ s: String, line: UInt = #line) throws -> [Block] { try plan(s, line: line).chain.steps.map(\.block) }

    // MARK: a) it starts with what was named

    func testItStartsWithWhatWasNamed() throws {
        let want: [(String, ChainKind)] = [("translate this pdf into french", .pdf), ("sum up my recording in 3 sentences", .audio), ("sum up my lecture recording and email it to me", .audio), ("translate the sign in my photo to english", .image), ("read this pdf out loud", .pdf),
            ("make my receipt pdf smaller than 1 MB", .pdf), ("shrink my screen recording under 20 MB", .video), ("mute my screen recording", .video), ("turn my voice memo into a to do list", .audio), ("find the tasks in this photo of my notes", .image), ("make bullet points of this pdf", .pdf),
            ("turn this recording into a pdf", .audio), ("shrink this photo under 1 MB", .image), ("shrink this video under 10 MB", .video)]
        var bad: [String] = []
        for (s, k) in want { guard case .plan(let p) = Describe.read(s) else { bad.append("\(s): \(Describe.read(s))"); continue }; if p.chain.startsWith != k { bad.append("\(s): starts from \(p.chain.startsWith?.label ?? "nothing")") } }
        XCTAssertEqual(bad, [])
    }
    /// Every list we have: whatever is named, no plan starts from anything else.
    func testNoPlanStartsFromSomethingElse() {
        var bad: [String] = []
        for s in known() { if case .plan(let p) = Describe.read(s) { for f in PlanKeep.faults(s, p) { bad.append("\(s) → \(p.chain.steps.map(\.block.rawValue)): \(f)") } } }
        bad.forEach { print("AUDIT| fault: \($0)") }; XCTAssertEqual(bad.count, 0, "\(bad.count) plans the check itself refuses")
    }
    private func known() -> [String] { (PlannerCases.tester + PlannerCases.iphone + PlannerCases.everyday).map(\.ask) + PlannerCases.opposites.map(\.ask) }

    // MARK: b) nothing is called missing when a step does it

    func testAPartAStepDoesIsAStep() throws {
        for (s, b) in [("make my photo black and white and take out the location", [Block.artFilter, .stripLocation]), ("cut my video to the first 10 seconds, rotate it and mute it", [.videoTrim, .videoRotate, .videoMute]), ("get the words out of this pdf and translate them to german and read them out loud", [.pdfText, .translate, .readAloud])] {
            let p = try plan(s); XCTAssertTrue(b.allSatisfy(p.chain.steps.map(\.block).contains), "\(s): \(p.chain.steps.map(\.block))"); XCTAssertEqual(p.not, [], s)
        }
    }

    // MARK: c) "don't", "not" and "but keep"

    func testWhatWasRefusedIsNeverDone() throws {
        let cases: [(String, [Block], [Block])] = [("make my photo a png but don't shrink it", [.convertImage], [.shrinkImage]), ("don't mute it, just make my video smaller", [.videoShrink], [.videoMute]), ("shrink my photo without cropping it", [.shrinkImage], [.resizePhoto]),
            ("blur the plates in my photo but keep the location", [.hideSensitive], [.stripLocation]), ("put a password on my pdf, do not compress it", [.pdfLock], [.pdfShrink]), ("read the text in my photo but don't translate it", [.readText], [.translate]),
            ("make my video vertical and keep the sound", [.videoVertical], [.videoMute]), ("brighten my photo but keep the background", [.enhance], [.cutout]), ("hide the names but don't hide the faces in my photo", [.hideSensitive], [.emojiFaces])]
        for (s, has, never) in cases { let b = try blocks(s); XCTAssertTrue(has.allSatisfy(b.contains), "\(s): \(b)"); XCTAssertTrue(Set(b).isDisjoint(with: never), "\(s): \(b)") }
        // The same words without the "don't" do it.
        XCTAssertTrue(try blocks("make my photo a png and shrink it").contains(.shrinkImage)); XCTAssertTrue(try blocks("make my video smaller and mute it").contains(.videoMute))
        XCTAssertNil(try plan("shrink my pdf but don't email it").chain.finish); XCTAssertEqual(try plan("shrink my pdf and email it").chain.finish?.kind, .mail)
        // Nothing left but what was refused: nothing is built.
        if case .plan(let p) = Describe.read("don't shrink my photo") { XCTFail("built \(p.chain.steps.map(\.block))") }
        XCTAssertEqual(PlanKeep.refused(" shrink my photo and don't stretch it like last time ").odd.count, 1, "what we can't be sure of is said")
    }

    // MARK: d) sizes, lengths, speeds, languages

    func testEveryValueSaidIsInThePlanOrMissing() throws {
        func set(_ s: String, _ b: Block, _ k: String, line: UInt = #line) throws -> String? { try plan(s, line: line).chain.steps.first { $0.block == b }?.settings[k] }
        XCTAssertEqual(try set("keep the first ten seconds of my video", .videoTrim, "secs"), "10"); XCTAssertEqual(try set("keep only the last minute of my video", .videoTrim, "secs"), "60"); XCTAssertEqual(try set("keep the first half a minute of my video", .videoTrim, "secs"), "30")
        XCTAssertEqual(try set("play my video at 1.5x speed", .videoSpeed, "speed"), "1.5"); XCTAssertEqual(try set("make my video 3 times faster", .videoSpeed, "speed"), "3"); XCTAssertEqual(try set("make my video 4x faster", .videoSpeed, "speed"), "faster"); XCTAssertEqual(try set("slow my video down to quarter speed", .videoSpeed, "speed"), "0.25")
        XCTAssertEqual(try set("shrink my video to under two megabytes", .videoShrink, "mb"), "2"); XCTAssertEqual(try set("translate this letter from german to polish", .translate, "to"), "pl")
        XCTAssertEqual(try set("rotate my video counterclockwise", .videoRotate, "turn"), "left"); XCTAssertEqual(try set("rotate my video 180 degrees", .videoRotate, "turn"), "flip"); XCTAssertEqual(try set("keep the first 3 pages of my pdf", .pdfPages, "pages"), "1-3")
        for (s, part) in [("translate this text into french and german", "German"), ("rotate my video 45 degrees", "45"), ("sum up this text in 100 words", "100 words"), ("make my photo smaller than 2 MB at 300 dpi", "300 dpi")] { let p = try plan(s); XCTAssertTrue(p.not.contains { $0.contains(part) }, "\(s): \(Describe.lines(p.chain).map(\.text)) not \(p.not)") }
        // What they have isn't what they want.
        XCTAssertEqual(try plan("sum up my 40 minute recording in 3 sentences").not, []); XCTAssertEqual(try plan("shrink my 50 MB video under 10 MB").not, [])
    }

    // MARK: e) nothing is sent unasked

    func testNothingIsSentUnasked() throws {
        for s in ["rewrite this email so it sounds friendlier", "sum up this email in 2 sentences", "someone sent me this email, is it a scam", "translate this email into spanish", "make a contact from this email signature", "find the phone numbers and emails in this text"] { if case .plan(let p) = Describe.read(s) { XCTAssertNil(p.chain.finish, "\(s): \(String(describing: p.chain.finish))") } }
        // Sending it is no reason to change it.
        XCTAssertEqual(try blocks("turn a png into a jpg and email it"), [.convertImage]); XCTAssertEqual(try blocks("lock my pdf with a password and email it"), [.pdfLock]); XCTAssertTrue(try blocks("turn a png into a jpg, make it small and email it").contains(.shrinkImage))
        for s in ["sum up this email and email it to my boss", "shrink my photo and email it", "send this photo by email without the location", "make this video small enough to email"] { XCTAssertEqual(try plan(s).chain.finish?.kind, .mail, s) }
    }

    // MARK: f) what is spoken, what it becomes, and the plan is what runs

    func testTheSpokenLanguageIsNeverTheOneItBecomes() throws {
        func lang(_ s: String) throws -> (String?, String?) { let c = try plan(s).chain; return (c.steps.first { $0.block == .speechText }?.settings["lang"], c.steps.first { $0.block == .translate }?.settings["to"]) }
        var r = try lang("write out my recording in spanish"); XCTAssertNil(r.0); XCTAssertEqual(r.1, "es")
        r = try lang("write out my spanish voice memo"); XCTAssertEqual(r.0, "es"); XCTAssertNil(r.1)
        r = try lang("write out my recording, it's in french, and translate it to english"); XCTAssertEqual(r.0, "fr"); XCTAssertEqual(r.1, "en")
        r = try lang("translate my voice memo from german to italian"); XCTAssertEqual(r.0, "de"); XCTAssertEqual(r.1, "it")
        XCTAssertTrue(Describe.say(ChainStep(block: .speechText, settings: ["lang": "es"])).contains("("), "the language that will be listened for is on the plan")
    }
    /// No step carries a setting its line doesn't show.
    func testNothingRunsThatThePlanDoesntShow() {
        let quiet: Set<String> = ["flatten", "cc", "days", "open", "mark", "list"]; var bad: Set<String> = []
        for s in known() + ["write out my spanish voice memo", "play my video at 1.5x speed"] {
            guard case .plan(let p) = Describe.read(s) else { continue }
            for st in p.chain.steps { var usual = Describe.defaults(st.block); if st.block == .hideSensitive { usual["what"] = "numbers" }; for (k, v) in st.settings where !v.isEmpty && v != usual[k] && !quiet.contains(k) { var n = st; n.settings[k] = usual[k]; if Describe.say(n) == Describe.say(st) { bad.insert("\(st.block.rawValue).\(k)=\(v) (\(s))") } } }
        }
        XCTAssertEqual(bad.sorted(), [])
    }

    // MARK: a stand-in for Apple's model

    private func with(_ f: PlanModel.Form?, wait: Double = 0) { PlanModel.standIn = ({ _ in if wait > 0 { try? await Task.sleep(for: .seconds(wait)) }; return f }, nil) }
    private func form(_ s: [String], start: String = "photo", ending: String = "none", missing: [String] = []) -> PlanModel.Form { PlanModel.Form(start: start, steps: s.map { let p = $0.split(separator: "=", maxSplits: 1).map(String.init); return PlanModel.Step(step: p[0], value: p.count > 1 ? p[1] : "") }, missing: missing, ending: ending) }
    private func built(_ s: Describe.Said) -> [Block] { if case .plan(let p) = s { return p.chain.steps.map(\.block) }; return [] }

    func testAModelThatAgreesIsThePlan() async {
        with(form(["videoMute", "videoShrink=8 MB"], start: "video")); let r = await PlanModel.said("mute my video and get it under 8 MB"); XCTAssertEqual(built(r), [.videoMute, .videoShrink])
    }
    func testAModelReadsWhatTheRulesCouldnt() async {
        let s = "the thing my nephew filmed is a whopper, get it down to 12 MB (it's a video)"; with(form(["videoShrink=12 MB"], start: "video")); let r = await PlanModel.said(s); XCTAssertEqual(built(r), [.videoShrink])
    }
    func testAWrongAnswerIsNeverBuilt() async {
        let ask = "shrink my photo under 1 MB but don't take out the location"
        for f in [form(["shrinkImage=1 MB", "stripLocation"]), form(["videoShrink=1 MB"], start: "video"), form(["pdfLock"], start: "pdf"), form(["shrinkImage=1 MB", "cutout"]), form(["shrinkImage=9 MB"], ending: "email"), form(["flyToTheMoon"]), form([]), form(["readText", "videoMute"])] {
            with(f); let r = await PlanModel.said(ask); XCTAssertEqual(built(r), [.shrinkImage], "\(f)")
            if case .plan(let p) = r { XCTAssertEqual(p.chain.steps[0].settings["mb"], "1"); XCTAssertNil(p.chain.finish) }
        }
    }
    func testAModelThatDoesTheOppositeIsCaught() async {
        with(form(["pdfLock"], start: "pdf")); let r = await PlanModel.said("take the password off my pdf"); XCTAssertFalse(built(r).contains(.pdfLock))
        with(form(["videoMute"], start: "video")); let q = await PlanModel.said("put the sound back into my video"); XCTAssertFalse(built(q).contains(.videoMute))
        with(form(["watermark=Buy now"])); let w = await PlanModel.said("add a watermark to my photo"); if case .plan(let p) = w { XCTAssertEqual(p.chain.steps.first?.settings["text"] ?? "", "", "words nobody said") }
    }
    func testASlowOrSilentModelLeavesTheRules() async {
        PlanModel.seconds = (0.5, 0.5); let ask = "mute my video and get it under 8 MB"; let late: [(PlanModel.Form?, Double)] = [(form(["videoAudio"], start: "video"), 5), (nil, 0)]
        for (f, wait) in late { with(f, wait: wait); let t = Date(), r = await PlanModel.said(ask); XCTAssertEqual(built(r), [.videoMute, .videoShrink]); XCTAssertLessThan(Date().timeIntervalSince(t), 3) }
        PlanModel.standIn = (nil, nil); let r = await PlanModel.said(ask); XCTAssertEqual(built(r), [.videoMute, .videoShrink])
    }
    /// Both pass and they differ: one question, and either answer is the plan it showed.
    func testTwoGoodAnswersAreAskedAbout() throws {
        let ask = "make my photo safe and small to send and share"
        let a = try XCTUnwrap(PlanModel.plan(ask, from: form(["shrinkImage"]))), b = try XCTUnwrap(PlanModel.plan(ask, from: form(["stripLocation"]))), c = PlanModel.choose(ask, .plan(a), b)
        XCTAssertFalse(PlanModel.same(a, b)); print("AUDIT| two answers: \(c); \(PlanKeep.faults(ask, a)); \(PlanKeep.faults(ask, b))")
        if PlanKeep.faults(ask, a).isEmpty, PlanKeep.faults(ask, b).isEmpty, a.not.count == b.not.count { guard case .between = c else { return XCTFail("\(c)") } }
    }
    /// Apple's bigger model is asked only when nothing else is sure, and is judged the same.
    func testTheCloudIsOnlyForTheHardest() async {
        final class Count: @unchecked Sendable { var n = 0 }
        let asked = Count()
        PlanModel.standIn = ({ _ in PlanModel.Form(steps: [.init(step: "videoMute"), .init(step: "videoShrink", value: "8 MB")]) }, { _ in asked.n += 1; return nil })
        _ = await PlanModel.said("mute my video and get it under 8 MB"); XCTAssertEqual(asked.n, 0)
        PlanModel.standIn = ({ _ in nil }, { _ in asked.n += 1; return PlanModel.Form(start: "pdf", steps: [.init(step: "pdfLock")]) })
        let w = await PlanModel.said("sort out my pdf"); XCTAssertEqual(asked.n, 1); XCTAssertFalse(built(w).contains(.pdfLock), "the cloud's answer is judged too")
    }

    // MARK: what may go to Apple's cloud

    /// The files in the app that may let words go to Private Cloud Compute, and what those words are. Anything read off a receipt, a scan, a photo, a PDF or a
    /// voice note is on none of these lines.
    func testNothingReadFromPapersOrPhotosMayLeaveThePhone() throws {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent(); try XCTSkipUnless(FileManager.default.fileExists(atPath: root.appendingPathComponent("HandyTools/AIEngine.swift").path), "the source isn't on this Mac")
        let typed: [String: Int] = ["TextStudioView.swift": 1, "ThinkingMind.swift": 1, "ComicStory.swift": 1, "MeetingNotesView.swift": 1]
        // Here the word means a photo that is still in the person's own iCloud and is fetched to the phone. None of these three asks a model with it.
        let photos: Set<String> = ["PhotoFinder.swift", "PhotoSweep.swift", "MemoryEngine.swift"]
        var allowed: [String: Int] = [:], doors: [String] = [], sends: [String] = []
        for dir in ["HandyTools", "Shared", "ShareExtension"] {
            for case let u as URL in FileManager.default.enumerator(at: root.appendingPathComponent(dir), includingPropertiesForKeys: nil) ?? .init() where u.pathExtension == "swift" {
                let t = try String(contentsOf: u, encoding: .utf8), n = u.lastPathComponent
                let c = t.components(separatedBy: "cloud: true").count - 1; if c > 0, n != "AIEngine.swift", !photos.contains(n) { allowed[n] = c }
                if t.contains("PrivateCloudComputeLanguageModel(") || t.contains("cloudSession(") { doors.append(n) }
                XCTAssertFalse(t.contains("cloud: Bool = true") && !photos.contains(n), "\(n): the cloud is on unless someone remembers to say no")
                if t.range(of: #"httpBody|uploadTask|\.upload\(|httpMethod ?="#, options: .regularExpression) != nil { sends.append(n) }
            }
        }
        XCTAssertEqual(allowed, typed); XCTAssertEqual(doors.sorted(), ["AIEngine.swift", "PlanModel.swift", "ThinkBrain.swift"]); XCTAssertEqual(sends, [], "nothing in the app uploads")
        // Text in a box that was read off a picture: the Think box and What Am I Agreeing To? keep it on the phone.
        let think = try String(contentsOf: root.appendingPathComponent("HandyTools/Tools/ThinkBoxView.swift"), encoding: .utf8), terms = try String(contentsOf: root.appendingPathComponent("HandyTools/Tools/TermsView.swift"), encoding: .utf8)
        XCTAssertTrue(think.contains("talk.phoneOnly = true; input")); XCTAssertTrue(terms.contains("cloud: fromPaper.isEmpty"))
    }
    func testTurnedOffInSettingsMeansOff() {
        let was = AIEngine.userAllowsCloud; defer { AIEngine.userAllowsCloud = was }
        AIEngine.userAllowsCloud = false; if #available(iOS 26.0, *) { XCTAssertNil(AIEngine.cloudSession(instructions: "x")) }
        XCTAssertTrue(AIEngine.cloudOn, "test builds compile the code that ships")
    }
}
