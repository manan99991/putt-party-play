#!/bin/bash
# 22 Dec: hangwatch.sh was started by a step and never stopped, so on the Mac mini it outlived its run. Three of them were
# attaching to the app every few seconds, and each run was slower than the last (the freeze tests failed more each time).
# Stops only samplers whose own run is gone (their parent is now process 1); one that belongs to a running step is left alone.
for p in $(pgrep -f "tools/hangwatch\.sh"); do
  [ "$(ps -o ppid= -p "$p" 2>/dev/null | tr -d ' ')" = 1 ] && { echo "stopping a sampler left from an earlier run: $p"; kill "$p"; }
done
exit 0
