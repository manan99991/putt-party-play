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
        let t = XCUIApplication.tenzy()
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
        // iOS 26/27 Shortcuts (29 Nov run): Library › Automation only says "No Automations", and its round + makes a new
        // shortcut. Apple's guide: an automation now lives on a shortcut — make the shortcut, then Edit › Automation and
        // pick the trigger. Walk exactly that, photographing every screen.
        let plus = shortcuts.buttons["New Shortcut"].firstMatch
        guard plus.waitForExistence(timeout: 10) else { shot("2-no-plus"); XCTFail("couldn't find + in Shortcuts: \(visible(shortcuts))"); return }
        plus.tap(); sleep(3); shot("2-new"); say("new shortcut: \(everything())")
        // "Describe a shortcut" opens first; the editor is one tap away.
        _ = tapNamed("Editor")
        shot("3-editor"); say("editor: \(everything())")
        for name in ["Add Action", "Search Actions", "Search for apps and actions", "Search"] where !shortcuts.searchFields.firstMatch.exists { _ = tapNamed(name) }
        guard shortcuts.searchFields.firstMatch.waitForExistence(timeout: 10) else { shot("3-no-search"); XCTFail("no action search: \(everything())"); return }
        let field = shortcuts.searchFields.firstMatch
        if field.isHittable { field.tap() } else { field.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }
        sleep(1)
        // The first keyboard shows a "slide to type" tip with Continue, which swallows the typing.
        if shortcuts.buttons["Continue"].exists { shortcuts.buttons["Continue"].tap(); sleep(1) }
        field.typeText("Tenzy")
        sleep(3); shot("4-search-tenzy")
        let texts = shortcuts.staticTexts.allElementsBoundByIndex.prefix(60).map(\.label)
        say("after searching Tenzy: \(texts)")
        let found = shortcuts.staticTexts["Save Where I Parked"].exists || shortcuts.buttons["Save Where I Parked"].exists
            || texts.contains { $0.localizedCaseInsensitiveContains("Save Where I Parked") }
        XCTAssertTrue(found, "Shortcuts doesn't offer Tenzy's Save Where I Parked — the steps on Find my car can't be followed")
        guard found else { return }
        _ = tapNamed("Save Where I Parked")
        shot("5-added"); say("added: \(everything())")

        // Now the trigger: Edit / ⓘ › Automation › Bluetooth (CarPlay if offered).
        var automation = tapNamed("Automation")
        if !automation { for name in ["info", "Edit", "Details", "Shortcut Details"] where !automation { if tapNamed(name) { shot("6-info-\(name)"); say("after \(name): \(everything())"); automation = tapNamed("Automation") } } }
        if !automation, tapNamed("New Shortcut, Actions Menu") || shortcuts.buttons.matching(NSPredicate(format: "label BEGINSWITH 'New Shortcut'")).firstMatch.exists {
            let menu = shortcuts.buttons.matching(NSPredicate(format: "label ENDSWITH 'Actions Menu'")).firstMatch
            if menu.exists { menu.tap(); sleep(2) }
            shot("6-menu"); say("actions menu: \(everything())")
            automation = tapNamed("Automation") || tapNamed("Add Automation")
        }
        shot("7-automation"); say("Automation found=\(automation): \(everything())")
        XCTAssertTrue(automation, "no Automation on the shortcut — step 2 can't be followed")
        let bt = tapNamed("Bluetooth")
        shot("8-bluetooth"); say("Bluetooth found=\(bt): \(everything())")
        XCTAssertTrue(bt, "no Bluetooth trigger — step 3 can't be followed")
        say("CarPlay trigger offered=\(shortcuts.descendants(matching: .any)["CarPlay"].exists)")
    }
}
