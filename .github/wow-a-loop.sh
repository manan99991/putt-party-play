#!/bin/bash
# wow-a-loop.sh (in ios/): build, run the listed tests, publish, then wait up to 10 minutes for the next fix on this branch and go again.
# A Mac took up to an hour to get on 24 Dec; the job keeps the one it has while there is work, and gives it back when there isn't.
END=$(( $(date +%s) + ${2:-120} * 60 )); IDLE=600; ok=1
KEEP="error: |Test Case .*(started|passed|failed|skipped)|Executed .* test|TEST EXECUTE|DIAG\||AUDIT\||PROOF\||Restarting after|Fatal|crash"
# A publish that hangs may not stop the work: 4 minutes, then it's let go.
pub(){ perl -e 'alarm 60; exec @ARGV' bash ../.github/wow-a-pub.sh "$1" "$2" > pub.txt 2>&1 < /dev/null || { echo "PUBLISH failed $1"; tail -3 pub.txt; }; }
build(){ sha=$(git rev-parse HEAD); rm -f stopped.txt
  bash ../.github/tools/xcodegen.sh generate > gen.txt 2>&1 || tail -5 gen.txt
  xcodebuild build-for-testing -project HandyTools.xcodeproj -scheme HandyTools -destination 'generic/platform=iOS Simulator' -derivedDataPath DD \
    CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO ARCHS=arm64 COMPILER_INDEX_STORE_ENABLE=NO CLANG_ENABLE_CODE_COVERAGE=NO GCC_GENERATE_DEBUGGING_SYMBOLS=NO -enableCodeCoverage NO -skipPackagePluginValidation -skipMacroValidation -IDEBuildingContinueBuildingAfterErrors=YES > build.log 2>&1 < /dev/null
  python3 ../.github/tools/compile-errors.py build.log > errors.txt
  if grep -q "TEST BUILD SUCCEEDED" build.log; then ok=0; echo "BUILD OK $sha" >> errors.txt; else ok=1; echo "BUILD FAILED $sha" >> errors.txt; fi
  cat errors.txt; pub ios-wow-a-build errors.txt; echo $ok > ok.txt; }
boot(){ T(){ perl -e "alarm $1; exec @ARGV" "${@:2}"; }   # every simulator command has a time limit: one hung for good on 25 Dec
  echo "BOOT $(date -u +%T)"; T 120 xcrun simctl shutdown "$SIM_UDID" 2>/dev/null; T 180 xcrun simctl erase "$SIM_UDID"; T 120 xcrun simctl boot "$SIM_UDID"; T 600 xcrun simctl bootstatus "$SIM_UDID" -b | tail -2; echo "BOOTED $(date -u +%T)"
  for p in camera microphone photos location contacts speech-recognition; do T 60 xcrun simctl privacy "$SIM_UDID" grant $p com.tenzy.toolkit 2>/dev/null; done
  bash ../.github/tools/settle.sh 180; }
tests(){ sha=$(git rev-parse HEAD)
    grep -v '^\s*#' ../.github/wow-a/tests.txt | grep -v '^\s*$' > lines.txt; mkdir -p shots out; rm -rf shots/* out/*
    n=0; while read -r line <&4; do
      left=$(( END - $(date +%s) )); [ $left -gt 300 ] || { echo "no time left for: $line" | tee -a out/all.log; break; }
      n=$((n + 1)); for try in 1 2; do
      echo "== line $n: $line ($sha) $(date -u +%T)$( [ $try = 2 ] && echo ' again, after a fresh simulator')" | tee -a out/all.log; rm -rf t.xcresult; : > now.log
      TEST_RUNNER_SHOTS_DIR="$PWD/shots" TEST_RUNNER_LOOKS_DIR="$PWD/shots" xcodebuild test-without-building -resultBundlePath t.xcresult -xctestrun "$(ls DD/Build/Products/*.xctestrun | head -1)" -destination "id=$SIM_UDID" -destination-timeout 120 \
        $(for t in $line; do echo "-only-testing:$t"; done) -parallel-testing-enabled NO -test-timeouts-enabled YES -default-test-execution-time-allowance 180 -maximum-test-execution-time-allowance 600 < /dev/null > now.log 2>&1 &
      X=$!; began=$(date +%s); k=0; sampled=
      ( sleep ${LINE:-720}; kill -0 $X 2>/dev/null && { echo "KILLED after ${LINE:-720} s" >> out/all.log; kill -9 $X; pkill -9 -x HandyTools; } ) & WD=$!
      while kill -0 $X 2>/dev/null; do
        sleep 10; k=$((k + 1)); [ $(date +%s) -gt $(( began + ${LINE:-720} )) ] && { echo "KILLED after ${LINE:-720} s" >> out/all.log; kill -9 $X; pkill -9 -x HandyTools; break; }
        T=$(grep -aoE "Test Case .*started" now.log | tail -1); S=$(wc -c < now.log)
        # Never reached the simulator: no test began in 5 minutes.
        [ -z "$T" ] && [ $(date +%s) -gt $((began + 300)) ] && { echo "NO START after 300 s" >> out/all.log; kill -9 $X; kill $WD 2>/dev/null; nostart=1; break; }
        if [ "$T" != "$was" ]; then was="$T"; since=$(date +%s); fi
        if [ -n "$T" ] && [ "$sampled" != "$T" ] && [ $(( $(date +%s) - since )) -gt 100 ] && ! grep -aqF "${T% started} passed" now.log; then sampled="$T"; echo "STUCK $T" > out/stuck-$n.txt; perl -e 'alarm 25; exec @ARGV' sample HandyTools 2 -file smp.txt > /dev/null 2>&1; pkill -9 -x sample; grep -aE 'HandyTools|Thread_|NaturalLanguage|wait' smp.txt 2>/dev/null | cut -c1-260 | head -260 >> out/stuck-$n.txt; fi
        [ $((k % 12)) = 0 ] && { grep -aE "$KEEP" now.log | cut -c1-900 > out/live.log; pub ios-wow-a out; }
      done
      kill $WD 2>/dev/null; grep -aE "$KEEP" now.log | cut -c1-900 >> out/all.log; [ -s now.log ] && ! grep -aq "Test Case" now.log && tail -30 now.log >> out/all.log
      rm -rf t.xcresult DD/Logs/Test; rm -f out/live.log; cp shots/* out/ 2>/dev/null; pub ios-wow-a out
      if [ "$nostart" = 1 ] && [ $try = 1 ]; then nostart=; boot >> out/all.log 2>&1; continue; fi; nostart=; break
      done
    done 4< lines.txt
    echo "LINES DONE $n $sha $(date -u +%T)" >> out/all.log; pub ios-wow-a out
}
case $1 in build) build; exit 0;; boot) [ "$(cat ok.txt)" = 0 ] && boot; exit 0;; esac
# The first round is built and booted by the steps before; later rounds build with the simulator off.
sha=$(git rev-parse HEAD); ok=$(cat ok.txt); round=${3:-1}
[ $round = 1 ] || { xcrun simctl shutdown all 2>/dev/null; build; [ $ok = 0 ] && boot; }
[ $ok = 0 ] && tests
t=$(( $(date +%s) + IDLE )); new=
while [ $(date +%s) -lt $t ] && [ $(date +%s) -lt $END ]; do
  git fetch -q --depth 1 origin tenzy-wow-a 2>/dev/null; new=$(git rev-parse FETCH_HEAD 2>/dev/null)
  [ -n "$new" ] && [ "$new" != "$sha" ] && break; new=; sleep 15
done
[ -n "$new" ] || { echo "LOOP nothing new, the Mac goes back"; exit $ok; }
git checkout -q -f "$new" || exit 1
[ -f ../.github/wow-a/stop ] && { echo "LOOP told to stop"; exit $ok; }
exec bash ../.github/wow-a-loop.sh loop $(( (END - $(date +%s)) / 60 )) $((round + 1))
