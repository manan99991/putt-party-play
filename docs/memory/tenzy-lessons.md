---
name: tenzy-lessons
description: Tenzy failures (iPhone and Android), their causes and the rule that stops each one coming back. Read before every release run; .github/tools/lessons-check.sh runs the iPhone checks before every iOS build.
---
# Tenzy lessons

## RULE 0 (owner, 26 Dec): no saved thing is ever lost, on an app update or otherwise
What failed: "My days" on 1.2.72 showed only 25 Dec; earlier days gone. 1.2.69's diary key could be replaced (a reminder answered before the phone's first unlock deleted the Keychain key and stored a new one), so days sealed with the old key no longer opened; and lists read all-or-nothing could come back empty and be saved over.
The rule, for every store on both platforms:
- Every store has a version and a tested migration path; a copy is kept before any migration or overwrite (Android: SafeStore.write keeps .prev1/.prev2; Room db copied per app version, last 3; iOS: SafeList puts the file aside before a tolerant read; diary keeps a Before/ copy before re-sealing).
- A failed read never wipes or overwrites: keep the raw data and read item by item (iOS SafeList.decode / decodeMap; field-by-field decoders with defaults; Android per-field opt* reads).
- A key is never replaced or deleted: add-only Keychain writes; every key ever used is kept ("datakeys" + .keys) and tried.
- Data lives in Application Support / filesDir (backed up, never in Caches).
- Android Room: exportSchema = true, schemas committed, no fallbackToDestructiveMigration; a version bump needs a Migration and a MigrationTestHelper test.
- Upgrade tests seed exact data from earlier releases (DiaryUpgradeTests: 1.2.69 shapes and keys) and run in every build check; a red one blocks the ship.
- Every new app version first copies every store (files, settings, databases) to Backups/<old version> (DataGuard, iOS and Android; last 2 kept), then runs each store's migration chain step by step; a failed step leaves the store and retries next launch.
- A saved struct never gains a non-optional field without its own init(from:): .github/store-shapes/<release>.json snapshots every released shape and store-shapes.py fails the check otherwise. Snapshot each release: `python3 .github/tools/store-shapes.py snap <version> <commit>`.
- No key iOS deletes with the passcode (no WhenPasscodeSet): the vault key now lives after-first-unlock, this device only, behind Face ID/passcode; the old item is kept.
Enforced by .github/tools/lessons-check.sh (rule 0 block).

Each line: what failed, why, the rule now (and the check that enforces it).

## iPhone
1. Group A/B were merged late and their tests failed only after the merge -> a branch takes the latest release branch into itself and passes the FULL iOS suite there (GitHub Macs) before it is merged. "Passed on its own branch" doesn't count.
2. A picture run picked another project's simulated phone by its name and erased it (24 Dec) -> phones are chosen only by ours.sh, which refuses anything holding an app not ours and the five known foreign ids.
3. The mini was overloaded by another project's 3 booted simulators; the full check timed out -> the mini is Tenzy-release only until 1.2.71 is out; every run prints its BUSY readings, and a failure under load is re-run alone before it's called a fault.
4. Tests that fail alone are real -> fix the same day, add a line here; never just re-run.
5. A background job can't open the login keychain (errSecInternalComponent), even with codesign allowed -> device signing uses a throwaway keychain made by the job, never Manan's.
6. The first phone log printed the signing identity into public ci-logs -> public logs carry only whitelisted pass/fail lines; signing/identity/profile lines are filtered out.
7. Autoruns booked 2 repeating alerts each; with medicines that went past iPhone's 64 and the diary and bedtime alerts were dropped -> nothing is booked ahead for autoruns; medicines take only the room left; diary, bedtime and monthly review are booked again at every launch.
8. Six separate autorun alerts, taps opened the runner page -> one alert per sweep, only when results exist, tap opens the result or "Ready for you".
9. Vision's horizon angle sign was assumed the wrong way: a 5 degree lean came out at 10 -> any rotation fix is tested with a picture tilted both ways and measured from the pixels.
10. An H.264 "highest quality" export just copied the file and kept the hidden cut part -> a cut is a copy only when canCopy says the cut point is safe; every job is tested for the hidden part.
11. Translations merges: textual JSON conflicts -> resolve by keeping ours and adding the other side's new keys, then json-parse the file before committing.
12. Moving versions of a shared rule (SafetyGate) re-started runs many times -> take only versions the owner calls final; test against the owner's parity file, not hand labels.
13. Conflict markers or broken JSON can slip into a merge -> lessons-check.sh fails the run on either.
14. A shared rule's Swift copy asked on a Japanese line where Python and Kotlin didn't (`.useUnicodeWordBoundaries` puts a word edge between "whatsapp" and "で") -> a port of a shared rule is run on the simulator against the owner's whole parity file (SafetyGateTests), never only compiled.

## Android
1. Describe it crashed on the phone (ExceptionInInitializerError in SafetyGate), while all computer tests passed · Java's `(?U)` regex flag is refused by Android's pattern engine · shared rule code never uses `(?U)` on Android (stripped by `rx()` on Dalvik) · `SafetyGateOnDeviceTest` compares the phone against all 4826 reference lines.
2. Release build refused: "WAKE_LOCK not on the list" · WorkManager adds WAKE_LOCK, FOREGROUND_SERVICE and BOOT permissions to the merged manifest · background work uses Android's own JobScheduler; no library that adds permissions · the build's permission check (android.yml) fails any new permission.
3. Build failed: "Plugin com.google.devtools.ksp was not found" · a download from Google's servers failed on the CI machine · it's the network, not the code; rerun that job once, and if it fails twice, look at the dependency cache · noted in the run report, never counted as green.
4. Plain tests failed on new words · every new sentence a person reads needs all 8 languages · add translations in the same commit as the text · `everySentenceIsTranslated` and `nothingAPersonReadsIsLeftInEnglish`.
5. Notification tests saw "no notification" · Android drops posts that come too quickly one after another · tests wait 1.5 s between posts and look again for up to 5 s · in `NoticesOnDeviceTest`.
6. A hand merge of fix-a's SafetyGate doubled functions and didn't compile · copying parts of an outside file by hand · take an outside file whole, then add Tenzy's own glue with a script · compile is in the plain-test run.
7. Tests failed after a decided design change (the safety question) · the old tests still expected the old behaviour · when the owner or main changes the behaviour, change the test in the same commit and say which decision it follows · review the failure message before calling it a fault.
8. VideosRefused, Space and Killed red in the normal workflow · they need a permission taken away before Tenzy starts, which only the special set-up does · run them only with that set-up · listed in the release check.
9. A test read the alarm list in the instant after an update and saw it empty · Android clears and Tenzy sets alarms again a moment later · the update check watches for a minute and counts what's still to come · in `android-device.yml` upgrade job.
- iPhone 15. A `//` comment added in the middle of a one-line `let a = …, b = …` swallowed `b` and broke the full check's compile -> comments go on their own line above; a test-only edit is compiled in a short run before a full check is started.
- iPhone 16. Trim tried three ways a minute each on a file that gives nothing (3.4 min) -> once a file has stood still, a tool doesn't try it again another way; the page names the file.
- iPhone 17. The name finder sometimes takes the greeting with the name ("Hi Ana"), so Text Studio called "Hi" a lost fact -> names are compared without greeting words.
- iPhone 18. The Share sheet counted as dropped if it hadn't arrived within 60 ms, so on a busy phone a second one was put over the first and Close seemed dead -> a presentation is waited for up to a second before it's tried again.
- iPhone 19. A PATH wrapper named xcodegen that ran xcodegen.sh, which calls xcodegen, called itself until the Mac mini ran out of processes -> a wrapper never shares the name of what it calls; on the mini XcodeGen comes from ~/.local/xcodegen/bin.
- iPhone 20. THREE failed TestFlight attempts on 25 Dec because the release pipeline was changed on the release itself -> never change the release pipeline on the release; a new runner or signing path gets a full dry run first (build, sign, store check), and only a green dry run may upload. The three causes: (a) the Mac's own Ruby 2.6 can't build fastlane's native gems; (b) a PATH wrapper named xcodegen called itself; (c) Xcode's automatic signing archives with a development certificate, which the mini doesn't have (manual signing with the shared distribution certificate and API-made App Store profiles works). .github/tools/mini-preflight.sh checks all of this before any release job on the mini.
- iPhone 21. A workflow step's shell is `bash -e`: `cmd; A=$?` never reaches `A=$?` when cmd fails -> steps that report their own failures start with `set +e`.
- iPhone 22. Home's one-screen fit shrank every font and icon when words in the say-it box (typed, pasted or dictated) brought up "Tools that do this" -> while the box holds words Home keeps its size and scrolls (FitSteps keepSize); a UI test fills the box and compares sizes.
- iPhone 23. A file was judged by its name only when the name was vague, so an MP4 called .webm opened as WebM -> a known media or paper name the bytes contradict gets the real ending (FileSniff.contradicts); the raw first bytes are no longer shown on a person's page.
- iPhone 24. The launch screen kept the old blue "t" logo after the new icon came in (the logo lives in its own LaunchLogo image set) -> launch logo and background are made from the app icon; lessons-check fails if the old artwork's hash is anywhere in ios/.
- iPhone 25. When iOS ended the background time, Tenzy marked iOS's own progress task failed, so the Lock Screen said "Task failed" while the job was still going -> it says "Paused. Open Tenzy to continue.", asks again on return ("Continuing"), and the bar creeps between long steps so iOS doesn't end it for standing still.
