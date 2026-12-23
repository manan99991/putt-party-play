"""The eight Google Play pictures: a short headline above each whole phone screen, neon on black, nothing cut.

python3 store_slides.py <folder with store-*.png from StoreShotsTest> <out folder>
Writes 1.png … 8.png (1080 x 2160, Google's limit is twice as tall as wide) and all-eight.png side by side. Uploads nothing.
"""
import sys, os
from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(HERE, "..", "app", "src", "main", "res", "font", "nunito_bold.ttf")
W, H = 1080, 2160
LIME = (200, 250, 90)
SLIDES = [
    ("1-found", "4 receipts,\n1 Excel sheet", (200, 250, 90)),
    ("2-face", "Funny faces\non any video", (255, 90, 200)),
    ("3-space", "Get your\nspace back", (90, 170, 255)),
    ("4-scam", "Is it a scam?\nAsk first", (255, 100, 90)),
    ("5-scan", "Paper to\na clean scan", (120, 230, 255)),
    ("6-sign", "Sign it.\nSend it.", (150, 110, 255)),
    ("7-built", "Build your\nown tool", (200, 250, 90)),
    ("8-private", "Hide\nwhat's private", (90, 230, 170)),
]


def whole(shot, note):
    """The screen down to its last whole row, then the phone's own bar: nothing stops half way."""
    if not os.path.exists(note):
        return shot
    cut, end = map(int, open(note).read().split())
    if cut >= end:
        return shot
    out = Image.new("RGB", (shot.width, cut + shot.height - end))
    out.paste(shot.crop((0, 0, shot.width, cut)), (0, 0)); out.paste(shot.crop((0, end, shot.width, shot.height)), (0, cut))
    return out


def slide(shot, words, glow):
    out = Image.new("RGB", (W, H), (0, 0, 0))
    halo = Image.new("RGB", (W, H), (0, 0, 0))
    d = ImageDraw.Draw(halo)
    d.ellipse([90, 420, W - 90, 1900], fill=tuple(int(c * 0.42) for c in glow))
    out = Image.blend(out, halo.filter(ImageFilter.GaussianBlur(170)), 1.0)
    d = ImageDraw.Draw(out)
    size = 92
    while True:
        f = ImageFont.truetype(FONT, size)
        lines = words.split("\n")
        if len(lines) <= 2 and all(d.textlength(x, font=f) <= W - 140 for x in lines):
            break
        size -= 4
    lh = int(size * 1.14)
    top = 60 + (250 - lh * len(lines)) // 2
    # The last line in the brand's lime, with its own light.
    for i, x in enumerate(lines):
        col = LIME if i == len(lines) - 1 else (255, 255, 255)
        at = ((W - d.textlength(x, font=f)) / 2, top + i * lh)
        if col == LIME:
            g = Image.new("RGB", (W, H), (0, 0, 0)); ImageDraw.Draw(g).text(at, x, font=f, fill=(90, 120, 30))
            out = Image.composite(Image.new("RGB", (W, H), LIME), out, g.filter(ImageFilter.GaussianBlur(22)).convert("L").point(lambda v: int(v * 0.5)))
            d = ImageDraw.Draw(out)
        d.text(at, x, font=f, fill=col)
    # Never wider than the picture allows; a shorter screen simply ends higher.
    k = min((H - 350 - 60) / shot.height, (W - 150) / shot.width)
    room = int(shot.height * k)
    s = shot.convert("RGB").resize((int(shot.width * k), room), Image.LANCZOS)
    x0, y0, r = (W - s.width) // 2, 350, 58
    ring = Image.new("RGB", (W, H), (0, 0, 0))
    ImageDraw.Draw(ring).rounded_rectangle([x0 - 10, y0 - 10, x0 + s.width + 10, y0 + room + 10], r + 10, outline=glow, width=12)
    soft = ring.filter(ImageFilter.GaussianBlur(20))
    out = Image.composite(Image.new("RGB", (W, H), glow), out, soft.convert("L").point(lambda v: min(255, int(v * 1.3))))
    ImageDraw.Draw(out).rounded_rectangle([x0 - 8, y0 - 8, x0 + s.width + 8, y0 + room + 8], r + 8, fill=(12, 12, 18), outline=glow, width=4)
    m = Image.new("L", s.size, 0); ImageDraw.Draw(m).rounded_rectangle([0, 0, s.width - 1, s.height - 1], r, fill=255)
    out.paste(s, (x0, y0), m)
    return out


def main():
    src, dst = sys.argv[1], sys.argv[2]
    os.makedirs(dst, exist_ok=True)
    made = []
    for n, (name, words, glow) in enumerate(SLIDES, 1):
        s = slide(whole(Image.open(os.path.join(src, f"store-{name}.png")).convert("RGB"), os.path.join(src, f"store-{name}.txt")), words, glow)
        s.save(os.path.join(dst, f"{n}.png")); made.append(s)
    k = 540; h = k * H // W
    sheet = Image.new("RGB", (k * 8 + 20 * 9, h + 40), (24, 24, 30))
    for i, s in enumerate(made):
        sheet.paste(s.resize((k, h), Image.LANCZOS), (20 + i * (k + 20), 20))
    sheet.save(os.path.join(dst, "all-eight.png"))


main()
