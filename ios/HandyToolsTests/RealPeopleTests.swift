import XCTest
import CoreImage
@testable import HandyTools

/// 30 Nov, Manan's Video Studio recording: effects went on a huge cartoon statue behind the child.
final class RealPeopleTests: XCTestCase {
    /// A 400 × 300 picture's person mask: white only on the right half.
    private func mask(white: CGRect) -> CIImage {
        let full = CGRect(x: 0, y: 0, width: 400, height: 300)
        let white = CIImage(color: .white).cropped(to: white)
        return white.composited(over: CIImage(color: .black).cropped(to: full)).cropped(to: full)
    }

    func testAFaceOnAStatueLosesTheEffectAndTheChildKeepsIt() throws {
        let statue = try XCTUnwrap(FaceFun.face(box: CGRect(x: 40, y: 80, width: 150, height: 170), roll: 0))   // big, on black
        let child = try XCTUnwrap(FaceFun.face(box: CGRect(x: 280, y: 100, width: 50, height: 56), roll: 0))    // small, on white
        let m = mask(white: CGRect(x: 240, y: 0, width: 160, height: 300))
        let kept = FaceFun.onlyRealPeople([statue, child], person: m)
        XCTAssertEqual(kept.count, 1, "only the face on a person should be kept")
        XCTAssertEqual(kept.first?.center.x ?? 0, child.center.x, accuracy: 1, "the child's face, not the statue's")
    }

    func testNoPersonInThePictureLeavesTheFacesAlone() throws {
        let a = try XCTUnwrap(FaceFun.face(box: CGRect(x: 40, y: 80, width: 150, height: 170), roll: 0))
        let none = CIImage(color: .black).cropped(to: CGRect(x: 0, y: 0, width: 400, height: 300))
        XCTAssertEqual(FaceFun.onlyRealPeople([a], person: none).count, 1, "with no person found nothing is taken away")
        XCTAssertEqual(FaceFun.onlyRealPeople([a], person: nil).count, 1)
    }

    func testAPersonAndAStatueNeitherOnPersonDropsBoth() throws {
        let statue = try XCTUnwrap(FaceFun.face(box: CGRect(x: 40, y: 80, width: 150, height: 170), roll: 0))
        let m = mask(white: CGRect(x: 300, y: 0, width: 100, height: 40))   // a person is in the picture, away from the face
        XCTAssertTrue(FaceFun.onlyRealPeople([statue], person: m).isEmpty, "a face with no person under it gets no effect")
    }
}

/// 30 Nov: face warps pop in and pulse instead of sitting still.
final class WarpPunchTests: XCTestCase {
    func testWarpsPopInThenPulseWithoutEverVanishingOrTearing() {
        XCTAssertLessThan(FaceFun.punch(0), 0.4, "starts small")
        XCTAssertGreaterThan((0...50).map { FaceFun.punch(Double($0) / 100) }.max() ?? 0, 1.0, "overshoots on the way in")
        let later = (0..<300).map { FaceFun.punch(0.5 + Double($0) / 100) }
        XCTAssertGreaterThan(later.min() ?? 0, 0.85); XCTAssertLessThan(later.max() ?? 9, 1.2)
        XCTAssertTrue(FaceFun.warpIDs.isSubset(of: Set(FaceFun.effects.map(\.id))), "every pulsing id is a real effect")
    }
}
