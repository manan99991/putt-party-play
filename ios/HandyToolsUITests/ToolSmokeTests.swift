import XCTest

/// Opens every tool the way a real user would and asserts it renders without crashing. The app
/// supports `-route <id>` deep-linking (used for screenshots), so each tool is launched directly;
/// if a tool's view crashes on appear, the app leaves the foreground and the test fails for that id.
final class ToolSmokeTests: XCTestCase {

    /// Every tool in the catalog (App.swift TOOLS). HandyToolsTests.ToolCatalogCoverageTests fails the build if a tool
    /// is missing here — until 21 Nov this list had 25 of 65, so 40 tools were never opened by any test.
    static let toolIDs = [
        "studio", "procam", "video", "formatfix", "fitit", "scrub", "identify", "stitch",
        "qrwifi", "cleaner", "reclaim", "shrinkvideos", "shrinkphotos", "scan", "datagrab", "pdfredact", "sorted", "memory", "warranty",
        "textstudio", "thinking", "medreminder", "pricewatch", "planner", "brief", "daydiary", "untangle",
        "menu", "cards", "pdfannotate", "pdfconvert", "pdfpages", "pdfsign", "pdfprotect", "pdfsearchable",
        "pdfform", "zipmaker", "celebrate", "animate", "collage", "faceemoji", "comicstrip", "sticker",
        "audioconvert", "audiocompress", "ringtone", "audioedit", "audiomix", "audiotags", "audioclean", "meetingnotes",
        "soundboard", "translate", "voicenotes", "shield", "contacts", "light", "measure", "gpsdash",
        "audiolab", "rest", "seeread", "colorvision", "fileviewer", "pricecheck", "vault", "speechnotes",
        "audiostudio", "post", "invoice", "mileage", "pricelist", "funny", "beatreel", "trailer",
        // Older screens still reachable from other tools and links.
        "magnify", "shareready", "lens", "livecaptions", "describe", "meme", "scenes", "findphone", "fixit", "subfinder", "parksign", "billsplit", "accident", "inventory", "terms",
    ]

    override func setUp() { continueAfterFailure = true }

    /// Each tool takes ~18 s to open and read, so 80 tools in one test ran past XCTest's 240 s allowance and the
    /// runner killed the app ("Failed to terminate") — a time-out, not a hang. Ten tools per test keeps each under it.
    private func open(_ range: Range<Int>) {
        let ids = Array(Self.toolIDs[min(range.lowerBound, Self.toolIDs.count)..<min(range.upperBound, Self.toolIDs.count)])
        for id in ids { XCTContext.runActivity(named: "SMOKE \(id)") { _ in
            print("SMOKE| \(id) opening at \(Date())")   // in the CI log, so a failure names its tool
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", id, "-uitest"]
            app.launch()
            XCTAssertTrue(app.wait(for: .runningForeground, timeout: 25), "\(id): did not reach foreground")
            sleep(1)
            _ = app.debugDescription
            XCTAssertEqual(app.state, .runningForeground, "\(id): crashed on open")
            app.swipeUp()
            _ = app.debugDescription
            XCTAssertEqual(app.state, .runningForeground, "\(id): crashed when scrolled")
            app.terminate()
        } }
    }

    func testEveryToolOpensWithoutCrashingPart1() { open(0..<10) }
    func testEveryToolOpensWithoutCrashingPart2() { open(10..<20) }
    func testEveryToolOpensWithoutCrashingPart3() { open(20..<30) }
    func testEveryToolOpensWithoutCrashingPart4() { open(30..<40) }
    func testEveryToolOpensWithoutCrashingPart5() { open(40..<50) }
    func testEveryToolOpensWithoutCrashingPart6() { open(50..<60) }
    func testEveryToolOpensWithoutCrashingPart7() { open(60..<70) }
    func testEveryToolOpensWithoutCrashingPart8() { open(70..<80) }
    func testEveryToolOpensWithoutCrashingPart9() { open(80..<90) }

    func testHomePagesAndSearchRender() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 25))
        let search = app.textFields.firstMatch
        if search.waitForExistence(timeout: 10) {
            // 9 Dec: on a busy Mac the first tap sometimes landed before the field could take focus, and typeText
            // failed with "no keyboard focus" (app fine, nothing froze). Tap until the field has focus, then type.
            for _ in 0..<4 {
                search.tap()
                if (search.value(forKey: "hasKeyboardFocus") as? Bool) == true { break }
                _ = app.keyboards.firstMatch.waitForExistence(timeout: 3)
                if (search.value(forKey: "hasKeyboardFocus") as? Bool) == true { break }
            }
            search.typeText("pdf")
            XCTAssertEqual(app.state, .runningForeground, "search crashed")
        }
        app.terminate()
    }

    func testPaywallAndSettingsRender() {
        let app = XCUIApplication.tenzy()
        for route in ["paywall", "settings"] {
            app.launchArguments = ["-route", route, "-uitest"]
            app.launch()
            XCTAssertTrue(app.wait(for: .runningForeground, timeout: 25), "\(route) did not render")
            _ = app.descendants(matching: .any).count
            XCTAssertEqual(app.state, .runningForeground, "\(route) crashed")
            app.terminate()
        }
    }
}
