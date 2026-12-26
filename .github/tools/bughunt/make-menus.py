#!/usr/bin/env python3
"""Restaurant menus in Chinese, Japanese, Hindi and Spanish (plus English), drawn like real ones: two columns, sections, prices,
a slight tilt and photo noise. OUT/menus/<lang>-NN.jpg + OUT/menus/truth.tsv (file, lang, dish, price).
Fonts: Noto (apt fonts-noto-cjk fonts-noto-core)."""
import glob, os, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

out = os.path.join(sys.argv[1], "menus"); os.makedirs(out, exist_ok=True)
import subprocess
def font(pats, size, lang="en"):
    for p in pats:
        for f in glob.glob(f"/usr/share/fonts/**/{p}", recursive=True): return ImageFont.truetype(f, size, index=2 if lang == "zh" and f.endswith(".ttc") else 0)
    f = subprocess.run(["fc-match", "-f", "%{file}", f":lang={lang}"], capture_output=True, text=True).stdout.strip()
    return ImageFont.truetype(f, size) if f else ImageFont.load_default(size)
F = {"zh": ["NotoSansCJK-Regular.ttc", "NotoSerifCJK-Regular.ttc"], "ja": ["NotoSansCJK-Regular.ttc"], "hi": ["NotoSansDevanagari-Regular.ttf"],
     "es": ["NotoSans-Regular.ttf", "DejaVuSans.ttf"], "en": ["NotoSans-Regular.ttf", "DejaVuSans.ttf"]}
MENUS = {
 "zh": ("¥", [("凉菜", ["拍黄瓜", "夫妻肺片", "皮蛋豆腐"]), ("热菜", ["宫保鸡丁", "麻婆豆腐", "鱼香肉丝", "红烧肉"]), ("主食", ["扬州炒饭", "牛肉面", "小笼包"])]),
 "ja": ("円", [("前菜", ["枝豆", "冷奴", "唐揚げ"]), ("定食", ["焼き魚定食", "とんかつ定食", "親子丼"]), ("麺類", ["醤油ラーメン", "天ぷらうどん", "ざるそば"])]),
 "hi": ("₹", [("स्टार्टर", ["पनीर टिक्का", "समोसा", "आलू टिक्की"]), ("मुख्य व्यंजन", ["दाल मखनी", "पालक पनीर", "चना मसाला", "बटर चिकन"]), ("रोटी", ["बटर नान", "तंदूरी रोटी", "लच्छा पराठा"])]),
 "es": ("€", [("Entrantes", ["Croquetas de jamón", "Patatas bravas", "Gazpacho andaluz"]), ("Principales", ["Paella valenciana", "Pulpo a la gallega", "Secreto ibérico", "Merluza en salsa verde"]), ("Postres", ["Flan casero", "Churros con chocolate", "Tarta de queso"])]),
 "en": ("$", [("Starters", ["Tomato soup", "Garlic bread", "Caesar salad"]), ("Mains", ["Grilled salmon", "Ribeye steak 12oz", "Mushroom risotto", "Fish and chips"]), ("Desserts", ["Apple pie", "Chocolate brownie", "Vanilla ice cream"])]),
}
rows = []
for lang, (cur, secs) in MENUS.items():
    for n in range(3):
        random.seed(f"{lang}{n}")
        W, H = 1500, 2000; im = Image.new("RGB", (W, H), random.choice([(250, 246, 235), (255, 255, 255), (30, 30, 34)]))
        dark = im.getpixel((0, 0))[0] < 100; ink = (240, 240, 230) if dark else (25, 25, 25)
        d = ImageDraw.Draw(im); big, mid, small = font(F[lang], 84, lang), font(F[lang], 50, lang), font(F[lang], 44, lang)
        d.text((W // 2 - 220, 60), {"zh": "菜单", "ja": "お品書き", "hi": "मेनू", "es": "Carta", "en": "Menu"}[lang], fill=ink, font=big)
        cols = 2 if n == 1 else 1; y0 = 230; x = 90; y = y0
        per = sum(len(s[1]) + 2 for s in secs) // cols + 1; k = 0
        for sec, dishes in secs:
            if cols == 2 and k >= per and x == 90: x, y = W // 2 + 40, y0
            d.text((x, y), sec, fill=(180, 60, 40), font=mid); y += 90; k += 2
            for dish in dishes:
                p = random.choice([8, 12, 15, 18, 22, 28, 35, 48, 120, 180, 260, 380, 450, 680, 980])
                ptxt = f"{cur}{p}" if cur in "$€₹¥" and lang != "ja" else f"{p}{cur}"
                if lang == "es": ptxt = f"{p},50 €" if n == 2 else f"{p}€"
                if lang == "en": ptxt = f"${p}.95"
                right = (W // 2 - 40 if cols == 2 and x == 90 else W - 90)
                d.text((x, y + 44), dish, fill=ink, font=small, anchor="ls")
                tw = d.textlength(ptxt, font=small); d.text((right - tw, y + 44), ptxt, fill=ink, font=small, anchor="ls")
                if n == 0: d.line([(x + d.textlength(dish, font=small) + 15, y + 30), (right - tw - 15, y + 30)], fill=ink, width=1)
                rows.append((f"{lang}-{n:02d}.jpg", lang, dish, ptxt)); y += 72; k += 1
            y += 30
        if n == 2: im = im.rotate(3.5, expand=True, fillcolor=(120, 110, 100))
        im = im.filter(ImageFilter.GaussianBlur(0.8))
        im.save(os.path.join(out, f"{lang}-{n:02d}.jpg"), quality=78)
open(os.path.join(out, "truth.tsv"), "w").write("".join("\t".join(r) + "\n" for r in rows))
print(f"MENUS| {len(set(r[0] for r in rows))} menus, {len(rows)} dishes")
