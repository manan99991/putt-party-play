import XCTest

/// 30 Nov (Manan: Translate sat on "Working…" for three minutes and never answered): when the translator doesn't answer,
/// the screen must stop waiting, say so in plain words, keep the text, and offer Try again. The -stalltranslate switch
/// makes the translator never answer, so this is the real freeze, with a 6-second limit instead of 75.
final class TranslateNeverFreezesTests: XCTestCase {
    func testAStuckTranslationStopsWaitingAndOffersTryAgain() {
        let app = XCUIApplication.tenzy()
        app.terminate(); sleep(1)
        app.launchArguments = ["-route", "translate", "-uitest", "-sample", "-stalltranslate"]
        app.launch()
        let go = app.buttons.matching(NSPredicate(format: "label CONTAINS 'Translate' AND NOT label CONTAINS 'Language'")).element(boundBy: 0)
        XCTAssertTrue(go.waitForExistence(timeout: 30), "no Translate button")
        go.tap()
        let cancel = app.buttons["translate-cancel"]
        XCTAssertTrue(cancel.waitForExistence(timeout: 8), "while translating there must be a Cancel button")
        let said = app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'taking too long'")).firstMatch
        XCTAssertTrue(said.waitForExistence(timeout: 30), "a translator that never answers must be stopped with a plain message, not left spinning")
        XCTAssertFalse(cancel.exists, "the page must be free again once it gives up")
        XCTAssertTrue(app.buttons["Try again"].exists, "there must be a Try again button")
        // Cancel works on a fresh job too, and frees the page at once.
        app.buttons["Try again"].tap()
        XCTAssertTrue(cancel.waitForExistence(timeout: 8))
        cancel.tap()
        XCTAssertFalse(cancel.waitForExistence(timeout: 3), "Cancel didn't free the page")
    }
}
