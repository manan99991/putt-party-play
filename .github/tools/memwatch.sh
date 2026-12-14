#!/bin/bash
# 14 Dec: twice the app died in a long UI run (at Cleaner, or on the page after it) and every later launch crashed —
# SpringBoard too — with no app crash report: the crashes that were kept were SIGBUS / KERN_MEMORY_ERROR in system
# libraries, i.e. the machine itself could not page memory back in. Nobody could say whether the Mac ran out of memory,
# swap or disk, or the simulator's system volume went away. Every 20 s this prints one MEM| line: the app's resident
# memory, the Mac's free-memory percentage, swap used, disk free, how many simulator volumes are mounted, and the three
# biggest processes. Numbers and process names only — nothing from the screen.
while true; do
  pid=$(pgrep -f "HandyTools\.app/HandyTools( |$)" | head -1)
  app="-"
  if [ -n "$pid" ]; then rss=$(ps -o rss= -p "$pid" 2>/dev/null | tr -d ' '); [ -n "$rss" ] && app="$((rss / 1024))MB"; fi
  free=$(memory_pressure -Q 2>/dev/null | awk -F': ' '/free percentage/{print $2}')
  swap=$(sysctl -n vm.swapusage 2>/dev/null | awk '{print $6}')
  disk=$(df -g / 2>/dev/null | awk 'NR==2{print $4}')
  vols=$(mount 2>/dev/null | grep -c CoreSimulator)
  top=$(ps -Ao rss=,comm= 2>/dev/null | sort -rn | head -3 | awk '{n=$2; sub(/.*\//,"",n); printf "%s:%dMB ", n, $1/1024}')
  echo "MEM| $(date +%T) app=$app mac_free=${free:-?} swap_used=${swap:-?} disk_free=${disk:-?}GB sim_volumes=$vols top: $top"
  sleep 20
done
