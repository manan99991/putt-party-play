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

- Android, 25 Dec · a compile error went into a test run (`rx()` given RegexOption) · a helper that wraps a library call must take the same arguments the call sites use · read the call sites with grep before writing the wrapper; the plain-test run compiles everything first.
- Android, 25 Dec · the KSP plugin download failed a second time (update check, 1.0.2) · Google's plugin server drops a download now and then on CI machines · every workflow fetches plugins first with up to three tries (`gradle help` in android.yml, `tries` in the update check) · in both workflows.
- Android, 25 Dec · two test dispatches got the same run id, one group went unrecorded · dispatching and then asking "latest run" races when two start within seconds · after starting a full set, check the id list for doubles and start the missing one again · `uniq -d` on the list.
- Android, 25 Dec · SpaceOnDeviceTest's reminder tap failed after the notification rework · the big-videos reminder now opens straight on the search result (owner rule: a tap lands on the result), but the old test still looked for the start page's "Find big videos" · when a notification's target changes, search every test for that notification's text and target words and update them in the same commit · `grep -rn "<notification text>" androidTest` before pushing a target change.
- Android, 25 Dec · HealthOnDeviceTest: a diary alarm survived "a build without the health tools" · the diary and bedtime alarms got a twin (rings on a still phone) with a new request code, but the code that cancels them when health tools are removed only knew the old codes · whenever an alarm gets a new request code or a twin, add it to OldMedicines.fixedAlarms in the same commit · HealthOnDeviceTest.someoneWhoWasToldTheyStoppedGetsThemBack.
- Android, 25 Dec · CleanerKeepsOneOnDeviceTest timed out on "Scan photos" · the new "come back where you were after Android ends the app" note was also kept when the person simply closed the page, so the next opening jumped past the start · a resume note is removed when the page is left on purpose (onDispose, not on turning the phone); only Android ending the app keeps it · any page that restores its state must clear it on a normal close.
- Android, 25 Dec (wow port) · twice the test, not the app, was wrong: Animate expected 4 s though the last photo has no change after it, and the Redact test file left the hidden line unboxed on page 2 · work out a test's expected output from the engine's own maths, and build each test file to match exactly what is boxed or chosen · review a new test's expected numbers against the engine before the first run.
- Android, 25 Dec · three groups "failed" with no test output (Keepsake and LastPicture at api 34, NoHealth) · my full-set script passed "-f api=34" inside the classes value, so no class was found · dispatch each extra input as its own `-f` (never quoted into classes) and treat "no test output" as a dispatch fault to check first · the full-set script splits the line into separate inputs.
- Android, 25 Dec · DamagedVideoOnDeviceTest: a video with noise inside its pictures gives "nothing made, nothing said" for Trim and To MP4 · that damage passes every quick check, so only the page's general "couldn't" line appears · open for 1.0.27: a decode-through check before saying "couldn't", so the person hears it's damaged · the test logs it as KNOWN and still fails on any other silent failure.
