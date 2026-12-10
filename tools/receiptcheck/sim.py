"""Off-device replica of DataGrab.receipt (merchant + total) for scoring against real receipts.

Real receipts: SROIE 2019 test set as OCR text with answer keys (karma-works/receipts-analysis-sroie-data on Hugging
Face). Run:  python3 tools/receiptcheck/sim.py path/to/test.jsonl
"""
import json, re, sys

MONEY = r"(?:[$€£₹¥₩]|USD|EUR|GBP|INR|CAD|AUD|IDR|Rp\.?)?\s?-?(?:(?<![\d.,/])\d{1,3}(?:[,.]?\d{3}){0,3}[.,]\d{2}\b(?![.,/]\d)|(?<![\d.,])\d{1,3}(?:[.,]\d{3})+(?![.,]?\d))"
NOT_SHOP = r"^(receipt|sales receipt|cash receipt|receipt example|invoice|tax invoice|bill|from|bill to|ship to|sold to|customer( name| address)?|logo|date.*|invoice (number|no\.?)|receipt (number|no\.?|#)|description|qty|thank you.*|welcome.*|copy|duplicate|original)$"
SHOP_WORD = r"\b(inc|llc|ltd|co|corp|company|store|shop|market|mart|cafe|café|coffee|restaurant|restoran|bar|grill|bakery|pharmacy|repair|services?|supply|hardware|foods?|kitchen|kitchenette|motors|garage|salon|studio|posters|stickers|outlet|sdn|bhd|s/b|enterprise|trading|holdings|furnishing|stationery|books?|petrol|grocer|electrical|supermarket|pvt|gmbh|plc|pty)\b"
NOT_SHOP_LINE = r"(co\.?\s*-?\s*re?g|company\s*(no|reg)|\bgst\b|\btax\s*invoice|order\s*number|\bcash\s*sale|receipt\s*example|^lot\b|^tel\b|^fax\b|google\.com|^\d{1,2}:\d{2}$|^(share|save|visit|done)$|\|)"

def columns(line):
    if "\t" in line: return [c.strip() for c in line.split("\t")]
    if "|" in line: return [c.strip() for c in line.split("|") if c.strip()]
    sp = [c.strip() for c in line.split("  ") if c.strip()]
    if len(sp) >= 2: return sp
    if "," in line: return [c.strip() for c in line.split(",")]
    return [line.strip()]

def amount(m):
    s = re.sub(r"[^\d.,-]", "", m)
    if "," in s and "." in s and s.rfind(",") > s.rfind("."): s = s.replace(".", "").replace(",", ".")
    elif "," in s and "." not in s and len(s.split(",")[-1]) == 2: s = s.replace(",", ".")
    elif "," not in s and re.fullmatch(r"-?\d{1,3}(\.\d{3})+", s): s = s.replace(".", "")
    else: s = s.replace(",", "")
    try: return float(s)
    except: return None

def money(t): return [m.group(0) for m in re.finditer(MONEY, t)]

def money_only(l):
    """A line that is just an amount ("14.90", "RM 5.10", "$3.30")."""
    return bool(re.fullmatch(r"(?:RM|[$€£₹¥]|USD|EUR|GBP)?\s*" + MONEY + r"\s*[A-Z]{0,2}", l.strip()))

def pair_columns(lines):
    """Two-column receipts often come out of the camera as all the labels, then all the amounts:
    "TOTAL / ROUND ADJ / FINAL TOTAL" then "14.90 / 0.00 / 14.90". Put each amount back beside its label."""
    out = list(lines); i = 0
    while i < len(out):
        j = i
        while j < len(out) and not money(out[j]) and sum(c.isalpha() for c in out[j]) >= 2 and len(out[j]) <= 48:
            j += 1
        k = j - i
        if k >= 1:
            m = j
            while m < len(out) and money_only(out[m]): m += 1
            if m - j >= 1 and m - j >= k - 2:
                # Fewer amounts than labels: a count line at the top of the run ("QTY(S) : 13" before TOTAL / CASH /
                # CHANGE) has no amount of its own, so the amounts start after it.
                off = 0
                while off < k - (m - j) and re.search(r"\b(items?|qty|qtys?|quantity|pcs)\b", out[i + off], re.I): off += 1
                for n in range(min(k, m - j)):
                    out[i + off + n] = out[i + off + n] + "  " + out[j + n].strip(); out[j + n] = ""
                i = m; continue
        i = max(j, i + 1)
    return [l for l in out if l]

def receipt(text):
    # Lines that are only punctuation (":" "=") or only a currency ("RM", "$") sit between a label and its amount.
    lines = [l.strip() for l in text.splitlines() if l.strip() and not re.fullmatch(r"[\W_]+|RM|USD|MYR|[$€£₹¥]", l.strip(), re.I)]
    top = [(columns(l) or [l])[0] for l in lines[:25]]; first = top[:10]
    def shopLike(l):
        low = l.lower().strip(" :#")
        return len(l) > 2 and not re.search(MONEY, l) and not re.match(r"^\d", l) and not re.search(NOT_SHOP, low) and not re.search(NOT_SHOP_LINE, low) \
            and "@" not in low and "www" not in low and sum(c.isalpha() for c in l) >= 3
    merchant = next((c for c in top if shopLike(c) and re.search(SHOP_WORD, c, re.I)), None) or next((c for c in first if shopLike(c)), "")
    total = sub = tax = tip = None; balance = strong = change = tendered = rounded = None; items = []
    rows = pair_columns(lines)
    for i in range(len(rows) - 1):
        if re.search(r"^\s*(grand\s+)?total\b[^\d]*$", rows[i], re.I) and not money(rows[i]):
            nxt = rows[i + 1]
            if sum(c.isalpha() for c in nxt) <= 3 and money(nxt): rows[i] += "  " + nxt; rows[i + 1] = ""
    summary = False
    for raw in rows:
        if not raw: continue
        # A GST/tax summary table repeats the totals split by rate (excl. tax, tax, incl.): nothing in it is the bill.
        if re.search(r"\b(gst|tax|vat)\s*(summary|analysis|breakdown)\b", raw, re.I): summary = True; continue
        if summary and not re.search(r"\b(cash|tendered|change|paid|card|visa)\b", raw, re.I): continue
        l = re.sub(r"\d{1,2}(?:[.,]\d{1,3})?\s?%", " ", raw)
        amts = [a for a in map(amount, money(l)) if a is not None]
        if not amts: continue
        amt = amts[-1]
        cells = [c for c in (re.sub(MONEY, "", c).strip(" .:-\t$€£₹") for c in columns(l)) if c]
        label = " ".join(cells).strip(); low = label.lower()
        if re.search(r"\b(accepted|tendered|cash\s*received|amount\s*received|cash\s*paid)\b", low): tendered = amt
        elif re.search(r"\b(sub ?total)\b", low): sub = amt
        elif re.search(r"\b(tax|vat|gst|hst)\b", low) and not re.search(r"\btotal\b(?!\s*(gst|tax|vat|hst))", low): tax = (tax or 0) + amt
        elif re.search(r"\b(tip|gratuity)\b", low): tip = amt
        elif re.search(r"\btotal\b.*\b(due|payable)\b", low) and amt > 0: strong = max(strong or 0, amt)
        elif re.search(r"\b(balance due|balance|amount due)\b", low):
            if amt > 0: balance = amt
        elif re.search(r"\btotal\s*(qty|quantity|items?|discount|savings?|saved|gst|tax|vat|excl|exclusive|before)", low): continue
        elif re.search(r"\b(total after rounding|total amt rounded|rounded total|total rounded|total \(?rounded\)?|nett? total)\b", low) and amt > 0: rounded = amt
        elif re.search(r"\b(grand total|net total|final total|total amount|total payable|amount payable|total sales|total \(?incl|total due|nett?)\b", low) and amt > 0: strong = max(strong or 0, amt)
        elif re.search(r"\b(total|total paid|amount paid)\b", low):
            if amt > 0: total = max(total or 0, amt)
        elif re.search(r"\b(change|baki)\b", low): change = amt
        elif re.search(r"\b(cash|tendered|tunai)\b", low): tendered = amt
        elif re.search(r"\b(visa|mastercard|amex|card|auth|approval|paid)\b", low): continue
        elif sum(c.isalpha() for c in label) >= 2 and amt > 0 and len(label.split()) <= 9: items.append((label, amt))
    if strong: total = strong
    if rounded: total = rounded
    if tendered and change is not None and tendered > change:
        paid = round(tendered - change, 2)
        if total is None or (abs(total - paid) > 0.01 and (total > tendered or total == 0)): total = paid
    if total is None: total = balance
    if total is None and sub: total = sub + (tax or 0) + (tip or 0)
    if total is None and items: total = sum(a for _, a in items)
    return merchant, total

if __name__ == "__main__":
    rows = [json.loads(l) for l in open(sys.argv[1])]
    ok_t = ok_m = 0; misses = []
    for r in rows:
        key = r["target_json"]; m, t = receipt(r["input_text"])
        gt = key.get("total_amount"); gm = (key.get("merchant_name") or "").upper()
        good_t = t is not None and gt is not None and abs(t - float(gt)) < 0.011
        good_m = bool(m) and (m.upper() in gm or gm in m.upper() or m.upper()[:12] == gm[:12])
        ok_t += good_t; ok_m += good_m
        if not good_t: misses.append(f"{r['id']}: total want {gt} got {t}")
    print(f"total right {ok_t}/{len(rows)}   shop right {ok_m}/{len(rows)}")
    if "-v" in sys.argv: print("\n".join(misses))
