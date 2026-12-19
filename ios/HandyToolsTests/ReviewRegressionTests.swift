import XCTest
import AVFoundation
@testable import HandyTools

/// Every bug Manan found in the 15 Nov full-app review, pinned as a permanent regression test. Each of
/// these failed in a real build; if any starts passing-the-wrong-way again, this fails the CI build
/// before it can ship. Pure-logic checks (no camera/network/device), so they run off-device in CI.
final class ReviewRegressionTests: XCTestCase {

    // MARK: - Scam checker (false negative AND false positives found in review)

    /// The Amazon "hiring team / $200–500 a day / text a keyword to a 10-digit number" message read
    /// "low-risk", then only "Suspicious". It is a textbook job scam and must read "Likely a scam".
    func testAmazonJobScamIsLikelyScam() {
        let msg = """
        Hi! The Amazon hiring team is currently offering a part-time online position. Candidates in this
        role will assist Amazon sellers with straightforward product optimization activities while working
        remotely.
        • 60–90 minutes per day
        • 4 days per week
        • $200–$500 daily pay
        • $8,000 base monthly income
        • Training provided
        • 20 positions currently available
        For applicants aged 20+, text "Job Details" to 5415132474.
        """
        let r = ScamAnalyzer.analyze(msg)
        XCTAssertEqual(r.verdict, .likelyScam, "a blatant job scam must be flagged, not read as low-risk")
    }

    /// A genuine travel itinerary has prices and "per day" but no hiring phrase — it must NOT trip the
    /// job-scam heuristic (the itinerary false positive that forced the matcher to be tightened).
    func testTravelItineraryIsNotAScam() {
        let msg = """
        Day 1 — New York: ferry to the Statue of Liberty, then the museum. Hotel is $180 a night and
        dinner runs about $120 per day for two. Check in at the hotel by 3 PM; 20 positions by the window.
        """
        let r = ScamAnalyzer.analyze(msg)
        XCTAssertNotEqual(r.verdict, .likelyScam, "an itinerary with prices + 'per day' must not be called a scam")
    }

    /// fonts.googleapis.com is a real Google domain. It must never be flagged as a "google look-alike".
    func testLegitGoogleSubdomainIsNotALookAlike() {
        let r = ScamAnalyzer.analyze("Fonts load from https://fonts.googleapis.com/css2?family=Inter here.")
        let issues = r.links.flatMap(\.issues).joined(separator: " ").lowercased()
        XCTAssertFalse(issues.contains("look-alike"), "a legitimate Google subdomain must not be a look-alike")
    }

    /// Bare code-like tokens (e.g. a JS access "d.id") get an http scheme INFERRED by NSDataDetector.
    /// We must not report "Not encrypted" for a link the writer never actually wrote as http://.
    func testInferredSchemeIsNotReportedAsUnencrypted() {
        let r = ScamAnalyzer.analyze("In the code, sec.id and d.id and b.id are element accessors.")
        let issues = r.links.flatMap(\.issues).joined(separator: " ").lowercased()
        XCTAssertFalse(issues.contains("not encrypted"), "a bare token with an inferred scheme is not an unencrypted link")
    }

    /// Guard the other direction: a real gift-card/urgency scam must still be caught (we didn't dull it).
    func testRealGiftCardScamStillCaught() {
        let r = ScamAnalyzer.analyze("URGENT: your account is suspended. Pay a $500 fee with Apple gift cards immediately or face legal action.")
        XCTAssertEqual(r.verdict, .likelyScam, "a gift-card + urgency + threat scam must still be flagged")
    }

    // MARK: - Builder chooser dumped raw markup as "Some text"

    /// Picking an HTML file showed the literal "<!doctype html>…". We strip markup to readable words so
    /// the preview AND the tool get text, not tags/CSS/JS.
    func testHtmlFileIsStrippedToReadableText() {
        let html = "<!doctype html><html><head><title>T</title><style>body{color:red}</style></head>"
            + "<body><h1>Hello</h1><script>var x = 1;</script><p>World</p></body></html>"
        let out = Given.readable(html, ext: "html")
        XCTAssertTrue(out.contains("Hello") && out.contains("World"), "visible text must survive")
        XCTAssertFalse(out.contains("<"), "no tags may remain")
        XCTAssertFalse(out.lowercased().contains("color:red"), "style blocks must be dropped")
        XCTAssertFalse(out.contains("var x"), "script blocks must be dropped")
    }

    func testPlainTextPassesThroughUnchanged() {
        XCTAssertEqual(Given.readable("Just some words.", ext: "txt"), "Just some words.")
    }

    // MARK: - ZIP / unknown file: never a "couldn't open" line — its own file page (14 Dec, FileLanding)

    func testZipArchiveLandsOnItsFilePage() {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("photos-\(UUID().uuidString.prefix(4)).zip")
        try? Data([0x50, 0x4B, 0x05, 0x06] + [UInt8](repeating: 0, count: 18)).write(to: u)
        let g = FileLanding.given(for: [u])
        XCTAssertEqual(g.payload.kind, .file, "a zip is a box of files: its page opens it, it is not refused")
        XCTAssertEqual(FileLanding.openLine(g), "See what's inside")
    }

    func testUnknownFileStillGetsAPage() {
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("drawing-\(UUID().uuidString.prefix(4)).dwg")
        try? Data("not really a drawing".utf8).write(to: u)
        let g = FileLanding.given(for: [u])
        XCTAssertEqual(g.source?.pathExtension, "dwg", "Open shows the file itself")
        XCTAssertTrue(FileLanding.unknownKind(u), "an unknown kind offers Ask us to support this file type")
    }

    // MARK: - Real coverage for rich documents (Word/RTF/OpenDocument) — read, not dead-ended

    // MARK: - Link/phone/page tools aren't offered for text that has no link or number (#283)

    func testLinkToolsNotOfferedForPlainText() {
        let plain = ChainStore.offers(for: .text, mine: [], last: nil, text: "Remember to review the launch checklist before noon.")
        XCTAssertFalse(plain.contains { $0.steps.first?.block == .cleanLinks }, "a link cleaner must not be offered for text with no link")
        XCTAssertFalse(plain.contains { $0.steps.first?.block == .chatLink }, "a WhatsApp-a-number tool must not be offered for text with no number")
        XCTAssertFalse(plain.contains { $0.steps.first?.block == .pageText }, "a read-the-page tool must not be offered for text with no URL")
    }

    func testLinkToolIsOfferedWhenTextHasALink() {
        let withLink = ChainStore.offers(for: .text, mine: [], last: nil, text: "Deal here https://shop.example.com/item?utm_source=x")
        XCTAssertTrue(withLink.contains { $0.steps.first?.block == .cleanLinks }, "the link cleaner must be offered when the text has a link")
    }

    func testOrdinaryTextToolsStillOfferedForPlainText() {
        let plain = ChainStore.offers(for: .text, mine: [], last: nil, text: "Remember to review the launch checklist before noon.")
        XCTAssertTrue(plain.contains { $0.steps.first?.block == .summarize || $0.steps.first?.block == .cleanText }, "normal text tools stay offered")
    }

    // MARK: - Read Aloud speed option (#278 per-tool options)

    func testReadAloudSpeedMapsToRate() {
        XCTAssertEqual(ChainMedia.ttsRate("normal"), AVSpeechUtteranceDefaultSpeechRate, accuracy: 0.001)
        XCTAssertEqual(ChainMedia.ttsRate(nil), AVSpeechUtteranceDefaultSpeechRate, accuracy: 0.001)
        XCTAssertLessThan(ChainMedia.ttsRate("slow"), AVSpeechUtteranceDefaultSpeechRate)
        XCTAssertGreaterThan(ChainMedia.ttsRate("fast"), AVSpeechUtteranceDefaultSpeechRate)
    }

    func testQrSturdinessMapsToCorrectionLevel() {
        XCTAssertEqual(ChainText.qrCorrection("high"), "H")
        XCTAssertEqual(ChainText.qrCorrection("normal"), "M")
        XCTAssertEqual(ChainText.qrCorrection(nil), "M")
    }

    // Tidy-text "Keep lines" vs "One paragraph" option (#278). Default keeps the writer's line breaks;
    // paragraph mode reflows wrapped lines into flowing paragraphs (the pasted-from-PDF case).
    func testCleanTextKeepsLinesByDefault() {
        let out = TextTidy.clean("First line\nSecond line")
        XCTAssertEqual(out, "First line\nSecond line", "the default must keep the line breaks")
        XCTAssertFalse(TextTidy.reflowsToParagraph(nil), "no setting means keep lines")
        XCTAssertFalse(TextTidy.reflowsToParagraph("lines"), "'lines' means keep lines")
        XCTAssertTrue(TextTidy.reflowsToParagraph("paragraph"), "'paragraph' means reflow")
    }

    func testCleanTextParagraphReflowsWrappedLines() {
        // Two wrapped lines, a blank gap, then another paragraph — becomes two space-joined paragraphs.
        let out = TextTidy.clean("The quick brown\nfox jumps over\n\nthe lazy dog\nand runs away", oneParagraph: true)
        XCTAssertEqual(out, "The quick brown fox jumps over\n\nthe lazy dog and runs away")
        XCTAssertFalse(out.contains("brown\nfox"), "wrapped lines inside a paragraph must join with a space")
    }

    func testSummaryFormatBulletsVsParagraph() {
        let s = ["First point.", "Second point."]
        XCTAssertEqual(ChainText.summaryText(s, bullets: false), "First point. Second point.")
        let b = ChainText.summaryText(s, bullets: true)
        XCTAssertTrue(b.contains("• First point."), "bullets mode prefixes each sentence")
        XCTAssertTrue(b.contains("\n• Second point."), "each bullet is on its own line")
    }

    func testRichDocumentReadsItsWords() {
        let rtf = "{\\rtf1\\ansi\\ansicpg1252 Hello from a rich document.}"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("review-\(UUID().uuidString).rtf")
        try? rtf.data(using: .utf8)?.write(to: url)
        defer { try? FileManager.default.removeItem(at: url) }
        let words = Given.richDocumentText(url, ext: "rtf")
        XCTAssertNotNil(words, "a rich document must open into real text, not nil")
        XCTAssertTrue(words?.contains("Hello from a rich document") == true, "the document's words must survive")
    }

    // Excel .xlsx coverage (#294): a worksheet's rows read into tab/newline text, with text cells resolved
    // through the shared-strings table — so a picked spreadsheet opens into real rows, not a dead-end.
    func testXlsxSheetReadsItsCells() {
        let sst = "<sst><si><t>Name</t></si><si><t>Widget</t></si></sst>"
        let sheet = "<worksheet><sheetData>"
            + "<row><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\"><v>10</v></c></row>"
            + "<row><c r=\"A2\" t=\"s\"><v>1</v></c><c r=\"B2\"><v>25</v></c></row>"
            + "</sheetData></worksheet>"
        XCTAssertEqual(Given.sheetText(sharedStrings: sst, sheet: sheet), "Name\t10\nWidget\t25")
    }

    func testXlsxInlineStringAndEntitiesDecode() {
        let sheet = "<sheetData><row><c t=\"inlineStr\"><is><t>A &amp; B</t></is></c><c><v>3</v></c></row></sheetData>"
        XCTAssertEqual(Given.sheetText(sharedStrings: nil, sheet: sheet), "A & B\t3")
    }

    // Voice → Notes dead-end (found in a 16 Nov recording): on-device dictation erroring out (model not
    // ready / Dictation off) was shown to the user as "couldn't make out any words. Try a clearer recording"
    // — blaming their recording for a setup problem. The recogniser error is now told apart from true
    // silence, and no message blames the recording.
    func testTranscriptionFailureMessagesAreHonest() {
        let failed = Transcriber.Problem.recognizerFailed.words(for: .speechText)
        XCTAssertTrue(failed.contains("Dictation"), "a dictation failure must name the real fix")
        XCTAssertFalse(failed.lowercased().contains("clearer recording"), "a setup failure must not blame the recording")
        let nothing = Transcriber.Problem.nothing.words(for: .speechText)
        XCTAssertFalse(nothing.lowercased().contains("clearer recording"), "even true silence shouldn't dead-end on 'try a clearer recording'")
    }

    // The real cause of that empty transcript: the recording was an external-recorder MP3 (16kHz mono,
    // 8.5 min, full of speech). AVAudioFile opens an MP3 but reads it unreliably, so it must be transcoded
    // to .m4a first. iPhone voice memos (.m4a) pass straight through.
    func testExternalMp3GetsTranscodedForSpeech() {
        XCTAssertTrue(Transcriber.needsTranscode("mp3"), "an external MP3 must be transcoded before transcription")
        XCTAssertTrue(Transcriber.needsTranscode("MP3"), "format check is case-insensitive")
        XCTAssertTrue(Transcriber.needsTranscode("ogg"))
        XCTAssertFalse(Transcriber.needsTranscode("m4a"), "an iPhone voice memo is already readable")
        XCTAssertFalse(Transcriber.needsTranscode("wav"))
        XCTAssertFalse(Transcriber.needsTranscode("caf"))
    }

    // Any common audio format a user might send must be recognised as audio (then transcoded if needed),
    // not treated as a generic file — whatever recorder or app it came from.
    func testCommonAudioFormatsAreRecognised() {
        for e in ["mp3", "m4a", "wav", "aac", "caf", "ogg", "flac", "aiff", "aif", "amr", "wma", "opus", "m4b", "MP3"] {
            XCTAssertTrue(ChainPayload.isAudio(e), "\(e) must be recognised as audio")
        }
        XCTAssertFalse(ChainPayload.isAudio("pdf"))
        XCTAssertFalse(ChainPayload.isAudio("jpg"))
    }

    // Thinking tools' on-device-model layer (#285): the instruction/prompt builders carry the "think a
    // step deeper" framing and fold in the explain-level / reword-tone options with smart defaults. The
    // model call itself is device-only; these builders are pure.
    func testThinkingMindPromptsAndOptions() {
        XCTAssertTrue(ThinkingMind.instructions(for: .untangle).lowercased().contains("step"), "Untangle asks for steps")
        XCTAssertEqual(ThinkingMind.prompt(for: .untangle, input: " Plan the party "), "Task: Plan the party")
        XCTAssertTrue(ThinkingMind.instructions(for: .crossroads).contains("Lean"), "Crossroads commits to a lean")
        XCTAssertTrue(ThinkingMind.instructions(for: .plain, options: ["level": "kid"]).contains("8-year-old"))
        XCTAssertTrue(ThinkingMind.instructions(for: .plain).contains("curious adult"), "the smart default level")
        XCTAssertTrue(ThinkingMind.instructions(for: .reword, options: ["tone": "formal"]).contains("professional"))
        XCTAssertTrue(ThinkingMind.instructions(for: .reword).contains("warmer"), "the smart default tone")
        XCTAssertEqual(ThinkingMind.explainLevel("teen"), "a teenager")
        XCTAssertEqual(ThinkingMind.rewordTone("firmer"), "firm and direct but still polite")
    }

    // PowerPoint .pptx coverage (#294): a slide's XML read into readable lines, entities decoded, tags gone.
    func testPptxSlideReadsItsText() {
        let xml = "<a:p><a:r><a:t>Hello</a:t></a:r><a:r><a:t>World</a:t></a:r></a:p><a:p><a:r><a:t>Second &amp; line</a:t></a:r></a:p>"
        let out = Given.slideText(xml)
        XCTAssertTrue(out.contains("Hello World"), "runs on a paragraph join with a space")
        XCTAssertTrue(out.contains("Second & line"), "next paragraph survives, entity decoded")
        XCTAssertFalse(out.contains("<"), "no tags remain")
    }

    // Thinking tools "Act on it" spine (#285): a task line is read into the built-in apps it belongs to.
    // Kept in lockstep with the Android twin so both platforms route the same task the same way.
    func testThinkingActionsRoutesTasksToTheRightApps() {
        let dated = ThinkingActions.plan(for: "Email Ana the budget by Thursday")
        XCTAssertEqual(dated.kinds, [.calendar, .reminder], "a deadline → Calendar + a reminder, nothing else")
        XCTAssertTrue(dated.isDated)

        let call = ThinkingActions.plan(for: "Call the dentist")
        XCTAssertEqual(call.kinds, [.reminder, .call], "a call cue with no number → reminder + call")
        XCTAssertTrue(call.isCall); XCTAssertNil(call.phone)

        let errand = ThinkingActions.plan(for: "Pick up Deeyan from Oak Street Clinic at 3pm")
        XCTAssertEqual(errand.kinds, [.calendar, .reminder, .maps], "a timed task with a place → Calendar + reminder + Maps")
        XCTAssertEqual(errand.place, "Oak Street Clinic")

        let plain = ThinkingActions.plan(for: "Buy milk")
        XCTAssertEqual(plain.kinds, [.reminder], "a plain task never dead-ends — it is at least a reminder")

        let withNumber = ThinkingActions.plan(for: "call 555-123-4567")
        XCTAssertEqual(withNumber.phone, "555-123-4567", "a real number is pulled out for a one-tap dial")
        XCTAssertTrue(withNumber.kinds.contains(.call))
    }

    // Due-date parser (#285): a task → the concrete moment to set the calendar event / reminder for.
    // Pinned to Mon 16 Nov 2026 08:00 UTC so it is deterministic; kept in lockstep with the Android twin.
    func testDueDateParser() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        let now = cal.date(from: DateComponents(year: 2026, month: 11, day: 16, hour: 8, minute: 0))!   // a Monday
        func f(_ s: String, _ c: Calendar.Component) -> Int? {
            ThinkingActions.dueDate(from: s, now: now, calendar: cal).map { cal.component(c, from: $0) }
        }
        XCTAssertEqual(f("Email Ana by Thursday", .day), 19); XCTAssertEqual(f("Email Ana by Thursday", .hour), 9)
        XCTAssertEqual(f("Call dentist at 2pm", .day), 16);   XCTAssertEqual(f("Call dentist at 2pm", .hour), 14)
        XCTAssertEqual(f("Groceries tomorrow", .day), 17)
        XCTAssertEqual(f("Finish deck tonight", .hour), 20)
        XCTAssertEqual(f("Pay rent in 3 days", .day), 19)
        XCTAssertNil(ThinkingActions.dueDate(from: "Buy milk", now: now, calendar: cal), "no date → no due time")
        XCTAssertEqual(ThinkingActions.telURL("555-123-4567"), "tel:5551234567")
        XCTAssertNil(ThinkingActions.telURL("call me"))
    }

    // Clear My Head / My Day structuring engine (#285): a brain-dump → deduped, routed, time-ordered tasks.
    // Needs no language model, so it runs the same on both platforms (kept in lockstep with the Android twin).
    func testThinkingEngineStructuresADump() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        let now = cal.date(from: DateComponents(year: 2026, month: 11, day: 16, hour: 8, minute: 0))!

        let cleared = ThinkingEngine.clearMyHead("call vendor, buy milk, finish deck, email Ana by Thursday, buy milk", now: now, calendar: cal)
        XCTAssertEqual(cleared.count, 4, "exact duplicates are merged")
        let ana = cleared.first { $0.text.contains("Ana") }!
        XCTAssertNotNil(ana.due, "a dated task gets a concrete due time")
        XCTAssertTrue(ana.actions.kinds.contains(.calendar), "and routes to the calendar")

        let day = ThinkingEngine.myDay("groceries tomorrow, call dentist at 2pm, buy milk", now: now, calendar: cal)
        XCTAssertTrue(day.first!.text.contains("dentist"), "the earliest timed task leads the day")
        XCTAssertTrue(day.last!.text.contains("milk"), "untimed tasks fall to the end")
    }

    // Adaptive urgency (#285): a deadline is flagged, a soft actionable task is nudged, a fragment stays quiet.
    func testThinkingUrgencyAdaptsToTheTask() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        let now = cal.date(from: DateComponents(year: 2026, month: 11, day: 16, hour: 8, minute: 0))!
        func urg(_ line: String) -> ThinkingEngine.Urgency {
            ThinkingEngine.urgency(for: ThinkingEngine.tasks(from: line, now: now, calendar: cal).first!)
        }
        XCTAssertEqual(urg("pay rent Friday"), .deadline, "a dated task is a plain deadline")
        XCTAssertEqual(urg("call the dentist"), .nudge, "a call is worth a nudge even without a date")
        XCTAssertEqual(urg("email Sam"), .nudge, "a short action verb line is still a nudge")
        XCTAssertEqual(urg("milk"), .quiet, "a bare fragment stays quiet")
    }

    // One-tap Reminders mapping (#285): a task becomes a tidy reminder — capitalised title, its due date,
    // and a note naming the place. The field map is pure; only the EventKit save needs a device.
    func testThinkingReminderFieldMapping() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        let now = cal.date(from: DateComponents(year: 2026, month: 11, day: 16, hour: 8, minute: 0))!
        let dentist = ThinkingEngine.tasks(from: "call dentist at 2pm", now: now, calendar: cal).first!
        let f = ThinkingReminders.field(for: dentist)
        XCTAssertTrue(f.title.hasPrefix("C"), "the title is capitalised")
        XCTAssertNotNil(f.due, "a dated task carries its due date onto the reminder")
        let clinic = ThinkingEngine.tasks(from: "drop forms at Oak Street Clinic", now: now, calendar: cal).first!
        XCTAssertEqual(ThinkingReminders.field(for: clinic).notes, "At Oak Street Clinic", "a place becomes a note")
        XCTAssertNil(ThinkingReminders.field(for: ThinkingEngine.tasks(from: "buy milk", now: now, calendar: cal).first!).due, "an undated task has no due date")
    }

    // Save-to-Contacts mapping (#285): a name guessed from the task, with the number/email it names.
    func testThinkingContactMapping() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        let now = cal.date(from: DateComponents(year: 2026, month: 11, day: 16, hour: 8, minute: 0))!
        func f(_ s: String) -> ThinkingContacts.Field? {
            ThinkingContacts.field(for: ThinkingEngine.tasks(from: s, now: now, calendar: cal).first!)
        }
        XCTAssertEqual(f("call the dentist 555-123-4567")?.name, "Dentist", "name from the noun after the verb")
        XCTAssertEqual(f("call the dentist 555-123-4567")?.phone, "555-123-4567", "carries the number")
        XCTAssertEqual(f("email landlord@acme.co about the leak")?.name, "Landlord", "name from the email's local part")
        XCTAssertNil(f("buy milk"), "no number or email → nothing to save")
    }

    // Multi-language (#285): the thinking parser reads Spanish dates, times and call cues, English intact.
    func testThinkingSpanishParsing() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        let now = cal.date(from: DateComponents(year: 2026, month: 11, day: 16, hour: 8, minute: 0))! // Monday
        func day(_ s: String) -> Int? { ThinkingActions.dueDate(from: s, now: now, calendar: cal).map { cal.component(.day, from: $0) } }
        func hour(_ s: String) -> Int? { ThinkingActions.dueDate(from: s, now: now, calendar: cal).map { cal.component(.hour, from: $0) } }
        XCTAssertEqual(day("llamar al dentista mañana"), 17, "mañana → tomorrow")
        XCTAssertEqual(day("pasado mañana enviar informe"), 18, "pasado mañana → +2")
        XCTAssertEqual(day("en 3 días renovar seguro"), 19, "en 3 días → +3")
        XCTAssertEqual(day("pagar el alquiler el viernes"), 20, "el viernes → the next Friday")
        XCTAssertEqual(hour("reunión a las 3 de la tarde"), 15, "3 de la tarde → 15:00")
        XCTAssertEqual(hour("cita a las 9 de la mañana"), 9, "9 de la mañana → 09:00")
        XCTAssertNil(day("comprar pan"), "no date cue → no due")
        XCTAssertTrue(ThinkingActions.plan(for: "llamar al dentista").isCall, "llamar → a call")
        XCTAssertTrue(ThinkingActions.hasDateCue("la próxima semana"), "Spanish relative is a date cue")
        // English regression — unchanged.
        XCTAssertEqual(hour("call dentist at 2pm"), 14, "English time still parses")
        XCTAssertEqual(day("tomorrow buy milk"), 17, "English tomorrow still parses")
    }

    // Multi-language (#285): French dates, times and call cues, with English clocks left intact.
    func testThinkingFrenchParsing() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        let now = cal.date(from: DateComponents(year: 2026, month: 11, day: 16, hour: 8, minute: 0))! // Monday
        func day(_ s: String) -> Int? { ThinkingActions.dueDate(from: s, now: now, calendar: cal).map { cal.component(.day, from: $0) } }
        func hour(_ s: String) -> Int? { ThinkingActions.dueDate(from: s, now: now, calendar: cal).map { cal.component(.hour, from: $0) } }
        XCTAssertEqual(day("appeler le dentiste demain"), 17, "demain → tomorrow")
        XCTAssertEqual(day("après-demain envoyer le rapport"), 18, "après-demain → +2")
        XCTAssertEqual(day("payer le loyer vendredi"), 20, "vendredi → the next Friday")
        XCTAssertEqual(hour("réunion à 15h"), 15, "à 15h → 15:00")
        XCTAssertEqual(hour("ce soir dîner avec Ana"), 20, "ce soir → tonight")
        XCTAssertEqual(day("dans 3 jours renouveler"), 19, "dans 3 jours → +3")
        XCTAssertEqual(day("payer dans 2 semaines"), 30, "dans N semaines → +7N (the week multiplier)")
        XCTAssertEqual(hour("cet après-midi récupérer le colis"), 15, "cet après-midi → 15:00, not noon")
        XCTAssertNil(day("acheter du pain"), "no date cue → no due")
        XCTAssertTrue(ThinkingActions.plan(for: "appeler le dentiste").isCall, "appeler → a call")
        XCTAssertNil(day("log 3h of work"), "the French clock must not misread English 3h")
    }

    // Action payloads (#285): a dated task → a valid .ics event; a place → a Maps URL.
    func testThinkingActionPayloads() {
        let ics = ThinkingActions.icsEvent(title: "Email Ana", due: Date(timeIntervalSince1970: 1_800_000_000), place: "Office")
        XCTAssertTrue(ics.contains("BEGIN:VEVENT"))
        XCTAssertTrue(ics.contains("SUMMARY:Email Ana"))
        XCTAssertTrue(ics.contains("DTSTART:"))
        XCTAssertTrue(ics.contains("LOCATION:Office"))
        let maps = ThinkingActions.mapsURL("Oak Street Clinic")
        XCTAssertNotNil(maps); XCTAssertTrue(maps?.contains("maps.apple.com") == true)
        // Send-elsewhere hand-offs (#285): a number → Text, an address → Email.
        XCTAssertEqual(ThinkingActions.smsURL("555-123-4567"), "sms:5551234567")
        XCTAssertEqual(ThinkingActions.emailIn("email landlord@acme.co about the leak"), "landlord@acme.co")
        XCTAssertEqual(ThinkingActions.mailtoURL("a@b.com"), "mailto:a@b.com")
        XCTAssertNil(ThinkingActions.emailIn("no address here"))
    }

    // "Act on it" Add-to-Calendar (#285): every dated task becomes one event in a single .ics.
    func testThinkingActionsCalendarBundle() {
        let d1 = Date(timeIntervalSince1970: 1_800_000_000), d2 = Date(timeIntervalSince1970: 1_800_100_000)
        let ics = ThinkingActions.icsCalendar([("Email Ana", d1, ""), ("Dentist", d2, "Oak Street Clinic")])
        XCTAssertEqual(ics.components(separatedBy: "BEGIN:VEVENT").count - 1, 2, "one event per dated task")
        XCTAssertEqual(ics.components(separatedBy: "BEGIN:VCALENDAR").count - 1, 1, "one calendar wrapper")
        XCTAssertTrue(ics.contains("SUMMARY:Email Ana") && ics.contains("SUMMARY:Dentist"))
        XCTAssertTrue(ics.contains("LOCATION:Oak Street Clinic"))
    }

    // MARK: - QR long-press preview classification

    func testQRWifiParsed() {
        let c = QRPreviewContent.parse("WIFI:T:WPA;S:HomeNet;P:secret123;;")
        XCTAssertEqual(c.kind, .wifi)
        XCTAssertEqual(c.detail, "HomeNet")
        XCTAssertTrue(c.extra.contains { $0.contains("secret123") }, "password should surface in the preview")
    }

    func testQRLinkParsedAndOpenable() {
        let c = QRPreviewContent.parse("https://example.com/path")
        XCTAssertEqual(c.kind, .link)
        XCTAssertNotNil(c.url, "a real link must be openable")
    }

    func testQRContactParsed() {
        let c = QRPreviewContent.parse("BEGIN:VCARD\nVERSION:3.0\nFN:Jane Doe\nTEL:+15551234567\nEND:VCARD")
        XCTAssertEqual(c.kind, .contact)
        XCTAssertEqual(c.detail, "Jane Doe")
    }

    func testQRPhoneParsed() {
        XCTAssertEqual(QRPreviewContent.parse("tel:+15551234567").kind, .phone)
    }

    /// Plain text must NOT be treated as an openable link (no accidental "open" of arbitrary text).
    func testQRPlainTextIsNotALink() {
        let c = QRPreviewContent.parse("just some notes to myself")
        XCTAssertEqual(c.kind, .text)
        XCTAssertNil(c.url, "plain text must not be openable as a URL")
    }
}
