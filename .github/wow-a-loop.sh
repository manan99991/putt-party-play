#!/bin/bash
# wow-a-loop.sh (in ios/): build, run the listed tests, publish, then wait up to 10 minutes for the next fix on this branch and go again.
# A Mac took up to an hour to get on 24 Dec; the job keeps the one it has while there is work, and gives it back when there isn't.
END=$(( $(date +%s) + ${1:-150} * 60 )); IDLE=600; ok=1
pub(){ (cd .. && bash .github/publish-log.sh "$1" "$PWD/ios/$2") > pub.txt 2>&1 || tail -3 pub.txt; }
while :; do
  sha=$(git rev-parse HEAD); echo "LOOP $(date -u +%T) $(git log -1 --format='%h %s')"
  bash ../.github/tools/xcodegen.sh generate > gen.txt 2>&1 || tail -5 gen.txt
  xcodebuild build-for-testing -project HandyTools.xcodeproj -scheme HandyTools -destination 'generic/platform=iOS Simulator' -derivedDataPath DD \
    CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO ARCHS=arm64 COMPILER_INDEX_STORE_ENABLE=NO CLANG_ENABLE_CODE_COVERAGE=NO GCC_GENERATE_DEBUGGING_SYMBOLS=NO -enableCodeCoverage NO -skipPackagePluginValidation -skipMacroValidation -IDEBuildingContinueBuildingAfterErrors=YES > build.log 2>&1 < /dev/null
  python3 ../.github/tools/compile-errors.py build.log > errors.txt
  if grep -q "TEST BUILD SUCCEEDED" build.log; then ok=0; echo "BUILD OK $sha" >> errors.txt; else ok=1; echo "BUILD FAILED $sha" >> errors.txt; fi
  cat errors.txt; pub ios-wow-a-build errors.txt
  if [ $ok = 0 ]; then
    grep -v '^\s*#' ../.github/wow-a/tests.txt | grep -v '^\s*$' > lines.txt; mkdir -p shots; rm -f shots/*; mkdir -p out; rm -rf out/*
    n=0; while read -r line <&4; do
      left=$(( (END - $(date +%s)) / 60 )); [ $left -gt 5 ] || { echo "no time left for: $line"; break; }
      n=$((n + 1)); echo "$line" > one.txt
      TEST_RUNNER_SHOTS_DIR="$PWD/shots" TEST_RUNNER_LOOKS_DIR="$PWD/shots" SPLIT_LIST=one.txt bash ../.github/split/run.sh wowa $(( left < 45 ? left : 45 )) 2>&1 | tee report.txt
      { echo "== line $n: $line ($sha)"; cat split-wowa.log report.txt; } >> out/all.log; cp shots/* out/ 2>/dev/null; pub ios-wow-a out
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
done
