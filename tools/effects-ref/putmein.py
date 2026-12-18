#!/usr/bin/env python3
"""PUT ME IN A SCENE — reference engine (off-device proof of the on-device algorithm).

Drop the user (read off their clip by the phone's person-segmentation — Vision on iOS) into a
bundled, *moving* scene so they look immersed in it, not pasted on top. ai_tokyo and ai_beach are
two bundled looks. The on-device version (Vision person mask + CoreImage layers + an AVFoundation
compositor) follows this exact recipe.

What makes it read as "in the scene" and not a cut-out on a photo:
  1. Place: the subject is scaled to a believable height and stood on the scene's ground line.
  2. Contact shadow: a soft ellipse under the feet grounds them.
  3. Light-wrap: a thin band of the (blurred) scene colour is wrapped over the subject's silhouette
     edge, so the background light appears to spill around them — the single biggest "not pasted" cue.
  4. Colour-match: the subject is graded into the scene's palette (ai_tokyo cool + magenta rim,
     ai_beach warm + golden rim), so they share the scene's light.
  5. Ambient occlusion: the scene is slightly darkened right behind the subject so they sit *in* depth.

Looks (bundled, moving):  ai_tokyo (neon night), ai_beach (warm shore).
"""
import math
import os

import cv2
import numpy as np

LOOKS = {
    # tint = multiplicative grade on the subject; rim = rim-light colour (BGR); wrap = light-wrap strength
    "ai_tokyo": {"tint": (1.18, 0.98, 0.86), "rim": (230, 60, 180), "wrap": 0.55, "scale": 0.52, "ao": 0.30},
    "ai_beach": {"tint": (0.92, 1.02, 1.12), "rim": (90, 200, 255), "wrap": 0.45, "scale": 0.50, "ao": 0.22},
}


def _load_seq(folder, unchanged=False):
    files = sorted(f for f in os.listdir(folder) if f.endswith(".png"))
    flag = cv2.IMREAD_UNCHANGED if unchanged else cv2.IMREAD_COLOR
    return [cv2.imread(os.path.join(folder, f), flag) for f in files]


def _fit_subject(rgba, scene_w, scene_h, scale):
    """Scale subject to `scale` of scene height; return placed rgb+alpha at full scene size, bottom-centred."""
    a = rgba[:, :, 3]
    ys, xs = np.where(a > 8)
    if len(ys) == 0:
        y0, y1, x0, x1 = 0, rgba.shape[0], 0, rgba.shape[1]
    else:
        y0, y1, x0, x1 = ys.min(), ys.max(), xs.min(), xs.max()
    crop = rgba[y0:y1 + 1, x0:x1 + 1]
    ch, cw = crop.shape[:2]
    target_h = int(scene_h * scale)
    k = target_h / ch
    nw, nh = max(1, int(cw * k)), target_h
    crop = cv2.resize(crop, (nw, nh), interpolation=cv2.INTER_AREA)
    canvas = np.zeros((scene_h, scene_w, 4), np.uint8)
    ox = (scene_w - nw) // 2
    oy = int(scene_h * 0.96) - nh  # feet near the ground line
    oy = max(0, oy)
    x1c = min(scene_w, ox + nw)
    y1c = min(scene_h, oy + nh)
    canvas[oy:y1c, ox:x1c] = crop[: y1c - oy, : x1c - ox]
    return canvas


def compose(subject_dir, scene_dir, out_path, look="ai_tokyo", frames=48, fps=24):
    cfg = LOOKS[look]
    subj = _load_seq(subject_dir, unchanged=True)
    scenes = _load_seq(scene_dir)
    sh, sw = scenes[0].shape[:2]

    writer = cv2.VideoWriter(out_path, cv2.VideoWriter_fourcc(*"mp4v"), fps, (sw, sh))
    last_frame = None
    for i in range(frames):
        scene = scenes[i % len(scenes)].astype(np.float32)
        placed = _fit_subject(subj[i % len(subj)], sw, sh, cfg["scale"])
        rgb = placed[:, :, :3].astype(np.float32)
        alpha = (placed[:, :, 3].astype(np.float32) / 255.0)[..., None]

        # 4. colour-match the subject to the scene palette
        graded = rgb * np.float32(cfg["tint"])[None, None, :]
        # share the scene's overall light: blend a little of the scene's mean colour in
        amb = scene.reshape(-1, 3).mean(0)
        graded = graded * 0.9 + amb[None, None, :] * 0.1

        # 3. light-wrap: blurred scene, masked to a thin band just inside the subject edge
        edge = cv2.morphologyEx((alpha[..., 0] > 0.5).astype(np.uint8),
                                cv2.MORPH_GRADIENT, np.ones((9, 9), np.uint8)).astype(np.float32)
        edge = cv2.GaussianBlur(edge, (0, 0), sigmaX=4)
        scene_blur = cv2.GaussianBlur(scene, (0, 0), sigmaX=sw * 0.02)
        wrap = (edge[..., None] * cfg["wrap"])
        graded = graded * (1 - wrap) + scene_blur * wrap

        # rim light along the top-lit edge, in the look's colour
        rim = cv2.GaussianBlur(edge, (0, 0), sigmaX=2)[..., None]
        graded = graded + rim * np.float32(cfg["rim"])[None, None, :] * 0.25

        # 5. ambient occlusion: darken the scene right behind the subject
        occ = cv2.GaussianBlur(alpha[..., 0], (0, 0), sigmaX=sw * 0.02)[..., None]
        bg = scene * (1 - occ * cfg["ao"])

        # 2. contact shadow under the feet
        feet_y = None
        ys = np.where(alpha[:, :, 0].max(1) > 0.5)[0]
        if len(ys):
            feet_y = ys.max()
            xs = np.where(alpha[feet_y - 2 if feet_y >= 2 else 0, :, 0] > 0.3)[0]
            cx = int(xs.mean()) if len(xs) else sw // 2
            sh_img = np.zeros((sh, sw), np.float32)
            cv2.ellipse(sh_img, (cx, min(sh - 1, feet_y + 6)),
                        (int(sw * 0.16), int(sh * 0.02)), 0, 0, 360, 1.0, -1)
            sh_img = cv2.GaussianBlur(sh_img, (0, 0), sigmaX=sw * 0.02)[..., None]
            bg = bg * (1 - sh_img * 0.5)

        out = bg * (1 - alpha) + graded * alpha
        out = np.clip(out, 0, 255).astype(np.uint8)
        writer.write(out)
        last_frame = out
    writer.release()
    return {"size": [sw, sh], "frames": frames, "look": look}


if __name__ == "__main__":
    base = "/home/claude/efx-out/testdata"
    for look, scene in (("ai_tokyo", "scene_tokyo"), ("ai_beach", "scene_beach")):
        out = f"/home/claude/efx-out/putmein_{look}.mp4"
        print(compose(os.path.join(base, "subject_rgba"),
                      os.path.join(base, scene), out, look=look))
        print("->", out)
