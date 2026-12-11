import XCTest
@testable import HandyTools

/// 10 Dec, Manan's iPhone: every ready-made search showed 99+ (word pieces matched), and "Recipe" answered with a code.
final class MemoryKindsTests: XCTestCase {
    private func e(_ t: String) -> MemoryEngine.Entry { MemoryEngine.Entry(id: UUID().uuidString, date: Date(), text: t, modified: Date()) }

    func testWholeWordsOnly() {
        XCTAssertFalse(MemoryEngine.wordIn("filed with the form", "fi"))
        XCTAssertTrue(MemoryEngine.wordIn("home wi fi", "fi"))
    }
    func testKindsFindTheRightPhotos() {
        let wifi = e("Guest network\nWi-Fi: Lakeview_5G\nPassword: sunny2024")
        let work = e("SUBTASK: RECIPE CREATION/UPDATE\nresult is reconciled into Recipe -> ticket")
        let recipe = e("Ingredients\n2 cups flour\n1 tsp salt\nPreheat the oven to 180C and bake 25 minutes")
        let all = [wifi, work, recipe]
        XCTAssertEqual(MemoryEngine.collection("Wi-Fi password", in: all).map(\.entry.id), [wifi.id])
        XCTAssertEqual(MemoryEngine.collection("Recipe", in: all).map(\.entry.id), [recipe.id])
    }
    func testOnlyValueQuestionsGetAnAnswerLine() {
        XCTAssertTrue(MemoryEngine.asksForAValue("Wi-Fi password"))
        XCTAssertTrue(MemoryEngine.asksForAValue("when is my flight?"))
        XCTAssertFalse(MemoryEngine.asksForAValue("Recipe"))
        XCTAssertFalse(MemoryEngine.asksForAValue("me in a red dress"))
    }
}

final class MemoryLabelTests: XCTestCase {
    func testSeaIsNotSeat() {
        let seat = MemoryEngine.Entry(id: "a", date: Date(), text: "", modified: Date(), labels: ["seat"])
        let shore = MemoryEngine.Entry(id: "b", date: Date(), text: "", modified: Date(), labels: ["sea", "sand"])
        XCTAssertEqual(MemoryEngine.search("beach", in: [seat, shore]).map(\.entry.id), ["b"])
        XCTAssertEqual(MemoryEngine.bestLine(for: "beach", in: MemoryEngine.Entry(id: "c", date: Date(), text: "3:25 N\nhello", modified: Date())), "")
    }
}
