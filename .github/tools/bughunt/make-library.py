#!/usr/bin/env python3
"""A photo library to put on the simulated iPhone (simctl addmedia): 120 different photos, 20 exact copies, 20 re-saved
smaller copies (same picture), 6 videos, and a 40 s clip whose only action is 24–30 s (Pick a moment).
OUT/library/* + OUT/library-truth.tsv; OUT/highlight.mp4."""
import os, random, subprocess, sys
from PIL import Image, ImageDraw, ImageFilter
out = sys.argv[1]; lib = os.path.join(out, "library"); os.makedirs(lib, exist_ok=True)
random.seed(3); truth = []
for i in range(120):
    w, h = random.choice([(4032, 3024), (3024, 4032), (1920, 1080)])
    im = Image.new("RGB", (w // 4, h // 4), tuple(random.randrange(256) for _ in range(3))); d = ImageDraw.Draw(im)
    for _ in range(25):
        x, y = random.randrange(im.width), random.randrange(im.height); r = random.randrange(20, 200)
        d.ellipse([x - r, y - r, x + r, y + r], fill=tuple(random.randrange(256) for _ in range(3)))
    im = im.resize((w, h)).filter(ImageFilter.GaussianBlur(2)); name = f"IMG_{1000 + i}.jpg"; im.save(os.path.join(lib, name), quality=90)
    if i < 20: im.save(os.path.join(lib, f"IMG_{5000 + i}.jpg"), quality=90); truth.append((name, f"IMG_{5000 + i}.jpg", "exact"))
    elif i < 40: im.resize((w // 2, h // 2)).save(os.path.join(lib, f"IMG_{6000 + i}.jpg"), quality=70); truth.append((name, f"IMG_{6000 + i}.jpg", "resaved"))
for i in range(6):
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", f"testsrc2=size=1920x1080:rate=30:duration={8 + i * 4}", "-f", "lavfi", "-i", "sine=f=330",
                    "-shortest", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", os.path.join(lib, f"VID_{i}.mp4")], check=False)
# highlight: still frame + quiet, then 24-30 s moving and loud
hl = os.path.join(out, "highlight.mp4")
subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=0x406080:s=1280x720:r=30:d=40", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=6",
    "-f", "lavfi", "-i", "anoisesrc=a=0.01:d=40", "-f", "lavfi", "-i", "sine=f=880:d=6",
    "-filter_complex", "[1:v]setpts=PTS+24/TB[m];[0:v][m]overlay=enable='between(t,24,30)'[v];[3:a]adelay=24000|24000,volume=4[b];[2:a][b]amix=inputs=2:duration=first[a]",
    "-map", "[v]", "-map", "[a]", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-t", "40", hl], check=False)
open(os.path.join(out, "library-truth.tsv"), "w").write("".join("\t".join(t) + "\n" for t in truth))
print("LIBRARY|", len(os.listdir(lib)), "items;", len(truth), "copies; highlight", os.path.exists(hl))
