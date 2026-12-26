#!/bin/bash
# serial-retry.sh LOG DESTINATION — after a parallel xcodebuild run: exit 0 if it succeeded. Otherwise re-run only the
# failed tests one at a time on one simulator (no clones). A test that fails alone is real (lessons iPhone 4): exit 1.
# A test that fails only under parallel clones is logged as PARALLEL| for a fix, not hidden.
LOG=$1; DEST=$2
grep -q "TEST EXECUTE SUCCEEDED" "$LOG" && exit 0
FAILED=$(grep -aoiE "Test case '-\[[A-Za-z0-9_]+\.[A-Za-z0-9_]+ [A-Za-z0-9_]+\]' failed" "$LOG" | sed -E "s/.*-\[([^.]+)\.([^ ]+) ([^]]+)\].*/\1\/\2\/\3/" | sort -u)
[ -z "$FAILED" ] && { echo "RETRY| nothing named failed (launch/crash): not retried"; exit 1; }
[ "$(echo "$FAILED" | wc -l)" -gt 25 ] && { echo "RETRY| $(echo "$FAILED" | wc -l) failures: too many to be parallel noise"; exit 1; }
XT=$(ls -t DD/Build/Products/*.xctestrun | head -1); bad=0
for t in $FAILED; do
  if xcodebuild test-without-building -derivedDataPath DD -xctestrun "$XT" -destination "$DEST" -parallel-testing-enabled NO -only-testing:"$t" > retry.log 2>&1 && grep -q "TEST EXECUTE SUCCEEDED" retry.log; then
    echo "PARALLEL| $t passes alone, fails beside clones (shared state) — fix it"; echo "::warning::$t fails only under parallel testing"
  else echo "RETRY| $t fails alone too: real"; echo "::error::$t fails alone too"; bad=1; fi
done
exit $bad
