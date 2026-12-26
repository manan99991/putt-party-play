import XCTest
import PDFKit
import Vision
@testable import HandyTools

/// Receipts as they're printed in twelve countries, and the faults Android's fresh-eyes tester found (23 Dec).
@MainActor final class WorldReceiptsTests: XCTestCase {
    private func day(_ y: Int, _ m: Int, _ d: Int) -> DateComponents { DateComponents(year: y, month: m, day: d) }
    private func check(_ name: String, _ text: String, shop: String, total: Double, tax: Double?, date: (Int, Int, Int), money: String, file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertTrue(DataGrab.looksLikeReceipt(text), "\(name): not seen as a receipt", file: file, line: line)
        let r = DataGrab.receipt(text), c = r.date.map { Calendar.current.dateComponents([.year, .month, .day], from: $0) }
        print("AUDIT| \(name): \(r.merchant) | \(r.total ?? -1) | tax \(r.tax ?? -1) | \(c.map { "\($0.year!)-\($0.month!)-\($0.day!)" } ?? "no date") | \(r.currency) | \(DataGrab.check(r) ?? "agrees") | \(r.items.map(\.0))")
        XCTAssertTrue(r.merchant.localizedCaseInsensitiveContains(shop), "\(name): shop \(r.merchant)", file: file, line: line)
        XCTAssertEqual(r.total ?? 0, total, accuracy: 0.001, "\(name): total", file: file, line: line)
        if let tax { XCTAssertEqual(r.tax ?? 0, tax, accuracy: 0.001, "\(name): tax", file: file, line: line) }
        XCTAssertEqual(c?.year, date.0, name, file: file, line: line); XCTAssertEqual(c?.month, date.1, "\(name): month", file: file, line: line); XCTAssertEqual(c?.day, date.2, "\(name): day", file: file, line: line)
        XCTAssertEqual(r.currency.trimmingCharacters(in: .whitespaces), money, name, file: file, line: line)
        XCTAssertNil(DataGrab.check(r), "\(name): \(DataGrab.check(r) ?? "")", file: file, line: line)
    }

    func testReceiptsFromTwelveCountries() {
        check("Germany", "Bäckerei Lindenhof\nHauptstraße 12\nKASSENBON\nDatum: 05.12.2026  10:14\nRoggenbrot  4,20\nBrezel  1,10\nKaffee  3,40\nSUMME EUR  8,70\nBar  10,00\nRückgeld  1,30\ninkl. 7% MwSt  0,57", shop: "Lindenhof", total: 8.70, tax: 0.57, date: (2026, 12, 5), money: "€")
        check("France", "BOULANGERIE DU PARC\nTicket de caisse\nLe 05/12/2026\nBaguette  1,30\nTarte aux pommes  1 012,50\nTotal TTC  1 013,80 €\ndont TVA 5,5%  52,85\nCarte bancaire  1 013,80", shop: "BOULANGERIE", total: 1013.80, tax: 52.85, date: (2026, 12, 5), money: "€")
        check("Spain", "Mercado La Oliva\nFactura simplificada\nFecha: 05/12/2026\nPan  1,20\nQueso  6,30\nTotal a pagar  7,50 €\nIVA incluido 10%  0,68\nEfectivo  10,00\nCambio  2,50", shop: "Oliva", total: 7.50, tax: nil, date: (2026, 12, 5), money: "€")
        check("Italy", "Trattoria Il Ponte\nDOCUMENTO COMMERCIALE\n05/12/2026 21:03\nRisotto  14,00\nAcqua  2,50\nTotale complessivo  16,50\ndi cui IVA  1,50\nPagamento elettronico  16,50\nEUR", shop: "Ponte", total: 16.50, tax: 1.50, date: (2026, 12, 5), money: "€")
        check("Brazil", "Padaria Boa Vista\nCupom fiscal\nData: 05/12/2026\nPão francês  8,90\nSuco  12,00\nValor total R$ 20,90\nDinheiro  50,00\nTroco  29,10", shop: "Boa Vista", total: 20.90, tax: nil, date: (2026, 12, 5), money: "R$")
        check("India", "Annapurna Stores\nGSTIN 27ABCDE1234F1Z5\nDate: 05/12/2026\nBasmati rice  ₹480.00\nGhee  ₹535.00\nSubtotal  ₹1,015.00\nCGST 2.5%  ₹25.38\nSGST 2.5%  ₹25.38\nTotal  ₹1,065.76", shop: "Annapurna", total: 1065.76, tax: 50.76, date: (2026, 12, 5), money: "₹")
        check("India in Hindi", "शर्मा किराना स्टोर\nरसीद\nदिनांक: 05/12/2026\nचावल  ₹400.00\nदाल  ₹240.00\nकुल  ₹640.00\nनकद  ₹700.00\nवापसी  ₹60.00", shop: "शर्मा", total: 640, tax: nil, date: (2026, 12, 5), money: "₹")
        check("Japan", "さくら書店\n領収書\n2026年12月05日\nノート  ¥380\nペン  ¥600\n合計  ¥980\n内消費税等  ¥89\nお預り  ¥1,000\nお釣り  ¥20", shop: "さくら書店", total: 980, tax: 89, date: (2026, 12, 5), money: "¥")
        check("China", "春风超市\n购物小票\n日期: 2026-12-05\n牛奶  12.50\n面包  8.00\n合计  ¥20.50\n微信支付  20.50", shop: "春风超市", total: 20.50, tax: nil, date: (2026, 12, 5), money: "¥")
        check("United Kingdom", "Harbour Tea Rooms\nVAT No 123 4567 89\n05/12/2026\nCream tea  £9.50\nScone  £3.25\nTotal  £12.75\nCard  £12.75", shop: "Harbour", total: 12.75, tax: nil, date: (2026, 12, 5), money: "£")
        check("Switzerland", "Café Seeblick\nQuittung\nDatum 05.12.2026\nFondue  1'020.00\nTee  6.50\nTotal CHF  1'026.50\nMwSt 8.1%  76.92", shop: "Seeblick", total: 1026.50, tax: 76.92, date: (2026, 12, 5), money: "CHF")
        check("United States", "Prairie Diner\n12/05/2026\nPancakes  $9.00\nCoffee  $3.00\nSubtotal  $12.00\nTax  $0.96\nTip  $2.00\nTotal  $14.96", shop: "Prairie", total: 14.96, tax: 0.96, date: (2026, 12, 5), money: "$")
    }

    // MARK: the rupee sign

    private func bill(_ a: String, _ b: String, _ sub: String, _ c: String, _ total: String) -> String { "Annapurna Stores\nGSTIN 27ABCDE1234F1Z5\nDate: 05/12/2026\nBasmati rice  \(a)\nGhee  \(b)\nSubtotal  \(sub)\nCGST 2.5%  \(c)\nSGST 2.5%  \(c)\nTotal  \(total)" }
    func testARupeeSignReadAsALetterOrASevenNeverChangesTheMoney() {
        for t in [bill("F480.00", "F535.00", "F1,015.00", "F25.38", "F1,065.76"), bill("7480.00", "7535.00", "71,015.00", "725.38", "71,065.76"), bill("₹480.00", "₹535.00", "₹1,015.00", "₹25.38", "71,065.76"),
                  bill("₹480.00", "₹535.00", "₹1, 015.00", "₹25.38", "₹1, 065.76"), bill("Rs. 480.00", "Rs. 535.00", "Rs. 1,015.00", "Rs. 25.38", "Rs. 1,065.76"), bill("480.00", "535.00", "1,015.00", "25.38", "₹ 1,065.76")] {
            let r = DataGrab.receipt(t); XCTAssertEqual(r.total ?? 0, 1065.76, accuracy: 0.001, t); XCTAssertNil(DataGrab.entryProblems(r).block, t)
        }
        XCTAssertEqual(DataGrab.receipt("Annapurna Stores\nGSTIN 27ABCDE1234F1Z5\nRice  7400.00\nDal  7240.00\nTotal  7640.00").total ?? 0, 640, accuracy: 0.001)
        XCTAssertEqual(DataGrab.receipt("Annapurna Jewels\nGSTIN 27ABCDE1234F1Z5\nGold ring  ₹1,06,500.00\nBox  ₹76.00\nTotal  ₹1,06,576.00").total ?? 0, 106_576, accuracy: 0.001, "lakhs")
        // Really seven thousand: the lines bear it out, so nothing is taken away.
        let real = DataGrab.receipt("Annapurna Stores\nGSTIN 27ABCDE1234F1Z5\nLamp  7000.00\nBulb  640.00\nTotal  7640.00"); XCTAssertEqual(real.total ?? 0, 7640, accuracy: 0.001)
        // With a comma after the 7 there's no question: a sign never has one.
        let sure = DataGrab.receipt("Annapurna Stores\nGSTIN 27ABCDE1234F1Z5\nLamp  7,000.00\nBulb  640.00\nTotal  7,640.00"); XCTAssertEqual(sure.total ?? 0, 7640, accuracy: 0.001); XCTAssertNil(DataGrab.check(sure))
        // The sign read as a 1, and numbers pulled apart, as Android's reader gave them for these photos.
        XCTAssertEqual(DataGrab.receipt("KRISHNA MEDICALS\nGSTIN 24AAKFK4321B1ZQ\nVitamin D3  1340.00\nCough syrup  ₹118.50\nBP monitor  12,190.00\nTotal  12,648.50").total ?? 0, 2648.5, accuracy: 0.001)
        XCTAssertEqual(DataGrab.receipt("ELEKTRO BRANDT\nWaschmaschine WX8  €949,00\nAnschluss-Set  €27,76\nLieferung  €89,00\nGesamtbetrag  €l.065, 76\nenth. MwSt 19%  €170, 16").total ?? 0, 1065.76, accuracy: 0.001)
        // No line names a total: the lines are added up, and that's said, never taken for granted.
        let none = DataGrab.receipt("Prairie Diner\nPancakes  9.00\nCoffee  3.00\nCash  20.00"); XCTAssertEqual(none.total ?? 0, 12, accuracy: 0.001); XCTAssertNotNil(DataGrab.entryProblems(none).block)
        // Nothing to compare it with: kept as read, and never added without a look.
        let alone = DataGrab.receipt("Annapurna Stores\nGSTIN 27ABCDE1234F1Z5\nTotal  7640.00\nCash"); XCTAssertTrue(alone.doubt); XCTAssertTrue(DataGrab.entryProblems(alone).block?.contains("Check this total") ?? false)
    }
    func testATotalItsLinesDontBearOutIsNotAddedUnseen() async {
        let wrong = "Prairie Diner\n12/05/2026\nPancakes  9.00\nCoffee  3.00\nSubtotal  1,012.00\nTotal  65.76"
        // 26 Dec: held for a look on an editable card (never a dead end), not refused.
        guard case .failure(.review(let key)) = await ChainRunner.apply(ChainStep(block: .expenseRow, settings: [:]), to: .text(wrong)) else { return XCTFail("added without a word") }
        XCTAssertNotNil(DataGrab.recalled(key), "the card has the receipt to show")
        XCTAssertTrue(DataGrab.heldWords(key).contains("Add to sheet"), DataGrab.heldWords(key))
        guard case .success = await ChainRunner.apply(ChainStep(block: .expenseRow, settings: [:]), to: .text("Prairie Diner\n12/05/2026\nPancakes  9.00\nCoffee  3.00\nCoupon  -2.00\nTotal  10.00")) else { return XCTFail("a coupon isn't a mistake") }
    }

    // MARK: tables, locked and empty files

    func testAScreenshotsClockAndTitleArentRows() {
        let t = "9:41  5G  87%\nWeekly stock\nItem  Qty  Price\nApples  12  3.40\nPears  8  2.10\nPlums  20  5.00\nPage 1"
        XCTAssertEqual(DataGrab.tableRows(t).rows, [["Item", "Qty", "Price"], ["Apples", "12", "3.40"], ["Pears", "8", "2.10"], ["Plums", "20", "5.00"]])
        XCTAssertTrue(DataGrab.tableCSV(t).hasPrefix("Item,Qty,Price")); XCTAssertEqual(DataGrab.tableRows("Milk\nEggs\nBread").rows.count, 3, "a plain list keeps its lines")
    }
    func testALockedPDFOpensWithItsPassword() throws {
        let page = SampleAssets.receipt(); var o = DocEngine.PDFOptions(); o.searchable = false
        let locked = try XCTUnwrap(PDFSecure.protect(XCTUnwrap(DocEngine.pdf(images: [page], ocr: [nil], options: o)), password: "plum42"))
        let u = FileManager.default.temporaryDirectory.appendingPathComponent("statement-\(UUID().uuidString.prefix(4)).pdf"); try locked.write(to: u)
        XCTAssertTrue(LockedPDF.isLocked(u)); XCTAssertNil(LockedPDF.unlocked(u, "wrong"))
        let open = try XCTUnwrap(LockedPDF.unlocked(u, "plum42")); XCTAssertFalse(LockedPDF.isLocked(open)); XCTAssertEqual(PDFDocument(url: open)?.pageCount, 1); XCTAssertEqual(open.lastPathComponent, u.lastPathComponent)
        XCTAssertTrue(LockedPDF.isLocked(u), "the original stays as it was")
    }

    // MARK: the same receipts as photos (made for the Android app's check, and shared with it)

    private struct Answer: Decodable { var file, shop, date, currency, total, tax: String }
    /// The money and the day must be right on every photo the phone can read. Where the reader has no letters for the language (Hindi), the
    /// total is right or the receipt is held back with a question: it's never put in the sheet wrong without a word.
    func testPhotosOfReceiptsFromManyCountries() throws {
        let b = Bundle(for: Self.self), all = try JSONDecoder().decode([Answer].self, from: Data(contentsOf: XCTUnwrap(b.url(forResource: "world-receipts", withExtension: "json"))))
        XCTAssertEqual(all.count, 18); var wrong: [String] = []
        for a in all {
            let name = (a.file as NSString).deletingPathExtension, img = try XCTUnwrap(UIImage(contentsOfFile: XCTUnwrap(b.url(forResource: name, withExtension: "jpg")).path)), start = Date()
            let read = PaperSplit.read(img, of: .receipt), text = read.first?.text ?? "", r = DataGrab.receipt(text), took = -start.timeIntervalSinceNow
            let day = r.date.map { let c = Calendar.current.dateComponents([.year, .month, .day], from: $0); return String(format: "%04d-%02d-%02d", c.year!, c.month!, c.day!) } ?? "none", held = DataGrab.entryProblems(r).block
            print("AUDIT| \(name) \(String(format: "%.1fs", took)) papers \(read.count): \(r.merchant) | \(r.total ?? -1) of \(a.total) | tax \(r.tax ?? -1) of \(a.tax) | \(day) of \(a.date) | \(r.currency) | \(held ?? "ready") | \(text.replacingOccurrences(of: "\n", with: " / "))")
            let right = abs((r.total ?? 0) - (Double(a.total) ?? 0)) < 0.005
            if !right, held == nil { wrong.append("\(name): \(r.total ?? 0) would be saved for \(a.total)") }
            if name == "in_hindi" { continue }
            if read.count != 1 { wrong.append("\(name): \(read.count) papers") }
            if !right { wrong.append("\(name): total \(r.total ?? 0), printed \(a.total)") }
            if let t = Double(a.tax), abs((r.tax ?? 0) - t) > 0.005 { wrong.append("\(name): tax \(r.tax ?? 0), printed \(a.tax)") }
            if day != a.date { wrong.append("\(name): day \(day), printed \(a.date)") }
            if right, let held { wrong.append("\(name): right, and held back: \(held)") }
            let plain = { (t: String) in String(t.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: nil).filter(\.isLetter).prefix(8)) }
            if plain(r.merchant) != plain(a.shop) { wrong.append("\(name): shop \(r.merchant), printed \(a.shop)") }
        }
        XCTAssertEqual(wrong, [])
    }
    /// A receipt in Hindi, as the app takes it: read right, or kept with its photo and a plain word that it has to be typed in. Never passed over.
    func testAReceiptInAScriptThatCantBeReadIsKeptToTypeIn() async throws {
        let u = try XCTUnwrap(Bundle(for: Self.self).url(forResource: "in_hindi", withExtension: "jpg")), languages = (try? VNRecognizeTextRequest().supportedRecognitionLanguages()) ?? []
        print("AUDIT| the reader's languages: \(languages)")
        let m = ManyReceipts(); m.start([.file(try Data(contentsOf: u), ext: "jpg")], single: true)
        let end = Date().addingTimeInterval(90); while m.reading, Date() < end { try await Task.sleep(for: .milliseconds(200)) }
        let e = try XCTUnwrap(m.entries.first, "a Hindi receipt was passed over: \(m.found)")
        print("AUDIT| Hindi receipt: \(e.merchant) | \(e.total ?? -1) | \(e.block ?? "ready")")
        if e.ready { XCTAssertEqual(e.total ?? 0, 1183.35, accuracy: 0.001) } else { XCTAssertNotNil(m.thumbs[e.id], "its photo isn't there to type from") }
        guard !e.ready else { return }
        var typed = e; typed.merchant = "Annapurna"; typed.total = 1183.35; typed.tax = nil; typed.date = Date(); m.change(typed)
        XCTAssertEqual(m.ready.count, 1, "typed in, and still held: \(m.entries[0].block ?? "")")
    }
    func testATableInAScreenshotKeepsItsRowsAndLosesTheClock() throws {
        let img = try XCTUnwrap(UIImage(contentsOfFile: XCTUnwrap(Bundle(for: Self.self).url(forResource: "orders-table", withExtension: "png")).path))
        let text = ChainText.documentText(img), rows = DataGrab.tableRows(text).rows
        print("AUDIT| table: \(rows)")
        XCTAssertEqual(rows.count, 7); XCTAssertEqual(rows.first, ["Order", "Customer", "City", "Qty", "Amount"])
        XCTAssertEqual(rows.dropFirst().first, ["1041", "Maria Gonzalez-Hernandez", "Aurora", "3", "$1,204.50"]); XCTAssertEqual(rows.last?.first, "1046")
        XCTAssertFalse(rows.joined().contains { $0.contains("9:41") || $0.contains("November") })
    }
    /// A cell nobody could read stays empty in its own column, is marked, and nothing after it moves.
    func testAMissedCellStaysInItsPlace() throws {
        let xs: [CGFloat] = [0.02, 0.2, 0.55, 0.75, 0.86], w: [CGFloat] = [0.08, 0.3, 0.12, 0.05, 0.12]
        let rows = [["Order", "Customer", "City", "Qty", "Amount"], ["1041", "Maria Gonzalez", "Aurora", "3", "$1,204.50"], ["1042", "Lee & Sons", "Joliet", "12", "$88.00"], ["1043", "A. Okonkwo", "Naperville", "1", "$15.99"], ["1044", "Bright Kids", "Lisle", "7", "$245.75"]]
        func lines(without gone: Set<[Int]>) -> [DocEngine.OCRLine] { rows.enumerated().flatMap { r, cells in cells.enumerated().compactMap { c, t in gone.contains([r, c]) ? nil : DocEngine.OCRLine(text: t, box: CGRect(x: xs[c], y: 0.1 + CGFloat(r) * 0.06, width: min(w[c], CGFloat(t.count) * 0.012), height: 0.02)) } } }
        for gone in [[1, 3], [2, 2], [3, 0], [4, 4]] {
            var want = rows; want[gone[0]][gone[1]] = ""
            let text = ChainText.documentText(lines(without: [gone])), got = DataGrab.tableRows(text).rows
            XCTAssertEqual(got, want, "\(gone)"); XCTAssertEqual(TableGrid.missed(got), [gone])
            let file = FileManager.default.temporaryDirectory.appendingPathComponent("missed-\(gone[0]).xlsx"); try XLSXFile(rows: got, marked: TableGrid.missed(got)).data.write(to: file)
            guard case .text(let t)? = Given.from(file: file)?.payload else { return XCTFail("the Excel file didn't open again") }
            let back = t.components(separatedBy: "\n").map { $0.components(separatedBy: "\t") }
            for r in rows.indices where r != gone[0] { XCTAssertEqual(back[r].first, rows[r][0]) }
            if gone[1] != 4 { XCTAssertEqual(back[gone[0]].last?.filter(\.isNumber).isEmpty, false); XCTAssertEqual(back[gone[0]].count, 5, "\(back[gone[0]])") }
        }
        // Two cells read in one piece go back to their own columns.
        var one = lines(without: [[2, 3], [2, 4]]); one.append(.init(text: "12 $88.00", box: CGRect(x: 0.75, y: 0.22, width: 0.23, height: 0.02)))
        XCTAssertEqual(DataGrab.tableRows(ChainText.documentText(one)).rows, rows)
    }

    // MARK: one photo, every way it can be kept

    /// 23 Dec, from the Android check: "Keep it as a receipt" gave another total than the receipts page for the same photo.
    func testOnePhotoGivesOneTotalWhereverItsKept() async throws {
        let b = Bundle(for: Self.self)
        for (name, total) in [("de_technik", 1065.76), ("us_thermal", 27.66), ("in_faded", 2648.0), ("it_scontrino", 44.0)] {
            let u = try XCTUnwrap(b.url(forResource: name, withExtension: "jpg")), d = try Data(contentsOf: u), img = try XCTUnwrap(UIImage(data: d)); var got: [String: Double?] = [:], asked: [String: Bool] = [:]
            func note(_ way: String, _ r: DataGrab.Receipt) { got[way] = r.total; asked[way] = DataGrab.entryProblems(r).block != nil }
            let text = ChainText.documentText(img.normalizedUp()); note("Data Grabber", DataGrab.receipt(text)); note("the receipt's own page", await ReceiptAI.read(text))
            let m = ManyReceipts(); m.start([.file(d, ext: "jpg")], single: true); let end = Date().addingTimeInterval(90); while m.reading, Date() < end { try await Task.sleep(for: .milliseconds(200)) }
            got["Receipts"] = m.entries.first?.total; asked["Receipts"] = m.entries.first.map { $0.block != nil } ?? true
            let kept = await ReceiptScan.read(img); got["Warranty"] = Double(kept.total.filter { $0.isNumber || $0 == "." }); asked["Warranty"] = kept.check != nil
            if case .success(.text(let words)) = await ChainRunner.apply(ChainStep(block: .readText), to: .image(img)) {
                note("a built tool", await ReceiptAI.read(words))
                if case .success(.text(let row)) = await ChainRunner.apply(ChainStep(block: .expenseRow), to: .text(words)) { XCTAssertTrue(row.contains(String(format: "%.2f", total)), "\(name): the expense sheet has \(row)") } else { XCTAssertEqual(asked["a built tool"], true, "\(name): not added, and no reason") }
            } else { XCTFail("\(name): nothing read") }
            print("AUDIT| one photo \(name): \(got.map { "\($0.key) \($0.value ?? -1)\(asked[$0.key] == true ? " (asks)" : "")" }.sorted())")
            for (way, t) in got { XCTAssertEqual(t ?? 0, total, accuracy: 0.001, "\(name), \(way)") }
            XCTAssertEqual(Set(asked.values).count, 1, "\(name): one page asks and another doesn't: \(asked)")
        }
    }

    /// A date that can't be read stays empty everywhere it goes, and is asked for; it's never today's, or the photo's, without a word.
    func testADateThatCantBeReadStaysEmpty() async throws {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
        let img = UIGraphicsImageRenderer(size: CGSize(width: 900, height: 1100), format: f).image { c in
            UIColor.white.setFill(); c.fill(CGRect(x: 0, y: 0, width: 900, height: 1100))
            for (i, l) in [("PRAIRIE DINER", ""), ("48 Main St, Dayton OH", ""), ("Pancakes", "9.00"), ("Coffee", "3.00"), ("Subtotal", "12.00"), ("Tax", "0.96"), ("TOTAL", "12.96"), ("VISA", "12.96")].enumerated() {
                for (t, x) in [(l.0, 70.0), (l.1, 660.0)] { (t as NSString).draw(at: CGPoint(x: x, y: 80 + Double(i) * 110), withAttributes: [.font: UIFont.monospacedSystemFont(ofSize: 44, weight: .medium), .foregroundColor: UIColor.black]) }
            }
        }
        let d = try XCTUnwrap(img.jpegData(compressionQuality: 0.9)), m = ManyReceipts(); m.start([.file(d, ext: "jpg")], single: true)
        let end = Date().addingTimeInterval(90); while m.reading, Date() < end { try await Task.sleep(for: .milliseconds(200)) }
        let e = try XCTUnwrap(m.entries.first); XCTAssertEqual(e.total ?? 0, 12.96, accuracy: 0.001); XCTAssertNil(e.date); XCTAssertTrue(e.unsure.contains("date"))
        XCTAssertEqual(ManyReceipts.table([e]).last?.first, "", "a day nobody read is in the Excel file"); XCTAssertEqual(ManyReceipts.table([e]).last?[2], "12.96")
        let kept = await ReceiptScan.read(img); XCTAssertNil(kept.date); XCTAssertNil(DataGrab.receipt(kept.rawText).date)
        let filed = Receipt(imageFile: "x.jpg", store: "PRAIRIE DINER", purchaseDate: nil, total: "12.96", rawText: ""); var names = Set<String>()
        XCTAssertEqual(PaperworkExport.receiptRows([filed], photoNames: [:]).last?.first, "", "the paperwork list says the day it was saved")
        XCTAssertEqual(PaperworkExport.photoName(filed, taken: &names), "PRAIRIE DINER.jpg")
        XCTAssertTrue(DataGrab.expenseRow(DataGrab.receipt(kept.rawText)).components(separatedBy: "\n").last?.hasPrefix(",") ?? false)
    }

    // MARK: shrinking and joining

    func testShrinkNeverGivesABiggerFile() async throws {
        let made = await SampleAssets.movie(seconds: 6, size: CGSize(width: 640, height: 360), withSound: true), source = try XCTUnwrap(made)
        let once = await SizeTarget.videoBestEffort(url: source, targetBytes: 120_000), tight = try XCTUnwrap(once), was = try XCTUnwrap(SizeTarget.fileSize(tight.url))
        for part in [0.98, 0.9, 0.6] {      // already packed tight, and asked for a little less
            let got = await SizeTarget.videoBestEffort(url: tight.url, targetBytes: Int(Double(was) * part)), r = try XCTUnwrap(got), now = SizeTarget.fileSize(r.url) ?? .max
            print("AUDIT| shrink: \(was) to \(Int(Double(was) * part)): \(now), fits \(r.fits)"); XCTAssertLessThanOrEqual(now, was, "shrinking made it bigger"); XCTAssertEqual(r.fits, now <= Int(Double(was) * part))
        }
    }
    func testThirtyPhotosMakeThirtyPages() throws {
        let f = UIGraphicsImageRendererFormat.default(); f.scale = 1; f.opaque = true
        let photo = UIGraphicsImageRenderer(size: CGSize(width: 3024, height: 4032), format: f).image { c in
            for y in stride(from: 0, to: 4032, by: 48) { for x in stride(from: 0, to: 3024, by: 48) { UIColor(hue: CGFloat((x * 7 + y * 13) % 360) / 360, saturation: 0.5, brightness: 0.4 + CGFloat((x ^ y) % 97) / 170, alpha: 1).setFill(); c.fill(CGRect(x: x, y: y, width: 48, height: 48)) } }
        }
        let jpeg = try XCTUnwrap(photo.jpegData(compressionQuality: 0.9)), all = (0..<30).map { _ in ChainPayload.file(jpeg, ext: "jpg") }
        guard case .file(let one, "pdf")? = ChainCombine.onePDF(all) else { return XCTFail("no PDF") }
        print("AUDIT| 30 photos of \(jpeg.count) bytes: a PDF of \(one.count)"); XCTAssertEqual(PDFDocument(data: one)?.pageCount, 30); XCTAssertLessThan(one.count, 40_000_000)
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent("thirty", isDirectory: true); try? FileManager.default.removeItem(at: dir); try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let entries = try (1...30).map { n -> FormatFix.Entry in let u = dir.appendingPathComponent("p\(n).jpg"); try jpeg.write(to: u); return FormatFix.Entry(kind: .image, url: u, name: "p\(n)") }
        let u = try XCTUnwrap(FormatFix.onePDF(entries)), size = try XCTUnwrap(SizeTarget.fileSize(u)); print("AUDIT| Convert: 30 photos: a PDF of \(size)")
        XCTAssertEqual(PDFDocument(url: u)?.pageCount, 30); XCTAssertLessThan(size, 60_000_000)
    }
}
