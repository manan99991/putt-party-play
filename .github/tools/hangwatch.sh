#!/bin/bash
# 4 Dec: the app froze for 30 s+ during autorun tests, and the runner's "main thread busy" was being retried as
# simulator trouble. This samples the app every few seconds and, whenever its main thread is not waiting for input,
# keeps the main thread's call stack in hangs/ and prints the app code it was in, so the cause is read, not guessed.
#
# 4 Dec, second pass: the first version counted a main thread waiting on a lock or semaphore as "idle", so a main
# thread stuck waiting (the classic freeze) never showed, and the unit-test host (tests run on the main thread on
# purpose) filled hangs/ instead. Now only the run loop waiting for events counts as idle, and the test host is skipped.
mkdir -p hangs
n=0
prev=""
last_pub=$(date +%s)
# 4 Dec, third pass: a run whose Mac died mid-test left no log at all, so nobody could tell which test was running
# or whether the app had frozen. Every 10 minutes, and straight after a freeze, a snapshot (the tests so far, the
# freeze lines and their stacks) goes to ci-logs as ios-live-<part>, so the evidence survives a lost machine.
snapshot() {
  [ -n "$GITHUB_TOKEN" ] && [ -n "$HW_PART" ] || return 0
  d=$(mktemp -d); mkdir -p "$d/hangs"
  grep -E "Test Case|error:" "${HW_LOG:-test.log}" 2>/dev/null | tail -60 > "$d/tests-so-far.txt"; tail -40 "${HW_LOG:-test.log}" > "$d/test-tail.txt" 2>/dev/null
  # 11 Dec: tests-so-far is only the last 60 lines, so a unit test that failed early scrolled out of sight and a
  # cut-off run looked clean. Every failure so far, and the count of passes, are kept here in full.
  { echo "passed: $(grep -cE "Test Case .*passed" "${HW_LOG:-test.log}" 2>/dev/null)"; grep -E "Test Case .*failed|error: -\[|with [1-9][0-9]* failures?" "${HW_LOG:-test.log}" 2>/dev/null | grep -v "with 0 failures" | sort -u | head -80; } > "$d/failures.txt"
  grep -E "^(HANG|SLOW)\|" hangwatch.log > "$d/freezes.txt" 2>/dev/null; cp hangs/* "$d/hangs/" 2>/dev/null
  ( bash ../.github/publish-log.sh "ios-live-$HW_PART" "$d" >/dev/null 2>&1; rm -rf "$d" ) &
}
while true; do
  [ $(( $(date +%s) - last_pub )) -ge 600 ] && { snapshot; last_pub=$(date +%s); }
  # 4 Dec, fourth pass: UI tests launch the app with arguments ("-route smartruns -uitest"), so a pattern ending at
  # the app's name never matched it and every UI-test freeze went unseen. Match the app with or without arguments.
  pid=$(pgrep -f "HandyTools\.app/HandyTools( |$)" | head -1)
  # 22 Dec: attaching to an app that is still starting makes iOS wait for this script on every library it loads
  # (dyld blockOnSynchronousEvent), which added about a second to the launch and failed the freeze tests: in two runs the
  # launches that went over 1.8 s were exactly the ones sampled while starting. (Later the same day all launches went over
  # without it, on a Mac out of memory, so this was at most part of the cause.) What it saw in those seconds was thrown away
  # below anyway ("cold start"), so it now waits until the app is up. A launch that hangs is still seen, 6 s in.
  if [ -n "$pid" ]; then
    age=$(ps -o etime= -p "$pid" 2>/dev/null | tr -d ' ')   # [[dd-]hh:]mm:ss
    case "$age" in 00:0[0-5]) sleep 1; continue;; esac
  fi
  if [ -n "$pid" ]; then
    # 1 s at 10 ms intervals: light enough not to slow the app it is watching.
    sample "$pid" 1 10 -mayDie -file /tmp/hs.txt >/dev/null 2>&1
    if [ -s /tmp/hs.txt ] && where=$(python3 - /tmp/hs.txt <<'PY'
import sys,re,collections
t=open(sys.argv[1],errors='ignore').read()
m=re.search(r'\n(\s*\d+ Thread_\d+\s+DispatchQueue_1: com\.apple\.main-thread.*?)(?=\n\s*\d+ Thread_|\nTotal number in stack)',t,re.S)
if not m: sys.exit(1)
blk=m.group(1)
if '_XCTestMain' in blk: sys.exit(1)          # unit tests run on the main thread by design
total=int(blk.split()[0])
idle=0
for l in blk.split('\n'):
    mm=re.match(r'^[\s+!:|]*(\d+) __CFRunLoopServiceMachPort',l)
    if mm: idle+=int(mm.group(1))
# 7 Dec (run 47831666763): the main thread sat 30 s+ in our SmartRunAlerts.schedule, blocked on a reply from the
# notification service, and was never reported: a main thread waiting inside a run-loop callback can show the run
# loop's own wait frame too, so it counted as idle. Our own code holding the main thread for the whole second is a
# freeze however the frames below it read, so it is judged before the idle rule.
ours=0
for l in blk.split('\n'):
    mm=re.match(r'^[\s+!:|]*(\d+) (.+?)\s+\(in HandyTools[^)]*\)',l)
    if mm and not re.search(r'thunk|partial apply|\$main|entry_point|executor_main|App\.main|merged |protocol witness|\.body\.getter|_makeView',mm.group(2)):
        ours=max(ours,int(mm.group(1)))
if total>0 and ours>=total*0.9: idle=0
if total<=0 or idle>=total*0.5: sys.exit(1)
def most(pat):
    n=0
    for l in blk.split('\n'):
        mm=re.match(r'^[\s+!:|]*(\d+) '+pat,l)
        if mm: n=max(n,int(mm.group(1)))
    return n
busy=total-idle
# 5 Dec: two kinds of "busy" are not the app. (1) The UI-test framework evaluating a query runs on the app's main thread
# (__XCTPerformOnMainRunLoop); a person's phone never runs it. (2) A cold start in the simulator, loading libraries under
# Xcode's main-thread checker (dyld initialisers). Both are kept and labelled so they are seen, but neither is a freeze.
if max(most(r'__XCTPerformOnMainRunLoop_block_invoke'),most(r'.*_accessibilityUserTestingSnapshot'))>=busy*0.5:
    print("TEST|UI test reading the screen (XCTest query), not app code"); sys.exit(0)
# 5 Dec (Mac mini): the first seconds after a launch are the simulator loading the app under the debugger, however the
# stack reads (accessibility bundles, dyld notifying the debugger). Judge by the report's own launch time.
import datetime
def ts(k):
    mm=re.search(k+r':\s+(\d{4}-\d\d-\d\d \d\d:\d\d:\d\d\.\d+)',t)
    return datetime.datetime.strptime(mm.group(1),'%Y-%m-%d %H:%M:%S.%f') if mm else None
a,b=ts('Launch Time'),ts('Date/Time')
if a and b and (b-a).total_seconds()<5:
    print("TEST|cold start loading libraries in the simulator, not app code"); sys.exit(0)
if max(most(r'dyld4::Loader::runInitializersBottomUp'),most(r'__library_initializer'),most(r'.*_accessibilityInit\]'),most(r'dyld4::prepare'),most(r'map_images'))>=busy*0.5:
    print("TEST|cold start loading libraries in the simulator, not app code"); sys.exit(0)
c=collections.Counter()
for l in blk.split('\n'):
    mm=re.match(r'^[\s+!:|]*(\d+) (.+?)\s+\(in HandyTools[^)]*\)',l)
    if not mm: continue
    name=mm.group(2)
    if re.search(r'thunk|partial apply|\$main|entry_point|executor_main|App\.main|merged ',name): continue
    c[name]=max(c[name],int(mm.group(1)))
top=[k for k,_ in sorted(c.items(),key=lambda kv:-kv[1])][:4]
# 7 Dec: on a loaded cloud Mac the simulator was still starting the app 11 s after launch (dyld, UIKit building its
# keyboard-shortcut menu, Swift's first protocol lookups) with no Tenzy code on the stack, and that failed a run whose
# tests had all passed. Busy with no app code in the first 30 s is start-up; anything with app code still counts.
# 7 Dec (run 47881019001, quick, every test passed): 18-29 s after a launch on a loaded cloud Mac the debug build's
# loader (__debug_blank_executor_main → dlsym) and then the first screen held the main thread, with our code in 1 of 49
# samples. In the first 45 s, busy with our code in under a fifth of it is the app still starting.
if a and b and (b-a).total_seconds()<45 and (not c or max(c.values())<busy*0.2):
    print("TEST|cold start in the simulator (loader and first screen, little app code), not app code"); sys.exit(0)
if not top and a and b and (b-a).total_seconds()<30:
    print("TEST|cold start in the simulator (no app code on the main thread), not app code"); sys.exit(0)
# 7 Dec (smoke): 7 s after launch the system was building the app's menus (LaunchServices), and the only app frames
# were SwiftUI drawing the first screen (body getters, type metadata). In the first 20 s that is start-up, not a freeze;
# any app frame doing real work (a function of ours, not view plumbing) still counts.
plumbing=re.compile(r'protocol witness for|type metadata|instantiateConcreteType|\.body\.getter|_makeView|View\.init\(\)|\._[A-Za-z]+\.init$|^outlined |objectWillChange')
if top and a and b and (b-a).total_seconds()<20 and all(plumbing.search(k) for k in c):
    print("TEST|cold start in the simulator (first screen being drawn), not app code"); sys.exit(0)
# 5 Dec: a frozen main thread never gets back to waiting for input. One that still waits for input part of each
# second is answering taps (the test tool tapping fast keeps it ~60% busy) — a stutter worth reading, not a freeze.
hot="HOT|" if busy>=total*0.9 else ""
print(hot+f"{100*(total-idle)//total}% busy in: " + (" | ".join(top) if top else "system code only"))
PY
)
    then
      # One busy second is a stutter (kept as SLOW| for reading); busy again on the next look, ~4 s later, is a freeze.
      n=$((n+1)); cp /tmp/hs.txt "hangs/hang-$(date +%H%M%S)-$n.txt"
      hot=""; [ "${where#HOT|}" != "$where" ] && { hot=1; where=${where#HOT|}; }
      if [ "${where#TEST|}" != "$where" ]; then echo "NOTE| main thread busy at $(date +%T) (sample $n): ${where#TEST|}"; prev=""
      elif [ -n "$hot" ] && [ "$prev" = "$pid" ]; then echo "HANG| main thread stuck at $(date +%T) (sample $n): $where"; snapshot; last_pub=$(date +%s)
      else echo "SLOW| main thread busy at $(date +%T) (sample $n): $where"; fi
      # Only a fully stuck second counts toward a freeze; two in a row (~4 s) is a HANG.
      if [ -n "$hot" ] && [ "${where#TEST|}" = "$where" ]; then prev=$pid; else prev=""; fi
      [ $n -ge 60 ] && exit 0
    else
      prev=""
    fi
  else
    prev=""
  fi
  sleep 3
done
