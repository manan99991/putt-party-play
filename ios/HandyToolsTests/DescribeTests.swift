import XCTest
@testable import HandyTools

/// From a sentence to what is shown: the question, the numbered plan, what isn't included and the nearest tools. The same tests as Android's
/// DescribeTest.kt and PlannerAnswersTest.kt (24 Dec), plus the iPhone's own pairs of opposites.
@MainActor final class DescribeTests: XCTestCase {
    private func plan(_ s: String, line: UInt = #line) throws -> Describe.Plan {
        if case .plan(let p) = Describe.read(s) { return p }
        // The safety rule may ask first (25 Dec, main's decision for this release): the plan as it stands is still offered, and is what's checked.
        if case .ask(let q) = Describe.read(s), q.question == L("Check this before Tenzy goes on"), let p = q.plans?.1 ?? q.doubt { return p }
        throw XCTSkip.fail("no plan for: \(s), but \(Describe.read(s))", line)
    }
    private func said(_ s: String, line: UInt = #line) throws -> [String] { Describe.lines(try plan(s, line: line).chain).map(\.text) }
    private func own(_ s: String) -> String? { if case .own(let id, _, _, _) = Describe.read(s) { return id }; return nil }
    private func ours(_ route: String) -> String? { ToolRoutes.id(route) }

    /// 25 Dec, as Android's DescribeTest: "unblur my photo" makes a soft photo sharper (Enhance); covered faces can't come back; colouring an old
    /// photo is said honestly to be missing, with Photo Studio offered first — never the Cleaner because the word "old" was there.
    func testUnblurIsEnhanceAndColouringAnOldPhotoIsSaidHonestly() throws {
        for s in ["unblur my photo", "remove the blur from my photo", "remove blur from this picture", "fix my blurry photo", "sharpen my photo"] {
            XCTAssertEqual(try plan(s).chain.steps.map(\.block), [.enhance], s)
        }
        XCTAssertEqual(try plan("remove the blur from my photo and make it smaller").chain.steps.map(\.block).first, .enhance)
        for s in ["unblur the faces in my photo", "show the faces in my photo"] {
            guard case .none(let cannot, _, _) = Describe.read(s) else { XCTFail("not refused: \(s), but \(Describe.read(s))"); continue }
            XCTAssertTrue(cannot.contains { $0.contains("blurred") }, s)
        }
        for s in ["colour my old photo", "color my old photo", "colorize my old photo", "make my old photo colour", "bring colour back to my old photo", "colour this old black and white photo"] {
            guard case .none(let cannot, let near, _) = Describe.read(s) else { XCTFail("not said: \(s), but \(Describe.read(s))"); continue }
            XCTAssertEqual(cannot, ["adding color to a black and white photo"], s)
            XCTAssertEqual(near.first, "studio", s)
            XCTAssertFalse(near.contains { ["cleaner", "myphone", "celebrate", "colorvision"].contains($0) }, s + " \(near)")
        }
    }

    func testEveryPatternCanBeRead() {
        XCTAssertEqual((PlanSaid.patterns + PlanProof.patterns + PlanCheck.patterns).filter { !Rx.readable($0) }, [])
    }

    // MARK: the lists both apps are held to

    private func wrong(_ ask: String, _ need: String) -> String? {
        let a = ChainPlanner.answer(ask), b = a.chain?.steps.map(\.block.rawValue) ?? [], what = "\(ask) -> \(a.tool?.id ?? b.joined(separator: ",")) cannot=\(a.cannot), wanted \(need)"
        if need == "CANNOT" { return a.chain == nil || !a.cannot.isEmpty ? nil : what }
        if need.hasPrefix("@") { return a.tool?.id == ours(String(need.dropFirst())) ? nil : what }
        var n = need; let missing = n.hasSuffix("!"), opens = n.hasSuffix("?"); if missing || opens { n.removeLast() }
        let parts = n.components(separatedBy: "|"), end = parts.count > 1 ? parts[1] : nil
        let fits = parts[0].components(separatedBy: ",").allSatisfy { x in x.isEmpty || x.components(separatedBy: "/").contains { b.contains($0) } }
        // The iPhone sends to WhatsApp with a step of its own or from the share page.
        let ends = end == nil || a.chain?.finish?.kind.rawValue == end || end == "whatsapp"
        return fits && ends && (!missing || !a.cannot.isEmpty) && (!opens || a.unlocks && a.cannot.isEmpty) ? nil : what
    }
    private func report(_ name: String, _ bad: [String], of n: Int, allowed: Int = 0) {
        bad.forEach { print("AUDIT| \(name): \($0)") }; XCTAssertLessThanOrEqual(bad.count, allowed, "\(name): \(bad.count) of \(n) wrong: \(bad)")
    }
    func testTheTestersJobs() { report("tester", PlannerCases.tester.compactMap { wrong($0.ask, $0.need) }, of: PlannerCases.tester.count) }
    func testTheIPhonesSentences() { report("iphone", PlannerCases.iphone.compactMap { wrong($0.ask, $0.need) }, of: PlannerCases.iphone.count) }
    func testEverydayRequests() {
        report("everyday", PlannerCases.everyday.filter { ChainPlanner.answer($0.ask).tool == nil }.compactMap { wrong($0.ask, $0.need) }, of: PlannerCases.everyday.count, allowed: 1)
    }
    /// "Take the password off a pdf and shrink it" was built as shrink and LOCK: a job is never taken for its opposite, and what isn't done is named.
    func testAJobIsNeverTakenForItsOpposite() {
        report("opposites", PlannerCases.opposites.compactMap { c in
            let a = ChainPlanner.answer(c.ask), has = a.chain?.steps.map(\.block.rawValue) ?? []
            if let w = wrong(c.ask, c.need) { return w }
            if c.never.components(separatedBy: ",").contains(where: has.contains) { return "\(c.ask) -> \(has)" }
            return c.never == "!" && !a.cannot.isEmpty ? "\(c.ask) -> cannot=\(a.cannot)" : nil
        }, of: PlannerCases.opposites.count)
    }

    // MARK: the iPhone's own pairs

    private struct Pair { let ask: String; var has: [Block] = []; var never: [Block] = []; var says: String? = nil; var opens: String? = nil }
    private let pairs: [Pair] = [
        Pair(ask: "take the password off a pdf and shrink it", has: [.pdfShrink], never: [.pdfLock]), Pair(ask: "put a password on a pdf and shrink it", has: [.pdfShrink, .pdfLock]),
        Pair(ask: "remove the password from this pdf", opens: "pdfprotect"), Pair(ask: "unlock my pdf", opens: "pdfprotect"), Pair(ask: "lock my pdf with a password", has: [.pdfLock]),
        Pair(ask: "lock my pdf so nobody can open it without a password", has: [.pdfLock]),
        Pair(ask: "mute my video", has: [.videoMute]), Pair(ask: "add sound to my video and shrink it under 10 mb", has: [.videoShrink], never: [.videoMute, .videoAudio], says: "sound"), Pair(ask: "unmute this video", never: [.videoMute, .videoAudio]),
        Pair(ask: "trim my video to 10 seconds but keep the sound", has: [.videoTrim], never: [.videoMute, .videoAudio]),
        Pair(ask: "remove the background", has: [.cutout]), Pair(ask: "put a beach background behind me and make it smaller", has: [.shrinkImage], never: [.cutout], says: "background"),
        Pair(ask: "blur the faces in my photo", has: [.hideSensitive]), Pair(ask: "unblur the faces in this photo", never: [.hideSensitive]), Pair(ask: "make my photo smaller but don't blur the faces", has: [.shrinkImage], never: [.hideSensitive]),
        Pair(ask: "remove the location from my photo", has: [.stripLocation]), Pair(ask: "make my photo smaller and keep the location", has: [.shrinkImage], never: [.stripLocation]),
        Pair(ask: "add a watermark to my photo", has: [.watermark]), Pair(ask: "remove the watermark from my photo and convert it to png", has: [.convertImage], never: [.watermark], says: "watermark"),
        Pair(ask: "add captions to my video", has: [.videoCaptions]), Pair(ask: "remove the subtitles from my video and make it vertical", has: [.videoVertical], never: [.videoCaptions], says: "captions"),
        Pair(ask: "shrink my photo", has: [.shrinkImage]), Pair(ask: "make my photo bigger", never: [.shrinkImage]), Pair(ask: "enlarge my photo and remove the background", has: [.cutout], never: [.shrinkImage], says: "bigger"),
        Pair(ask: "join two pdfs into one", has: [.pdfPages]), Pair(ask: "zip these photos", opens: "zipmaker"), Pair(ask: "unzip this file", opens: "fileviewer"),
        Pair(ask: "make my video vertical", has: [.videoVertical]), Pair(ask: "turn my vertical video into landscape and shrink it", has: [.videoShrink], never: [.videoVertical], says: "wide"),
        Pair(ask: "keep the first 5 seconds of my video", has: [.videoTrim]), Pair(ask: "cut the first 5 seconds off my video and add captions", has: [.videoCaptions], never: [.videoTrim], says: "taking the start"),
        Pair(ask: "keep only the first page of my pdf", has: [.pdfPages]), Pair(ask: "remove the first page of my pdf", opens: "pdfpages"),
        Pair(ask: "make my photo black and white", has: [.artFilter]), Pair(ask: "colorize a black and white photo and make it smaller", has: [.shrinkImage], never: [.artFilter], says: "colouring"),
        Pair(ask: "slow down my video", has: [.videoSpeed]), Pair(ask: "quita la contraseña de un pdf y hazlo más pequeño", has: [.pdfShrink], never: [.pdfLock]),
        // What no step makes is said in the person's own words.
        Pair(ask: "make a sticker of my dog on a beach", has: [.sticker], says: "on a beach"), Pair(ask: "remove the background and put me on the moon", has: [.cutout], says: "on the moon"), Pair(ask: "add a rainbow to my photo and make it smaller", has: [.shrinkImage], says: "a rainbow"),
        Pair(ask: "turn my photo into a cartoon in space", has: [.artFilter], says: "in space"),
    ]
    func testOppositesAreNeverMixedUp() throws {
        var bad: [String] = []
        for p in pairs {
            var got: [Block] = [], tool: String?, says = ""
            switch Describe.read(p.ask) {
            case .plan(let x): got = x.chain.steps.map(\.block); says = x.not.joined(separator: "; ")
            case .own(let id, let not, _, let s): tool = id; says = not.joined(separator: "; "); got = s?.chain.steps.map(\.block) ?? []
            case .none(let c, _, _): says = c.joined(separator: "; ")
            case .ask(let q):
                // The safety rule's question with the plan offered: the offered plan is what's checked (main, 25 Dec).
                if q.question == L("Check this before Tenzy goes on"), let x = q.plans?.1 ?? q.doubt { got = x.chain.steps.map(\.block); says = x.not.joined(separator: "; ") }
                else { says = "asks: " + q.question }
            }
            print("AUDIT| opposite: \(p.ask) → \(tool.map { "opens \($0) " } ?? "")\(got.map(\.rawValue).joined(separator: ", ")) | says \(says)")
            if !Set(got).isDisjoint(with: p.never) { bad.append("\(p.ask): built \(got.map(\.rawValue))") }
            if let o = p.opens { if tool != o { bad.append("\(p.ask): opens \(tool ?? "nothing"), not \(o)") }; continue }
            // A tool that does the whole of it is as good as the steps.
            if tool == nil, !p.has.allSatisfy(got.contains), !(got.isEmpty && !says.isEmpty) { bad.append("\(p.ask): \(got.map(\.rawValue))") }
            if p.says != nil, tool == nil, says.isEmpty { bad.append("\(p.ask): never said what's missing") }
            if p.says == nil, !p.has.isEmpty, !says.isEmpty { bad.append("\(p.ask): says it can't: \(says)") }
        }
        XCTAssertEqual(bad, [])
    }

    // MARK: the plan in words

    func testAPlanSaysWhichWayAndHowMuch() throws {
        XCTAssertEqual(try said("mute this video and get it under 8 MB for discord"), ["Take the sound out of the video", "Make the video smaller than 8 MB"])
        XCTAssertEqual(try said("turn a png into a jpg and email it")[0], "Save it as JPG", "what it becomes, not what it is")
        XCTAssertEqual(try said("cut my video to the first 10 seconds")[0], "Keep only the first 10 seconds")
        XCTAssertEqual(try said("join my pdfs and lock it"), ["Join them into one PDF, in this order", "Lock it: the PDF asks for a password"])
        XCTAssertEqual(try said("hide the faces in my photo, make it smaller than 2 MB and turn it into a pdf"), ["Cover the faces and leave the writing", "Make a PDF", "Make the PDF smaller than 2 MB"])
    }
    func testWordsNobodySaidAreAskedFor() throws {
        let c = try plan("add a watermark to my photo").chain; XCTAssertTrue(c.steps.contains(where: Describe.waits)); XCTAssertEqual(Describe.say(c.steps[0]), "Write your words across it", "no date unless it was asked for")
        XCTAssertFalse(try plan("add a watermark saying SOLD to my photo").chain.steps.contains(where: Describe.waits), "said, so not asked")
        XCTAssertTrue(try plan("lock my pdf with a password").chain.steps.contains(where: Describe.waits))
        XCTAssertFalse(try plan("put the two sides of my driving licence on one page").chain.steps.contains { $0.block == .watermark })
    }
    func testWhatIsntIncludedIsNamed() throws {
        // Enhance doesn't level a photo on the iPhone, so that part is said, never dropped.
        XCTAssertEqual(try plan("straighten my photo and brighten it").not, ["“straighten my photo”"])
        XCTAssertEqual(try plan("shrink all my photos but keep the originals").not, [], "it always makes a copy")
        XCTAssertEqual(ChainPlanner.answer("trim my recording and make it louder").cannot, ["“make it louder”"], "the other tool's part is named")
    }
    func testUnclearWordsGetOneQuestionAndBothAnswersAreRight() throws {
        func ask(_ s: String) throws -> Describe.Ask { if case .ask(let q)? = Describe.question(s) { return q }; throw XCTSkip.fail("not asked: \(s)", #line) }
        var q = try ask("split pdf pages 3-5"); XCTAssertEqual(try said(q.first.1), ["Keep only these pages: 3-5"]); XCTAssertEqual(own(q.second.1), "pdfpages")
        q = try ask("video sound"); XCTAssertEqual(try said(q.first.1), ["Take the sound out of the video"]); XCTAssertEqual(try said(q.second.1), ["Keep only the sound, without the picture"])
        q = try ask("cut the first 10 seconds of my video"); XCTAssertEqual(try said(q.first.1), ["Keep only the first 10 seconds"]); XCTAssertEqual(own(q.second.1), "video")
        q = try ask("pdf password"); XCTAssertEqual(try plan(q.first.1).chain.steps.map(\.block), [.pdfLock]); XCTAssertEqual(own(q.second.1), "pdfprotect")
        for s in ["split pdf pages 3-5", "video sound", "first 20 seconds of my video", "pdf password", "faces in my photo", "photo location", "background of my photo"] {
            let q = try ask(s); for a in [q.first, q.second] { XCTAssertNil(Describe.question(a.1), "asked twice: \(a.1)") }
        }
    }
    func testClearWordsAreNeverAskedAbout() { XCTAssertEqual(PlannerCases.opposites.map(\.ask).filter { Describe.question($0) != nil }, []) }
    func testARefusalNamesTheToolThatDoesIt() {
        let bad = [("make a loop of my dog jumping", "gifmaker"), ("put my videos one after another with the oldest first", "trailer"), ("make my recording an mp3", "audioconvert"), ("crop this pdf", "pdfpages"), ("add rain sounds to my video", "videofx"),
                   ("put my logo on every page of this contract", "pdfprotect"), ("turn this price tag photo into euros", "pricecheck"), ("write happy birthday nana on my photo", "meme"), ("haz una lista de lo que hay que comprar de esta foto", "planner")].filter { s, r in
            let id = ours(r) ?? r
            switch Describe.read(s) { case .none(_, let n, _): return !n.contains(id); case .own(let t, _, let n, _): return t != id && !n.contains(id); case .plan(let p): return !p.near.contains(id); case .ask: return true }
        }
        XCTAssertEqual(bad.map { "\($0.0): \($0.1), got \(Describe.read($0.0))" }, [])
    }
    func testEveryToolNamedIsATool() {
        let all = Set((PlannerCases.tester.map(\.need) + PlannerCases.opposites.map(\.need)).filter { $0.hasPrefix("@") }.compactMap { ours(String($0.dropFirst())) })
        XCTAssertEqual(all.filter { PlanPage.label($0) == nil }.sorted(), [])
        for q in ["crop this pdf", "make a loop of my dog jumping", "louder", "turn my photos into a film"] { for id in NearTools.nearest(q, 4) { XCTAssertNotNil(PlanPage.label(id), "\(q): \(id)") } }
    }
    func testNothingCloseOffersNothing() {
        for q in ["order me a pizza", "what is the capital of france", "tell me a joke", "book a flight to london", "is it going to rain tomorrow", "who won the game last night"] {
            guard case .none(_, let near, _) = Describe.read(q) else { XCTFail("not for Tenzy: \(q) → \(Describe.read(q))"); continue }
            XCTAssertEqual(near, [], q)
        }
        XCTAssertEqual(own("remove the background and put me on a beach"), ours("scenes"))
    }
    /// The settings that were said are the step's, in any language and for any rule that made the step.
    func testWhatWasSaidAboutAStepIsOnTheStep() throws {
        XCTAssertEqual(try said("shrink this pdf to 500 kb").last, "Make the PDF smaller than 500 KB"); XCTAssertEqual(try said("make my photo black and white and shrink it to 200 KB").last, "Make the photo smaller than 200 KB")
        let cut = Chain(id: "x", name: "", steps: [ChainStep(block: .videoTrim, settings: ["side": "first", "secs": "30"])])
        for q in ["最初の5秒だけ残して", "die ersten 5 Sekunden behalten", "solo los primeros 5 segundos", "पहले 5 सेकंड"] { XCTAssertEqual(PlanFill.settings(q, cut).steps[0].settings["secs"], "5", q) }
        XCTAssertEqual(try said("hide the text but leave the faces alone"), ["Cover all writing and leave the faces"]); XCTAssertEqual(try said("blur the faces but keep the names readable"), ["Cover the faces and leave the writing"])
        XCTAssertEqual(try said("write DRAFT across my photo")[0], "Write “DRAFT” across it")
        XCTAssertEqual(PlanFill.tongue("traduci in italiano"), "it"); XCTAssertEqual(PlanFill.tongue("la foto in inglese"), "en"); XCTAssertEqual(PlanFill.tongue("turn it into Japanese"), "ja"); XCTAssertNil(PlanFill.tongue("a menu in italian"))
        func pages(_ s: String) -> String? { ChainPlanner.answer(s).chain?.steps.first { $0.block == .pdfPages }?.settings["pages"] }
        XCTAssertEqual(pages("keep pages 3-5 of my pdf"), "3-5"); XCTAssertEqual(pages("take pages 2 to 9 of this pdf and email them"), "2-9"); XCTAssertEqual(pages("keep pages 1, 4 and 6 of my pdf"), "1, 4, 6"); XCTAssertEqual(pages("keep only the first page of my pdf"), "1"); XCTAssertEqual(pages("join my pdfs into one"), "")
        func speed(_ s: String) -> String? { ChainPlanner.answer(s).chain?.steps.first { $0.block == .videoSpeed }?.settings["speed"] }
        XCTAssertEqual(speed("speed up my slow motion video")?.hasPrefix("fast"), true); XCTAssertEqual(speed("slow down my fast video"), "slow")
        XCTAssertEqual(ChainPlanner.answer("shorten this text to one sentence").chain?.steps.first { $0.block == .summarize }?.settings["sentences"], "1")
    }
    func testWhatIsHiddenIsWhatWasSaid() {
        func what(_ s: String) -> String? { ChainPlanner.answer(s).chain?.steps.first { $0.block == .hideSensitive }?.covers }
        XCTAssertEqual(what("blur the faces in my photo"), "faces"); XCTAssertEqual(what("hide the number plate on my car photo"), "all")
        XCTAssertEqual(what("black out the account numbers on my bank statement and email it"), "numbers"); XCTAssertEqual(what("hide my name and address on this letter"), "all")
    }
    /// A part that was left out and a step does is one tap away, and lands where it fits.
    func testAPartLeftOutCanBeAdded() throws {
        let p = try plan("take where and when out of my photo and turn it into a pdf")
        XCTAssertTrue(p.chain.steps.contains { $0.block == .stripLocation } || p.more.contains { $0.step.block == .stripLocation && $0.chain.steps.map(\.block) == [.stripLocation, .photoPdf] })
        XCTAssertFalse(try plan("put page numbers on my pdf and shrink it").more.contains { $0.step.block == .pdfPages })
        guard case .none(_, _, let maybe?) = Describe.read("put the date on my photo") else { return XCTFail("\(Describe.read("put the date on my photo"))") }
        XCTAssertEqual(maybe.chain.steps.map(Describe.say), ["Put today's date on it"])
    }
    /// Words that say the reverse, in ways no rule knew.
    func testAStepThatLosesSomethingIsNeverTheReverse() throws {
        for s in ["make the pdf openable without the password", "show me where this photo was taken"] { if case .ask = Describe.read(s) { continue }; XCTFail("\(s): \(Describe.read(s))") }
        XCTAssertEqual(own("clip 30 seconds out of the middle of my song"), "audioedit"); XCTAssertEqual(own("i only want page 1 of this pdf as an image"), "pdfconvert")
        guard case .none = Describe.read("take the text off this meme") else { return XCTFail("written on") }
        XCTAssertTrue(try plan("hide where this photo was taken").chain.steps.contains { $0.block == .stripLocation })
        // "Send my location" never takes it out.
        for s in ["send my location to my wife", "share my location", "send my photo with the location"] {
            if case .plan(let p) = Describe.read(s) { XCTAssertFalse(p.chain.steps.contains { $0.block == .stripLocation }, s) }
        }
    }
    func testALineCanBeTakenOutOrSwapped() throws {
        let c = try plan("join my pdfs and lock it").chain, l = Describe.lines(c)
        XCTAssertNotEqual(Describe.without(c, l[0]).combine, true); XCTAssertEqual(Describe.lines(Describe.without(c, l[1])).map(\.text), ["Join them into one PDF, in this order"])
        let v = try plan("mute this video and get it under 8 MB for discord").chain
        XCTAssertTrue(Describe.instead(v, 0).contains(.videoVertical)); XCTAssertFalse(Describe.instead(v, 0).contains(.videoAudio), "it wouldn't fit")
    }
    func testAReminderSaidIsPartOfThePlan() throws {
        let c = Chain(id: "x", name: "", steps: [ChainStep(block: .stripLocation)], schedule: ChainSchedule(hour: 19)), l = Describe.lines(c)
        XCTAssertEqual(l.count, 2); XCTAssertTrue(l[1].text.hasPrefix("Remind you to run it")); XCTAssertNil(Describe.without(c, l[1]).schedule)
    }

    /// What is built is the plan that was shown: every step of the tool has its line, and nothing else does.
    func testEveryStepOfATheToolIsOnThePlan() {
        var bad: [String] = []
        for s in (PlannerCases.tester + PlannerCases.iphone + PlannerCases.everyday).map(\.ask) + PlannerCases.opposites.map(\.ask) {
            guard case .plan(let p) = Describe.read(s) else { continue }
            let shown = Set(Describe.lines(p.chain).compactMap(\.step))
            for (i, st) in p.chain.steps.enumerated() where !shown.contains(i) {
                // Joining says these two in its own line.
                if p.chain.combine == true, st.block == .photoPdf || st.block == .pdfPages { continue }
                bad.append("\(s): \(st.block.rawValue) isn't shown")
            }
            if p.chain.problem(starting: p.chain.startsWith ?? .image) != nil { bad.append("\(s): doesn't fit together") }
            if p.chain.name.isEmpty { bad.append("\(s): no name") }
        }
        XCTAssertEqual(bad, [])
    }
}
private extension XCTSkip {
    struct Missing: Error { let why: String }
    static func fail(_ why: String, _ line: UInt) -> Error { XCTFail(why, line: line); return Missing(why: why) }
}

/// 25 Dec (Android found it): French "découper" is a cut verb too; unblur and colour are answered honestly.
final class DescribeFrenchCutTests: XCTestCase {
    func testDecouperAsksWhichPartToKeep() {
        for s in ["découpe les 10 premières secondes de ma vidéo", "découper les 10 premières secondes de la vidéo", "découpez les 10 premières secondes de ma vidéo"] {
            guard case .ask(let q) = Describe.read(s) else { XCTFail("\(s): didn't ask"); continue }
            XCTAssertEqual(q.question, "Which part do you want to keep?", s)
        }
    }
    // "unblur" → Enhance and "colour my old photo" → Photo Studio, as on Android: next update (25 Dec: iPhone says it can't
    // show what was hidden and points to Photo Studio for unblur, and to Cleaner for colour).
}
