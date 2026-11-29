import XCTest

/// 29 Nov (Manan: "I followed the steps in the Shortcuts app and it said it can't send it to Tenzy"): every set of steps
/// the app tells a person to follow is followed here, in the real Shortcuts app on the simulator. If a step can't be
/// done the way the screen says, the build fails. Screenshots of every step are kept (SHORTCUTS| lines + PNGs).
final class InstructionTests: XCTestCase {
    private let shortcuts = XCUIApplication(bundleIdentifier: "com.apple.shortcuts")

    private func shot(_ name: String) {
        guard let dir = ProcessInfo.processInfo.environment["FACEFUN_OUT"] else { return }
        try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: dir).appendingPathComponent("sc-\(name).png"))
    }
    private func say(_ s: String) { print("SHORTCUTS| \(s)") }
    private func visible(_ app: XCUIApplication) -> [String] {
        app.buttons.allElementsBoundByIndex.prefix(40).filter { $0.exists && $0.isHittable }.map { $0.label }
    }

    /// Tenzy must have been opened once so iPhone knows its actions.
    private func openTenzyOnce() {
        let t = XCUIApplication()
        t.launchArguments = ["-route", "gpsdash", "-uitest"]
        t.launch()
        _ = t.wait(for: .runningForeground, timeout: 30)
        sleep(3)
        t.terminate()
    }

    /// Step 3 of "When you leave the car — automatically": search for Tenzy in Shortcuts and add Save Where I Parked.
    /// Checked from a new shortcut's action search, which lists the same actions an automation offers.
    func testSaveWhereIParkedIsInShortcuts() {
        openTenzyOnce()
        shortcuts.launch()
        guard shortcuts.wait(for: .runningForeground, timeout: 30) else { XCTFail("the Shortcuts app isn't on this simulator"); return }
        sleep(3)
        // First-run sheets ("Welcome", "Continue") can sit over it.
        for label in ["Continue", "Not Now", "OK", "Get Started"] where shortcuts.buttons[label].exists { shortcuts.buttons[label].tap(); sleep(1) }
        shot("1-open"); say("opened: \(visible(shortcuts))")

        // iOS 26 Shortcuts (29 Nov screenshot): it opens on "All Shortcuts" with a back button to Library and a round
        // "+" (New Shortcut). Automation is in Library. Walk there the way the steps say, photographing each screen.
        func everything() -> [String] {
            let b = shortcuts.buttons.allElementsBoundByIndex.prefix(40).filter(\.exists).map { "b:" + $0.label }
            let c = shortcuts.cells.allElementsBoundByIndex.prefix(30).filter(\.exists).map { "c:" + $0.label }
            let t = shortcuts.staticTexts.allElementsBoundByIndex.prefix(40).filter(\.exists).map { "t:" + $0.label }
            return b + c + t
        }
        func tapNamed(_ name: String) -> Bool {
            for q in [shortcuts.buttons, shortcuts.cells, shortcuts.staticTexts] {
                let e = q[name].firstMatch
                if e.exists && e.isHittable { e.tap(); sleep(2); return true }
            }
            let e = shortcuts.descendants(matching: .any).matching(NSPredicate(format: "label ==[c] %@", name)).firstMatch
            if e.exists { e.tap(); sleep(2); return true }
            return false
        }
        if shortcuts.navigationBars.buttons.firstMatch.exists, !shortcuts.descendants(matching: .any)["Automation"].exists {
            shortcuts.navigationBars.buttons.firstMatch.tap(); sleep(2)
        }
        shot("2-library"); say("library: \(everything())")
        let automation = tapNamed("Automation")
        shot("3-automation"); say("Automation found=\(automation): \(everything())")
        XCTAssertTrue(automation, "no Automation in Shortcuts — step 1 can't be followed")
        // "+" / "New Automation"
        // iOS 26: Automation shows "No Automations" and the same round + (labelled New Shortcut) makes a new automation.
        let plusAuto = tapNamed("New Automation") || tapNamed("New Shortcut") || tapNamed("Add") || tapNamed("Create Personal Automation")
        shot("4-new-automation"); say("new automation=\(plusAuto): \(everything())")
        let bt = tapNamed("Bluetooth")
        shot("5-bluetooth"); say("Bluetooth found=\(bt): \(everything())")
        XCTAssertTrue(bt, "no Bluetooth trigger in a new automation — step 2 can't be followed")
        let car = tapNamed("CarPlay")
        say("CarPlay trigger offered=\(car)")

        // The action itself: the same action search, from a new shortcut (the simulator has no car to pick).
        shortcuts.terminate(); shortcuts.launch(); _ = shortcuts.wait(for: .runningForeground, timeout: 20); sleep(2)
        let plus = shortcuts.buttons["New Shortcut"].firstMatch.exists ? shortcuts.buttons["New Shortcut"].firstMatch : shortcuts.buttons["Add"].firstMatch
        say("plus exists=\(plus.exists)")
        guard plus.exists else { shot("6-no-plus"); XCTFail("couldn't find + in Shortcuts: \(visible(shortcuts))"); return }
        plus.tap(); sleep(3); shot("6-new")
        say("new shortcut: \(everything())")
        for name in ["Add Action", "Search Actions", "Search for apps and actions"] where !shortcuts.searchFields.firstMatch.exists { _ = tapNamed(name) }
        let search = shortcuts.searchFields.firstMatch
        if !search.exists, shortcuts.buttons["Add Action"].exists { shortcuts.buttons["Add Action"].tap(); sleep(2) }
        guard shortcuts.searchFields.firstMatch.waitForExistence(timeout: 10) else { shot("4-no-search"); XCTFail("no action search: \(visible(shortcuts))"); return }
        shortcuts.searchFields.firstMatch.tap(); sleep(1)
        // The first keyboard shows a "slide to type" tip with Continue, which swallows the typing.
        if shortcuts.buttons["Continue"].exists { shortcuts.buttons["Continue"].tap(); sleep(1) }
        shortcuts.searchFields.firstMatch.tap()
        shortcuts.searchFields.firstMatch.typeText("Tenzy")
        sleep(3); shot("4-search-tenzy")
        let texts = shortcuts.staticTexts.allElementsBoundByIndex.prefix(60).map(\.label)
        say("after searching Tenzy: \(texts)")
        let found = shortcuts.staticTexts["Save Where I Parked"].exists || shortcuts.buttons["Save Where I Parked"].exists
            || texts.contains { $0.localizedCaseInsensitiveContains("Save Where I Parked") }
        XCTAssertTrue(found, "Shortcuts doesn't offer Tenzy's Save Where I Parked — the steps on Find my car can't be followed")
        if found {
            let item = shortcuts.staticTexts["Save Where I Parked"].exists ? shortcuts.staticTexts["Save Where I Parked"] : shortcuts.buttons["Save Where I Parked"]
            item.tap(); sleep(2); shot("5-added")
            say("added: \(shortcuts.staticTexts.allElementsBoundByIndex.prefix(30).map(\.label))")
        }
    }
}
