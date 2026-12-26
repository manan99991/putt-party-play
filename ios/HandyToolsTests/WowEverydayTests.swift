import XCTest
import PDFKit
import AVFoundation
import Contacts
import ImageIO
import UniformTypeIdentifiers
@testable import HandyTools

/// Zip, Protect, Medicine, Bills, Text Studio and Contacts: the finished file or list, read back.
final class WowEverydayTests: XCTestCase {
    private var folder: URL!
    override func setUpWithError() throws {
        folder = FileManager.default.temporaryDirectory.appendingPathComponent("wow-\(UUID().uuidString)"); try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
    }
    override func tearDown() { try? FileManager.default.removeItem(at: folder); Localizer.shared.use("en") }

    // MARK: Zip: the place goes, the picture doesn't change

    private func photo(_ type: UTType) throws -> Data {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1
        let img = UIGraphicsImageRenderer(size: CGSize(width: 640, height: 480), format: f).image { c in
            for i in 0..<48 { UIColor(hue: CGFloat(i) / 48, saturation: 0.8, brightness: 0.9, alpha: 1).setFill(); c.fill(CGRect(x: (i % 8) * 80, y: (i / 8) * 80, width: 80, height: 80)) }
        }
        let out = NSMutableData()
        guard let d = CGImageDestinationCreateWithData(out, type.identifier as CFString, 1, nil) else { throw XCTSkip("no \(type) writer here") }
        CGImageDestinationAddImage(d, try XCTUnwrap(img.cgImage), [
            kCGImagePropertyExifDictionary: [kCGImagePropertyExifDateTimeOriginal: "2026:12:24 09:30:00", kCGImagePropertyExifLensModel: "Test lens"],
            kCGImagePropertyTIFFDictionary: [kCGImagePropertyTIFFMake: "Tenzy", kCGImagePropertyTIFFModel: "Camera 7"],
            kCGImagePropertyGPSDictionary: [kCGImagePropertyGPSLatitude: 41.6086, kCGImagePropertyGPSLatitudeRef: "N", kCGImagePropertyGPSLongitude: 88.2047, kCGImagePropertyGPSLongitudeRef: "W", kCGImagePropertyGPSAltitude: 186.0],
        ] as CFDictionary)
        guard CGImageDestinationFinalize(d) else { throw XCTSkip("no \(type) writer here") }
        return out as Data
    }
    private func pixels(_ d: Data) throws -> Data {
        let s = try XCTUnwrap(CGImageSourceCreateWithData(d as CFData, nil)), i = try XCTUnwrap(CGImageSourceCreateImageAtIndex(s, 0, nil)); return try XCTUnwrap(i.dataProvider?.data as Data?)
    }

    func testThePlaceIsTakenOutAndThePicturesOwnBytesStay() throws {
        for type in [UTType.jpeg, .heic, .png, .tiff] {
            let before: Data; do { before = try photo(type) } catch { print("UPG| place: \(type) skipped, this Mac can't write it"); continue }
            XCTAssertTrue(PlaceStrip.has(before), "\(type): the test photo has no place in it")
            let u = folder.appendingPathComponent("p.\(type.preferredFilenameExtension ?? "x")"); try before.write(to: u)
            XCTAssertEqual(PlaceStrip.strip(u, isVideo: false), .done, "\(type)")
            let after = try Data(contentsOf: u)
            XCTAssertFalse(PlaceStrip.has(after), "\(type): the place is still in it")
            XCTAssertEqual(after.count, before.count, "\(type): the file was made again"); XCTAssertEqual(try pixels(after), try pixels(before), "\(type): the picture changed")
            let changed = zip(before, after).reduce(0) { $0 + ($1.0 == $1.1 ? 0 : 1) }; XCTAssertLessThan(changed, 900, "\(type): \(changed) bytes changed, more than the notes")
            if type == .jpeg {
                // The compressed picture itself, from its first marker to the end.
                let sos = Data([0xFF, 0xDA]), a = try XCTUnwrap(before.range(of: sos, options: .backwards)), b = try XCTUnwrap(after.range(of: sos, options: .backwards))
                XCTAssertEqual(a, b); XCTAssertEqual(before[a.lowerBound...], after[b.lowerBound...])
            }
            let p = CGImageSourceCopyPropertiesAtIndex(try XCTUnwrap(CGImageSourceCreateWithData(after as CFData, nil)), 0, nil) as? [String: Any]
            XCTAssertEqual((p?[kCGImagePropertyTIFFDictionary as String] as? [String: Any])?[kCGImagePropertyTIFFModel as String] as? String, "Camera 7", "\(type): the camera went too")
            if type != .png { XCTAssertEqual((p?[kCGImagePropertyExifDictionary as String] as? [String: Any])?[kCGImagePropertyExifDateTimeOriginal as String] as? String, "2026:12:24 09:30:00", "\(type): the date went too") }
            XCTAssertEqual(PlaceStrip.strip(u, isVideo: false), .none, "\(type): nothing left to take out")
        }
    }

    private func film() async throws -> URL {
        let u = folder.appendingPathComponent("clip.mov"), w = try AVAssetWriter(outputURL: u, fileType: .mov)
        let place = AVMutableMetadataItem(); place.identifier = .quickTimeMetadataLocationISO6709; place.dataType = kCMMetadataDataType_QuickTimeMetadataLocation_ISO6709 as String; place.value = "+41.6086-088.2047+186.000/" as NSString
        let make = AVMutableMetadataItem(); make.identifier = .quickTimeMetadataMake; make.dataType = kCMMetadataBaseDataType_UTF8 as String; make.value = "Tenzy" as NSString
        w.metadata = [place, make]
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: [AVVideoCodecKey: AVVideoCodecType.h264, AVVideoWidthKey: 320, AVVideoHeightKey: 240])
        let fill = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA, kCVPixelBufferWidthKey as String: 320, kCVPixelBufferHeightKey as String: 240])
        w.add(input); XCTAssertTrue(w.startWriting()); w.startSession(atSourceTime: .zero)
        for i in 0..<15 {
            while !input.isReadyForMoreMediaData { try await Task.sleep(nanoseconds: 5_000_000) }
            var b: CVPixelBuffer?; CVPixelBufferPoolCreatePixelBuffer(nil, try XCTUnwrap(fill.pixelBufferPool), &b); XCTAssertTrue(fill.append(try XCTUnwrap(b), withPresentationTime: CMTime(value: Int64(i), timescale: 15)))
        }
        input.markAsFinished(); await w.finishWriting(); return u
    }
    private func places(_ u: URL) async throws -> [String] {
        var out: [String] = []
        let a = AVURLAsset(url: u)
        for f in try await a.load(.availableMetadataFormats) { for i in try await a.loadMetadata(for: f) { if (i.identifier?.rawValue ?? "").lowercased().contains("location") || i.commonKey == .commonKeyLocation, let s = try? await i.load(.stringValue) { out.append(s) } } }
        return out
    }

    func testAVideosPlaceIsTakenOutAndTheFilmStaysAsItIs() async throws {
        let u = try await film(), before = try Data(contentsOf: u)
        let had = try await places(u); XCTAssertFalse(had.isEmpty, "the test film has no place in it")
        XCTAssertEqual(PlaceStrip.strip(u, isVideo: true), .done)
        let after = try Data(contentsOf: u); XCTAssertEqual(after.count, before.count)
        XCTAssertNil(after.range(of: Data("41.6086".utf8))); XCTAssertNil(after.range(of: Data("088.2047".utf8)))
        let now = try await places(u); XCTAssertTrue(now.filter { $0.contains("41") }.isEmpty, "\(now)")
        XCTAssertLessThan(zip(before, after).reduce(0) { $0 + ($1.0 == $1.1 ? 0 : 1) }, 200)
        let a = AVURLAsset(url: u), t = try await a.load(.duration).seconds; XCTAssertEqual(t, 1, accuracy: 0.1)
        let shot = AVAssetImageGenerator(asset: a); _ = try await shot.image(at: .zero)
    }

    func testAFolderGoesInAsAFolderAndPhotosKeepTheirKind() throws {
        let trip = folder.appendingPathComponent("Trip"), day = trip.appendingPathComponent("day 1"); try FileManager.default.createDirectory(at: day, withIntermediateDirectories: true)
        let jpg = try photo(.jpeg); try jpg.write(to: day.appendingPathComponent("a.jpg")); try Data("notes".utf8).write(to: trip.appendingPathComponent("notes.txt")); try Data("x".utf8).write(to: trip.appendingPathComponent(".DS_Store"))
        let loose = folder.appendingPathComponent("notes.txt"); try Data("other notes".utf8).write(to: loose)
        let (list, failed) = ZipMakerView.taken([trip, loose]); XCTAssertEqual(failed, 0)
        guard case .success(let p) = ZipMakerView.pack(list, name: "Trip", shrink: false, strip: true, inParts: false) else { return XCTFail("no zip") }
        XCTAssertEqual(p.count, 3); XCTAssertEqual(p.places, 1); XCTAssertEqual(p.urls.count, 1)
        XCTAssertEqual(Set(Given.Zip.names(in: p.urls[0])), ["Trip/day 1/a.jpg", "Trip/notes.txt", "notes.txt"])
        let back = try XCTUnwrap(Given.Zip.entryData(in: p.urls[0], named: "Trip/day 1/a.jpg")); XCTAssertFalse(PlaceStrip.has(back)); XCTAssertEqual(try pixels(back), try pixels(jpg))
        XCTAssertTrue(PlaceStrip.has(try Data(contentsOf: day.appendingPathComponent("a.jpg"))), "the original was changed")
        XCTAssertEqual(ZipWriter.uniquePaths(["../../etc/x", "a/b.txt", "a/b.txt"]), ["etc/x", "a/b.txt", "a/b (2).txt"])
    }

    func testTooBigForEmailBecomesSeveralZipsWithEveryFile() throws {
        var list: [ZipMakerView.Entry] = []
        for i in 0..<7 { var d = Data(count: 400_000); d.withUnsafeMutableBytes { arc4random_buf($0.baseAddress!, $0.count) }; let u = folder.appendingPathComponent("f\(i)"); try d.write(to: u); list.append(.init(name: "f\(i).bin", url: u, bytes: d.count)) }
        guard case .success(let p) = ZipMakerView.pack(list, name: "Big", shrink: false, strip: true, inParts: true, limit: 1_000_000) else { return XCTFail("no zip") }
        XCTAssertEqual(p.urls.map(\.lastPathComponent), (1...4).map { "Big \($0) of 4.zip" }); XCTAssertEqual(Set(p.urls.flatMap { Given.Zip.names(in: $0) }).count, 7)
        for u in p.urls { XCTAssertLessThan(ZipMakerView.bytes(u), 1_050_000) }
        XCTAssertEqual(ZipPrep.parts([5, 20, 5, 9], limit: 10), [[0, 2], [1], [3]], "one that's too big by itself still goes along")
    }

    // MARK: Protect

    func testSeveralPDFsGetTheSameLock() throws {
        func pdf(_ t: String) -> Data { UIGraphicsPDFRenderer(bounds: CGRect(x: 0, y: 0, width: 400, height: 500)).pdfData { c in for n in 1...2 { c.beginPage(); ("\(t) \(n)" as NSString).draw(at: CGPoint(x: 40, y: 40), withAttributes: nil) } } }
        var p = PDFSecure.Protection(); p.openPassword = "Maple-4827"; p.allowPrinting = false
        let out = PDFProtectView.same([.init(name: "Lease", data: pdf("lease")), .init(name: "Payslip", data: pdf("pay")), .init(name: "Broken", data: Data("no".utf8))], p)
        XCTAssertEqual(out.map { $0.url == nil }, [false, false, true], "a file that couldn't be protected must not look protected")
        for o in out.prefix(2) {
            let doc = try XCTUnwrap(PDFDocument(url: try XCTUnwrap(o.url))); XCTAssertTrue(doc.isLocked); XCTAssertFalse(doc.unlock(withPassword: "maple-4827")); XCTAssertTrue(doc.unlock(withPassword: "Maple-4827")); XCTAssertEqual(doc.pageCount, 2)
        }
    }

    // MARK: Medicine

    private let cal = Calendar.current
    private func at(_ back: Int, _ h: Int, _ m: Int = 0) -> Date { cal.date(bySettingHour: h, minute: m, second: 0, of: cal.date(byAdding: .day, value: -back, to: Date())!)! }

    @MainActor func testDosesAreKeptAsTheyWereTakenSkippedOrLeftOpen() {
        let store = MedStore(file: folder.appendingPathComponent("m.json"))
        var m = Med(); m.name = "Metformin"; m.dose = "1 tablet"; m.times = [TimeOfDay(hour: 8, minute: 0), TimeOfDay(hour: 20, minute: 0)]; m.start = at(20, 0); m.added = at(20, 0); m.supply = 30
        store.save(m); m = store.meds[0]
        store.setTaken(m, at: at(1, 8), true, when: at(1, 9, 40)); store.skip(m, at: at(1, 20), true); store.setTaken(m, at: at(2, 8), true, when: at(2, 8, 2))
        let y = MedReport.day(at(1, 12), meds: store.meds, log: store.log)
        XCTAssertEqual(y.map(\.state), [.taken(at(1, 9, 40)), .skipped])
        XCTAssertEqual(MedReport.day(at(2, 12), meds: store.meds, log: store.log).map(\.state), [.taken(at(2, 8, 2)), .open])
        let s = MedReport.sum(m, log: store.log, days: 3); XCTAssertEqual(s.taken, 2); XCTAssertEqual(s.skipped, 1)
        XCTAssertEqual(store.meds[0].supply, 28, "a skipped one stays in the box"); XCTAssertFalse(store.missedThisWeek().contains { $0.contains(at(1, 20).saidTime) && $0.contains(at(1, 20).formatted(Date.FormatStyle(locale: Localizer.shared.locale).weekday(.abbreviated))) }, "skipped on purpose isn't missed")
        // Read back from the file.
        let again = MedStore(file: folder.appendingPathComponent("m.json")); XCTAssertEqual(again.log.count, 3); XCTAssertTrue(again.isSkipped(m, at: at(1, 20)))
        // Other times from today on: the days before aren't called missed because of it.
        var n = store.meds[0]; n.times = [TimeOfDay(hour: 9, minute: 0)]; store.save(n)
        XCTAssertTrue(MedReport.day(at(3, 12), meds: store.meds, log: store.log).isEmpty); XCTAssertEqual(MedReport.day(at(2, 12), meds: store.meds, log: store.log).count, 1, "what was taken stays")
    }

    @MainActor func testAsNeededIsCountedAgainstThePersonsOwnLimits() {
        let store = MedStore(file: folder.appendingPathComponent("p.json"))
        var m = RxLabel.med(RxLabel.read("IBUPROFEN 200 MG TABLET\nTAKE 1 TABLET BY MOUTH EVERY 6 HOURS AS NEEDED\nDO NOT EXCEED 4 TABLETS IN 24 HOURS")!)
        XCTAssertEqual(m.pattern, .asNeeded); XCTAssertEqual(m.gapHours, 6); XCTAssertEqual(m.maxADay, 4)
        store.save(m); m = store.meds[0]
        XCTAssertNil(MedReport.early(m, taken: []))
        let now = Date(); store.took(m, at: now.addingTimeInterval(-2 * 3600))
        let why = MedReport.early(m, taken: store.taken(m), now: now); XCTAssertTrue(why?.contains("6") == true && why?.contains(now.addingTimeInterval(4 * 3600).saidTime) == true, "\(String(describing: why))")
        XCTAssertNil(MedReport.early(m, taken: store.taken(m), now: now.addingTimeInterval(5 * 3600)))
        let four = (1...4).map { now.addingTimeInterval(-Double($0) * 5.5 * 3600 - 3600) }.sorted(); XCTAssertNotNil(MedReport.early(m, taken: four, now: now), "four in a day is the most")
        XCTAssertTrue(MedSchedule.plans([m]).plans.isEmpty, "no alerts for it"); XCTAssertEqual(MedReport.since(now.addingTimeInterval(-7800), now: now), "2h 10m")
    }

    func testTheDoctorsPDFSaysWhatWasTaken() throws {
        var m = Med(); m.name = "Lisinopril"; m.dose = "10 mg"; m.times = [TimeOfDay(hour: 0, minute: 1)]; m.start = at(40, 0); m.added = at(40, 0)
        let log = (1...20).map { DoseLog(medID: m.id, scheduled: at($0, 0, 1), taken: at($0, 0, 3)) } + [DoseLog(medID: m.id, scheduled: at(21, 0, 1), taken: nil, skipped: true)]
        let d = MedReport.pdf(meds: [m], log: log, days: 30, name: "Ana Ruiz", page: CGSize(width: 612, height: 792)), doc = try XCTUnwrap(PDFDocument(data: d)), t = doc.string ?? ""
        for w in ["Medicine record", "Ana Ruiz", "Lisinopril", "10 mg", "skipped", "not marked", "Not medical advice"] { XCTAssertTrue(t.contains(w), "\(w) is missing: \(t.prefix(400))") }
        XCTAssertTrue(t.contains("20 of 29 taken") || t.contains("20 of 28 taken"), String(t.prefix(300))); XCTAssertGreaterThan(doc.pageCount, 1)
        XCTAssertGreaterThanOrEqual(t.components(separatedBy: "not marked").count - 1, 8)
    }

    // MARK: Bills

    func testMoneyIsReadTheWayItsPrinted() {
        let want: [(String, String, Double)] = [("$84.20", "$", 84.2), ("1.234,56 €", "€", 1234.56), ("€ 1.234,56", "€", 1234.56), ("R$ 89,90", "R$", 89.9), ("CHF 1'250.00", "CHF", 1250), ("₹1,29,999", "₹", 129_999), ("1 299,99 €", "€", 1299.99), ("¥12,000", "¥", 12000), ("£45", "£", 45)]
        for (t, s, v) in want {
            let found = BillMoney.all(in: "Total: \(t) by Friday"); XCTAssertEqual(found.count, 1, "\(t): \(found)")
            let m = found.first.flatMap(BillMoney.split); XCTAssertEqual(m?.sign, s, t); XCTAssertEqual(m?.value ?? 0, v, accuracy: 0.001, t)
        }
        XCTAssertTrue(BillMoney.all(in: "Room 214, 12 March 2026, tel 630 555 0100").isEmpty)
        XCTAssertEqual(BillMoney.total(["$84.20", "$15.80", "1.234,56 €"]), "1.234,56 € + $100.00"); XCTAssertEqual(BillMoney.total(["€40", "€2"]), "€42")
        let de = SortedEngine.basicParse("Stadtwerke Köln\nRechnung Nr. 88123\nRechnungsbetrag: 1.234,56 €\nZahlbar bis 15.01.2027")
        XCTAssertEqual(de.amount.flatMap(BillMoney.split)?.value ?? 0, 1234.56, accuracy: 0.001); XCTAssertEqual(de.due.map { cal.dateComponents([.year, .month, .day], from: $0) }, DateComponents(year: 2027, month: 1, day: 15))
    }

    func testABillThatComesBackPutsTheNextOneInTheList() throws {
        func day(_ y: Int, _ m: Int, _ d: Int) -> Date { cal.date(from: DateComponents(year: y, month: m, day: d))! }
        let feb = try XCTUnwrap(SortedLetters.Repeats.monthly.next(after: day(2027, 1, 31), day: 31)); XCTAssertEqual(feb, day(2027, 2, 28)); XCTAssertEqual(SortedLetters.Repeats.monthly.next(after: feb, day: 31), day(2027, 3, 31), "the 31st comes back")
        XCTAssertEqual(SortedLetters.Repeats.yearly.next(after: day(2028, 2, 29), day: 29), day(2029, 2, 28)); XCTAssertEqual(SortedLetters.Repeats.weekly.next(after: day(2026, 12, 28), day: 28), day(2027, 1, 4))
        XCTAssertEqual(SortedLetters.rhythm(in: "Your monthly statement"), .monthly); XCTAssertEqual(SortedLetters.rhythm(in: "Billed quarterly"), .quarterly); XCTAssertNil(SortedLetters.rhythm(in: "Your appointment on Monday"))
    }
    @MainActor func testTickingARepeatingBill() {
        let store = SortedStore(file: folder.appendingPathComponent("s.json")), due = cal.date(byAdding: .day, value: 3, to: cal.startOfDay(for: Date()))!
        var i = SortedLetters.Item(kind: "Bill", title: "Rent", amount: "$950", due: due, summary: "", remindDays: 1); i.repeats = .monthly
        store.save(i); store.toggleDone(store.items[0])
        XCTAssertEqual(store.items.count, 2); let next = store.items.first { !$0.done }; XCTAssertEqual(next?.amount, "$950"); XCTAssertEqual(next?.remindDays, 1); XCTAssertEqual(next?.due, SortedLetters.Repeats.monthly.next(after: due, day: cal.component(.day, from: due)))
        store.toggleDone(store.items.first { $0.done }!); XCTAssertEqual(store.items.count, 1, "ticked by mistake: the next one goes again")
        XCTAssertEqual(SortedStore(file: folder.appendingPathComponent("s.json")).items.count, 1)
    }
    func testTheLetterItselfIsKept() throws {
        let img = UIGraphicsImageRenderer(size: CGSize(width: 300, height: 400)).image { c in UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 300, height: 400)) }
        let n = try XCTUnwrap(SortedLetters.keepPages([img, img])), u = SortedLetters.folder.appendingPathComponent(n); defer { try? FileManager.default.removeItem(at: u) }
        XCTAssertEqual(PDFDocument(url: u)?.pageCount, 2)
    }

    // MARK: Text Studio

    func testWhatFixChangedIsShownAndCanBePutBack() {
        let old = "teh meeting with Priya is tomorow\nat 3", new = "The meeting with Prior is tomorrow\nat 3"
        var p = TextCompare.pieces(old, new)
        XCTAssertEqual(TextCompare.text(p), new); XCTAssertEqual(p.filter(\.changed).map { $0.was.trimmingCharacters(in: .whitespacesAndNewlines) }, ["teh", "Priya", "tomorow"])
        let i = p.firstIndex { $0.was.hasPrefix("Priya") }!; p[i].now = p[i].was; XCTAssertEqual(TextCompare.text(p), "The meeting with Priya is tomorrow\nat 3")
        XCTAssertFalse(TextCompare.pieces("same words", "same words").contains(where: \.changed)); XCTAssertEqual(TextCompare.text(TextCompare.pieces("", "new text")), "new text")
    }
    func testAFactLeftOutIsPointedOut() {
        let old = "Hi Ana, the plumber comes Friday at 3 pm, it costs $1,200 and the code is 4471. See https://example.com/job"
        XCTAssertTrue(TextCompare.lost(from: old, in: "Plumber: Friday, 3pm, $1200, code 4471, https://example.com/job, Ana").isEmpty, "\(TextCompare.lost(from: old, in: "Plumber: Friday, 3pm, $1200, code 4471, https://example.com/job, Ana"))")
        let lost = TextCompare.lost(from: old, in: "The plumber comes soon and costs $1,200."); XCTAssertTrue(lost.contains("4471") && lost.contains("Friday") && lost.contains { $0.contains("3") }, "\(lost)"); XCTAssertFalse(lost.contains { $0.contains("200") })
    }
    @MainActor func testSlipsAnEverydaySpellCheckMisses() {
        for (a, b) in [("I could of gone", "I could have gone"), ("The the car", "The car"), ("your going to be late", "you're going to be late"), ("its been fun", "it's been fun"), ("this is better then that", "this is better than that"), ("an user and a apple", "a user and an apple"), ("alot of work", "a lot of work")] { XCTAssertEqual(TextCompare.slipsFixed(a).text, b) }
        for ok in ["He had had enough", "The dog wagged its tail", "your car is ready", "They put their coats there", "I gave her her book", "a used car", "He was very very tired", "an hour"] { XCTAssertEqual(TextCompare.slipsFixed(ok).text, ok) }
        let r = TextStudioView.builtIn("teh car could of been fixed, call me at jo@example.com", .fix); XCTAssertEqual(r?.text, "The car could have been fixed, call me at jo@example.com")
    }

    // MARK: Contacts

    func testNamesNumbersAndAddressesAreTidied() {
        func fix(_ c: ContactTidy.Card) -> [String] { ContactTidy.fixes(c, region: "US").map { "\($0.kind.rawValue): \($0.now)" } }
        XCTAssertEqual(fix(.init(given: "MARY-ANNE", family: "O'BRIEN")), ["name: Mary-Anne O'Brien"]); XCTAssertEqual(fix(.init(given: "jan", family: "van der berg")), ["name: Jan van der Berg"]); XCTAssertEqual(ContactTidy.nice("RONALD MCDONALD III"), "Ronald McDonald III")
        XCTAssertEqual(fix(.init(given: "Smith, John")), ["name: John Smith"]); XCTAssertEqual(fix(.init(given: "Acme, Inc")), [], "a company isn't a person"); XCTAssertEqual(fix(.init(given: "AJ")), []); XCTAssertEqual(fix(.init(given: "李", family: "小龍")), [])
        XCTAssertEqual(fix(.init(given: "Ana", family: "Ruiz", emails: ["ana.ruiz@gmial.com", "ana@work.org"])), ["email: ana.ruiz@gmail.com"]); XCTAssertEqual(fix(.init(emails: ["john.smith@example.com"])), ["name: John Smith"]); XCTAssertEqual(fix(.init(emails: ["info@example.com"])), [])
        XCTAssertEqual(fix(.init(given: "Ana", numbers: ["(630) 555-0100", "+1 630 555 0100"])), ["number: +1 630 555 0100"]); XCTAssertEqual(fix(.init(given: "Ana", numbers: ["(630) 555-0100"])).count, 1, "the country code is offered"); XCTAssertEqual(fix(.init(given: "Bank", numbers: ["22000", "+44 20 7946 0000"])), [])
        XCTAssertFalse(ContactTidy.same("630 555 0100", "630 555 0100,4")); XCTAssertFalse(ContactTidy.same("630 555 0100", "312 555 0100")); XCTAssertTrue(ContactTidy.same("07700 900123", "+44 7700 900123"))
    }
    func testTheMergedCardIsShownAsItWillBe() {
        let a = CNMutableContact(), b = CNMutableContact()
        a.givenName = "JOHN"; a.familyName = "SMITH"; a.phoneNumbers = [CNLabeledValue(label: CNLabelPhoneNumberMobile, value: CNPhoneNumber(stringValue: "630-555-0100"))]; a.emailAddresses = [CNLabeledValue(label: CNLabelHome, value: "John@example.com")]
        b.givenName = "John"; b.familyName = "Smith"; b.organizationName = "Acme"; b.phoneNumbers = [CNLabeledValue(label: CNLabelWork, value: CNPhoneNumber(stringValue: "+1 (630) 555-0100")), CNLabeledValue(label: CNLabelWork, value: CNPhoneNumber(stringValue: "312-555-0111"))]; b.emailAddresses = [CNLabeledValue(label: CNLabelWork, value: "john@example.com")]
        let m = ContactsEngine.joined([a, b]), s = ContactsEngine.shown(m, of: [a, b])
        XCTAssertEqual(m.givenName, "John"); XCTAssertEqual(m.phoneNumbers.map(\.value.stringValue), ["+1 (630) 555-0100", "312-555-0111"]); XCTAssertEqual(m.emailAddresses.count, 1)
        XCTAssertEqual(s.names, ["John Smith", "JOHN SMITH"]); XCTAssertEqual(s.company, "Acme"); XCTAssertEqual(ContactsEngine.joined([a, b], name: "JOHN SMITH").familyName, "SMITH", "the picked name wins")
    }
    func testTidyingARealContactAndPuttingItBack() throws {
        guard ContactsEngine.authorized() else { throw XCTSkip("no access to contacts on this simulator") }
        let store = CNContactStore(), c = CNMutableContact(); c.givenName = "WOWTEST"; c.familyName = "MCGREGOR"; c.phoneNumbers = [CNLabeledValue(label: CNLabelWork, value: CNPhoneNumber(stringValue: "630-555-0177"))]
        let add = CNSaveRequest(); add.add(c, toContainerWithIdentifier: nil); try store.execute(add); let id = c.identifier
        defer { if let x = try? store.unifiedContact(withIdentifier: id, keysToFetch: []).mutableCopy() as? CNMutableContact { let r = CNSaveRequest(); r.delete(x); try? store.execute(r) } }
        let f = ContactTidy.scan(region: "US").filter { $0.contact == id }; XCTAssertEqual(Set(f.map(\.kind)), [.name, .code])
        let now = ContactTidy.merged(f, onto: ContactTidy.Card(id: id, given: "WOWTEST", family: "MCGREGOR", numbers: ["630-555-0177"])), r = ContactTidy.write([now]); XCTAssertEqual(r.failed, 0)
        let keys = [CNContactGivenNameKey, CNContactFamilyNameKey, CNContactPhoneNumbersKey].map { $0 as CNKeyDescriptor }
        var x = try store.unifiedContact(withIdentifier: id, keysToFetch: keys); XCTAssertEqual(x.familyName, "McGregor"); XCTAssertTrue(x.phoneNumbers[0].value.stringValue.hasPrefix("+1")); XCTAssertEqual(x.phoneNumbers[0].label, CNLabelWork, "its label went")
        XCTAssertEqual(ContactTidy.write(r.before).failed, 0); x = try store.unifiedContact(withIdentifier: id, keysToFetch: keys); XCTAssertEqual(x.familyName, "MCGREGOR"); XCTAssertEqual(x.phoneNumbers[0].value.stringValue, "630-555-0177")
    }
}
