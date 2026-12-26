"""Draws the made papers of set/*.txt as pictures: paper, crease, table, tilt, dark, blur. Everything on them is invented."""
import glob, hashlib, json, math, os, random, sys, textwrap
import cv2, numpy as np
from PIL import Image, ImageDraw, ImageFont

FD = os.environ.get('FONTS', '/tmp/u/fonts/')


def hits(*p):
    for x in p:
        g = sorted(glob.glob(x, recursive=True))
        if g: return g[0]


U = '/usr/share/fonts/**/'
SANS = hits(U + 'LiberationSans-Regular.ttf', U + 'DejaVuSans.ttf'); BOLD = hits(U + 'LiberationSans-Bold.ttf', U + 'DejaVuSans-Bold.ttf')
SERIF = hits(U + 'LiberationSerif-Regular.ttf', U + 'DejaVuSerif.ttf'); MONO = hits(U + 'LiberationMono-Regular.ttf', U + 'DejaVuSansMono.ttf')
HI = hits(U + 'NotoSansDevanagari*Regular*', U + 'Lohit-Devanagari.ttf') or FD + 'kalam-devanagari-400-normal.ttf'
CJK = hits(U + 'NotoSansCJK*Regular*')
OWN = {'till': 'share-tech-mono', 'hand': 'caveat', 'hand2': 'patrick-hand', 'marker': 'permanent-marker'}


def font(kind, size, lang):
    if lang in ('ja', 'zh', 'ko'): return ImageFont.truetype(CJK, size, index={'ja': 0, 'ko': 1, 'zh': 2}[lang])
    if lang == 'hi': return ImageFont.truetype(HI, size)
    p = {'sans': SANS, 'bold': BOLD, 'serif': SERIF, 'mono': MONO}.get(kind) or FD + OWN[kind] + '-latin-400-normal.ttf'
    return ImageFont.truetype(p, size)


def ean(d, x, y, w, h, code):
    L = '0001101 0011001 0010011 0111101 0100011 0110001 0101111 0111011 0110111 0001011'.split()
    P = ['LLLLLL', 'LLGLGG', 'LLGGLG', 'LLGGGL', 'LGLLGG', 'LGGLLG', 'LGGGLL', 'LGLGLG', 'LGLGGL', 'LGGLGL']
    c = ('0' * 13 + code)[-13:]; R = lambda s: ''.join('10'[int(b)] for b in s)
    bits = '101' + ''.join(L[int(n)] if p == 'L' else R(L[int(n)])[::-1] for n, p in zip(c[1:7], P[int(c[0])])) + '01010' + ''.join(R(L[int(n)]) for n in c[7:]) + '101'
    b = max(2, w // len(bits))
    for i, v in enumerate(bits):
        if v == '1': d.rectangle([x + i * b, y, x + i * b + b - 1, y + h], fill='black')


def looks(layout, rnd):
    c = rnd.choice
    return {
        'roll': (620, 26, c(['till', 'mono']), (30, 30, 35), (250, 250, 247), 36),
        'a4': (1240, 27, c(['sans', 'serif', 'sans']), (20, 20, 25), (252, 252, 250), 110),
        'card': (1050, 34, 'sans', (25, 25, 40), c([(255, 255, 255), (244, 240, 230), (232, 240, 248)]), 60),
        'passport': (1250, 33, 'mono', (30, 30, 60), (226, 234, 240), 50),
        'poster': (1000, 40, 'bold', c([(250, 250, 250), (255, 240, 200)]), c([(150, 40, 40), (25, 60, 110), (40, 90, 70)]), 70),
        'label': (800, 29, 'sans', (20, 20, 20), (255, 255, 255), 40),
        'tag': (760, 34, 'sans', (20, 20, 20), c([(255, 255, 255), (255, 232, 90)]), 36),
        'sign': (760, 64, 'bold', c([(170, 20, 30), (10, 100, 50)]), (250, 250, 250), 50),
        'board': (1500, 62, c(['marker', 'hand']), c([(20, 40, 120), (20, 20, 20), (150, 20, 30)]), (243, 245, 246), 90),
        'note': (900, 62, c(['hand', 'hand2']), (35, 40, 90), c([(255, 250, 235), (255, 240, 140), (250, 250, 250)]), 60),
        'chat': (1170, 42, 'sans', (15, 15, 15), (255, 255, 255), 40), 'shot': (1170, 40, 'sans', (20, 20, 20), (255, 255, 255), 60),
        'screen': (1400, 40, 'mono', (235, 240, 255), c([(20, 60, 170), (18, 20, 26)]), 90),
        'book': (900, 30, 'serif', (25, 22, 20), (247, 241, 226), 100), 'slide': (1600, 50, 'sans', (30, 40, 70), (255, 255, 255), 110),
        'sheet': (1200, 32, 'sans', (20, 20, 20), (255, 255, 255), 30), 'plain': (900, 40, 'sans', (0, 0, 0), (255, 255, 255), 60)}[layout]


def paper(layout, lang, lines, rnd):
    W, base, fk, ink, bg, pad = looks(layout, rnd)
    if layout == 'board' and any(l.startswith('#') for l in lines): fk, ink, bg = 'hand2', (245, 245, 240), (38, 42, 40)
    asian = lang in ('ja', 'zh')
    im = Image.new('RGB', (W, 5000), bg); d = ImageDraw.Draw(im); y = pad
    if layout in ('shot', 'chat'):
        d.text((80, 24), '9:41', font=font('bold', 36, 'en'), fill=ink); d.rounded_rectangle([W - 130, 30, W - 70, 58], 8, outline=ink, width=3); y = 110

    def wrap(t, fo, mw):
        out, cur = [], ''
        for tok in (list(t) if asian else t.split(' ')):
            j = cur + ('' if asian or not cur else ' ') + tok
            if cur and d.textlength(j, font=fo) > mw: out.append(cur); cur = tok
            else: cur = j
        return out + [cur]

    for l in lines:
        big, al, f = base, 'l', fk
        if l.startswith('%'):
            t = l[1:].split(' ', 1); huge = 'BIG' in t[0]; s = 460 if huge else 200
            if 'QR' in t[0]:
                m = cv2.QRCodeEncoder.create().encode(t[1] if len(t) > 1 else 'SAMPLE-' + str(rnd.randrange(10 ** 8)))
                im.paste(Image.fromarray(m).convert('RGB').resize((s, s), Image.NEAREST), ((W - s) // 2 if huge else W - s - pad, y)); y += s + 20
            else: ean(d, (W - 400) // 2, y, 400, 150, t[1] if len(t) > 1 else '0012345678905'); y += 190
            continue
        if layout == 'chat' and l[:2] in ('L:', 'R:'):
            fo = font('sans', 42, lang); wr = wrap(l[2:].strip(), fo, 720); w = max(d.textlength(x, font=fo) for x in wr) + 60; h = len(wr) * 54 + 36
            x = 30 if l[0] == 'L' else W - w - 30; d.rounded_rectangle([x, y, x + w, y + h], 36, fill=(232, 232, 236) if l[0] == 'L' else (20, 125, 250))
            for i, t in enumerate(wr): d.text((x + 30, y + 18 + i * 54), t, font=fo, fill=(15, 15, 15) if l[0] == 'L' else 'white')
            y += h + 24; continue
        if l == '---': d.line([pad, y + 10, W - pad, y + 10], fill=ink, width=2); y += 26; continue
        if l.startswith('## '): l = l[3:]; big = int(base * 1.25); f = 'bold'
        elif l.startswith('# '):
            l = l[2:]; big = int(base * (2 if layout in ('sign', 'tag') else 1.7)); f = fk if fk in OWN and fk != 'till' else 'bold'
            if layout in ('roll', 'poster', 'sign', 'board', 'tag'): al = 'c'
        elif l.startswith('> '): l = l[2:]; al = 'c'
        elif l.startswith('~ '): l = l[2:]
        elif layout in ('poster', 'sign'): al = 'c'
        cells = [c.strip() for c in l.split('|')]; fo = font(f, big, lang); n = len(cells)
        if layout in ('board', 'note'): y += rnd.randrange(6)
        if n == 2 and layout != 'sheet':
            d.text((pad, y), cells[0], font=fo, fill=ink); w = d.textlength(cells[1], font=fo)
            if d.textlength(cells[0], font=fo) + w > W - 2 * pad - 20: y += int(big * 1.3)
            d.text((W - pad - w, y), cells[1], font=fo, fill=ink); y += int(big * 1.5)
        elif n > 1:
            step = (W - 2 * pad) / n
            for i, c in enumerate(cells):
                fx = fo
                while d.textlength(c, font=fx) > step - 8 and fx.size > 14: fx = font(f, fx.size - 2, lang)
                d.text((pad + i * step, y), c, font=fx, fill=ink)
                if layout == 'sheet': d.rectangle([pad + i * step - 6, y - 8, pad + (i + 1) * step - 6, y + int(big * 1.5) - 8], outline=(190, 190, 190))
            y += int(big * 1.5)
        else:
            for o in wrap(cells[0], fo, W - 2 * pad):
                w = d.textlength(o, font=fo); x = (W - w) // 2 if al == 'c' else pad + (rnd.randrange(14) if layout in ('board', 'note') else 0)
                d.text((x, y), o, font=fo, fill=ink); y += int(big * 1.38)
        if layout in ('a4', 'book', 'poster', 'slide'): y += int(base * .35)
    least = {'a4': 1700, 'shot': 2200, 'chat': 2300, 'card': 600, 'board': 900, 'book': 1300, 'slide': 900, 'sign': 900, 'screen': 800, 'passport': 850}.get(layout, 0)
    return im.crop((0, 0, W, max(y + pad, least)))


def photo(im, cond, rnd, layout):
    """The paper as a phone would see it: lying on something, a crease, a shadow, a tilt."""
    if layout in ('chat', 'shot', 'sheet') or (cond == 'flat' and layout not in ('sign', 'board', 'roll')): return im
    a = np.array(im)[:, :, ::-1].astype(np.float32); h, w = a.shape[:2]; yy, xx = np.mgrid[0:h, 0:w]
    fold = 1 - .10 * np.exp(-((yy - h * rnd.uniform(.3, .7)) / (h * .012)) ** 2) - .05 * np.exp(-((xx - w * rnd.uniform(.3, .7)) / (w * .02)) ** 2)
    a *= (fold * (.90 + .10 * np.cos(xx / w * 3 + yy / h * 2 + rnd.random() * 6)))[:, :, None]
    W, H = int(w * 1.25), int(h * 1.25); r = np.random.RandomState(rnd.randrange(10 ** 6))
    bg = np.ones((H, W, 3), np.float32) * np.array(rnd.choice([(70, 95, 130), (120, 110, 100), (60, 60, 62), (150, 165, 175)]), np.float32)
    bg *= (.8 + .4 * cv2.resize(r.rand(max(2, H // 90), W // 6).astype(np.float32), (W, H)))[:, :, None]
    k = {'crooked': .09, 'dark': .03, 'blur': .04}.get(cond, .015); an = math.radians(rnd.choice([-1, 1]) * rnd.uniform(6, 13) if cond == 'crooked' else rnd.uniform(-2, 2))
    c = np.float32([[-w / 2, -h / 2], [w / 2, -h / 2], [w / 2, h / 2], [-w / 2, h / 2]]); rot = np.float32([[math.cos(an), -math.sin(an)], [math.sin(an), math.cos(an)]])
    q = c @ rot.T * (.9 if cond == 'crooked' else .96) + np.float32([[rnd.uniform(-k, k) * w, rnd.uniform(-k, k) * h] for _ in range(4)]) + np.float32([W / 2, H / 2])
    M = cv2.getPerspectiveTransform(np.float32([[0, 0], [w, 0], [w, h], [0, h]]), q.astype(np.float32))
    wa = cv2.warpPerspective(a, M, (W, H), flags=cv2.INTER_AREA); ma = cv2.warpPerspective(np.ones((h, w), np.float32), M, (W, H))
    bg *= 1 - .45 * cv2.GaussianBlur(np.roll(ma, (14, 12), (0, 1)), (0, 0), 14)[:, :, None]
    o = bg * (1 - ma[:, :, None]) + wa * ma[:, :, None]
    if cond == 'dark':
        yy, xx = np.mgrid[0:H, 0:W]
        o *= (.20 + .30 * np.exp(-(((xx - W * rnd.random()) / (W * .6)) ** 2 + ((yy - H * .4) / (H * .6)) ** 2)))[:, :, None]; o *= np.float32([.75, .92, 1.1])
    if cond == 'blur': o = cv2.GaussianBlur(cv2.filter2D(o, -1, np.eye(9, dtype=np.float32) / 9), (0, 0), 1.1)
    m = 1600 / max(H, W)
    if m < 1: o = cv2.resize(o, None, fx=m, fy=m, interpolation=cv2.INTER_AREA)
    o += r.randn(*o.shape) * (7 if cond == 'dark' else 3)
    return Image.fromarray(np.clip(o, 0, 255).astype(np.uint8)[:, :, ::-1])


def cases(folder, names='[abc].txt'):
    out, cur = [], None
    for f in sorted(glob.glob(folder + '/' + names)):
        for l in open(f, encoding='utf-8').read().split('\n'):
            if l.startswith('@'):
                p = l.split(); cur = dict(id=p[1], ok=[p[2]], layout=p[3], lang=p[4], cond=p[5], apart=p[0] == '@!', lines=[]); out.append(cur)
            elif l.strip(): cur['lines'].append(l)
    return out


if __name__ == '__main__':
    OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True)
    C = cases(os.path.dirname(os.path.abspath(__file__)) + '/set', sys.argv[2] if len(sys.argv) > 2 else '[abc].txt')
    for c in C:
        rnd = random.Random(int(hashlib.sha256(c['id'].encode()).hexdigest()[:8], 16))
        im = photo(paper(c['layout'], c['lang'], c['lines'], rnd), c['cond'], rnd, c['layout'])
        if max(im.size) > 2600: im.thumbnail((2600, 2600))
        if c['layout'] in ('chat', 'shot'): im.save(f"{OUT}/{c['id']}.png", optimize=True)
        else: im.save(f"{OUT}/{c['id']}.jpg", quality=84)
    json.dump([{k: v for k, v in c.items() if k != 'lines'} for c in C], open(OUT + '/made.json', 'w'))
    print(len(C))
