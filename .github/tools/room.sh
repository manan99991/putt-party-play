#!/bin/bash
# room.sh GB: on Manan's Mac, stop before starting when the job's own peak plus 3 GB isn't free. He is using that Mac. 23 Dec: a build was
# started with 3 GB free and the Mac fell off the network.
[ "$RUNNER_ENVIRONMENT" = github-hosted ] && exit 0
free=$(df -g /System/Volumes/Data | tail -1 | awk '{print $4}')
echo "ROOM free $free GB, this job needs $1 at its peak and leaves 3"
# macOS gives back what the last job deleted only after a few minutes: waited for, 12 minutes at most. The limit itself stays.
for i in $(seq 24); do [ "$free" -ge $(($1 + 3)) ] && break; sleep 30; free=$(df -g /System/Volumes/Data | tail -1 | awk '{print $4}'); echo "ROOM free $free GB, waiting for more"; done
[ "$free" -ge $(($1 + 3)) ] || { echo "::error::Only $free GB free on this Mac: nothing was started"; exit 1; }
