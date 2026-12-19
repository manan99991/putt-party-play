#!/usr/bin/env python3
"""STAGES — "put me in a scene/place" effects, reference engine (off-device proof).

Each stage places the user's finished clip onto a surface inside a procedurally-drawn
scene (a roadside billboard, a mirror, a beach postcard, a cinema screen, a TV, a phone
held in a hand, a framed photo, a city jumbotron, a glossy magazine cover, a hologram) so
the clip reads as part of that place, not a flat rectangle pasted on top. No model, no
cloud: pure geometry + compositing — the same recipe the phone runs.

On-device mirrors (identical constants, y flipped for Core Image / Canvas):
  iOS     ios/HandyTools/Engines/StageFX.swift
  Android android/app/src/main/java/com/handytools/app/tools/studio/StageFX.kt

Recipe per scene, per output frame:
  1. Draw the scene background at the clip's own size (so a portrait clip gets a portrait scene).
  2. Cover-crop the clip to the panel's aspect (never squished) and perspective-fit it to the
     panel's 4 corners (cv2.getPerspectiveTransform → on device CIPerspectiveTransform / a Matrix).
  3. Surface realism per scene: a diagonal glass sheen, an inner rim vignette, a reflection, or
     scan-lines + a cyan tint + additive glow for the hologram.
  4. Scene light: the lit panel spills a soft glow of its own light onto the scene around it.
  5. Occluders (mirror frame, phone bezel, magazine masthead/cover-lines, cinema seats) are drawn
     ON TOP of the clip so its edges sit inside the scene.

Every stage is best-effort on any clip (portrait or landscape) and animates (the clip plays).
"""
import math
import os

import cv2
import numpy as np

# Billboard lives in its own proven reference; these are the rest of the set.
SCENES = ["mirror", "beach", "timessquare", "cinema", "tv", "phone", "frame", "jumbotron", "magazine", "hologram"]
NAMES = {
    "mirror": "In a mirror", "beach": "At the beach", "timessquare": "Times Square", "cinema": "On the big screen",
    "tv": "On the TV", "phone": "On a phone", "frame": "Framed on the wall", "jumbotron": "On the jumbotron",
    "magazine": "Magazine cover", "hologram": "As a hologram",
}


# ---- helpers (RGB float 0..1 throughout; written out as BGR) ----

def _vgrad(h, w, top, bot):
    ys = np.linspace(0, 1, h, dtype=np.float32)[:, None, None]
    return (np.float32(top)[None, None, :] * (1 - ys) + np.float32(bot)[None, None, :] * ys) * np.ones((h, w, 1), np.float32)


def _radial(h, w, cx, cy, rad, rgb, k):
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / max(1.0, rad)
    g = np.clip(1 - d, 0, 1) ** 1.6
    return (g[..., None] * np.float32(rgb)[None, None, :] * k).astype(np.float32)


def _poly_mask(h, w, pts, soft=0.0):
    m = np.zeros((h, w), np.float32)
    cv2.fillConvexPoly(m, np.int32(pts), 1.0)
    if soft > 0:
        m = cv2.GaussianBlur(m, (0, 0), sigmaX=soft)
    return m


def _place(canvas, clip, quad):
    """Cover-crop `clip` to the panel's aspect, then perspective-fit it onto `quad` (TL,TR,BR,BL).
    Returns (warped_rgb, panel_mask). Never squishes the clip."""
    h, w = canvas.shape[:2]
    ch, cw = clip.shape[:2]
    pw = math.hypot(quad[1][0] - quad[0][0], quad[1][1] - quad[0][1])
    ph = math.hypot(quad[3][0] - quad[0][0], quad[3][1] - quad[0][1])
    aspect = max(0.05, pw / max(1.0, ph))
    # cover-crop the clip to the panel aspect
    cropw, croph = cw, ch
    if cw / ch > aspect:
        cropw = ch * aspect
    else:
        croph = cw / aspect
    x0, y0 = (cw - cropw) / 2, (ch - croph) / 2
    src = np.float32([[x0, y0], [x0 + cropw, y0], [x0 + cropw, y0 + croph], [x0, y0 + croph]])
    H = cv2.getPerspectiveTransform(src, np.float32(quad))
    warped = cv2.warpPerspective(clip, H, (w, h), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)
    mask = _poly_mask(h, w, quad)
    return warped.astype(np.float32), mask


def _sheen(h, w, quad, strength=0.10):
    """A soft diagonal glass highlight confined to the panel."""
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    diag = (xx / w) * 0.7 + (yy / h) * 0.3
    s = 0.5 + 0.5 * np.sin(diag * math.pi * 2 - 0.6)
    return (s * strength)[..., None]


def _rim(h, w, quad, px=0.012):
    """A darker vignette just inside the panel edge, so the surface reads as inset glass."""
    m = _poly_mask(h, w, quad)
    k = max(3, int(min(h, w) * px)) | 1
    inner = cv2.erode(m, np.ones((k, k), np.uint8))
    return (m - inner)


# ---- scene builders: return dict(bg, quad, flip, tint, scan, over) ----
# `over` is (rgb, alpha) drawn on top of the clip. `tint` multiplies the clip. `scan` adds hologram lines.

def _wall(h, w, top, bot):
    return _vgrad(h, w, top, bot)


def build(scene, w, h):
    W, H = float(w), float(h)
    bg = np.zeros((h, w, 3), np.float32)
    over_rgb = np.zeros((h, w, 3), np.float32)
    over_a = np.zeros((h, w), np.float32)
    flip = False
    tint = None
    scan = False
    glow_rgb = (1, 1, 1)

    def rect(x0, y0, x1, y1):
        return [(x0 * W, y0 * H), (x1 * W, y0 * H), (x1 * W, y1 * H), (x0 * W, y1 * H)]

    # Scene surfaces (walls, panel frames, stands) go BEHIND the clip — the clip fills only the
    # panel quad, which sits inside the frame ring, so a border drawn here is never covered.
    def fill_quad(q, rgb, a=1.0):
        m = _poly_mask(h, w, q)
        bg[:] = bg * (1 - (m * a)[..., None]) + np.float32(rgb)[None, None, :] * (m * a)[..., None]

    def frame_border(q, rgb, thick):
        cx = sum(p[0] for p in q) / 4
        cy = sum(p[1] for p in q) / 4
        outer = [(px + (thick * W if px > cx else -thick * W), py + (thick * H if py > cy else -thick * H)) for px, py in q]
        ring = np.clip(_poly_mask(h, w, outer) - _poly_mask(h, w, q), 0, 1)
        bg[:] = bg * (1 - ring[..., None]) + np.float32(rgb)[None, None, :] * ring[..., None]
        return outer

    # Occluders (a hand in front of the phone, a magazine's masthead/cover-lines) go ON TOP of the clip.
    def occlude(q, rgb, a=1.0):
        m = _poly_mask(h, w, q)
        over_rgb[:] = over_rgb * (1 - (m * a)[..., None]) + np.float32(rgb)[None, None, :] * (m * a)[..., None]
        over_a[:] = np.clip(over_a + m * a, 0, 1)

    if scene == "mirror":
        bg = _wall(h, w, (0.86, 0.84, 0.90), (0.62, 0.60, 0.68))
        bg += _radial(h, w, W * 0.5, H * 0.35, max(W, H) * 0.6, (1, 1, 0.98), 0.12)
        # floor
        fl = rect(0, 0.88, 1, 1)
        fill_quad(fl, (0.42, 0.40, 0.46))
        quad = rect(0.17, 0.09, 0.83, 0.87)
        # gold ornate frame
        frame_border(quad, (0.80, 0.64, 0.30), 0.035)
        frame_border(quad, (0.55, 0.42, 0.16), 0.055)
        flip = True
        glow_rgb = (0.9, 0.9, 1.0)

    elif scene == "beach":
        bg = _vgrad(h, w, (0.42, 0.72, 0.98), (0.80, 0.90, 0.98))
        sea = rect(0, 0.46, 1, 0.60)
        fill_quad(sea, (0.10, 0.50, 0.66))
        sand = rect(0, 0.58, 1, 1)
        fill_quad(sand, (0.90, 0.80, 0.55))
        bg += _radial(h, w, W * 0.78, H * 0.16, max(W, H) * 0.5, (1, 0.95, 0.7), 0.5)
        # a tilted polaroid card; the photo panel sits inside its white border
        quad = [(0.20 * W, 0.26 * H), (0.82 * W, 0.20 * H), (0.84 * W, 0.74 * H), (0.22 * W, 0.80 * H)]
        frame_border(quad, (0.98, 0.98, 0.96), 0.03)
        # bottom caption strip of the polaroid
        glow_rgb = (1.0, 0.95, 0.8)

    elif scene == "timessquare":
        bg = _vgrad(h, w, (0.03, 0.03, 0.10), (0.18, 0.10, 0.26))
        # side buildings with neon window grids
        for bx0, bx1 in ((0.0, 0.26), (0.74, 1.0)):
            fill_quad(rect(bx0, 0.0, bx1, 1.0), (0.05, 0.05, 0.09))
            cols = int((bx1 - bx0) * 6) + 2
            for ci in range(cols):
                for ri in range(14):
                    if (ci * 7 + ri * 13) % 3 == 0:
                        x = (bx0 + (ci + 0.5) / cols * (bx1 - bx0))
                        y = 0.04 + ri * 0.066
                        hue = ((ci + ri) % 5) / 5.0
                        col = (0.9 * (0.5 + 0.5 * math.sin(6.28 * hue)), 0.5, 0.9 * (0.5 + 0.5 * math.sin(6.28 * (hue + 0.3))))
                        fill_quad(rect(x - 0.012, y, x + 0.012, y + 0.03), col, 0.9)
        bg += _radial(h, w, W * 0.5, H * 0.95, max(W, H) * 0.7, (1, 0.5, 0.3), 0.25)
        quad = rect(0.28, 0.07, 0.72, 0.72)
        frame_border(quad, (0.02, 0.02, 0.04), 0.02)
        glow_rgb = (0.6, 0.8, 1.0)

    elif scene == "cinema":
        bg = _vgrad(h, w, (0.02, 0.02, 0.04), (0.06, 0.05, 0.08))
        quad = rect(0.10, 0.10, 0.90, 0.64)
        # projector beam
        bg += _radial(h, w, W * 0.5, H * 0.37, max(W, H) * 0.7, (0.6, 0.6, 0.7), 0.10)
        # seat-row silhouettes along the bottom
        for ri, yy in enumerate((0.72, 0.82, 0.93)):
            for ci in range(7):
                x = (ci + 0.5) / 7
                r = 0.05 - ri * 0.004
                fill_quad(rect(x - r, yy, x + r, yy + 0.08 + ri * 0.02), (0.02, 0.02, 0.03))
        frame_border(quad, (0.01, 0.01, 0.02), 0.02)
        glow_rgb = (0.8, 0.8, 0.9)

    elif scene == "tv":
        bg = _wall(h, w, (0.30, 0.28, 0.34), (0.20, 0.19, 0.24))
        # console/stand
        fill_quad(rect(0.06, 0.80, 0.94, 0.90), (0.26, 0.18, 0.12))
        fill_quad(rect(0.10, 0.90, 0.90, 0.93), (0.18, 0.12, 0.08))
        # lamp glow on the right, plant on the left
        bg += _radial(h, w, W * 0.90, H * 0.30, max(W, H) * 0.4, (1.0, 0.82, 0.5), 0.35)
        for k in range(5):
            ang = -1.2 + k * 0.28
            x = 0.10 + 0.03 * math.sin(k)
            fill_quad([(x * W, 0.80 * H), ((x + 0.02) * W, 0.80 * H),
                       ((x + 0.02 + 0.12 * math.cos(ang)) * W, (0.80 - 0.22 * abs(math.sin(ang))) * H - 1),
                       ((x + 0.10 * math.cos(ang)) * W, (0.80 - 0.22 * abs(math.sin(ang))) * H)], (0.10, 0.34, 0.16))
        quad = rect(0.15, 0.18, 0.85, 0.70)
        frame_border(quad, (0.05, 0.05, 0.06), 0.03)   # TV bezel
        glow_rgb = (0.8, 0.85, 1.0)

    elif scene == "phone":
        bg = _wall(h, w, (0.55, 0.60, 0.72), (0.30, 0.34, 0.44))
        bg = cv2.GaussianBlur(bg, (0, 0), sigmaX=max(w, h) * 0.02)
        # phone body (rounded via border), portrait in the middle
        body = rect(0.26, 0.10, 0.74, 0.86)
        fill_quad(body, (0.08, 0.08, 0.10))
        quad = rect(0.29, 0.14, 0.71, 0.82)
        # a hand gripping from the bottom-right sits IN FRONT of the phone
        occlude([(0.60 * W, 1.0 * H), (0.99 * W, 1.0 * H), (0.99 * W, 0.62 * H), (0.70 * W, 0.80 * H)], (0.86, 0.68, 0.55))
        occlude([(0.70 * W, 0.80 * H), (0.80 * W, 0.70 * H), (0.84 * W, 0.78 * H), (0.78 * W, 0.90 * H)], (0.80, 0.62, 0.50))  # thumb
        glow_rgb = (0.85, 0.9, 1.0)

    elif scene == "frame":
        bg = _wall(h, w, (0.90, 0.88, 0.84), (0.74, 0.71, 0.66))
        # soft drop shadow down-right of the frame
        quad = rect(0.18, 0.14, 0.82, 0.82)
        sh = [(p[0] + 0.02 * W, p[1] + 0.02 * H) for p in quad]
        ms = _poly_mask(h, w, sh, soft=max(w, h) * 0.01)
        bg = bg * (1 - 0.35 * ms[..., None])
        frame_border(quad, (0.46, 0.32, 0.18), 0.03)
        frame_border(quad, (0.80, 0.64, 0.36), 0.045)
        # a little shelf line under it
        fill_quad(rect(0.10, 0.88, 0.90, 0.90), (0.60, 0.56, 0.50))
        glow_rgb = (1.0, 0.98, 0.92)

    elif scene == "jumbotron":
        bg = _vgrad(h, w, (0.30, 0.55, 0.85), (0.10, 0.22, 0.40))
        # stadium rim + crowd speckle at the bottom
        fill_quad(rect(0, 0.70, 1, 1), (0.08, 0.10, 0.16))
        rng = np.random.default_rng(5)
        for _ in range(500):
            x = rng.random()
            y = 0.72 + rng.random() * 0.26
            c = rng.random(3) * 0.6 + 0.3
            fill_quad(rect(x, y, x + 0.004, y + 0.004), tuple(c.tolist()), 0.8)
        quad = rect(0.14, 0.08, 0.86, 0.60)
        frame_border(quad, (0.03, 0.03, 0.05), 0.03)   # screen housing
        glow_rgb = (0.9, 0.95, 1.0)

    elif scene == "magazine":
        bg = _vgrad(h, w, (0.12, 0.12, 0.16), (0.04, 0.04, 0.06))
        # the cover photo is the panel, nearly full-bleed
        quad = rect(0.06, 0.05, 0.94, 0.95)
        # masthead + cover lines drawn OVER the clip, like a real cover
        occlude(rect(0.06, 0.05, 0.94, 0.17), (0.92, 0.12, 0.28), 0.92)       # red masthead band
        occlude(rect(0.08, 0.78, 0.66, 0.84), (1.0, 1.0, 1.0), 0.16)          # cover-line wash
        occlude(rect(0.80, 0.86, 0.94, 0.95), (1.0, 1.0, 1.0), 0.92)          # barcode patch
        for bx in range(10):
            occlude(rect(0.81 + bx * 0.012, 0.87, 0.815 + bx * 0.012, 0.94), (0, 0, 0), 0.9)
        glow_rgb = (1.0, 1.0, 1.0)

    elif scene == "hologram":
        bg = _vgrad(h, w, (0.01, 0.02, 0.05), (0.02, 0.05, 0.10))
        # projector base + cone of light
        fill_quad(rect(0.40, 0.90, 0.60, 0.96), (0.10, 0.30, 0.40))
        bg += _radial(h, w, W * 0.5, H * 0.95, max(W, H) * 0.5, (0.2, 0.8, 1.0), 0.25)
        quad = rect(0.22, 0.14, 0.78, 0.80)
        tint = (0.45, 0.95, 1.15)     # cyan hologram tint (B kept high in RGB)
        scan = True
        glow_rgb = (0.3, 0.9, 1.0)

    else:
        raise ValueError(scene)

    return dict(bg=np.clip(bg, 0, 2), quad=quad, flip=flip, tint=tint, scan=scan,
                over_rgb=over_rgb, over_a=np.clip(over_a, 0, 1), glow_rgb=glow_rgb)


def render_frame(scene_def, clip_rgb, t=0.0):
    """One composited RGB float frame. clip_rgb is RGB float 0..1."""
    bg = scene_def["bg"].copy()
    h, w = bg.shape[:2]
    quad = scene_def["quad"]
    clip = clip_rgb[:, ::-1, :] if scene_def["flip"] else clip_rgb
    warped, panel = _place(bg, clip, quad)
    if scene_def["tint"] is not None:
        warped = np.clip(warped * np.float32(scene_def["tint"])[None, None, :], 0, 1)
    panel3 = panel[..., None]
    # average colour the panel casts as light (this frame)
    avg = clip_rgb.reshape(-1, 3).mean(0)

    if scene_def["scan"]:
        # hologram: translucent over the dark room + additive glow + moving scan-lines
        yy = np.arange(h)[:, None]
        lines = (0.78 + 0.22 * np.sin((yy * 0.6 - t * 40))).astype(np.float32)
        warped = warped * lines[..., None]
        out = bg * (1 - panel3 * 0.78) + warped * panel3 * 0.78
        out = out + warped * panel3 * 0.35           # additive glow (emissive)
    else:
        out = bg * (1 - panel3) + warped * panel3
        # glass: sheen + inner rim vignette
        out = out + panel3 * _sheen(h, w, quad, 0.08)
        out = out - _rim(h, w, quad)[..., None] * 0.16

    # scene light spill: a soft glow of the panel's own colour just outside it
    glow = cv2.GaussianBlur(panel, (0, 0), sigmaX=w * 0.03)
    glow = np.clip(glow * 1.5, 0, 1) * (1 - panel)
    spill = np.float32(scene_def["glow_rgb"]) * avg
    out = out + glow[..., None] * spill[None, None, :] * 0.5

    # occluders (frame, bezel, masthead) on top of the clip
    a = scene_def["over_a"][..., None]
    out = out * (1 - a) + scene_def["over_rgb"] * a
    return np.clip(out, 0, 1)


def _load_seq(folder):
    files = sorted(f for f in os.listdir(folder) if f.endswith(".png"))
    out = []
    for f in files:
        im = cv2.imread(os.path.join(folder, f), cv2.IMREAD_COLOR)
        out.append(cv2.cvtColor(im, cv2.COLOR_BGR2RGB).astype(np.float32) / 255.0)
    return out


def compose(scene, ad_dir, out_path, w=720, h=1280, frames=48, fps=24):
    sd = build(scene, w, h)
    ad = _load_seq(ad_dir)
    writer = cv2.VideoWriter(out_path, cv2.VideoWriter_fourcc(*"mp4v"), fps, (w, h))
    for i in range(frames):
        clip = ad[i % len(ad)]
        rgb = render_frame(sd, clip, t=i)
        bgr = cv2.cvtColor((rgb * 255).astype(np.uint8), cv2.COLOR_RGB2BGR)
        writer.write(bgr)
    writer.release()
    return {"size": [w, h], "frames": frames, "panel_px": int(sd["over_a"].size and _poly_mask(h, w, sd["quad"]).sum())}


if __name__ == "__main__":
    import sys
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    import gen_testdata
    base = "/home/claude/efx-out/testdata"
    os.makedirs(os.path.join(base, "ad_clip"), exist_ok=True)
    gen_testdata.ad_frames(os.path.join(base, "ad_clip"))
    ad = _load_seq(os.path.join(base, "ad_clip"))
    # a contact sheet: each scene at portrait and landscape, mid-clip
    out = "/home/claude/efx-out"
    os.makedirs(out, exist_ok=True)
    tiles = []
    for sc in SCENES:
        row = []
        for (w, h) in ((360, 640), (640, 360)):
            sd = build(sc, w, h)
            img = render_frame(sd, ad[8], t=8)
            img = cv2.resize((img * 255).astype(np.uint8), (360, 360))
            row.append(img)
        tiles.append(np.hstack(row))
    sheet = np.vstack(tiles)
    cv2.imwrite(os.path.join(out, "stages_sheet.png"), cv2.cvtColor(sheet, cv2.COLOR_RGB2BGR))
    print("contact sheet ->", os.path.join(out, "stages_sheet.png"), sheet.shape)
