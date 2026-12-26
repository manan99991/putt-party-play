import XCTest
@testable import HandyTools

/// 26 Dec: saving an ArraySlice for "smartcollage.used" aborted the app (SIGABRT). Nothing saved to settings may ever abort it.
final class SafeDefaultsTests: XCTestCase {
    private let d = UserDefaults(suiteName: "safe-defaults-test")!
    override func tearDown() { d.removePersistentDomain(forName: "safe-defaults-test") }

    func testTheTypesThatAbortedAreSavedAsPlainLists() {
        let ids = (0..<20).map { "ID-\($0)/L0/001" }
        d.set(Array(ids).suffix(5), forKey: "slice")            // the exact crash shape
        XCTAssertEqual(d.stringArray(forKey: "slice"), Array(ids.suffix(5)))
        d.set(Set(ids.prefix(3)), forKey: "set")
        XCTAssertEqual(Set(d.stringArray(forKey: "set") ?? []), Set(ids.prefix(3)))
        d.set("hello world".split(separator: " ")[0], forKey: "sub")
        XCTAssertEqual(d.string(forKey: "sub"), "hello")
    }

    func testAnythingThatCantBeAPlistIsRefusedNotACrash() {
        struct Thing { let a = 1 }
        d.set("kept", forKey: "k")
        XCTAssertFalse(d.setSafe(Thing(), forKey: "k"))
        XCTAssertEqual(d.string(forKey: "k"), "kept")
        XCTAssertTrue(d.setSafe([1, 2, 3][1...], forKey: "n"))
        XCTAssertTrue(d.setSafe(["a": Set([1, 2])], forKey: "dict"))
        XCTAssertTrue(d.setSafe(Optional<[String]>.none, forKey: "dict"))
    }

    /// Every key the app has saved so far, in both stores, is a property list and saves again.
    func testEveryKeyTheAppUsesSaves() {
        for store in [UserDefaults.standard, AppGroup.defaults] {
            for (k, v) in store.dictionaryRepresentation() where !k.hasPrefix("NS") && !k.hasPrefix("Apple") && !k.hasPrefix("com.apple") {
                XCTAssertTrue(SafeDefaults.isPlist(v), "\(k) isn't a property list")
                XCTAssertTrue(d.setSafe(v, forKey: k), "\(k) didn't save")
            }
        }
    }
}
