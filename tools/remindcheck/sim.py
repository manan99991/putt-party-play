"""Off-device copy of ReminderWords.swift / ReminderWords.kt, so every way people say a reminder is scored in seconds.

Run: python3 tools/remindcheck/sim.py   (prints the misses in corpus.json)
Keep it in step with the Swift and Kotlin readers: a change here that isn't made there proves nothing.
"""
import json, re, sys, os
from datetime import datetime, timedelta

DAYS = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"]
MONTHS = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
WD = r"(sun|mon|tues?|wed(nes)?|thu(rs)?|fri|sat(ur)?)"
NUMW = {"one": 1, "two": 2, "three": 3, "four": 4, "five": 5, "six": 6, "seven": 7, "eight": 8, "nine": 9, "ten": 10,
        "eleven": 11, "twelve": 12, "fifteen": 15, "twenty": 20, "thirty": 30, "forty": 40, "forty five": 45, "forty-five": 45}


def is_reminder(text):
    s = " " + text.lower().replace("’", "'") + " "
    return any(k in s for k in [" remind me", " reminder to", " reminder for", " reminder about", " set a reminder", " set reminder",
                                " don't let me forget", " dont let me forget", " remind us", " ping me", " nudge me", " i need a reminder"])


def first(p, s):
    m = re.search(p, s)
    return m.group(0) if m else None


def day_number(w):
    for i, n in enumerate(DAYS):
        if w.startswith(n[:3]):
            return i + 1  # Sunday = 1, like Calendar.weekday
    return None


def weekday(d):  # Calendar.weekday: Sunday 1 … Saturday 7
    return (d.weekday() + 1) % 7 + 1


def at(d, h, m):
    return d.replace(hour=h, minute=m, second=0, microsecond=0)


def parse(text, now):
    if not is_reminder(text):
        return None
    said = " " + text.replace("’", "'") + " "
    said = re.sub(r"[!?,;]", " ", said)
    said = re.sub(r"\.(?!\d)", " ", said)          # "7.30" keeps its dot; a full stop goes
    said = re.sub(r"(\d)(st|nd|rd|th)\b", r"\1", said, flags=re.I)  # "the 15th" -> "the 15"
    for w, n in sorted(NUMW.items(), key=lambda x: -len(x[0])):
        said = re.sub(r"(?i)\b(in|at|for) " + w + r"\b", lambda m: m.group(1) + " " + str(n), said)
    said = re.sub(r"(?i)\bo'? ?clock\b", " ", said)
    s = said.lower()
    cut = []

    # repeats
    days = []
    repeats = False
    m = first(r" (every|each) (week ?days?|weekday)s? ", s) or first(r" (on )?weekdays ", s)
    if m:
        repeats, days = True, [2, 3, 4, 5, 6]; cut.append(m)
    elif (m := first(r" (every|each|on) weekends? ", s)):
        repeats, days = True, [1, 7]; cut.append(m)
    elif (m := first(r" (every|each) (" + WD + r"(day)?s?( and |, ?| & )?)+", s)):
        repeats = True; cut.append(m)
        days = [n for w in re.split(r"[^a-z]+", m) if w and w not in ("every", "each", "and") and (n := day_number(w))]
    elif (m := first(r" on (" + WD + r"days( and |, ?| & )?)+", s)):
        repeats = True; cut.append(m)
        days = [n for w in re.split(r"[^a-z]+", m) if w and w not in ("on", "and") and (n := day_number(w))]
    elif (m := first(r" (every|each) (day|morning|evening|night|afternoon) ", s) or first(r" daily ", s) or first(r" every single day ", s)):
        repeats = True; cut.append(m)

    # in N minutes / hours / days / weeks
    exact = None
    days_ahead = None
    if (m := first(r" in (an?|one|\d+|a few|a couple of|a couple) ?(half an? )?(minutes?|mins?|hours?|hrs?) ", s)):
        cut.append(m)
        ws = m.split()
        n = float(ws[1]) if len(ws) > 1 and ws[1].isdigit() else (3 if "few" in m else 2 if "couple" in m else 1)
        secs = n * 3600 if ("hour" in m or "hr" in m) else n * 60
        exact = now + timedelta(seconds=1800 if "half an hour" in m else secs)
    elif (m := first(r" in half an hour ", s)):
        cut.append(m); exact = now + timedelta(seconds=1800)
    elif (m := first(r" in (an?|one|\d+|a few|a couple of|a couple) (days?|weeks?) ", s)):
        cut.append(m)
        ws = m.split()
        n = int(ws[1]) if ws[1].isdigit() else (3 if "few" in m else 2 if "couple" in m else 1)
        days_ahead = n * (7 if "week" in m else 1)
    elif (m := first(r" (the )?day after tomorrow ", s)):
        cut.append(m); days_ahead = 2

    # the clock
    hour, minute, mer = None, 0, None
    if (m := first(r" (at )?(quarter|half) (past|after|to) (\d{1,2}) ?(am|pm)? ", s)):
        cut.append(m)
        h = int(re.search(r"\d+", m).group(0))
        q = 15 if "quarter" in m else 30
        if " to " in m:
            h, minute = (h - 1) % 12 or 12, 60 - q
        else:
            minute = q
        hour = h
        mer = "pm" if "pm" in m else "am" if "am" in m else None
    elif (m := first(r" (at|by|around) (\d{1,2})([:.](\d{2}))? ?(am|pm|a m|p m)? ", s) or first(r" (\d{1,2})([:.](\d{2}))? ?(am|pm) ", s)
          or first(r" (\d{1,2})[:](\d{2}) ", s)):
        cut.append(m)
        ds = re.findall(r"\d+", m)
        hour = int(ds[0])
        if len(ds) > 1:
            minute = int(ds[1])
        mer = "pm" if ("pm" in m or "p m" in m) else "am" if ("am" in m or "a m" in m) else None
    elif (m := first(r" (at )?(noon|midday|lunchtime|lunch time) ", s)):
        cut.append(m); hour = 12
    elif (m := first(r" at midnight ", s)):
        cut.append(m); hour = 0

    # which day, for a one-off
    day_offset = None
    on_weekday = None
    on_date = None
    if (m := first(r" tomorrow ", s)):
        cut.append(m); day_offset = 1
    elif (m := first(r" (today|tonight) ", s)):
        if m not in cut: cut.append(m)
        day_offset = 0
    elif (m := first(r" (on )?(the )?(\d{1,2}) (of )?(" + "|".join(MONTHS) + r")[a-z]* ", s)):
        cut.append(m)
        dd = int(re.search(r"\d+", m).group(0)); mon = [i for i, x in enumerate(MONTHS) if re.search(r" " + x, m)][0] + 1
        on_date = (mon, dd)
    elif (m := first(r" (on )?(" + "|".join(MONTHS) + r")[a-z]* (the )?(\d{1,2}) ", s)):
        cut.append(m)
        dd = int(re.findall(r"\d+", m)[0]); mon = [i for i, x in enumerate(MONTHS) if re.search(r" " + x, m)][0] + 1
        on_date = (mon, dd)
    elif (m := first(r" on the (\d{1,2}) ", s)):
        cut.append(m)
        on_date = (None, int(re.search(r"\d+", m).group(0)))
    elif not repeats and (m := first(r" (on |next |this |coming )?" + WD + r"day ", s)):
        cut.append(m)
        on_weekday = next((n for w in m.split() if (n := day_number(w))), None)
        if m.strip().startswith("next") and on_weekday:
            on_weekday = (on_weekday, "next")
    elif (m := first(r" (next week|next monday) ", s)):
        cut.append(m); on_weekday = (2, "nextweek")
    elif (m := first(r" (this |on the |at the )?weekend ", s)):
        cut.append(m); on_weekday = 7

    # parts of the day
    part = None
    for words, p in [(" tonight ", "night"), (" this evening ", "evening"), (" in the evening ", "evening"), (" every evening ", "evening"),
                     (" this morning ", "morning"), (" in the morning ", "morning"), (" every morning ", "morning"),
                     (" first thing ", "first"), (" when i wake up ", "first"),
                     (" this afternoon ", "afternoon"), (" in the afternoon ", "afternoon"), (" every afternoon ", "afternoon"),
                     (" every night ", "night"), (" at night ", "night"), (" before bed ", "bed"), (" at bedtime ", "bed"), (" before i go to bed ", "bed"),
                     (" after work ", "afterwork"), (" after lunch ", "afterlunch"),
                     (" after dinner ", "afterdinner"),
                     (" tomorrow morning ", "morning"), (" tomorrow afternoon ", "afternoon"), (" tomorrow evening ", "evening"),
                     (" tomorrow night ", "night")]:
        if words in s:
            part = p
            if words not in cut: cut.append(words)
            break
    if part is None and (m := first(r" (at |by )?(the )?end of (the )?(work ?)?day ", s)):
        part = "eod"; cut.append(m)
    if part is None and (m := first(r" (on |next |this |every |each )?" + WD + r"day (morning|afternoon|evening|night) ", s)):
        part = m.split()[-1]; cut.append(m)
    if hour is not None:
        h = hour
        if mer == "pm" and h < 12: h += 12
        elif mer == "am" and h == 12: h = 0
        elif mer is None and 1 <= h <= 11:
            if part in ("evening", "night", "afternoon", "bed", "afterwork", "afterdinner"): h += 12
            elif part not in ("morning", "first"):
                if h <= 6: h += 12
                elif not repeats and exact is None and (day_offset or 0) == 0 and on_weekday is None and on_date is None and days_ahead is None:
                    if at(now, h, minute) <= now < at(now, h + 12, minute): h += 12
        hour = min(23, h)
    elif part is not None:
        hour = {"morning": 8, "afternoon": 15, "evening": 19, "night": 21, "first": 7, "bed": 21, "afterwork": 17, "eod": 17,
                "afterlunch": 13, "afterdinner": 19}[part]
        if part == "bed": minute = 30

    # what to be reminded of
    what = said
    for c in sorted(cut, key=len, reverse=True):
        what = re.sub(re.escape(c), " ", what, flags=re.I)
    for lead in [" please ", " can you ", " could you ", " hey tenzy ", " tenzy ", " hey "]:
        what = re.sub(re.escape(lead), " ", what, flags=re.I)
    what = re.sub(r" +", " ", what)
    for intro in [r"^ ?(can you |could you |please )?(set (a|me a|up a) |i need a |create a |add a )?reminder (to|for|about|that) ",
                  r"^ ?(set (a|me a) )?reminder ",
                  r"^ ?(don'?t let me forget) (to |about )?", r"^ ?make sure i ",
                  r"^ ?(remind|ping|nudge|alert) (me|us) (to|about|that|of|i need to|i have to|we need to|i should|i must|i gotta) ",
                  r"^ ?(remind|ping|nudge|alert) (me|us) ", r" (and )?remind me (to|about|that|of) ", r" (and )?remind me "]:
        what = re.sub(intro, " ", what, flags=re.I)
    what = re.sub(r"^ ?(to|about|that) ", " ", what, flags=re.I)
    what = re.sub(r" (at|on|in|by|for|around)$", "", what.rstrip(), flags=re.I)
    what = re.sub(r" +", " ", what).strip()
    if not what:
        what = "Reminder"
    what = what[0].upper() + what[1:]

    r = {"text": what, "once": True, "at": None, "days": None, "hour": None, "minute": None}
    if exact is not None:
        r["at"] = exact.replace(second=0, microsecond=0) if False else exact
        r["hour"], r["minute"] = exact.hour, exact.minute
        return r
    h = 9 if hour is None else hour
    r["hour"], r["minute"] = h, minute
    if repeats:
        r["once"] = False; r["days"] = days
        return r
    if days_ahead is not None:
        when = at(now + timedelta(days=days_ahead), h, minute)
    elif day_offset is not None:
        when = at(now + timedelta(days=day_offset), h, minute)
        if when <= now: when += timedelta(days=1)
    elif on_date is not None:
        mon, dd = on_date
        y = now.year
        if mon is None:
            mon = now.month
            cand = safe_date(y, mon, dd, h, minute)
            if cand is None or cand <= now:
                mon = mon % 12 + 1; y = y + (1 if mon == 1 else 0)
        cand = safe_date(y, mon, dd, h, minute)
        if cand is not None and cand <= now:
            cand = safe_date(y + 1, mon, dd, h, minute)
        if cand is None:
            return None
        when = cand
    elif on_weekday is not None:
        mode = None
        if isinstance(on_weekday, tuple):
            on_weekday, mode = on_weekday
        today = weekday(now)
        ahead = (on_weekday - today + 7) % 7
        if ahead == 0 and at(now, h, minute) <= now: ahead = 7
        if mode == "next" and today + ahead <= 7:
            ahead += 7          # said on Wednesday, "next Friday" is the Friday of next week; "next Monday" already is
        if mode == "nextweek":
            ahead = (2 - today + 7) % 7 or 7
        when = at(now + timedelta(days=ahead), h, minute)
    else:
        today = at(now, h, minute)
        when = today if today > now else today + timedelta(days=1)
    r["at"] = when
    return r


def safe_date(y, mo, d, h, mi):
    try:
        return datetime(y, mo, d, h, mi)
    except ValueError:
        return None


def check(case, now):
    got = parse(case["say"], now)
    want = case.get("want")
    if want is None:
        return got is None, got
    if got is None:
        return False, None
    ok = True
    if "text" in want and got["text"] != want["text"]: ok = False
    if "days" in want and (got["once"] or sorted(got["days"]) != sorted(want["days"])): ok = False
    if "at" in want:
        w = datetime.strptime(want["at"], "%Y-%m-%d %H:%M")
        if not got["once"] or got["at"] is None or got["at"].replace(second=0, microsecond=0) != w: ok = False
    if "time" in want:
        if f'{got["hour"]:02d}:{got["minute"]:02d}' != want["time"]: ok = False
    return ok, got


if __name__ == "__main__":
    here = os.path.dirname(os.path.abspath(__file__))
    data = json.load(open(os.path.join(here, sys.argv[1] if len(sys.argv) > 1 else "corpus.json")))
    now = datetime.strptime(data["now"], "%Y-%m-%d %H:%M")
    bad = 0
    for c in data["cases"]:
        ok, got = check(c, now)
        if not ok:
            bad += 1
            g = None if got is None else {k: (v.strftime("%Y-%m-%d %H:%M") if isinstance(v, datetime) else v) for k, v in got.items()}
            print("MISS", c["say"], "\n   want", c.get("want"), "\n   got ", g)
    print(f"{len(data['cases']) - bad}/{len(data['cases'])}")
