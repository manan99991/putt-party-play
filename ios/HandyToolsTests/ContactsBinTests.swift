import XCTest
import Contacts
@testable import HandyTools

/// Nothing is deleted for good (28 Nov): a kept card is listed with its people, and one older than 30 days is cleared.
final class ContactsBinTests: XCTestCase {
    private func card(_ given: String, _ family: String) throws -> Data {
        let c = CNMutableContact(); c.givenName = given; c.familyName = family
        return try CNContactVCardSerialization.data(with: [c])
    }

    func testAKeptCardIsListedAndAnOldOneIsCleared() throws {
        let fm = FileManager.default
        let fresh = ContactsBin.folder.appendingPathComponent("Deleted-test-fresh.vcf")
        let old = ContactsBin.folder.appendingPathComponent("Deleted-test-old.vcf")
        defer { try? fm.removeItem(at: fresh); try? fm.removeItem(at: old) }
        try card("Asha", "Patel").write(to: fresh)
        try card("Old", "Card").write(to: old)
        try fm.setAttributes([.creationDate: Date().addingTimeInterval(-31 * 86_400)], ofItemAtPath: old.path)

        let bins = ContactsBin.bins()
        let mine = bins.first { $0.url.lastPathComponent == fresh.lastPathComponent }
        XCTAssertEqual(mine?.count, 1)
        XCTAssertEqual(mine?.names, ["Asha Patel"])
        XCTAssertFalse(bins.contains { $0.url.lastPathComponent == old.lastPathComponent }, "a card past 30 days stayed")
        XCTAssertFalse(fm.fileExists(atPath: old.path), "a card past 30 days wasn't cleared")
    }
}
