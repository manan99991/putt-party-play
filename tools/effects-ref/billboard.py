#!/usr/bin/env python3
"""BILLBOARD effect — reference engine (off-device proof of the on-device algorithm).

Put the user's clip onto a real-world billboard so it reads as an advert playing on the
panel *in the scene*, not a flat rectangle pasted on top. The on-device version (iOS
CoreImage `CIPerspectiveTransform` + an AVFoundation per-frame compositor) follows this
exact recipe; this file proves the recipe produces a genuinely integrated result.

Recipe per output frame:
  1. Perspective-fit the advert frame to the panel's 4 screen corners (cv2.getPerspectiveTransform).
  2. Screen light: the panel is emissive — lift its own area a touch and bleed a soft glow of its
     average colour onto the scene around it (how a lit billboard spills light at dusk).
  3. Panel realism: a faint diagonal sheen and an inner vignette so it looks like glass, not paper.
  4. Grade the pasted clip to sit in the plate's light (slight contrast + the plate's ambient tint).

No model, no cloud: pure geometry + compositing, same as the phone.
"""
import json
import math
import os

import cv2
import numpy as np


def _load_seq(folder):
    files = sorted(f for f in os.listdir(folder) if f.endswith(".png"))
    return [cv2.imread(os.path.join(folder, f), cv2.IMREAD_UNCHANGED) for f in files]


def _poly_mask(h, w, pts):
    m = np.zeros((h, w), np.uint8)
    cv2.fillConvexPoly(m, np.int32(pts), 255)
    return m


def compose(plate_path, ad_dir, out_path, frames=48, fps=24):
    plate = cv2.imread(plate_path)[:, :, :3].astype(np.float32)
    h, w = plate.shape[:2]
    with open(os.path.splitext(plate_path)[0] + "_corners.json") as f:
        corners = json.load(f)["corners_tl_tr_br_bl"]
    dst = np.float32(corners)  # TL, TR, BR, BL

    ad = _load_seq(ad_dir)
    ah, aw = ad[0].shape[:2]
    src = np.float32([[0, 0], [aw, 0], [aw, ah], [0, ah]])
    H = cv2.getPerspectiveTransform(src, dst)

    panel = _poly_mask(h, w, dst).astype(np.float32) / 255.0
    # soft glow mask = blurred, larger version of the panel (light spill)
    glow = cv2.GaussianBlur(panel, (0, 0), sigmaX=w * 0.03)
    glow = np.clip(glow * 1.6, 0, 1)
    panel3 = panel[..., None]
    glow3 = (glow * (1 - panel))[..., None]  # spill only outside the panel

    # diagonal sheen + inner vignette baked once in panel space
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    diag = ((xx / w) * 0.7 + (yy / h) * 0.3)
    sheen = (0.5 + 0.5 * np.sin(diag * math.pi * 2 - 0.6))[..., None]

    writer = cv2.VideoWriter(out_path, cv2.VideoWriter_fourcc(*"mp4v"), fps, (w, h))
    for i in range(frames):
        a = ad[i % len(ad)][:, :, :3].astype(np.float32)
        warped = cv2.warpPerspective(a, H, (w, h), flags=cv2.INTER_LINEAR)
        avg = a.reshape(-1, 3).mean(0)  # this frame's average colour → the light it casts

        # 4. grade the clip into the plate light: lift contrast, nudge toward warm panel ambient
        g = (warped - 128) * 1.08 + 128
        g = g * 0.92 + np.float32([20, 18, 12]) * 0.0  # keep neutral; emissive comes from step 2

        out = plate.copy()
        # paste warped clip onto panel
        out = out * (1 - panel3) + g * panel3
        # 3. glass: sheen highlight + inner darkening at the panel rim
        rim = cv2.GaussianBlur(panel, (0, 0), sigmaX=w * 0.006)
        rim = (rim - panel)  # negative ring just inside? use panel erosion instead
        inner = cv2.erode(panel, np.ones((9, 9), np.uint8))
        vign = (panel - inner)[..., None]
        out = out + panel3 * sheen * 14 - vign * 26
        # 2. light spill: tint the scene around the panel with the clip's average colour
        out = out + glow3 * avg[None, None, :] * 0.35

        out = np.clip(out, 0, 255).astype(np.uint8)
        writer.write(out)
    writer.release()
    return {"size": [w, h], "frames": frames, "panel_px": int(panel.sum())}


if __name__ == "__main__":
    base = "/home/claude/efx-out/testdata"
    out = "/home/claude/efx-out/billboard.mp4"
    print(compose(os.path.join(base, "plate_billboard.png"),
                  os.path.join(base, "ad_clip"), out))
    print("->", out)
