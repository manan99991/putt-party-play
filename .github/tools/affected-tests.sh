#!/bin/bash
# affected-tests.sh BASE_REF -> prints xcodebuild -only-testing flags for the unit/UI test classes a change touches,
# plus a fixed smoke set. Prints "FULL" instead when the change can't be mapped safely (project files, shared
# helpers, test support, or more than 40 source files), so the caller runs everything.
# Run from the repo root. Mapping: a changed ios/**/Foo.swift picks every test file named Foo*Tests.swift and every
# test file that mentions the type Foo; a changed test file picks itself.
set -u
BASE=${1:-origin/tenzy-upgrades-21dec}
git fetch -q --depth=200 origin "${BASE#origin/}" 2>/dev/null || true
MB=$(git merge-base HEAD "$BASE" 2>/dev/null) || { echo FULL; exit 0; }
CHANGED=$(git diff --name-only "$MB" HEAD -- ios/ | grep '\.swift$\|project.yml\|\.xcstrings$\|\.json$' || true)
[ -z "$CHANGED" ] && { echo FULL; exit 0; }
echo "$CHANGED" | grep -qE 'project\.yml|/TestSupport|Helpers?\.swift|XCTestCase' && { echo FULL; exit 0; }
[ "$(echo "$CHANGED" | wc -l)" -gt 40 ] && { echo FULL; exit 0; }
declare -A PICK=()
for f in $CHANGED; do
  [ -f "$f" ] || continue
  b=$(basename "$f" .swift)
  case "$f" in
    ios/HandyToolsTests/*)   PICK["HandyToolsTests/$b"]=1; continue ;;
    ios/HandyToolsUITests/*) PICK["HandyToolsUITests/$b"]=1; continue ;;
  esac
  case "$f" in *.swift) ;; *) continue ;; esac
  for t in ios/HandyToolsTests/${b}*Tests.swift ios/HandyToolsUITests/${b}*Tests.swift; do
    [ -f "$t" ] && PICK["$(basename "$(dirname "$t")")/$(basename "$t" .swift)"]=1
  done
  for t in $(grep -lw -- "$b" ios/HandyToolsTests/*.swift ios/HandyToolsUITests/*.swift 2>/dev/null); do
    case "$t" in *Tests.swift) PICK["$(basename "$(dirname "$t")")/$(basename "$t" .swift)"]=1 ;; esac
  done
done
# Smoke set: always run, whatever changed.
for s in HandyToolsUITests/ToolSmokeTests HandyToolsUITests/FreezeGateTests HandyToolsTests/NoTrackingTests; do PICK[$s]=1; done
for k in "${!PICK[@]}"; do echo "-only-testing:$k"; done | sort
