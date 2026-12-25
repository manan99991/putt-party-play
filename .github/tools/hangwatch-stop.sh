#!/bin/bash
# 22 Dec: a step starts hangwatch.sh in the background, and the Mac mini lives on after the run. Stops only samplers whose own run
# is gone (their parent is now process 1); one that belongs to a running step is left alone. Run 51074541872 found none.
for p in $(pgrep -f "tools/hangwatch\.sh"); do
  [ "$(ps -o ppid= -p "$p" 2>/dev/null | tr -d ' ')" = 1 ] && { echo "stopping a sampler left from an earlier run: $p"; kill "$p"; }
done
exit 0
