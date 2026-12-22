#!/bin/bash
# Puts one small text file on ci-logs with a single API call. publish-log.sh fetches the branch's whole listing first, which on
# some build Macs takes many minutes (22 Dec: results of finished tests never came out). Usage: publish-small.sh <name> <file>
python3 - "$1" "$2" <<'PY'
import base64, json, os, sys, time, urllib.request, urllib.error
name, path = sys.argv[1], sys.argv[2]
url = f"https://api.github.com/repos/{os.environ['GITHUB_REPOSITORY']}/contents/{name}.log"
head = {"Authorization": "Bearer " + os.environ["GITHUB_TOKEN"], "Accept": "application/vnd.github.object+json"}
def call(method, u, body=None):
    r = urllib.request.Request(u, method=method, headers=head, data=json.dumps(body).encode() if body else None)
    return json.load(urllib.request.urlopen(r, timeout=40))
data = open(path, "rb").read()[-900_000:]
for go in range(4):
    try:
        try: sha = call("GET", url + "?ref=ci-logs").get("sha")
        except urllib.error.HTTPError as e:
            if e.code != 404: raise
            sha = None
        body = {"message": f"{name} for {os.environ.get('GITHUB_SHA', '')}", "branch": "ci-logs", "content": base64.b64encode(data).decode()}
        if sha: body["sha"] = sha
        call("PUT", url, body); print("published", name); sys.exit(0)
    except Exception as e: print("publish try", go + 1, "failed:", e); time.sleep(4 * (go + 1))
sys.exit(1)
PY
