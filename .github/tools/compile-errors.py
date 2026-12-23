#!/usr/bin/env python3
"""One line per compile error, with its file and line, from either of Swift's two ways of printing them."""
import re, sys
seen, where, out = set(), "", []
for l in open(sys.argv[1], errors="replace"):
    l = l.rstrip("\n")
    m = re.match(r".*?([\w+]+\.swift):(\d+):\d+:? *(error: .*)?$", l.strip())
    if m and m.group(3): out.append(f"{m.group(1)}:{m.group(2)}: {m.group(3)}"); continue
    if m: where = f"{m.group(1)}:{m.group(2)}"; continue
    m = re.match(r"\s*(\d+) \| (.*)", l)
    if m: code = (m.group(1), m.group(2).strip()[:110]); last = code
    m = re.search(r"[`|]- error: (.*)", l)
    if m: out.append(f"{where.split(':')[0]}:{last[0]}: {m.group(1)}   <<{last[1]}>>" if where and "last" in dir() else f"? {m.group(1)}")
    elif re.match(r"^(error|ld|Undefined)", l): out.append(l[:300])
for o in out:
    if o not in seen: seen.add(o); print("::error::" + o)
