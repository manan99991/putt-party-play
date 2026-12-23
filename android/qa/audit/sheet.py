"""Contact sheets of a script's screenshots (six to a sheet), so many screens can be looked at together."""
import sys, os
from PIL import Image, ImageDraw, ImageFont
o = sys.argv[1]; fs = sorted(f for f in os.listdir(o) if f.endswith(".png"))
ft = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 20)
for k in range(0, len(fs), 6):
    g = fs[k:k + 6]; W, H = 540, 1200; s = Image.new("RGB", (W * len(g) + 8 * len(g), H + 30), "white"); d = ImageDraw.Draw(s)
    for i, f in enumerate(g):
        im = Image.open(f"{o}/{f}").convert("RGB"); im.thumbnail((W, H)); s.paste(im, (i * (W + 8), 30)); d.text((i * (W + 8) + 4, 3), f[:-4][:46], fill="black", font=ft)
    s.save(f"{o}/sheet{k // 6 + 1:02d}.jpg", quality=80)
for f in fs: Image.open(f"{o}/{f}").convert("RGB").save(f"{o}/{f[:-4]}.jpg", quality=82); os.remove(f"{o}/{f}")
