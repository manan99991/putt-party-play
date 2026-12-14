import XCTest
import UserNotifications
@testable import HandyTools

/// 14 Dec (found while porting Plan My Day to Android): a step's "Time for: …" notification opened Think it through
/// ("thinking"), not Plan My Day. The rule: a notification opens the page that sent it.
final class UntangleCheckInTests: XCTestCase {
    @MainActor func testStepNotificationsOpenPlanMyDay() throws {
        let start = Calendar.current.date(from: DateComponents(year: 2026, month: 12, day: 15, hour: 8))!
        let plan = UntanglePlan.make(from: "Shower, groceries: milk and eggs, finish report", start: start)
        let step = try XCTUnwrap(plan.steps.first { !$0.isRest })
        let c = UntangleCheckIns.content(for: step)
        XCTAssertEqual(c.userInfo["open"] as? String, "untangle", "a step's notification must open Plan My Day")
        XCTAssertTrue(c.title.contains(step.title))
        // Plan My Day is a real page id the app opens, and the Automations list files these under Plan My Day.
        XCTAssertTrue(TOOLS.contains { $0.id == UntangleCheckIns.page })
        XCTAssertEqual(AutomationGroups.group(id: UntangleCheckIns.prefix + step.id.uuidString, open: "untangle").tool, "untangle")
    }
}
