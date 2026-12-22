import XCTest
@testable import HandyTools

/// What the app says about Apple's drawing is true on the iPhone it is said on, in every language.
final class CartoonWordingTests: XCTestCase {
    func testNothingPromisesWhatAppleDoesNot() throws {
        for w in [true, false] {
            let all = [CartoonMaker.proNote(window: w), CartoonMaker.didNotCome, CartoonMaker.whereDrawn(window: w) ?? ""]
            for s in all { for no in ["next day", "tomorrow", "a day"] { XCTAssertFalse(s.contains(no), s) } }
        }
        XCTAssertTrue(CartoonMaker.proNote(window: true).contains("on its servers"))
        XCTAssertFalse(CartoonMaker.proNote(window: true).contains("on this phone"))
        XCTAssertTrue(CartoonMaker.proNote(window: false).contains("on this phone"))
        XCTAssertNotNil(CartoonMaker.whereDrawn(window: true)); XCTAssertNil(CartoonMaker.whereDrawn(window: false))
    }
    func testEveryLineIsTranslated() throws {
        let u = try XCTUnwrap(Bundle.main.url(forResource: "translations", withExtension: "json"))
        let t = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(contentsOf: u)) as? [String: [String: String]])
        for s in [CartoonMaker.proNote(window: true), CartoonMaker.proNote(window: false), CartoonMaker.didNotCome, CartoonMaker.whereDrawn(window: true)!,
                  "Turn photos into a comic with speech bubbles.", "Pick 1 to 4 photos. They become a comic, and you add what everyone's saying."] {
            for l in ["es", "fr", "de", "it", "pt", "hi", "ja", "zh"] { XCTAssertFalse((t[s]?[l] ?? "").isEmpty, "\(l): \(s)") }
        }
    }
    /// The quiet way is gone on iOS 27: it answers at once instead of trying.
    func testTheOldWayIsNotTriedOnIOS27() async {
        guard CartoonMaker.usesAppleWindow else { return }
        let made = await CartoonMaker.draw(SampleAssets.photo(), look: .cartoon); XCTAssertNil(made)
        let ready = await CartoonMaker.available(); XCTAssertFalse(ready)
    }
}
