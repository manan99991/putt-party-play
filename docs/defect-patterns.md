# Tenzy defect patterns — the iron-clad QA checklist

Every item here is a **real bug found in the 15 Nov full-app review**, turned into a pass/fail gate.
Run this against **every tool — pre-built AND custom-built — and every flow/chain**, in that tool's
own context. A miss is a **test failure, not a cosmetic note**. The mobileqa agent is the final gate;
Claude runs this list first (unit-test the logic, reproduce off-device, green build) before handing over.

How to use: for each tool, drive the real flow with real data (not just "does it open"), and assert the
actual OUTPUT. Walk the hard cases on purpose — empty, huge, wrong-type, wrong-language, malformed,
offline, backgrounded. "Gracefully" is the bar: never a dead end, never a crash, never a silent nothing.

## A. Input handling (never dead-end — best-effort on anything)
1. **Wrong-type input is handled, not rejected.** Paste an image into a text tool → read its words (OCR).
   Give a zip/office file → unpack or extract text; never "couldn't open". Non-link text to a link tool →
   don't offer it as a dead option.
2. **Empty / nothing-copied / nothing-selected** → a clear, specific next step, never a blank result.
3. **Huge input** (a whole file, a 20-min recording, 20 photos) → bounded, scrollable, completes.
4. **Malformed / unexpected content** (raw HTML/JS/CSS, a scanned PDF with no text, a corrupt image) →
   stripped to something useful or a precise message; **never dump raw markup/code** at the user.
5. **A failed operation never consumes the user's quota/limit.**

## B. Output & preview (standing guiding rule)
6. **Preview before Save/Share for every output type** — photo, PDF, text/CSV, **video (player)**,
   **audio (player)**, and each item in a **batch**. The user confirms what was built before it leaves.
7. **Bounded result boxes** — long text/results scroll *inside* a fixed box; the page never stretches a
   whole screen before the actions.
8. **Readable, not raw** — a file shows its name + readable content, never a tag/byte dump.
9. **Multi-item results offer the obvious choice** (e.g. image→PDF: one combined PDF vs separate).

## C. Options (smart default + only the few that matter)
10. **Each tool exposes the 1–3 options relevant to its type**, best default pre-selected — speed, size,
    format, merge-vs-separate, language, voice, length. Not a wall of knobs; custom tools inherit from
    their blocks.
11. **Format choices where they matter** (audio m4a/wav/aac, etc.) with a sensible default.

## D. Correctness & depth (earn the place, not a thin wrapper)
12. **The tool does the smart thing, not the lazy one** — "best frame" not a fixed midpoint; a real
    effect not one gimmick; the deepest honest result on-device.
13. **AI verdicts are right both ways** — no false negatives (missed scam) AND no false positives
    (genuine message/file called a scam). Signals corroborate; legit brands/domains whitelisted.
14. **Language-aware** — transcription/translation/AI output in the content's / user's language, not
    device-English only. Honest when a language isn't on-device supported.

## E. State, progress, lifecycle (standing rules)
15. **Fresh slate on launch** — a tool never opens showing a previous run's input/result.
16. **Live progress with honest time-remaining** (or an elapsed timer), accurate even if backgrounded —
    never a frozen/ambiguous spinner.
17. **Runs to completion backgrounded**, and **notifies on finish**.

## F. Controls & copy
18. **Every visible control actually does something visible** — no silent button (the Paste bug);
    feedback shows where the user is looking, not behind a sheet.
19. **Clear, correct copy** — labels/subtitles match what the tool does; no duplicate/misleading text;
    the screen explains itself and "works best with…" on open.
20. **Clipboard/type awareness** — show what's on the clipboard (prompt-free) so the user knows what
    they're working with.

## G. Design
21. **Ground, not flat** — gradient chassis + raised cards; one signal-coloured hero per screen.

## H. Store & privacy (never get flagged)
22. On-device only for AI (no cloud, no data leaves the phone); permission strings present; no
    background-mode over-claim; deletes via the system confirm; no copycat names/mascot/look of other
    apps; IAPs attached in the same submission. (Apply the Reckato rejection history before any submit.)

## I. Never freeze (main thread stays free)
23. Nothing slow on the main thread: no image decode/resize (`UIImage(contentsOfFile:)`, `Data(contentsOf:)`),
    file reads, PDF building, video scans, ML, or network waits inside a view body, `.task` on a @MainActor
    type, or a timer. Load once, off main (`Task.detached`), cache by key, show a placeholder meanwhile.
24. Views must not redo work on every refresh: a progress tick (5 a second) re-runs `body`, so anything
    loaded in `body` loads 5 times a second. Load in `.task(id:)` into `@State`.
25. Thumbnails are downsampled to the size shown (`UIImage.downsampled(maxDimension:)`), never full size.
26. No main-thread waits: no semaphores, `DispatchQueue.main.sync`, or locks held across slow work.
27. Progress is throttled (ProgressGate, at most 5 updates a second) so the UI never drowns.
28. CI proof: hangwatch samples the running app; busy 2 looks in a row = HANG = the run fails, with the
    stack saved (ios-hang-<part> on ci-logs). A freeze is never retried away as "simulator trouble".
    Every job that drives the app (tests AND realinput) runs the watcher, and the watcher must find the app however
    it was launched: UI tests pass arguments (`-route … -uitest`), and a match anchored at the app's name missed
    every UI-test freeze until 4 Dec. A "main thread busy" with an empty freeze list means the watcher is blind, not
    that the app is fine.
29. System lists are read once, off main, and kept: installed voices (`VoiceList.all`), fonts, calendars,
    photo albums. Never ask for one per item in a loop (4 Dec: the reader read the voice list per sentence on
    main → listen-later froze 30 s in ResultPageTests), and never inside a view body. Read it the first time it is
    needed, not during app launch (4 Dec: warming the voice list at launch left the trailer narrator silent), and
    never keep an empty list.
30. A `Task { }` started from a view runs ON MAIN. Wrapping the UI update in `MainActor.run` does not make the rest of
    it background work. File writes, video copies, PDF building and photo encode/decode inside such a Task go through
    `Task.detached` (5 Dec: `Outbox.make` copied a whole video on main at the end of every run, invoices built their
    PDF on main, the batch runner wrote every result on main).
31. A layout that measures itself must never feed its own measure. Work out a scale from a measure taken at scale 1,
    then hold it; change it only when the space or the content really changes, and ignore sub-point jitter (5 Dec:
    Home's FitSteps derived its scale from a height measured at the scaled width, so text rewrapped, the height moved,
    the scale moved, and Home re-laid itself out forever: HANG in every promise part). Restart sizing once the space
    has stopped changing (debounce the keyboard animation), never on every frame.
32. Nothing in a view body writes or copies files, and nothing is worked out from a whole catalogue on each redraw:
    memoise per screen (5 Dec: SmartPapersReview copied each PDF in body to feed ShareLink; GuideView re-sorted every
    tool and flow on every redraw).

33. No system object is made inside a computed property a view reads: `SFSpeechRecognizer(...)`, `CNContactStore()`,
    `EKEventStore()`, `AVAudioSession` queries, a link/scam check, a drawn sample image. A `var x: Bool { … }` on a view
    runs on every redraw (5 Dec: Home's `canDictate` made a speech recogniser per redraw to decide whether to show the
    mic, an XPC round trip each time, and it was the HANG in every test group). Work it out once in `.task(id:)`, off
    main, keep it in `@State`, and keep a per-key memo in the engine (`SpeechStream.canDictateOnDevice`,
    `ScamAnalyzer.remembered`, `SampleAssets.photo`).
34. Read the freeze report, don't count it. The checker now separates the app's own work (SLOW/HANG, which fail the run)
    from the UI-test framework reading the screen (XCTest queries and accessibility snapshots run on the app's main
    thread) and simulator cold-start loading (NOTE). Before 5 Dec those were reported as "system code only" freezes and
    hid the real one. A HANG that names only system code still counts: follow the heaviest path to the last app frame.
35. UI tests launch the app through `XCUIApplication.tenzy()`, which turns off Xcode's log mirroring (5 Dec: each screen
    read wrote a log line per attribute, so reading a busy screen took over a minute and tests failed with "Timed out
    while evaluating UI query" — a test-tool cost, not something a person sees). Never `XCUIApplication()` directly.
36. Never read a `GeometryReader` size inside `onPreferenceChange` (or any callback closure): the closure can hold an old
    proxy. Keep the size in `@State` from `onChange(of: g.size…, initial: true)` and read that (5 Dec: Home sat on its
    roomiest step, 757 pt tall in 725 pt of room, and scrolled, because the fit logic saw a stale height and did nothing).
    When a layout test fails, make the view say why (a UI-test-only readout of its state) before guessing at a fix.
37. A view that shows a clip gets its player from `await AVPlayer.loaded(url)`, never `AVPlayer(url:)` in onAppear/task
    (5 Dec: 87% of a second on the main thread each time the video result card appeared).
38. Test machines keep state now (Manan's Mac mini runs the tests, 5 Dec): every test part erases its simulator first, and
    no test may rely on "once per install" seeding or a previous part's data. The freeze checker counts a HANG only when
    the main thread never waited for input in two looks in a row; a launch's first 5 s is the simulator, not the app.
39. Never hand several Vision requests to one `perform([...])`: if one model can't load (the scene classifier can't in
    the simulator, and can fail on a phone short of memory) the call throws and the others come back empty too. Run each
    on its own (5 Dec: business-card and receipt photos scored zero because the text read was lost with the classifier).
40. Every CI housekeeping step on the Mac has a short time limit and can't fail the run: never walk ~/Library with du or
41. Live progress (RunProgress, a store's progress) is observed only by the small view that draws it, never by a whole page. 5 Dec: the Build page observed RunProgress, so every 0.3 s tick of any export — even an autorun shrinking a video on another page — redrew the whole Build page, and on GitHub's slower Macs the main thread stayed busy 30 s+ (heavy-video autorun test, 3 tries).
42. Never blur (setShadow, CIGaussianBlur) a full-frame layer per frame in a video renderer — bake it once per photo and draw the baked image. 5 Dec: Animate's subject pop-out blurred a 1080×1920 shadow on every frame, so a photo of a person in Video Studio sat at "Getting it ready… 50%" for 40 s+ (bar also lied: fixed 0.5, no real progress). Any long render passes real progress to its bar.
43. An "unavailable" message must name the real cause, re-check when the app returns from Settings, and never disable the controls on a guess. 5 Dec: Put Me In said "turn on Apple Intelligence" on a phone that had it on — it only accepted two Image Playground styles and swallowed ImageCreator's error.
44. No system calls (permission status, file reads) in a @State default — it re-runs every time the parent redraws. Read it once in .task. 5 Dec: ContactsView's CNContactStore status check inside FitSteps froze the main thread.
45. Core Image rendering for a live view runs on its own queue, one frame at a time, skipping frames while busy — never in MTKView.draw on the main thread. 5 Dec: MetalImageView held the main thread 100% in CI.
46. iOS 27 removed ImageCreator (drawing pictures without Apple's sheet). Use Apple's Image Playground sheet; never call ImageCreator on iOS 27+. 5 Dec: Put Me In said "turn on Apple Intelligence" on a phone that had it on.
47. Menus: a dish in a script the reader can't read never shows that script as its name — "Translating…" while it's being done, then pinyin/latin if every translation fails, with each leftover retried on its own. Bilingual dish-card menus (photos between staggered columns) are read card by card, not row by row.
    find (iCloud and privacy-protected folders stall it). 5 Dec: one cleanup sat 90 min and cancelled a whole test part.
48. A job on a shared Mac never picks a simulated phone by its name, and never empties one it hasn't checked. 24 Dec: the picture run took "iPhone 17e", which was the phone of another project, and erased it; the phone's id was in the log and nobody read it. A job makes its own phone and deletes it at the end, or runs `.github/tools/ours.sh` first, which refuses any phone holding an app that isn't ours.
49. Apple's sound stretcher (`audioTimePitchAlgorithm`, reader or export) falls behind above about 3x: at 5x the sound came late, at 10x the second half was gone, though the file had the right length. Squeeze in steps of 2x at most (`Respeed.squeezed`), and test where a loud part begins and ends, not only how long the file is.
50. Vision often gives level boxes for writing that leans 1 to 5 degrees, so the lean of each line can't be trusted: the angle comes from how the pieces of a table's rows line up (`DocEngine.slope`).
51. A smaller copy may only take the place of the original when nothing is lost with it: Live Photo, depth, HDR, slow motion, a second picture or sound track, edits, date, place, favourite, albums. Anything else is left alone and said (`Shrinker.losesSomething`).
52. A cut that copies keeps what was cut off inside the file, hidden by its edit list only; Apple's "highest quality" export also just copies an H.264 film. Read the finished file with the edit list taken away (`HiddenPartTests`), look at every export (`HiddenPart.inFile`), and make the pictures afresh or say that the part may still be there.
53. An estimate shown as a measurement is a wrong result: the top of a head guessed from eyes and chin came out a tenth short and was called right. Measure it, or say it wasn't found. Check the finished picture by another way than the tool's own.
54. A background check must look inside the photo, not at the strip the tool filled in beside it.

---

### Review-to-test traceability (already pinned in `ReviewRegressionTests.swift`)
- Scam false-negative (Amazon job) → `testAmazonJobScamIsLikelyScam`
- Scam false-positives (itinerary, googleapis, inferred http) → `testTravelItineraryIsNotAScam`,
  `testLegitGoogleSubdomainIsNotALookAlike`, `testInferredSchemeIsNotReportedAsUnencrypted`
- Raw markup dump → `testHtmlFileIsStrippedToReadableText`
- QR preview classification → `testQRWifiParsed`, `testQRLinkParsedAndOpenable`, `testQRContactParsed`, …

Every new tool/flow adds its own real-data output assertions here before it ships.
