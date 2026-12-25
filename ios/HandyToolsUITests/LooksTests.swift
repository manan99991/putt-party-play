import XCTest

/// How every page looks, not what it makes. Each page is opened at normal and at the largest text, in light and in dark, at its top and at
/// its end; the pictures go on contact sheets to be looked at by eye, and what can be measured is measured: a page that ends in an empty
/// strip above the tab bar, things under a bar, cut-off words, overlaps, buttons smaller than 44 points, rows out of line.
/// Runs only when LOOKS_DIR is given (.github/workflows/looks.yml), on the smallest and on a large iPhone.
final class LooksTests: XCTestCase {
    static let pages = ["home", "mystuff", "settingstab", "allhelpers", "buildhelper", "builder", "builderdemo", "mytools", "readymade", "automations", "myreminders", "results",
                        "sheets", "askstuff", "recentlydeleted", "smartruns", "smartreceipts", "smartdrives", "smartvideos", "smartposts", "smartcollage", "smartcards", "smartpapers",
                        "smartweek", "smartcontacts", "smartmemos", "smartinvoices", "smarttidy", "settings", "alltools", "setup", "privacy", "paywall",
                        "onboarding1", "category-camera", "category-photos", "category-video", "category-pdf", "category-audio", "category-words", "category-day", "category-phone", "category-business"]
    override func setUp() { continueAfterFailure = true; executionTimeAllowance = 14400 }

    func testHowEveryPageLooks() throws {
        let env = ProcessInfo.processInfo.environment
        guard let dir = env["LOOKS_DIR"] else { throw XCTSkip("only in the looks workflow") }
        try FileManager.default.createDirectory(atPath: dir, withIntermediateDirectories: true)
        let only = env["LOOKS_ROUTES"]?.split(separator: " ").map(String.init) ?? [], from = Int(env["LOOKS_FROM"] ?? "") ?? 0
        let all = only.isEmpty ? Self.pages + ToolSmokeTests.toolIDs : only
        var found: [String] = []
        for (i, page) in all.enumerated() where i >= from {
            var shots: [UIImage] = []
            for size in ["UICTContentSizeCategoryL", "UICTContentSizeCategoryAccessibilityXXXL"] {
                XCUIDevice.shared.appearance = .light
                let app = XCUIApplication.tenzy(), big = size.hasSuffix("XXXL")
                app.launchArguments = ["-route", page, "-uitest", "-sample", "-UIPreferredContentSizeCategoryName", size]
                app.launch()
                guard app.wait(for: .runningForeground, timeout: 30) else { found.append("\(page)|didn't open"); continue }
                usleep(2_500_000); allow()
                let where_ = "\(page)|\(big ? "largest" : "normal")"
                shots.append(XCUIScreen.main.screenshot().image)
                if let s = try? app.snapshot() { found += Looks.faults(s, end: false).map { "\(where_)|top|\($0)" } }
                if !big { try? app.performAccessibilityAudit(for: [.textClipped]) { issue in found.append("\(where_)|top|cut-off words: \(issue.element?.label.prefix(60) ?? "?")"); return true } }
                XCUIDevice.shared.appearance = .dark; usleep(900_000)
                shots.append(XCUIScreen.main.screenshot().image)
                for _ in 0..<(big ? 9 : 5) { app.swipeUp(velocity: .fast) }
                usleep(700_000)
                shots.append(XCUIScreen.main.screenshot().image)
                if let s = try? app.snapshot() {
                    found += Looks.faults(s, end: true).map { "\(where_)|end|\($0)" }
                    if let strip = Looks.deadStrip(s, picture: shots[shots.count - 1]) { found.append("\(where_)|end|\(strip)") }
                }
                XCUIDevice.shared.appearance = .light; usleep(900_000)
                shots.append(XCUIScreen.main.screenshot().image)
                app.closeBetweenTools()
            }
            let sheet = Looks.sheet(shots, titled: page)
            try? sheet.write(to: URL(fileURLWithPath: dir).appendingPathComponent(String(format: "%03d-%@.jpg", i, page)))
            try? found.joined(separator: "\n").write(toFile: dir + "/faults.txt", atomically: true, encoding: .utf8)
            print("LOOKS| \(i + 1) of \(all.count) \(page)")
        }
        XCUIDevice.shared.appearance = .light
    }

    /// A system prompt is answered, so it isn't over every picture.
    private func allow() {
        let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for l in ["Allow", "OK", "Allow Full Access", "Allow While Using App"] where sb.alerts.buttons[l].exists { sb.alerts.buttons[l].firstMatch.tap(); break }
    }
}

enum Looks {
    private static func all(_ s: XCUIElementSnapshot) -> [XCUIElementSnapshot] { [s] + s.children.flatMap(all) }
    private static func name(_ e: XCUIElementSnapshot) -> String { String((e.label.isEmpty ? e.identifier : e.label).prefix(50)).replacingOccurrences(of: "\n", with: " ") }

    /// What can be told from the frames alone.
    static func faults(_ root: XCUIElementSnapshot, end: Bool) -> [String] {
        let screen = (root.children.first { $0.elementType == .window } ?? root).frame, every = all(root)
        guard screen.width > 0 else { return ["couldn't be measured"] }
        let seen = every.filter { $0.frame.width > 1 && $0.frame.height > 1 && $0.frame.intersects(screen) }
        let tabs = seen.filter { ["builder-entry", "mystuff-tab", "settings-tab"].contains($0.identifier) && $0.elementType == .button && $0.frame.minY > screen.height * 0.8 }
        let bar = tabs.count > 1 ? tabs.map(\.frame.minY).min() : nil
        let buttons = seen.filter { [.button, .link, .switch].contains($0.elementType) && !tabs.map(\.identifier).contains($0.identifier) }
        let texts = seen.filter { $0.elementType == .staticText && !$0.label.isEmpty }
        var out: [String] = []
        for b in buttons where b.frame.width < 43.5 || b.frame.height < 43.5 {
            if b.elementType == .switch, b.frame.height > 27 { continue }
            out.append("small target \(Int(b.frame.width))x\(Int(b.frame.height)): \(name(b))")
        }
        for e in buttons + texts where e.frame.minX < -1 || e.frame.maxX > screen.width + 1 { out.append("runs off the side \(Int(e.frame.minX))–\(Int(e.frame.maxX)) of \(Int(screen.width)): \(name(e))") }
        // At the end of the page nothing may still be under the tab bar: it could never be reached.
        if end, let bar { for e in buttons + texts where e.frame.midY > bar && e.frame.minY < screen.height && !tabs.contains(where: { $0.frame.insetBy(dx: -4, dy: -4).contains(e.frame) }) { out.append("under the tab bar at the end: \(name(e))") } }
        // Two pieces of writing over each other.
        for (i, a) in texts.enumerated() { for b in texts[(i + 1)...] where a.label != b.label {
            let o = a.frame.intersection(b.frame)
            if !o.isNull, o.width * o.height > 0.25 * min(a.frame.width * a.frame.height, b.frame.width * b.frame.height), !a.frame.contains(b.frame), !b.frame.contains(a.frame) { out.append("overlap: \(name(a)) / \(name(b))") }
        } }
        // Rows of the same width in a column should start on the same line.
        let wide = buttons.filter { $0.frame.width > screen.width * 0.6 }
        let starts = Dictionary(grouping: wide) { Int($0.frame.minX.rounded()) }
        if let most = starts.max(by: { $0.value.count < $1.value.count }), most.value.count > 1 {
            for (x, rows) in starts where x != most.key && abs(x - most.key) <= 8 { for r in rows { out.append("out of line by \(x - most.key): \(name(r))") } }
        }
        return Array(NSOrderedSet(array: out)) as? [String] ?? out
    }

    /// The fault Manan found on Android: the page is cut off some way above the tab bar, with an empty strip between. In the picture: a
    /// band of one flat colour right above the bar, while the row above it ends in a straight cut across something.
    static func deadStrip(_ root: XCUIElementSnapshot, picture: UIImage) -> String? {
        let screen = (root.children.first { $0.elementType == .window } ?? root).frame
        let tabs = all(root).filter { ["builder-entry", "mystuff-tab", "settings-tab"].contains($0.identifier) && $0.frame.minY > screen.height * 0.8 }
        guard tabs.count > 1, let top = tabs.map(\.frame.minY).min(), let cg = picture.cgImage, screen.height > 0 else { return nil }
        let k = CGFloat(cg.height) / screen.height, h = Int(screen.height), w = 100
        var px = [UInt8](repeating: 0, count: w * h * 4)
        let drawn = px.withUnsafeMutableBytes { p -> Bool in
            guard let c = CGContext(data: p.baseAddress, width: w, height: h, bitsPerComponent: 8, bytesPerRow: w * 4, space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue) else { return false }
            c.draw(cg, in: CGRect(x: 0, y: 0, width: w, height: h)); return true
        }
        guard drawn, k > 0 else { return nil }
        func row(_ y: Int) -> [Int] { (6..<(w - 6)).map { Int(px[(y * w + $0) * 4]) + Int(px[(y * w + $0) * 4 + 1]) + Int(px[(y * w + $0) * 4 + 2]) } }
        func flat(_ y: Int) -> Bool { let r = row(y); return (r.max() ?? 0) - (r.min() ?? 0) < 24 }
        var y = Int(top) - 14, strip = 0
        while y > 0, flat(y) { strip += 1; y -= 1 }
        guard strip >= 16, strip < h / 3, y > 2 else { return nil }
        // A straight cut: many columns change at the very same line.
        let above = row(y - 1), below = row(y + 2), cut = zip(above, below).filter { abs($0 - $1) > 60 }.count
        return cut > 30 ? "empty strip of \(strip) points above the tab bar, the page is cut across" : nil
    }

    /// Eight pictures on one sheet: normal text above, the largest below; light top, dark top, dark end, light end.
    static func sheet(_ shots: [UIImage], titled: String) -> Data {
        let w: CGFloat = 390, ratio = (shots.first.map { $0.size.height / $0.size.width } ?? 2), h = w * ratio, f = UIGraphicsImageRendererFormat(); f.scale = 1; f.opaque = true
        return UIGraphicsImageRenderer(size: CGSize(width: w * 4 + 30, height: h * 2 + 40), format: f).jpegData(withCompressionQuality: 0.7) { c in
            UIColor.magenta.setFill(); c.fill(CGRect(x: 0, y: 0, width: w * 4 + 30, height: h * 2 + 40))
            (titled as NSString).draw(at: CGPoint(x: 6, y: 4), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 20), .foregroundColor: UIColor.white])
            for (i, s) in shots.prefix(8).enumerated() { s.draw(in: CGRect(x: CGFloat(i % 4) * (w + 10), y: 30 + CGFloat(i / 4) * (h + 10), width: w, height: h)) }
        }
    }
}
