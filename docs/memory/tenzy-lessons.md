---
name: tenzy-lessons
description: Tenzy failures, their causes, and the rule that stops each one coming back. Read before every release run; run the checks listed.
---
# Tenzy lessons (Android side, started 25 Dec 2026)

Each line: what failed · why · the rule now · the check that enforces it.

1. Describe it crashed on the phone (ExceptionInInitializerError in SafetyGate), while all computer tests passed · Java's `(?U)` regex flag is refused by Android's pattern engine · shared rule code never uses `(?U)` on Android (stripped by `rx()` on Dalvik) · `SafetyGateOnDeviceTest` compares the phone against all 4826 reference lines.
2. Release build refused: "WAKE_LOCK not on the list" · WorkManager adds WAKE_LOCK, FOREGROUND_SERVICE and BOOT permissions to the merged manifest · background work uses Android's own JobScheduler; no library that adds permissions · the build's permission check (android.yml) fails any new permission.
3. Build failed: "Plugin com.google.devtools.ksp was not found" · a download from Google's servers failed on the CI machine · it's the network, not the code; rerun that job once, and if it fails twice, look at the dependency cache · noted in the run report, never counted as green.
4. Plain tests failed on new words · every new sentence a person reads needs all 8 languages · add translations in the same commit as the text · `everySentenceIsTranslated` and `nothingAPersonReadsIsLeftInEnglish`.
5. Notification tests saw "no notification" · Android drops posts that come too quickly one after another · tests wait 1.5 s between posts and look again for up to 5 s · in `NoticesOnDeviceTest`.
6. A hand merge of fix-a's SafetyGate doubled functions and didn't compile · copying parts of an outside file by hand · take an outside file whole, then add Tenzy's own glue with a script · compile is in the plain-test run.
7. Tests failed after a decided design change (the safety question) · the old tests still expected the old behaviour · when the owner or main changes the behaviour, change the test in the same commit and say which decision it follows · review the failure message before calling it a fault.
8. VideosRefused, Space and Killed red in the normal workflow · they need a permission taken away before Tenzy starts, which only the special set-up does · run them only with that set-up · listed in the release check.
9. A test read the alarm list in the instant after an update and saw it empty · Android clears and Tenzy sets alarms again a moment later · the update check watches for a minute and counts what's still to come · in `android-device.yml` upgrade job.
