#!/bin/bash
# tenzy-tidy.sh: frees room on the Mac mini (Manan's Mac) by removing ONLY what Tenzy's own CI jobs left behind:
#  - Tenzy's DerivedData (HandyTools-*), Tenzy archives older than 3 days,
#  - build leftovers in this repo's runner work folder (DD, *.xcresult, logs, looks-*),
#  - simulators iOS lists as unavailable (their runtime is gone; no app can run on them).
# Never touches other projects' folders, DerivedData or working simulators. The runner runs one job at a time, so nothing
# of ours is in use while this runs. Prints what it freed.
set +e
free() { df -m /System/Volumes/Data | tail -1 | awk '{print $4}'; }
before=$(free)
gone() { [ -e "$1" ] || return 0; s=$(du -sm "$1" 2>/dev/null | awk '{print $1}'); rm -rf "$1" && echo "TIDY| removed $1 (${s} MB)"; }
for d in "$HOME"/Library/Developer/Xcode/DerivedData/HandyTools-*; do gone "$d"; done
find "$HOME/Library/Developer/Xcode/Archives" -maxdepth 2 -name 'HandyTools*.xcarchive' -mtime +3 2>/dev/null | while read -r a; do gone "$a"; done
W="${RUNNER_WORKSPACE:-}"
if [ -n "$W" ] && [ "$(basename "$W")" = putt-party-play ]; then
  for x in "$W"/putt-party-play/ios/DD "$W"/putt-party-play/ios/*.xcresult "$W"/putt-party-play/ios/looks-* "$W"/putt-party-play/ios/*.log "$W"/putt-party-play/ios/build "$W"/putt-party-play/android/app/build; do gone "$x"; done
fi
xcrun simctl delete unavailable 2>/dev/null && echo "TIDY| deleted unavailable simulators"
after=$(free)
echo "TIDY| free before ${before} MB, after ${after} MB (freed $((after - before)) MB; macOS may give back more in a few minutes)"
