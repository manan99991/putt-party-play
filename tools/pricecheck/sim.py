"""Off-device copy of PriceBrain.parseSize (iOS) / PriceDeal (Android): reads a pack size the way shelves print it.

python3 tools/pricecheck/sim.py            -> scores corpus.json with the new reader
python3 tools/pricecheck/sim.py --old      -> the reader as it was before 10 Dec, for the before/after
"""
import json, os, re, sys

OZ, TROY = 28.3495, 31.1035
MASS = {"g": 1, "gr": 1, "gm": 1, "gms": 1, "grs": 1, "gram": 1, "grams": 1, "gramme": 1, "grammes": 1,
        "kg": 1000, "kgs": 1000, "kilo": 1000, "kilos": 1000, "kilogram": 1000, "kilograms": 1000, "kilogramme": 1000, "kilogrammes": 1000,
        "lb": 453.592, "lbs": 453.592, "pound": 453.592, "pounds": 453.592, "mg": 0.001}
VOL = {"ml": 1, "mls": 1, "milliliter": 1, "milliliters": 1, "millilitre": 1, "millilitres": 1, "l": 1000, "lt": 1000, "ltr": 1000, "ltrs": 1000,
       "liter": 1000, "liters": 1000, "litre": 1000, "litres": 1000, "cl": 10, "dl": 100, "floz": 29.5735, "pt": 473.176, "pint": 473.176,
       "pints": 473.176, "qt": 946.353, "quart": 946.353, "quarts": 946.353, "gal": 3785.41, "gallon": 3785.41, "gallons": 3785.41,
       "cup": 236.588, "cups": 236.588}
COUNT = {"ct", "count", "pk", "pack", "packs", "pc", "pcs", "piece", "pieces", "ea", "rolls", "roll", "sheets", "sheet", "bars", "bar",
         "tabs", "tablets", "tablet", "capsules", "caps", "pods", "pod", "eggs", "wipes", "diapers", "nappies", "bags", "teabags",
         "sachets", "cans", "bottles", "units", "loads", "softgels", "gummies", "packets", "pouches", "cartons", "boxes", "rolls"}
PACKWORDS = {"ct", "count", "pk", "pack", "packs", "cans", "bottles", "x"}


def old_parse(raw, troy=False):
    s = raw.lower().replace("fl oz", "floz").replace("fluid ounce", "floz")
    mult, rest = 1.0, s
    m = re.match(r"^\s*(\d+(?:\.\d+)?)\s*[x×]\s*(.+)$", s)
    if m:
        mult, rest = float(m.group(1)), m.group(2)
    m = re.search(r"(\d+(?:\.\d+)?)\s*([a-z.]+)", rest)
    if not m:
        return None
    n, unit = float(m.group(1)), m.group(2).strip(".")
    v = n * mult
    old_mass = {"g": 1, "gram": 1, "grams": 1, "kg": 1000, "kilo": 1000, "kilogram": 1000, "kgs": 1000, "lb": 453.592, "lbs": 453.592, "pound": 453.592, "pounds": 453.592}
    old_vol = {"ml": 1, "milliliter": 1, "millilitre": 1, "l": 1000, "liter": 1000, "litre": 1000, "cl": 10, "floz": 29.5735, "pt": 473.176, "pint": 473.176, "qt": 946.353, "quart": 946.353, "gal": 3785.41, "gallon": 3785.41, "cup": 236.588, "cups": 236.588}
    old_count = {"ct", "count", "pk", "pack", "packs", "pc", "pcs", "piece", "pieces", "ea", "each", "rolls", "roll", "sheets", "bars", "bar", "tabs", "capsules", "caps"}
    if unit in ("oz", "ozt", "toz", "ounce", "ounces"):
        return (v * (TROY if (troy or unit in ("ozt", "toz")) else OZ), "mass")
    if unit in old_mass: return (v * old_mass[unit], "mass")
    if unit in old_vol: return (v * old_vol[unit], "volume")
    if unit in old_count: return (v, "count")
    return None


def num(t):
    t = t.replace(",", ".")
    if "/" in t:
        a, b = t.split("/")
        return float(a) / float(b)
    return float(t)


def parse(raw, troy=False):
    """Every quantity+unit in the text, then: a pack count times one item's size; a weight in two parts (2 lb 4 oz);
    "= 48 regular rolls" over "12 mega rolls"; otherwise the first size printed."""
    s = " " + raw.lower() + " "
    s = s.replace("×", "x")
    s = re.sub(r"fl\.? ?oz\.?|fluid ounces?|fluid oz", " floz ", s)
    s = re.sub(r"(\d),(\d)", r"\1.\2", s)                     # 0,33 l
    s = re.sub(r"\b(a |one )?dozen\b", " 12 ct ", s)
    s = re.sub(r"\bhalf (a )?(?=gal|lit|lb|pound|kilo|kg|pint)", " 0.5 ", s)
    s = re.sub(r"(\d)\s+12 ct", lambda m: m.group(1) + " x 12 ct", s)   # "2 dozen" -> 2 x 12
    s = re.sub(r"(\d)(\s+(mega|double|triple|regular|super|jumbo|giant|huge|large|big|family|xl|club|ultra))+\s+", r"\1 ", s)  # 12 mega rolls
    troy = troy or "troy" in s
    q = r"(\d+(?:\.\d+)?(?:/\d+)?)"
    items = []  # (pos, value, base, unit)
    for m in re.finditer(q + r"\s*-?\s*([a-z]+)\.?(?![a-z])", s):
        n, unit = num(m.group(1)), m.group(2)
        if unit in ("oz", "ozt", "toz", "ounce", "ounces"):
            items.append((m.start(), n * (TROY if (troy or unit in ("ozt", "toz")) else OZ), "mass", unit))
        elif unit in MASS:
            items.append((m.start(), n * MASS[unit], "mass", unit))
        elif unit in VOL:
            items.append((m.start(), n * VOL[unit], "volume", unit))
        elif unit in COUNT:
            items.append((m.start(), n, "count", unit))
    # "2 x 150 g", "pack of 3, 100 g each", "12 pack 12 oz", "24 ct 16.9 floz"
    mult = None
    m = re.search(q + r"\s*x\s*" + q + r"\s*[a-z]", s)
    if m:
        mult = num(m.group(1))
        first_measure = next((i for i in items if i[0] >= m.start(2) and i[2] != "count"), None) or next((i for i in items if i[0] >= m.start(2)), None)
        if first_measure:
            return (first_measure[1] * mult, first_measure[2])
    m = re.search(r"(?:pack|case|box|set|tray) of " + q, s) or re.search(r"(?:^| )" + q + r" ?-? ?(?:pk|pack|ct|count|cans|bottles|pouches)\b(?! ?=)", s)
    measures = [i for i in items if i[2] != "count"]
    if m and measures:
        after = [i for i in measures if i[0] > m.start()] or measures
        return (after[0][1] * num(m.group(1)), after[0][2])
    if not items:
        return None
    # 2 lb 4 oz
    if len(items) >= 2 and items[0][3] in ("lb", "lbs", "pound", "pounds") and items[1][3] in ("oz", "ounce", "ounces") and items[1][0] - items[0][0] < 12:
        return (items[0][1] + items[1][1], "mass")
    # 12 mega rolls = 48 regular rolls
    eq = s.find("=")
    if eq > 0:
        after = [i for i in items if i[0] > eq and i[2] == items[0][2]]
        if after:
            return (after[0][1], after[0][2])
    if measures:
        return (measures[0][1], measures[0][2])
    # "Size 4 diapers 44 ct": the pack's own count word beats a number in the name
    counted = [i for i in items if i[3] in ("ct", "count", "pk", "pack", "packs")]
    return ((counted or items)[0][1], "count")


if __name__ == "__main__":
    old = "--old" in sys.argv
    f = parse if not old else old_parse
    cases = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "corpus.json")))["cases"]
    good = 0
    for raw, qty, base, src in cases:
        got = f(raw)
        ok = (got is None and qty is None) or (got is not None and qty is not None and got[1] == base and abs(got[0] - qty) <= max(0.6, qty * 0.01))
        good += ok
        if not ok:
            print("MISS", repr(raw), "want", qty, base, "got", got)
    print(f"{good}/{len(cases)}")


def price(raw):
    """What one item costs, from how people type or tags print it: $3.49, 3,49 €, 1.299,00, 99¢, "2 for $5", "3/$10"."""
    s = raw.lower().replace(" ", "")
    m = re.search(r"(\d+)(?:for|/)[$€£₹]?(\d+(?:[.,]\d{1,2})?)", s)
    if m and int(m.group(1)) > 1 and ("for" in s or "$" in s or "€" in s or "£" in s):
        return round(money(m.group(2)) / int(m.group(1)), 4)
    m = re.search(r"(\d+)(?:¢|c\b|cents?)", s)
    if m and not re.search(r"\d[.,]\d", s):
        return int(m.group(1)) / 100
    m = re.search(r"\d[\d.,]*", s)
    return money(m.group(0)) if m else None


def money(t):
    t = t.strip(".,")
    if "," in t and "." in t:
        t = t.replace(",", "") if t.rfind(".") > t.rfind(",") else t.replace(".", "").replace(",", ".")
    elif "," in t:
        head, tail = t.rsplit(",", 1)
        t = (head.replace(",", "") + "." + tail) if len(tail) <= 2 else t.replace(",", "")
    elif t.count(".") > 1:
        head, tail = t.rsplit(".", 1)
        t = head.replace(".", "") + ("." + tail if len(tail) <= 2 else tail)
    try:
        return float(t)
    except ValueError:
        return None


PRICE_CASES = [("3.49", 3.49), ("$3.49", 3.49), ("3,49", 3.49), ("3,49 €", 3.49), ("€1,99", 1.99), ("1.299,00", 1299.0), ("1,299.00", 1299.0),
               ("99¢", 0.99), ("99c", 0.99), ("2 for $5", 2.5), ("3/$10", 3.3333), ("£2", 2.0), ("₹120", 120.0), ("12", 12.0), ("1,200", 1200.0),
               ("$0.89", 0.89), ("2 for 5.00", 2.5), ("", None), ("abc", None), ("10.", 10.0)]


PRICE_TOKEN = re.compile(r"\d+\s?(?:for|/)\s?[$€£₹]\s?\d+(?:[.,]\d{1,2})?|\d+\s?for\s?\d+[.,]\d{2}|[$€£₹]\s?\d[\d.,]*|\d[\d.,]*\s?(?:[€£¢]|cents?\b)|\d+[.,]\d{2}\b(?!\s*[a-z%])", re.I)
UNIT_AFTER = re.compile(r"^\s*(?:/|per\b|each\b|ea\b)\s*(?:100\s?)?(?:fl\.?\s?oz|oz|ounce|lb|pound|kg|kilo|g\b|gram|ml|l\b|litre|liter|ct|count|each|ea\b|sheet|roll|unit)?", re.I)


UNIT_ALT = "fl\\.? ?oz|oz|ounces?|lbs?|pounds?|kgs?|kilo(?:gram)?(?:me)?s?|g|gr|gms?|grams?|grammes?|ml|mls|millilit(?:er|re)s?|l|lt|ltrs?|lit(?:er|re)s?|cl|gal(?:lons?)?|qt|quarts?|pints?|ct|count|pk|packs?|pcs?|pieces?|rolls?|sheets?|tabs|tablets|capsules|pods|eggs|wipes|diapers|bags|cans|bottles"
SIZE_WORDS = r"(?:(?:pack|case|box) of \d+\s*)?(?:\d+(?:[.,]\d+)?\s*[x×]\s*)?\d+(?:[.,/]\d+)?\s*-?\s*(?:(?:mega|double|family|regular|large)\s+)*(?:" + UNIT_ALT + r")\b\.?"


def extract(text):
    """(name, price, size) rows from a shelf photo or listing. Unit prices ("15.6¢ per ounce", "£0.21 per 100g", "2,58 €/kg")
    are skipped; each item price takes the nearest size, above or below; a "$9.99 /lb" with no size is the price of a pound."""
    lines = [l.strip() for l in text.split("\n")]
    prices, sizes = [], {}
    for i, line in enumerate(lines):
        low = line.lower()
        if parse(line) is not None and not re.fullmatch(r"[\s$€£¢\d.,/]*(?:per|/).*", low):
            sizes[i] = line
        for m in PRICE_TOKEN.finditer(line):
            tail = line[m.end():]
            prev = lines[i - 1].lower() if i else ""
            nxt = lines[i + 1].lower() if i + 1 < len(lines) else ""
            per_weight = re.match(r"^\s*(?:/|per)\s*(lb|pound|kg|kilo)\b", tail, re.I)
            unitish = (UNIT_AFTER.match(tail) and tail.strip() != "") or "unit price" in prev or "unit price" in low or nxt.startswith("per ")
            if per_weight and not any(abs(j - i) <= 2 for j in sizes) :
                prices.append((i, price(m.group(0)), "1 lb" if per_weight.group(1).lower() in ("lb", "pound") else "1 kg"))
            elif not unitish:
                prices.append((i, price(m.group(0)), None))
            break   # one item price per line
    used, out = set(), []
    for i, pr, own in prices:
        if pr is None or pr <= 0:
            continue
        if own:
            size, at = own, i
        else:
            cands = [j for j in sizes if j not in used and abs(j - i) <= 4]
            if not cands:
                continue
            above = [j for j in cands if j <= i]
            at = max(above) if above else min(cands)     # a listing puts the size above its price; a US tag may put it below
            used.add(at); size = sizes[at]
        name = re.sub(r"\s+", " ", lines[at] if own is None else lines[i])
        name = PRICE_TOKEN.sub("", name)
        name = re.sub(SIZE_WORDS, " ", name, flags=re.I)
        name = re.sub(r"\s+", " ", name).strip(" -•·|,/()=")
        if name.count("(") > name.count(")"):
            name += ")"
        if own is not None:
            name = re.sub(r"/\s*(lb|kg)\b", "", name, flags=re.I).strip()
        if sum(c.isalpha() for c in re.sub(r"\d+(\.\d+)?\s*[a-z]+", "", name.lower())) < 3:
            above = [lines[j] for j in range(at - 1, max(-1, at - 3), -1) if lines[j] and parse(lines[j]) is None and not PRICE_TOKEN.search(lines[j]) and "unit price" not in lines[j].lower() and not lines[j].lower().startswith("per ")]
            name = above[0] if above else name
        out.append((name, pr, size))
    return out


def score_shelves():
    data = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "shelves.json")))["cases"]
    good = 0
    for c in data:
        got = extract(c["text"])
        ok = len(got) == len(c["want"])
        for (n, p, sz), (wp, wq, wb) in zip(got, c["want"]):
            ps = parse(sz)
            ok = ok and abs(p - wp) < 0.01 and ps is not None and ps[1] == wb and abs(ps[0] - wq) <= max(0.6, wq * 0.01)
        good += ok
        if not ok:
            print("MISS", c["name"], got)
    print(f"shelves {good}/{len(data)}")
