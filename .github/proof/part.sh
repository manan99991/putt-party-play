#!/bin/bash
# part.sh n of: runs every of-th line of tests.txt, starting at the n-th, and leaves the results in proof-n.txt
# What a part leaves (a result bundle, logs) goes once it has been read, and never into the home folder of the Mac's owner.
rm -rf "part-$1.xcresult"
ONLY=$(grep -v '^\s*#' ../.github/proof/tests.txt | grep -v '^\s*$' | awk -v n="$1" -v of="$2" '(NR-1)%of==n-1' | sed 's/^/-only-testing:/' | tr '\n' ' ')
[ -n "$ONLY" ] || { echo "nothing in part $1"; exit 0; }
xcodebuild test-without-building -derivedDataPath DD -resultBundlePath "part-$1.xcresult" -xctestrun "$(ls DD/Build/Products/*.xctestrun | head -1)" -destination "id=$SIM_UDID" $ONLY -parallel-testing-enabled NO \
  -test-timeouts-enabled YES -default-test-execution-time-allowance 240 -maximum-test-execution-time-allowance 480 2>&1 | tee "test-$1.log" \
  | grep --line-buffered -aE "error: |Test Case .*(started|passed|failed|skipped)|Executed .* test|TEST EXECUTE|PROOF\||FREEZE\||DIAG\||AUDIT\|" | cut -c1-900 | while IFS= read -r l; do echo "PROOF $(date -u +%T) $l"; done | tee "proof-$1.txt"
python3 ../.github/proof/note.py "proof-$1.txt" "part $1" || true
rm -rf "part-$1.xcresult" DD/Logs/Test
df -h /System/Volumes/Data 2>/dev/null | tail -1 | awk '{print "PROOF disk: " $4 " free"}'
grep -q "TEST EXECUTE SUCCEEDED" "test-$1.log"
