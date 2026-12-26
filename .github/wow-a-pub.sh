#!/bin/bash
# wow-a-pub.sh name file-or-folder: puts it on group A's own branch wow-a-results, which only this job writes, so no other job's push gets in the way.
name=$1; src=$2; d=$(mktemp -d); trap 'rm -rf "$d"' EXIT
git -C "$d" init -q; git -C "$d" config user.name ci; git -C "$d" config user.email ci@handytools
R="https://x-access-token:${GITHUB_TOKEN}@github.com/${GITHUB_REPOSITORY}"
git -C "$d" fetch -q --depth 1 "$R" wow-a-results 2>/dev/null && git -C "$d" checkout -q FETCH_HEAD 2>/dev/null
rm -rf "$d/$name"; if [ -d "$src" ]; then mkdir -p "$d/$name"; cp -r "$src"/. "$d/$name/"; find "$d/$name" -size +40M -delete; else cp "$src" "$d/$name.txt"; fi
date -u +%FT%TZ > "$d/stamp.txt"; echo "$GITHUB_SHA" >> "$d/stamp.txt"
git -C "$d" add -A; git -C "$d" commit -qm "$name" || exit 0
for i in 1 2 3; do git -C "$d" push -q -f "$R" HEAD:refs/heads/wow-a-results 2>&1 | tail -2 && exit 0; sleep 5; done; exit 1
