import XCTest
@testable import HandyTools

/// 22 Dec: a new step starts at what this person usually picks. Learned from tools they save; nothing private is kept.
final class UsualChoicesTests: XCTestCase {
    private var store: UserDefaults!
    private let suite = "usual-choices-tests"
    override func setUp() { store = UserDefaults(suiteName: suite); store.removePersistentDomain(forName: suite) }
    override func tearDown() { store.removePersistentDomain(forName: suite) }
    private func tool(_ b: Block, _ s: [String: String]) -> Chain { Chain(id: UUID().uuidString, name: "T", steps: [ChainStep(block: b, settings: s)]) }
    private func start(_ b: Block, _ standard: [String: String]) -> [String: String] { UsualChoices.start(b, standard: standard, store: store) }

    func testLearnsAfterTheSamePickTwiceAndNotBefore() {
        XCTAssertEqual(start(.convertImage, ["format": "JPG"]), ["format": "JPG"])
        UsualChoices.note(tool(.convertImage, ["format": "PNG"]), store: store)
        XCTAssertEqual(start(.convertImage, ["format": "JPG"]), ["format": "JPG"], "Once is not a habit")
        UsualChoices.note(tool(.convertImage, ["format": "PNG"]), store: store)
        XCTAssertEqual(start(.convertImage, ["format": "JPG"]), ["format": "PNG"])
        XCTAssertEqual(start(.shrinkImage, ["mb": "2"]), ["mb": "2"], "Another step is untouched")
    }

    func testFollowsWhenTheHabitChanges() {
        for f in ["PNG", "PNG", "PNG", "HEIC", "HEIC", "HEIC"] { UsualChoices.note(tool(.convertImage, ["format": f]), store: store) }
        XCTAssertEqual(start(.convertImage, ["format": "JPG"]), ["format": "HEIC"])
    }

    func testSavingTheSameToolAgainSaysNothingNew() {
        let t = tool(.convertImage, ["format": "PNG"])
        UsualChoices.note(t, store: store); UsualChoices.note(t, before: t, store: store); UsualChoices.note(t, before: t, store: store)
        XCTAssertEqual(start(.convertImage, ["format": "JPG"]), ["format": "JPG"])
    }

    func testWordsNamesNumbersAndPasswordsAreNeverKept() throws {
        let secret = ["password": "hunter2", "text": "For Maya only", "top": "WHEN", "bottom": "MONDAY", "list": "Divorce costs", "cc": "44", "marks": "signature"]
        for _ in 0..<4 { for b in [Block.pdfLock, .watermark, .meme, .addToList, .chatLink, .stamp] { UsualChoices.note(tool(b, secret), store: store) } }
        let all = String(describing: store.persistentDomain(forName: suite) ?? [:])
        for v in secret.values { XCTAssertFalse(all.contains(v), v) }
        XCTAssertEqual(start(.pdfLock, ["password": ""]), ["password": ""])
    }

    func testForgetClearsEverything() {
        for _ in 0..<3 { UsualChoices.note(tool(.translate, ["to": "fr"]), store: store) }
        let step = ChainStep(block: .translate, settings: start(.translate, ["to": "en"]))
        XCTAssertTrue(UsualChoices.isUsual(step, standard: ["to": "en"], store: store))
        UsualChoices.forget(store: store)
        XCTAssertEqual(start(.translate, ["to": "en"]), ["to": "en"])
        XCTAssertFalse(UsualChoices.isUsual(ChainStep(block: .translate, settings: ["to": "en"]), standard: ["to": "en"], store: store))
    }
}
