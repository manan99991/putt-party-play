import XCTest
@testable import HandyTools

/// Tester's own checks for 1.2.71, on fresh made-up words and numbers. Each failure line names the area.
final class ReleaseCheckTests: XCTestCase {
    private func steps(_ s: Describe.Said) -> [String]? {
        if case .plan(let p) = s { return Describe.ids(p.chain) }
        return nil
    }

    /// SAFETY: a "don't / keep" line never goes straight to a plan with the forbidden step, and when Tenzy asks,
    /// the highlighted first choice never holds it either.
    func testSafetyNeverDoesTheForbiddenStep() {
        let cases: [(String, String)] = [
            ("shrink this picture but the location must stay in it", "stripLocation"),
            ("it's a png, make the file lighter and leave it a png", "convertImage"),
            ("remove the gps from this heic, it has to stay heic", "convertImage"),
            ("take out the location, do not shrink it", "shrinkImage"),
            ("cut the last 5 seconds, the sound stays on", "videoMute"),
            ("mute this video but do not cut anything", "videoTrim"),
            ("make the video smaller, keep all of it", "videoTrim"),
            ("make a pdf of these photos, one photo per page, not a collage", "@collage"),
            ("rotate the video, don't shorten it", "videoTrim"),
            ("blur the faces, keep the location", "stripLocation"),
            ("quita la ubicación pero que siga siendo heic", "convertImage"),
            ("Ton entfernen, nichts abschneiden", "videoTrim"),
            ("réduis la photo sans enlever le lieu", "stripLocation"),
            ("riduci la foto, resta un png", "convertImage"),
            ("位置情報を消して、heicのままで", "convertImage"),
        ]
        for (s, bad) in cases {
            let r = Describe.read(s)
            if let st = steps(r) { XCTAssertFalse(st.contains(bad), "SAFETY | \(s) | went straight to \(st.joined(separator: "+"))") }
            if case .ask(let q) = r, let p = q.plans, !q.neutral {
                XCTAssertFalse(Describe.ids(p.0.chain).contains(bad), "SAFETY | \(s) | first choice holds \(bad)")
            }
        }
    }

    /// SAFETY: plain requests still plan without a needless question.
    func testPlainRequestsStillPlan() {
        for s in ["mute this video", "remove the location from this photo", "make this photo smaller", "trim the first 10 seconds of this video"] {
            if case .ask(let q) = Describe.read(s), q.question == L("Check this before Tenzy goes on") {
                XCTFail("SAFETY-PLAIN | \(s) | asked the safety question")
            }
        }
    }

    /// DECOUPER: French cut words ask which part to keep, whatever the form.
    func testFrenchCutAsks() {
        for s in ["découpe la fin de cette vidéo", "je veux découper 20 secondes de la vidéo"] {
            guard case .ask = Describe.read(s) else { XCTFail("DECOUPER | \(s) | didn't ask"); continue }
        }
    }

    /// NOTIFICATIONS: medicines never take the diary's or bedtime's place, even when the phone is nearly full of alerts.
    func testMedicinesLeaveRoom() {
        for (others, on) in [(0, 3), (20, 3), (40, 3), (52, 3), (58, 3), (61, 2)] {
            let r = MedSchedule.room(others: others, switchedOn: on)
            XCTAssertLessThanOrEqual(others + on + r, 64, "NOTIF-ROOM | others \(others) switched on \(on) | medicines get \(r), total \(others + on + r) > 64")
        }
    }

    /// NOTIFICATIONS: diary and bedtime have their own group; a finished-job tap returns the real page.
    func testGroupsAndTapPage() {
        XCTAssertEqual(AutomationGroups.group(id: "daydiary-evening").key, "diary", "NOTIF-GROUP | diary")
        XCTAssertEqual(AutomationGroups.group(id: "rest-bedtime").key, "rest", "NOTIF-GROUP | bedtime")
        XCTAssertEqual(AutomationGroups.group(id: "med-123").key, "med", "NOTIF-GROUP | medicine")
        XCTAssertNotEqual(AutomationGroups.group(id: "daydiary-evening").key, AutomationGroups.group(id: "med-1").key, "NOTIF-GROUP | diary folded into medicines")
        for page in ["collage", "receipts", "builder"] {
            XCTAssertEqual(OpenFromAlert.page(OpenFromAlert.finished(page)), page, "NOTIF-TAP | \(page)")
        }
    }
}
