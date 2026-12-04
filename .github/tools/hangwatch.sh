#!/bin/bash
# 4 Dec: the app froze for 30 s+ during autorun tests, and the runner's "main thread busy" was being retried as
# simulator trouble. This samples the app every few seconds and, whenever its main thread is busy rather than waiting
# for input, keeps the main thread's call stack in hangs/ so the cause is read, not guessed.
mkdir -p hangs
n=0
while true; do
  pid=$(pgrep -f "HandyTools.app/HandyTools$" | head -1)
  if [ -n "$pid" ]; then
    sample "$pid" 1 -mayDie -file /tmp/hs.txt >/dev/null 2>&1
    if [ -s /tmp/hs.txt ] && python3 - /tmp/hs.txt <<'PY'
import sys,re
t=open(sys.argv[1],errors='ignore').read()
m=re.search(r'\n(\s*\d+ Thread_\d+\s+DispatchQueue_1: com\.apple\.main-thread.*?)(?=\n\s*\d+ Thread_|\nTotal number in stack)',t,re.S)
if not m: sys.exit(1)
blk=m.group(1); total=int(blk.split()[0])
idle=sum(int(x) for x in re.findall(r'\n\s*[+!:|\s]*(\d+) (?:mach_msg2_trap|__psynch_cvwait|__semwait_signal)',blk))
sys.exit(0 if total>0 and idle < total*0.5 else 1)
PY
    then
      n=$((n+1)); cp /tmp/hs.txt "hangs/hang-$(date +%H%M%S)-$n.txt"
      echo "HANG| main thread busy at $(date +%T) (sample $n)"
      [ $n -ge 40 ] && exit 0
    fi
  fi
  sleep 3
done
