#!/bin/bash
# lessons-check.sh: the checks from docs/memory/tenzy-lessons.md that can run before a build. Fails the run on any.
cd "$(git rev-parse --show-toplevel)" || exit 1
bad=0
say() { echo "LESSON| $*"; }
# 0 (owner rule, 26 Dec): no saved thing is ever lost on an update
if grep -rnE 'JSONDecoder\(\)\.decode\(\[' ios/HandyTools ios/Shared ios/ShareExtension 2>/dev/null | grep -v 'ios/Shared/SafeList.swift' | grep -q .; then say "a saved list is read all-or-nothing (use SafeList.decode / decodeMap): $(grep -rnE 'JSONDecoder\(\)\.decode\(\[' ios/HandyTools ios/Shared | grep -v SafeList.swift | head -3 | cut -d: -f1,2 | tr '\n' ' ')"; bad=1; fi
if grep -nE 'keychainSet\("datakey"' ios/HandyTools/Engines/DayDiary.swift | grep -q .; then say "the diary key can be replaced again (keychainSet deletes first; use keychainAdd)"; bad=1; fi
grep -q 'func testThe169ShapesRead' ios/HandyToolsTests/DiaryUpgradeTests.swift 2>/dev/null || { say "the 1.2.69 diary upgrade test is gone"; bad=1; }
grep -q 'recoverOldDays' ios/HandyTools/App.swift || { say "the diary's launch recovery is no longer called"; bad=1; }
if grep -rn 'fallbackToDestructiveMigration' android/app/src/main/java 2>/dev/null | grep -q .; then say "Android: a database may wipe itself on an update (fallbackToDestructiveMigration)"; bad=1; fi
if grep -rn 'exportSchema = false' android/app/src/main/java 2>/dev/null | grep -q .; then say "Android: a database without its schema exported (no tested migration possible)"; bad=1; fi
if grep -rnE '\b(file|index|list)\(ctx\)\.writeText\(' android/app/src/main/java 2>/dev/null | grep -q .; then say "Android: a saved list written without a kept copy (use SafeStore.write)"; bad=1; fi
python3 .github/tools/store-shapes.py check || { say "a saved shape changed so an earlier release's data wouldn't read (store-shapes.py)"; bad=1; }
if grep -rn 'WhenPasscodeSet' ios/HandyTools ios/Shared 2>/dev/null | grep -q .; then say "a key that iOS deletes when the passcode is turned off"; bad=1; fi
grep -q 'DataGuard.onLaunch' ios/HandyTools/App.swift || { say "iOS: the update backup (DataGuard) is no longer run"; bad=1; }
grep -q 'DataGuard.onLaunch' android/app/src/main/java/com/handytools/app/HandyApp.kt || { say "Android: the update backup (DataGuard) is no longer run"; bad=1; }
if grep -rnE 'edit\(\)\.putString\("(pages|cards|items|sources|saved)"' android/app/src/main/java | grep -q .; then say "Android: a saved list in settings written without its old copy (SafeStore.putPrefs)"; bad=1; fi
[ -f android/app/schemas/com.handytools.app.data.AppDb/1.json ] || { say "Android: the released database schema (v1) is not committed"; bad=1; }
# 13: no conflict markers in the app or its tests
if grep -rlE '^(<<<<<<<|>>>>>>>) ' ios/HandyTools ios/HandyToolsTests ios/HandyToolsUITests ios/Shared ios/ShareExtension 2>/dev/null | head -5 | grep -q .; then say "conflict markers left in: $(grep -rlE '^(<<<<<<<|>>>>>>>) ' ios | head -5 | tr '\n' ' ')"; bad=1; fi
# 11: translations parse
python3 -c "import json;json.load(open('ios/HandyTools/translations.json'))" || { say "translations.json doesn't parse"; bad=1; }
# CallKit / background location never come back (Apple's two points on 1.2.69)
if grep -rnE '^\s*import CallKit|CXProvider|CXCallController' ios/HandyTools ios/Shared ios/ShareExtension ios/StickyWidget 2>/dev/null | grep -q .; then say "CallKit is back in the source"; bad=1; fi
if grep -nE 'UIBackgroundModes:.*location' ios/project.yml | grep -q .; then say "location is back in UIBackgroundModes"; bad=1; fi
if grep -rnE 'allowsBackgroundLocationUpdates\s*=\s*true' ios/HandyTools | grep -q .; then say "allowsBackgroundLocationUpdates = true is back"; bad=1; fi
# 7: autoruns book nothing ahead
if grep -nE 'UNCalendarNotificationTrigger' ios/HandyTools/Engines/SmartRunsLive.swift | grep -q .; then say "autoruns book alerts ahead again"; bad=1; fi
# 2: the five foreign simulated phones are refused
for u in 73472400 6CF32CC0 0198F645 226C8FDE 718660B5; do grep -q "$u" .github/tools/ours.sh || { say "ours.sh no longer refuses $u"; bad=1; }; done
# 24: the old blue "t" artwork never comes back (25 Dec: 1.2.71's launch screen still showed it)
if [ -f .github/tools/old-art.sha256 ]; then
  while IFS= read -r f; do h=$( (sha256sum "$f" 2>/dev/null || shasum -a 256 "$f") | cut -c1-64); grep -qx "$h" .github/tools/old-art.sha256 && { say "old Tenzy artwork in $f"; bad=1; }; done < <(find ios -name "*.png" -not -path "*/ToolArt/*" -not -name "bg_*" 2>/dev/null)
fi
[ $bad -eq 0 ] && say "all lessons hold" || exit 1
