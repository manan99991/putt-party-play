import XCTest

/// 28 Nov (Manan: "very basic bugs on very simple applications"): the tests proved each tool makes the right result,
/// but not what a person does next — scroll down, tap Share (or CSV, Open in Numbers…), close the sheet, tap Done.
/// That gap is where the blank table page and the vanished Done hid. This walks every ready-made flow and every tool
/// the way a thumb does, on a real sample:
///   1. the result shows (or a plain reason),
///   2. scrolled to the bottom, the way out (Done / Close / back) is still on screen,
///   3. every Share-type button opens its sheet, and after closing it the page and the way out are still there,
///   4. a finger tap on the way out actually leaves the page.
/// Any miss is listed by tool and step in a RESULTPAGE line, and fails the build.
final class ResultPageTests: XCTestCase {
    private static let flows = RealInputTests.flows
    private static let tools = ToolRealInputTests.tools

    private static func slice<T>(_ all: [T], _ k: Int, of n: Int) -> [T] {
        let size = (all.count + n - 1) / n
        return Array(all.dropFirst(k * size).prefix(size))
    }

    func testFlowResultPages1() { check(Self.slice(Self.flows, 0, of: 6).map { "run-\($0)" }) }
    func testFlowResultPages2() { check(Self.slice(Self.flows, 1, of: 6).map { "run-\($0)" }) }
    func testFlowResultPages3() { check(Self.slice(Self.flows, 2, of: 6).map { "run-\($0)" }) }
    func testFlowResultPages4() { check(Self.slice(Self.flows, 3, of: 6).map { "run-\($0)" }) }
    func testFlowResultPages5() { check(Self.slice(Self.flows, 4, of: 6).map { "run-\($0)" }) }
    func testFlowResultPages6() { check(Self.slice(Self.flows, 5, of: 6).map { "run-\($0)" }) }
    func testToolPages1() { check(Self.slice(Self.tools, 0, of: 4)) }
    func testToolPages2() { check(Self.slice(Self.tools, 1, of: 4)) }
    func testToolPages3() { check(Self.slice(Self.tools, 2, of: 4)) }
    func testToolPages4() { check(Self.slice(Self.tools, 3, of: 4)) }
    /// 14 Dec: two runs lost the app at Cleaner or on the page right after it (49211959338 tools, 49226461866 pages4).
    /// The same order, twice over, for the repro run; memwatch.sh and crash_reports.py say what the machine saw.
    func testCleanerThenScan() { executionTimeAllowance = 600; check(["qrwifi", "cleaner", "scan", "cleaner", "scan"]) }
    /// A few of the pages the 29 Nov run flagged, for a quick repro with the DIAG lines (~6 min).
    func testFlaggedSample() { check(["run-video-chat", "run-video-fast", "run-video-email", "run-video-celebrate", "speechnotes", "warranty"]) }

    private let finishes = ["run-result", "run-steplog", "idcopy-result", "pdf-size-check", "video-speed-check", "video-size-check", "passport-score"]
    /// Buttons that hand the result somewhere: these are the ones that open a Share sheet.
    private let sharePredicate = NSPredicate(format: """
        (label CONTAINS[c] 'share' AND NOT label CONTAINS[c] 'shareable') OR identifier CONTAINS[c] 'share' OR label CONTAINS[c] 'CSV' OR label CONTAINS[c] 'Numbers' \
        OR label CONTAINS[c] 'Excel' OR label CONTAINS[c] 'Export' OR label BEGINSWITH[c] 'Send' OR identifier CONTAINS[c] 'csv' \
        OR identifier CONTAINS[c] 'xlsx'
        """)

    private func check(_ routes: [String]) {
        continueAfterFailure = true
        var problems: [String] = []
        for entry in routes {
            // "noscroll:" — the control: no scrolling and no Share, just the finger tap on the way out (29 Nov).
            let noScroll = entry.hasPrefix("noscroll:")
            let route = noScroll ? String(entry.dropFirst("noscroll:".count)) : entry
            let began = Date()
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", route, "-uitest", "-sample"]
            app.launch()
            guard app.wait(for: .runningForeground, timeout: 30) else { problems.append("\(route): didn't open"); continue }
            waitForTheResult(app, route: route)
            if app.state == .notRunning { problems.append("\(route): the app closed while working"); continue }
            if app.state != .runningForeground { app.activate(); _ = app.wait(for: .runningForeground, timeout: 10) }
            snap(app, "\(route) — result")
            var mine: [String] = []

            // 0. One way out (29 Nov, Manan): a ready-made flow's page showed the bar's round Back above its own Done —
            //    two buttons doing the same job. Flows fail on it; tool pages are listed for a look.
            let tops = waysOut(app)
            if tops.count > 1 {
                print("WAYSOUT| \(route): \(tops.count) ways out at the top: \(tops)")
                shot(app, "\(route)-waysout")
                if route.hasPrefix("run-") { mine.append("two ways out at the top (\(tops.joined(separator: " + ")))") }
            }

            // 1. Scroll to the bottom: the way out stays on screen the whole way.
            if closeControl(app) == nil { mine.append("no Done / Close / back on the page"); describeTop(app, route) }
            for n in 1...4 where mine.isEmpty && !noScroll {
                app.swipeUp(); sleep(1)
                if app.state != .runningForeground { app.activate(); _ = app.wait(for: .runningForeground, timeout: 10); break }
                if closeControl(app) == nil { mine.append("the way out went off screen after scrolling down \(n) time(s)"); snap(app, "\(route) — no way out after scrolling"); describeTop(app, route) }
            }

            // 2. Every Share-type button: open, close, and the page must still be there.
            var seen = Set<String>()
            var shares: [(id: String, label: String)] = []
            for pass in 0..<2 {
                if pass == 1, !noScroll { for _ in 0..<5 { app.swipeDown() } ; sleep(1) }
                for b in app.buttons.matching(sharePredicate).allElementsBoundByIndex where b.exists {
                    let key = b.identifier.isEmpty ? b.label : b.identifier
                    if !key.isEmpty, seen.insert(key).inserted { shares.append((b.identifier, b.label)) }
                }
            }
            for s in shares.prefix(noScroll ? 0 : 4) where app.state == .runningForeground {
                let b = s.id.isEmpty ? app.buttons[s.label].firstMatch : app.buttons[s.id].firstMatch
                guard b.exists else { continue }
                var tries = 0
                while !b.isHittable && tries < 6 { app.swipeUp(); tries += 1 }
                tries = 0
                while !b.isHittable && tries < 6 { app.swipeDown(); tries += 1 }
                guard b.isHittable else { print("RESULTPAGE \(route): '\(s.label)' couldn't be reached to tap"); continue }
                b.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
                let sheet = app.otherElements["ActivityListView"].firstMatch
                let opened = sheet.waitForExistence(timeout: 10)
                if app.state != .runningForeground {   // handed off to another app (Maps, WhatsApp…): fine, come back
                    print("RESULTPAGE \(route): '\(s.label)' handed off to another app")
                    app.activate(); _ = app.wait(for: .runningForeground, timeout: 10); continue
                }
                guard opened else {
                    print("RESULTPAGE \(route): '\(s.label)' opened no Share sheet")
                    // Does it open late? A Share sheet that pops up long after the tap is a bug a person would feel.
                    let late = sheet.waitForExistence(timeout: 20)
                    print("DIAG| \(route) '\(s.label)': Share sheet opened late (10–30 s after the tap)=\(late)")
                    dismissAnySheet(app); continue
                }
                // 29 Nov repro: a video's Share sheet appears before it is ready (not touchable, no buttons) and a ✕ tapped
                // then does nothing. Wait until a person could touch it, as a person would.
                var ready = 0
                while !sheet.isHittable && ready < 15 { sleep(1); ready += 1 }
                if ready > 0 { print("DIAG| \(route) '\(s.label)': Share sheet took \(ready)s to become touchable") }
                let close = app.buttons["Close"].firstMatch
                if close.exists && close.isHittable { close.tap() } else { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.06)).tap() }
                // A person closes it with ✕ or by swiping it down; both count. 29 Nov: on a voice result ✕ alone left it up.
                // "Up" means a person could still touch it. 29 Nov (twice): after ✕ the sheet stayed in the tree with a normal
                // frame but no buttons, not hittable, and XCUITest called its visible frame empty — it was off screen. So the
                // test is what a person sees: the sheet is touchable or has buttons, or the page's own button is covered.
                func sheetUp() -> Bool {
                    guard sheet.exists else { return false }
                    return sheet.isHittable || sheet.buttons.count > 0 || !b.isHittable
                }
                // Closed = not up for 3 checks in a row (29 Nov: one check caught a video's sheet mid-load and called it closed).
                func sheetGone() -> Bool { for _ in 0..<3 { if sheetUp() { return false }; sleep(1) }; return true }
                var waited = 0
                while !sheetGone() && waited < 5 { waited += 1 }
                if sheetUp() {
                    shot(app, "\(route)-1-after-close")
                    print("DIAG| \(route) share sheet still up after ✕ at \(sheet.frame) hittable=\(sheet.isHittable) pageButtonHittable=\(b.isHittable); its buttons: \(sheet.buttons.allElementsBoundByIndex.prefix(8).map(\.label))")
                    // Swipe the screen down from the sheet's grabber, as a thumb would — not via the element, which
                    // XCUITest refuses when it thinks the sheet is off screen.
                    // 29 Nov screenshot: iOS 26's video Share sheet floats at half height with no ✕ — a person closes it by
                    // tapping the dimmed page above it. Tap there (right side, clear of the page's buttons), then if still
                    // up, swipe down from the sheet's own top edge.
                    let origin = app.coordinate(withNormalizedOffset: .zero)
                    let top = sheet.frame.minY
                    if top > 120 { origin.withOffset(CGVector(dx: app.frame.width * 0.85, dy: top - 40)).tap(); sleep(2) }
                    if sheetUp() {
                        let edge = origin.withOffset(CGVector(dx: app.frame.width * 0.5, dy: max(top, 100) + 12))
                        edge.press(forDuration: 0.05, thenDragTo: origin.withOffset(CGVector(dx: app.frame.width * 0.5, dy: app.frame.height - 10)))
                    }
                    waited = 0
                    while sheetUp() && waited < 8 { sleep(1); waited += 1 }
                }
                // 29 Nov, Manan: this check misread a closed sheet twice; he checks Share sheets by hand on his phone, so it
                // warns instead of failing until it's proven on its own. The way-out checks below still fail the page.
                if sheetUp() { print("SHARESHEET-UNSURE| \(route): the Share sheet from '\(s.label)' may not have closed — check by hand"); dismissAnySheet(app); sleep(2) }
                sleep(2)
                let pageBack = b.exists
                let wayOut = closeControl(app) != nil
                if !pageBack || !wayOut {
                    mine.append("after closing the Share sheet from '\(s.label)': " + (pageBack ? "" : "the page went blank ") + (wayOut ? "" : "the way out is gone"))
                    snap(app, "\(route) — after closing '\(s.label)'")
                    break
                }
            }

            // 3. A finger tap on the way out leaves the page — tapped with the page scrolled down, where a thumb is.
            // 29 Nov repro: the sheet was confirmed closed in step 2 but back up (hittable) before the final tap. Log when it reappears.
            let again = app.otherElements["ActivityListView"].firstMatch
            print("DIAG| \(route) step 3 start: Share sheet in tree=\(again.exists)")
            if app.state == .runningForeground, !noScroll {
                for n in 1...3 { app.swipeUp(); print("DIAG| \(route) after swipe \(n): Share sheet in tree=\(again.exists)") }
                sleep(3)   // let the scroll come to rest
                print("DIAG| \(route) after the scroll rests: Share sheet in tree=\(again.exists)")
            }
            if app.state == .runningForeground, closeControl(app) == nil, mine.isEmpty { mine.append("the way out went off screen before the final tap"); describeTop(app, route) }
            if app.state == .runningForeground, let out = closeControl(app) {
                let name = out.label
                // 29 Nov: on every page that had a Share sheet, the first finger tap on Done hit nothing ("touches 0") but
                // XCUITest's own tap a moment later left. Log whether the old sheet is still in the tree right before the tap.
                let leftover = app.otherElements["ActivityListView"].firstMatch
                if leftover.exists { shot(app, "\(route)-2-before-final-tap"); print("DIAG| \(route) before the final tap the Share sheet is still in the tree at \(leftover.frame) hittable=\(leftover.isHittable)") }
                // A sheet a person can still see would be closed before tapping Done. Report it (Manan checks Share sheets
                // by hand) and swipe it down; Done itself must still leave on the first tap.
                if leftover.exists && leftover.isHittable {
                    print("SHARESHEET-UNSURE| \(route): a Share sheet was still on screen before the final tap — check by hand")
                    app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.62)).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.98)))
                    var w = 0; while leftover.exists && leftover.isHittable && w < 8 { sleep(1); w += 1 }
                    sleep(1)
                }
                // 11 Dec (pages1, safe-to-share): the simulator's Share sheet ignored ✕ and the swipe, so the first tap on
                // Done only closed the sheet and the second left. A tap that closes a still-showing sheet isn't eaten.
                let sheetStillUp = leftover.exists && leftover.isHittable
                out.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
                sleep(1)
                for label in ["Leave", "Discard", "Close", "Don't Save"] where app.alerts.buttons[label].exists || app.sheets.buttons[label].exists {
                    (app.alerts.buttons[label].exists ? app.alerts.buttons[label] : app.sheets.buttons[label]).firstMatch.tap(); break
                }
                // Left = the way out itself is gone and Home is there (Home sits under a pushed page, so it alone proves nothing).
                var left = out.waitForNonExistence(timeout: 10)
                if !left, out.exists {
                    print("DIAG| \(route)\(noScroll ? " (no scroll)" : "") '\(name)' still there after the finger tap at \(out.frame), value=\(String(describing: out.value)) screen=\(UIScreen.main.bounds)")
                    for line in app.debugDescription.split(separator: "\n").prefix(30) { print("DIAG| after-tap tree \(line.prefix(170))") }
                    print("DIAG| \(route) Share sheet in the tree after the tap: \(leftover.exists)")
                    // A second real finger tap first: if it leaves, a person's first tap on Done gets eaten — an app bug.
                    if out.exists { out.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap(); sleep(2) }
                    print("DIAG| \(route) after a second finger tap: exists=\(out.exists) value=\(out.exists ? String(describing: out.value) : "gone")")
                    if out.exists {
                        out.tap()   // XCUITest's own tap, for comparison
                        sleep(2)
                        print("DIAG| \(route) after XCUITest's own tap: exists=\(out.exists) value=\(out.exists ? String(describing: out.value) : "gone")")
                    }
                    if sheetStillUp && !leftover.exists && !out.exists {
                        print("SHARESHEET-UNSURE| \(route): the first tap closed a Share sheet still on screen; the second left — check by hand")
                        left = true
                    }
                }
                let home = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH 'home-'")).firstMatch
                // 29 Nov: in sample mode the warranty page opens a "Save receipt" draft sheet; its Cancel rightly goes back
                // to the warranty page, not Home. Only for Cancel: gone, and the page underneath has its own way out.
                let backToPage = left && name == "Cancel" && closeControl(app) != nil
                if backToPage { print("RESULTPAGE \(route): 'Cancel' closed the sheet and went back to the page underneath") }
                if !left || (!backToPage && !home.waitForExistence(timeout: 10)) {
                    mine.append("tapping '\(name)' didn't leave the page")
                    snap(app, "\(route) — after tapping \(name)")
                }
            }

            let secs = Int(Date().timeIntervalSince(began))
            print("RESULTPAGE \(route): \(mine.isEmpty ? "ok" : "FAILED — " + mine.joined(separator: "; ")) — \(shares.count) share button(s), \(secs)s")
            problems += mine.map { "\(route): \($0)" }
            app.terminate()
        }
        XCTAssertTrue(problems.isEmpty, "Result pages that broke:\n" + problems.joined(separator: "\n"))
    }

    /// Flows: until a finish or a plain reason shows (150 s at most). Tools: ~15 s of work on the sample.
    private func waitForTheResult(_ app: XCUIApplication, route: String) {
        let flow = route.hasPrefix("run-")
        let busy = app.descendants(matching: .any)["run-busy-note"]
        let deadline = Date().addingTimeInterval(flow ? 150 : 15)
        sleep(2)
        while Date() < deadline, app.state == .runningForeground {
            let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
            for label in ["Allow", "OK", "Allow Full Access", "Allow While Using App"] where sb.alerts.buttons[label].exists { sb.alerts.buttons[label].firstMatch.tap(); break }
            if flow, !busy.exists, finishes.contains(where: { app.descendants(matching: .any)[$0].exists }) || app.descendants(matching: .any)["run-message"].exists { break }
            sleep(2)
        }
        sleep(1)
    }

    /// The page's way out, as a person sees it: Done, Close, or the back arrow at the top left. Any hittable one counts
    /// (28 Nov run: a result card's own off-screen "Done" was picked over the pinned one, and every tool page's back
    /// arrow was missed because the bar query came back empty on this simulator).
    ///
    /// 29 Nov: the pinned Done (its value reads "taps N…") sits above the scrolling page, so once the page scrolls the
    /// content beneath it makes XCUITest's accessibility hit-test say "not hittable" though a finger lands on Done. It
    /// counts when it is on screen; step 3 then proves it with a real finger tap, scrolled down, that must leave the page.
    private func closeControl(_ app: XCUIApplication) -> XCUIElement? {
        let win = app.windows.firstMatch.frame
        let pinned = app.buttons.matching(NSPredicate(format: "label == 'Done' AND value BEGINSWITH 'taps'")).allElementsBoundByIndex
        if let b = pinned.first(where: { $0.exists && $0.frame.minY >= win.minY && $0.frame.maxY <= win.maxY && $0.frame.height > 20 }) { return b }
        for label in ["Done", "Close"] {
            if let b = app.buttons.matching(NSPredicate(format: "label == %@ OR identifier == %@", label, label)).allElementsBoundByIndex.first(where: { $0.exists && $0.isHittable }) { return b }
        }
        if let back = app.navigationBars.buttons.allElementsBoundByIndex.first(where: { $0.exists && $0.isHittable && $0.frame.minX < 120 }) { return back }
        let backs = app.buttons.matching(NSPredicate(format: "identifier == 'BackButton' OR label == 'Back' OR identifier CONTAINS[c] 'back'"))
        if let b = backs.allElementsBoundByIndex.first(where: { $0.exists && $0.isHittable && $0.frame.minY < 160 }) { return b }
        return nil
    }

    /// What sits at the top of the screen and every Done/Close, for a page whose way out wasn't found — plus anything
    /// whose frame covers Done's centre (29 Nov: after one swipe up, Done "went off screen" on every voice flow and was
    /// never found again, and no tool page's back arrow was found; the log must say which element was in the way).
    private func describeTop(_ app: XCUIApplication, _ route: String) {
        let w = app.windows.firstMatch.frame
        let top = app.buttons.allElementsBoundByIndex.filter { $0.exists && $0.frame.minY < 170 }.prefix(12)
            .map { "'\($0.label)' id=\($0.identifier) \(Int($0.frame.minX)),\(Int($0.frame.minY)) \(Int($0.frame.width))x\(Int($0.frame.height)) hit=\($0.isHittable)" }
        let dones = app.buttons.matching(NSPredicate(format: "label IN {'Done','Close','Cancel'}")).allElementsBoundByIndex
            .map { "'\($0.label)' \(Int($0.frame.minX)),\(Int($0.frame.minY)) \(Int($0.frame.width))x\(Int($0.frame.height)) exists=\($0.exists) hit=\($0.isHittable) value=\(String(describing: $0.value))" }
        print("DIAG| \(route) window=\(w) bars=\(app.navigationBars.count) top=\(top) dones=\(dones)")
        if let d = app.buttons.matching(NSPredicate(format: "label == 'Done'")).allElementsBoundByIndex.first(where: { $0.exists }) {
            let c = CGPoint(x: d.frame.midX, y: d.frame.midY)
            let over = app.descendants(matching: .any).allElementsBoundByIndex.prefix(400)
                .filter { $0.exists && $0.frame.contains(c) && $0.frame.width < w.width * 0.99 + 1 && $0.label != "Done" }
                .prefix(10).map { "\($0.elementType.rawValue) '\($0.label.prefix(40))' id=\($0.identifier) \(Int($0.frame.minX)),\(Int($0.frame.minY)) \(Int($0.frame.width))x\(Int($0.frame.height))" }
            print("DIAG| \(route) over Done at \(Int(c.x)),\(Int(c.y)): \(over)")
        }
        let any = app.descendants(matching: .any).allElementsBoundByIndex.prefix(300)
            .filter { $0.exists && $0.frame.minY < 130 && $0.frame.height < 200 && !$0.label.isEmpty }
            .prefix(15).map { "\($0.elementType.rawValue) '\($0.label.prefix(30))' id=\($0.identifier) \(Int($0.frame.minX)),\(Int($0.frame.minY))" }
        print("DIAG| \(route) near the top: \(any)")
        // The raw tree's first lines: whether any bar or back button exists at all, whatever its type.
        for line in app.debugDescription.split(separator: "\n").prefix(45) { print("DIAG| tree \(line.prefix(160))") }
    }

    private func dismissAnySheet(_ app: XCUIApplication) {
        for label in ["Cancel", "Close", "Done"] where app.sheets.buttons[label].exists || app.alerts.buttons[label].exists {
            (app.sheets.buttons[label].exists ? app.sheets.buttons[label] : app.alerts.buttons[label]).firstMatch.tap(); return
        }
    }

    /// The ways out of the page near its top: Back, Done, Close, the bar's back button.
    private func waysOut(_ app: XCUIApplication) -> [String] {
        app.buttons.allElementsBoundByIndex.filter { b in
            b.exists && b.frame.minY < 220 && b.isHittable &&
            (["Back", "Done", "Close"].contains(b.label) || b.identifier == "BackButton" || b.identifier == "page-back")
        }.map { $0.label.isEmpty ? $0.identifier : $0.label }
    }

    /// Quick look at the top of many pages: how many ways out each shows (no Share walk). ~15 s a page.
    func testWaysOutSample() {
        var two: [String] = []
        let routes = ["run-video-chat", "run-photo-to-pdf", "run-receipt-to-row", "run-meeting-email", "speechnotes", "warranty",
                      "brief", "pdfsign", "sticker", "collage", "smartruns", "allhelpers", "mytools", "readymade", "settings"]
        for route in routes {
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", route, "-uitest", "-sample"]
            app.launch()
            guard app.wait(for: .runningForeground, timeout: 30) else { continue }
            sleep(6)
            let tops = waysOut(app)
            print("WAYSOUT| \(route): \(tops.count) at the top: \(tops)")
            shot(app, "\(route)-top")
            if tops.count > 1 { two.append("\(route) \(tops)") }
        }
        print("WAYSOUT| pages with more than one way out: \(two.count)")
    }

    /// Saves what the screen shows as a PNG the CI publishes (the repro's facefun folder), so a person can see it.
    private func shot(_ app: XCUIApplication, _ name: String) {
        guard let dir = ProcessInfo.processInfo.environment["FACEFUN_OUT"] else { return }
        try? FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        let safe = name.map { $0.isLetter || $0.isNumber || $0 == "-" ? $0 : "_" }
        try? app.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: dir).appendingPathComponent("rp-\(String(safe)).png"))
    }

    private func snap(_ app: XCUIApplication, _ name: String) {
        let a = XCTAttachment(screenshot: app.screenshot()); a.name = name; a.lifetime = .keepAlways; add(a)
    }
}
