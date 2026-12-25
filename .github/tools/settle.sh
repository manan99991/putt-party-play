#!/bin/bash
# A simulator that was just erased spends its first minutes indexing and setting itself up. Tests that time the app wait for
# that to pass (22 Dec: the Mac's load was 11 to 21 when the freeze tests began). At most $1 seconds, then go on regardless.
end=$(( $(date +%s) + ${1:-420} )); calm=0
while [ "$(date +%s)" -lt "$end" ]; do
  l=$(sysctl -n vm.loadavg | awk '{print int($2)}')
  if [ "$l" -lt 4 ]; then calm=$((calm+1)); [ $calm -ge 3 ] && break; else calm=0; fi
  sleep 10
done
echo "settled: load $(sysctl -n vm.loadavg), $(memory_pressure 2>/dev/null | tail -1)"
