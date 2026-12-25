import XCTest
@testable import HandyTools

/// 22 Dec: three faults found by reading the code: a tool named for the wrong language, "if you're unwell" said to people who
/// aren't, and two people taken for one because they share a phone.
final class CodeReviewFixTests: XCTestCase {
    // MARK: names

    private func translate(_ to: String?, name: String = "", from first: Block = .pdfText) -> Chain {
        Chain(id: "x", name: name, steps: [ChainStep(block: first), ChainStep(block: .translate, settings: to.map { ["to": $0] } ?? [:])])
    }

    func testAToolIsNamedForTheLanguageItTranslatesInto() {
        for l in ChainText.languages {
            let c = translate(l.code)
            for (way, name) in [("auto", ChainText.autoName(c)), ("saved", ChainText.savedName(c)), ("shown", ChainText.displayName(c))] {
                XCTAssertTrue(name.contains(l.name), "\(way), \(l.code): \(name)")
                for other in ChainText.languages where other.code != l.code && !l.name.contains(other.name) { XCTAssertFalse(name.contains(other.name), "\(way), \(l.code): \(name)") }
            }
        }
        XCTAssertTrue(ChainText.autoName(translate(nil)).contains("English"), "Left unset, it's English")
    }

    /// Every starter that translates, taken as it is and then set to another language: its copied name must not stay behind.
    func testAStarterSetToAnotherLanguageLosesItsOldName() {
        let starters = ChainTemplates.all.filter { $0.steps.contains { $0.block == .translate } }
        XCTAssertFalse(starters.isEmpty)
        for t in starters {
            XCTAssertEqual(ChainText.savedName(t), t.name); XCTAssertEqual(ChainText.displayName(t), t.name)
            var c = t
            for i in c.steps.indices where c.steps[i].block == .translate { c.steps[i].settings["to"] = "fr" }
            for name in [ChainText.savedName(c), ChainText.displayName(c)] {
                XCTAssertTrue(name.contains("French"), "\(t.id): \(name)")
                XCTAssertFalse(name.contains("English") || name.contains("Spanish"), "\(t.id): \(name)")
            }
        }
    }

    func testANameThePersonTypedStays() {
        for name in ["Maman's letters", "Menu helper", "Spanish menu into English", "English class notes"] {
            XCTAssertEqual(ChainText.savedName(translate("en", name: name)), name)
        }
        XCTAssertEqual(ChainText.savedName(translate("es", name: "Letters for Ana")), "Letters for Ana")
        XCTAssertNotEqual(ChainText.savedName(translate("es", name: "Letters into English")), "Letters into English")
    }

    // MARK: unwell

    private func words(_ p: UntanglePlan.Plan) -> String {
        ([p.encouragement, p.careNote ?? ""] + p.steps.flatMap { [$0.title, $0.why, $0.feel] + $0.substeps + $0.items }).joined(separator: " ").lowercased()
    }

    func testNobodyWellIsToldTheyAreUnwell() {
        for said in ["Shower, groceries, pharmacy, office work", "buy cold drinks and cold brew", "pick up the kids, my mom is sick", "book a flu shot", "groceries and a cold drink on the way", "not sick any more, back to work",
                     "ill go to the shop then shower", "sick of the mess, clean the kitchen", "take the dog to the vet, he's ill", "hand in the sick note"] {
            let p = UntanglePlan.make(from: said, start: Date(timeIntervalSince1970: 1_800_000_000))
            XCTAssertFalse(p.situation.unwell, said); XCTAssertNil(p.careNote, said)
            for w in ["unwell", "symptoms", "doctor"] { XCTAssertFalse(words(p).contains(w), "\(said): \(w)") }
            XCTAssertFalse(p.steps.contains { $0.kind == .care }, said)
        }
    }

    func testSomeoneUnwellStillGetsTheGentlePlan() {
        for said in ["Shower, groceries, not feeling well", "I'm sick, need groceries", "I have a cold, shower and groceries", "groceries. I have a headache", "my kid is sick and I'm ill too, shower, groceries", "shower, groceries, fever"] {
            let p = UntanglePlan.make(from: said, start: Date(timeIntervalSince1970: 1_800_000_000))
            XCTAssertTrue(p.situation.unwell, said); XCTAssertNotNil(p.careNote, said)
        }
        let p = UntanglePlan.make(from: "Shower, groceries, not feeling well", start: Date(timeIntervalSince1970: 1_800_000_000))
        XCTAssertTrue(words(p).contains("if you're unwell"), "The tips are still there for the person they're for")
    }

    /// "Cold brew for Sam" is something to do, not how the person feels.
    func testATaskWithColdInItIsKept() {
        let p = UntanglePlan.make(from: "cold brew for Sam, call the bank", start: Date(timeIntervalSince1970: 1_800_000_000))
        XCTAssertTrue(p.steps.contains { $0.title.lowercased().contains("cold brew") }, p.steps.map(\.title).joined(separator: ", "))
    }

    // MARK: people who share a phone

    private func rec(_ id: String, _ name: String, _ nums: [String], _ mails: [String] = []) -> ContactRec { ContactRec(id: id, name: name, numbers: nums, emails: mails) }
    private let home = "(630) 555-0100"

    func testMergeAllNeverJoinsDifferentNamesOnOneLandline() {
        for pair in [("Jane Smith", "J Smith"), ("John Smith", "Smith"), ("John Smith", ""), ("John Smith", "John"), ("Jane Smith", "John Smith")] {
            XCTAssertFalse(ContactsEngine.sure([rec("a", pair.0, [home]), rec("b", pair.1, ["6305550100"])]), "\(pair)")
        }
        XCTAssertTrue(ContactsEngine.sure([rec("a", "Jane Smith", [home], ["jane@example.com"]), rec("b", "J Smith", [home], ["Jane@example.com"])]), "one email settles it")
        XCTAssertTrue(ContactsEngine.sure([rec("a", "Jane Smith", [home]), rec("b", "Smith Jane", ["3125550111"])]))
    }

    func testAFriendsAnswerNeverGoesOntoTheirPartnersCard() {
        var him = ContactBook.Person(id: "him"); him.given = "John"; him.family = "Smith"; him.phones = [.init(label: "home", value: home)]; him.emails = [.init(label: "home", value: "smiths@example.com")]
        var her = ContactBook.Person(id: "her"); her.given = "Jane"; her.family = "Smith"; her.phones = [.init(label: "home", value: home)]
        XCTAssertNil(DetailsAsk.match(.init(name: "Jane Smith", phone: "+1 630 555 0100", email: "smiths@example.com"), in: [him]))
        XCTAssertEqual(DetailsAsk.match(.init(name: "Jane Smith", phone: "+1 630 555 0100"), in: [him, her])?.id, "her")
        XCTAssertEqual(DetailsAsk.match(.init(name: "John", phone: "6305550100"), in: [him, her])?.id, "him")
    }

    func testAColleagueOnTheOfficeNumberIsANewPerson() {
        XCTAssertFalse(CardKit.isThem("Priya Patel", "Sam Lee", byEmail: false)); XCTAssertFalse(CardKit.isThem("Priya Patel", "Sam Lee", byEmail: true))
        XCTAssertFalse(CardKit.isThem("Priya Patel", " ", byEmail: false), "the office's own entry isn't Priya")
        XCTAssertTrue(CardKit.isThem("Priya Patel", "Priya Patel", byEmail: false)); XCTAssertTrue(CardKit.isThem("P. Patel", "Priya Patel", byEmail: false))
    }

    // MARK: where a location goes

    /// Apple's maps are asked for addresses, places nearby and travel times, so no text may say a location never leaves the phone.
    func testNoTextSaysALocationNeverLeavesThePhone() throws {
        for key in ["NSLocationWhenInUseUsageDescription", "NSLocationAlwaysAndWhenInUseUsageDescription"] {
            let said = try XCTUnwrap(Bundle.main.object(forInfoDictionaryKey: key) as? String)
            if key == "NSLocationWhenInUseUsageDescription" { XCTAssertTrue(said.contains("Apple Maps"), said) }       // Always only saves the spot; it asks no map
            XCTAssertFalse(said.contains("It stays on your phone"), said)
        }
        let d = try Data(contentsOf: XCTUnwrap(Bundle.main.url(forResource: "translations", withExtension: "json")))
        let all = try XCTUnwrap(JSONSerialization.jsonObject(with: d) as? [String: [String: String]])
        for old in ["Saves the spot on your phone.", "Your parking spot is kept on this phone and never sold. Tenzy has no servers that could see it."] { XCTAssertEqual(all[old]?.count, 8, old) }
    }
}
