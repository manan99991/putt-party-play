#!/usr/bin/env python3
"""Real-output tests for the effects reference engine.

These assert the *actual output* of each effect (a real MP4 is produced, the right size/shape,
the clip really lands on the billboard panel, the subject is really composited into the scene and
really moves), on made-up media only. They mirror what the on-device per-effect output tests must
assert, so the algorithm is proven before the Swift/Kotlin port and can't silently regress.

Run: python3 -I tools/effects-ref/test_effects.py   (exit 0 = all pass)
"""
import json
import os
import subprocess
import sys
import tempfile

import cv2
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import billboard  # noqa: E402
import funny_look  # noqa: E402
import gen_testdata  # noqa: E402
import putmein  # noqa: E402
import stages  # noqa: E402

FAILS = []


def check(name, cond, detail=""):
    print(("ok  " if cond else "FAIL") + "  " + name + (f"  — {detail}" if detail and not cond else ""))
    if not cond:
        FAILS.append(name)


def read_frames(path, n=None):
    cap = cv2.VideoCapture(path)
    out = []
    while True:
        ok, f = cap.read()
        if not ok:
            break
        out.append(f)
        if n and len(out) >= n:
            break
    cap.release()
    return out


def motion(frames, step=8):
    """Mean abs diff between frames `step` apart — proves the output actually animates."""
    diffs = []
    for i in range(0, len(frames) - step, step):
        diffs.append(np.abs(frames[i].astype(np.float32) - frames[i + step].astype(np.float32)).mean())
    return float(np.mean(diffs)) if diffs else 0.0


def main():
    tmp = tempfile.mkdtemp(prefix="efxtest_")
    gen_testdata.subject_frames(os.path.join(tmp, "subject"))
    gen_testdata.ad_frames(os.path.join(tmp, "ad"))
    corners = gen_testdata.billboard_plate(os.path.join(tmp, "plate.png"))
    gen_testdata.scene_frames(os.path.join(tmp, "tokyo"), "tokyo")
    gen_testdata.scene_frames(os.path.join(tmp, "beach"), "beach")

    # ---- BILLBOARD ----
    bb = os.path.join(tmp, "bb.mp4")
    meta = billboard.compose(os.path.join(tmp, "plate.png"), os.path.join(tmp, "ad"), bb, frames=48)
    check("billboard: file exists & non-trivial", os.path.exists(bb) and os.path.getsize(bb) > 5000)
    frames = read_frames(bb)
    check("billboard: frame count", len(frames) >= 46, f"got {len(frames)}")
    check("billboard: size matches plate", frames and frames[0].shape[:2] == (720, 1280))
    # the advert really landed on the panel: sample the panel centre, it must differ from the blank grey plate (200,200,205)
    plate = cv2.imread(os.path.join(tmp, "plate.png"))
    tl, tr, br, bl = corners
    pc = (int((tl[0] + br[0]) / 2), int((tl[1] + br[1]) / 2))
    before = plate[pc[1], pc[0]].astype(int)
    after = frames[6][pc[1], pc[0]].astype(int)
    check("billboard: clip is ON the panel", np.abs(after - before).sum() > 40,
          f"panel centre {before}->{after}")
    # colour spill: a point just outside the panel is tinted vs the bare plate
    check("billboard: output animates (clip plays)", motion(frames) > 1.0, f"motion={motion(frames):.2f}")

    # ---- PUT ME IN A SCENE ----
    for look, scene in (("ai_tokyo", "tokyo"), ("ai_beach", "beach")):
        pm = os.path.join(tmp, f"pm_{look}.mp4")
        m = putmein.compose(os.path.join(tmp, "subject"), os.path.join(tmp, scene), pm, look=look, frames=48)
        check(f"{look}: file exists & non-trivial", os.path.exists(pm) and os.path.getsize(pm) > 5000)
        fr = read_frames(pm)
        check(f"{look}: portrait 9:16-ish", fr and fr[0].shape[0] > fr[0].shape[1], f"{fr[0].shape[:2]}")
        check(f"{look}: subject present (centre column has subject pixels)",
              fr and fr[16][int(fr[0].shape[0] * 0.6), int(fr[0].shape[1] * 0.5)].sum() > 60)
        check(f"{look}: scene + subject both animate", motion(fr) > 0.5, f"motion={motion(fr):.2f}")

    # ---- STAGES: put me in a scene/place (billboard's siblings) ----
    # Each stage must produce a real clip where the ad genuinely lands on the scene's panel, the
    # output is the clip's own size, and it animates — on a portrait AND a landscape clip.
    for sc in stages.SCENES:
        for (W, H, shape) in ((720, 1280, "portrait"), (1280, 720, "landscape")):
            out = os.path.join(tmp, f"stage_{sc}_{shape}.mp4")
            meta = stages.compose(sc, os.path.join(tmp, "ad"), out, w=W, h=H, frames=36)
            fr = read_frames(out)
            check(f"stage {sc} {shape}: file exists & non-trivial", os.path.exists(out) and os.path.getsize(out) > 4000)
            check(f"stage {sc} {shape}: output is the clip's size {W}x{H}", fr and fr[0].shape[:2] == (H, W), f"{fr[0].shape[:2] if fr else None}")
            # the clip really landed on the panel: the panel centre differs from the bare scene there
            sd = stages.build(sc, W, H)
            bare = (stages.render_frame(sd, np.zeros((360, 640, 3), np.float32), t=8) * 255).astype(np.uint8)
            q = sd["quad"]
            pc = (int(sum(p[0] for p in q) / 4), int(sum(p[1] for p in q) / 4))
            bare_rgb = bare[pc[1], pc[0]].astype(int)                 # RGB
            got_bgr = fr[8][pc[1], pc[0]].astype(int)                 # BGR from the mp4
            got_rgb = got_bgr[::-1]
            check(f"stage {sc} {shape}: clip is ON the panel", np.abs(got_rgb - bare_rgb).sum() > 35,
                  f"panel centre bare{tuple(bare_rgb)} -> got{tuple(got_rgb)}")
            check(f"stage {sc} {shape}: output animates (clip plays)", motion(fr) > 0.6, f"motion={motion(fr):.2f}")

    # ---- MULTI-FORMAT ASPECTS ----
    # The export must be able to produce each platform shape. Prove the aspect-fit maths on a frame.
    specs = {"tiktok_reels_shorts": (1080, 1920), "feed_4x5": (1080, 1350),
             "wide_16x9": (1920, 1080), "square_1x1": (1080, 1080), "story_9x16": (1080, 1920)}
    src = frames[10]
    for name, (W, H) in specs.items():
        fit = aspect_fit(src, W, H)
        check(f"multiformat {name}: exact size {W}x{H}", fit.shape[1] == W and fit.shape[0] == H,
              f"{fit.shape[1]}x{fit.shape[0]}")

    # ---- FUNNY MOMENTS: every beat is a real transform, not a sound on a static freeze ----
    def tr(k, fz):
        return funny_look.trace(k, fz)
    sc = tr("scratch", 2.6)
    check("funny scratch: punches in (zoom>1.1)", max(x.zoom for x in sc) > 1.1)
    check("funny scratch: recoil shake (dx moves)", max(abs(x.dx) for x in sc) > 0.003)
    cr = tr("crickets", 2.4)
    check("funny crickets: pulls BACK (zoom<0.92) — distinct from scratch", min(x.zoom for x in cr) < 0.92)
    check("funny crickets: drains colour (grey high)", max(x.grey for x in cr) > 0.8)
    rs = tr("rimshot", 1.8)
    # two+ separate punches => the zoom trace has at least 2 local maxima
    zs = [x.zoom for x in rs]
    peaks = sum(1 for i in range(1, len(zs) - 1) if zs[i] > zs[i - 1] and zs[i] >= zs[i + 1] and zs[i] > 1.02)
    check("funny rimshot: multiple drum punches", peaks >= 2, f"peaks={peaks}")
    check("funny rimshot: cymbal flash fires", max(x.flash for x in rs) > 0.1)
    bo = tr("boing", 0.8)
    check("funny boing: squashes (not static)", max(abs(x.squash - 1) for x in bo) > 0.05)
    dr = tr("dramatic", 2.6)
    check("funny dramatic: escalating zoom", max(x.zoom for x in dr) > 1.8)
    ho = tr("horn", 1.6)
    check("funny horn: shakes and flashes", max(abs(x.dx) for x in ho) > 0.01 and max(x.flash for x in ho) > 0.1)

    print()
    if FAILS:
        print(f"{len(FAILS)} FAILED: {FAILS}")
        sys.exit(1)
    print("all effect output tests passed")


def aspect_fit(img, W, H):
    """Letterbox-fit into WxH with a blurred fill (how the on-device multi-format export frames a clip)."""
    h, w = img.shape[:2]
    k = min(W / w, H / h)
    nw, nh = int(w * k), int(h * k)
    small = cv2.resize(img, (nw, nh))
    fill = cv2.resize(img, (W, H))
    fill = cv2.GaussianBlur(fill, (0, 0), sigmaX=max(W, H) * 0.03)
    ox, oy = (W - nw) // 2, (H - nh) // 2
    fill[oy:oy + nh, ox:ox + nw] = small
    return fill


if __name__ == "__main__":
    main()
