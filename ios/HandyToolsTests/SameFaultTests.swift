import XCTest
import Vision
import AVFoundation
@testable import HandyTools

/// 23 Dec: about 180 faults were found on Android by hand. Each one that could be on the iPhone too is tried here with the tester's own words
/// and papers, judged on what comes out.
@MainActor final class SameFaultTests: XCTestCase {
    override func setUp() { continueAfterFailure = true }

    // MARK: nothing deletes the last copy

    func testTheLastCopyOfAPhotoAlwaysStays() {
        let g = [["a", "b", "c"], ["d", "e"]], all: Set = ["a", "b", "c", "d", "e", "x"]
        XCTAssertEqual(PhotoCleaner.lastCopies(of: ["a", "b", "c", "d", "e", "x"], groups: g, there: all), ["a", "d"], "Select all")
        XCTAssertEqual(PhotoCleaner.lastCopies(of: ["b", "c", "e"], groups: g, there: all), [], "only the extras")
        XCTAssertEqual(PhotoCleaner.lastCopies(of: ["b", "c"], groups: g, there: ["b", "c"]), ["b"], "one was deleted elsewhere: of the two left, one stays")
        XCTAssertEqual(PhotoCleaner.lastCopies(of: ["c"], groups: g, there: ["c"]), [], "no longer a copy of anything")
        let was = PhotoCleaner.copies; defer { PhotoCleaner.copies = was }
        PhotoCleaner.copies = g; XCTAssertEqual(PhotoCleaner.copies, g)
    }

    // MARK: numbers in pieces

    private func split(_ pieces: [(String, Double, Double, Double)]) -> [(text: String, box: CGRect)] { pieces.map { ($0.0, CGRect(x: $0.1, y: $0.2, width: $0.3, height: 0.02)) } }
    func testANumberInPiecesIsHiddenWhole() {
        XCTAssertEqual(SplitNumbers.parts(split([("Card", 0.1, 0.1, 0.06), ("4111", 0.2, 0.1, 0.06), ("1111", 0.28, 0.1, 0.06), ("1111", 0.36, 0.1, 0.06), ("1111", 0.44, 0.1, 0.06)])), [1, 2, 3, 4], "a card in fours")
        XCTAssertEqual(SplitNumbers.parts(split([("Call", 0.1, 0.2, 0.05), ("(312)", 0.17, 0.2, 0.05), ("555-0199", 0.235, 0.2, 0.09)])), [1, 2], "the area code in brackets")
        XCTAssertEqual(SplitNumbers.parts(split([("Phone (312) 555", 0.1, 0.3, 0.2), ("0199", 0.1, 0.323, 0.05)])), [0, 1], "a phone over two lines")
        XCTAssertEqual(SplitNumbers.parts(split([("IBAN DE89 3704 0044", 0.1, 0.4, 0.25), ("0532 0130 00", 0.1, 0.423, 0.14)])), [0, 1], "an IBAN over two lines")
        XCTAssertEqual(SplitNumbers.parts(split([("4111 1111", 0.1, 0.5, 0.12), ("1111 1111", 0.1, 0.523, 0.12)])), [0, 1], "a card over two lines")
        XCTAssertEqual(SplitNumbers.parts(split([("Bread", 0.1, 0.6, 0.08), ("2", 0.4, 0.6, 0.01), ("3.20", 0.6, 0.6, 0.05), ("6.40", 0.8, 0.6, 0.05), ("Milk", 0.1, 0.63, 0.06), ("1", 0.4, 0.63, 0.01), ("2.10", 0.6, 0.63, 0.05), ("2.10", 0.8, 0.63, 0.05)])), [], "prices in columns aren't a number to hide")
    }
    func testAPrintedPageHasNoCardPhoneOrIBANLeft() {
        let lines = ["Tenant contact sheet", "Card  4111 1111 1111 1111", "Phone  (312) 555-0199", "Mobile  +44 7700 900123", "IBAN  GB29 NWBK 6016 1331 9268 19", "Rent is due on the first."]
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        let page = UIGraphicsImageRenderer(size: CGSize(width: 1200, height: 900), format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1200, height: 900))
            for (i, l) in lines.enumerated() { (l as NSString).draw(at: CGPoint(x: 80, y: 80 + i * 120), withAttributes: [.font: UIFont.systemFont(ofSize: 44), .foregroundColor: UIColor.black]) }
        }
        let hidden = Scrubber.redacted(page, rects: RedactFinder.find(page), style: .block, emoji: "", maxSide: nil)
        let left = DocEngine.recognize(hidden).map(\.text).joined(separator: " ")
        for bad in ["4111", "1111", "312", "555", "0199", "7700", "900123", "NWBK", "6016", "9268"] { XCTAssertFalse(left.contains(bad), "\(bad) can still be read: \(left)") }
        XCTAssertTrue(left.contains("Rent is due"), "an ordinary line was hidden: \(left)")
    }

    // MARK: every way of hiding, measured

    func testUnderEveryStyleNoFaceAndNoWordsAreLeft() throws {
        let person = try XCTUnwrap(UIImage(named: "sample-person") ?? UIImage(named: "demo_person")).normalizedUp()
        for scale in [1.0, 2.0, 3.0] {
            // The same photo at the size a screen of that scale shows it, and larger.
            let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
            let w = 500 * scale, h = w * person.size.height / person.size.width
            let photo = UIGraphicsImageRenderer(size: CGSize(width: w, height: h), format: f).image { _ in
                person.draw(in: CGRect(x: 0, y: 0, width: w, height: h))
                UIColor.white.setFill(); UIRectFill(CGRect(x: w * 0.1, y: h * 0.86, width: w * 0.8, height: h * 0.09))
                ("7XYZ 4821" as NSString).draw(at: CGPoint(x: w * 0.14, y: h * 0.868), withAttributes: [.font: UIFont.boldSystemFont(ofSize: h * 0.06), .foregroundColor: UIColor.black])
            }
            let faces = Scrubber.faces(in: photo); XCTAssertFalse(faces.isEmpty, "no face in the test photo at \(scale)x")
            let plate = CGRect(x: 0.1, y: 0.86, width: 0.8, height: 0.09)
            for style in Scrubber.RedactStyle.allCases {
                let out = Scrubber.redacted(photo, rects: faces + [plate], style: style, emoji: "😎", maxSide: nil), cg = try XCTUnwrap(out.cgImage)
                let r = VNDetectFaceRectanglesRequest(); XCTAssertTrue(VNImageRequestHandler(cgImage: cg).surely(r), "the face finder didn't look")
                let found = (r.results ?? []).filter { o in let b = o.boundingBox; let c = CGPoint(x: b.midX, y: 1 - b.midY); return faces.contains { $0.contains(c) } }
                if style != .emoji { XCTAssertTrue(found.isEmpty, "\(style.rawValue) at \(scale)x: a face is still found") } else { print("AUDIT| emoji at \(scale)x: faces found \(found.count) (the emoji itself is a face)") }
                let words = DocEngine.recognize(out).map(\.text).joined(separator: " ").uppercased()
                XCTAssertFalse(words.contains("XYZ") || words.contains("4821"), "\(style.rawValue) at \(scale)x: \(words)")
                // The blocks really are few: at most ten different columns across the face.
                if style == .pixelate, let b = faces.first, let part = cg.cropping(to: CGRect(x: b.minX * w, y: b.minY * h, width: b.width * w, height: b.height * h)), let g = GrayPixels.read(part, w: 160, h: 160, quality: .none) {
                    let row = Array(g[(80 * 160)..<(81 * 160)]), steps = zip(row, row.dropFirst()).filter { abs(Int($0) - Int($1)) > 1 }.count
                    XCTAssertLessThanOrEqual(steps, 10, "at \(scale)x the blocks are too fine")
                }
            }
        }
    }

    // MARK: recordings are kept

    func testWordsAreKeptFromTheFirstSentence() {
        let s = VoiceNoteStore(), before = s.items
        defer { s.items = before; if let n = before.first { s.put(n) } }
        let id = s.keep("Call the plumber about the kitchen tap.", id: nil); XCTAssertNotNil(id)
        XCTAssertEqual(s.keep("Call the plumber about the kitchen tap.\nThen buy paint.", id: id), id)
        XCTAssertEqual(s.items.count, before.count + 1); XCTAssertTrue(VoiceNoteStore().items.contains { $0.id == id && $0.text.contains("paint") }, "it isn't there when Tenzy is opened again")
        XCTAssertNil(s.keep(" ", id: nil))
        if let n = s.items.first(where: { $0.id == id }) { s.delete(n) }
    }

    /// Closed in the middle of a recording: the safety copy, cut off where it stood, becomes a recording that plays.
    func testARecordingCutOffInTheMiddleIsKept() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("cut-\(UUID().uuidString)"); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let u = dir.appendingPathComponent("1766500000_sound_abc123.aac")
        do {
            let f = try AVAudioFile(forWriting: u, settings: [AVFormatIDKey: Int(kAudioFormatMPEG4AAC), AVSampleRateKey: 44100, AVNumberOfChannelsKey: 1, AVEncoderBitRateKey: 64_000])
            let b = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: 44100)); b.frameLength = 44100
            for i in 0..<44100 { b.floatChannelData![0][i] = 0.3 * sin(Float(i) * 0.06) }
            for _ in 0..<20 { try f.write(from: b) }
        }
        let whole = try Data(contentsOf: u); XCTAssertGreaterThan(whole.count, 20_000); XCTAssertEqual(whole.first, 0xFF, "not the kind of file that survives being cut")
        try whole.prefix(whole.count * 6 / 10).write(to: u)
        let got = await RecordingSafety.leftovers(in: dir, before: Date()); XCTAssertEqual(got.count, 1)
        let r = try XCTUnwrap(got.first); XCTAssertEqual(r.seconds, 12, accuracy: 1.5); XCTAssertEqual(r.file.pathExtension, "m4a"); XCTAssertEqual(r.tag, "sound")
        let d = try await AVURLAsset(url: r.file).load(.duration).seconds; XCTAssertEqual(d, 12, accuracy: 1.5)
        let none = await RecordingSafety.leftovers(in: dir, before: Date(timeIntervalSince1970: 1_000)); XCTAssertEqual(none, [], "one still being written was touched")
    }

    // MARK: wrong results

    func testStatementsAndMenusAreNotReceipts() {
        let statement = "RIVER BANK\nStatement period 11/01/2026 - 11/30/2026\n11/03 NETFLIX.COM 15.49\n11/05 SPOTIFY 11.99\n11/09 JEWEL-OSCO 84.20\n11/14 HULU 7.99\n11/20 PAYROLL CREDIT 2,100.00\nTotal debits 119.67"
        let menu = "TRATTORIA SOLE\nStarters\nBruschetta 7.50\nBurrata 11.00\nPasta\nCarbonara 15.50\nCacio e pepe 14.00\nLasagna 16.50\nDolci\nTiramisu 8.00\nPanna cotta 7.00\nTax and service not included. Cash only."
        XCTAssertFalse(DataGrab.looksLikeReceipt(statement), "statement"); XCTAssertFalse(DataGrab.looksLikeReceipt(menu), "menu")
        for (n, r) in [("cafe", "HARBOUR CAFE\n12/14/2026 09:12\nFlat white 4.50\nAlmond bun 3.75\nSubtotal 8.25\nTax 0.68\nTOTAL 8.93\nVISA 1042"),
                       ("long", "JEWEL-OSCO\nMilk 3.49\nEggs 4.29\nBread 2.99\nApples 5.10\nRice 6.00\nTea 4.00\nSoap 2.50\nTOTAL 28.37\nCASH 30.00\nCHANGE 1.63"),
                       ("columns", "PINE TOOLS\nHammer\nNails\nTOTAL\n21.00\n4.50\n25.50")] { XCTAssertTrue(DataGrab.looksLikeReceipt(r), n) }
    }
    func testAPlainTableIsATable() {
        let t = "Item  Qty  Price  Total\nDesk lamp  4  12.50  50.00\nChair  2  45.00  90.00\nShelf  1  30.00  30.00"
        XCTAssertEqual(DataGrab.detect(t), .table); XCTAssertEqual(DataGrab.tableRows(t).rows.count, 4)
        XCTAssertEqual(DataGrab.detect("CORNER MARKET\nItem  Qty  Price\nBread  1  3.20\nCheese  1  6.45\nSubtotal  9.65\nTax  0.41\nTotal  10.06\nVISA 5520"), .receipt)
    }
    func testLabelsAndAmountsInColumnsGiveTheRightTotal() {
        let r = ReceiptAI.plain("CORNER MARKET\n12/19/2026\nBananas\nCoffee beans\nOlive oil\nSubtotal\nTax\nTOTAL\n2.49\n14.99\n8.75\n26.23\n2.13\n28.36")
        XCTAssertEqual(r.total, 28.36, "total"); XCTAssertEqual(r.tax, 2.13, "tax"); XCTAssertEqual(r.merchant.uppercased(), "CORNER MARKET")
    }
    func testABusinessCardIsThePersonNotTheCompany() {
        let c = DataGrab.card("Brightwave Solar\nMaria Lopez\nHead of Sales\n+1 312 555 0142\nmaria.lopez@brightwave.example\nwww.brightwave.example")
        XCTAssertEqual(c.name, "Maria Lopez"); XCTAssertEqual(c.company, "Brightwave Solar"); XCTAssertEqual(c.emails.first, "maria.lopez@brightwave.example")
    }
    func testAnAppointmentLetterGetsTheAppointmentsDate() {
        let now = Date(), cal = Calendar.current, on = cal.date(byAdding: .day, value: 20, to: now)!, wrote = cal.date(byAdding: .day, value: -13, to: now)!
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "MMMM d, yyyy"
        for text in ["Lakeside Dental\n\(f.string(from: wrote))\nDear Mr Taylor,\nYour appointment is on \(f.string(from: on)) at 2:30 PM with Dr Chen.\nPlease arrive 10 minutes early.",
                     "\(f.string(from: wrote))\nAppointment reminder\nDate: \(f.string(from: on))\nTime: 2:30 PM"] {
            let p = SortedEngine.basicParse(text); XCTAssertEqual(p.kind, "Appointment")
            XCTAssertEqual(p.due.map { cal.isDate($0, inSameDayAs: on) }, true, "got \(p.due.map { "\($0)" } ?? "none") for \(text)")
        }
    }
    func testAnElectricityBillIsABillDueOnItsDueDate() {
        let cal = Calendar.current, due = cal.date(byAdding: .day, value: 14, to: Date())!; let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "MM/dd/yyyy"
        let r = ScanSmart.read("PRAIRIE POWER\nElectricity bill\nService period 10/15/2026 - 11/15/2026\nTotal charges $92.18\nAmount due $92.18\nDue date \(f.string(from: due))")
        XCTAssertEqual(r.kind, .bill); XCTAssertEqual(r.due.map { cal.isDate($0, inSameDayAs: due) }, true); XCTAssertEqual(r.amount, 92.18)
    }
    func testAWarrantyLengthIsReadOffTheReceipt() {
        XCTAssertEqual(ReceiptScan.guessWarrantyMonths("DRILL SET 129.00\n2 YEAR MANUFACTURER WARRANTY\nRETURN WITHIN 30 DAYS"), 24)
        XCTAssertEqual(ReceiptScan.guessWarrantyMonths("Limited warranty: 90 days"), 3); XCTAssertEqual(ReceiptScan.guessWarrantyMonths("one-year limited warranty"), 12)
        XCTAssertNil(ReceiptScan.guessWarrantyMonths("Milk 3.49\nReturns within 30 days")); XCTAssertEqual(ReceiptScan.guessReturnDays("RETURN WITHIN 30 DAYS", purchase: nil), 30)
    }
    func testShorterNeverDropsTheRequest() {
        let t = "Hi Sam, hope you had a good weekend. The team has been working on the new layout and it is coming along nicely. Can you send me the budget file by Friday? I also wanted to say the photos from the trip look great."
        let s = TextTools.shorten(t).joined(separator: " "); XCTAssertTrue(s.contains("budget file by Friday?"), s); XCTAssertLessThan(s.count, t.count)
        XCTAssertTrue(TextStudioView.builtIn(t, .shorten)?.text.contains("budget file") ?? false)
    }
    func testAPriceChangeInTermsIsSaid() {
        for t in ["We can change prices at any time.", "Prices may increase without notice.", "Your subscription fee is subject to change.", "We reserve the right to adjust pricing."] { XCTAssertTrue(TermsExplainer.flags(in: t).contains { $0.id == "pricechange" }, t) }
        XCTAssertFalse(TermsExplainer.flags(in: "The price is $9.99 a month.").contains { $0.id == "pricechange" })
    }
    func testARecordingWithNoDateIsNotFrom1904() {
        XCTAssertFalse(AudioNamer.real(Date(timeIntervalSince1970: -2_082_844_800))); XCTAssertFalse(AudioNamer.real(Date(timeIntervalSince1970: 0))); XCTAssertTrue(AudioNamer.real(Date()))
    }
    func testSubscriptionsAreReadBesideTheirOwnPrices() {
        let t = "11/03 NETFLIX.COM 15.49\n11/05 SPOTIFY USA 11.99\n11/09 HULU 7.99\n11/12 ADOBE 22.99\n11/20 PLANET FITNESS 10.00"
        let c = SubFinder.charges(in: t); print("AUDIT| subscriptions \(c.map { "\($0)" })")
        XCTAssertEqual(c.count, 5); XCTAssertTrue(c.contains { "\($0)".lowercased().contains("netflix") && "\($0)".contains("15.49") }); XCTAssertTrue(c.contains { "\($0)".lowercased().contains("spotify") && "\($0)".contains("11.99") })
    }
    func testPlansPartiesAndDisputesGetARealAnswer() {
        for q in ["Plan a 3 day trip to Boston with two kids", "plan a birthday party", "my landlord won't fix the heating, what do I do", "Should I move to Denver or Chicago? My lease ends in March."] {
            let a = ThinkBrain.builtIn(q)
            print("AUDIT| think: \(q) → \(a.kind) | \(a.headline) | steps \(a.steps.count) sections \(a.sections.count) options \(a.options.count) pick \(a.recommendation.prefix(60))")
            XCTAssertGreaterThanOrEqual(a.steps.count + a.sections.count + a.options.count, 2, q)
        }
        let o = ThinkBrain.decisionOptions("Should I move to Denver or Chicago? My lease ends in March."); XCTAssertEqual(o.count, 2)
        for x in o { XCTAssertFalse("\(x)".lowercased().contains("lease"), "the lease became part of a choice: \(x)") }
    }
    func testAMedicineAddedAtNoonDidntMissTheMorning() {
        var m = Med(); let cal = Calendar.current, noon = cal.date(bySettingHour: 12, minute: 0, second: 0, of: Date())!, eight = cal.date(bySettingHour: 8, minute: 0, second: 0, of: Date())!
        XCTAssertTrue(m.counts(eight), "an older one keeps its doses"); m.added = noon
        XCTAssertFalse(m.counts(eight)); XCTAssertTrue(m.counts(eight.addingTimeInterval(86_400)))
    }
    func testAChecklistReadsDatesAndTimes() {
        let now = Calendar.current.date(from: DateComponents(year: 2026, month: 12, day: 23, hour: 9))!, cal = Calendar.current
        for (s, m, d) in [("Return library books by Dec 30", 12, 30), ("Pay rent by 1/2", 1, 2)] { let got = Understand.due(in: s, now: now); XCTAssertEqual(got.map { cal.component(.month, from: $0) }, m, s); XCTAssertEqual(got.map { cal.component(.day, from: $0) }, d, s) }
    }

    // MARK: Describe it, the tester's forty jobs

    /// The tool of Tenzy's it opens, the steps it builds, or a plain no. Never the asked-for name on something else.
    func testNothingIsBuiltUnderANameItDoesntEarn() async {
        enum Want { case tool(String), steps([Block]), no }
        let jobs: [(String, Want)] = [
            ("put my receipts into one PDF", .steps([.photoPdf])), ("make a spreadsheet from these receipts", .steps([.expenseRow])), ("combine two PDFs into one", .steps([.pdfPages])), ("sign a pdf and email it", .tool("pdfsign")),
            ("translate this PDF to Spanish", .steps([.pdfText, .translate])), ("summarize a long PDF in 5 lines", .steps([.pdfText, .summarize])), ("shrink my recording so I can email it", .tool("audiocompress")), ("trim the silence out of a recording", .tool("audioedit")),
            ("turn a song into a ringtone", .tool("ringtone")), ("voice memo into words and to-dos", .steps([.speechText, .actionItems])), ("trim my video to 10 seconds and add captions", .steps([.videoTrim, .videoCaptions])), ("video into an mp3", .steps([.videoAudio])),
            ("video under 16 MB for WhatsApp", .steps([.videoShrink])), ("photo black and white and shrink it", .steps([.artFilter, .shrinkImage])), ("crop my photo square for instagram", .steps([.resizePhoto])), ("remove the background, png", .steps([.cutout, .convertImage])),
            ("watermark my photo saying Sold", .steps([.watermark])), ("hide faces and location", .steps([.hideSensitive, .stripLocation])), ("600x600 under 50 KB", .steps([.resizePhoto, .shrinkImage])), ("turn my photos into a slideshow video with music", .tool("animate")),
            ("collage from holiday photos", .steps([.stripLocation])), ("scan a business card", .steps([.businessCard])), ("read a menu and translate", .steps([.readText, .translate])), ("poster into a calendar event", .steps([.calendarEvent])), ("QR code for my wifi", .steps([.wifiQr])),
            ("is this text a scam", .steps([.scamCheck])), ("rewrite my email more formal", .steps([.rewrite])), ("read this article aloud", .steps([.readAloud])), ("rename my photos by date", .no), ("split a bill between 4 friends", .tool("billsplit")),
            ("zip my photos and email them", .tool("zipmaker")), ("total of each receipt into my expense sheet", .steps([.expenseRow])), ("rotate a pdf", .tool("pdfpages")), ("add page numbers to a pdf", .no), ("convert heic to jpg", .steps([.convertImage])),
            ("a funny sticker of my dog", .steps([.sticker])), ("compare prices of two cereals", .tool("pricecheck")), ("black out names in a pdf", .tool("pdfredact")), ("order me a pizza", .no), ("sign the lease", .tool("pdfsign")), ("rename my recordings", .tool("audiotags")),
        ]
        var bad: [String] = []
        for (ask, want) in jobs {
            // The safety rule may ask first (main, 25 Dec): the plan it offers as it stands is what's checked.
            var offered: [Block]? = nil
            if case .ask(let q) = Describe.read(ask), q.question == L("Check this before Tenzy goes on") { offered = q.plans?.1.chain.steps.map(\.block) ?? q.doubt?.chain.steps.map(\.block) }
            let b = PlanCheck.builtIn(ask), p = await ChainPlanner.plan(ask), steps = offered ?? p?.chain.steps.map(\.block) ?? []
            let right: Bool
            switch want {
            case .tool(let id): right = b?.id == id && b?.cannot == nil && b?.offerBuild == false
            case .steps(let n): right = b == nil && n.allSatisfy(steps.contains)
            case .no: right = p == nil && (b == nil || b?.cannot != nil)
            }
            print("AUDIT| job: \(ask) → \(b.map { "opens \($0.id) \($0.cannot ?? "")" } ?? (p == nil ? "nothing built" : steps.map(\.rawValue).joined(separator: ", "))) | \(right ? "right" : "WRONG") \(p?.cannotDo ?? []) named \(p?.chain.name ?? "-")")
            if !right { bad.append(ask) }
        }
        XCTAssertEqual(bad, [])
        // No step numbers pages: that's said, with the page tool one tap away.
        if case .none(let cannot, let near, _) = Describe.read("add page numbers to a pdf") { XCTAssertEqual(cannot, ["adding page numbers"]); XCTAssertTrue(near.contains("pdfpages"), "\(near)") } else { XCTFail("\(Describe.read("add page numbers to a pdf"))") }
        XCTAssertNotNil(PlanCheck.cantBuild("rename my photos by date"))
        let mp3 = await ChainPlanner.plan("video into an mp3"); XCTAssertTrue(mp3?.cannotDo.contains { $0.contains("M4A") } ?? false)
        let sold = await ChainPlanner.plan("watermark saying Sold"); XCTAssertEqual(sold?.chain.steps.first { $0.block == .watermark }?.settings["text"]?.lowercased(), "sold")
    }
    /// All the everyday requests ("PlannerRequests" and the corpus): a tool that lacks a step, or that was a guess, isn't called what was asked.
    func testNoToolCarriesAnAskedNameItDoesntEarn() async {
        var bad: [String] = [], opened = 0
        let all = PlannerRequests.working + PlannerRequests.heldOut
        for c in all {
            if PlanCheck.builtIn(c.ask) != nil { opened += 1; continue }
            guard let p = await ChainPlanner.plan(c.ask) else { continue }
            let have = Set(p.chain.steps.map(\.block)), lacks = c.cannot || c.needs.contains { g in !g.contains { have.contains($0) } }
            if lacks || p.guessed || !p.cannotDo.isEmpty, p.chain.name.lowercased() == c.ask.lowercased() { bad.append("\(c.ask) → \(p.chain.steps.map(\.block.rawValue))") }
            if c.cannot, p.cannotDo.isEmpty { bad.append("nothing said: \(c.ask) → \(p.chain.steps.map(\.block.rawValue))") }
        }
        print("AUDIT| everyday requests \(all.count), opened a tool \(opened), wrongly named \(bad.count)"); XCTAssertEqual(bad, [])
    }
}
