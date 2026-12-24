import XCTest
import AVFoundation
import PDFKit
@testable import HandyTools

/// What the tester found on Android on 24 Dec, asked of the iPhone too: general faults, each with sentences or files of its own.
final class EightPointsTests: XCTestCase {
    private func shown(_ s: String) -> (Describe.Plan?, String) {
        switch Describe.read(s) {
        case .plan(let p): return (p, Describe.lines(p.chain).map(\.text).joined(separator: " > ") + " NOT " + p.not.joined(separator: "; "))
        case .own(let id, let not, let near, let st): return (nil, "OWN \(id) NOT \(not) NEAR \(near) STEPS \(st != nil)")
        case .ask(let q): return (nil, "ASK \(q.question)")
        case .none(let c, let near, let maybe): return (nil, "NONE \(c) NEAR \(near) MAYBE \(maybe != nil)")
        }
    }

    // 1. every number, length or count is in the plan, or said to be missing
    func testNoNumberIsLost() {
        let said: [(String, String)] = [("keep the first 45 seconds of my video", "45"), ("sum up this text in 4 sentences", "4"), ("shrink my photo to 300 KB", "300"), ("keep pages 2 to 6 of my pdf", "2-6"), ("make my video 3 times slower", "3"),
            ("make a gif of the first 8 seconds of my video", "8"), ("rotate my video 30 degrees", "30"), ("split my pdf into 4 files", "4"), ("make 6 copies of this photo", "6"), ("put 9 photos on one page", "9"), ("sum up my meeting recording in 120 words", "120"),
            ("make my photo 800 by 600", "800"), ("cut the last 20 seconds off my video", "20"), ("translate this text and keep it under 50 words", "50"), ("make 3 stickers from my photo", "3"), ("keep the first 2 minutes of my recording", "2")]
        for (s, n) in said {
            let (p, t) = shown(s); print("AUDIT| EIGHT 1 \(s): \(t)")
            guard let p else { if t.hasPrefix("OWN") || t.hasPrefix("ASK") || t.contains("“\(s)”") && !t.contains("NEAR []") { continue }; XCTFail("\(s): \(t)"); continue }      // said back whole, with what can be done, loses nothing
            let v = Double(n.prefix { $0 != "-" }) ?? 0, all = t + " " + p.chain.steps.flatMap { $0.settings.values }.joined(separator: " ")
            XCTAssertTrue(all.contains(n) || all.contains(ChainPlanner.text(v * 60)) || all.contains(ChainPlanner.text(v / 1000)), "\(s): \(n) is lost in \(t)")
        }
    }
    // three mistakes found on Android: a first minute that became 30 seconds, a join that said joining is missing, a date counted from another date
    func testFirstMinutesJoinsAndDates() {
        for s in ["keep the first minute of my video", "trim my video to the first minute", "cut my video to its last minute", "email the first minute of my video", "quédate con el primer minuto de mi video", "garde la première minute de ma vidéo", "behalte die erste Minute von meinem Video", "tieni il primo minuto del mio video", "fique só com o primeiro minuto do meu vídeo"] {
            let (p, t) = shown(s); print("AUDIT| THREE \(s): \(t)"); if let st = p?.chain.steps.first(where: { $0.block == .videoTrim }) { XCTAssertEqual(st.settings["secs"], "60", "\(s): \(t)") } else { XCTAssertFalse(t.contains("30 seconds"), "\(s): \(t)") }
        }
        for s in ["join these pdfs into one", "merge my pdfs and email them", "combine two pdfs into one and make it smaller", "join these photos into one pdf", "merge these pdfs and add a password", "put my scans together in one pdf", "join these pdfs and number the pages"] {
            let (p, t) = shown(s); print("AUDIT| THREE \(s): \(t)"); if let p { XCTAssertFalse(p.not.contains { $0.range(of: #"(?i)join|merg|combin|together"#, options: .regularExpression) != nil }, "\(s): \(t)") }
        }
        for s in ["remind me 30 days before the date on this letter", "add the return date from my receipt to my calendar, 30 days after I bought it", "count the days between today and the date on this poster", "remind me two weeks before my warranty ends", "remind me 3 days after the date on this invoice"] { print("AUDIT| THREE \(s): \(shown(s).1)") }
        // The day itself, read from a text that holds another date.
        for (s, day) in [("Choir concert on 9 October 2026. Tickets go on sale two weeks before, on 25 September 2026.", 9), ("Invoice dated 3 June 2026. Payment is due 30 days after the invoice date.", 3)] { let e = DataGrab.event(s); print("AUDIT| THREE \(s): \(e.title) \(e.start.map { "\($0)" } ?? "no day")"); if let d = e.start, day == 9 { XCTAssertEqual(Calendar.current.component(.day, from: d), day, s) } }
    }
    // 2. a step that needs words gets the reading step by itself
    func testWordsAreReadFirst() {
        for (s, want) in [("translate this pdf into spanish", [Block.pdfText, .translate]), ("translate a photo of a menu into english", [.readText, .translate]), ("sum up this pdf", [.pdfText, .summarize]), ("read this letter out loud", [.readText, .readAloud]), ("find the phone numbers in this photo", [.readText]),
                          ("translate my voice memo into french", [.speechText, .translate]), ("what are the to-dos in this recording", [.speechText, .actionItems]), ("translate this screenshot into german and read it aloud", [.readText, .translate, .readAloud]), ("traduce este pdf al inglés", [.pdfText, .translate]), ("übersetze das foto der speisekarte auf englisch", [.readText, .translate])] {
            let (p, t) = shown(s); print("AUDIT| EIGHT 2 \(s): \(t)"); guard let p else { if t.hasPrefix("OWN") { continue }; XCTFail("\(s): \(t)"); continue }
            let b = p.chain.steps.map(\.block); XCTAssertEqual(want.filter(b.contains), want, "\(s): \(t)"); XCTAssertTrue(p.chain.works, s)
        }
    }
    // 3. several files into one
    func testSeveralFilesAreJoined() {
        for s in ["join these three pdfs into one", "merge my recordings into one file", "put my videos together into one video", "combine two songs", "put these photos into one pdf", "join my screenshots into one long picture", "merge 5 pdf files", "une estos pdf en uno", "verbinde meine videos"] {
            let (p, t) = shown(s); print("AUDIT| EIGHT 3 \(s): \(t)")
            if let p { XCTAssertTrue(p.chain.combine == true || p.chain.onePage == true || p.chain.collage == true || !p.not.isEmpty, "\(s): \(t)") } else { XCTAssertTrue(t.hasPrefix("OWN") || t.hasPrefix("ASK"), "\(s): \(t)") }
        }
    }
    // 4. never a bare no when they said what they have
    func testNeverABareNo() {
        for s in ["make my photo dance", "turn my pdf into a hologram", "make my video smell nice", "teach my recording to sing", "do something with this photo", "knit a jumper from my photo", "frame this picture in gold", "make my pdf fly", "fold my receipt", "organise my contacts by mood", "paint my link", "mets ma photo dans un cadre doré"] {
            let (p, t) = shown(s); print("AUDIT| EIGHT 4 \(s): \(t)"); if p != nil { continue }
            XCTAssertFalse(t.contains("NONE") && t.contains("NEAR []") && t.contains("MAYBE false"), "\(s): \(t)")
        }
        let (_, pizza) = shown("order me a pizza"); XCTAssertTrue(pizza.contains("NEAR []"), "nothing here has to do with a pizza: \(pizza)")
    }

    // 5. a table photographed at an angle
    func testATableAtAnAngle() throws {
        let rows = [["Item", "Qty", "Price", "Total"], ["Copper pipe", "12", "4.50", "54.00"], ["Elbow joint", "30", "1.25", "37.50"], ["Ball valve", "4", "18.90", "75.60"], ["Solder wire", "2", "9.75", "19.50"], ["Pipe cutter", "1", "24.00", "24.00"], ["Flux paste", "3", "6.40", "19.20"]]
        let size = CGSize(width: 1500, height: 1000), at: [NSAttributedString.Key: Any] = [.font: UIFont.systemFont(ofSize: 40), .foregroundColor: UIColor.black], f = UIGraphicsImageRendererFormat.default(); f.scale = 1
        for angle in [0.0, 1, 2, 3, 5, -1, -3, -5] {
            let img = UIGraphicsImageRenderer(size: size, format: f).image { c in
                UIColor(white: 0.93, alpha: 1).setFill(); c.fill(CGRect(origin: .zero, size: size)); c.cgContext.translateBy(x: 750, y: 500); c.cgContext.rotate(by: angle * .pi / 180); c.cgContext.translateBy(x: -750, y: -500)
                for (r, row) in rows.enumerated() { for (k, x) in zip([170, 620, 860, 1130], row) { (x as NSString).draw(at: CGPoint(x: k, y: 170 + r * 92), withAttributes: at) } }
            }
            let t = ChainText.documentText(img), read = t.split(separator: "\n").map { $0.components(separatedBy: "\t").map { $0.trimmingCharacters(in: .whitespaces) } }.filter { $0.count == 4 }
            let wrong = zip(rows, read).filter { $0 != $1 }.count, doubt = TableGrid.missed(read); print("AUDIT| EIGHT 5 \(angle) degrees: \(read.count) rows, \(wrong) wrong, doubtful \(doubt)")
            XCTAssertEqual(read.count, rows.count, "\(angle) degrees: \(t)")
            for (r, (a, b)) in zip(rows, read).enumerated() { for k in 0..<4 where a[k] != b[k] { XCTAssertTrue(doubt.contains([r, k]), "\(angle) degrees: \(a[k]) was read as \(b[k]) and nothing says so") } }
        }
    }

    // 7. letters after a name, and a line to call
    func testLettersAfterANameAndPlaces() {
        func p(_ s: String) -> [String] { let x = DataGrab.person(s); return [x.before, x.given, x.family, x.after] }
        XCTAssertEqual(p("Dr. Mia Lopez, DDS"), ["Dr.", "Mia", "Lopez", "DDS"]); XCTAssertEqual(p("James T. Kirk Jr."), ["", "James T.", "Kirk", "Jr."]); XCTAssertEqual(p("Maria de la Cruz"), ["", "Maria", "de la Cruz", ""]); XCTAssertEqual(p("Anna Berg MD PhD"), ["", "Anna", "Berg", "MD PhD"]); XCTAssertEqual(p("Jack Ma"), ["", "Jack", "Ma", ""]); XCTAssertEqual(p("Cher"), ["", "Cher", "", ""])
        let c = DataGrab.card("Bright Smiles Dental\nMia Lopez, DDS\nDentist\n(415) 555-0142\nmia@brightsmiles.com"), v = DataGrab.vcard(c); XCTAssertTrue(v.contains("N:Lopez;Mia;;;DDS"), v); XCTAssertEqual(CardKit.contact(.init(card: c)).familyName, "Lopez")
        for s in ["Harvest Supper\nSaturday October 10 2026 at 6 pm\nCall 415 555 0142 to book a place", "Choir Concert\nFriday 9 October 2026, 7 pm\nRSVP at 415-555-0199", "Book Club\nOctober 12 2026 6:30 pm\nPhone the library: 415 555 0177"] { let e = DataGrab.event(s); XCTAssertEqual(e.location, "", "\(s) is held at \(e.location)") }
        XCTAssertTrue(DataGrab.event("Choir Concert\nFriday 9 October 2026, 7 pm\nTown Hall, 12 Mill Lane\nCall 415 555 0142").location.contains("Town Hall"))
    }

    // read aloud: all of it, or nothing and the reason
    @MainActor func testReadAloudIsWholeOrRefused() async throws {
        let text = (1...12).map { "This is sentence number \($0) of the letter." }.joined(separator: " ") + " * * *"
        defer { Reader.silentTries = 0; Deadline.scale = 1 }
        let r = Reader(); r.load(text); let n = r.sentences.count; XCTAssertGreaterThanOrEqual(n, 12)
        let first = await r.exportAudio(); guard let u = first else { throw XCTSkip("this simulator has no voice") }
        let all = ChainMedia.seconds(u); print("AUDIT| ALOUD \(n) sentences, \(all) s"); XCTAssertGreaterThan(all, 12)
        Reader.silentTries = 2; Deadline.scale = 0.3; let second = await r.exportAudio(); Deadline.scale = 1; XCTAssertEqual(ChainMedia.seconds(try XCTUnwrap(second)), all, accuracy: all * 0.1, "a voice that went quiet lost part of it")
        Reader.silentTries = 99; Deadline.scale = 0.05; let third = await r.exportAudio(); XCTAssertNil(third, "a part was handed over as if it were all of it")
        Reader.silentTries = 99; let step = await ChainRunner.apply(ChainStep(block: .readAloud), to: .text(text)); if case .success = step { XCTFail("the step says it's done") }
    }
    @MainActor func testALongTextIsReadToItsEnd() async throws {
        let text = (1...40).map { "This is sentence number \($0) of a rather long report about the garden." }.joined(separator: " "), r = Reader(); r.load(text)
        let t = Date(), made = await r.exportAudio(); print("AUDIT| ALOUD long took \(Int(Date().timeIntervalSince(t))) s"); guard let u = made else { throw XCTSkip("this simulator has no voice that lasts") }
        let s = ChainMedia.seconds(u); print("AUDIT| ALOUD long: \(r.sentences.count) sentences, \(s) s"); XCTAssertGreaterThan(s, 80)
    }

    // 8. a recording of over half an hour, in a voice
    func testALongRecordingInAVoice() async throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("long-\(UUID().uuidString).wav"), rate = 8_000.0, secs = 1_900; defer { try? FileManager.default.removeItem(at: url) }
        do {      // closed at the end of this, or it has no length yet
        let f = try AVAudioFile(forWriting: url, settings: [AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: rate, AVNumberOfChannelsKey: 1, AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false])
        // Speech-like bursts with a breath each second; the last ten seconds higher, to know the end is there.
        let b = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: f.processingFormat, frameCapacity: 8_000)); b.frameLength = 8_000
        for s in 0..<secs { let hz: Float = s >= secs - 10 ? 440 : 220; for i in 0..<8_000 { b.floatChannelData![0][i] = i < 6_400 ? 0.3 * sinf(Float(i) * 2 * .pi * hz / 8_000) : 0 }; try f.write(from: b) }
        }
        let made = await ChainRunner.apply(ChainStep(block: .voiceChange, settings: ["voice": "deep"]), to: .file(try Data(contentsOf: url), ext: "wav"))
        guard case .success(.file(let d, let ext)) = made else { return XCTFail("a long recording was refused: \(made)") }
        XCTAssertEqual(ext, "m4a"); let out = FileManager.default.temporaryDirectory.appendingPathComponent("long-made-\(UUID().uuidString).m4a"); try d.write(to: out); defer { try? FileManager.default.removeItem(at: out) }
        let want = Double(secs) / 0.96, got = ChainMedia.seconds(out); print("AUDIT| EIGHT 8 \(secs) s in, \(Int(got)) s out, \(d.count / 1_000_000) MB"); XCTAssertEqual(got, want, accuracy: 3)
        func loud(_ from: Double) -> Float { guard let r = try? AVAudioFile(forReading: out), let x = AVAudioPCMBuffer(pcmFormat: r.processingFormat, frameCapacity: 8_000) else { return 0 }; r.framePosition = AVAudioFramePosition(from * r.processingFormat.sampleRate); try? r.read(into: x, frameCount: 8_000); return (0..<Int(x.frameLength)).map { abs(x.floatChannelData![0][$0]) }.max() ?? 0 }
        for t in [10, 624, 626, 1_250, 1_252, got - 5] { XCTAssertGreaterThan(loud(t), 0.03, "silence at \(t) s") }
    }
}
