import XCTest
@testable import HandyTools

/// Price Watch, from the page to what it tells you. Pages are written the way shops in each country write them. No network.
final class PriceWatchOutputTests: XCTestCase {
    func testPricesAreReadTheWayEachCountryWritesThem() {
        let seen: [(String, Double)] = [
            ("$1,299.99", 1299.99), ("$45", 45), ("$3499.99", 3499.99), ("£1,049", 1049), ("€1.299,99", 1299.99), ("€1.299", 1299), ("1.299 €", 1299), ("12,50 €", 12.5), ("€ 4,5", 4.5),
            ("1 299,99 €", 1299.99), ("1\u{A0}299,99\u{A0}€", 1299.99), ("1\u{202F}299 €", 1299), ("₹1,29,999", 129_999), ("₹12,34,567.50", 1_234_567.5), ("₹999", 999), ("¥12,800", 12_800),
            ("1'299.90 €", 1299.9), ("$0.99", 0.99), ("1.299.000 €", 1_299_000), ("₹१,२९,९९९", 129_999),
        ]
        for (text, want) in seen { XCTAssertEqual(NumberReader.pick(in: "Laptop \(text) in stock", near: "") ?? -1, want, accuracy: 0.001, text) }
    }

    func testSeveralNumbersStaySeparate() {
        XCTAssertEqual(NumberReader.all(in: "Rating 4.5 out of 5, 2,310 reviews, $19.99 each").map(\.value), [4.5, 5, 2310, 19.99])
        XCTAssertEqual(NumberReader.pick(in: "Buy 2 for $30 or 1 for $18", near: ""), 30)
        XCTAssertEqual(NumberReader.pick(in: "Subtotal $40.00 Tax $3.10 Total $43.10", near: "Total"), 43.1)
        XCTAssertEqual(NumberReader.pick(in: "Deposit rate 4,5 %", near: "rate"), 4.5)
        XCTAssertNil(NumberReader.pick(in: "Sold out", near: ""))
    }

    /// A page with a 25-digit number on it closed the app when it was written out.
    func testAnAbsurdNumberIsHarmless() {
        let v = NumberReader.pick(in: "Order 1234567890123456789012345", near: "Order")
        XCTAssertFalse(NumberReader.plain(v ?? 1e24).isEmpty); XCTAssertFalse(NumberReader.plain(1e300).isEmpty)
        XCTAssertEqual(NumberReader.plain(1299), "1299"); XCTAssertEqual(NumberReader.plain(12.5), "12.50")
    }

    private func page(_ price: String, extra: String = "") -> String {
        "<html><head><style>.a{width:100px}</style><script>var x=999</script></head><body><nav>Free delivery over $35</nav><h1>Trail shoes</h1>\(extra)<p>Price <b>\(price)</b></p><p>Add a 2-year plan for $12.99</p></body></html>"
    }
    private func watch(_ c: NumberWatch.Condition, _ v: Double, near: String = "Price") -> PageWatch { PageWatch(name: "Trail shoes", url: URL(string: "https://shop.example/shoes")!, watch: NumberWatch(condition: c, value: v, near: near)) }

    func testItSpeaksUpOnceWhenThePriceDropsAndAgainAfterItWentBackUp() {
        var p = watch(.below, 80), said: [String?] = []
        for price in ["$99.00", "$79.50", "$75.00", "$95.00", "$78.00"] {
            let (now, line) = PageWatcher.taken(.text(PageWatcher.visibleText(page(price)), etag: nil), for: p); p = now; said.append(line)
        }
        XCTAssertEqual(said.map { $0 != nil }, [false, true, false, false, true])
        XCTAssertTrue(said[1]?.contains("79.50") == true && said[1]?.contains("80") == true, "\(said)")
        XCTAssertEqual(p.lastValue, 78); XCTAssertNil(p.problem)
    }

    func testAChangeSaysFromWhatToWhat() {
        var p = watch(.changes, 0)
        XCTAssertNil(PageWatcher.taken(.text(PageWatcher.visibleText(page("$99.00")), etag: "a"), for: p).1, "The first look only learns the number")
        p = PageWatcher.taken(.text(PageWatcher.visibleText(page("$99.00")), etag: "a"), for: p).0
        let line = PageWatcher.taken(.text(PageWatcher.visibleText(page("$89.00")), etag: "b"), for: p).1
        XCTAssertTrue(line?.contains("99") == true && line?.contains("89") == true, line ?? "nothing")
    }

    func testTheShopsOwnPriceWinsOverTheBanner() {
        let ld = #"<script type="application/ld+json">{"@type":"Product","offers":{"price":"1299.000","priceCurrency":"USD"}}</script>"#
        XCTAssertEqual(PageWatcher.bestValue(in: PageWatcher.visibleText(page("$1,299.00", extra: ld)), for: NumberWatch(condition: .below, value: 1200, near: "")), 1299)
        let meta = #"<meta property="product:price:amount" content="1.299,00">"#
        XCTAssertEqual(PageWatcher.bestValue(in: PageWatcher.visibleText(meta + page("1.299,00 €")), for: NumberWatch(condition: .below, value: 1200, near: "")), 1299)
    }

    /// French shops part thousands with a no-break space, written as an entity as often as not.
    func testNoBreakSpacesInPagesKeepTheNumberWhole() {
        for space in ["&nbsp;", "&#160;", "&#8239;", "\u{A0}", "\u{202F}"] {
            XCTAssertEqual(PageWatcher.bestValue(in: PageWatcher.visibleText("<p>Prix 1\(space)299,99&nbsp;&euro;</p>"), for: NumberWatch(condition: .below, value: 1000, near: "Prix")), 1299.99, space)
        }
    }

    func testAPageThatDoesntAnswerNeverLooksLikeAPrice() {
        var p = watch(.below, 80); p.lastValue = 99; p.memory.last = 99
        for got in [PageWatcher.Fetch.failed("The page didn't open (error 404)."), .text("Sold out", etag: nil)] {
            let (q, line) = PageWatcher.taken(got, for: p)
            XCTAssertNil(line); XCTAssertNotNil(q.problem); XCTAssertEqual(q.lastValue, 99, "The last real price stays")
        }
        let same = PageWatcher.taken(.unchanged, for: p); XCTAssertNil(same.1); XCTAssertNil(same.0.problem); XCTAssertNotNil(same.0.lastChecked)
    }

    func testTheAlertIsInThePersonsLanguage() {
        let before = Localizer.chosen; defer { Localizer.shared.use(before) }
        for code in ["es", "fr", "de", "it", "pt", "hi", "ja", "zh"] {
            Localizer.shared.use(code)
            for c in NumberWatch.Condition.allCases {
                let line = NumberReader.message(NumberWatch(condition: c, value: 80), value: 75, previous: 99, what: "Schuhe")
                XCTAssertTrue(line.contains("Schuhe") && line.contains("75") && line.contains(c == .changes ? "99" : "80"), "\(code): \(line)")
                for w in [" is ", "below", "above", "changed", "%"] { XCTAssertFalse(line.contains(w), "\(code): \(line)") }
            }
        }
    }
}
