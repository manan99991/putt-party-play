import XCTest
@testable import HandyTools

/// Machine-readable lines, using ICAO 9303's own specimen documents (the fictional "Utopia" passport and ID card).
final class MRZTests: XCTestCase {
    private let now: Date = { var c = Calendar(identifier: .gregorian); c.timeZone = TimeZone(identifier: "UTC")!; return c.date(from: DateComponents(year: 2026, month: 12, day: 10))! }()

    func testPassportSpecimen() {
        let text = """
        PASSPORT  PASSEPORT
        Utopia
        P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<
        L898902C36UTO7408122F1204159ZE184226B<<<<<10
        """
        let r = MRZ.read(text, now: now)
        XCTAssertEqual(r?.kind, .passport)
        XCTAssertEqual(r?.country, "UTO")
        XCTAssertEqual(r?.surname, "Eriksson"); XCTAssertEqual(r?.givenNames, "Anna Maria")
        XCTAssertEqual(r?.documentNumber, "L898902C3")
        XCTAssertEqual(r?.expiry, DateComponents(year: 2012, month: 4, day: 15))
        XCTAssertEqual(r?.birth, DateComponents(year: 1974, month: 8, day: 12))
    }

    func testIDCardSpecimen() {
        let text = "I<UTOD231458907<<<<<<<<<<<<<<<\n7408122F1204159UTO<<<<<<<<<<<6\nERIKSSON<<ANNA<MARIA<<<<<<<<<<"
        let r = MRZ.read(text, now: now)
        XCTAssertEqual(r?.kind, .idCard)
        XCTAssertEqual(r?.expiry, DateComponents(year: 2012, month: 4, day: 15))
        XCTAssertEqual(r?.surname, "Eriksson")
    }

    func testCameraMistakesAreForgiven() {
        // Spaces inside the lines, "<" read as "K" in the filler, "«" for "<", an O for a zero in the expiry.
        let text = "P«UTOERIKSSON««ANNA«MARIA<<<<<<<<<<<<<<<<<<<\nL898902C36UTO 7408122F12O4159ZE184226B KKKKK10"
        XCTAssertEqual(MRZ.read(text, now: now)?.expiry, DateComponents(year: 2012, month: 4, day: 15))
    }

    func testAWrongCheckDigitIsNeverUsed() {
        let text = "P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<\nL898902C36UTO7408122F1204158ZE184226B<<<<<10"
        XCTAssertNil(MRZ.read(text, now: now), "1204158: the check digit for 120415 is 9, so the date isn't trusted")
        XCTAssertNil(MRZ.read("Driving licence\nEXP 05/06/2028", now: now))
    }

    func testCheckDigit() {
        XCTAssertEqual(MRZ.checkDigit("L898902C3"), 6)
        XCTAssertEqual(MRZ.checkDigit("740812"), 2)
        XCTAssertEqual(MRZ.checkDigit("120415"), 9)
    }
}
