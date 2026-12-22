import XCTest
@testable import HandyTools

/// One saved entry that can't be read never empties the list, and what was there is kept aside.
final class SafeListTests: XCTestCase {
    private var aside: URL!
    override func setUpWithError() throws {
        aside = FileManager.default.temporaryDirectory.appendingPathComponent("aside-\(UUID().uuidString)", isDirectory: true)
    }
    override func tearDown() { try? FileManager.default.removeItem(at: aside) }

    /// The JSON of a real list with its middle entry broken.
    private func broken<T: Encodable>(_ items: [T]) throws -> Data {
        var raw = try XCTUnwrap(try JSONSerialization.jsonObject(with: JSONEncoder().encode(items)) as? [[String: Any]])
        raw[1] = ["id": 5, "from": "a later version"]
        return try JSONSerialization.data(withJSONObject: raw)
    }

    func testOwnToolsSurviveOneThatCannotBeRead() throws {
        let tools = (0..<3).map { Chain(id: "t\($0)", name: "Tool \($0)", steps: [ChainStep(block: .shrinkImage)]) }
        let data = try broken(tools)
        let got = try SafeList.decode([Chain].self, from: data, aside: aside)
        XCTAssertEqual(got.map(\.id), ["t0", "t2"])
        XCTAssertEqual(got.first, tools[0])
        let kept = try FileManager.default.contentsOfDirectory(at: aside, includingPropertiesForKeys: nil)
        XCTAssertEqual(kept.count, 1)
        XCTAssertEqual(try Data(contentsOf: XCTUnwrap(kept.first)), data, "the list as it was, whole")
        _ = try SafeList.decode([Chain].self, from: data, aside: aside)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: aside.path).count, 1, "the same content isn't kept twice")
    }

    func testAGoodListIsReadAsBeforeAndNothingIsPutAside() throws {
        let trips = [Med(name: "Vitamin D"), Med(name: "Magnesium")]
        XCTAssertEqual(try SafeList.decode([Med].self, from: JSONEncoder().encode(trips), aside: aside), trips)
        XCTAssertFalse(FileManager.default.fileExists(atPath: aside.path))
        XCTAssertThrowsError(try SafeList.decode([Med].self, from: Data("not a list".utf8), aside: nil))
    }

    func testMedicinesSurviveOneThatCannotBeRead() throws {
        let meds = ["Vitamin D", "Iron", "Magnesium"].map { Med(name: $0) }
        let doses = [DoseLog(medID: meds[0].id, scheduled: Date(timeIntervalSince1970: 1_000_000), taken: nil)]
        let list = try JSONSerialization.jsonObject(with: broken(meds))
        let log = try JSONSerialization.jsonObject(with: JSONEncoder().encode(doses))
        let (m, l) = MedStore.read(try JSONSerialization.data(withJSONObject: ["meds": list, "log": log]), aside: aside)
        XCTAssertEqual(m.map(\.name), ["Vitamin D", "Magnesium"])
        XCTAssertEqual(l, doses)
    }
}
