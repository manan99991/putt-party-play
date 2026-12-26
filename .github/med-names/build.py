#!/usr/bin/env python3
"""Builds Tenzy's on-phone medicine name list (med-names.json) for both phones.

  python3 .github/med-names/build.py            # from list.txt (brand|generic|strengths|forms), the checked-in list
  python3 .github/med-names/build.py --rxnorm   # adds every RxNorm brand and ingredient (needs rxnav.nlm.nih.gov)

RxNorm and FDA labelling are US public-domain data. The phone only ever reads the finished file: nothing a person
types is looked up anywhere (privacy label stays "Data Not Collected").

Each entry: {"n": name, "k": "b" (brand) | "g" (generic), "o": [its generic | its brands], "s": [strengths], "f": [forms]}
"""
import collections, json, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = [os.path.join(ROOT, "ios/HandyTools/med-names.json"), os.path.join(ROOT, "android/app/src/main/assets/med-names.json")]


def from_list():
    gen = collections.OrderedDict(); brd = collections.OrderedDict()
    for line in open(os.path.join(HERE, "list.txt"), encoding="utf-8"):
        line = line.strip()
        if not line or line.startswith("#"): continue
        b, g, s, f = [x.strip() for x in line.split("|")]
        ss = [x.strip() for x in s.split(",") if x.strip()]; ff = [x.strip() for x in f.split(",") if x.strip()]
        d = gen.setdefault(g.lower(), {"s": [], "f": [], "o": []})
        for x in ss:
            if x not in d["s"]: d["s"].append(x)
        for x in ff:
            if x not in d["f"]: d["f"].append(x)
        if b and b.lower() != g.lower():
            e = brd.setdefault(b, {"s": [], "f": [], "o": []})
            e["s"] += [x for x in ss if x not in e["s"]]; e["f"] += [x for x in ff if x not in e["f"]]
            if g.lower() not in e["o"]: e["o"].append(g.lower())
            if b not in d["o"]: d["o"].append(b)
    return gen, brd


def add_rxnorm(gen, brd):
    """Every RxNorm brand (BN) and ingredient (IN) that is in a current product; forms and strengths stay from the list."""
    import urllib.request
    def get(tty):
        with urllib.request.urlopen("https://rxnav.nlm.nih.gov/REST/allconcepts.json?tty=" + tty, timeout=120) as r:
            return json.load(r)["minConceptGroup"]["minConcept"]
    for c in get("IN"): gen.setdefault(c["name"].lower(), {"s": [], "f": [], "o": []})
    for c in get("BN"): brd.setdefault(c["name"], {"s": [], "f": [], "o": []})


def main():
    gen, brd = from_list()
    if "--rxnorm" in sys.argv: add_rxnorm(gen, brd)
    out = [{"n": n, "k": "g", "o": d["o"][:4], "s": d["s"][:10], "f": d["f"][:6]} for n, d in gen.items()]
    out += [{"n": n, "k": "b", "o": d["o"][:4], "s": d["s"][:10], "f": d["f"][:6]} for n, d in brd.items()]
    out.sort(key=lambda e: (e["n"].lower(), e["k"]))
    names = [e["n"].lower() for e in out]
    dup = [n for n, c in collections.Counter(names).items() if c > 1]
    if dup: sys.exit("same name twice: " + ", ".join(dup))
    text = ('{"source":"US labelling names, forms and strengths (RxNorm/FDA style, public domain). Built by .github/med-names/build.py",'
            '"names":[\n' + ",\n".join(json.dumps(e, separators=(",", ":"), ensure_ascii=False) for e in out) + "\n]}\n")
    json.loads(text)
    for p in OUT:
        with open(p, "w", encoding="utf-8") as fh: fh.write(text)
    print(f"{len(out)} names: {sum(e['k'] == 'b' for e in out)} brands, {sum(e['k'] == 'g' for e in out)} generics")


main()
