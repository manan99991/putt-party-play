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
# 26: the Vault's bare "Couldn't open this item." sheet never comes back; its viewer loads what it shows itself
if grep -rn "Couldn't open this item" ios/HandyTools --include=*.swift | grep -q .; then say "the bare Vault fallback line is back"; bad=1; fi
grep -q "struct VaultViewer" ios/HandyTools/Tools/VaultView.swift || { say "VaultViewer is gone from VaultView.swift"; bad=1; }
[ $bad -eq 0 ] && say "all lessons hold" || exit 1
