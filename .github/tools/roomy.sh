#!/bin/bash
# roomy.sh command…: runs the command, and on Manan's Mac stops it when less than 3 GB is left on the disk: his other work comes first.
# The least that was free while it ran goes to the log, so the next job's need is measured, not guessed.
"$@" & P=$!
trap 'kill $P 2>/dev/null' TERM INT ALRM
low=99999
while kill -0 $P 2>/dev/null; do
  f=$(df -g . | tail -1 | awk '{print $4}'); [ "$f" -lt $low ] && low=$f
  if [ "$RUNNER_ENVIRONMENT" != github-hosted ] && [ "$f" -lt 3 ]; then echo "error: only $f GB left on this Mac, stopped" ; kill $P; sleep 5; kill -9 $P 2>/dev/null; break; fi
  sleep 5
done
wait $P; r=$?; echo "ROOM least free while it ran: $low GB"; exit $r
