"""Candidate scoring for a receipt's total when labels and amounts are read apart (the camera reads columns
separately). Mirrors DataGrab.bestTotal in Swift."""
import collections

def best_total(amounts, keyword_total=None):
    am = [a for a in amounts if a is not None and 0 < a < 100000]
    if not am: return keyword_total
    c = collections.Counter(round(a, 2) for a in am)
    vals = sorted(c)
    S = set(vals)
    score = collections.defaultdict(float)
    for a in vals:
        score[a] += 1.5 * (c[a] - 1)
        r05 = round(round(a * 20) / 20, 2)
        if r05 != a and r05 in S: score[r05] += 2.5           # 13.58 printed, 13.60 payable
        for t in vals:                                        # cash given − change = total
            if t > a and round(t - a, 2) in S and round(t - a, 2) != a:
                score[a] += 1.2; score[round(t - a, 2)] += 1.2
                score[t] -= 2                                  # the cash handed over is never the total
    if keyword_total is not None: score[round(keyword_total, 2)] += 3
    # A tender "change" pair gives two candidates; the total is the one that is also a sum, a rounding or a repeat.
    best = max(vals, key=lambda a: (score[a], a))
    return best if score[best] > 0 else (keyword_total if keyword_total is not None else max(c, key=lambda a: (c[a], a)))
