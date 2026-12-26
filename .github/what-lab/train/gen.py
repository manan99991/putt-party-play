"""Invents practice papers (as lines with places, no pictures) from words1-3.txt and, for running text, Tenzy's own translated sentences.
Nothing from the test set is used."""
import collections, glob, json, math, os, random
H = os.path.dirname(os.path.abspath(__file__)); BANK = collections.defaultdict(dict)
for f in sorted(glob.glob(H + '/words*.txt')):
    for l in open(f, encoding='utf-8'):
        if '|' not in l or l.startswith('#'): continue
        k, v = l.rstrip('\n').split(':', 1); k, g = k.split('|'); BANK[k][g] = [p.strip() for p in v.split(';') if p.strip()]
TR = json.load(open(H + '/../../../ios/HandyTools/translations.json', encoding='utf-8')); LANGS = ['en', 'es', 'fr', 'de', 'it', 'pt', 'hi', 'ja', 'zh']
SENT = {g: [] for g in LANGS}
for e, d in TR.items():
    if 45 < len(e) < 220 and '%' not in e and '{' not in e and '\n' not in e:
        SENT['en'].append(e)
        for g in LANGS[1:]:
            if g in d: SENT[g].append(d[g])
KINDS = ['receipt', 'restaurant-bill', 'bill', 'invoice', 'statement', 'expense-sheet', 'form', 'contract', 'letter', 'id', 'business-card', 'menu', 'poster', 'ticket', 'medicine-label', 'food-label', 'price-tag', 'parking-sign',
         'list', 'timetable', 'address', 'recipe', 'cv', 'homework', 'slides', 'error', 'email', 'chat', 'scam-like', 'code', 'map', 'book-page', 'writing']
NAMES = 'Maria Lopez;John Carter;Aisha Khan;Pierre Martin;Hans Bauer;Giulia Rossi;João Silva;Emma Wilson;Ravi Kumar;Chen Wei;Yuki Tanaka;Omar Haddad;Linda Novak;Tom Becker;Sofia Moreau;Ana Costa;Peter Schmidt;Luca Ferrari;Olivia Brown;Kenji Sato'.split(';')
ASIAN = {'ja': '田中 太郎;鈴木 花子;高橋 誠;伊藤 美咲'.split(';'), 'zh': '王伟;李娜;张强;刘洋'.split(';'), 'hi': 'राहुल शर्मा;सीमा गुप्ता;अमित वर्मा;नेहा सिंह'.split(';')}
SHOP = 'Golden;Corner;River;Sunny;Green;Blue;City;Royal;Star;Little;Old Town;Harbor;Maple;Union;Central;Happy;Metro;Fresh;Casa;Villa;Bella;Le Petit;Zum;El;La'.split(';')
SHOP2 = {'receipt': 'Market;Pharmacy;Books;Store;Shop;Hardware;Mart;Boutique;Outlet;Electronics;Fuel;Garden Center;Supermarkt;Tienda;Mercado;Negozio;Toys;Sports', 'restaurant-bill': 'Grill;Cafe;Bistro;Diner;Pizzeria;Restaurant;Bar;Kitchen;Steakhouse;Trattoria;Taqueria;Brasserie;Tavern;Noodle House;Gasthof;Pub;Bakery Cafe',
         'menu': 'Grill;Cafe;Bistro;Diner;Pizzeria;Restaurant;Bar;Kitchen;Steakhouse;Trattoria;Taqueria;Brasserie;Tavern;Noodle House;Pub;Coffee', 'bill': 'Energy;Power;Gas;Water;Telecom;Mobile;Broadband;Insurance;Utilities;Electric', 'statement': 'Bank;Credit Union;Savings Bank;Card Services', 'invoice': 'Consulting LLC;Studio;Services Ltd;Plumbing;Design GmbH;Construction;Catering;Supplies;Electric SARL'}
CURS = {'en': ['$', '$', '£', '', ''], 'es': [' €', '', '$'], 'fr': [' €', ' EUR', ''], 'de': [' €', ' EUR', ''], 'it': [' €', '€ ', ''], 'pt': ['R$ ', ' €', ''], 'hi': ['₹', '₹', 'रु ', ''], 'ja': ['¥', '円', '¥'], 'zh': ['¥', '元', '']}
MON = {'en': 'Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec', 'es': 'enero febrero marzo abril mayo junio julio agosto septiembre octubre noviembre diciembre', 'fr': 'janvier février mars avril mai juin juillet août septembre octobre novembre décembre', 'de': 'Januar Februar März April Mai Juni Juli August September Oktober November Dezember',
       'it': 'gennaio febbraio marzo aprile maggio giugno luglio agosto settembre ottobre novembre dicembre', 'pt': 'janeiro fevereiro março abril maio junho julho agosto setembro outubro novembro dezembro', 'hi': 'जनवरी फरवरी मार्च अप्रैल मई जून जुलाई अगस्त सितंबर अक्टूबर नवंबर दिसंबर'}
SYL = 'ka lo mi ran tor ves ul den bri sto pa nel gar vin esk rom ta li fo wes qu ip ax ol mer ti san du'.split()


class Maker:
    def __init__(s, seed): s.r = random.Random(seed)
    def money(s, g, lo=1, hi=90, bare=None):
        r = s.r; c = r.choice(CURS[g]) if bare is None else bare
        if g == 'ja' or (g in ('zh', 'hi') and r.random() < .5): v = r.choice([f'{int(r.uniform(lo, hi)) * 10:,}', str(int(r.uniform(lo, hi)) * 10)])
        elif r.random() < .06: v = f'{int(r.uniform(lo, hi))}.{r.randrange(1000):03d}'       # rupiah, dong
        else:
            x = r.uniform(lo, hi) * (r.random() < .15 and 20 or 1); v = f'{x:,.2f}'
            if g in ('es', 'fr', 'de', 'it', 'pt') and r.random() < .9: v = v.replace(',', ' ' if g == 'fr' else '.').replace('.', ',') if ',' not in v else v.replace(',', '_').replace('.', ',').replace('_', ' ' if g == 'fr' else '.')
        return v + c if c[:1] in (' ', '円', '元') else c + v
    def date(s, g):
        r = s.r; d, m, y = r.randrange(1, 29), r.randrange(1, 13), r.randrange(2023, 2029)
        if g in ('ja', 'zh'): return r.choice([f'{y}年{m}月{d}日', f'{y}/{m:02d}/{d:02d}', f'{m}月{d}日'])
        a = [f'{d:02d}/{m:02d}/{y}', f'{d:02d}.{m:02d}.{y}', f'{m}/{d}/{y % 100}', f'{y}-{m:02d}-{d:02d}']
        n = MON[g].split()[m - 1]; return r.choice(a + [f'{d} {n} {y}', f'{n} {d}, {y}' if g == 'en' else f'{d}. {n}', f'{n[:3]} {d}'])
    def time(s, g):
        h, m = s.r.randrange(24), s.r.randrange(0, 60, 5); return s.r.choice([f'{h}:{m:02d}', f'{h:02d}:{m:02d}', f'{h % 12 + 1}:{m:02d} ' + s.r.choice(['PM', 'am']), f'{h % 12 + 1} pm'] if g == 'en' else [f'{h}:{m:02d}', f'{h:02d}:{m:02d}', f'{h}h{m:02d}' if g == 'fr' else f'{h}.{m:02d}'])
    def phone(s): r = s.r; d = lambda n: ''.join(str(r.randrange(10)) for _ in range(n)); return r.choice([f'({d(3)}) {d(3)}-{d(4)}', f'{d(3)}-{d(3)}-{d(4)}', f'+{d(2)} {d(3)} {d(4)} {d(3)}', f'{d(4)} {d(6)}', f'{d(2)}-{d(4)}-{d(4)}', f'{d(3)}-{d(4)}'])
    def word(s): return ''.join(s.r.choice(SYL) for _ in range(s.r.randrange(2, 4)))
    def name(s, g): return s.r.choice(ASIAN[g]) if g in ASIAN else s.r.choice(NAMES) if s.r.random() < .7 else s.word().title() + ' ' + s.word().title()
    def number(s): return ''.join(str(s.r.randrange(10)) for _ in range(s.r.choice([1, 1, 2, 3, 4, 6, 8, 10])))
    def place(s, g): return s.r.choice([f'{s.word().title()} {s.r.randrange(1, 300)}', f'{s.r.randrange(1, 999)} {s.word().title()} ' + s.r.choice(['St', 'Ave', 'Road', 'Lane', 'Dr']), s.word().title()])
    def shop(s, k): return s.r.choice([s.r.choice(SHOP) + ' ' + s.r.choice(SHOP2.get(k, 'House;Group;Center').split(';')), s.word().title() + ' ' + s.r.choice(SHOP2.get(k, 'House;Group').split(';')), s.word().title()])
    def case(s, t): x = s.r.random(); return t.upper() if x < .25 else t[:1].upper() + t[1:] if x < .8 else t.title() if x < .9 else t
    def fill(s, p, g, bare):
        """One printed phrase with what stands beside it: (label, value) — value empty when there is none."""
        m = p[-1]; r = s.r
        v = {'$': lambda: s.money(g, bare=bare), '#': s.number, '@': lambda: s.date(g), '^': lambda: s.time(g), '!': s.phone, '&': lambda: s.name(g), '%': lambda: f'{r.randrange(1, 40)}%', '_': lambda: '_' * r.randrange(6, 26), '+': lambda: s.place(g), '§': lambda: r.choice([s.word() + '@' + s.word() + '.com', 'www.' + s.word() + '.com'])}.get(m)
        if not v or len(p) < 2: return s.case(p), ''
        b = s.case(p[:-1]);
        if m in '#@^&%!+_§' and r.random() < .4: b += r.choice([':', '.', ':'])
        return b, v()
    def bank(s, k, g):
        b = BANK[k].get(g) or BANK[k]['en']
        if g != 'en' and s.r.random() < .12: b = b + BANK[k]['en'][:6]          # a little English is printed everywhere
        return b
    def some(s, k, g, a, b): B = s.bank(k, g); return s.r.sample(B, min(len(B), s.r.randrange(a, b + 1)))
    def sentence(s, g): return s.r.choice(SENT[g])

    # each returns rows: (cells, height factor, align) ; cells: list of text
    def make(s, k, g):
        r = s.r; R = []; bare = r.choice(CURS[g]) if r.random() < .8 else ''; add = lambda c, h=1.0, a='l': R.append((c if isinstance(c, list) else [c], h, a))
        def pairs(kk, a, b, joined=.3):
            for p in s.some(kk, g, a, b):
                l, v = s.fill(p, g, bare); add([l + ' ' + v] if not v or r.random() < joined else [l, v])
        # 25 Dec: phone screens. A notice list reads as chat, a booking as a ticket, a settings page as plain writing.
        if k in ('chat', 'ticket', 'writing') and r.random() < (.2 if k == 'writing' else .35):
            add(r.choice([s.time(g), f'{r.randrange(1, 13)}:{r.randrange(60):02d}']), .8, r.choice('lc'))
            if r.random() < .4: add(f'{r.randrange(5, 100)}%', .8, 'r')
            if k == 'chat':
                r.random() < .7 and add(s.word().title(), 1.6)
                for _ in range(r.randrange(2, 7)):
                    t = ' '.join(s.sentence(g).split()[: r.randrange(3, 10)]) if g not in ('ja', 'zh') else s.sentence(g)[:16]
                    when = r.choice(['now', f'{r.randrange(1, 59)}m', f'{r.randrange(1, 23)}h', s.time(g)])
                    add([s.word().title() + r.choice([' · ', ' • ', ' ']) + when + '  ' + t] if r.random() < .6 else [s.word().title(), t])
            elif k == 'ticket':
                add(s.case(r.choice(s.bank('ticket', g)).rstrip('^#$')), 1.5); add(s.shop('x'))
                for _ in range(r.randrange(2, 6)):
                    l, v = s.fill(r.choice(s.bank('ticket', g)), g, bare); add((l + ' ' + v).strip())
                r.random() < .8 and add(s.date(g) + r.choice([' · ', ' - ', ' ']) + s.date(g)); r.random() < .7 and add(s.word().title() + ' ' + s.number() + s.number())
                r.random() < .6 and add(s.money(g, 20, 900, bare=bare)); r.random() < .5 and add(s.word().title(), 1.2, 'c')
            else:
                add(s.word().title(), 1.6)
                for _ in range(r.randrange(5, 13)): add([s.word().title()] if r.random() < .7 else [s.word().title(), r.choice([s.word().title(), f'{r.randrange(1, 100)}%', 'On', 'Off'])])
            return R, dict(asp=r.choice([.46, .47, .5]), shot=r.random() < .9, qr=k == 'ticket' and r.random() < .3)
        def items(kind, a, b, qty=.4, joined=.2):
            for _ in range(r.randrange(a, b)):
                n = s.case(r.choice(BANK[kind][g])); m = s.money(g, 1, 60, bare=r.choice(['', bare, bare]))
                if r.random() < qty: n = r.choice([f'{r.randrange(1, 5)} {n}', f'{r.randrange(1, 5)}x {n}', f'{n} x{r.randrange(1, 4)}'])
                add([n + ' ' + m] if r.random() < joined else [n, m])
        if k in ('receipt', 'restaurant-bill'):
            food = k == 'restaurant-bill'
            if r.random() < .8: add(s.shop(k), r.choice([1, 1.5, 2]), 'c')
            if r.random() < .5: add(s.place(g) + ', ' + s.word().title(), 1, 'c')
            if r.random() < .3: add(s.phone(), 1, 'c')
            B = s.bank(k, g); head = [p for p in B if p[-1] in '#&^']; foot = [p for p in B if p[-1] in '$_%']; rest = [p for p in B if p[-1] not in '#&^$_%']
            for p in r.sample(head, min(len(head), r.randrange(0 if not food else 1, 4))): l, v = s.fill(p, g, bare); add([l + ' ' + v] if r.random() < .5 else [l, v])
            if r.random() < .7: add([s.date(g), s.time(g)])
            items('dishes' if food else ('dishes' if r.random() < .06 else 'goods'), 1, 9)
            for p in r.sample(foot, min(len(foot), r.randrange(2, 7))): l, v = s.fill(p, g, bare); add([l, v] if r.random() < .8 else [l + ' ' + v])
            for p in r.sample(rest, min(len(rest), r.randrange(0, 3))): add(s.case(p), 1, 'c')
            return R, dict(asp=r.choice([.35, .5, .65]), shot=r.random() < .06 and not food, bar=r.random() < .15 and not food, qr=r.random() < .06)
        if k in ('bill', 'invoice', 'statement'):
            add(s.shop(k), r.choice([1.2, 1.8, 2.4]))
            if r.random() < .6: add([s.place(g), s.date(g)])
            pairs(k, 5, 12)
            if k == 'statement':
                for _ in range(r.randrange(3, 14)):
                    c = [s.date(g), r.choice([s.word().upper() + ' ' + s.word().upper(), s.case(r.choice(s.bank(k, g)).rstrip('$#@&^%'))]), r.choice(['-', '', '']) + s.money(g, 2, 400, bare='')]
                    if r.random() < .5: c.append(s.money(g, 100, 900, bare=''))
                    add(c)
            if k == 'invoice':
                for _ in range(r.randrange(1, 6)): add([s.case(r.choice(BANK['goods'][g] + s.bank('invoice', g)).rstrip('$#@&^%_')), str(r.randrange(1, 20)), s.money(g, 5, 300, bare=''), s.money(g, 20, 900, bare='')][: r.randrange(3, 5)])
            pairs(k, 2, 7)
            if r.random() < .4: add(s.sentence(g))
            if r.random() < .3: r.shuffle(R)
            return R, dict(asp=r.choice([.7, .75, .77]), shot=r.random() < (.25 if k == 'statement' else .05), qr=r.random() < .1, bar=r.random() < .08)
        if k == 'expense-sheet':
            if r.random() < .6: add(s.case(r.choice(s.bank(k, g))), r.choice([1.2, 2]))
            n = r.randrange(2, 7); head = []
            while len(head) < n: head += r.choice(s.bank(k, g)).split()
            add([s.case(c) for c in head[:n]], 1, 't'); kinds = [r.choice('ntmmn') for _ in range(n)]; kinds[0] = r.choice('dtn'); kinds[-1] = r.choice('mmn')
            for _ in range(r.randrange(3, 14)): add([{'d': lambda: s.date(g), 't': lambda: s.case(r.choice(s.bank(k, g) + BANK['goods'][g]).split()[0]), 'n': lambda: str(r.randrange(1, 2000)), 'm': lambda: s.money(g, 5, 500, bare=r.choice(['', '', bare]))}[q]() for q in kinds], 1, 't')
            return R, dict(asp=r.choice([.7, 1.3, 1.5]), shot=r.random() < .2)
        if k == 'form':
            add(s.shop('x') if r.random() < .3 else s.case(r.choice(s.bank(k, g)).rstrip('_')), r.choice([1.3, 2])); empty = r.random() < .75
            for p in s.some(k, g, 6, 16):
                l, v = s.fill(p, g, bare)
                if v and not empty: v = r.choice([s.name(g), s.date(g), s.word(), s.number()])
                if v and r.random() < .35: v = ''; l += ':'
                add([l + ' ' + v] if r.random() < .7 else [l, v] if v else l)
            if r.random() < .4: add(s.sentence(g))
            return R, dict(asp=.75, shot=r.random() < .05, qr=r.random() < .05, bar=r.random() < .05)
        if k in ('contract', 'letter', 'email', 'book-page', 'writing'):
            pro = lambda a, b: [add(' '.join(s.sentence(g) for _ in range(r.randrange(1, 4))), 1, 'p') for _ in range(r.randrange(a, b))]
            if k == 'writing':
                m = r.random()
                if m < .35: pro(1, 5)
                elif m < .75:      # a sign, a cover, a label: a few words of anything
                    for _ in range(r.randrange(1, 9)): add(' '.join(r.choice([s.word(), r.choice(s.sentence(g).split() or ['x']), s.number() if r.random() < .3 else s.word()]) for _ in range(r.randrange(1, 5))).upper() if r.random() < .5 else s.word().title(), r.choice([1, 2, 4]), r.choice('lc'))
                else:              # bits of several things at once
                    for _ in range(r.randrange(3, 12)): kk = r.choice(KINDS[:-1]); l, v = s.fill(r.choice(BANK[kk].get(g) or BANK[kk]['en']), g, bare); add(l + ' ' + v, r.choice([1, 1.5]))
                return R, dict(asp=r.choice([.75, 1.33, 1, .5]), shot=r.random() < .2, bar=r.random() < .05)
            P = s.some(k, g, *dict(contract=(4, 12), letter=(4, 9), email=(4, 9)).get(k, (0, 3)))
            if k == 'email':
                r.shuffle(P); [add(' '.join(s.fill(p, g, bare)), r.choice([1, 1, 1.6])) for p in P[: len(P) // 2]]; pro(1, 3); [add(' '.join(s.fill(p, g, bare))) for p in P[len(P) // 2:]]
                return R, dict(asp=r.choice([.46, .5, .75, 1.4]), shot=r.random() < .75)
            if k == 'letter':
                if r.random() < .7: add(s.shop('x'), r.choice([1, 1.5])); add(s.place(g)); add(s.date(g))
                for i, p in enumerate(P):
                    l, v = s.fill(p, g, bare); add(l + ' ' + v + (',' if r.random() < .4 else ''))
                    if i % 2: pro(1, 2)
                add(s.name(g)); return R, dict(asp=.75, shot=r.random() < .05)
            if k == 'contract':
                add(s.case(P[0].rstrip('&@$')), r.choice([1.2, 1.8]))
                for i, p in enumerate(P[1:]): l, v = s.fill(p, g, bare); add((f'{i + 1}. ' if r.random() < .5 else '') + l + ' ' + v + '. ' + (s.sentence(g) if r.random() < .8 else ''), 1, 'p')
                return R, dict(asp=.75, shot=r.random() < .3)
            if r.random() < .5 and P: add(' '.join(s.fill(P[0], g, bare)), r.choice([1, 1.6]), r.choice('lc'))
            pro(3, 8)
            if r.random() < .6: add(str(r.randrange(1, 600)), 1, r.choice('lcr'))
            return R, dict(asp=r.choice([.65, .75, 1.4]))
        if k == 'menu':
            if r.random() < .6: add(s.shop(k), r.choice([1.5, 2.5]), 'c')
            priced = r.random() < .88; heads = s.some(k, g, 2, 7); j = r.random() < .4
            for h in heads:
                l, v = s.fill(h, g, bare); add(l + ' ' + v, r.choice([1, 1.4, 1.8]))
                for _ in range(r.randrange(1, 7)):
                    d = r.choice(BANK['dishes'][g]); d = d + ', ' + r.choice(BANK['goods'][g]) if r.random() < .3 else d; d = s.case(d); m = s.money(g, 2, 40, bare=r.choice(['', bare]))
                    if r.random() < .3: m = str(r.randrange(2, 60)) + ('' if g not in ('ja', 'zh') else {'ja': '0円', 'zh': '元'}[g])
                    add([d] if not priced else [d + r.choice([' ', ' .... ']) + m] if j else [d, m])
                    if r.random() < .12: add(' '.join(r.choice(BANK['goods'][g]) for _ in range(3)))
            return R, dict(asp=r.choice([.6, .75, 1.33]), shot=r.random() < .05, qr=r.random() < .04)
        if k in ('poster', 'price-tag', 'parking-sign', 'map', 'slides', 'error', 'medicine-label', 'food-label', 'id', 'business-card', 'ticket', 'address', 'homework', 'list', 'timetable', 'recipe', 'cv', 'chat', 'scam-like', 'code'):
            lo, hi = {'poster': (3, 9), 'price-tag': (2, 6), 'parking-sign': (1, 4), 'map': (4, 14), 'slides': (2, 6), 'error': (2, 6), 'medicine-label': (3, 11), 'food-label': (5, 18), 'id': (4, 11), 'business-card': (2, 7), 'ticket': (4, 12), 'address': (2, 6), 'homework': (3, 10), 'list': (3, 12), 'timetable': (2, 5), 'recipe': (6, 15), 'cv': (6, 14), 'chat': (3, 9), 'scam-like': (2, 5), 'code': (3, 12)}[k]
            meta = dict(asp=r.choice([.75, 1.33, 1]), shot=False); P = s.some(k, g, lo, hi)
            if k == 'timetable':
                days = [p for p in s.bank(k, g) if len(p.split()) >= 5 and p.split()[0][-1:] not in '0123456789']
                if r.random() < .5: add(s.case(r.choice(s.bank(k, g)).rstrip('^#')), 1.8)
                if r.random() < .75:
                    d = r.choice(days).split(); add(([''] if r.random() < .5 else [s.word().title()]) + [s.case(x) for x in d], 1, 't'); subj = [p.rstrip('^#') for p in s.bank(k, g) if len(p.split()) == 1]
                    for _ in range(r.randrange(2, 9)): add([r.choice([s.time(g), s.name(g).split()[0]])] + [s.case(r.choice(subj)) if r.random() < .7 else r.choice([s.time(g), '9-5', '8-16', '-']) for _ in d], 1, 't')
                else:
                    n = r.randrange(3, 6)
                    for _ in range(r.randrange(4, 14)): add([s.word().title()] + [s.time(g) for _ in range(n)] if r.random() < .8 else [s.time(g), s.word().title(), s.number(), s.case(r.choice(s.bank(k, g)).rstrip('^#'))], 1, 't')
                pairs(k, 0, 2); return R, dict(asp=r.choice([.75, 1.33]), shot=r.random() < .1)
            for p in P:
                l, v = s.fill(p, g, bare); t = (l + ' ' + v).strip()
                if k == 'poster': add(t, r.choice([1, 1, 1.5, 2.5, 4]), 'c')
                elif k == 'price-tag': add(t, r.choice([1, 1, 3]))
                elif k == 'parking-sign': add(t, r.choice([1, 1.5]), 'c')
                elif k == 'list': add(r.choice(['', '- ', '• ', '□ ']) + t)
                elif k == 'food-label' and r.random() < .6: add([t, r.choice([f'{r.randrange(0, 60)} g', f'{r.randrange(0, 60)}g {r.randrange(1, 90)}%', f'{r.randrange(1, 900)} mg', f'{r.random() * 20:.1f} g'])])
                elif k == 'recipe' and r.random() < .5: add(r.choice([f'{r.randrange(1, 500)} g ', f'{r.randrange(1, 4)} ', '1/2 ']) + r.choice(BANK['goods'][g])); add(t)
                elif k == 'cv': add([t, f'{r.randrange(2005, 2020)} - {r.randrange(2020, 2027)}'] if r.random() < .3 else t); r.random() < .4 and add(s.sentence(g), 1, 'p')
                elif k == 'homework': add((f'{len(R)}' + r.choice([') ', '. ']) if r.random() < .5 else '') + t); r.random() < .5 and add(r.choice([f'{r.randrange(2, 99)} {r.choice("+-x÷×")} {r.randrange(2, 30)} = ____', f'{r.randrange(2, 9)}x + {r.randrange(1, 9)} = {r.randrange(9, 40)}', s.sentence(g).split('.')[0] + '?']))
                elif k == 'chat': add(t if r.random() < .7 else ' '.join(s.sentence(g).split()[: r.randrange(2, 9)]) if g not in ('ja', 'zh') else s.sentence(g)[:14], 1, r.choice('lz'))
                elif k == 'scam-like': add(t if r.random() < .5 else t + '. ' + s.case(r.choice(s.bank(k, g)).rstrip('$')), 1, 'q')
                elif k in ('id', 'ticket') and r.random() < .4: add([t, ' '.join(x for x in s.fill(r.choice(s.bank(k, g)), g, bare))])
                elif k == 'slides': add(t if r.random() < .5 else '• ' + ' '.join(s.sentence(g).split()[:7]), r.choice([1, 2]))
                elif k == 'error': add(t if r.random() < .7 else s.sentence(g), r.choice([1, 1.6]))
                else: add(t, r.choice([1, 1, 1.4]))
            if k == 'poster': add(s.word().title() + ' ' + s.word().title(), 5, 'c'); r.random() < .6 and add([s.date(g), s.time(g)], 1.5, 'c')
            if k == 'price-tag': r.random() < .8 and add(s.case(r.choice(BANK['goods'][g]))); add(s.money(g, 1, 90, bare=bare), r.choice([3, 5, 7]), r.choice('lc')); meta['bar'] = r.random() < .3
            if k == 'parking-sign' and r.random() < .5: add(r.choice(['8AM - 6PM', '8-18 h', '9:00 - 19:00', '7 AM TO 9 AM', '2 HR']), 1, 'c')
            if k == 'id' and r.random() < .25: add('P<UTO' + s.word().upper() + '<<' + s.word().upper() + '<<<<<<<<<<<<'); add(s.number() * 2 + 'UTO' + '<' * 12)
            if k == 'id': meta['asp'] = 1.55
            if k == 'business-card':
                add(s.name(g), r.choice([1, 1.6, 2])); r.random() < .8 and add(s.phone()); r.random() < .7 and add(s.word() + '@' + s.word() + '.com'); r.random() < .5 and add(s.shop('invoice')); meta.update(asp=1.7, qr=r.random() < .08); r.shuffle(R)
            if k == 'ticket': meta.update(asp=r.choice([.5, 2, 2.4, 1.5]), qr=r.random() < .4, bar=r.random() < .4, shot=r.random() < .2); r.shuffle(R)
            if k == 'address': add(s.name(g)); add(s.place(g)); r.random() < .6 and add(s.word().title() + ' ' + s.number()[:5]); meta.update(bar=r.random() < .3, asp=r.choice([1.5, .75, 1.3]))
            if k in ('food-label', 'medicine-label'): meta['bar'] = r.random() < .15
            if k == 'list' and r.random() < .4: R.insert(0, ([s.case(r.choice(s.bank(k, g)[:3]))], 1.3, 'l'))
            if k in ('chat',): meta.update(asp=.47, shot=r.random() < .85); r.random() < .8 and R.insert(0, ([s.name(g)], 1.2, 'l'))
            if k == 'scam-like': meta.update(asp=.47, shot=r.random() < .8); R.insert(0, ([r.choice([s.phone(), s.word().title(), 'Unknown'])], 1.2, 'l')); r.random() < .5 and add('http://' + s.word() + '-' + s.word() + '.' + r.choice(['top', 'xyz', 'info', 'click']), 1, 'q')
            if k == 'error': meta.update(shot=r.random() < .4)
            if k == 'code': meta.update(shot=r.random() < .2)
            if k == 'slides': meta['asp'] = r.choice([1.33, 1.78])
            if k in ('recipe', 'cv', 'homework'): R.insert(0, ([s.word().title() if k != 'cv' else s.name(g)], 2, 'l')); meta['asp'] = .75
            return R, meta


def spread(R, m, r):
    """Rows → lines with places on a page of this shape, as the reader hands them over."""
    asp = m.get('asp', .75); unit = r.uniform(.013, .03) * (1 if asp < 1 else 1.4); total = 0; L = []; y = .04; wide = r.uniform(.8, .92); x0 = (1 - wide) / 2
    def width(t, h): return sum(1.0 if ord(c) > 0x2E80 else .5 for c in t) * h / asp
    for cells, k, a in R:
        h = unit * k
        while max((width(c, h) for c in cells[:1]), default=0) > wide and k > 1.3: k *= .7; h = unit * k
        gap = r.uniform(1.25, 1.7) * h
        if a in 'pq' or (len(cells) == 1 and width(cells[0], h) > wide):
            t = cells[0]; per = max(6, int(wide * (.72 if a == 'q' else 1) / max(1e-6, width('n', h)))); per = per // 2 if t and ord(t[0]) > 0x2E80 else per
            while t:
                cut = len(t) if len(t) <= per else (t.rfind(' ', 0, per) if t.rfind(' ', 0, per) > 0 else per); piece = t[:cut].strip(); t = t[cut:].strip()
                if piece: L.append((piece, x0, y, min(wide, width(piece, h)), h)); y += gap
        elif len(cells) == 1:
            w = min(wide, width(cells[0], h)); x = {'c': (1 - w) / 2, 'r': x0 + wide - w, 'z': x0 + wide - w}.get(a, x0); L.append((cells[0], x, y, w, h)); y += gap
        else:
            n = len(cells); step = wide / n
            for i, c in enumerate(cells):
                if not c: continue
                w = min(step * .95 if n > 2 else wide * .7, width(c, h)); x = x0 + i * step if a == 't' or i < n - 1 else x0 + wide - w; L.append((c, x, y + r.uniform(-.1, .1) * h, w, h))
            y += gap
    if y > .97:
        f = .95 / y; L = [(t, x, yy * f, w, h * f) for t, x, yy, w, h in L]
    # seen from further away, off to one side, or only partly
    z = r.choice([1, 1, 1, .8, .6, .4, .25]); ox, oy = r.uniform(0, 1 - z), r.uniform(0, 1 - z); L = [(t, ox + x * z, oy + yy * z, w * z, h * z) for t, x, yy, w, h in L]
    if r.random() < .3: k = r.uniform(-.2, .2); L = [(t, x, yy + (x - .5) * k * z, w, h) for t, x, yy, w, h in L]
    if r.random() < .15 and len(L) > 6: a = r.randrange(0, len(L) // 2); L = L[a: a + max(4, len(L) * 2 // 3)]
    return L


SWAP = {'0': 'O', 'O': '0', '1': 'l', 'l': 'I', 'e': 'c', 'a': 'o', 'n': 'r', 'm': 'rn', 'S': '5', '5': 'S', 'B': '8', 'i': 'l', 't': 'f', 'u': 'v', 'é': 'e', 'ü': 'u', 'ñ': 'n', 'ä': 'a'}
def misread(L, r):
    p = r.choice([0, 0, 0, .01, .03, .07]); d = r.choice([0, 0, .05, .2, .35]); out = []
    for t, x, y, w, h in L:
        if r.random() < d: continue
        if p: t = ''.join(('' if r.random() < .3 else SWAP.get(c, c)) if r.random() < p else c for c in t)
        if '___' in t and r.random() < .5: t = t.replace('_', '')
        if t.strip(): out.append((t.strip(), x, y, w, h))
    if r.random() < .15:       # things around it that carry words of their own
        for _ in range(r.randrange(1, 4)): out.append((r.choice(['Open', 'EXIT', 'Nokia', 'www', 'New', 'A', 'Pilot', 'Dell', 'No. 5']), r.random() * .8, r.random() * .95, .1, r.uniform(.01, .04)))
    return out or L[:1]


def sample(k, seed):
    m = Maker(seed); r = m.r; g = 'en' if r.random() < .34 else r.choice(LANGS[1:]); g = 'en' if k in ('code', 'map') and r.random() < .7 else g
    for _ in range(9):
        R, meta = m.make(k, g)
        if R: break
    L = misread(spread(R, meta, r), r)
    return L, dict(aspect=meta.get('asp', .75), screenshot=bool(meta.get('shot')), qr=bool(meta.get('qr')), bar=bool(meta.get('bar'))), g


if __name__ == '__main__':
    for k in KINDS:
        L, m, g = sample(k, 7); print('==', k, g, m); print('\n'.join(f'{l[1]:.2f} {l[2]:.2f} {l[4]:.3f} {l[0][:80]}' for l in L[:7]))
