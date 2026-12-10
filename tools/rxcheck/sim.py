"""Off-device copy of RxLabel.swift: a pharmacy label's text -> what to fill in Medicine Reminders.

python3 tools/rxcheck/sim.py [corpus.json]
Rules: only what is printed is used; an "as needed" medicine gets no fixed reminders; the sig is kept word for word in
the note so the person checks it against the bottle.
"""
import json, os, re, sys

NUM = {"one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "half": 0.5, "once": 1, "twice": 2, "thrice": 3}
FORMS = {"tablet": "tablet", "tablets": "tablet", "tab": "tablet", "tabs": "tablet", "capsule": "capsule", "capsules": "capsule",
         "cap": "capsule", "caps": "capsule", "puff": "puff", "puffs": "puff", "drop": "drop", "drops": "drop", "ml": "ml",
         "spray": "spray", "sprays": "spray", "patch": "patch", "softgel": "softgel", "softgels": "softgel", "lozenge": "lozenge",
         "teaspoon": "teaspoon", "teaspoonful": "teaspoon", "tsp": "teaspoon", "pill": "pill", "pills": "pill", "unit": "unit",
         "units": "unit", "sachet": "sachet", "suppository": "suppository", "application": "application"}
VERBS = r"(?:take|give|inhale|instill|apply|use|place|insert|dissolve|chew|inject|spray)"


def hm(s):
    h, m = s.split(":")
    return int(h), int(m)


def read(text):
    lines = [l.strip() for l in text.split("\n") if l.strip()]
    low_all = " ".join(lines).lower()
    # The directions: the line(s) that start with a dosing verb; a wrapped label continues on the next line.
    sig = None
    for i, l in enumerate(lines):
        if re.match(VERBS + r"\b", l, re.I):
            sig = l
            if i + 1 < len(lines) and re.match(r"(?i)(and|then|with|for|as|at|every|in|on|before|after|until|daily|twice|times)\b", lines[i + 1]):
                sig += " " + lines[i + 1]
            break
    if sig is None:
        return None
    s = " " + sig.lower().replace("-", " ") + " "
    s = re.sub(r"\bpo\b", "by mouth", s)
    for a, b in [(r"\bq\.?d\.?\b", "once daily"), (r"\bb\.?i\.?d\.?\b", "twice daily"), (r"\bt\.?i\.?d\.?\b", "three times daily"),
                 (r"\bq\.?i\.?d\.?\b", "four times daily"), (r"\bq\.?h\.?s\.?\b", "at bedtime"), (r"\bp\.?r\.?n\.?\b", "as needed"),
                 (r"\bq\s?(\d+)\s?h\b", r"every \1 hours"), (r"\bq\.?a\.?m\.?\b", "every morning"), (r"\bq\.?p\.?m\.?\b", "every evening")]:
        s = re.sub(a, b, s)

    # Name: the line with a strength (10 MG, 50 MCG, 400MG/5ML, 0.005%), drug words before it.
    name = None
    for l in lines:
        m = re.search(r"(?i)^([a-z][a-z0-9 \-]*?)\s*(\d+(?:\.\d+)?\s?(?:mg|mcg|g|ml|%|iu|units?)(?:\s?/\s?\d+(?:\.\d+)?\s?ml)?)(?![a-z0-9])", l)
        if m and not re.match(VERBS, l, re.I) and len(m.group(1).strip()) >= 3 and not re.search(r"(?i)\b(qty|rx|refill|dr)\b", m.group(1)):
            words = [w for w in m.group(1).split() if w.lower() not in ("hfa",)] or m.group(1).split()
            words = m.group(1).split()
            drug = " ".join(w.upper() if len(w) <= 3 and w.isupper() and w.lower() not in ("tab", "cap") else w.capitalize() for w in words)
            strength = re.sub(r"(?i)(\d)\s?(mg|mcg|g|ml|iu|units?)\b(?!\s?/)", lambda x: x.group(1) + " " + x.group(2).lower(), m.group(2))
            if "/" in strength:
                strength = strength.lower().replace(" ", "")
            name = (drug + " " + strength).strip()
            break
    if name is None:
        return None

    # Dose: number + form ("1 tablet", "2 puffs", "5 ml", "1/2 tablet", "ONE capsule").
    dose, per = None, None
    m = re.search(r"\b(\d+(?:\.\d+)?|\d/\d|one|two|three|four|half)\s*(?:a\s)?(" + "|".join(sorted(FORMS, key=len, reverse=True)) + r")\b", s)
    if m:
        n = m.group(1)
        val = NUM.get(n, None)
        if val is None:
            val = eval_frac(n)
        form = FORMS[m.group(2)]
        shown = n if re.match(r"\d", n) else (str(int(val)) if val == int(val) else "1/2")
        plural = form + ("s" if val > 1 and form not in ("ml",) else "")
        dose = f"{shown} {plural}"
        per = int(val) if val == int(val) and form in ("tablet", "capsule", "softgel", "pill", "lozenge", "patch", "suppository", "sachet") else None

    as_needed = bool(re.search(r"\b(as needed|when required|if needed|as required|when needed)\b", s))
    note_bits = []
    for k in ["with food", "with meals", "on an empty stomach", "with water", "with a full glass of water", "before breakfast", "after meals", "before meals"]:
        if k in s:
            note_bits.append(k)
    days = None
    m = re.search(r"\bfor (\d+) days?\b", s)
    if m:
        days = int(m.group(1))

    # How often.
    pattern, times, every, weekday_count = "daily", None, None, None
    m = re.search(r"\bevery (\d+)(?: to \d+)? hours?\b", s)
    if m:
        every = int(m.group(1))
    count = None
    m = re.search(r"\b(once|twice|thrice|one|two|three|four|five|six|\d) (?:times? )?(?:a |per |each )?(day|daily)\b", s) or re.search(r"\b(once|twice|one|two|three|four|\d) times? daily\b", s)
    if m:
        count = NUM.get(m.group(1)) or int(m.group(1))
    elif re.search(r"\b(daily|every day|each day|a day)\b", s):
        count = 1
    weekly = re.search(r"\b(once (a|per|each) week|weekly|every week)\b", s)
    bedtime = re.search(r"\b(at bedtime|at night|before bed|every night|nightly)\b", s)
    morning = re.search(r"\b(every morning|in the morning|each morning|before breakfast|with breakfast)\b", s)
    evening = re.search(r"\b(every evening|in the evening|each evening|with dinner|with supper)\b", s)

    if as_needed:
        return {"name": name, "dose": dose, "asNeeded": True, "supply": supply(low_all, per, dose), "perDose": per, "days": days,
                "note": ", ".join(note_bits), "sig": sig.strip()}
    if weekly:
        pattern, times, weekday_count = "weekdays", ["08:00"], 1
    elif every and not count:
        pattern = "everyHours"
        # Round the clock as the label says: every 8 hours is 6 am, 2 pm, 10 pm; every 6 hours is midnight, 6, noon, 6.
        first = {12: 8, 8: 6, 6: 0}.get(every, 8)
        last = {12: 20, 8: 22, 6: 18}.get(every, 22)
        times = [f"{h:02d}:00" for h in range(first, last + 1, every)]
    elif count is None and not (bedtime or morning or evening):
        times = None          # "Take as directed": no times printed, so none are made up
    else:
        c = count or 1
        if c == 1:
            t = "21:00" if bedtime else "07:30" if "before breakfast" in s else "18:00" if evening else "08:00"
            times = [t]
        elif c == 2:
            times = ["08:00", "18:00"] if ("with meals" in s or "with food" in s) else ["08:00", "20:00"]
        elif c == 3:
            times = ["08:00", "13:00", "18:00"] if ("with meals" in s) else ["08:00", "14:00", "20:00"]
        else:
            times = ["08:00", "12:00", "16:00", "20:00"][:c] if c <= 4 else [f"{8 + i * (14 // (c - 1)):02d}:00" for i in range(c)]
    return {"name": name, "dose": dose, "asNeeded": False, "pattern": pattern, "times": times, "everyHours": every if pattern == "everyHours" else None,
            "weekdayCount": weekday_count, "days": days, "supply": supply(low_all, per, dose), "perDose": per, "note": ", ".join(note_bits), "sig": sig.strip()}


def eval_frac(n):
    if "/" in n:
        a, b = n.split("/")
        return float(a) / float(b)
    return float(n)


def supply(low, per, dose):
    """The count in the bottle, only for whole tablets or capsules ("QTY: 30", "#90", "Qty 30 cap"); never ml or inhalers."""
    if per is None:
        return None
    m = re.search(r"(?:\bqty\b\.?:?\s*|(?<!rx)#)(\d{1,4})\b(?!\s*(?:ml|g|inhaler|bottle|tube))", low) or re.search(r"\bquantity:?\s*(\d{1,4})\b", low)
    return int(m.group(1)) if m else None


def check(c):
    got, want = read(c["text"]), c["want"]
    if want is None:
        return got is None, got
    if got is None:
        return False, got
    for k, v in want.items():
        if k == "note":
            if v not in (got.get("note") or ""):
                return False, got
        elif got.get(k) != v:
            return False, got
    return True, got


if __name__ == "__main__":
    here = os.path.dirname(os.path.abspath(__file__))
    cases = json.load(open(os.path.join(here, sys.argv[1] if len(sys.argv) > 1 else "corpus.json")))["cases"]
    good = 0
    for c in cases:
        ok, got = check(c)
        good += ok
        if not ok:
            print("MISS", c["id"], "\n  want", c["want"], "\n  got ", {k: v for k, v in (got or {}).items() if k != "sig"})
    print(f"{good}/{len(cases)}")
