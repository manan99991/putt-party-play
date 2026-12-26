import XCTest

/// 26 Nov (Manan: "camera button for tools that might need a camera directly in the app"): every tool that works on a
/// photo or video takes one right there. With `-fakecamera` the camera hands over a generated picture or clip at once,
/// so each test proves the tool actually received it and moved on — not just that a button exists.
final class CameraButtonTests: XCTestCase {
    private func open(_ route: String) -> XCUIApplication {
        let app = XCUIApplication.tenzy()
        app.launchArguments = ["-route", route, "-uitest", "-fakecamera"]
        app.launch()
        return app
    }

    /// Looks now and then, never continuously (a continuous wait starves the app's main thread in this Xcode).
    /// Long waits (a trailer or a reel being made) look every 10 s instead of every 2 s, so the checks don't crowd a
    /// busy simulator, and say how long they've waited — 27 Nov the trailer wait ended in "Timed out while evaluating
    /// UI query" with no clue how far it got.
    private func appears(_ e: XCUIElement, within seconds: Int) -> Bool {
        let every: UInt32 = seconds > 120 ? 10 : 2
        let start = Date()
        for n in 0..<max(1, seconds / Int(every)) {
            if e.exists { if every > 2 { print("WAIT|\(name)|found after \(Int(Date().timeIntervalSince(start))) s") }; return true }
            if every > 2, n % 3 == 0 { print("WAIT|\(name)|\(Int(Date().timeIntervalSince(start))) s and still waiting") }
            sleep(every)
        }
        return e.exists
    }

    private func tap(_ app: XCUIApplication, _ id: String, _ file: StaticString = #filePath, _ line: UInt = #line) {
        let b = app.buttons[id].firstMatch
        XCTAssertTrue(b.waitForExistence(timeout: 30), "no \(id) button — \(PromiseTests.onScreen(app))", file: file, line: line)
        var swipes = 0
        while b.exists && !b.isHittable && swipes < 6 { app.swipeUp(); swipes += 1 }
        sleep(1)
        b.tap()
    }

    /// 6 Dec (Manan's recording): the platform is picked on the first screen, so once a video is chosen Post a Video
    /// goes straight to making it for that platform — never a second "Where is it going?" grid or an extra
    /// "Get it ready" tap — and ends on one "Post on <app>" button.
    func testPostAVideoGoesStraightToThePlatformPicked() {
        let app = XCUIApplication.tenzy()
        // Two apps picked (remembered from last time): one video comes out ready for both.
        app.launchArguments = ["-route", "post", "-uitest", "-sample", "-post.platforms", "tiktok,stories"]
        app.launch()
        let open = app.buttons["post-open"].firstMatch
        XCTAssertTrue(appears(open, within: 120), "the chosen video never got ready for the platform picked — \(PromiseTests.onScreen(app))")
        XCTAssertFalse(app.buttons["post-make"].firstMatch.exists, "it asked again where the video is going")
        XCTAssertTrue(open.label.contains("Post on TikTok"), "the main button doesn't say where it posts: \(open.label)")
        let stories = app.buttons["post-show-stories"].firstMatch
        XCTAssertTrue(stories.exists, "the second app's version isn't offered — \(PromiseTests.onScreen(app))")
        stories.tap()
        XCTAssertTrue(appears(app.buttons["post-open"].firstMatch, within: 10) && app.buttons["post-open"].firstMatch.label.contains("Instagram Stories"),
                      "switching to Stories didn't switch the post button")
        XCTAssertTrue(app.descendants(matching: .any)["post-cover"].firstMatch.exists, "no way to pick the cover")
        let cover = app.buttons["post-cover-1"].firstMatch
        if cover.exists { cover.tap() }
        XCTAssertTrue(appears(app.buttons["post-open"].firstMatch, within: 60), "picking a cover broke the result")
    }

    func testPhotoStudioTakesAPhoto() {
        let app = open("studio")
        tap(app, "tool-camera")
        let job = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'studio-job-'")).firstMatch
        XCTAssertTrue(appears(job, within: 20), "the photo didn't reach Photo Studio — \(PromiseTests.onScreen(app))")
    }

    func testTranslateReadsAPhotoItTook() {
        let app = open("translate")
        let photo = app.buttons["Photo"].firstMatch
        XCTAssertTrue(photo.waitForExistence(timeout: 30))
        photo.tap()
        tap(app, "tool-camera")
        // The words it read show under "Original text" (a disclosure: a button, or text on some systems).
        let read = app.buttons["Original text"].firstMatch
        var seen = false
        for _ in 0..<20 where !seen { seen = read.exists || app.staticTexts["Original text"].exists || app.staticTexts["No text found in that photo."].exists; if !seen { sleep(2) } }
        XCTAssertTrue(seen, "Translate didn't read the photo it took — \(PromiseTests.onScreen(app))")
    }

    func testPriceCheckReadsAShelfPhoto() {
        let app = open("pricecheck")
        tap(app, "tool-camera")
        let said = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH 'Found ' OR label BEGINSWITH 'Couldn'")).firstMatch
        XCTAssertTrue(appears(said, within: 40), "Price check didn't read the photo it took — \(PromiseTests.onScreen(app))")
    }

    func testFitUnderALimitTakesAPhoto() {
        let app = open("fitit")
        tap(app, "tool-camera")
        let fit = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Fit under'")).firstMatch
        XCTAssertTrue(appears(fit, within: 20), "the photo didn't reach Fit Under a Limit — \(PromiseTests.onScreen(app))")
    }

    func testPrivacyScrubberTakesAPhoto() {
        let app = open("scrub")
        tap(app, "tool-camera")
        XCTAssertTrue(appears(app.buttons["Choose a different photo or video"].firstMatch, within: 30),
                      "the photo didn't reach the Scrubber — \(PromiseTests.onScreen(app))")
    }

    /// 1 Dec (Manan: emoji never land on the face, Pixelate does nothing): pick Pixelate, then Emoji, make the copy, and the
    /// finished picture must be on the screen — not just a Share button.
    func testScrubberStylesAreChosenAndTheResultIsShown() {
        let app = open("scrub")
        tap(app, "tool-camera")
        XCTAssertTrue(appears(app.buttons["Choose a different photo or video"].firstMatch, within: 30), "no photo in the Scrubber — \(PromiseTests.onScreen(app))")
        for style in ["Pixelate", "Emoji"] {
            let seg = app.buttons[style].firstMatch
            XCTAssertTrue(appears(seg, within: 10), "no \(style) style — \(PromiseTests.onScreen(app))")
            seg.tap()
            // 7 Dec: read straight after the tap, a busy runner hadn't redrawn yet. Wait for it to show as chosen.
            let picked = expectation(for: NSPredicate(format: "isSelected == true"), evaluatedWith: seg)
            XCTAssertEqual(XCTWaiter().wait(for: [picked], timeout: 10), .completed, "\(style) didn't become the chosen style")
        }
        let make = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Redact' OR label BEGINSWITH 'Make clean copy'")).firstMatch
        XCTAssertTrue(appears(make, within: 20), "no make button — \(PromiseTests.onScreen(app))")
        // The button stays off while faces and text are still being found (5 Dec: on a slow runner the tap landed while
        // it was off and did nothing), so wait for it to come on.
        let ready = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isEnabled == true"), object: make)
        XCTAssertEqual(XCTWaiter().wait(for: [ready], timeout: 60), .completed, "the make button never came on — \(PromiseTests.onScreen(app))")
        make.tap()
        XCTAssertTrue(appears(app.images["scrub-result"].firstMatch.exists ? app.images["scrub-result"].firstMatch : app.descendants(matching: .any)["scrub-result"].firstMatch, within: 30),
                      "the clean copy was made but never shown — \(PromiseTests.onScreen(app))")
    }

    func testReadyToSendTakesAPhoto() {
        let app = open("shareready")
        tap(app, "tool-camera")
        let ready = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH '1 file ready'")).firstMatch
        XCTAssertTrue(appears(ready, within: 20), "the photo didn't join the queue — \(PromiseTests.onScreen(app))")
    }

    func testCelebrateRecordsAClip() {
        let app = open("celebrate")
        tap(app, "tool-record")
        let preview = app.descendants(matching: .any)["celebrate-preview"].firstMatch
        XCTAssertTrue(appears(preview, within: 60), "the recorded clip didn't open in Celebrate — \(PromiseTests.onScreen(app))")
    }

    func testVideoRecordsAClip() {
        let app = open("video")
        tap(app, "tool-record")
        XCTAssertTrue(appears(app.buttons["Choose a different video"].firstMatch, within: 60),
                      "the recorded clip didn't open in Video — \(PromiseTests.onScreen(app))")
    }

    /// Brings a button on screen whichever way it lies (the Studio's page is long), then returns it.
    private func bring(_ app: XCUIApplication, _ id: String, _ file: StaticString = #filePath, _ line: UInt = #line) -> XCUIElement {
        let b = app.buttons[id].firstMatch
        // A grid further down the page isn't made until it's scrolled to.
        var looks = 0
        while !b.waitForExistence(timeout: 4) && looks < 8 { app.swipeUp(); looks += 1 }
        XCTAssertTrue(b.exists, "no \(id) button — \(PromiseTests.onScreen(app))", file: file, line: line)
        var swipes = 0
        while b.exists && !b.isHittable && swipes < 12 {
            if b.frame.midY < app.windows.firstMatch.frame.midY { app.swipeDown() } else { app.swipeUp() }
            swipes += 1
        }
        sleep(1)
        return b
    }

    /// Video Studio, start to finish: film a clip, put a face effect and Tenzy's own music on it, make the video, and
    /// get it ready for TikTok — all in the one tool.
    func testVideoStudioAddsAFaceEffectAndMusicThenGetsItReadyToPost() {
        let app = open("celebrate")
        tap(app, "tool-record")
        XCTAssertTrue(appears(app.buttons["fx-tab-funny"].firstMatch, within: 90), "the recorded clip didn't open in the Video Studio — \(PromiseTests.onScreen(app))")
        bring(app, "fx-tab-funny").tap()
        // The effects are shown one kind at a time (a wall of tiles was too much).
        for (group, id) in [("Heads", "fx-funny-balloon"), ("Stickers", "fx-funny-crown"), ("Moods", "fx-funny-tacky"), ("Body", "fx-funny-longlegs")] {
            bring(app, "fx-group-\(group)").tap()
            XCTAssertTrue(app.buttons[id].firstMatch.waitForExistence(timeout: 10), "no \(id) in the \(group) group")
        }
        // Bald was taken out (27 Nov): it must not be offered.
        for gone in ["bald", "alien", "zombie", "robot", "glow", "beautiful", "wholesome"] {
            XCTAssertFalse(app.buttons["fx-funny-\(gone)"].firstMatch.exists, "\(gone) is still offered")
        }
        bring(app, "fx-group-Stickers").tap()
        bring(app, "fx-funny-sunglasses").tap()
        bring(app, "fx-tab-music").tap()
        bring(app, "fx-music-synth-party").tap()
        XCTAssertTrue(app.sliders["fx-music-mix"].firstMatch.waitForExistence(timeout: 10), "no way to mix the music with the video's sound")
        XCTAssertTrue(app.buttons["fx-music-file"].firstMatch.exists, "no way to use your own song")
        bring(app, "fx-tab-background").tap()
        XCTAssertTrue(app.descendants(matching: .any)["fx-background-photo"].firstMatch.waitForExistence(timeout: 10), "no way to put your own photo behind you")
        bring(app, "celebrate-make").tap()
        // 12 Dec: on a busy simulator the making was still moving at 99% ("About 3s left") when a 300 s stopwatch ran
        // out. The bar is "never stuck": fail only if the progress line stops changing for 3 min (or after 15 min).
        let post = app.descendants(matching: .any)["studio-post"].firstMatch
        let progress = app.staticTexts.matching(NSPredicate(format: "label CONTAINS '%'")).firstMatch
        var last = "", lastChange = Date()
        let started = Date()
        while !post.exists && Date().timeIntervalSince(started) < 900 {
            let now = progress.exists ? progress.label : ""
            if now != last { last = now; lastChange = Date() }
            if Date().timeIntervalSince(lastChange) > 180 { break }
            _ = post.waitForExistence(timeout: 10)
        }
        XCTAssertTrue(post.exists, "no finished video with places to post it (stuck at \"\(last)\") — \(PromiseTests.onScreen(app))")
        XCTAssertTrue(app.descendants(matching: .any)["video-finish"].firstMatch.exists, "the finished video can't be saved or shared")
        bring(app, "post-tiktok").tap()
        XCTAssertTrue(appears(app.buttons["post-open"].firstMatch, within: 240), "it never got ready for TikTok — \(PromiseTests.onScreen(app))")
    }

    /// Funny Moments: film a clip, keep the record scratch it suggests, and a finished video comes out to watch.
    func testFunnyMomentsRecordsAClipAndMakesTheJoke() {
        let app = open("funny")
        tap(app, "tool-record")
        XCTAssertTrue(appears(app.buttons["funny-kind-scratch"].firstMatch, within: 60), "the recorded clip didn't open in Funny Moments — \(PromiseTests.onScreen(app))")
        tap(app, "funny-make")
        XCTAssertTrue(appears(app.descendants(matching: .any)["funny-result"].firstMatch, within: 240),
                      "no finished funny moment — \(PromiseTests.onScreen(app))")
    }

    /// Beat Reel: film a clip, and a reel cut to the music comes out to watch.
    func testBeatReelRecordsAClipAndCutsAReel() {
        let app = open("beatreel")
        tap(app, "tool-record")
        XCTAssertTrue(appears(app.buttons["reel-make"].firstMatch, within: 60), "the recorded clip didn't reach Beat Reel — \(PromiseTests.onScreen(app))")
        tap(app, "reel-style-party")
        tap(app, "reel-make")
        // 25 Dec: the edit plays first as a live preview; Save makes the file.
        XCTAssertTrue(appears(app.descendants(matching: .any)["reel-preview"].firstMatch, within: 300), "no preview — \(PromiseTests.onScreen(app))")
        tap(app, "reel-save")
        XCTAssertTrue(appears(app.descendants(matching: .any)["reel-result"].firstMatch, within: 300),
                      "no finished reel — \(PromiseTests.onScreen(app))")
    }

    /// Movie Trailer: film a clip, name the film, and a trailer comes out to watch.
    func testMovieTrailerRecordsAClipAndMakesATrailer() {
        let app = open("trailer")
        tap(app, "tool-record")
        let name = app.textFields["trailer-title"].firstMatch
        XCTAssertTrue(appears(name, within: 60), "the recorded clip didn't reach Movie Trailer — \(PromiseTests.onScreen(app))")
        name.tap(); name.typeText("The Test\n")
        tap(app, "trailer-make")
        // 9 Dec: the trailer (narrator voice + score + render) took 597 s on the 4 Dec pass and was still "Making
        // your trailer…" at 420 s today on a busy simulator — slow, not stuck. Give it 12 minutes on the simulator.
        // 9 Dec (2nd): the picture pass alone ran past 12 min on the GPU-less runner, still moving (87%, "1:44 left").
        // So the bar is "never stuck", not a stopwatch: fail only if the stage and percent stop changing for 3 min
        // (or after 25 min overall), and still demand the finished trailer at the end.
        // 25 Dec: the trailer plays first as a live preview; Save makes the file.
        XCTAssertTrue(appears(app.descendants(matching: .any)["trailer-preview"].firstMatch, within: 600), "no preview — \(PromiseTests.onScreen(app))")
        tap(app, "trailer-save")
        let result = app.descendants(matching: .any)["trailer-result"].firstMatch
        let stage = app.staticTexts["trailer-stage"].firstMatch
        var last = "", lastChange = Date()
        let started = Date()
        while !result.exists && Date().timeIntervalSince(started) < 1500 {
            let now = stage.exists ? stage.label : ""
            if now != last { last = now; lastChange = Date() }
            if Date().timeIntervalSince(lastChange) > 180 { break }
            _ = result.waitForExistence(timeout: 15)
        }
        XCTAssertTrue(result.exists, "no finished trailer (stuck at \"\(last)\" for \(Int(Date().timeIntervalSince(lastChange))) s) — \(PromiseTests.onScreen(app))")
    }

    func testPostItRecordsAClip() {
        let app = open("post")
        tap(app, "tool-record")
        // 7 Dec: Post it is now Social Video — a recorded clip goes straight to being made for the apps picked
        // (the "post-ready" card); the old "Your video" heading no longer exists.
        XCTAssertTrue(appears(app.descendants(matching: .any)["post-ready"].firstMatch, within: 120),
                      "the recorded clip didn't open in Social Video — \(PromiseTests.onScreen(app))")
    }

    /// The smart photo picker (every tool that opens it: receipts, cards, menus, "Got something? Photo"…).
    func testThePhotoPickerTakesAPhoto() {
        let app = open("home")
        tap(app, "have-photo")
        tap(app, "finder-camera")
        XCTAssertTrue(appears(app.staticTexts["What would you like to do?"].firstMatch, within: 40),
                      "a photo taken from the picker didn't reach \"What would you like to do?\" — \(PromiseTests.onScreen(app))")
    }

    /// A ready-made helper that starts with a video: Record a video runs it.
    func testAVideoHelperRunsOnAClipItRecorded() {
        let app = open("run-video-quiet")
        tap(app, "run-record-video")
        let done = app.descendants(matching: .any)["run-result"].firstMatch
        XCTAssertTrue(appears(done, within: 150), "the helper didn't finish on the recorded clip — \(PromiseTests.onScreen(app))")
    }
}
