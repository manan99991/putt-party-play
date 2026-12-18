#!/usr/bin/env python3
"""Make-believe test media for the effects reference engine.

Nothing here is a real photo or video of anyone. Everything is drawn from shapes and
noise so the reference engine and its output tests have something to chew on without
ever touching a real person's media (the project's standing rule).

Outputs (into the given dir):
  subject_rgba/NNN.png   a moving "person" cut-out on a transparent square (the user, already matted)
  ad_clip/NNN.png        a bright looping "advert" clip (for the billboard screen)
  plate_billboard.png    a street scene with a blank billboard panel + its 4 screen corners in corners.json
"""
import json
import math
import os
import sys

import numpy as np
from PIL import Image, ImageDraw


def _ease(t):
    return 0.5 - 0.5 * math.cos(2 * math.pi * t)  # seamless 0..1..0


def subject_frames(out, n=24, size=480):
    """A simple character: body + head + one waving arm, on transparent. Loops."""
    os.makedirs(out, exist_ok=True)
    for i in range(n):
        t = i / n
        img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        cx = size * (0.5 + 0.015 * math.sin(2 * math.pi * t))
        bob = size * 0.012 * math.sin(2 * math.pi * t * 2)
        # torso
        tw, th = size * 0.30, size * 0.40
        ty = size * 0.46 + bob
        d.rounded_rectangle([cx - tw / 2, ty, cx + tw / 2, ty + th], radius=size * 0.06,
                            fill=(60, 120, 220, 255))
        # head
        hr = size * 0.12
        hy = ty - hr * 1.5 + bob
        d.ellipse([cx - hr, hy - hr, cx + hr, hy + hr], fill=(240, 205, 170, 255))
        # waving arm
        ang = math.radians(20 + 55 * _ease(t))
        sh = (cx + tw / 2 - size * 0.02, ty + size * 0.04)
        hand = (sh[0] + math.cos(-ang) * size * 0.26, sh[1] + math.sin(-ang) * size * 0.26)
        d.line([sh, hand], fill=(60, 120, 220, 255), width=int(size * 0.055))
        d.ellipse([hand[0] - size * 0.035, hand[1] - size * 0.035,
                   hand[0] + size * 0.035, hand[1] + size * 0.035], fill=(240, 205, 170, 255))
        # legs
        ly = ty + th
        for s in (-1, 1):
            lx = cx + s * tw * 0.22
            d.line([(lx, ly), (lx, ly + size * 0.16)], fill=(40, 46, 70, 255), width=int(size * 0.05))
        img.save(os.path.join(out, f"{i:03d}.png"))
    return n


def ad_frames(out, n=24, w=640, h=360):
    """A looping advert: gradient sweep + bouncing word, reads clearly as 'a clip playing'."""
    os.makedirs(out, exist_ok=True)
    for i in range(n):
        t = i / n
        arr = np.zeros((h, w, 3), np.float32)
        xs = np.linspace(0, 1, w)[None, :]
        phase = (xs + t) % 1.0
        arr[..., 0] = 0.9 * (0.5 + 0.5 * np.sin(2 * math.pi * (phase)))
        arr[..., 1] = 0.5 * (0.5 + 0.5 * np.sin(2 * math.pi * (phase + 0.33)))
        arr[..., 2] = 0.9 * (0.5 + 0.5 * np.sin(2 * math.pi * (phase + 0.66)))
        img = Image.fromarray((np.clip(arr, 0, 1) * 255).astype(np.uint8))
        d = ImageDraw.Draw(img)
        word = "SALE  50%"
        tw = d.textlength(word)
        bx = (w - tw) / 2
        by = h * 0.4 + h * 0.18 * math.sin(2 * math.pi * t)
        d.text((bx + 2, by + 2), word, fill=(0, 0, 0))
        d.text((bx, by), word, fill=(255, 255, 255))
        img.save(os.path.join(out, f"{i:03d}.png"))
    return n


def billboard_plate(path, w=1280, h=720):
    """A flat street scene with a blank, perspective-skewed billboard panel.
    The panel's 4 corners (TL,TR,BR,BL) are saved beside it so the compositor knows where to put the clip."""
    img = Image.new("RGB", (w, h))
    d = ImageDraw.Draw(img)
    # sky gradient
    for y in range(int(h * 0.62)):
        f = y / (h * 0.62)
        d.line([(0, y), (w, y)], fill=(int(120 + 90 * f), int(150 + 80 * f), int(210 + 30 * f)))
    # ground
    d.rectangle([0, int(h * 0.62), w, h], fill=(70, 72, 80))
    for k in range(1, 6):  # road markings for depth
        y = int(h * 0.64 + (h * 0.34) * (k / 6) ** 1.6)
        d.line([(w * 0.5 - w * 0.02 * k, y), (w * 0.5 + w * 0.02 * k, y)], fill=(210, 200, 120), width=2 + k)
    # a couple of buildings
    d.rectangle([w * 0.03, h * 0.30, w * 0.20, h * 0.62], fill=(90, 95, 110))
    d.rectangle([w * 0.80, h * 0.26, w * 0.97, h * 0.62], fill=(84, 88, 104))
    # billboard frame + the panel (tilted, so it needs a perspective fit, not a flat paste)
    corners = [(w * 0.30, h * 0.12), (w * 0.70, h * 0.18), (w * 0.70, h * 0.50), (w * 0.30, h * 0.44)]
    pole = [(w * 0.48, h * 0.50), (w * 0.52, h * 0.50), (w * 0.52, h * 0.62), (w * 0.48, h * 0.62)]
    d.polygon(pole, fill=(50, 52, 58))
    frame = [(cx, cy) for cx, cy in corners]
    exp = []
    cx0 = sum(p[0] for p in frame) / 4
    cy0 = sum(p[1] for p in frame) / 4
    for px, py in frame:
        exp.append((px + (1 if px > cx0 else -1) * 14, py + (1 if py > cy0 else -1) * 14))
    d.polygon(exp, fill=(30, 30, 34))        # dark billboard frame
    d.polygon(frame, fill=(200, 200, 205))   # blank white panel
    img.save(path)
    with open(os.path.splitext(path)[0] + "_corners.json", "w") as f:
        json.dump({"corners_tl_tr_br_bl": corners, "w": w, "h": h}, f)
    return corners


def scene_frames(out, kind, n=24, w=720, h=1280):
    """An animated background scene. kind in {'tokyo','beach'}. Loops seamlessly."""
    os.makedirs(out, exist_ok=True)
    rng = np.random.default_rng(7)
    if kind == "tokyo":
        lights = rng.random((80, 3))   # x, y, hue
    for i in range(n):
        t = i / n
        arr = np.zeros((h, w, 3), np.float32)
        ys = np.linspace(0, 1, h)[:, None]
        if kind == "tokyo":
            # night sky to neon glow at street level
            arr[..., 0] = 0.05 + 0.10 * ys
            arr[..., 1] = 0.02 + 0.05 * ys
            arr[..., 2] = 0.12 + 0.22 * ys
            img = Image.fromarray((np.clip(arr, 0, 1) * 255).astype(np.uint8))
            d = ImageDraw.Draw(img, "RGBA")
            for lx, ly, hue in lights:  # drifting neon signs
                x = (lx + 0.02 * math.sin(2 * math.pi * (t + hue))) * w
                y = ly * h * 0.8
                col = Image.new("RGB", (1, 1))
                r = int(128 + 127 * math.sin(2 * math.pi * hue))
                g = int(128 + 127 * math.sin(2 * math.pi * (hue + 0.33)))
                b = int(128 + 127 * math.sin(2 * math.pi * (hue + 0.66)))
                s = w * (0.012 + 0.02 * hue)
                d.rectangle([x, y, x + s, y + s * 2.4], fill=(r, g, b, 210))
        else:  # beach
            arr[..., 0] = 0.95 - 0.25 * ys
            arr[..., 1] = 0.80 - 0.10 * ys
            arr[..., 2] = 0.55 + 0.25 * ys
            # sea band with rolling waves
            sea = (ys > 0.52).astype(np.float32)
            wave = 0.06 * np.sin(np.linspace(0, 12, w)[None, :] + 2 * math.pi * t)
            arr[..., 2] += sea * (0.25 + wave)
            arr[..., 1] += sea * (0.10 + wave * 0.5)
            img = Image.fromarray((np.clip(arr, 0, 1) * 255).astype(np.uint8))
            d = ImageDraw.Draw(img, "RGBA")
            sx = int(w * (0.5 + 0.03 * math.sin(2 * math.pi * t)))
            d.ellipse([sx - 70, h * 0.12, sx + 70, h * 0.12 + 140], fill=(255, 245, 200, 230))
        img.save(os.path.join(out, f"{i:03d}.png"))
    return n


if __name__ == "__main__":
    base = sys.argv[1] if len(sys.argv) > 1 else "/home/claude/efx-out/testdata"
    os.makedirs(base, exist_ok=True)
    print("subject:", subject_frames(os.path.join(base, "subject_rgba")))
    print("ad:", ad_frames(os.path.join(base, "ad_clip")))
    print("plate:", billboard_plate(os.path.join(base, "plate_billboard.png")))
    print("tokyo:", scene_frames(os.path.join(base, "scene_tokyo"), "tokyo"))
    print("beach:", scene_frames(os.path.join(base, "scene_beach"), "beach"))
    print("done ->", base)
