import XCTest
@testable import HandyTools

final class HomeInventoryTests: XCTestCase {
    func testTotalsByRoomBiggestFirst() {
        let items = [
            HomeInventory.Item(room: "Office", name: "Laptop", value: 1200, photo: ""),
            HomeInventory.Item(room: "Living room", name: "TV", value: 900, photo: ""),
            HomeInventory.Item(room: "Living room", name: "Sofa", value: 700, photo: ""),
            HomeInventory.Item(room: "Kitchen", name: "Mixer", value: nil, photo: ""),
        ]
        let t = HomeInventory.totals(items)
        XCTAssertEqual(t.total, 2800)
        XCTAssertEqual(t.rooms.first?.room, "Living room")
        XCTAssertEqual(t.rooms.first?.count, 2)
        XCTAssertEqual(t.rooms.last?.room, "Kitchen")
    }

    func testThePDFHasAPagePerThreeItems() {
        let items = (1...4).map { HomeInventory.Item(room: "Bedroom", name: "Thing \($0)", value: 10, photo: "") }
        let d = HomeInventory.pdf(items)
        XCTAssertEqual(String(data: d.prefix(4), encoding: .ascii), "%PDF")
        XCTAssertEqual(CGPDFDocument(CGDataProvider(data: d as CFData)!)?.numberOfPages, 3, "summary + 2 pages of items")
    }
}
