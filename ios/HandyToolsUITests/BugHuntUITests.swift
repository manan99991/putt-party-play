import XCTest

/// The nightly bug hunt's screen half (25 Dec, Manan: "UI shrinking after using the microphone" and the bugs like it, found
/// before he finds them). Runs only in the bug hunt workflow (BUGHUNT=1).
///
/// Crawl: every screen, then each thing that has broken a screen before — the microphone, the keyboard, search, the Share
/// sheet, going to the background and back, turning the phone — and the screen is measured again. Any size change, text
/// off the screen, no way to close, a sideways scroller or developer text on screen is a finding, with a screenshot.
/// The workflow runs the crawl a second time in dark mode at the largest text size (BUGHUNT_PASS names the pass).
///
/// Monkey: random taps for BUGHUNT_MONKEY_SECS per tool; a crash, or the screen not answering for over 2 s, is a finding.
final class BugHuntUITests: XCTestCase {
    private var env: [String: String] { ProcessInfo.processInfo.environment }
    private var pass: String { env["BUGHUNT_PASS"] ?? "light" }
    override func setUpWithError() throws {
        continueAfterFailure = true
        if env["BUGHUNT"] != "1" { throw XCTSkip("bug hunt only (BUGHUNT=1)") }
        executionTimeAllowance = 3600
    }
    static let screens = ["home", "settings", "paywall"] + ToolSmokeTests.toolIDs

    // MARK: findings
    private var found = 0
    private func finding(_ app: XCUIApplication, _ cls: String, _ screen: String, _ why: String) {
        found += 1
        let tag = "\(pass)-\(screen)-\(cls)".replacingOccurrences(of: " ", with: "_")
        let shot = XCUIScreen.main.screenshot()
        let a = XCTAttachment(screenshot: shot); a.name = tag; a.lifetime = .keepAlways; add(a)
        if let dir = env["BUGHUNT_SHOTS"] {
            try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
            try? shot.pngRepresentation.write(to: URL(fileURLWithPath: dir).appendingPathComponent("\(tag)-\(found).png"))
        }
        print("BUGHUNT|FAIL|\(cls)|\(pass) · \(screen)|\(why.replacingOccurrences(of: "\n", with: " "))|shot=\(tag)-\(found).png")
    }

    // MARK: what the screen looks like, as numbers
    private struct Look { var sizes: [String: CGSize] = [:]; var texts: [(String, CGRect)] = [] }
    private func look(_ app: XCUIApplication) -> Look {
        var l = Look()
        guard let snap = try? app.snapshot() else { return l }
        var seen: [String: Int] = [:]
        func walk(_ e: XCUIElementSnapshot) {
            let t = e.elementType
            if [.staticText, .button, .textField, .textView, .image, .searchField, .cell, .switch].contains(t), e.frame.width > 1, e.frame.height > 1 {
                let base = "\(t.rawValue)|\(e.identifier)|\(e.label.prefix(40))"; let n = seen[base, default: 0]; seen[base] = n + 1
                l.sizes["\(base)#\(n)"] = e.frame.size
                if t == .staticText, !e.label.isEmpty { l.texts.append((e.label, e.frame)) }
            }
            e.children.forEach(walk)
        }
        walk(snap)
        return l
    }
    private func compare(_ app: XCUIApplication, _ before: Look, _ screen: String, after event: String) {
        let now = look(app)
        var changed: [String] = []
        for (k, s) in before.sizes { if let t = now.sizes[k], abs(t.width - s.width) > 2 || abs(t.height - s.height) > 2 {
            changed.append("\(k.split(separator: "|").dropFirst().joined(separator: " ").prefix(40)) \(Int(s.width))×\(Int(s.height))→\(Int(t.width))×\(Int(t.height))")
        } }
        if changed.count >= 2 { finding(app, "size-change", screen, "after \(event) \(changed.count) things changed size: " + changed.prefix(4).joined(separator: "; ")) }
    }

    static func developerText(_ s: String) -> String? {
        let pats = [#"(?:\b[0-9A-Fa-f]{2}\s){6,}"#, #"\b0x[0-9A-Fa-f]{4,}"#, #"Error Domain="#, #"Optional\("#, #"\bNSError\b"#, #"\.swift\b"#, #"\bCode=-?\d+"#,
                    #"\bnil\b"#, #"\\\("#, #"%@|%d\b"#, #"^[a-z]+\.[a-z]+[A-Z]\w*$"#, #"^[a-z]+[A-Z]\w+$"#, #"\{\w+\}"#, #"TODO|FIXME|lorem ipsum"#]
        for p in pats where s.range(of: p, options: .regularExpression) != nil { return p }
        return nil
    }
    private func staticChecks(_ app: XCUIApplication, _ screen: String, _ l: Look) {
        let w = app.windows.firstMatch.frame
        for (t, f) in l.texts {
            if let p = Self.developerText(t) { finding(app, "developer-text", screen, "“\(t.prefix(80))” (\(p))") }
            if f.minX < -1 || f.maxX > w.maxX + 1 { finding(app, "clipped-text", screen, "“\(t.prefix(60))” runs off the side (x \(Int(f.minX))…\(Int(f.maxX)) of \(Int(w.width)))") }
        }
        if screen != "home" {
            let close = app.buttons.matching(NSPredicate(format: "label IN {'Close','Done','Back','Cancel','Dismiss'} OR identifier CONTAINS[c] 'close' OR identifier CONTAINS[c] 'back'")).firstMatch
            if !close.exists && !app.navigationBars.buttons.firstMatch.exists { finding(app, "no-close", screen, "no Close/Back button on this screen") }
        }
        for s in app.scrollViews.allElementsBoundByIndex.prefix(8) + app.collectionViews.allElementsBoundByIndex.prefix(4) where s.exists {
            let f = s.frame
            guard f.width > 100, f.height < w.height * 0.6 else { continue }
            let kids = s.descendants(matching: .any).matching(NSPredicate(format: "elementType IN {%d, %d, %d}", XCUIElement.ElementType.button.rawValue,
                                                                         XCUIElement.ElementType.staticText.rawValue, XCUIElement.ElementType.cell.rawValue)).allElementsBoundByIndex.prefix(40)
            if kids.contains(where: { $0.frame.minX > f.maxX + 4 && abs($0.frame.midY - f.midY) < f.height }) {
                finding(app, "sideways-scroller", screen, "a row that scrolls sideways (items past the right edge at y \(Int(f.minY)))")
            }
        }
    }

    private func launch(_ screen: String) -> XCUIApplication {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", screen, "-uitest"]
        app.launch()
        _ = app.wait(for: .runningForeground, timeout: 25); sleep(2)
        return app
    }
    private func tapEmpty(_ app: XCUIApplication) { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.06)).tap() }

    private func crawl(_ range: Range<Int>) {
        let ids = Array(Self.screens[min(range.lowerBound, Self.screens.count)..<min(range.upperBound, Self.screens.count)])
        for id in ids { XCTContext.runActivity(named: "CRAWL \(id)") { _ in
            print("BUGHUNT|CRAWL|\(pass)|\(id)")
            let app = launch(id)
            guard app.state == .runningForeground else { finding(app, "crash", id, "crashed on open"); return }
            let base = look(app)
            staticChecks(app, id, base)
            // the keyboard (and search, on screens with a box)
            let box = app.textFields.firstMatch.exists ? app.textFields.firstMatch : app.searchFields.firstMatch.exists ? app.searchFields.firstMatch : app.textViews.firstMatch
            if box.exists, box.isHittable {
                box.tap(); _ = app.keyboards.firstMatch.waitForExistence(timeout: 3); box.typeText("receipts"); sleep(2)
                tapEmpty(app); sleep(1)
                if app.keyboards.firstMatch.exists { finding(app, "keyboard-stays", id, "tapping empty space didn't close the keyboard") }
                // clear what was typed so the screen can go back to how it was
                if let v = box.value as? String, !v.isEmpty, v != box.placeholderValue { box.tap(); box.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: v.count)); tapEmpty(app) }
                sleep(1)
                // The "Tools that do this" panel legitimately changes the layout while words are in the box, so the only
                // size check here is the keyboard-gone one above; the microphone keeps its own size check (words shrinking is a real bug).
            }
            // the microphone
            let mic = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] 'micro' OR label CONTAINS[c] 'dictat' OR label CONTAINS[c] 'speak' OR label CONTAINS[c] 'say it' OR identifier CONTAINS[c] 'mic'")).firstMatch
            if mic.exists, mic.isHittable {
                mic.tap(); sleep(3)
                if app.state != .runningForeground { finding(app, "crash", id, "crashed when the microphone was used"); return }
                let stop = app.buttons.matching(NSPredicate(format: "label CONTAINS[c] 'stop' OR label CONTAINS[c] 'done' OR identifier CONTAINS[c] 'mic'")).firstMatch
                if stop.exists, stop.isHittable { stop.tap() }; sleep(2); tapEmpty(app); sleep(1)
                compare(app, base, id, after: "using the microphone")
            }
            // the Share sheet
            let share = app.buttons.matching(NSPredicate(format: "label == 'Share' OR identifier CONTAINS[c] 'share'")).firstMatch
            if share.exists, share.isHittable {
                share.tap(); sleep(3)
                let sheet = app.otherElements["ActivityListView"]
                if sheet.exists { app.buttons.matching(NSPredicate(format: "label IN {'Close','Cancel'}")).firstMatch.tap() } else { app.swipeDown() }
                sleep(2); compare(app, base, id, after: "opening and closing the Share sheet")
            }
            // background and back (compared against the settled screen, after any typing/mic, not the clean first look)
            let settled = look(app)
            XCUIDevice.shared.press(.home); sleep(2); app.activate(); sleep(2)
            if app.state != .runningForeground { finding(app, "crash", id, "didn't come back from the background") }
            else { compare(app, settled, id, after: "going to the background and back") }
            // turning the phone
            XCUIDevice.shared.orientation = .landscapeLeft; sleep(2)
            if app.state != .runningForeground { finding(app, "crash", id, "crashed when the phone was turned") }
            XCUIDevice.shared.orientation = .portrait; sleep(2)
            compare(app, settled, id, after: "turning the phone and back")
            app.closeBetweenTools()
        } }
        XCTAssertEqual(found, 0, "\(found) screen findings — see BUGHUNT|FAIL lines")
    }

    private func monkey(_ range: Range<Int>) {
        let secs = Double(env["BUGHUNT_MONKEY_SECS"] ?? "45") ?? 45
        let ids = Array(ToolSmokeTests.toolIDs[min(range.lowerBound, ToolSmokeTests.toolIDs.count)..<min(range.upperBound, ToolSmokeTests.toolIDs.count)])
        var rng = SystemRandomNumberGenerator()
        for id in ids { XCTContext.runActivity(named: "MONKEY \(id)") { _ in
            let app = launch(id); let end = Date().addingTimeInterval(secs); var taps = 0, slow = 0
            while Date() < end {
                if app.state == .notRunning { finding(app, "crash", id, "crashed after \(taps) random taps"); _ = launch(id); continue }
                if app.state != .runningForeground { app.activate(); sleep(1); continue }   // a tap opened another app (Settings, Safari…)
                let t0 = Date()
                let kids = app.descendants(matching: .any).matching(NSPredicate(format: "elementType IN {%d,%d,%d,%d}", XCUIElement.ElementType.button.rawValue,
                    XCUIElement.ElementType.cell.rawValue, XCUIElement.ElementType.switch.rawValue, XCUIElement.ElementType.segmentedControl.rawValue)).allElementsBoundByIndex
                let answered = Date().timeIntervalSince(t0)
                if answered > 2 { slow += 1; if slow >= 2 { finding(app, "freeze", id, String(format: "the screen didn't answer for %.1f s (after %d taps)", answered, taps)); slow = 0 } } else { slow = 0 }
                let pick = kids.filter { $0.exists && $0.isHittable && !["Delete", "Erase", "Buy", "Subscribe", "Restore Purchases"].contains($0.label) }
                if !pick.isEmpty, Int.random(in: 0..<5, using: &rng) > 0 { pick.randomElement(using: &rng)?.tap() }
                else { app.coordinate(withNormalizedOffset: CGVector(dx: Double.random(in: 0.05...0.95, using: &rng), dy: Double.random(in: 0.1...0.95, using: &rng))).tap() }
                if Int.random(in: 0..<12, using: &rng) == 0 { app.swipeUp() }
                taps += 1
            }
            print("BUGHUNT|MONKEY|\(id)|\(taps) taps")
            app.closeBetweenTools()
        } }
        XCTAssertEqual(found, 0, "\(found) monkey findings — see BUGHUNT|FAIL lines")
    }

    func testCrawl01() { crawl(0..<10) }; func testCrawl02() { crawl(10..<20) }; func testCrawl03() { crawl(20..<30) }
    func testCrawl04() { crawl(30..<40) }; func testCrawl05() { crawl(40..<50) }; func testCrawl06() { crawl(50..<60) }
    func testCrawl07() { crawl(60..<70) }; func testCrawl08() { crawl(70..<80) }; func testCrawl09() { crawl(80..<90) }; func testCrawl10() { crawl(90..<100) }
    func testMonkey01() { monkey(0..<10) }; func testMonkey02() { monkey(10..<20) }; func testMonkey03() { monkey(20..<30) }
    func testMonkey04() { monkey(30..<40) }; func testMonkey05() { monkey(40..<50) }; func testMonkey06() { monkey(50..<60) }
    func testMonkey07() { monkey(60..<70) }; func testMonkey08() { monkey(70..<80) }; func testMonkey09() { monkey(80..<90) }
}
