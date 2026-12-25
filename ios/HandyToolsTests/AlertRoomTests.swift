import XCTest
import UserNotifications
@testable import HandyTools

/// 25 Dec (Manan: no "How was your day" and no bedtime alert, though both were on): with 30 medicines and every
/// autorun on, the diary, bedtime and monthly review keep their places under iPhone's 64, and medicines take only
/// what's left.
@MainActor final class AlertRoomTests: XCTestCase {
    func testRoomIsHeldForTheOthers() {
        XCTAssertEqual(MedSchedule.room(others: 0, switchedOn: 0), 56)
        XCTAssertEqual(MedSchedule.room(others: 10, switchedOn: 3), 50)
        XCTAssertEqual(MedSchedule.room(others: 60, switchedOn: 3), 8, "medicines always keep their nearest doses")
    }

    func testEverythingOnStillFits() async throws {
        let center = UNUserNotificationCenter.current()
        let s = await center.notificationSettings()
        try XCTSkipUnless(s.authorizationStatus == .authorized || s.authorizationStatus == .provisional, "notifications not allowed in this test app")
        center.removeAllPendingNotificationRequests()
        let d = UserDefaults.standard
        d.set(true, forKey: "daydiary.remind"); d.set(21, forKey: "daydiary.hour"); d.set(true, forKey: MonthReviewNotify.onKey)
        await RestNight.set(on: true, hour: 22, minute: 0)
        // Every autorun on: none of them may book anything ahead.
        for k in SmartRuns.Kind.allCases { var p = SmartRunStore.shared.plan(k); p.on = true; SmartRunStore.shared.set(k, p) }
        AlertKeep.rebook()
        try await Task.sleep(nanoseconds: 1_000_000_000)
        let meds: [Med] = (0..<30).map { i in var m = Med(); m.name = "Med \(i)"; m.dose = "1"; m.times = [TimeOfDay(hour: 6 + i % 15, minute: (i * 7) % 60)]; m.start = Calendar.current.startOfDay(for: Date()); return m }
        // What MedStore.reschedule does: room from what's booked, then the doses.
        let others = await center.pendingNotificationRequests().filter { !$0.identifier.hasPrefix("med-") }.count
        MedSchedule.budget = MedSchedule.room(others: others, switchedOn: 0)
        MedSchedule.apply(MedSchedule.plans(meds).plans)
        try await Task.sleep(nanoseconds: 3_000_000_000)
        let ids = await center.pendingNotificationRequests().map(\.identifier)
        print("ROOM| booked \(ids.count): meds \(ids.filter { $0.hasPrefix("med-") }.count), others \(ids.filter { !$0.hasPrefix("med-") })")
        XCTAssertLessThanOrEqual(ids.count, 64, "past 64 iPhone quietly drops some")
        XCTAssertTrue(ids.contains(DayDiary.reminderID), "the diary alert lost its place")
        XCTAssertTrue(ids.contains(RestNight.id), "the bedtime alert lost its place")
        XCTAssertTrue(ids.contains(MonthReviewNotify.reminderID), "the monthly review lost its place")
        XCTAssertFalse(ids.contains { $0.hasPrefix("smartrun.") }, "an autorun booked an alert ahead")
        XCTAssertGreaterThan(ids.filter { $0.hasPrefix("med-") }.count, 20, "medicines got too little room")
        MedSchedule.budget = MedSchedule.most; center.removeAllPendingNotificationRequests()
        for k in SmartRuns.Kind.allCases { var p = SmartRunStore.shared.plan(k); p.on = false; SmartRunStore.shared.set(k, p) }
        await RestNight.set(on: false, hour: 22, minute: 0); d.set(false, forKey: "daydiary.remind"); d.set(false, forKey: MonthReviewNotify.onKey)
    }
}
