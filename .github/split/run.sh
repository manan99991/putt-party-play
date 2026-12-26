#!/bin/bash
# run.sh group minutes: the group's runs one after another, inside its own clock. The step's limit is longer than the clock, so there is always a report,
# and "ran out of time" is never mistaken for "a test failed": report.py says which is which.
G=$1; END=$(( $(date +%s) + $2 * 60 )); LOG="split-$G.log"; : > "$LOG"
# SPLIT_LIST: a list of its own instead of the plan, one name a line and one run each.
if [ -n "$SPLIT_LIST" ]; then grep -v '^\s*#' "$SPLIT_LIST" | grep -v '^\s*$' > "runs-$G.txt"; else python3 ../.github/split/plan.py "$G" > "runs-$G.txt"; fi; n=0; all=$(wc -l < "runs-$G.txt" | tr -d ' ')
while read -r names <&3; do
  n=$((n + 1)); left=$(( END - $(date +%s) ))
  if [ $left -lt 120 ]; then echo "SPLIT not started, no time left: $names" | tee -a "$LOG"; continue; fi
  echo "SPLIT $(date -u +%T) run $n of $all, $((left / 60)) min left, load $(sysctl -n vm.loadavg)" | tee -a "$LOG"
  rm -rf split.xcresult
  # The alarm ends this run's own xcodebuild when the clock is up; what had finished is in the log already.
  perl -e 'alarm shift; exec @ARGV' "$left" bash ../.github/tools/roomy.sh xcodebuild test-without-building -derivedDataPath DD -resultBundlePath split.xcresult -xctestrun "$(ls DD/Build/Products/*.xctestrun | head -1)" -destination "id=$SIM_UDID" \
    $(for t in $names; do echo "-only-testing:$t"; done) -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 1200 -maximum-test-execution-time-allowance 2400 < /dev/null 2>&1 \
    | grep --line-buffered -aE "error: |Test Case .*(started|passed|failed|skipped)|Test Suite '.*Tests' (passed|failed)|Executed .* test|TEST EXECUTE|PROOF\||FREEZE\||DIAG\||AUDIT\||Restarting after|ROOM" | cut -c1-900 | tee -a "$LOG" | grep --line-buffered -aE "error: |failed|SPLIT|FREEZE|AUDIT|ROOM|DIAG. ?(join|locked|alerts|shots|files|sound|send from|My tools|Library|Builder)|BREAK\||AUDIT\| meeting"
  rm -rf split.xcresult DD/Logs/Test
done 3< "runs-$G.txt"
python3 ../.github/split/report.py "$G" "$LOG" "runs-$G.txt"
