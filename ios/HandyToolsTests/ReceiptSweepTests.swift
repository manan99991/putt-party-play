import XCTest
@testable import HandyTools

/// 22 Dec, Manan's iPhone: "Looking at photo 1 of 25" for 33 seconds with an empty bar, over a minute in all, and nothing found.
/// Made-up photos stand in for his library, so iCloud can be made never to answer.
final class ReceiptSweepTests: XCTestCase {
    override func tearDown() { Deadline.hanging = []; Deadline.Pause.shared.clear() }

    private static func paper(_ lines: [String]) -> UIImage {
        let f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: 1000, height: 1500), format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 1000, height: 1500))
            for (i, l) in lines.enumerated() { (l as NSString).draw(at: CGPoint(x: 90, y: 100 + CGFloat(i) * 92), withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 42, weight: .medium), .foregroundColor: UIColor.black]) }
        }
    }
    static func receipt(_ shop: String, _ total: String) -> UIImage {
        paper([shop, "1420 Ogden Ave, Naperville IL", "12/20/2026  12:41 PM", "", "Dinner            \(total)", "", "SUBTOTAL          \(total)", "TAX                 0.00", "TOTAL             \(total)", "", "VISA ****4821     \(total)", "THANK YOU"])
    }
    private static let shops = [("HARBOUR GRILL", "31.40"), ("PINE HARDWARE", "18.75"), ("LAKESIDE HOTEL", "100.45")]
    private static let pictures = shops.map { receipt($0.0, $0.1) }, scene = SampleAssets.photo()

    private func small(_ i: UIImage, _ side: CGFloat) -> UIImage { i.resized(maxDimension: side) }
    /// 25 photos, three of them receipts. `cloud` ones are only in iCloud, which never answers.
    private func library(cloud: Set<Int> = []) -> [SweepPhoto] {
        (0..<25).map { i in
            let img = i % 8 == 1 && i < 24 ? Self.pictures[i / 8] : Self.scene, away = cloud.contains(i)
            nonisolated(unsafe) let pic = img
            return SweepPhoto(id: "p\(i)", modified: 1, taken: Date(), saved: Date(), screenshot: false) { side, net, _ in
                if away { if net { try? await Task.sleep(for: .seconds(3600)); return .failed }; return .cloudOnly }
                return .image(pic.resized(maxDimension: side))
            }
        }
    }
    /// What the person sees, with when: a change is a whole percent or other words.
    private final class Seen: @unchecked Sendable {
        let lock = NSLock(), start = Date(); private var last = Date(), shown = "", gap = 0.0, first: Double?, finds: [(Double, String)] = []
        func bar(_ f: Double, _ w: String) { lock.lock(); defer { lock.unlock() }; let now = "\(Int(f * 100)) \(w)"; if now != shown { let t = Date(); gap = max(gap, t.timeIntervalSince(last)); last = t; shown = now; if first == nil { first = t.timeIntervalSince(start) } } }
        func find(_ e: SmartReceipts.Entry) { lock.lock(); finds.append((Date().timeIntervalSince(start), e.merchant)); lock.unlock() }
        var result: (first: Double, gap: Double, finds: [(Double, String)], took: Double) { lock.lock(); defer { lock.unlock() }; return (first ?? 99, max(gap, Date().timeIntervalSince(last)), finds, Date().timeIntervalSince(start)) }
    }
    private func run(_ photos: [SweepPhoto], reads: SmartReceipts.ReadCache = .init(nil), limits: PhotoSweep.Limits = .init(), cache: [String: PhotoFinder.Seen] = [:]) async -> (SmartReceipts.Found, (first: Double, gap: Double, finds: [(Double, String)], took: Double)) {
        let s = Seen(), r = await SmartReceipts.gather(photos, pdfs: [], limits: limits, cache: cache, reads: reads, found: { s.find($0) }, progress: { s.bar($0, $1) })
        let v = s.result; print("DIAG| sweep took \(String(format: "%.1f", v.took)) s, first sign \(String(format: "%.2f", v.first)) s, longest still \(String(format: "%.1f", v.gap)) s, finds \(v.finds.map { "\($0.1) at \(String(format: "%.1f", $0.0))" }), still in iCloud \(r.inCloud.count)")
        return (r, v)
    }

    func testTwentyFivePhotosOnThePhoneInTenSeconds() async {
        for (n, i) in [("photo", Self.scene), ("receipt", Self.pictures[0])] {   // where the time goes, one at a time
            let t = Date(), s = await PhotoFinder.look(at: i.resized(maxDimension: 720), modified: 1, screenshot: false, sharper: { _ in nil }), a = Date(); _ = await OffPool.run { ChainText.documentText(i) }; let b = Date()
            print("DIAG| one \(n): look \(String(format: "%.2f", a.timeIntervalSince(t))) s (\(s?.labels.count ?? -1) labels, \(s?.text.count ?? -1) letters), read in full \(String(format: "%.2f", b.timeIntervalSince(a))) s")
        }
        let (r, v) = await run(library())
        XCTAssertEqual(Set(r.entries.compactMap(\.total)), [31.40, 18.75, 100.45]); XCTAssertEqual(r.inCloud, [])
        XCTAssertLessThan(v.first, 1, "nothing on the bar for a second"); XCTAssertLessThan(v.took, 10); XCTAssertLessThan(v.gap, 5); XCTAssertLessThan(v.finds.first?.0 ?? 99, v.took - 0.3, "the first find waited for the last photo")
    }
    func testWhenICloudNeverAnswersTheOnesOnThePhoneStillComeFirst() async {
        let (r, v) = await run(library(cloud: [0, 2, 3, 4, 5]))        // the first in line are away, as on his phone
        XCTAssertEqual(r.entries.count, 3); XCTAssertEqual(Set(r.inCloud), ["p0", "p2", "p3", "p4", "p5"]); XCTAssertTrue(v.finds.allSatisfy { $0.0 < 10 }, "a find waited for iCloud: \(v.finds)")
        XCTAssertLessThan(v.first, 1); XCTAssertLessThan(v.gap, 5); XCTAssertLessThan(v.took, 25)
    }
    func testWhenEveryPhotoIsInICloudAndNoneCome() async {
        let (r, v) = await run(library(cloud: Set(0..<25)))
        XCTAssertEqual(r.inCloud.count, 25, "a photo was forgotten"); XCTAssertTrue(r.entries.isEmpty); XCTAssertLessThan(v.first, 1); XCTAssertLessThan(v.gap, 5, "the bar stood still"); XCTAssertLessThan(v.took, 30)
    }
    func testTheSecondRunIsInstant() async {
        let reads = SmartReceipts.ReadCache(nil), all = library(), bar = LiveBar(total: 25) { _, _ in }
        let known = await PhotoSweep.look(all, cache: [:], bar: bar).cache; bar.finish(); _ = await run(all, reads: reads, cache: known)
        let (r, v) = await run(all, reads: reads, cache: known); XCTAssertEqual(r.entries.count, 3); XCTAssertLessThan(v.took, 1)
    }
    func testStopEndsItAtOnce() async throws {
        let photos = library(cloud: Set(0..<25)), t = Task { await SmartReceipts.gather(photos, pdfs: [], cache: [:], reads: .init(nil)) }
        try await Task.sleep(for: .seconds(2)); let at = Date(); t.cancel(); _ = await t.value; XCTAssertLessThan(Date().timeIntervalSince(at), 1, "Stop waited for iCloud")
    }
    /// Vision, or Apple Intelligence, never answers: the run still ends, with the bar moving.
    func testAReaderThatNeverAnswersIsLeftBehind() async {
        Deadline.hanging = [.intelligence]; let (a, va) = await run(library()); XCTAssertEqual(Set(a.entries.compactMap(\.total)), [31.40, 18.75, 100.45], "the rules should read what the model doesn't"); XCTAssertLessThan(va.gap, 5); XCTAssertEqual(va.finds.count, 3); XCTAssertTrue(va.finds.allSatisfy { $0.0 < 5 }, "a receipt waited for the model: \(va.finds)")
        Deadline.hanging = [.vision]; let reads = SmartReceipts.ReadCache(nil), (b, vb) = await run(library(), reads: reads); XCTAssertTrue(b.entries.isEmpty); XCTAssertEqual(b.unread.count, 25, "photos nobody read were passed off as no receipts"); XCTAssertLessThan(vb.gap, 5); XCTAssertLessThan(vb.took, 13)
        // Try again, once it answers: nothing was remembered as "not a receipt".
        Deadline.hanging = []; let (c, _) = await run(library(), reads: reads); XCTAssertEqual(c.entries.count, 3)
    }
    func testADeadlineAnswersWhateverHangs() async {
        for what in Deadline.Slow.allCases { Deadline.hanging = [what]; let t = Date(), r = await Deadline.wait(for: what, 0.5) { 1 }; XCTAssertNil(r); XCTAssertLessThan(Date().timeIntervalSince(t), 1.5, what.rawValue); Deadline.hanging = []; let ok = await Deadline.wait(for: what) { 1 }; XCTAssertEqual(ok, 1) }
    }

    // MARK: what was dealt with, and the words

    private func entry(_ id: String, _ shop: String, _ total: Double, looks: UInt64? = nil, tax: Double? = nil) -> SmartReceipts.Entry {
        var r = DataGrab.Receipt(); r.merchant = shop; r.total = total; r.tax = tax; r.currency = "$"
        var e = SmartReceipts.Entry(id: id, from: "Photo", taken: Date(), receipt: r); e.looks = looks; return e
    }
    func testAddedOrSkippedNeverComesBack() {
        let a = ExpenseCheck.look(of: Self.pictures[0]), again = ExpenseCheck.look(of: Self.pictures[0].resized(maxDimension: 640)), other = ExpenseCheck.look(of: Self.scene)
        XCTAssertTrue(ExpenseCheck.alike(a, again), "\((a ^ again).nonzeroBitCount) bits apart"); XCTAssertFalse(ExpenseCheck.alike(a, other), "\((a ^ other).nonzeroBitCount) bits apart")
        var d = SmartReceipts.Dealt(); d.add(entry("x", "Harbour Grill", 31.4, looks: a))
        XCTAssertTrue(d.knows(entry("x", "", 9))); XCTAssertTrue(d.knows(entry("y", "Shop Name", 31.4, looks: again)), "the same picture saved again came back under another name")
        XCTAssertFalse(d.knows(entry("z", "Harbour Grill", 44, looks: again)), "another receipt from the same roll was refused"); XCTAssertFalse(d.knows(entry("w", "Harbour Grill", 31.4, looks: other)))
    }
    func testAWindowNeverLosesAnOlderReceipt() {
        let now = Date(); XCTAssertEqual(SmartRuns.receiptWindow(lastRun: nil, now: now).duration, 7 * 86_400, accuracy: 1)
        XCTAssertEqual(SmartRuns.receiptWindow(lastRun: now.addingTimeInterval(-5 * 86_400), now: now).duration, 5 * 86_400 + 3600, accuracy: 1, "five days without Tenzy lost three and a half")
    }
    func testNoAutorunSaysTodayOfThingsThatWait() throws {
        for k in SmartRuns.Kind.allCases { XCTAssertNil((k.title + " " + k.line).range(of: "today|24 hours", options: [.regularExpression, .caseInsensitive]), k.title) }
        XCTAssertEqual(SmartRuns.Kind.receipts.title, "New receipts into my expense sheet")
        let all = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: XCTUnwrap(Bundle.main.url(forResource: "translations", withExtension: "json")))) as? [String: [String: String]])
        for w in SmartRuns.Kind.allCases.flatMap({ [$0.title, $0.line] }) + ["Receipts waiting", "receipt waiting", "receipts waiting", "%d photos are still in iCloud.", "Try them", "Photo taken %1$@, saved to your phone %2$@", "receipt waiting to go into your expense sheet.", "receipts waiting to go into your expense sheet.", "Tap and Tenzy looks for receipts that aren't in your expense sheet yet."] {
            XCTAssertEqual(all[w]?.filter { !$0.value.isEmpty }.count, 8, "not in every language: \(w)")
        }
    }

    // MARK: his sheet

    private let his = "Date,Merchant,Total,Tax,Currency,Payment,Category,Receipt #,From\n2026-12-20,Hotel,100.45,58.50,$,,Lodging,,Photo\n,Shop Name,100.45,58.50,$,,Other,,Photo\n,Hotel,100.45,58.50,$,,Lodging,,Screenshot"
    func testHisSheetHoldsOneReceiptNotThree() {
        XCTAssertEqual(ExpenseCheck.repeats(in: his), [2, 3]); let clean = ExpenseCheck.without([2, 3], in: his); XCTAssertEqual(SheetsView.total(clean.components(separatedBy: "\n")), "100.45"); XCTAssertTrue(clean.contains("2026-12-20,Hotel"))
        let file = "Test \(UUID().uuidString.prefix(6)).csv"; defer { RunningList.delete(file) }
        XCTAssertTrue(RunningList.write(file, his)); XCTAssertEqual(RunningList.all().first { $0.file == file }?.repeats, 2)
        XCTAssertEqual(RunningList.removeRepeats(file), 2); XCTAssertEqual(RunningList.rowCount(RunningList.read(file)), 1); XCTAssertTrue(RunningList.canPutBack(file))
        RunningList.write(file, RunningList.read(file) + "\n2026-12-21,Shell,40.00,2.00,$,,Fuel,,Photo"); XCTAssertTrue(RunningList.putBack(file)); XCTAssertEqual(RunningList.rowCount(RunningList.read(file)), 4, "undo lost a row added since"); XCTAssertFalse(RunningList.canPutBack(file))
    }
    func testDifferentReceiptsAreNotCalledTheSame() {
        let h = "Date,Merchant,Total,Tax,Currency,Payment,Category,Receipt #,From\n"
        XCTAssertEqual(ExpenseCheck.repeats(in: h + "2026-12-20,Parking North,5.00,,$,,,,Photo\n2026-12-20,Joe's Coffee,5.00,,$,,,,Photo\n2026-12-21,Parking North,5.00,,$,,,,Photo\n2026-12-21,Parking North,5.00,,$,,,A-12,Photo\n2026-12-21,Parking North,5.00,,$,,,A-13,Photo"), [3])
    }
    func testASecondReadingUnderAnotherNameIsNotAddedAgain() {
        let one = RunningList.merged(existing: "", incoming: "Date,Merchant,Total,Tax,Currency\n2026-12-20,Hotel,64.20,5.20,$")
        let two = RunningList.merged(existing: one, incoming: "Date,Merchant,Total,Tax,Currency\n,Shop Name,64.20,5.20,$"), three = RunningList.merged(existing: two, incoming: "Date,Merchant,Total,Tax,Currency\n2026-12-20,Lakeside,64.20,5.20,$")
        XCTAssertEqual(RunningList.rowCount(three), 1, three)
        // Never a blank date, never a form's own words.
        let new = RunningList.merged(existing: one, incoming: "Date,Merchant,Total,Tax,Currency\n,Store Name,12.00,1.00,$", today: day("2026-12-22")); XCTAssertTrue(new.hasSuffix("2026-12-22,,12.00,1.00,$"), new)
    }
    private func day(_ s: String) -> Date { let f = DateFormatter(); f.locale = Locale(identifier: "en_US_POSIX"); f.dateFormat = "yyyy-MM-dd"; return f.date(from: s)! }
    func testATaxThatCantBeRightIsHeldBack() {
        let e = entry("a", "Hotel", 100.45, tax: 58.5); XCTAssertFalse(e.ready); XCTAssertTrue(e.unsure.contains("tax")); var ok = e; ok.tax = 8.5; ok.recheck(); XCTAssertTrue(ok.ready)
        XCTAssertFalse(ExpenseCheck.taxImpossible(27, total: 127), "Hungary"); XCTAssertTrue(ExpenseCheck.taxImpossible(12, total: 12)); XCTAssertFalse(ExpenseCheck.taxImpossible(nil, total: 5))
        for w in ["Shop Name", "STORE NAME", "Your Company", "nom du magasin", "Receipt", "店名"] { XCTAssertTrue(ExpenseCheck.isPlaceholder(w), w) }
        for w in ["Hotel", "The Shop on Main", "Nameless Coffee", "Total Wine"] { XCTAssertFalse(ExpenseCheck.isPlaceholder(w), w) }
        XCTAssertEqual(SmartReceipts.deduped([entry("a", "Hotel", 64.2, tax: 5.2), entry("b", "Shop Name", 64.2, tax: 5.2), entry("c", "Cafe", 64.2, tax: 4)]).count, 2)
    }
}
