"""The marks the subject model reads. The very same steps are in ios/HandyTools/Engines/WhatIsItModel.swift; change them together
(run/parity compares the two on every test picture). A page is a list of lines: (text, x, y, width, height), all 0...1, y down."""
import math, unicodedata

HASH = 1 << 14
DAYS = [w.split() for w in (
    'mon tue wed thu fri sat sun', 'monday tuesday wednesday thursday friday saturday sunday', 'lun mar mié jue vie sáb dom', 'lunes martes miércoles jueves viernes sábado domingo',
    'lun mar mer jeu ven sam dim', 'lundi mardi mercredi jeudi vendredi samedi dimanche', 'mo di mi do fr sa so', 'montag dienstag mittwoch donnerstag freitag samstag sonntag',
    'lun mar mer gio ven sab dom', 'lunedì martedì mercoledì giovedì venerdì sabato domenica', 'seg ter qua qui sex sáb dom', 'segunda terça quarta quinta sexta sábado domingo',
    'सोमवार मंगलवार बुधवार गुरुवार शुक्रवार शनिवार रविवार', '月 火 水 木 金 土 日', '周一 周二 周三 周四 周五 周六 周日', '星期一 星期二 星期三 星期四 星期五 星期六 星期日')]
CUR = '$€£¥₹₩￥円元'


def fold(s):
    """Lower case, without the marks on Latin letters; other scripts are left alone."""
    out = []
    for c in unicodedata.normalize('NFD', s.lower()):
        o = ord(c)
        if 0x300 <= o <= 0x36F: continue
        out.append(c)
    return ''.join(out)


def cjk(o): return 0x3040 <= o <= 0x30FF or 0x3400 <= o <= 0x9FFF or 0xAC00 <= o <= 0xD7AF
def deva(o): return 0x900 <= o <= 0x97F


def tokens(row):
    """Words, numbers as their shape ("00", "000", "0+"), amounts as "$", and every sign that means something."""
    s, out, i = fold(row), [], 0
    n = len(s)
    while i < n:
        c = s[i]; o = ord(c)
        if '0' <= c <= '9':
            j, digits, seps, last = i, 0, 0, -1
            while j < n and ('0' <= s[j] <= '9' or (s[j] in '.,:/-' and j + 1 < n and '0' <= s[j + 1] <= '9')):
                if '0' <= s[j] <= '9': digits += 1
                else: seps += 1; last = j
                j += 1
            t = s[i:j]; tail = j - last - 1 if last >= 0 else 0
            if ':' in t: k = '#time'
            elif seps >= 2 and ('/' in t or '-' in t or '.' in t) and digits <= 8 and tail in (2, 4): k = '#date'
            elif seps == 1 and '/' in t: k = '#slash'
            elif seps == 1 and '-' in t: k = '#range'
            elif seps and tail == 2 and s[last] in '.,': k = '#money'
            elif seps and tail == 3 and s[last] in '.,': k = '#thousand'
            elif seps: k = '#point'
            else: k = '#' + ('0' * digits if digits < 5 else '0+' if digits < 9 else '0++')
            out.append(k); i = j
        elif cjk(o):
            out.append(c); i += 1
        elif c.isalpha() or deva(o):
            j = i
            while j < n and (s[j].isalpha() or deva(ord(s[j])) or (s[j] == "'" and j + 1 < n and s[j + 1].isalpha())) and not cjk(ord(s[j])): j += 1
            out.append(s[i:j]); i = j
        else:
            if c in '$€£¥₹₩￥%@#=?[]{}<>;_+*°§•☐✓': out.append('_' if c == '_' else c)
            i += 1
    return out


def rows(lines):
    """Pieces that stand side by side become one row, left to right."""
    L = sorted(lines, key=lambda l: (l[2] + l[4] / 2, l[1])); out = []
    for l in L:
        mid = l[2] + l[4] / 2
        best = None
        for r in out[-6:]:
            if abs(r['mid'] - mid) < 0.5 * min(r['h'], l[4]) and all(l[1] >= p[1] + p[3] - 0.01 or l[1] + l[3] <= p[1] + 0.01 for p in r['parts']): best = r
        if best: best['parts'].append(l); best['mid'] = sum(p[2] + p[4] / 2 for p in best['parts']) / len(best['parts'])
        else: out.append(dict(mid=mid, h=l[4], parts=[l]))
    for r in out: r['parts'].sort(key=lambda p: p[1])
    return out


def fnv(s):
    h = 2166136261
    for b in s.encode('utf-8'): h = ((h ^ b) * 16777619) & 0xFFFFFFFF
    return h


DENSE = ['bias', 'rows', 'words', 'wordsPerRow', 'prose', 'moneyRows', 'moneyMany', 'moneyEnd', 'currency', 'percent', 'dates', 'times', 'longNumber', 'at', 'web', 'digits', 'upper', 'blanks', 'boxes', 'colon', 'columns',
         'bullets', 'numbered', 'question', 'equals', 'mrz', 'title', 'small', 'big', 'cover', 'narrow', 'tall', 'wide', 'twoSided', 'days', 'screenshot', 'qr', 'bar', 'braces', 'cjk', 'deva', 'short', 'oneRow', 'priceBig', 'even', 'leftEdge']


def page(lines, aspect=0.75, screenshot=False, qr=False, bar=False):
    """(places in the hashed list with their weights, the dense marks)."""
    lines = [l for l in lines if l[0].strip()]
    R = rows(lines); T = [[tokens(p[0]) for p in r['parts']] for r in R]; flat = [[t for p in r for t in p] for r in T]
    alltok = [t for r in flat for t in r]; words = [t for t in alltok if t[0] not in '#$€£¥₹₩￥%@=?[]{}<>;_+*°§•☐✓']
    n = max(1, len(R)); f = dict.fromkeys(DENSE, 0.0); cap = lambda v, m: min(1.0, v / m)
    text = [' '.join(p[0] for p in r['parts']) for r in R]; raw = '\n'.join(text)
    f['bias'] = 1; f['rows'] = cap(math.log1p(len(R)), 4.2); f['words'] = cap(math.log1p(len(words)), 6)
    def length(ws): return sum(0.6 if len(w) == 1 and cjk(ord(w)) else 1 for w in ws)
    wl = [length([t for t in r if t[0] not in '#$€£¥₹%']) for r in flat]
    f['wordsPerRow'] = cap(sum(wl) / n, 12); f['prose'] = sum(w >= 7 for w in wl) / n; f['short'] = sum(w <= 2.5 for w in wl) / n
    money = lambda r: any(t in ('#money', '#thousand') for t in r) or any(a in CUR and b.startswith('#') or b in CUR and a.startswith('#') for a, b in zip(r, r[1:]))
    mr = [money(r) for r in flat]; f['moneyRows'] = sum(mr) / n; f['moneyMany'] = cap(math.log1p(sum(mr)), 3.2)
    f['moneyEnd'] = sum(m and (r[-1].startswith('#') or r[-1] in CUR) for m, r in zip(mr, flat)) / n
    cnt = lambda k: sum(t in k for t in alltok)
    f['currency'] = cap(cnt(CUR), 4); f['percent'] = cap(cnt('%'), 4); f['dates'] = cap(cnt(('#date',)), 5); f['times'] = cap(cnt(('#time', '#range')), 8)
    f['longNumber'] = cap(cnt(('#0++',)), 3); f['at'] = cap(cnt('@'), 2)
    low = raw.lower(); f['web'] = cap(low.count('http') + low.count('www') + low.count('.com'), 2)
    chars = [c for c in raw if not c.isspace()]; m = max(1, len(chars)); letters = [c for c in chars if c.isalpha()]
    f['digits'] = sum('0' <= c <= '9' for c in chars) / m; f['upper'] = sum(c.isupper() for c in letters) / max(1, len(letters))
    f['blanks'] = cap(sum('___' in t or '....' in t or '-----' in t for t in text), 6); f['boxes'] = cap(sum(t.count('[ ]') + t.count('☐') + t.count('□') for t in text), 4)
    f['colon'] = sum(':' in t or '：' in t for t in text) / n; f['columns'] = sum(len(r['parts']) >= 3 for r in R) / n
    first = [t.strip() for t in text]
    f['bullets'] = sum(t[:1] in '-•*·–☐□○✓' and len(t) > 1 for t in first) / n
    def num(t):
        i = 0
        while i < len(t) and '0' <= t[i] <= '9': i += 1
        return 0 < i <= 2 and t[i:i + 1] in ('.', ')') and t[i + 1:i + 2] in (' ', '')
    f['numbered'] = sum(num(t) for t in first) / n
    f['question'] = cap(raw.count('?') + raw.count('？') + raw.count('¿'), 3); f['equals'] = cap(raw.count('='), 4); f['mrz'] = 1.0 if '<<' in raw.replace('«', '<<') and sum(t.count('<') + 2 * t.count('«') for t in text) >= 6 else 0.0
    hs = sorted(l[4] for l in lines) or [0.02]; med = hs[len(hs) // 2]
    f['title'] = cap(max(0, hs[-1] / max(med, 1e-6) - 1), 4); f['small'] = 1 - cap(med, 0.05); f['big'] = cap(hs[-1], 0.25)
    f['cover'] = cap(sum(l[3] * l[4] for l in lines), 0.5)
    x0, x1 = min([l[1] for l in lines] or [0]), max([l[1] + l[3] for l in lines] or [1]); y0, y1 = min([l[2] for l in lines] or [0]), max([l[2] + l[4] for l in lines] or [1])
    shape = (x1 - x0) * aspect / max(1e-3, y1 - y0); f['narrow'] = 1.0 if shape < 0.55 else 0.0; f['tall'] = cap(1 / max(shape, 0.05), 4); f['wide'] = cap(shape, 3)
    left = sum(l[1] < x0 + 0.12 * (x1 - x0) for l in lines); right = sum(l[1] + l[3] > x1 - 0.06 * (x1 - x0) and l[1] > x0 + 0.25 * (x1 - x0) for l in lines); alone = sum(len(r['parts']) == 1 for r in R)
    f['twoSided'] = min(left, right) / max(1, len(lines)) * 2 * alone / n; f['leftEdge'] = left / max(1, len(lines))
    ws = set(alltok); f['days'] = max(len({fold(d) for d in g} & ws) for g in DAYS) / 7
    f['screenshot'] = float(screenshot); f['qr'] = float(qr); f['bar'] = float(bar); f['braces'] = cap(sum(raw.count(c) for c in '{};()='), 12)
    f['cjk'] = sum(cjk(ord(c)) for c in chars) / m; f['deva'] = sum(deva(ord(c)) for c in chars) / m; f['oneRow'] = 1.0 if len(R) <= 2 else 0.0
    tall = max(range(len(R)), key=lambda i: max(p[4] for p in R[i]['parts'])) if R else 0; f['priceBig'] = 1.0 if R and mr[tall] else 0.0
    w = [l[3] for l in lines]; mean = sum(w) / max(1, len(w)); f['even'] = 1 - cap(math.sqrt(sum((a - mean) ** 2 for a in w) / max(1, len(w))) / max(mean, 1e-6), 1)
    # words, pairs, and pieces of longer words (they survive a misread letter, and other endings)
    bag = {}
    def add(k, v=1.0): i = fnv(k) & (HASH - 1); bag[i] = max(bag.get(i, 0), v)
    for r in T:
        for p in r:
            for i, t in enumerate(p):
                add('w' + t)
                if i: add('b' + p[i - 1] + ' ' + t)
                if len(t) >= 5 and t[0] != '#':
                    for j in range(len(t) - 3): add('c' + t[j:j + 4], 0.5)
        if len(r) > 1: add('r' + (r[0][-1] if r[0] else '') + '|' + (r[-1][-1] if r[-1] else ''))
    norm = math.sqrt(sum(v * v for v in bag.values())) or 1
    return {i: v / norm for i, v in bag.items()}, [f[k] for k in DENSE]
