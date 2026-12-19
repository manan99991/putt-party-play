#!/usr/bin/env python3
"""Writes ios/ShareExtension/translations.json: only the strings the share sheet shows (every L("…") in
ios/ShareExtension/*.swift), copied from ios/HandyTools/translations.json. The share sheet has a small memory limit, so it
carries this short table instead of the app's 4 MB one. precheck.py fails when it is out of date; run this to refresh it.
"""
import json, re, glob, os, sys
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

def wanted():
    keys = set()
    for f in glob.glob(os.path.join(root, "ios", "ShareExtension", "*.swift")):
        s = open(f, encoding="utf-8").read()
        keys |= set(re.findall(r'L\("((?:[^"\\]|\\.)*)"\)', s))
        for a, b in re.findall(r'L\([^()"]*\?\s*"((?:[^"\\]|\\.)*)"\s*:\s*"((?:[^"\\]|\\.)*)"\)', s):
            keys |= {a, b}
    return sorted(k for k in keys if "\\(" not in k)

def table():
    full = json.load(open(os.path.join(root, "ios", "HandyTools", "translations.json"), encoding="utf-8"))
    return {k: full[k] for k in wanted() if k in full}

if __name__ == "__main__":
    out = os.path.join(root, "ios", "ShareExtension", "translations.json")
    open(out, "w", encoding="utf-8").write(json.dumps(table(), indent=1, ensure_ascii=False) + "\n")
    print(f"wrote {out}")
