import XCTest
@testable import HandyTools

final class LanguageTests: XCTestCase {
    /// 24 Nov: the Home tab read "Privat" / "Casa" / "自宅" (the address label). The tab has its own word now, and
    /// Contacts keeps the address one.
    func testHomeTabIsTheScreenNotAnAddress() {
        let before = UserDefaults.standard.string(forKey: Localizer.key)
        defer { Localizer.shared.use(before ?? "") }
        let want = ["de": "Start", "es": "Inicio", "fr": "Accueil", "it": "Home", "pt": "Início", "ja": "ホーム", "zh": "首页", "hi": "होम", "en": "Home"]
        for (lang, word) in want {
            Localizer.shared.use(lang)
            XCTAssertEqual(RootTab.home.shown, word, "Home tab in \(lang)")
        }
        Localizer.shared.use("de")
        XCTAssertEqual(L("Home"), "Privat", "the address label in Contacts keeps its meaning")
        XCTAssertNotEqual(RootTab.settings.shown, "Settings", "the other tabs are translated too")
    }

    /// Picking a language in Settings switches every L() at once, and "Phone language" goes back to the phone's.
    func testChoosingALanguageSwitchesAtOnce() {
        let before = UserDefaults.standard.string(forKey: Localizer.key)
        defer { Localizer.shared.use(before ?? "") }
        Localizer.shared.use("fr")
        XCTAssertEqual(Localizer.shared.language, "fr")
        XCTAssertEqual(L("Show me"), "Montre-moi")
        XCTAssertEqual(Localizer.chosenName, "Français")
        Localizer.shared.use("ja")
        XCTAssertEqual(L("Phone language"), "端末の言語")
        Localizer.shared.use("en")
        XCTAssertEqual(L("Show me"), "Show me")
        Localizer.shared.use("")
        XCTAssertEqual(Localizer.shared.language, Localizer.phoneLanguage)
        XCTAssertEqual(Localizer.chosen, "")
        // Something it doesn't speak is the phone's language, never a blank app.
        Localizer.shared.use("xx")
        XCTAssertEqual(Localizer.chosen, "")
    }

    /// 6 Dec: German, then "Phone language", stayed German (iPhone reported the app's own pick as the phone's language).
    func testPhoneLanguageComesBackAfterAPick() {
        let before = UserDefaults.standard.string(forKey: Localizer.key)
        defer { Localizer.shared.use(before ?? "") }
        Localizer.shared.use("")
        let phone = Localizer.shared.language
        Localizer.shared.use(phone == "de" ? "fr" : "de")
        XCTAssertNotEqual(Localizer.shared.language, phone)
        Localizer.shared.use("")
        XCTAssertEqual(Localizer.shared.language, phone, "Phone language didn't go back to the phone's")
    }

    func testEveryChoiceIsTranslated() throws {
        let url = try XCTUnwrap(Bundle.main.url(forResource: "translations", withExtension: "json"))
        let table = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: url)) as? [String: [String: String]])
        for c in Localizer.choices where !c.code.isEmpty && c.code != "en" {
            XCTAssertNotNil(table["Language"]?[c.code], c.code)
            XCTAssertNotNil(table["Phone language"]?[c.code], c.code)
        }
    }

    /// A name or a number in the middle of a sentence no longer keeps the whole of it English.
    func testSentencesWithValuesAreTranslated() throws {
        let u = try XCTUnwrap(Bundle.main.url(forResource: "translations", withExtension: "json")), all = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(contentsOf: u)) as? [String: [String: String]])
        func say(_ s: String, _ l: String) -> String? { Localizer.filled(s, l, all.compactMapValues { $0[l] }) }
        XCTAssertEqual(say("Free keeps 2 of your own tools. Go Pro to save as many as you like.", "de"), "Kostenlos bleiben 2 eigene Werkzeuge. Mit Pro speicherst du beliebig viele.")
        XCTAssertEqual(say("You've used today's 5 free video jobs.", "es"), "Ya usaste las 5 gratis de hoy (trabajos de video).")
        XCTAssertEqual(say("“clip (1).mov” stopped partway and couldn't be finished. It may be damaged. Try another copy of it.", "it")?.hasPrefix("“clip (1).mov”"), true)
        XCTAssertNil(say("Dinner with Priya on Friday", "fr")); XCTAssertNil(say("Milk 2% 4.29", "de"))
        // Every sentence with a gap has as many in each language, in the same order of kinds.
        func gaps(_ s: String) -> Int { s.replacingOccurrences(of: #"%\d\$@"#, with: "%@", options: .regularExpression).components(separatedBy: "%@").count - 1 }
        let bad = all.filter { k, v in v.values.contains { gaps($0) != gaps(k) } }.map(\.key).sorted(); XCTAssertEqual(bad, [])
    }
}
