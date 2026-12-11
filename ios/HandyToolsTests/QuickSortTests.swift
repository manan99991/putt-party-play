import XCTest
@testable import HandyTools

final class QuickSortTests: XCTestCase {
    private let cards = (1...5).map { QuickSort.Card(id: "p\($0)", bytes: Int64($0) * 1_000_000) }

    func testKeepAndDeleteMoveOnAndOnlyDeletesPile() {
        var s = QuickSort(cards)
        s.keep(); s.delete(); s.delete()
        XCTAssertEqual(s.current?.id, "p4")
        XCTAssertEqual(s.pile, ["p2", "p3"])
        XCTAssertEqual(s.pileBytes, 5_000_000)
    }

    func testUndoPutsItBack() {
        var s = QuickSort(cards)
        s.delete(); s.keep(); s.undo(); s.undo()
        XCTAssertEqual(s.current?.id, "p1"); XCTAssertTrue(s.pile.isEmpty)
        s.undo(); XCTAssertEqual(s.current?.id, "p1", "undo with nothing to undo does nothing")
    }

    func testRestoreFromThePile() {
        var s = QuickSort(cards)
        s.delete(); s.delete(); s.restore("p1")
        XCTAssertEqual(s.pile, ["p2"]); s.restoreAll(); XCTAssertTrue(s.pile.isEmpty)
    }

    func testFinishes() {
        var s = QuickSort(cards)
        for _ in 0..<5 { s.keep() }
        XCTAssertTrue(s.done); XCTAssertNil(s.current)
        s.keep(); XCTAssertTrue(s.done)
    }

    func testGoalTakesTheBiggestUntilItIsMet() {
        XCTAssertEqual(QuickSort.goal(cards, bytes: 8_000_000).map(\.id), ["p5", "p4"])
        XCTAssertEqual(QuickSort.goal(cards, bytes: 100_000_000).count, 5, "not enough: all of them")
    }
}
