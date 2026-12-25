#!/bin/bash
# Puts one small text file on ci-logs with a single API call. publish-log.sh fetches the branch's whole listing first, which on
# some build Macs takes many minutes (22 Dec: results of finished tests never came out). curl, not Python's own HTTPS: a Mac
# that isn't GitHub's may have no certificates for Python. Usage: publish-small.sh <name> <file>
U="https://api.github.com/repos/$GITHUB_REPOSITORY/contents/$1.log"; T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
printf 'header = "Authorization: Bearer %s"\n' "$GITHUB_TOKEN" > "$T/auth"; chmod 600 "$T/auth"
tail -c 900000 "$2" > "$T/data"
for go in 1 2 3 4; do
  curl -sS --max-time 40 -K "$T/auth" -H "Accept: application/vnd.github.object+json" "$U?ref=ci-logs" > "$T/now.json" || true
  python3 - "$1" "$T" <<'PY'
import base64, json, os, sys
name, t = sys.argv[1], sys.argv[2]
body = {"message": f"{name} for {os.environ.get('GITHUB_SHA', '')}", "branch": "ci-logs", "content": base64.b64encode(open(t + "/data", "rb").read()).decode()}
try:
    sha = json.load(open(t + "/now.json")).get("sha")
    if sha: body["sha"] = sha
except Exception: pass
json.dump(body, open(t + "/body.json", "w"))
PY
  code=$(curl -sS --max-time 60 -K "$T/auth" -X PUT -H "Content-Type: application/json" --data-binary @"$T/body.json" -o "$T/out" -w '%{http_code}' "$U" || true)
  case "$code" in 200|201) echo "published $1"; exit 0;; esac
  echo "publish try $go: HTTP $code $(head -c 200 "$T/out" 2>/dev/null)"; sleep $((4 * go))
done
exit 1
