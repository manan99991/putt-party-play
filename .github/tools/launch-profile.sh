#!/bin/bash
# 24 Dec: where a cold launch spends its time on the main thread. Opens the installed app a few times on the test iPhone and samples it from its first
# moment. Run from ios/; writes only launch-*.txt here and prints LAUNCH| lines. SIM_UDID names the phone.
APP=com.tenzy.toolkit
APP=$(xcrun simctl listapps "$SIM_UDID" | plutil -convert json -o - - 2>/dev/null | python3 -c 'import json,sys; print(next((k for k,v in json.load(sys.stdin).items() if v.get("CFBundleExecutable")=="HandyTools"),""))')
[ -n "$APP" ] || { echo "LAUNCH| the app isn't installed"; exit 0; }
for n in 1 2 3 4; do
  xcrun simctl terminate "$SIM_UDID" "$APP" 2>/dev/null; sleep 8
  if [ "$n" -gt 2 ]; then sample HandyTools 4 1 -wait -mayDie -file "launch-$n.txt" >/dev/null 2>&1 & S=$!; sleep 1; fi
  xcrun simctl launch --stdout="$PWD/launch-out-$n.txt" "$SIM_UDID" "$APP" -uitest -route home >/dev/null; sleep 6
  [ "$n" -gt 2 ] && wait "$S"
  grep -a "FREEZE|" "launch-out-$n.txt" | sed "s/^/LAUNCH| launch $n$([ "$n" -gt 2 ] && echo ' (sampled)'): /" | head -8
done
xcrun simctl terminate "$SIM_UDID" "$APP" 2>/dev/null
python3 - <<'PY'
import re,glob
for f in sorted(glob.glob('launch-[0-9].txt')):
    t=open(f,errors='ignore').read()
    m=re.search(r'\n(\s*\d+ Thread_\d+[^\n]*main-thread.*?)(?=\n\s*\d+ Thread_|\nTotal number in stack)',t,re.S)
    if not m: print('LAUNCH| no main thread in',f); continue
    rows=[]
    for l in m.group(1).split('\n'):
        k=re.match(r'^([\s+!:|]*)(\d+) (.*)$',l)
        if k: rows.append((len(k.group(1)),int(k.group(2)),k.group(3)))
    print('LAUNCH| == '+f,'samples',rows[0][1])
    seen={}
    for d,n,x in rows:
        if n<25: continue
        ours='HandyTools' in x and 'main' not in x[:6]
        name=re.sub(r'\s+\(in .*$','',x)[:170]
        if ours and seen.get(name,0)<n: seen[name]=n; print(f'LAUNCH| {n:5d} {"."*min(d//6,20)} {name}')
PY
