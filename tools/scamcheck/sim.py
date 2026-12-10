"""Off-device replica of ios/HandyTools/Engines/ScamAnalyzer.swift, for fast iteration against the real-message corpus.

The regex lists are read straight out of the Swift file (every `let name = hit([...])`), so the patterns can't drift;
the scoring logic below mirrors analyze() line for line. Run:  python3 tools/scamcheck/sim.py
It scores every message in corpus.json and lists the ones whose verdict is wrong.
"""
import json, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
SWIFT = os.path.join(HERE, "..", "..", "ios", "HandyTools", "Engines", "ScamAnalyzer.swift")
src = open(SWIFT, encoding="utf-8").read()
body = src[src.index("static func analyze"):src.index("// MARK: links")]

def lists():
    out = {}
    for m in re.finditer(r'let (\w+) = hit\(\[(.*?)\]\)', body, re.S):
        out[m.group(1)] = re.findall(r'#"(.*?)"#', m.group(2), re.S)
    return out

def single(name):
    m = re.search(r'let ' + name + r' = lower\.range\(of: #"(.*?)"#', body)
    return m.group(1) if m else None

L = lists()
LEGIT = set(re.findall(r'"([a-z0-9.\-]+\.[a-z.]+)"', src[src.index("legitDomains"):src.index("static func linkChecks")]))
SHORT = set(re.findall(r'"([a-z0-9.\-]+)"', src[src.index("static let shorteners"):src.index("static let legitDomains")]))
BRANDS = re.findall(r'"(\w+)"', src[src.index("static let trustedBrands"):src.index("static let shorteners")])

def has(p, s): return re.search(p, s) is not None

URL = re.compile(r'((https?://)?([a-z0-9\-]+\.)+[a-z]{2,}(/[^\s]*)?)', re.I)

def links(text):
    out = []
    for m in URL.finditer(text):
        tok = m.group(1); had = "://" in tok.lower()
        host = re.sub(r'^https?://', '', tok.lower()).split('/')[0]
        if re.fullmatch(r'[\d.]+', host) and host.count('.') != 3: continue
        tld = host.split('.')[-1]
        if not had and tld not in ("com", "net", "org", "info", "co", "us", "io", "top", "xyz", "click", "link", "vip", "cc", "me", "app", "site", "online", "gov", "uk"): continue
        labels = host.split('.'); reg = '.'.join(labels[-2:]); issues = []
        if tok.lower().startswith("http://"): issues.append("http")
        if reg in SHORT: issues.append("short")
        if reg not in LEGIT:
            for b in BRANDS:
                if any(l == b or l.startswith(b + "-") or l.endswith("-" + b) for l in labels) and not reg.startswith(b + "."):
                    issues.append("lookalike " + b); break
            if len(labels) >= 5: issues.append("deep")
            if tld in ["zip", "mov", "top", "xyz", "click", "link", "gq", "tk", "ml", "cf", "buzz"]: issues.append("tld")
            path = '/'.join(tok.split('/')[1:]) if had is False else '/'.join(tok.split('/')[3:])
            if had and re.search(r'(login|verify|secure|account|update|confirm|wallet)', path.lower()): issues.append("path")
        out.append((host, issues))
    return out

def analyze(raw):
    text = raw.strip(); lower = text.lower(); f = []
    hit = lambda name: [p for p in L[name] if has(p, lower)]
    urgency = hit("urgency")
    if urgency: f.append(("Pressure to act fast", 3 if len(urgency) > 1 else 2))
    threat, cta = hit("threat"), hit("callToAction")
    if threat and (urgency or cta): f.append(("Threatens you with legal trouble", 3))
    demand = hit("demand"); railHard = hit("railHard"); railSoft = hit("railSoft")
    railHit = bool(railHard) or (bool(railSoft) and bool(demand))
    if railHit:
        w = 4 if (railHard and (demand or urgency)) or (railSoft and demand) else 2
        f.append(("Asks for an untraceable payment", w))
    noWarn = re.sub(r"\b(never|don'?t|do not|not to|won'?t|will never)\s+(ever\s+)?(share|send|give|tell|forward|read)\b[^.\n]*", " ", lower)
    cs = re.findall(r'#"(.*?)"#', re.search(r'let codeSolicit = \[(.*?)\]\.filter', body, re.S).group(1))
    codeSolicit, credAsk = [p for p in cs if has(p, noWarn)], hit("credAsk"); creds = codeSolicit + credAsk
    if codeSolicit: f.append(("Wants a code, password or personal details", 4))
    elif credAsk: f.append(('Pushes you to "verify" your account', 3))
    jobContext = hit("jobContext")
    hasBigPay = has(r'\$\s?\d{3,}', lower) or has(r'\$\s?\d{1,3},\d{3}', lower)
    payPeriod = bool([p for p in [r'\b(daily|/\s?day|per day|a day|weekly|per week|a week|hourly|per hour|an hour|monthly|per month|a month)\b'] if has(p, lower)])
    applyByText = has(single("applyByText"), lower)
    applyByPhone = has(single("applyByPhone"), lower)
    chatApp = has(r'\b(whats\s?app|telegram|signal|we\s?chat|line app|kik)\b[^\n]{0,40}(\+?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4}|@\w+|t\.me/)', lower)
    task = bool([p for p in re.findall(r'#"(.*?)"#', re.search(r'let taskScam = !hit\(\[(.*?)\]\)', body, re.S).group(1)) if has(p, lower)])
    jobScam = (bool(jobContext) or task or (hasBigPay and payPeriod and "remote" in lower)) and ((hasBigPay and payPeriod) or applyByText or chatApp or task)
    jobScamStrong = jobScam and (((hasBigPay and payPeriod) and (applyByText or chatApp)) or task)
    brands = hit("brands"); generic = hit("genericGreeting")
    if brands and (urgency or creds or railHit or jobScam): f.append(("Claims to be a well-known organisation", 3 if jobScam else 2))
    phone = has(single("phoneNumber") or r'(\+?1[\s.\-]?)?\(?\d{3}\)?[\s.\-]?\d{3}[\s.\-]?\d{4}', lower)
    fakeCharge, callUs = hit("fakeCharge"), hit("callUs")
    callback = bool(fakeCharge) and phone and bool(callUs)
    if callback: f.append(("A charge you didn't make, and a number to call", 4))
    loss = hit("lossThreat")
    if loss: f.append(("Threatens you'll lose money or your account", 3 if callback else 2))
    shame = hit("shame")
    if shame and (callback or fakeCharge): f.append(("Uses embarrassment so you act alone", 3))
    if callback and brands and not any(t == "Claims to be a well-known organisation" for t, _ in f): f.append(("Claims to be a well-known organisation", 3))
    typos = hit("typos")
    if typos and (callback or brands): f.append(('Spelling mistakes in an "official" alert', 1))
    if generic: f.append(("Generic greeting", 1))
    if hit("lottery"): f.append(("Too good to be true", 3))
    hype = hit("hype")
    if hype and (len(hype) > 1 or hit("railSoft") or "t.me" in lower or "telegram" in lower or "whatsapp" in lower): f.append(("Promises big, fast profits", 3))
    if jobScam:
        f.append(("Job offer that's too good to be true", 4 if jobScamStrong else 3))
        if applyByPhone: f.append(("Says to apply by texting a keyword to a number", 3))
    def hits_inline(marker):
        m = re.search(re.escape(marker) + r'(.*?)\]\)', body, re.S)
        return [p for p in re.findall(r'#"(.*?)"#', m.group(1)) if has(p, lower)]
    newNumber = bool(hits_inline("let newNumber = !hit(["))
    familyCall = bool(hits_inline("let familyCall = !hit(["))
    needsMoney = bool(demand) or bool(hits_inline("let needsMoney = hasDemand || !hit(["))
    if (newNumber or familyCall) and needsMoney and (newNumber or railHit or urgency or any(w in lower for w in ("accident", "jail", "hospital"))):
        f.append(("\"It's me, I need money\" from a number you don't know", 4))
    elif newNumber and familyCall:
        f.append(("\"It's me, new number\" — check before you reply", 3))
    linkAsk = bool(hits_inline("let linkAsk = !hit(["))
    strange = [h for h, _ in links(text) if '.'.join(h.split('.')[-2:]) not in LEGIT and '.'.join(h.split('.')[-3:]) not in LEGIT]
    stopw = {"com","net","org","www","pay","app","secure","login","account","update","info","online","service","services","support","center","help"}
    outside = lower
    for h in strange: outside = outside.replace(h, " ")
    outside = outside.replace("-", "")
    dressed = lambda h: "-" in h or re.search(r'(pay|verify|secure|account|login|billing|update|service|center|support|restore|claim|refund|track|reship|customs|relief)', h)
    namedBrand = any(dressed(h) and len(part) >= 3 and part in outside and part not in stopw for h in strange for part in re.split(r'[.\-]', h))
    if linkAsk and strange: f.append(("Wants you to pay or sign in through their link", 4 if namedBrand or urgency else 3))
    if [p for p in re.findall(r'#"(.*?)"#', re.search(r'// "Reply Y, then reopen.*?if !hit\(\[(.*?)\]\)', body, re.S).group(1)) if has(p, lower)]:
        f.append(("Says to reply so a link will work", 4))
    if hit("secrecy"): f.append(("Tells you to keep it secret", 4))
    if hit("openers") and len(text) < 160: f.append(("Wrong-number opener", 2))
    if hit("remote"): f.append(("Wants remote access or an install", 4))
    ls = links(text); issues = [i for _, iss in ls for i in iss]
    if issues: f.append(("Link looks wrong", 3))
    elif ls and (creds or urgency): f.append(("Link plus pressure", 2))
    caps = sum(c.isupper() for c in text); letters = sum(c.isalpha() for c in text)
    if letters > 40 and caps / letters > 0.45: f.append(("Shouting", 1))
    strong = set(re.findall(r'"([^"]+)"', body[body.index("let strongTitles"):body.index("let hasStrong")]))
    # the Swift literal escapes \" inside titles; normalise
    strong = {s.replace('\\', '') for s in strong}
    hasStrong = any(t in strong and w >= 3 for t, w in f)
    score = min(100, sum(w * 12 for _, w in f))
    if len(f) <= 1 and not hasStrong: score = min(score, 18)
    elif not hasStrong and max([w for _, w in f] or [0]) <= 2: score = min(score, 32)
    if any(w >= 4 for _, w in f): score = max(score, 70)
    if len(f) == 1 and f[0][0] == "Wrong-number opener": score = max(score, 30)
    verdict = "scam" if score >= 55 else "suspicious" if score >= 30 else "ok"
    return score, verdict, f

if __name__ == "__main__":
    corpus = json.load(open(os.path.join(HERE, "corpus.json"), encoding="utf-8"))
    bad = 0
    for c in corpus:
        s, v, f = analyze(c["text"])
        want = c["expect"]   # "scam" (must be likely-scam), "flag" (scam or suspicious), "ok" (must not be likely-scam)
        good = (v == "scam") if want == "scam" else (v in ("scam", "suspicious")) if want == "flag" else (v != "scam")
        if not good or "-v" in sys.argv:
            bad += 0 if good else 1
            print(("MISS " if not good else "ok   ") + f"{c['kind']:<22} want={want:<4} got={v}({s}) {[t for t,_ in f]}")
    print(f"{len(corpus) - bad}/{len(corpus)} right")
    sys.exit(1 if bad else 0)
