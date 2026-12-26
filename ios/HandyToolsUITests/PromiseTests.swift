import XCTest

/// What we've said a tool does must be on the screen where people use it — not only in an edit screen or a
/// different entry point. Each check opens the ready-made tool directly and looks for the promised control.
/// Add a line here every time a feature is announced as done.
final class PromiseTests: XCTestCase {
    private func open(_ chainID: String) -> XCUIApplication {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "run-\(chainID)", "-uitest"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 25))
        return app
    }

    /// "See it work in 10 seconds" (the first-minute demo) must finish on its result, never close the app.
    func testFirstMinuteDemoFinishesWithAResult() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest", "-resetfirsttry"]
        app.launch()
        let start = app.descendants(matching: .any)["first-try"]
        XCTAssertTrue(start.waitForExistence(timeout: 30), "no first-minute card on Home")
        start.tap()
        XCTAssertTrue(app.staticTexts["Your result"].waitForExistence(timeout: 90), "the demo never showed its result")
        XCTAssertEqual(app.state, .runningForeground, "the demo closed the app")
    }

    /// Five tabs (Manan, 24 Nov): Home keeps start-with-what-you-have on screen and no category grid (it made doubles:
    /// Photo and Photos, PDF and Files); the Tools tab shows every category, and tapping one opens its page with every one
    /// of its tools on screen — the flashlight and Contacts too — and a tool opens from its tile.
    func testHomeAndToolsTabsReachEveryTool() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest"]
        app.launch()
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["have-photo"].firstMatch.waitForExistence(timeout: 20), "Home didn't open")
        for id in ["have-photo", "have-paste"] {
            XCTAssertTrue(any[id].firstMatch.isHittable, "\(id) isn't on screen without scrolling")
        }
        // 30 Nov: the space under the categories holds helpers that aren't already above (nothing shown twice).
        // 12 Dec (the Figma Home): the daily autoruns live in the My stuff tab; Home ends on Try something new.
        XCTAssertTrue(any["home-try"].firstMatch.exists, "Home has no Try something new card")
        // 4 Dec redesign: today's three job cards, and "All tools" opens every tool by group.
        let cards = any.matching(NSPredicate(format: "identifier BEGINSWITH 'try-'")).allElementsBoundByIndex
        XCTAssertGreaterThanOrEqual(cards.count, 1, "Home has no job cards")
        XCTAssertFalse(any["tab-camera"].firstMatch.exists, "the Tools page's grid is on Home")
        any["home-browse"].firstMatch.tap()
        XCTAssertTrue(any["tab-camera"].firstMatch.waitForExistence(timeout: 10), "All tools didn't open every tool")
        any["page-back"].firstMatch.tap()
        sleep(1)
        if !app.buttons["mystuff-tab"].firstMatch.isHittable { app.swipeDown() }
        // Three tabs (25 Nov): Home, My stuff, Settings. Every helper is on Home › See all.
        for id in ["builder-entry", "mystuff-tab", "settings-tab"] {
            XCTAssertTrue(app.buttons[id].firstMatch.isHittable, "the tab bar has no \(id)")
        }
        XCTAssertFalse(app.buttons["tools-tab"].firstMatch.exists, "the old Tools tab is still there")
        let seeAll = any["home-browse"].firstMatch
        if !seeAll.isHittable { app.swipeUp() }
        seeAll.tap()
        // 25 Nov: the jobs that lived inside other tools got their own tiles (Photos +1, Documents +1, Audio 6 → 10 in place
        // of the Audio Editor menu, Words 6 → 7 in place of the Notes from speech menu).
        // 26 Nov: Video 5 → 8 (Beat Reel, Movie Trailer, Funny Moments).
        // 30 Nov: Phone 5 → 7 (Shrink Videos and Shrink Photos got their own tiles).
        // 4 Dec: Photos 9 → 11 (Put me in a scene and Make a meme got tiles); all 11 still fit without scrolling.
        // 12 Dec: the new tools got tiles — Camera 9 → 11 (Fix It, Can I Park Here?), Everyday 9 → 12 (Subscriptions, Split
        // the Bill, Home Inventory), Phone 7 → 9 (Find My Phone, Accident Kit), Words 7 → 8 (What Am I Agreeing To?).
        // 19 Dec: Phone 9 → 10 (Free up gigabytes got its own tile); all ten still fit without scrolling.
        let tabs = ["camera": 11, "photos": 11, "video": 8, "pdf": 10, "audio": 10, "words": 8, "day": 12, "phone": 10]
        for (tab, count) in tabs.sorted(by: { $0.key < $1.key }) {
            let t = any["tab-\(tab)"].firstMatch
            XCTAssertTrue(t.waitForExistence(timeout: 10) && t.isHittable, "category \(tab) isn't on the Tools page without scrolling")
            t.tap()
            let page = any["category-page-\(tab)"].firstMatch
            XCTAssertTrue(page.waitForExistence(timeout: 10), "\(tab) didn't open its page")
            let tiles = page.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH 'home-tool-'"))
            let shown = (0..<tiles.count).map { tiles.element(boundBy: $0) }
            let off = shown.filter { !$0.isHittable }.map(\.identifier)
            let win = app.windows.firstMatch.frame
            let lastY = shown.map { Int($0.frame.maxY) }.max() ?? -1
            let why = "screen \(Int(win.width))x\(Int(win.height)), last tile ends at \(lastY)"
            XCTAssertEqual(shown.count, count, "\(tab) shows \(shown.count) tools; \(why)")
            XCTAssertEqual(off, [], "\(tab): these tools need scrolling; \(why)")
            let back = any["category-back"].firstMatch
            XCTAssertTrue(back.isHittable, "\(tab)'s page has no way back")
            back.tap()
            sleep(1)
        }
        any["tab-phone"].firstMatch.tap()
        XCTAssertTrue(any["category-page-phone"].firstMatch.waitForExistence(timeout: 10))
        XCTAssertTrue(any["home-tool-contacts"].firstMatch.isHittable, "Contacts has no tile")
        let light = any["home-tool-light"].firstMatch
        XCTAssertTrue(light.isHittable, "the Phone category has no Flashlight")
        light.tap()
        sleep(2)
        XCTAssertFalse(light.isHittable, "tapping Flashlight didn't open it")
        XCTAssertEqual(app.state, .runningForeground)
    }

    /// "Every built tool closes instead of running" (user, Nov 22): My stuff › My tools › Run must stay on the run
    /// screen, and Done must land back on My tools — not close everything.
    func testRunFromMyToolsStaysOpenAndComesBack() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "mystuff", "-uitest", "-seedtool"]
        app.launch()
        let entry = app.descendants(matching: .any)["mine-mytools"].firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 20), "My stuff has no My tools")
        entry.tap()
        let name = "Shrink a photo to under 2 MB"
        let run = app.buttons["Run \(name)"]
        XCTAssertTrue(run.waitForExistence(timeout: 20), "My tools didn't list the saved tool")
        run.tap()
        sleep(3)
        XCTAssertTrue(app.staticTexts[name].exists, "Run closed instead of showing the tool")
        XCTAssertFalse(run.exists, "still on My tools after tapping Run")
        app.buttons["Done"].firstMatch.tap()
        XCTAssertTrue(run.waitForExistence(timeout: 10), "Done after a run didn't come back to My tools")
    }

    /// Audit decision 2 (23 Nov), Figma Home (13 Dec): a parked car shows in "Today for you" on Home with Directions,
    /// and start with what you have stays on screen with it. (The old For-you car card and its Not now are gone: the
    /// car card is a fixed half of Today for you, offering Save spot when no car is parked.)
    func testTodayForYouShowsTheParkedCarWithDirections() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest", "-seedcar"]
        app.launch()
        let any = app.descendants(matching: .any)
        let card = any["today-car"].firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 20), "no Today for you card for the parked car")
        XCTAssertTrue(card.isHittable, "the car card is off screen")
        XCTAssertTrue(card.label.contains("Directions"), "the car card doesn't offer Directions: \(card.label)")
        XCTAssertTrue(any["today-dose"].firstMatch.isHittable, "the medicines card isn't beside the car")
        XCTAssertTrue(any["have-photo"].firstMatch.isHittable, "the card pushed start-with-what-you-have off screen")
        XCTAssertTrue(any["home-try"].firstMatch.isHittable, "Try something new was pushed off screen")
    }

    /// Audit decision 4 (23 Nov): one welcome screen; picking "Documents and PDFs" and Start lands on the Tools tab at
    /// Documents with its tools on screen, with no permission page in between.
    func testWelcomeIsOneScreenAndOpensTheChosenTab() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-uitest", "-resetwelcome"]
        app.launch()
        let any = app.descendants(matching: .any)
        let docs = any["welcome-documents"].firstMatch
        XCTAssertTrue(docs.waitForExistence(timeout: 20), "the welcome didn't show")
        XCTAssertTrue(any["welcome-start"].firstMatch.isHittable, "Start isn't on the same screen")
        docs.tap()
        any["welcome-start"].firstMatch.tap()
        let sign = any["home-tool-pdfsign"].firstMatch
        XCTAssertTrue(sign.waitForExistence(timeout: 15), "Tools didn't open at Documents")
        sleep(1)
        XCTAssertTrue(sign.isHittable)
        XCTAssertFalse(app.staticTexts["Set up once"].exists, "the permission page still follows the welcome")
    }

    /// Business (Manan, 23 Nov): no Business tab until the person says they run a business; with it on, the tab is
    /// there, every job is on screen without scrolling, and a job opens its ready-made tool.
    func testBusinessTabShowsOnlyWhenOnAndItsJobsOpen() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest"]
        app.launch()
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["have-photo"].firstMatch.waitForExistence(timeout: 20))
        let seeAll = any["home-browse"].firstMatch
        if !seeAll.isHittable { app.swipeUp() }
        seeAll.tap()
        XCTAssertTrue(any["tab-camera"].firstMatch.waitForExistence(timeout: 10), "All helpers didn't open")
        XCTAssertFalse(any["tab-business"].firstMatch.exists, "Business shows for someone who never said they run one")
        app.terminate()
        app.launchArguments = ["-route", "tools", "-uitest", "-tenzy.business", "YES"]
        app.launch()
        let tab = any["tab-business"].firstMatch
        XCTAssertTrue(tab.waitForExistence(timeout: 20), "Business is switched on but there's no tab")
        tab.tap()
        sleep(1)
        let jobs = any.matching(NSPredicate(format: "identifier BEGINSWITH 'home-job-'"))
        let off = (0..<jobs.count).map { jobs.element(boundBy: $0) }.filter { !$0.isHittable }.map(\.identifier)
        XCTAssertGreaterThanOrEqual(jobs.count, 7)
        XCTAssertEqual(off, [], "these Business jobs need scrolling: \(off)")
        any["home-job-expense"].firstMatch.tap()
        sleep(2)
        XCTAssertFalse(any["home-job-expense"].firstMatch.isHittable, "Log an expense didn't open its tool")
        XCTAssertEqual(app.state, .runningForeground)
    }

    /// Business (23 Nov): Send an invoice opens Invoices & Quotes from the Business tab; a filled-in invoice makes a PDF
    /// with a Send button, then waits in the unpaid list until Paid takes it off.
    func testInvoiceOpensFromBusinessMakesAPDFAndWaitsUntilPaid() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "tools", "-uitest", "-sample", "-tenzy.business", "YES"]
        app.launch()
        let any = app.descendants(matching: .any)
        let tab = any["tab-business"].firstMatch
        XCTAssertTrue(tab.waitForExistence(timeout: 20), "no Business tab")
        tab.tap()
        sleep(1)
        let job = any["home-job-invoice"].firstMatch
        XCTAssertTrue(job.waitForExistence(timeout: 5), "the Business tab has no Send an invoice")
        job.tap()
        let make = any["invoice-make"].firstMatch
        XCTAssertTrue(make.waitForExistence(timeout: 15), "Send an invoice didn't open Invoices & Quotes")
        let paid = any.matching(NSPredicate(format: "identifier BEGINSWITH 'invoice-paid-'"))
        let before = paid.count
        XCTAssertTrue(make.isEnabled, "the sample invoice can't be made. Total reads: \(any["invoice-total"].firstMatch.label)")
        make.tap()
        XCTAssertTrue(any["invoice-send"].firstMatch.waitForExistence(timeout: 10), "no Send button after Make PDF")
        XCTAssertTrue(any["invoice-preview"].firstMatch.exists, "no preview of the finished page before Send")
        XCTAssertEqual(paid.count, before + 1, "the new invoice isn't in the unpaid list")
        any["invoice-another"].firstMatch.tap()
        paid.element(boundBy: 0).tap()
        sleep(1)
        XCTAssertEqual(paid.count, before, "Paid didn't take it off the unpaid list")
        XCTAssertEqual(app.state, .runningForeground)
    }

    /// Build tab (24 Nov): New tool, New reminder, Ready-made and My tools are all there. Ready-made opens the list, and
    /// Done lands back on Build, never a blank page; New reminder opens the reminder maker.
    func testBuildTabMakesToolsAndReminders() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "build", "-uitest"]
        app.launch()
        let any = app.descendants(matching: .any)
        let entry = any["build-readymade"].firstMatch
        XCTAssertTrue(entry.waitForExistence(timeout: 20), "Build has no Ready-made")
        for id in ["build-new-tool", "build-new-reminder", "build-mine"] {
            XCTAssertTrue(any[id].firstMatch.isHittable, "Build has no \(id) on screen")
        }
        entry.tap()
        XCTAssertTrue(app.navigationBars["Ready-made tools"].waitForExistence(timeout: 15), "Ready-made tools didn't open")
        app.buttons["Done"].firstMatch.tap()
        XCTAssertTrue(entry.waitForExistence(timeout: 10), "Done didn't come back to Build")
        any["build-new-reminder"].firstMatch.tap()
        XCTAssertTrue(any["reminder-text"].firstMatch.waitForExistence(timeout: 10), "New reminder didn't open the reminder maker")
    }

    /// Business (24 Nov): Business Miles adds a drive and the rough deduction goes up; Price List makes a PDF shown before
    /// Send; and Invoices & Quotes fills a line from the price list in one tap.
    func testBusinessMilesAndPriceListWork() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "mileage", "-uitest", "-sample"]
        app.launch()
        let any = app.descendants(matching: .any)
        let est = any["mileage-estimate"].firstMatch
        XCTAssertTrue(est.waitForExistence(timeout: 20), "Business Miles didn't open")
        let before = est.label
        let add = any["mileage-add"].firstMatch
        if !add.isHittable { app.swipeUp() }
        add.tap()
        sleep(1)
        if !est.isHittable { app.swipeDown() }
        XCTAssertNotEqual(est.label, before, "adding a 12.4-mile round trip didn't change the deduction (\(before))")
        app.terminate()

        app.launchArguments = ["-route", "pricelist", "-uitest", "-sample"]
        app.launch()
        let make = any["price-make"].firstMatch
        XCTAssertTrue(make.waitForExistence(timeout: 20), "Price List has no Make PDF")
        if !make.isHittable { app.swipeUp() }
        make.tap()
        XCTAssertTrue(any["price-preview"].firstMatch.waitForExistence(timeout: 10), "no preview of the price list before Send")
        XCTAssertTrue(any["price-send"].firstMatch.exists, "no Send after Make PDF")
        app.terminate()

        app.launchArguments = ["-route", "invoice", "-uitest", "-sample"]
        app.launch()
        let fromList = any["invoice-fromlist"].firstMatch
        XCTAssertTrue(fromList.waitForExistence(timeout: 20), "Invoices & Quotes has no From price list")
        if !fromList.isHittable { app.swipeUp() }
        fromList.tap()
        let item = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Faucet repair'")).firstMatch
        XCTAssertTrue(item.waitForExistence(timeout: 5), "the price list items aren't offered")
        item.tap()
        let filled = any.matching(NSPredicate(format: "identifier BEGINSWITH 'invoice-what-' AND value BEGINSWITH 'Faucet repair'")).firstMatch
        XCTAssertTrue(filled.waitForExistence(timeout: 5), "picking Faucet repair didn't add it as a line")
    }

    /// Gold Book review, 24 Nov: Video Effects' preview showed a black box on the build machine. Says what the box was
    /// showing over the first seconds (still frame, video rolling, player state), so the fix is chosen from facts.
    func testVideoEffectsPreviewIsNeverABlackBox() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "celebrate", "-uitest", "-sample"]
        app.launch()
        let box = app.descendants(matching: .any)["celebrate-preview"].firstMatch
        // Making the sample photo into a video takes a while on the build machine (the Celebrate test waits 90 s too).
        // 7 Dec (run 47868611573): once not within 90 s on a machine short of runners, with the app not frozen (the
        // watcher saw it idle). 150 s, and what was on screen goes to the run's log (DIAG| lines are kept).
        guard box.waitForExistence(timeout: 150) else {
            print("DIAG| VIDEOFX never appeared; on screen: \(app.debugDescription.prefix(3000))")
            XCTFail("no preview"); return
        }
        var last = ""
        for s in 1...30 {
            sleep(1)
            last = (box.value as? String) ?? "-"
            if [1, 3, 6, 10, 20, 30].contains(s) { print("DIAG| VIDEOFX \(s)s: \(last)") }
            // Every second the box shows something: the moving video, a still frame, or (only in the first few seconds,
            // while the first frame is made) a spinner saying the preview is coming. Never a silent black box.
            let showing = last.contains("poster true") || last.contains("rolling true") || (s <= 5 && last.contains("loading true"))
            XCTAssertTrue(showing, "\(s)s: the box shows nothing (no video, no still, no 'getting ready'): \(last)")
            if last.contains("rolling true") { print("DIAG| VIDEOFX moving at \(s)s: \(last)"); break }
        }
        XCTAssertTrue(last.contains("rolling true"), "the preview never showed the effects moving: \(last)")
    }

    /// "Editable watermark text — type the words instead of a fixed message" (said done; was only in Edit tool).
    func testWatermarkToolsLetYouTypeYourOwnWords() {
        for id in ["id-copy-watermarked", "id-both-sides"] {
            let app = open(id)
            let field = app.textFields["run-watermark-words"]
            XCTAssertTrue(field.waitForExistence(timeout: 10), "\(id): no field for your own watermark on the run screen")
            field.tap(); field.typeText(" Chase")
            XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label CONTAINS 'Chase'")).firstMatch.waitForExistence(timeout: 5),
                          "\(id): the line that will be written doesn't show what was typed")
            app.terminate()
        }
    }

    /// "ID copies land on their own finished screen": the copy, the words on it, location gone, size, Photos / PDF —
    /// the same on every ID-copy tool. Runs each on a sample photo and checks the finished screen.
    func testIDCopyToolsFinishOnTheIDCopyScreen() {
        for id in ["id-copy-watermarked", "id-portal", "id-both-sides"] {
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", "run-\(id)", "-uitest", "-sample"]
            app.launch()
            let done = app.descendants(matching: .any)["idcopy-result"]
            XCTAssertTrue(done.waitForExistence(timeout: 60), "\(id): didn't land on the ID copy screen")
            XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label BEGINSWITH 'Marked:'")).firstMatch.exists, "\(id): no line saying what's written on it")
            XCTAssertTrue(app.buttons.containing(NSPredicate(format: "label CONTAINS 'Share'")).firstMatch.exists, "\(id): no Share")
            if id == "id-portal" {
                XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label CONTAINS 'under'")).firstMatch.exists, "id-portal: size not checked against 500 KB")
            }
            app.terminate()
        }
    }

    /// "Portal PDFs say whether they're under the size the site needs" — checked on the finished file.
    func testPortalPDFShowsItsSizeCheck() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "run-doc-portal", "-uitest", "-sample"]
        app.launch()
        XCTAssertTrue(app.descendants(matching: .any)["pdf-size-check"].waitForExistence(timeout: 90), "doc-portal: no size check on the finished PDF")
    }

    /// (The sample movie has no sound track, so muting is checked on real clips in QA, not here.)
    /// "Video tools finish on the same screen as the Video tool, with each promise checked on the file."
    func testVideoToolsCheckTheirPromiseOnTheFile() {
        for (id, check, says) in [("video-fast", "video-speed-check", "faster"), ("video-chat", "video-size-check", "Under")] {
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", "run-\(id)", "-uitest", "-sample"]
            app.launch()
            let row = app.descendants(matching: .any).matching(identifier: check).firstMatch
            XCTAssertTrue(row.waitForExistence(timeout: 120), "\(id): no check on the finished video")
            XCTAssertTrue(row.label.contains(says), "\(id): check says '\(row.label)'")
            app.terminate()
        }
    }

    /// "Scam checks give the same verdict everywhere" — the ready-made check lands on Message Shield's verdict card.
    func testScamCheckLandsOnTheShieldVerdict() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "run-scam-check", "-uitest", "-sample"]
        app.launch()
        XCTAssertTrue(app.descendants(matching: .any)["scam-verdict"].waitForExistence(timeout: 30), "scam-check: not on the verdict card")
        XCTAssertTrue(app.staticTexts["What to do"].exists, "scam-check: no 'What to do'")
    }

    /// "Voice tools: compare with your original and switch voice without starting over" — on the finished screen.
    func testVoiceToolsLetYouSwitchVoiceOnTheResult() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "run-voice-robot", "-uitest", "-sample"]
        app.launch()
        XCTAssertTrue(app.descendants(matching: .any)["voice-finish"].waitForExistence(timeout: 60), "voice-robot: not on the voice finish")
        XCTAssertTrue(app.buttons["voice-finish-original"].exists, "voice-robot: no way to play the original")
        app.buttons.containing(NSPredicate(format: "label CONTAINS 'Deep'")).firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Deep voice"].waitForExistence(timeout: 30), "switching to Deep didn't remake it")
    }

    /// "Every code is tested before you share it" — the made code is read back and says what it does.
    func testMadeCodesAreTestedOnTheFinish() {
        for id in ["text-to-qr", "whatsapp-no-save"] {
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", "run-\(id)", "-uitest", "-sample"]
            app.launch()
            let tested = app.descendants(matching: .any).matching(identifier: "code-tested").firstMatch
            XCTAssertTrue(tested.waitForExistence(timeout: 30), "\(id): the code wasn't tested")
            XCTAssertTrue(tested.label.contains("Tested"), "\(id): \(tested.label)")
            app.terminate()
        }
    }

    /// "Audio tools take the sound from my videos, not only from Files" (Join & Speed opened Files only).
    func testAudioToolsOfferMyVideos() {
        for id in ["audiomix", "audioclean", "audiocompress", "audioconvert", "audioedit", "meetingnotes", "soundboard"] {
            let app = XCUIApplication.tenzy()
            app.launchArguments = ["-route", id, "-uitest"]
            app.launch()
            XCTAssertTrue(app.descendants(matching: .any)["audio-from-videos"].waitForExistence(timeout: 15), "\(id): no way to pick from my videos")
            app.terminate()
        }
    }

    /// "Fun photos: try other looks on the result, copy into a chat" — same finish on every fun ready-made tool.
    func testFunPhotoFinishOffersOtherLooks() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "run-photo-sketch", "-uitest", "-sample"]
        app.launch()
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "fun-finish").firstMatch.waitForExistence(timeout: 60), "photo-sketch: not on the fun finish")
        XCTAssertTrue(app.buttons.containing(NSPredicate(format: "label CONTAINS 'Copy'")).firstMatch.exists, "no Copy into a chat")
        let comic = app.buttons.containing(NSPredicate(format: "label CONTAINS 'Comic'")).firstMatch
        XCTAssertTrue(comic.exists, "no other looks offered"); comic.tap()
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "fun-finish").firstMatch.exists)
    }

    /// "Text results read well and say how much shorter" — same finish for summaries, translations, tidied text.
    func testTextToolsFinishOnTheTextScreen() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "run-short-summary", "-uitest", "-sample"]
        app.launch()
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "text-finish").firstMatch.waitForExistence(timeout: 60), "short-summary: not on the text finish")
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "text-shorter").firstMatch.exists, "no 'how much shorter' line")
    }

    /// "Sign a form: draw your signature" — the pad must show 'Sign in the box first' until there's ink.
    func testSignaturePadWontSaveBlank() {
        let app = open("sign-and-send")
        let draw = app.buttons["run-draw-signature"]
        guard draw.waitForExistence(timeout: 10) else { return }   // a signature is already saved on this simulator
        draw.tap()
        XCTAssertTrue(app.buttons["Sign in the box first"].waitForExistence(timeout: 5), "Save is offered before anything is drawn")
        XCTAssertFalse(app.buttons["Sign in the box first"].isEnabled)
        // Now really sign with a finger, in blue ink, and save — the 4th report was a pad that never inked.
        let pad = app.descendants(matching: .any).matching(identifier: "signature-pad").firstMatch
        XCTAssertTrue(pad.waitForExistence(timeout: 5), "no signing pad")
        app.buttons["ink-blue"].tap()
        let a = pad.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.6))
        a.press(forDuration: 0.05, thenDragTo: pad.coordinate(withNormalizedOffset: CGVector(dx: 0.45, dy: 0.3)))
        pad.coordinate(withNormalizedOffset: CGVector(dx: 0.45, dy: 0.3)).press(forDuration: 0.05, thenDragTo: pad.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.65)))
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "signature-looks-good").firstMatch.waitForExistence(timeout: 5),
                      "a finger stroke didn't ink the pad")
        let save = app.buttons["Save signature"]
        XCTAssertTrue(save.isEnabled)
        save.tap()
        XCTAssertFalse(app.buttons["Save signature"].waitForExistence(timeout: 3), "the signature wasn't accepted")
        XCTAssertTrue(app.buttons["run-draw-signature"].waitForNonExistence(timeout: 5), "the tool still asks for a signature after one was saved")
    }

    /// "Watermark and lock at the same time" — Protect PDF does watermark + password + no printing in one go, and the
    /// finished screen shows each one checked on the saved file.
    func testProtectPDFDoesEverythingAtOnce() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "pdfprotect", "-uitest", "-sample"]
        app.launch()
        let make = app.buttons["protect-make"]
        XCTAssertTrue(make.waitForExistence(timeout: 20), "no password section next to the watermark")
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "protect-mark-text").firstMatch.exists, "watermark words box missing")
        make.tap()
        let noPrint = app.switches["protect-noprint"]
        XCTAssertTrue(noPrint.waitForExistence(timeout: 5), "no block-printing switch")
        for _ in 0..<6 where !noPrint.isHittable { app.swipeUp() }
        noPrint.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
        // A tap on a switch sometimes lands while the page is still settling after the scroll (27 Nov, flows run):
        // if it didn't take, tap the switch itself once more. It still has to end up on.
        // 7 Dec (run 47801693143): one more tap wasn't always enough on a loaded build machine, and the value was read
        // straight after the tap, before the switch had redrawn. Up to three taps, each given a moment to show.
        for _ in 0..<3 {
            let on = XCTNSPredicateExpectation(predicate: NSPredicate(format: "value == '1'"), object: noPrint)
            if XCTWaiter().wait(for: [on], timeout: 2) == .completed { break }
            if !noPrint.isHittable { app.swipeUp() }
            noPrint.switches.firstMatch.exists ? noPrint.switches.firstMatch.tap() : noPrint.tap()
        }
        XCTAssertEqual(noPrint.value as? String, "1", "block printing didn't switch on")
        let run = app.buttons["protect-run"]
        XCTAssertTrue(run.waitForExistence(timeout: 5)); XCTAssertTrue(run.isEnabled, "can't run with watermark + password")
        run.tap()
        let checks = app.descendants(matching: .any).matching(identifier: "protect-checks").firstMatch
        XCTAssertTrue(checks.waitForExistence(timeout: 30), "no checked result")
        XCTAssertTrue(app.staticTexts["Printing is blocked"].exists || app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'Printing is blocked'")).firstMatch.exists)
        XCTAssertTrue(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'CONFIDENTIAL'")).firstMatch.exists, "watermark not confirmed on the file")
    }

    /// Celebrate: a photo becomes a video with the celebration on it; picking a festival changes the words; typing any
    /// celebration (in another language) picks the right one.
    func testCelebrateOffersEveryFestivalAndTypedOnes() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "celebrate", "-uitest", "-sample"]
        app.launch()
        let preview = app.descendants(matching: .any).matching(identifier: "celebrate-preview").firstMatch
        XCTAssertTrue(preview.waitForExistence(timeout: 90), "the sample never became a decorated preview")
        // Video effects opens on Vibes; the festivals are their own tab, and picking one puts its greeting on.
        XCTAssertTrue(app.buttons["fx-vibe-cinematic"].waitForExistence(timeout: 10), "no vibes")
        XCTAssertTrue(app.sliders["fx-amount"].exists, "no How much")
        app.buttons["fx-tab-celebrate"].tap()
        let typed = app.textFields["celebrate-type"]
        XCTAssertTrue(typed.waitForExistence(timeout: 5))
        typed.tap(); typed.typeText("Feliz Navidad\n")
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "celebrate-caption").firstMatch.waitForExistence(timeout: 5), "no words on the video")
        app.buttons["fx-tab-words"].tap()
        let words = app.descendants(matching: .any).matching(identifier: "celebrate-words").firstMatch
        XCTAssertTrue(words.waitForExistence(timeout: 5))
        XCTAssertEqual(words.value as? String, "Merry Christmas", "typing Feliz Navidad should pick Christmas and its greeting")
        XCTAssertTrue(app.buttons["celebrate-make"].exists)
    }

    /// "I cannot go back to the app. I cannot close that screen" (Manan, 22 Nov, video): Contacts → a person →
    /// "Edit everything in Contacts" opens Apple's own card, which on iOS 26 shows only "Edit" and no way out.
    /// Tenzy's Close strip must be there, and must bring you back — before and after going into Edit.
    func testAppleContactCardAlwaysCloses() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "contacts", "-uitest"]
        app.launch()
        let box = app.buttons["find-hasPhone"]
        XCTAssertTrue(box.waitForExistence(timeout: 20), "Contacts finder didn't show (is contacts access granted?)")
        box.tap()
        let info = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Open '")).firstMatch
        XCTAssertTrue(info.waitForExistence(timeout: 10), "no contact opened from the finder")
        info.tap()
        let editAll = app.buttons["Edit everything in Contacts"]
        XCTAssertTrue(editAll.waitForExistence(timeout: 10), "the contact page has no way into Apple's card")
        for round in 1...2 {
            editAll.tap()
            let close = app.buttons["contact-card-close"]
            XCTAssertTrue(close.waitForExistence(timeout: 10), "round \(round): Apple's contact card opened with no Close")
            if round == 2, app.buttons["Edit"].firstMatch.waitForExistence(timeout: 3) {
                app.buttons["Edit"].firstMatch.tap()   // into Apple's edit mode — Close must still be there
                XCTAssertTrue(close.waitForExistence(timeout: 5), "Close vanished in Apple's edit mode")
            }
            close.tap()
            XCTAssertTrue(editAll.waitForExistence(timeout: 10), "round \(round): Close didn't bring you back to Tenzy")
        }
    }

    /// "Give them a preview when they click on the image… review each image… save it or share it. This applies to all
    /// the tools" (Manan, 22 Nov): a finished photo opens full screen with Save / Share, and Done brings you back.
    func testFinishedPhotoOpensFullSizeAndCloses() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "run-photo-under-2mb", "-uitest", "-sample"]
        app.launch()
        let open = app.buttons["full-size"].firstMatch
        let thumb = app.buttons["result-thumb-0"].firstMatch
        let deadline = Date().addingTimeInterval(90)
        while Date() < deadline, !open.exists, !thumb.exists { sleep(2) }
        XCTAssertTrue(open.exists || thumb.exists, "the finished photo has no way to see it full size")
        // A first job asks for notifications; on a fresh simulator that alert can swallow the tap, and the
        // "still visible" card can slide the photo down just as we tap. Clear the alert, let it settle, retry.
        let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let done = app.buttons["viewer-done"]
        for _ in 1...3 where !done.exists {
            for label in ["Allow", "Don’t Allow", "Don't Allow"] where sb.buttons[label].exists { sb.buttons[label].tap(); break }
            sleep(2)
            (open.exists ? open : thumb).tap()
            _ = done.waitForExistence(timeout: 6)
        }
        XCTAssertTrue(done.exists, "the full-size view didn't open")
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label CONTAINS[c] 'Share' OR label CONTAINS[c] 'Save'")).firstMatch.exists,
                      "the full-size view has no Save or Share")
        done.tap()
        XCTAssertTrue(done.waitForNonExistence(timeout: 10), "Done didn't close the full-size view")
    }

    /// My Day as a flow (Manan, 22 Nov): tap Good → the day is saved → "Record a short message" or "That's all".
    /// Finishing without a message still keeps the day; "Oops" flips it.
    func testMyDaySavesFirstThenOffersAShortMessage() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "daydiary", "-uitest"]
        app.launch()
        let good = app.buttons["Good day"]
        XCTAssertTrue(good.waitForExistence(timeout: 15), "My Day has no Good day button")
        good.tap()
        XCTAssertTrue(app.buttons["day-record-why"].waitForExistence(timeout: 5), "after Good day there's no offer to record why")
        XCTAssertTrue(app.buttons["day-done"].exists, "no way to finish without recording")
        XCTAssertTrue(app.staticTexts["Saved — a good day"].exists, "it doesn't say the day was saved")
        app.buttons["day-flip"].tap()
        XCTAssertTrue(app.staticTexts["Saved — a hard day"].waitForExistence(timeout: 5), "Oops didn't switch it to a hard day")
        app.buttons["day-done"].tap()
        // Finished: one done card, and the day isn't asked again (Manan, 13 Dec).
        XCTAssertTrue(app.buttons["day-add-message"].waitForExistence(timeout: 5), "That's all didn't finish the flow")
        XCTAssertTrue(app.staticTexts["Saved — a hard day"].exists, "the finished card doesn't say what was saved")
        XCTAssertFalse(app.buttons["Good day"].exists, "after finishing, it asked Good or Bad again")
        XCTAssertFalse(app.buttons["day-done"].exists, "after finishing, it still offered That's all")
        app.terminate(); app.launch()   // come back later: the day is still there
        XCTAssertTrue(app.staticTexts.containing(NSPredicate(format: "label CONTAINS[c] 'a hard day'")).firstMatch.waitForExistence(timeout: 15),
                      "the day wasn't kept after finishing without a message")
    }

    /// "Click on photos… show only the photos related to warranty and receipts… they can still access all the photos"
    /// (Manan, 22 Nov): Warranty's From Photos opens the smart picker on receipts, with All photos always there.
    func testWarrantyPhotosOpenOnReceiptsWithAllPhotosAtHand() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "warranty", "-uitest"]
        app.launch()
        let from = app.buttons["warranty-from-photos"]
        XCTAssertTrue(from.waitForExistence(timeout: 15), "Warranty has no From Photos")
        from.tap()
        XCTAssertTrue(app.staticTexts["Receipts and warranty cards"].waitForExistence(timeout: 10), "the picker didn't open on receipts")
        XCTAssertTrue(app.buttons["finder-all"].exists, "no way to reach all photos")
        app.buttons["Cancel"].firstMatch.tap()
        XCTAssertTrue(from.waitForExistence(timeout: 10), "Cancel didn't close the picker")
    }

    /// 25 Nov (Manan's recording): tapping the lower half of a tall screenshot picked the photo below it — the cropped-off
    /// part of the picture underneath still took taps. Every tap must pick exactly the photo under the finger: near the
    /// bottom edge, near the top edge, on tall pictures.
    func testTappingNearAPhotosEdgePicksThatPhoto() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest", "-seedtall"]
        app.launch()
        let tile = app.descendants(matching: .any)["have-photo"].firstMatch
        XCTAssertTrue(tile.waitForExistence(timeout: 20))
        tile.tap()
        let cells = app.buttons.matching(identifier: "finder-photo")
        XCTAssertTrue(cells.firstMatch.waitForExistence(timeout: 30), "the photo grid didn't open")
        sleep(2)
        let shown = (0..<min(cells.count, 12)).map { cells.element(boundBy: $0) }.filter { $0.isHittable }
        XCTAssertGreaterThanOrEqual(shown.count, 6, "the six tall pictures should be on screen")
        // The bug only shows when the tall picture is really drawn: wait until each thumbnail has loaded and is tall.
        for (n, c) in shown.prefix(6).enumerated() {
            let loaded = NSPredicate(format: "value BEGINSWITH 'loaded'")
            let e = expectation(for: loaded, evaluatedWith: c)
            wait(for: [e], timeout: 20)
            let v = (c.value as? String ?? "").split(separator: " ").last.map(String.init) ?? ""
            let wh = v.split(separator: "x").compactMap { Int($0) }
            XCTAssertTrue(wh.count == 2 && wh[1] > wh[0], "photo \(n + 1) isn't one of the tall test pictures: \(c.value as? String ?? "")")
        }
        // Each one in turn: tap 8% from its bottom, then 8% from its top; it, and only it, gets picked and unpicked.
        for (n, c) in shown.prefix(6).enumerated() {
            for dy in [0.92, 0.08] {
                // 29 Nov DIAG: the "other photo" reported was photo 1 itself (centre 81,229; picked, it grows 107→110 pt) —
                // the elements are re-found by position in the list, so a frame captured before the tap no longer told
                // them apart. Compare by where each photo's centre is instead: picked photos more than 20 pt from the
                // tapped photo's centre are the wrong ones.
                let tapped = CGPoint(x: c.frame.midX, y: c.frame.midY)
                c.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: dy)).tap()
                XCTAssertTrue(c.isSelected, "tapping photo \(n + 1) at \(Int(dy * 100))% down didn't pick it")
                let now = (0..<min(cells.count, 12)).map { cells.element(boundBy: $0) }
                let wrong = now.filter { $0.isSelected && hypot($0.frame.midX - tapped.x, $0.frame.midY - tapped.y) > 20 }
                    .map { "\(Int($0.frame.midX)),\(Int($0.frame.midY))" }
                if !wrong.isEmpty {
                    // 29 Nov (first run on iPhone 17): say where every photo is, which one was tapped where, and what
                    // the sideways-swipe picker recorded, so a real double pick can be told from a query mix-up.
                    let all = (0..<min(cells.count, 12)).map { cells.element(boundBy: $0) }
                    print("DIAG| edge tap: photo \(n + 1) frame=\(c.frame) at \(Int(dy * 100))% → wrong=\(wrong)")
                    print("DIAG| edge tap: cells=\(all.map { "\(Int($0.frame.minX)),\(Int($0.frame.minY)) \(Int($0.frame.width))x\(Int($0.frame.height)) sel=\($0.isSelected) \($0.value as? String ?? "")" })")
                    print("DIAG| edge tap: swipe trace=\(app.buttons["finder-use"].exists ? (app.buttons["finder-use"].value as? String ?? "") : "no Use button") window=\(app.windows.firstMatch.frame)")
                }
                XCTAssertEqual(wrong, [], "tapping photo \(n + 1) at \(Int(dy * 100))% down picked another photo too")
                c.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: dy)).tap()
                XCTAssertFalse(c.isSelected, "a second tap on photo \(n + 1) didn't unpick it")
            }
        }
    }

    /// Opens a Share sheet with the button `id`, closes it, and checks the page, the button and Done are all still there.
    /// Prints what it saw (DIAG|) and keeps screenshots, so a failure shows what the screen really held.
    @discardableResult
    private func shareAndClose(_ app: XCUIApplication, _ id: String, round: Int, mustSurvive: [XCUIElement]) -> Bool {
        let b = app.buttons[id].firstMatch
        XCTAssertTrue(b.waitForExistence(timeout: 15), "\(id) is missing")
        var tries = 0
        while !b.isHittable && tries < 6 { app.swipeUp(); tries += 1 }
        b.tap()
        let sheet = app.otherElements["ActivityListView"].firstMatch
        let close = app.buttons["Close"].firstMatch
        // 5 Dec: on a loaded CI simulator the system Share sheet sometimes took a little over 12 s to appear (it did open:
        // the close step found it). Wait 20 s, and print how long it really took so a slow sheet is still seen.
        let t0 = Date()
        let opened = sheet.waitForExistence(timeout: 20) || close.exists
        print("DIAG| share sheet for \(id) took \(String(format: "%.1f", Date().timeIntervalSince(t0))) s (opened: \(opened))")
        let shot = XCTAttachment(screenshot: app.screenshot()); shot.name = "\(id) round \(round) — share open"; shot.lifetime = .keepAlways; add(shot)
        XCTAssertTrue(opened, "\(id) didn't open the Share sheet (round \(round))")
        if close.exists && close.isHittable { close.tap() }
        else { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.06)).tap() }
        // 1 Dec: on the CI iPhone the first close tap sometimes didn't land (Done stayed covered). Try again a different way
        // each time — the Close button by name, a swipe down on the sheet, a tap above it — before calling it stuck.
        for attempt in 0..<3 where !sheet.waitForNonExistence(timeout: 6) {
            print("DIAG| share sheet still open after close attempt \(attempt + 1) (\(id))")
            switch attempt {
            case 0: let c = app.buttons.matching(NSPredicate(format: "label IN {'Close','Dismiss','Done'} AND identifier != 'Done'")).firstMatch
                    if c.exists && c.isHittable { c.tap() } else { app.swipeDown() }
            case 1: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.45)).press(forDuration: 0.1, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.98)))
            default: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.02)).tap()
            }
        }
        XCTAssertTrue(sheet.waitForNonExistence(timeout: 10), "the Share sheet didn't close (round \(round))")
        sleep(2)
        let after = XCTAttachment(screenshot: app.screenshot()); after.name = "\(id) round \(round) — after closing"; after.lifetime = .keepAlways; add(after)
        let done = app.buttons["Done"].firstMatch
        print("DIAG| after \(id) round \(round): Done exists=\(done.exists) hittable=\(done.exists && done.isHittable); button hittable=\(b.exists && b.isHittable)")
        if !(done.exists) {
            print("DIAG| navigation bars: " + app.navigationBars.allElementsBoundByIndex.map { "\($0.identifier) buttons=\($0.buttons.count) frame=\(Int($0.frame.minY))+\(Int($0.frame.height))" }.joined(separator: " | "))
        }
        // 1 Dec: the page can settle a moment after the sheet goes, and the button may sit just off-screen where the test
        // scrolled to reach it. Give it a few seconds and a scroll each way before calling it unreachable.
        for step in 0..<6 where !(b.exists && b.isHittable) {
            sleep(1)
            if step == 2 { app.swipeUp() } else if step == 4 { app.swipeDown(); app.swipeDown() }
        }
        let ok = done.exists && done.isHittable && b.exists && b.isHittable && mustSurvive.allSatisfy(\.exists)
        XCTAssertTrue(mustSurvive.allSatisfy(\.exists), "the result vanished after the Share sheet closed (\(id), round \(round))")
        XCTAssertTrue(b.exists && b.isHittable, "the page went blank after the Share sheet closed — \(id) can't be reached (round \(round))")
        XCTAssertTrue(done.exists && done.isHittable, "Done is gone after the Share sheet closed (\(id), round \(round))")
        return ok
    }

    private func openTableResult(_ extra: [String] = []) -> (XCUIApplication, XCUIElement, XCUIElement) {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "run-table-to-sheet", "-uitest", "-sample"] + extra
        app.launch()
        let card = app.descendants(matching: .any)["table-finish"].firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 60), "the table result never showed")
        let grid = app.descendants(matching: .any)["table-grid"].firstMatch
        XCTAssertTrue(grid.exists, "the result has no table on it")
        let first = XCTAttachment(screenshot: app.screenshot()); first.name = "table result"; first.lifetime = .keepAlways; add(first)
        XCTAssertTrue(app.buttons["Done"].firstMatch.isHittable, "Done can't be reached even before sharing")
        return (app, card, grid)
    }

    /// 27 Nov (Manan's recording): on "Turn a photo of a table into a spreadsheet", tapping CSV or Open in Numbers
    /// blanked the page and took Done with it. The result and Done must stay through every Share sheet, more than once.
    func testTableResultStaysOnScreenThroughTheShareSheet() {
        let (app, card, grid) = openTableResult()
        // Every column fits the screen — nothing to scroll sideways.
        XCTAssertLessThanOrEqual(grid.frame.maxX, app.windows.firstMatch.frame.maxX + 1, "the table runs off the right edge")
        let cells = app.staticTexts.matching(identifier: "table-grid").allElementsBoundByIndex.prefix(8).map(\.label)
        print("DIAG| table first cells: \(cells)")
        XCTAssertEqual(Array(cells.prefix(4)), ["Role", "Team", "Rate", "Openings"], "the header row wasn't read as Role, Team, Rate, Openings")
        for round in 1...2 {
            shareAndClose(app, "table-csv", round: round, mustSurvive: [card, grid])
            shareAndClose(app, "table-xlsx", round: round, mustSurvive: [card, grid])
        }
        let all = app.buttons["table-show-all"].firstMatch
        if all.waitForExistence(timeout: 5) {
            all.tap()
            XCTAssertTrue(app.staticTexts["$64"].waitForExistence(timeout: 5), "Show all didn't show the last row")
        }
    }

    /// Done stays on screen however far the result is scrolled (28 Nov: the toolbar's Done scrolled away with the page,
    /// which is what Manan saw after tapping CSV — the Share sheet only made it noticeable).
    func testDoneStaysWhenTheResultIsScrolled() {
        let (app, card, _) = openTableResult()
        let done = app.buttons["Done"].firstMatch
        for n in 1...4 {
            app.swipeUp()
            sleep(1)
            XCTAssertTrue(done.exists && done.isHittable, "Done went away after scrolling down \(n) time(s)")
        }
        let shot = XCTAttachment(screenshot: app.screenshot()); shot.name = "scrolled to the bottom"; shot.lifetime = .keepAlways; add(shot)
        // 28 Nov run: Done was hittable but its tap count stayed 0 — the tap never reached the Button. Show what else
        // sits where Done is (every Done, every navigation bar, the window) so the next run names the culprit.
        let dones = app.buttons.matching(identifier: "Done").allElementsBoundByIndex
        print("DIAG| Done buttons: \(dones.count) — \(dones.map { "\($0.frame) hittable=\($0.isHittable) value=\(String(describing: $0.value))" })")
        print("DIAG| nav bars: \(app.navigationBars.allElementsBoundByIndex.map { "\($0.identifier) \($0.frame)" }) window=\(app.windows.firstMatch.frame)")
        // 28 Nov run 46158014941: after scrolling, XCUITest's element tap never touched the screen (Done counted 0 raw
        // touches, no nav bar, one Done), while a tap at Done's own pixels closed the page. A finger is a tap at those
        // pixels, so that is what this checks.
        done.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        let closed = card.waitForNonExistence(timeout: 10)
        if !closed {
            print("DIAG| still open 10s after a finger tap on Done: value=\(done.exists ? String(describing: done.value) : "gone")")
            let s2 = XCTAttachment(screenshot: app.screenshot()); s2.name = "after tapping Done"; s2.lifetime = .keepAlways; add(s2)
            print("DIAG| tree near Done:\n\(String(app.debugDescription.prefix(6000)))")
        }
        XCTAssertTrue(closed, "Done didn't close the result")
    }

    /// The CSV button on the same page, and another tool's Share button (KeepShare): Done must survive both.
    func testTableCSVKeepsDone() {
        let (app, card, grid) = openTableResult([])
        shareAndClose(app, "table-csv", round: 1, mustSurvive: [card, grid])
    }
    func testKeepShareKeepsDone() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "run-text-to-qr", "-uitest", "-sample"]
        app.launch()
        let share = app.buttons["keep-share"].firstMatch
        XCTAssertTrue(share.waitForExistence(timeout: 40), "the QR result has no Share button")
        shareAndClose(app, "keep-share", round: 1, mustSurvive: [app.descendants(matching: .any)["code-finish"].firstMatch])
    }

    /// 28 Nov (Manan's Home redesign): the say-it box, the camera, the six "Got something?" chips, all twelve Most loved
    /// tiles and all eight helper groups are on one screen with no scrolling; the box has the mic inside, and there is
    /// no grey button that can't be tapped — the "Make it" arrow appears only once words are typed.
    func testHomeFitsOneScreenWithTwelveTools() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest"]
        app.launch()
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["describe-field"].firstMatch.waitForExistence(timeout: 25))
        sleep(1)
        let screen = app.windows.firstMatch.frame
        let shot = XCTAttachment(screenshot: app.screenshot()); shot.name = "Home"; shot.lifetime = .keepAlways; add(shot)
        func onScreen(_ id: String) -> Bool {
            let e = any[id].firstMatch
            return e.exists && e.isHittable && screen.contains(CGPoint(x: e.frame.midX, y: e.frame.maxY - 1))
        }
        for id in ["describe-field", "home-camera", "have-photo", "have-video", "have-audio", "have-pdf", "have-file"] {
            XCTAssertTrue(onScreen(id), "\(id) isn't on the first screen")
        }
        XCTAssertFalse(any["describe-build"].exists, "a Make it button shows before anything is typed")
        let cards = any.matching(NSPredicate(format: "identifier BEGINSWITH 'try-'")).allElementsBoundByIndex.map(\.identifier)
        XCTAssertFalse(cards.isEmpty, "no job cards on Home")
        XCTAssertEqual(cards.filter { !onScreen($0) }, [], "job cards below the fold")
        XCTAssertTrue(onScreen("home-try"), "Try something new card below the fold")
        // Typing: the mic becomes "Make it", the camera steps aside, and Make it works.
        let field = app.textFields["describe-field"].exists ? app.textFields["describe-field"] : app.textViews["describe-field"]
        field.tap()
        if app.buttons["Continue"].waitForExistence(timeout: 2) { app.buttons["Continue"].tap() }
        field.typeText("remind me every Monday to put the bins out")
        XCTAssertTrue(any["describe-build"].firstMatch.waitForExistence(timeout: 5), "no Make it arrow once words are typed")
        XCTAssertTrue(any["describe-build"].firstMatch.isEnabled)
        XCTAssertFalse(any["home-camera"].exists && any["home-camera"].isHittable, "the camera should step aside while typing")
    }

    /// Each Most loved tile opens its tool (or the reminders), and Back comes home.
    func testEveryHomeTileOpensItsTool() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest"]
        app.launch()
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["describe-field"].firstMatch.waitForExistence(timeout: 25))
        let ids = any.matching(NSPredicate(format: "identifier BEGINSWITH 'try-'")).allElementsBoundByIndex.map(\.identifier)
        XCTAssertFalse(ids.isEmpty, "no job cards on Home")
        for id in ids {
            let tile = any[id].firstMatch
            XCTAssertTrue(tile.waitForExistence(timeout: 10), "\(id) tile missing")
            tile.tap()
            sleep(2)
            XCTAssertFalse(any["describe-field"].firstMatch.isHittable, "\(id) didn't open anything")
            // 1 Dec: on a slow CI simulator one back tap sometimes landed before the screen was ready and Home never came
            // back. Go back a step at a time, checking Home after each, until it is there.
            for _ in 0..<4 where !any["describe-field"].firstMatch.waitForExistence(timeout: 6) {
                let back = app.navigationBars.buttons.element(boundBy: 0)
                if back.exists { back.tap() } else { app.swipeRight() }
            }
            XCTAssertTrue(any["describe-field"].firstMatch.waitForExistence(timeout: 15), "couldn't get back Home from \(id)")
            sleep(1)
        }
        XCTAssertEqual(app.state, .runningForeground)
    }

    /// The Home camera (28 Nov): one button for a photo or a video. A photo shows what Tenzy can do with a photo; a video,
    /// what it can do with a video. Close never strands you.
    func testHomeCameraTakesAPhotoOrAVideo() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest", "-homecam"]
        app.launch()
        let any = app.descendants(matching: .any)
        let cam = any["home-camera"].firstMatch
        XCTAssertTrue(cam.waitForExistence(timeout: 25))
        cam.tap()
        XCTAssertTrue(any["homecam-shutter"].firstMatch.waitForExistence(timeout: 10), "the camera didn't open")
        XCTAssertTrue(any["homecam-photo"].exists && any["homecam-video"].exists, "no Photo / Video switch")
        any["homecam-close"].firstMatch.tap()
        XCTAssertTrue(cam.waitForExistence(timeout: 10), "Close didn't come back to Home")
        // A photo.
        cam.tap()
        XCTAssertTrue(any["homecam-shutter"].firstMatch.waitForExistence(timeout: 10))
        any["homecam-shutter"].firstMatch.tap()
        let suggested = any["what-it-is"].firstMatch
        XCTAssertTrue(suggested.waitForExistence(timeout: 25), "no photo options after taking a photo")
        let s1 = XCTAttachment(screenshot: app.screenshot()); s1.name = "after a photo"; s1.lifetime = .keepAlways; add(s1)
        // The sheet doesn't always go on the first swipe on a busy simulator; swipe again until Home is back.
        // 1 Dec: the camera button also exists while the sheet is still open over Home, so "it exists" proved nothing and the
        // next tap landed on the sheet. Wait until the sheet itself is gone and the button can really be tapped.
        for _ in 0..<5 where any["what-it-is"].firstMatch.exists { app.swipeDown(velocity: .fast); sleep(2) }
        XCTAssertFalse(any["what-it-is"].firstMatch.exists, "the photo options didn't close")
        XCTAssertTrue(cam.waitForExistence(timeout: 15) && cam.isHittable, "Home's camera button isn't back")
        // A video.
        cam.tap()
        XCTAssertTrue(any["homecam-shutter"].firstMatch.waitForExistence(timeout: 25), "the camera didn't open the second time")
        XCTAssertTrue(any["homecam-video"].firstMatch.waitForExistence(timeout: 15))
        any["homecam-video"].firstMatch.tap()
        any["homecam-shutter"].firstMatch.tap()   // start
        sleep(1)
        any["homecam-shutter"].firstMatch.tap()   // stop
        // A video gets its own page (header + "What do you want to do with it?"), not the photo's suggested card.
        XCTAssertTrue(any["video-header"].firstMatch.waitForExistence(timeout: 30), "no video options after filming — \(Self.onScreen(app))")
        let s2 = XCTAttachment(screenshot: app.screenshot()); s2.name = "after a video"; s2.lifetime = .keepAlways; add(s2)
        let words = app.staticTexts.allElementsBoundByIndex.map(\.label).joined(separator: " ").lowercased()
        XCTAssertTrue(words.contains("video"), "the options don't speak about the video: \(words.prefix(300))")
    }

    /// 26 Nov: Settings › Help › Watch how lists the three films, opens one full screen, and Done comes back.
    func testWatchHowOpensTheFilms() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "settings", "-uitest"]
        app.launch()
        // 13 Dec: Help and how-tos is one row (the Figma Settings); it offers How Tenzy works and Watch how.
        let row = app.buttons["settings-help"]
        XCTAssertTrue(row.waitForExistence(timeout: 20), "Settings has no Help and how-tos row — \(Self.onScreen(app))")
        var swipes = 0
        while !row.isHittable && swipes < 8 { app.swipeUp(); swipes += 1 }
        sleep(1)
        let before = "row hittable \(row.isHittable) at \(row.frame) after \(swipes) swipes"
        row.tap()
        let watch = app.buttons["Watch how"]
        XCTAssertTrue(watch.waitForExistence(timeout: 10), "Help and how-tos didn't offer Watch how — \(Self.buttons(app))")
        watch.tap()
        // 26 Nov: the first run found none of the three after the tap — say what was on screen instead.
        XCTAssertTrue(app.buttons["howto-say-what-you-need"].waitForExistence(timeout: 10),
                      "Watch how didn't show its films (\(before)) — \(Self.onScreen(app)) — buttons: \(Self.buttons(app))")
        for id in ["set-an-autorun", "got-something"] {
            XCTAssertTrue(app.buttons["howto-\(id)"].exists, "the \(id) film isn't listed")
        }
        app.buttons["howto-set-an-autorun"].tap()
        let done = app.buttons["howto-done"]
        XCTAssertTrue(done.waitForExistence(timeout: 10), "the film didn't open")
        sleep(3)
        done.tap()
        XCTAssertTrue(app.buttons["howto-got-something"].waitForExistence(timeout: 5), "Done didn't come back to the list")
        XCTAssertEqual(app.state, .runningForeground)
    }

    /// The first buttons on screen, by identifier and label.
    static func buttons(_ app: XCUIApplication) -> String {
        app.buttons.allElementsBoundByIndex.prefix(24).map { "\($0.identifier)|\($0.label)" }.joined(separator: ", ")
    }

    /// What a failing step saw: which page (by its identifier), and its first lines of text.
    static func onScreen(_ app: XCUIApplication) -> String {
        let pages = ["smartruns", "smartposts", "smartreceipts", "smartrun-working"].filter { app.descendants(matching: .any)[$0].firstMatch.exists }
        let words = app.staticTexts.allElementsBoundByIndex.prefix(14).map(\.label).joined(separator: " / ")
        return "on screen: \(pages.isEmpty ? "no known page" : pages.joined(separator: ", ")) — \(words)"
    }

    /// 26 Nov: the second how-to film froze — the app stopped answering at the end of a receipts Test run, with the
    /// switch tapped but not on. The same steps as the film: the app must keep answering and the receipt must be found.
    func testReceiptTestRunKeepsTheAppAnswering() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "smartruns", "-uitest", "-seedreceipt"]
        addUIInterruptionMonitor(withDescription: "permission") { alert in
            for b in ["Allow", "Allow While Using App", "OK", "Allow Full Access"] where alert.buttons[b].exists { alert.buttons[b].tap(); return true }
            return false
        }
        app.launch()
        let any = app.descendants(matching: .any)
        let on = any["smartrun-on-receipts"].firstMatch
        XCTAssertTrue(on.waitForExistence(timeout: 30), "the autoruns page didn't open")
        sleep(4)
        if (on.value as? String) != "1" { on.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap() }
        sleep(1)
        app.staticTexts["Smart autoruns"].firstMatch.tap()
        sleep(2)
        print("RECEIPTRUN| switch \(on.value as? String ?? "?") before Test run")
        let test = any["smartrun-test-receipts"].firstMatch
        XCTAssertTrue(test.waitForExistence(timeout: 10))
        test.tap()
        let check = any["smartrun-check-receipts"].firstMatch
        XCTAssertTrue(check.waitForExistence(timeout: 120), "Test run didn't finish — \(Self.onScreen(app))")
        check.tap()
        XCTAssertTrue(any["smartreceipt-card"].firstMatch.waitForExistence(timeout: 10), "the review page shows no receipt — \(Self.onScreen(app))")
        XCTAssertEqual(app.state, .runningForeground)
    }

    /// Smart autorun, receipts (25 Nov): switched on and Test run on a real receipt photo taken today, it finds and reads
    /// it — shop, total — waits for a look, and Add puts exactly one correct row into this month's expense sheet.
    func testReceiptsAutorunReadsTodaysReceiptIntoTheSheet() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "smartruns", "-uitest", "-seedreceipt"]
        addUIInterruptionMonitor(withDescription: "notifications") { alert in
            for b in ["Allow", "Allow Full Access", "Allow Access to All Photos", "OK"] where alert.buttons[b].exists { alert.buttons[b].tap(); return true }
            return false
        }
        app.launch()
        let any = app.descendants(matching: .any)
        let on = any["smartrun-on-receipts"].firstMatch
        XCTAssertTrue(on.waitForExistence(timeout: 20), "the autoruns page didn't open")
        // 6 Dec (failed twice in a row on CI): the first tap could land while the page was still settling, and the old
        // loop only ever tapped the title after that, so the switch was never tapped again. Now: wait for the page to
        // settle, answer iPhone's Photos / notifications alerts directly on the home screen, and tap the switch again
        // only when no alert is up and nothing happened for a while.
        sleep(3)
        let sb = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        var lastTap = Date.distantPast
        let deadline = Date().addingTimeInterval(45)
        while (on.value as? String) != "1" && Date() < deadline {
            let alert = sb.alerts.firstMatch
            if alert.exists {
                if let b = ["Allow", "Allow Full Access", "Allow Access to All Photos", "OK"].first(where: { alert.buttons[$0].exists }) {
                    alert.buttons[b].tap()
                }
                lastTap = Date()
            } else if Date().timeIntervalSince(lastTap) > 8 {
                if !on.isHittable { app.swipeUp(velocity: .slow) }
                on.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
                lastTap = Date()
            } else {
                app.staticTexts["Smart autoruns"].firstMatch.tap()  // lets the interruption monitor answer an in-app alert
            }
            sleep(1)
        }
        XCTAssertEqual(on.value as? String, "1",
                       "the receipts autorun didn't switch on (value \(on.value ?? "nil")) — \(Self.onScreen(app))")
        let test = any["smartrun-test-receipts"].firstMatch
        XCTAssertTrue(test.waitForExistence(timeout: 10))
        test.tap()
        let check = any["smartrun-check-receipts"].firstMatch
        XCTAssertTrue(check.waitForExistence(timeout: 120), "Test run didn't find today's receipt photo")
        check.tap()
        let card = any["smartreceipt-card"].firstMatch
        XCTAssertTrue(card.waitForExistence(timeout: 10), "the review page shows no receipt")
        XCTAssertTrue(app.textFields.matching(NSPredicate(format: "value CONTAINS[c] 'corner market'")).firstMatch.exists,
                      "the shop wasn't read as Corner Market: \(app.textFields.allElementsBoundByIndex.map { $0.value as? String ?? "" })")
        XCTAssertTrue(app.textFields.matching(NSPredicate(format: "value == '12.37'")).firstMatch.exists,
                      "the total wasn't read as 12.37 — fields: \(app.textFields.allElementsBoundByIndex.map { $0.value as? String ?? "" }); card: \(card.label) | \(app.staticTexts.allElementsBoundByIndex.map(\.label).joined(separator: " / "))")
        let add = any["smartreceipts-add"].firstMatch
        XCTAssertTrue(add.waitForExistence(timeout: 5), "a receipt that adds up isn't ready to add")
        add.tap()
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH '1 receipt added to'")).firstMatch.waitForExistence(timeout: 5),
                      "Add didn't say one receipt went into the sheet")
        XCTAssertEqual(app.state, .runningForeground)
    }

    /// 25 Nov: the Home camera. A picture of a receipt opens "what to do with it" with the receipt job suggested first.
    func testHomeCameraSuggestsWhatToDoWithThePicture() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest", "-camerasample"]
        app.launch()
        let cam = app.descendants(matching: .any)["home-camera"].firstMatch
        XCTAssertTrue(cam.waitForExistence(timeout: 20), "Home has no camera button")
        cam.tap()
        let suggested = app.descendants(matching: .any)["what-it-is"].firstMatch
        XCTAssertTrue(suggested.waitForExistence(timeout: 20), "no suggestion after the picture")
        XCTAssertTrue(app.descendants(matching: .any)["job-chain-receipt-run"].firstMatch.waitForExistence(timeout: 20), "adding it to the expenses isn't offered")
        let words = (suggested.label + " " + app.staticTexts.allElementsBoundByIndex.map(\.label).joined(separator: " ")).lowercased()
        XCTAssertTrue(words.contains("receipt"), "the suggestion doesn't say it's a receipt: \(suggested.label)")
    }

    /// Smart autorun, drives (25 Nov): today's two drives wait for a look; marking the first as Business logs exactly that
    /// one in Business Miles with its miles, and the personal one is left out.
    func testDrivesAutorunLogsTheWorkDrive() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "smartdrives", "-uitest", "-seeddrives"]
        app.launch()
        let any = app.descendants(matching: .any)
        let cards = any.matching(identifier: "smartdrive-card")
        XCTAssertTrue(cards.firstMatch.waitForExistence(timeout: 20), "no drives to look at")
        XCTAssertEqual(cards.count, 2)
        let miles = app.textFields.matching(identifier: "smartdrive-miles").allElementsBoundByIndex.map { $0.value as? String ?? "" }
        XCTAssertEqual(miles, ["4.2", "1.3"], "the miles shown aren't the drives' distances")
        any.matching(identifier: "smartdrive-business").element(boundBy: 0).tap()
        let log = any["smartdrives-log"].firstMatch
        XCTAssertTrue(log.label.contains("1"), "Log button: \(log.label)")
        log.tap()
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH '1 drive logged'")).firstMatch.waitForExistence(timeout: 5),
                      "it didn't say one drive was logged")
        XCTAssertEqual(cards.count, 0, "both drives were looked at, so neither waits any more")
    }

    /// Smart autorun, heavy videos (25 Nov): a wastefully saved 12-second 1080p clip taken today is made smaller, the
    /// copy passes the frame-by-frame "looks the same" check, it's saved to Photos, and the originals are only offered
    /// for deletion after that.
    func testHeavyVideoAutorunMakesASmallerCopyThatLooksTheSame() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "smartruns", "-uitest", "-seedheavyvideo"]
        app.launch()
        let any = app.descendants(matching: .any)
        let test = any["smartrun-test-heavyVideos"].firstMatch
        XCTAssertTrue(test.waitForExistence(timeout: 60), "the autoruns page didn't open")
        XCTAssertTrue(any["seed-done"].firstMatch.waitForExistence(timeout: 180), "the test clip never reached the photo library")
        if !test.isHittable { app.swipeUp() }
        test.tap()
        // 1 Dec: asked of the whole screen ("any"), every 5 s poll walked a huge tree and the test runner spent the whole
        // wait inside those queries (CI showed it busy in 114 of 140 samples). Ask for the exact kind of element instead.
        let check = app.buttons["smartrun-check-heavyVideos"].firstMatch
        let note = app.staticTexts["smartruns-note"].firstMatch
        // Making a 1080p clip smaller on a simulator is slow: wait for the result, or for the run to say why not.
        let deadline = Date().addingTimeInterval(600)
        while Date() < deadline, !check.exists, !(note.exists && note.label.contains("Test run")) { sleep(10) }
        XCTAssertTrue(check.exists, "no smaller copy was made: \(note.exists ? note.label : "no message")")
        // 30 Nov full run: one blind swipe could carry the button past the top (the page then drops it). Bring it into
        // view a step at a time, back down if it went past.
        for _ in 0..<4 where !(check.exists && check.isHittable) { app.swipeUp(velocity: .slow) }
        for _ in 0..<4 where !(check.exists && check.isHittable) { app.swipeDown(velocity: .slow) }
        check.tap()
        let row = any["smartvideo-row"].firstMatch
        XCTAssertTrue(row.waitForExistence(timeout: 10))
        XCTAssertTrue(app.staticTexts["Looks the same — 7 frames checked"].exists)
        XCTAssertFalse(any["smartvideos-delete"].exists, "deleting originals must never be offered before the copy is saved")
        any["smartvideos-save"].firstMatch.tap()
        XCTAssertTrue(any["smartvideos-delete"].firstMatch.waitForExistence(timeout: 30), "after saving, deleting the originals isn't offered")
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH '1 smaller copy saved'")).firstMatch.exists)
    }

    /// Smart autorun, ready to post (25 Nov): today's clip comes out tall 9:16 with the chosen look, plays in place, and
    /// Save puts it in Photos with the apps to post from one tap away.
    func testReadyToPostMakesATallClipAndSavesIt() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "smartruns", "-uitest", "-seedheavyvideo"]
        app.launch()
        let any = app.descendants(matching: .any)
        let test = any["smartrun-test-readyToPost"].firstMatch
        XCTAssertTrue(test.waitForExistence(timeout: 60), "the autoruns page didn't open")
        XCTAssertTrue(any["seed-done"].firstMatch.waitForExistence(timeout: 180), "the test clip never reached the photo library")
        while !test.isHittable { app.swipeUp() }
        test.tap()
        let check = any["smartrun-check-readyToPost"].firstMatch
        let note = any["smartruns-note"].firstMatch
        let deadline = Date().addingTimeInterval(600)
        while Date() < deadline, !check.exists, !(note.exists && note.label.contains("Test run")) { sleep(5) }
        XCTAssertTrue(check.exists, "no clip was made ready: \(note.exists ? note.label : "no message")")
        while !check.isHittable { app.swipeUp() }
        check.tap()
        let player = any["smartpost-player"].firstMatch
        // 26 Nov: once, after Check, no clip within 10 s. Say what was on screen instead of only that it wasn't there.
        XCTAssertTrue(player.waitForExistence(timeout: 10), "the clip isn't shown to watch — \(Self.onScreen(app))")
        let wh = (player.value as? String ?? "").split(separator: "x").compactMap { Double($0) }
        XCTAssertEqual(wh.count, 2, "clip size unknown: \(player.value ?? "")")
        if wh.count == 2 { XCTAssertEqual(wh[1] / wh[0], 16.0 / 9.0, accuracy: 0.02, "not tall 9:16: \(wh)") }
        any["smartpost-save"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["In Photos — open the app to post it"].waitForExistence(timeout: 30), "it wasn't saved to Photos")
    }

    /// Smart autorun, business cards (25 Nov): a card photographed today is read into a contact (name, company, phone,
    /// email) and Save adds exactly that one to Contacts.
    func testBusinessCardsAutorunSavesTheContact() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "smartruns", "-uitest", "-seedcard"]
        addUIInterruptionMonitor(withDescription: "contacts") { alert in
            for b in ["Allow", "OK", "Allow Full Access"] where alert.buttons[b].exists { alert.buttons[b].tap(); return true }
            return false
        }
        app.launch()
        let any = app.descendants(matching: .any)
        let test = any["smartrun-test-businessCards"].firstMatch
        XCTAssertTrue(test.waitForExistence(timeout: 60), "the autoruns page didn't open")
        XCTAssertTrue(any["seed-done"].firstMatch.waitForExistence(timeout: 60), "the test card never reached the photo library")
        while !test.isHittable { app.swipeUp() }
        test.tap()
        let check = any["smartrun-check-businessCards"].firstMatch
        let note = any["smartruns-note"].firstMatch
        let deadline = Date().addingTimeInterval(240)
        while Date() < deadline, !check.exists, !(note.exists && note.label.contains("Test run")) { sleep(3) }
        XCTAssertTrue(check.exists, "the card wasn't read: \(note.exists ? note.label : "no message")")
        while !check.isHittable { app.swipeUp() }
        check.tap()
        let name = app.textFields.matching(identifier: "smartcard-name").firstMatch
        XCTAssertTrue(name.waitForExistence(timeout: 10))
        XCTAssertEqual(name.value as? String, "Priya Raman")
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'Northwind Analytics'")).firstMatch.exists, "company not read")
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'priya.raman@northwind-analytics.com'")).firstMatch.exists, "email not read")
        any["smartcards-save"].firstMatch.tap()
        app.staticTexts["New business cards"].firstMatch.tap()   // lets the monitor answer a Contacts prompt
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH '1 contact saved'")).firstMatch.waitForExistence(timeout: 15),
                      "the contact wasn't saved")
    }

    /// Paper into PDFs (26 Nov): a two-page lease photographed on a desk, seconds apart, becomes ONE two-page searchable
    /// PDF named "Residential Lease Agreement", and every page can be looked through before saving.
    func testPaperAutorunMakesOneSearchablePDFFromTwoPages() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "smartruns", "-uitest", "-seedpaper"]
        app.launch()
        let any = app.descendants(matching: .any)
        let test = any["smartrun-test-paperPDFs"].firstMatch
        XCTAssertTrue(test.waitForExistence(timeout: 60), "the autoruns page didn't open")
        XCTAssertTrue(any["seed-done"].firstMatch.waitForExistence(timeout: 60), "the test pages never reached the photo library")
        while !test.isHittable { app.swipeUp() }
        test.tap()
        let check = any["smartrun-check-paperPDFs"].firstMatch
        let note = any["smartruns-note"].firstMatch
        let deadline = Date().addingTimeInterval(300)
        while Date() < deadline, !check.exists, !(note.exists && note.label.contains("Test run")) { sleep(3) }
        XCTAssertTrue(check.exists, "no PDF was made: \(note.exists ? note.label : "no message")")
        XCTAssertEqual(check.label, "Check 1", "the two pages should be one document")
        while !check.isHittable { app.swipeUp() }
        check.tap()
        let title = app.textFields.matching(identifier: "smartpaper-title").firstMatch
        XCTAssertTrue(title.waitForExistence(timeout: 10))
        XCTAssertEqual(title.value as? String, "Residential Lease Agreement")
        let facts = any["smartpaper-facts"].firstMatch
        XCTAssertTrue(facts.label.hasPrefix("2 pages"), "pages: \(facts.label)")
        let words = Int(facts.label.components(separatedBy: " · ").last?.split(separator: " ").first ?? "") ?? 0
        XCTAssertGreaterThan(words, 80, "the text layer is thin: \(facts.label)")
        XCTAssertTrue(any["smartpaper-split"].firstMatch.exists, "a two-page PDF can be split")
        any["smartpaper-look"].firstMatch.tap()
        XCTAssertTrue(any["paperlook"].firstMatch.waitForExistence(timeout: 10), "the pages didn't open")
        any["paperlook-done"].firstMatch.tap()
        XCTAssertTrue(any["smartpaper-save"].firstMatch.waitForExistence(timeout: 10))
    }

    /// "Just swiping the finger lets select multiple files" (Manan, 22 Nov): Home › Photo opens Tenzy's own grid, and a
    /// sideways swipe across the first row ticks every photo it passes over.
    func testSwipeAcrossPhotosPicksSeveral() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest"]
        app.launch()
        let tile = app.descendants(matching: .any)["have-photo"].firstMatch
        XCTAssertTrue(tile.waitForExistence(timeout: 20))
        tile.tap()
        let cells = app.buttons.matching(identifier: "finder-photo")
        XCTAssertTrue(cells.firstMatch.waitForExistence(timeout: 20), "the photo grid didn't open")
        guard cells.count >= 3 else { return }   // a simulator with fewer photos can't show a swipe
        // Three photos side by side in the top row, chosen by where they are on screen: the order the phone lists them
        // in isn't left to right (the 23 Nov run listed x = 308, 81, 195, so the old swipe crossed only two photos).
        let shown = (0..<min(cells.count, 24)).map { cells.element(boundBy: $0) }.filter { $0.isHittable }
        let rows = Dictionary(grouping: shown) { Int(($0.frame.midY / 10).rounded()) }
        guard let row = rows.filter({ $0.value.count >= 3 }).min(by: { $0.key < $1.key })?.value.sorted(by: { $0.frame.minX < $1.frame.minX }) else { return }
        let from = row[0].coordinate(withNormalizedOffset: CGVector(dx: 0.3, dy: 0.5))
        let to = row[2].coordinate(withNormalizedOffset: CGVector(dx: 0.7, dy: 0.5))
        from.press(forDuration: 0.05, thenDragTo: to)
        let use = app.buttons["finder-use"]
        XCTAssertTrue(use.waitForExistence(timeout: 5), "swiping across photos didn't pick any")
        XCTAssertTrue(use.label.contains("3"), "a swipe across three photos picked: \(use.label) — \(use.value as? String ?? "") (row x: \(row.prefix(3).map { Int($0.frame.midX) }))")
    }

    /// Home fits the phone (Manan, 1 Dec): no scrolling — the last thing on it, the daily-autoruns card, is whole on the
    /// screen above the tab bar the moment Home opens, and a drag up does not move anything.
    func testHomeFitsOnOneScreenWithoutScrolling() {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", "home", "-uitest"]
        app.launch()
        let any = app.descendants(matching: .any)
        XCTAssertTrue(any["describe-field"].firstMatch.waitForExistence(timeout: 25))
        let last = any["home-try"].firstMatch
        XCTAssertTrue(last.waitForExistence(timeout: 10), "the Try something new card is missing from Home")
        let screen = app.windows.firstMatch.frame
        XCTAssertTrue(last.isHittable, "the Try something new card is cut off — Home is taller than the screen")
        XCTAssertLessThanOrEqual(last.frame.maxY, screen.maxY - 40, "the Try something new card runs under the tab bar")
        let fit = any["fitsteps"].firstMatch
        let top = any["describe-field"].firstMatch
        print("DIAG| home before swipe: card \(last.frame) top \(top.frame) window \(screen) fit \(fit.exists ? (fit.value as? String ?? "?") : "none")")
        let before = last.frame
        app.swipeUp()
        sleep(1)
        print("DIAG| home after swipe: card \(last.frame) top \(top.frame) fit \(fit.exists ? (fit.value as? String ?? "?") : "none")")
        XCTAssertEqual(last.frame.minY, before.minY, accuracy: 1, "Home scrolled — it should fit the screen and stay put")
    }

}
