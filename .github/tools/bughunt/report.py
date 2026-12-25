#!/usr/bin/env python3
"""Turns BUGHUNT| lines from any number of logs into the short failure list (markdown) + findings.json.
Usage: report.py OUT.md LOG [LOG...]   Same rows from the iPhone and Android hunts."""
import collections, json, sys

out, logs = sys.argv[1], sys.argv[2:]
fails, sums = [], []
for p in logs:
    try: lines = open(p, errors="ignore").read().splitlines()
    except OSError: continue
    for l in lines:
        i = l.find("BUGHUNT|")
        if i < 0: continue
        row = l[i:].rstrip(); shot = ""
        if "|shot=" in row: row, shot = row.rsplit("|shot=", 1)
        f = row.split("|", 4)
        if len(f) >= 5 and f[1] == "FAIL": fails.append({"class": f[2], "where": f[3], "why": f[4], "shot": shot})
        elif len(f) >= 4 and f[1] == "SUM": sums.append("|".join(f[2:]))
seen, uniq = set(), []
for x in fails:
    k = (x["class"], x["where"], x["why"])
    if k not in seen: seen.add(k); uniq.append(x)
by = collections.OrderedDict()
for x in uniq: by.setdefault(x["class"], []).append(x)
md = ["# Bug hunt findings", "", f"{len(uniq)} findings in {len(by)} classes." if uniq else "No findings.", ""]
md += [f"- {s}" for s in sums]
for c, xs in sorted(by.items(), key=lambda kv: -len(kv[1])):
    md += ["", f"## {c} ({len(xs)})"]
    for x in xs[:25]: md.append(f"- **{x['where']}** — {x['why']}" + (f" (screenshot `{x['shot']}`)" if x["shot"] else ""))
    if len(xs) > 25: md.append(f"- …and {len(xs) - 25} more in findings.json")
open(out, "w").write("\n".join(md) + "\n")
json.dump(uniq, open(out.rsplit(".", 1)[0] + ".json", "w"), indent=1, ensure_ascii=False)
print("\n".join(md[:60]))
