#!/usr/bin/env python3
"""Real photos for the output audit, from Wikimedia Commons categories (freely licensed), N per label.
Usage: fetch-real.py OUT_DIR [N]   ->  OUT_DIR/<label>/<n>.jpg + OUT_DIR/real.tsv (file, label, source page)"""
import json, os, sys, time, urllib.error, urllib.parse, urllib.request

out, n = sys.argv[1], int(sys.argv[2]) if len(sys.argv) > 2 else 12
UA = {"User-Agent": "TenzyBugHunt/1.0 (test fixtures; github.com/manan99991/putt-party-play)"}
SETS = {  # label: Commons categories (the label is the right answer a person expects)
    "person-sari": ["Women_wearing_saris", "Saris_in_India"],
    "person-portrait": ["Portrait_photographs_of_women", "Portrait_photographs_of_men"],
    "tree": ["Quercus_robur_(trees)", "Acer_saccharum_(trees)", "Ficus_benghalensis_(trees)", "Mangifera_indica_(trees)"],
    "houseplant": ["Monstera_deliciosa", "Ficus_elastica", "Sansevieria_trifasciata"],
    "flower": ["Rosa_(flowers)", "Helianthus_annuus_(flowers)", "Tulipa_(flowers)"],
    "dog": ["Golden_Retrievers", "Labrador_Retrievers", "German_Shepherd_Dogs"],
    "cat": ["Domestic_cats_in_Germany"],
    "food": ["Biryani", "Pizza", "Dosa"],
    "table": ["Tables_(information)", "Spreadsheets"],
    "no-table": ["Beaches_of_Goa", "Living_rooms", "Street_scenes_in_Mumbai"],
    "receipt": ["Receipts"],
    "document": ["Letters_(correspondence)"],
}
def fetch(u):
    for t in range(4):
        try: time.sleep(2.5); return urllib.request.urlopen(urllib.request.Request(u, headers=UA), timeout=60).read()
        except urllib.error.HTTPError as e:
            if e.code != 429 or t == 3: raise
            time.sleep(20 * (t + 1))
def get(u): return json.loads(fetch(u))
tsv = open(os.path.join(out, "real.tsv"), "w")
rows = []
for label, cats in SETS.items():
    os.makedirs(os.path.join(out, label), exist_ok=True); got = 0
    for c in cats:
        if got >= n: break
        q = {"action": "query", "format": "json", "generator": "categorymembers", "gcmtitle": "Category:" + c, "gcmtype": "file", "gcmlimit": "20",
             "prop": "imageinfo", "iiprop": "url|mime", "iiurlwidth": "1200"}
        try: pages = get("https://commons.wikimedia.org/w/api.php?" + urllib.parse.urlencode(q)).get("query", {}).get("pages", {})
        except Exception as e: print("REAL| category failed", c, e); continue
        for p in pages.values():
            ii = (p.get("imageinfo") or [{}])[0]
            if got >= n or ii.get("mime") not in ("image/jpeg", "image/png"): continue
            try:
                d = fetch(ii["thumburl"])
                f = f"{label}/{got:02d}.jpg"; open(os.path.join(out, f), "wb").write(d); rows.append((f, label, ii.get("descriptionurl", ""))); tsv.write("\t".join(rows[-1]) + "\n"); tsv.flush(); got += 1
            except Exception as e: print("REAL| skip", p.get("title"), e)
    print(f"REAL| {label}: {got}", flush=True)
tsv.close()
