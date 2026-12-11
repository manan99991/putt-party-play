import XCTest
@testable import HandyTools

/// Car Accident Kit: the other driver's details from the licence barcode (AAMVA) and the insurance card's text.
final class AccidentKitTests: XCTestCase {
    private let aamva = "@\n\u{1E}\rANSI 636014080102DL00410288ZC03290034DLDAQD1234562\nDCSSAMPLE\nDDEN\nDACJOHN\nDDFN\nDADQUINCY\nDDGN\nDCAC\nDCBNONE\nDCDNONE\nDBD08312013\nDBB08311977\nDBA08312022\nDBC1\nDAU064 IN\nDAYBRO\nDAG2570 24TH STREET\nDAIANYTOWN\nDAJCA\nDAK958220000  \nDCF00/00/0000NNNAN/ANFD/YY\nDCGUSA\n"

    func testTheLicenceBarcodeGivesNameNumberAndAddress() {
        let d = AccidentKit.licence(fromBarcode: aamva)
        XCTAssertEqual(d?.licence, "D1234562")
        XCTAssertEqual(d?.name, "John Quincy Sample")
        XCTAssertEqual(d?.state, "CA")
        XCTAssertEqual(d?.address, "2570 24th Street, Anytown, CA, 95822")
        XCTAssertEqual(d?.birth, "08/31/1977")
    }

    func testOtherBarcodesAreNotLicences() {
        XCTAssertNil(AccidentKit.licence(fromBarcode: "https://example.com/boarding-pass"))
    }

    func testInsuranceCardText() {
        let t = "GEICO\nAUTOMOBILE INSURANCE IDENTIFICATION CARD\nPolicy Number: 4012-55-21-88\nEffective 06/01/2026"
        let i = AccidentKit.insurance(fromText: t)
        XCTAssertEqual(i.insurer, "GEICO")
        XCTAssertEqual(i.policy, "4012-55-21-88")
    }

    func testInsurerNamesAreWholeWords() {
        XCTAssertEqual(AccidentKit.insurance(fromText: "Model Series 3 sedan").insurer, "", "Erie is not in series")
    }

    func testPlateFromTheBackOfACar() {
        XCTAssertEqual(AccidentKit.plate(fromText: "ILLINOIS\nLAND OF LINCOLN\nBK7 4421\nDEALER"), "BK74421")
    }

    func testTheReportIsAPDF() {
        var r = AccidentKit.Report(); r.other.name = "John Sample"; r.photos = [UIImage(systemName: "car")!]
        let d = AccidentKit.pdf(r)
        XCTAssertEqual(String(data: d.prefix(4), encoding: .ascii), "%PDF")
    }
}
