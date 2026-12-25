import XCTest
@testable import HandyTools

/// How well "Describe it" understands people, measured over many real-world requests in everyday words — long, short,
/// rambling, misspelt, the way speech-to-text writes them (4 Dec, Manan: "tens of thousands of things… we can't fix each
/// one"). Each case names the steps the tool must contain (in any order, others allowed) and how it must end. This runs
/// the rules every phone has (no AI needed), prints every miss, and fails if understanding drops below the bar, so a
/// change can only make it better. Add a line here for every request someone sends that it got wrong.
final class PlannerCorpusTests: XCTestCase {
    struct Case { let ask: String; let needs: [Block]; var ends: ChainFinish.Kind? = nil }

    static let cases: [Case] = [
        // Receipts and money
        Case(ask: "scan my receipts and put them in a spreadsheet", needs: [.expenseRow]),
        Case(ask: "I want each receipt as a row in excel and then email it to my accountant", needs: [.expenseRow], ends: .mail),
        Case(ask: "read this receipt and add it to my expenses", needs: [.expenseRow]),
        Case(ask: "keep a log of my business expenses from receipt photos", needs: [.expenseRow]),
        Case(ask: "pull the total and the store name off a receipt", needs: [.pullReceipt]),
        Case(ask: "remind me when i can return this item using the receipt", needs: [.returnBy]),
        Case(ask: "which one is the better deal in this photo of the shelf", needs: [.priceCompare]),
        // Photos
        Case(ask: "make this photo smaller than 2 mb", needs: [.shrinkImage]),
        Case(ask: "compress my pictures so i can email them", needs: [.shrinkImage], ends: .mail),
        Case(ask: "remove the location from my photos before i share them", needs: [.stripLocation]),
        Case(ask: "take the gps data out of this picture and send it on whatsapp", needs: [.stripLocation], ends: .message),
        Case(ask: "cut out the background of this photo", needs: [.cutout]),
        Case(ask: "remove background from product photo", needs: [.cutout]),
        Case(ask: "make my photo look better brighter and sharper", needs: [.enhance]),
        Case(ask: "convert heic to jpg", needs: [.convertImage]),
        Case(ask: "change this picture into a png", needs: [.convertImage]),
        Case(ask: "hide the faces and number plates in this photo", needs: [.hideSensitive]),
        Case(ask: "blur everyones faces", needs: [.hideSensitive]),
        Case(ask: "make a passport photo", needs: [.passportPhoto]),
        Case(ask: "put a watermark on my id saying for bank use only", needs: [.watermark]),
        Case(ask: "resize this photo to 600 by 600", needs: [.resizePhoto]),
        Case(ask: "turn this photo into a sticker", needs: [.sticker]),
        Case(ask: "put emojis over the faces", needs: [.emojiFaces]),
        Case(ask: "make a meme out of this", needs: [.meme]),
        Case(ask: "turn my photo into a pencil sketch", needs: [.artFilter]),
        Case(ask: "make it look like a comic", needs: [.artFilter]),
        Case(ask: "turn photos of my notes into a pdf", needs: [.photoPdf]),
        Case(ask: "scan these pages into one pdf and email it", needs: [.photoPdf], ends: .mail),
        Case(ask: "describe what is in this picture", needs: [.describe]),
        Case(ask: "what kind of plant is this", needs: [.identify]),
        Case(ask: "what dog breed is this", needs: [.identify]),
        Case(ask: "stamp approved on this document", needs: [.stamp]),
        // Text out of pictures
        Case(ask: "copy the text from this photo", needs: [.readText]),
        Case(ask: "get the words off this screenshot", needs: [.readText]),
        Case(ask: "read the text in this image and translate it to english", needs: [.readText, .translate]),
        Case(ask: "translate this menu into english", needs: [.translate]),
        Case(ask: "turn a business card into a contact", needs: [.businessCard]),
        Case(ask: "save the phone number and email from this card to my contacts", needs: [.businessCard]),
        Case(ask: "turn this poster into a calendar event", needs: [.calendarEvent]),
        Case(ask: "add the date on this flyer to my calendar", needs: [.calendarEvent]),
        Case(ask: "turn my whiteboard photo into a to do list", needs: [.actionItems]),
        Case(ask: "make a checklist from this handwritten list", needs: [.actionItems]),
        Case(ask: "make a spreadsheet from this table photo", needs: [.makeTable]),
        Case(ask: "find all the links and phone numbers in this text", needs: [.pullDetails]),
        Case(ask: "scan a qr code", needs: [.readCode]),
        Case(ask: "turn the wifi sign into a code people can scan", needs: [.wifiQr]),
        // Words
        Case(ask: "summarize this in three sentences", needs: [.summarize]),
        Case(ask: "give me the short version of this long email", needs: [.summarize]),
        Case(ask: "tidy up this pasted text", needs: [.cleanText]),
        Case(ask: "rewrite my message so it sounds more polite", needs: [.rewrite]),
        Case(ask: "make this text more professional", needs: [.rewrite]),
        Case(ask: "is this text message a scam", needs: [.scamCheck]),
        Case(ask: "check if this email is a phishing scam", needs: [.scamCheck]),
        Case(ask: "remove the tracking from this link", needs: [.cleanLinks]),
        Case(ask: "make a qr code for my website", needs: [.makeQr]),
        Case(ask: "read this text out loud", needs: [.readAloud]),
        Case(ask: "turn this article into an audio file i can listen to", needs: [.readAloud]),
        Case(ask: "translate this into spanish", needs: [.translate]),
        Case(ask: "save this web page as a pdf", needs: [.pageText]),
        Case(ask: "sum up this web page", needs: [.pageText, .summarize]),
        Case(ask: "turn my notes into a pdf", needs: [.textPdf]),
        Case(ask: "open a whatsapp chat with this number without saving it", needs: [.chatLink]),
        Case(ask: "share my contact as a qr code", needs: [.contactQr]),
        // Voice and audio
        Case(ask: "transcribe this voice memo", needs: [.speechText]),
        Case(ask: "write out what was said in this recording", needs: [.speechText]),
        Case(ask: "turn my meeting recording into a list of tasks", needs: [.speechText, .actionItems]),
        Case(ask: "summarise my lecture recording", needs: [.speechText, .summarize]),
        Case(ask: "turn my voice note into spanish speech", needs: [.speechText, .translate, .readAloud]),
        Case(ask: "make my voice sound like a chipmunk", needs: [.voiceChange]),
        Case(ask: "robot voice on this recording", needs: [.voiceChange]),
        // Video
        Case(ask: "make this video small enough to email", needs: [.videoShrink], ends: .mail),
        Case(ask: "shrink the video so it fits on whatsapp", needs: [.videoShrink]),
        Case(ask: "grab a still frame from this video", needs: [.videoStill]),
        Case(ask: "mute the sound on this video", needs: [.videoMute]),
        Case(ask: "take the audio out of this video as an mp3", needs: [.videoAudio]),
        Case(ask: "cut the first 30 seconds of this video", needs: [.videoTrim]),
        Case(ask: "turn this clip into a gif", needs: [.videoGif]),
        Case(ask: "rotate this video it's sideways", needs: [.videoRotate]),
        Case(ask: "make my video vertical for tiktok", needs: [.videoVertical]),
        Case(ask: "add captions to my video", needs: [.videoCaptions]),
        Case(ask: "slow this video down", needs: [.videoSpeed]),
        Case(ask: "speed up this clip 2x", needs: [.videoSpeed]),
        Case(ask: "make a boomerang from this video", needs: [.videoLoop]),
        Case(ask: "post this video to instagram reels", needs: [.postTo]),
        // PDFs
        Case(ask: "shrink this pdf under 5 mb", needs: [.pdfShrink]),
        Case(ask: "make this pdf small and email it", needs: [.pdfShrink], ends: .mail),
        Case(ask: "put a password on this pdf", needs: [.pdfLock]),
        Case(ask: "lock this document so only my accountant can open it", needs: [.pdfLock]),
        Case(ask: "keep only the first page of this pdf", needs: [.pdfPages]),
        Case(ask: "get the text out of this pdf", needs: [.pdfText]),
        Case(ask: "summarize this pdf", needs: [.pdfText, .summarize]),
        Case(ask: "translate this pdf to english", needs: [.pdfText, .translate]),
        // Long, rambling, speech-to-text style
        Case(ask: "so um basically i want something where i take a picture of a receipt and it just puts it in my expenses you know", needs: [.expenseRow]),
        Case(ask: "can you like make a thing that takes my screenshots and emails them to me every evening", needs: [], ends: .mail),
        Case(ask: "i need a tool that takes a photo of my id puts a watermark that says for rental only and makes it under one megabyte", needs: [.watermark, .shrinkImage]),
        Case(ask: "every morning read me a summary of this text", needs: [.summarize]),
        Case(ask: "build me a tool that reads a menu in french and tells me in english", needs: [.translate]),
        Case(ask: "take my long video make it shorter and smaller and send it on whats app", needs: [.videoShrink], ends: .message),
        Case(ask: "convert this photo of a document into a pdf and lock it with a password", needs: [.photoPdf]),
        Case(ask: "pic of a whiteboard into tasks and email them to my team", needs: [.actionItems], ends: .mail),
    ]

    func testDescribeItUnderstandsEverydayRequests() {
        var misses: [String] = []
        for c in Self.cases {
            guard let plan = ChainPlanner.guess(c.ask)?.chain else { misses.append("NOTHING  \(c.ask)"); continue }
            let have = Set(plan.steps.map(\.block))
            let lacking = c.needs.filter { !have.contains($0) }
            let endOK = c.ends.map { plan.finish?.kind == $0 } ?? true
            if !lacking.isEmpty || !endOK {
                misses.append("MISS  \(c.ask)  → got \(plan.steps.map(\.block.rawValue)) end \(plan.finish?.kind.rawValue ?? "none")"
                              + (lacking.isEmpty ? "" : "  lacking \(lacking.map(\.rawValue))") + (endOK ? "" : "  wanted end \(c.ends!.rawValue)"))
            }
        }
        let rate = Double(Self.cases.count - misses.count) / Double(Self.cases.count)
        print("PLANNER-CORPUS \(Int(rate * 100))% understood (\(Self.cases.count - misses.count)/\(Self.cases.count))")
        misses.forEach { print("PLANNER-CORPUS \($0)") }
        XCTAssertGreaterThanOrEqual(rate, 0.95, "Describe it understood only \(Int(rate * 100))% of everyday requests")
    }

    // MARK: 21 Dec: the bigger set (PlannerRequests), through everything the phone does without a language model

    /// What a person gets from the rules alone: the plan, completed the way `ChainPlanner.plan` completes it.
    static func answer(_ ask: String) -> (chain: Chain?, cannot: [String]) {
        guard let g = ChainPlanner.guess(ask) else { return (nil, []) }
        let done = PlanComplete.finish(g.chain, ask: ask)
        if PlanCheck.startConflict(ask, done.chain) { return (nil, done.cannot) }
        return (done.chain, done.cannot)
    }

    static func miss(_ c: PlannerRequests.Case) -> String? {
        let a = answer(c.ask)
        if c.cannot { return a.chain == nil || !a.cannot.isEmpty ? nil : "PRETENDED  \(c.ask)  -> \(a.chain!.steps.map(\.block.rawValue))" }
        guard let plan = a.chain else { return "NOTHING  \(c.ask)" }
        let have = Set(plan.steps.map(\.block))
        let lacking = c.needs.filter { group in !group.contains { have.contains($0) } }
        let endOK = c.ends.map { plan.finish?.kind == $0 } ?? true
        return lacking.isEmpty && endOK ? nil : "MISS  \(c.ask)  -> \(plan.steps.map(\.block.rawValue)) end \(plan.finish?.kind.rawValue ?? "none")"
    }

    /// The bars are what was last honestly reached, never lowered: raise them when the scores go up.
    static let workingBar = 0.95, heldOutBar = 0.95

    func testTheWorkingSet() {
        let all = PlannerRequests.working, misses = all.compactMap(Self.miss)
        let rate = Double(all.count - misses.count) / Double(all.count)
        print("PLANNER-WORKING \(all.count - misses.count)/\(all.count) = \(Int(rate * 100))%")
        misses.forEach { print("PLANNER-WORKING \($0)") }
        XCTAssertGreaterThanOrEqual(rate, Self.workingBar)
    }

    /// Only the score is printed: see PlannerRequests.
    func testTheHeldOutSet() {
        let all = PlannerRequests.heldOut, wrong = all.filter { Self.miss($0) != nil }.count
        let rate = Double(all.count - wrong) / Double(all.count)
        print("PLANNER-HELDOUT \(all.count - wrong)/\(all.count) = \(Int(rate * 100))%")
        XCTAssertGreaterThanOrEqual(rate, Self.heldOutBar)
    }
}
