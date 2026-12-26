#!/bin/bash
# lessons-check.sh: the checks from docs/memory/tenzy-lessons.md that can run before a build. Fails the run on any.
cd "$(git rev-parse --show-toplevel)" || exit 1
bad=0
say() { echo "LESSON| $*"; }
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
# iPhone 32: every FoundationModels call goes through ModelLine (AIEngine.run/ask/generate) — a session asked while still answering stops the app
while IFS= read -r hit; do f=${hit%%:*}; case "$f" in */AIEngine.swift) continue;; esac
  n=${hit#*:}; n=${n%%:*}; prev=$(sed -n "$((n-1))p" "$f")
  echo "$hit$prev" | grep -qE 'AIEngine\.(ask|run|generate)|model-line' || { say "a model call outside ModelLine: ${hit:0:140}"; bad=1; }
done < <(grep -rnE '\.respond\((to|generating)|\.streamResponse\(' ios/HandyTools ios/Shared --include=*.swift 2>/dev/null)
grep -rnE 'LanguageModelSession\(' ios/ShareExtension ios/StickyWidget ios/OutsideShared --include=*.swift 2>/dev/null | grep -q . && { say "a model session outside the app (no ModelLine there)"; bad=1; }
# iPhone 33: no new crash points (try!, fatalError, as!, force unwraps) — counts may only fall; baseline in .github/tools/crash-points.txt
if [ -f .github/tools/crash-points.txt ]; then
  D="ios/HandyTools ios/Shared ios/ShareExtension ios/StickyWidget ios/OutsideShared"
  count() { grep -rnE "$1" $D --include=*.swift 2>/dev/null | grep -vE '^[^:]+:[0-9]+:\s*//' | wc -l | tr -d ' '; }
  while IFS=$'\t' read -r name rx max; do [ -z "$name" ] && continue; c=$(count "$rx"); [ "$c" -gt "$max" ] && { say "$name went up: $c (was $max) — handle the error instead"; bad=1; }; done < .github/tools/crash-points.txt
fi
# Both 30: Android's !! (a crash when the value is missing) may only fall; read from git so a sparse checkout counts too
A=$(git grep -h '!!' HEAD -- 'android/app/src/main/*.kt' 2>/dev/null | wc -l | tr -d ' ')
[ "$A" -gt 78 ] && { say "Android !! went up: $A (was 69) — handle the missing value instead"; bad=1; }
# iPhone 34: settings saves never abort (ArraySlice/Set/Substring are made plain by SafeDefaults; setValue/setObject bypass it)
grep -q 'func set<T>(_ value: ArraySlice<T>' ios/Shared/SafeDefaults.swift 2>/dev/null || { say "SafeDefaults overloads are gone"; bad=1; }
if grep -rnE '(defaults|UserDefaults\.standard|AppGroup\.defaults)\.(setValue|setObject)\(' ios/HandyTools ios/Shared ios/ShareExtension ios/StickyWidget ios/OutsideShared --include=*.swift 2>/dev/null | grep -q .; then say "UserDefaults setValue/setObject skips SafeDefaults: use set or setSafe"; bad=1; fi
if grep -rnE '\.set\([^)]*as (Any|AnyObject)[^)]*forKey' ios/HandyTools ios/Shared ios/ShareExtension ios/StickyWidget ios/OutsideShared --include=*.swift 2>/dev/null | grep -v SafeDefaults.swift | grep -q .; then say "a save cast to Any skips SafeDefaults: use setSafe"; bad=1; fi
# iPhone 35: Apple's file openers go through Guarded (checks the file first); a raw one is a crash path
if grep -rnE '\b(PDFDocument\((url|data):|AVAudioFile\(forReading:|AVAssetReader\(asset:)' ios/HandyTools ios/Shared ios/ShareExtension --include=*.swift 2>/dev/null | grep -v 'Shared/Guarded.swift' | grep -q .; then say "a raw PDFDocument/AVAudioFile/AVAssetReader opener: use Guarded.pdf / Guarded.audioFile / Guarded.reader"; bad=1; fi
# 26: the Vault's bare "Couldn't open this item." sheet never comes back; its viewer loads what it shows itself
if grep -rn "Couldn't open this item" ios/HandyTools --include=*.swift | grep -q .; then say "the bare Vault fallback line is back"; bad=1; fi
grep -q "struct VaultViewer" ios/HandyTools/Tools/VaultView.swift || { say "VaultViewer is gone from VaultView.swift"; bad=1; }
[ $bad -eq 0 ] && say "all lessons hold" || exit 1
