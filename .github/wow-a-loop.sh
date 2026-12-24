#!/bin/bash
# wow-a-loop.sh (in ios/): build, run the listed tests, publish, then wait up to 10 minutes for the next fix on this branch and go again.
# A Mac took up to an hour to get on 24 Dec; the job keeps the one it has while there is work, and gives it back when there isn't.
END=$(( $(date +%s) + ${1:-150} * 60 )); IDLE=600; ok=1
KEEP="error: |Test Case .*(started|passed|failed|skipped)|Executed .* test|TEST EXECUTE|DIAG\||AUDIT\||PROOF\||Restarting after|Fatal|crash"
# A publish that hangs may not stop the work: 4 minutes, then it's let go.
pub(){ perl -e 'alarm 240; exec @ARGV' bash -c 'cd .. && bash .github/publish-log.sh "$0" "$PWD/ios/$1"' "$1" "$2" > pub.txt 2>&1 < /dev/null || { echo "PUBLISH failed"; tail -3 pub.txt; }; }
while :; do
  sha=$(git rev-parse HEAD); echo "LOOP $(date -u +%T) $(git log -1 --format='%h %s')"
  # Never a simulator beside the build: its first start swamped the Mac and neither got anywhere (24 Dec).
  xcrun simctl shutdown all 2>/dev/null; b0=$(date +%s)
  bash ../.github/tools/xcodegen.sh generate > gen.txt 2>&1 || tail -5 gen.txt
  xcodebuild build-for-testing -project HandyTools.xcodeproj -scheme HandyTools -destination 'generic/platform=iOS Simulator' -derivedDataPath DD \
    CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO ARCHS=arm64 COMPILER_INDEX_STORE_ENABLE=NO CLANG_ENABLE_CODE_COVERAGE=NO GCC_GENERATE_DEBUGGING_SYMBOLS=NO -enableCodeCoverage NO -skipPackagePluginValidation -skipMacroValidation -IDEBuildingContinueBuildingAfterErrors=YES > build.log 2>&1 < /dev/null &
  X=$!; b0=$(date +%s); k=0
  while kill -0 $X 2>/dev/null; do
    sleep 10; k=$((k + 1)); [ $(date +%s) -gt $((b0 + 2700)) ] && { echo "error: build killed after 45 min" >> build.log; kill -9 $X; break; }
    [ $((k % 18)) = 0 ] && { { echo "BUILDING $(( $(date +%s) - b0 )) s $sha, load $(sysctl -n vm.loadavg), $(df -g . | tail -1 | awk '{print $4}') GB free"; tail -2 build.log | cut -c1-200; } > beat.txt; pub ios-wow-a-build beat.txt; }
  done
  python3 ../.github/tools/compile-errors.py build.log > errors.txt
  if grep -q "TEST BUILD SUCCEEDED" build.log; then ok=0; echo "BUILD OK $sha" >> errors.txt; else ok=1; echo "BUILD FAILED $sha" >> errors.txt; fi
  cat errors.txt; pub ios-wow-a-build errors.txt
  if [ $ok = 0 ]; then
    xcrun simctl boot "$SIM_UDID" 2>/dev/null; perl -e 'alarm 600; exec @ARGV' xcrun simctl bootstatus "$SIM_UDID" -b > boot.txt 2>&1
    for p in camera microphone photos location contacts speech-recognition; do xcrun simctl privacy "$SIM_UDID" grant $p com.tenzy.toolkit 2>/dev/null; done
    bash ../.github/tools/settle.sh 240 > settle.txt 2>&1; { echo "BUILD OK $sha"; echo "SIMULATOR ready $(( $(date +%s) - b0 )) s after the start, load $(sysctl -n vm.loadavg)"; tail -2 settle.txt; } > beat.txt; pub ios-wow-a-build beat.txt
    grep -v '^\s*#' ../.github/wow-a/tests.txt | grep -v '^\s*$' > lines.txt; mkdir -p shots out; rm -rf shots/* out/*
    n=0; while read -r line <&4; do
      left=$(( END - $(date +%s) )); [ $left -gt 300 ] || { echo "no time left for: $line" | tee -a out/all.log; break; }
      n=$((n + 1)); echo "== line $n: $line ($sha) $(date -u +%T)" | tee -a out/all.log; rm -rf t.xcresult; : > now.log
      TEST_RUNNER_SHOTS_DIR="$PWD/shots" TEST_RUNNER_LOOKS_DIR="$PWD/shots" xcodebuild test-without-building -resultBundlePath t.xcresult -xctestrun "$(ls DD/Build/Products/*.xctestrun | head -1)" -destination "id=$SIM_UDID" \
        $(for t in $line; do echo "-only-testing:$t"; done) -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 180 -maximum-test-execution-time-allowance 600 < /dev/null > now.log 2>&1 &
      X=$!; began=$(date +%s); k=0; sampled=
      while kill -0 $X 2>/dev/null; do
        sleep 10; k=$((k + 1)); [ $(date +%s) -gt $(( began + ${LINE:-1500} )) ] && { echo "KILLED after ${LINE:-1500} s" >> out/all.log; kill -9 $X; pkill -9 -x HandyTools; break; }
        T=$(grep -aoE "Test Case .*started" now.log | tail -1); S=$(wc -c < now.log)
        if [ "$T" != "$was" ]; then was="$T"; since=$(date +%s); fi
        if [ -n "$T" ] && [ "$sampled" != "$T" ] && [ $(( $(date +%s) - since )) -gt 100 ] && ! grep -aqF "${T% started} passed" now.log; then sampled="$T"; echo "STUCK $T" > out/stuck-$n.txt; sample HandyTools 2 2>/dev/null | head -400 >> out/stuck-$n.txt; fi
        [ $((k % 12)) = 0 ] && { grep -aE "$KEEP" now.log | cut -c1-900 > out/live.log; pub ios-wow-a out; }
      done
      grep -aE "$KEEP" now.log | cut -c1-900 >> out/all.log; [ -s now.log ] && ! grep -aq "Test Case" now.log && tail -30 now.log >> out/all.log
      rm -rf t.xcresult DD/Logs/Test; rm -f out/live.log; cp shots/* out/ 2>/dev/null; pub ios-wow-a out
    done 4< lines.txt
    echo "LINES DONE $n $sha $(date -u +%T)" >> out/all.log; pub ios-wow-a out
  fi
  t=$(( $(date +%s) + IDLE )); new=
  while [ $(date +%s) -lt $t ] && [ $(date +%s) -lt $END ]; do
    git fetch -q --depth 1 origin tenzy-wow-a 2>/dev/null; new=$(git rev-parse FETCH_HEAD 2>/dev/null)
    [ -n "$new" ] && [ "$new" != "$sha" ] && break; new=; sleep 15
  done
  [ -n "$new" ] || { echo "LOOP nothing new, the Mac goes back"; exit $ok; }
  git checkout -q -f "$new" || exit 1
  [ -f ../.github/wow-a/stop ] && { echo "LOOP told to stop"; exit $ok; }
  exec bash ../.github/wow-a-loop.sh $(( (END - $(date +%s)) / 60 ))
done
