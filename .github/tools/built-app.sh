#!/bin/bash
# What Apple's own look at a build would find: CallKit linked or named anywhere, background modes, permission texts. The app, its extensions and every framework in it.
set -u
ROOT="${1:?folder with the built app}"; HERE="$(cd "$(dirname "$0")" && pwd)"; BAD=0
APP="$(find "$ROOT" -name HandyTools.app -type d | head -1)"; [ -n "$APP" ] || { echo "BUILT no app in $ROOT"; exit 1; }
N=0
while IFS= read -r f; do
  file -b "$f" | grep -q "Mach-O" || continue
  case "$f" in *XCTest*|*xctest*|*XCUI*|*Testing.framework*|*lib_TestingInterop*) continue;; esac
  N=$((N+1)); L=$(otool -L "$f" 2>/dev/null | grep -c CallKit); C=$(otool -l "$f" 2>/dev/null | grep -c CallKit); S=$( (nm -a "$f" 2>/dev/null; strings -a - "$f" 2>/dev/null) | grep -cE "CallKit|CXCall|CXProvider")
  echo "BUILT ${f#"$APP"/}: CallKit linked $L, in load commands $C, in symbols and strings $S"
  [ "$L$C$S" = 000 ] || BAD=1
done < <(find "$APP" -type f)
echo "BUILT $N program files looked at"; [ "$N" -ge 3 ] || BAD=1
for p in "$APP/Info.plist" "$APP"/PlugIns/*.appex/Info.plist; do
  [ -f "$p" ] || continue
  echo "BUILT ${p#"$APP"/}: background modes $(plutil -extract UIBackgroundModes json -o - "$p" 2>/dev/null || echo none); permissions $(plutil -convert json -o - "$p" | python3 -c 'import json,sys; print(" ".join(sorted(k for k in json.load(sys.stdin) if "UsageDescription" in k)) or "none")')"
done
python3 "$HERE/no-tracking.py" "$ROOT" | sed 's/^/BUILT /'; [ "${PIPESTATUS[0]}" = 0 ] || BAD=1
exit $BAD
