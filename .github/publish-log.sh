#!/bin/bash
# Publishes a file or a folder to the ci-logs branch (artifact downloads are blocked where Claude runs).
# Usage: publish-log.sh <name> <file-or-dir>
#
# 12 Dec: the old version fetched the ci-logs tip with every file in it (2.2 GB of screenshots and renders)
# on every publish, and hangwatch publishes every 10 minutes during a check. That ate the Mac's network and
# disk while tests ran (the check hit its time cap) and finally hung the publish itself.
# Now it fetches only the tip's commit and folder listings (--filter=blob:none, a few hundred KB), builds the
# new tree with plumbing so no other file is ever downloaded, and pushes just the new files.
# Robust against concurrent runs: re-bases onto the live tip before every push attempt (always a fast-forward).
set -e
name=$1; src=$2
BRANCH=${PUBLISH_BRANCH:-ci-logs}
dir=$(mktemp -d); stage=$(mktemp -d)
trap 'rm -rf "$dir" "$stage"' EXIT
REMOTE=${PUBLISH_REMOTE:-"https://x-access-token:${GITHUB_TOKEN}@github.com/${GITHUB_REPOSITORY}"}
git -C "$dir" init -q
git -C "$dir" config user.name ci; git -C "$dir" config user.email ci@handytools
git -C "$dir" config remote.origin.url "$REMOTE"
git -C "$dir" config remote.origin.promisor true
git -C "$dir" config remote.origin.partialclonefilter blob:none
export GIT_DIR="$dir/.git"

# What gets published, laid out under $stage exactly as it should appear in the branch.
if [ -d "$src" ]; then mkdir -p "$stage/$name"; cp -r "$src"/. "$stage/$name/"
  # 9 Dec: a 402 MB screen recording was refused by GitHub (100 MB limit) 8 times over ~7 min. Leave big files out.
  find "$stage/$name" -type f -size +90M -print -delete | sed 's/^/left out (too big for GitHub): /'
else case "$name" in
  *-apk|*-aab) cp "$src" "$stage/$name.bin";;
  *) cp "$src" "$stage/$name.log" 2>/dev/null || echo "(no log file produced)" > "$stage/$name.log";;
esac; fi
echo "$GITHUB_SHA $(date -u +%FT%TZ)" > "$stage/$name.sha"

for attempt in 1 2 3 4 5 6 7 8; do
  parent=""
  if git fetch -q --depth 1 --filter=blob:none origin "$BRANCH" 2>/dev/null; then
    parent=$(git rev-parse FETCH_HEAD)
    git read-tree "$parent"            # trees only; no file contents needed
  else
    git read-tree --empty
  fi
  # Replace this name's folder (or file) in the index, then add the new files.
  # (update-index --force-remove, not `git rm --cached`: rm checks file contents, which would download them.)
  git ls-files -z -- "$name/" "$name.log" "$name.bin" "$name.sha" | xargs -0 -r git update-index --force-remove --
  ( cd "$stage" && find . -type f | sed 's|^\./||' ) | while IFS= read -r f; do
    h=$(git hash-object -w "$stage/$f")
    git update-index --add --cacheinfo 100644 "$h" "$f"
  done
  tree=$(git write-tree --missing-ok)   # --missing-ok: else it downloads every file to "verify" the tree
  if [ -n "$parent" ]; then
    [ "$tree" = "$(git rev-parse "$parent^{tree}")" ] && exit 0
    commit=$(echo "$name for $GITHUB_SHA" | git commit-tree "$tree" -p "$parent")
  else
    commit=$(echo "$name for $GITHUB_SHA" | git commit-tree "$tree")
  fi
  git push -q origin "$commit:refs/heads/$BRANCH" && exit 0
  echo "push attempt $attempt failed; re-syncing with $BRANCH tip"; sleep $((attempt*5))
done
exit 1
