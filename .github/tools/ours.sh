#!/bin/bash
# ours.sh UDID: may our job empty and use this simulated phone? No, when it holds any app but HandyTools and its test runners, or is the phone of
# the other project. (24 Dec: a picture run chose a phone by its name and emptied one that wasn't ours.)
u=$1; [ -n "$u" ] || { echo "OURS| no phone given"; exit 1; }
case "$u" in 73472400-*|6CF32CC0-*|0198F645-*|226C8FDE-*|718660B5-*) echo "OURS| $u belongs to another project: not used"; exit 1;; esac
d="$HOME/Library/Developer/CoreSimulator/Devices/$u/data/Containers/Bundle/Application"
for i in "$d"/*/*.app/Info.plist; do
  [ -f "$i" ] || continue
  id=$(/usr/libexec/PlistBuddy -c "Print :CFBundleIdentifier" "$i" 2>/dev/null)
  case "$id" in com.tenzy.*) ;; *) echo "OURS| $u holds ${id:-an app without a name}: not ours, not used"; exit 1;; esac
done
echo "OURS| $u holds nothing but our own apps"
