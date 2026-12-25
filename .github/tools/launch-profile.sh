#!/bin/bash
# 24 Dec: where a cold launch spends its time on the main thread. Opens the installed app a few times on the test iPhone and samples it from its first
# moment. Run from ios/; writes only launch-*.txt here and prints LAUNCH| lines. SIM_UDID names the phone.
APP=$(xcrun simctl listapps "$SIM_UDID" | plutil -convert json -o - - 2>/dev/null | python3 -c 'import json,sys; print(next((k for k,v in json.load(sys.stdin).items() if v.get("CFBundleExecutable")=="HandyTools"),""))')
[ -n "$APP" ] || { echo "LAUNCH| the app isn't installed"; exit 0; }
for n in 1 2 3 4; do
  xcrun simctl terminate "$SIM_UDID" "$APP" 2>/dev/null; sleep 8
  if [ "$n" -gt 2 ]; then ( while ! P=$(pgrep -f "HandyTools\.app/HandyTools( |$)" | head -1) || [ -z "$P" ]; do sleep 0.01; done; sample "$P" 3 1 -mayDie -file "launch-$n.txt" 2>&1 | tail -3 | sed "s/^/LAUNCH| sample: /" ) & S=$!; fi
  xcrun simctl launch --stdout="$PWD/launch-out-$n.txt" "$SIM_UDID" "$APP" -uitest -route home -profilelaunch | sed "s/^/LAUNCH| /"; sleep 7
  [ "$n" -gt 2 ] && wait "$S"
  grep -a "FREEZE|" "launch-out-$n.txt" | sed "s/^/LAUNCH| launch $n$([ "$n" -gt 2 ] && echo ' (sampled)'): /" | head -8
done
xcrun simctl terminate "$SIM_UDID" "$APP" 2>/dev/null
# The same launch as the freeze test sees it, under the test tool: rounds 7 and 9 sampled, 5, 6 and 8 left alone.
RUN="$(ls DD/Build/Products/*.xctestrun | head -1)"
for n in 5 6 7 8 9; do
  S=""; if [ "$n" = 7 ] || [ "$n" = 9 ]; then ( E=$(( $(date +%s) + 60 )); while P=$(pgrep -f "HandyTools\.app/HandyTools( |$)" | head -1); [ -z "$P" ] && [ "$(date +%s)" -lt "$E" ]; do sleep 0.01; done; [ -n "$P" ] && sample "$P" 4 1 -mayDie -file "launch-$n.txt" >/dev/null 2>&1 ) & S=$!; fi
  xcodebuild test-without-building -derivedDataPath DD -xctestrun "$RUN" -destination "id=$SIM_UDID" -only-testing:HandyToolsUITests/FreezeGateTests/testColdLaunchToFirstPaintNeverHangs 2>&1 | grep -a "FREEZE| coldlaunch" | sed "s/^/LAUNCH| test launch $n: /"
  [ -n "$S" ] && wait "$S"
done
python3 - <<'PY'
import re,glob
for f in sorted(glob.glob('launch-[0-9].txt')):
    t=open(f,errors='ignore').read()
    m=re.search(r'\n(\s*\d+ Thread_\d+[^\n]*main-thread.*?)(?=\n\s*\d+ Thread_|\nTotal number in stack)',t,re.S) or re.search(r'\n(\s*\d+ Thread_\d+.*?)(?=\n\s*\d+ Thread_|\nTotal number in stack)',t,re.S)
    if not m: print('LAUNCH| no main thread in',f,len(t)); continue
    rows=[]
    for l in m.group(1).split('\n'):
        k=re.match(r'^([\s+!:|]*)(\d+) (.*)$',l)
        if k: rows.append((len(k.group(1)),int(k.group(2)),k.group(3)))
    total=rows[0][1]; print('LAUNCH| == '+f,'samples',total)
    # A frame is printed where time splits off, or where it is our own code: a straight run of system frames says nothing.
    stack=[]; out=0
    for x,(d,n,s) in enumerate(rows):
        while stack and stack[-1][0]>=d: stack.pop()
        parent=stack[-1][1] if stack else total; stack.append((d,n))
        if n<total*0.02: continue
        lib=re.search(r'\(in ([^)]*)\)',s); lib=lib.group(1) if lib else ''
        name=re.sub(r'\s+\(in .*$','',s)[:120]
        ours='HandyTools' in lib
        nxt=rows[x+1] if x+1<len(rows) else (0,0,'')
        splits=not(nxt[0]>d and nxt[1]>=n*0.94)
        if (ours or splits or n<parent*0.94) and out<170: out+=1; print(f'LAUNCH| {n:5d} {len(stack):3d} {lib[:18]:18s} {name}')
PY
