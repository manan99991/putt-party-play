---
name: tenzy-lessons
description: Tenzy failures (iPhone and Android), their causes and the rule that stops each one coming back. Read before every release run; .github/tools/lessons-check.sh runs the iPhone checks before every iOS build.
---
# Tenzy lessons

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
- iPhone 17. A type a saved tool carries (ChainOwnRun) was first put in a new file, but the Share extension compiles ChainRunner.swift from its own list in project.yml -> anything a Chain holds lives in ChainRunner.swift or is added to the extension's list in the same commit.
- iPhone 18. A tool that runs on its own and saves into Photos would find its own result as "new" on the next run -> the new Photos item's id (placeholderForCreatedAsset) is marked handled together with its source; CustomRunsTests checks it.
- iPhone 19. Reminders for a tool and its own run would both fire -> a tool that runs on its own books no "Time to run this tool" reminder (ToolSchedules.plan skips it) and speaks only in the day's one sweep alert.
- Android, 25 Dec · a video with noise inside its pictures only got the page's general "couldn't" line (1.0.27's open item) · the quick look (first sample, last sample) can't see it · after any video job makes nothing, DamagedFile.afterFail decodes the pictures through (breaksAt) and says it's damaged; VideoRescue.saveWhatCan saves the part before the damage with a note · DamagedVideoOnDeviceTest no longer lets noisy.mp4 pass silently.
- Android, 25 Dec · a nested `Outcome` in CustomRuns hid the builder's Outcome, and a private composable named `Row` hid Compose's Row · never give a nested type or a composable the name of one the file already uses · name it for what it is (Made, ResultRow).
- Android, 25 Dec · ButtonsInRowsTest: two buttons side by side without weight · every button in a Row gets Modifier.weight(1f) · run the plain tests before a device run.
- iPhone 20. GitHub Macs: xcodebuild saw only placeholder destinations while simctl listed iPhones (old CoreSimulatorService) -> on github-hosted runners ios-check always restarts the service before booting.
