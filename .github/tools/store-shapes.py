#!/usr/bin/env python3
"""Owner rule 0 (26 Dec): a saved thing written by any released build must still read in this one.
Every Codable struct's stored fields are snapshotted per release in .github/store-shapes/<version>.json.
This fails when a struct gains a field that is not optional (Swift's synthesized decoder then refuses every
item saved before it, defaults or not) unless the struct reads itself (init(from:)).
  snapshot:  store-shapes.py snap <version> [rev]      check: store-shapes.py check"""
import json, os, re, subprocess, sys, glob

def sources(rev=None):
    if rev:
        files = subprocess.run(["git", "ls-tree", "-r", "--name-only", rev, "ios/HandyTools", "ios/Shared"], capture_output=True, text=True).stdout.split()
        for f in files:
            if f.endswith(".swift"):
                yield f, subprocess.run(["git", "show", f"{rev}:{f}"], capture_output=True, text=True).stdout
    else:
        for f in glob.glob("ios/HandyTools/**/*.swift", recursive=True) + glob.glob("ios/Shared/**/*.swift", recursive=True):
            yield f, open(f, encoding="utf-8").read()

def structs(rev=None):
    out = {}
    for f, src in sources(rev):
        for m in re.finditer(r"struct (\w+)\s*:[^{]*Codable[^{]*\{", src):
            i = m.end(); depth = 1; j = i
            while depth and j < len(src):
                depth += {"{": 1, "}": -1}.get(src[j], 0); j += 1
            body = src[i:j]; fields = {}; d = 0
            for line in body.split("\n"):
                if d == 0 and "static" not in line and "{" not in line:
                    mm = re.match(r"\s*(var|let) (\w+)\s*(?::\s*([^=/{]+))?(=\s*[^/{]+)?\s*(//.*)?$", line)
                    if mm: fields[mm.group(2)] = {"type": (mm.group(3) or "").strip(), "default": bool(mm.group(4)), "let": mm.group(1) == "let"}
                d += line.count("{") - line.count("}")
            name = f"{os.path.basename(f)}:{m.group(1)}"
            out[name] = {"fields": fields, "custom": "init(from" in body or bool(re.search(r"extension\s+[\w.]*\b" + m.group(1) + r"\b[^{]*\{[^}]*init\(from", src, re.S))}
    return out

if sys.argv[1] == "snap":
    json.dump(structs(sys.argv[3] if len(sys.argv) > 3 else None), open(f".github/store-shapes/{sys.argv[2]}.json", "w"), indent=0, sort_keys=True)
    sys.exit(0)

now = structs(); bad = []
for snap in sorted(glob.glob(".github/store-shapes/*.json")):
    old = json.load(open(snap)); ver = os.path.basename(snap)[:-5]
    for k, s in now.items():
        if k not in old or s["custom"]: continue
        for n, f in s["fields"].items():
            if n in old[k]["fields"]: continue
            if f["type"].endswith("?") or (f["let"] and f["default"]): continue
            bad.append(f"{k}.{n} is new since {ver} and not optional: items saved by {ver} would not read")
for b in bad: print("SHAPE|", b)
sys.exit(1 if bad else 0)
