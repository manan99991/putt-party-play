# Tenzy — tool power: done / left / route forward

Status of making the under-par tools into "super-wow" tools. Pairs with
docs/NEXT-BUILD-FIXES.md (the bug gate). Updated 20 Dec 2026.

---

## A. Video shrink + convert — speed, quality, 20–50 at once

**The problem (proven by Manan's 20-Dec recording):** one video ran 1:45+ and the
batch estimate *climbed* (5:59 → 7:11). Root cause in `SmartVideos.shrink`:
- Encodes with `AVAssetExportPresetHEVCHighestQuality` — the slowest, near-lossless
  preset. Slow to encode AND barely shrinks (often fails the 10 MB "worth it" test
  after 1:45 of wasted work).
- Serial — one video at a time.
- Compares **every** frame (PSNR) after each encode — more time per video.

**Done:** diagnosis; the tool already proves "same picture" (PSNR gate) and moves
originals to Recently Deleted (recoverable).

**Left:**
- Swap "highest quality" for a **bitrate-targeted HEVC** encode sized to stay
  visually identical but actually shrink — 3–5× faster.
- **Skip no-gain videos up front**: if a video is already efficient HEVC at a low
  bitrate, re-encoding saves ~nothing — detect from codec+bitrate and skip it with a
  reason, instead of burning 1:45 to discover it.
- **Run 2 concurrently** (hardware encoder + read/write overlap) instead of serial.
- **Sample** the frame-match check (a dozen frames) instead of every frame.
- **True progress + ETA** from `session.progress` across the whole batch so the
  estimate counts *down*, not up; keep running in background + notify on done.

**Route forward (honest):** 20–50 large videos re-encoded on a phone is inherently
minutes of work — it can't be instant. But: skip the ones that won't shrink, right-
size the bitrate, run 2 at once, and only the videos that truly save space get
processed. Result: a fraction of today's time, quality held to "same picture", with
an ETA you can trust. I'll pilot on a few videos and show before/after + timing
before rolling the batch.

## B. Scan only NEW videos since last scan

**The problem:** `Shrinker.candidates()` re-fetches EVERY photo and video on each
scan — no memory of what it already checked.

**Left:** persist the asset IDs already scanned + the last-scan date; next scan only
looks at assets created/changed since then (and anything new). First scan is full;
every scan after is near-instant.

## C. Video-effect / "super-wow" tools — where they are + what's left

**Billboard — it EXISTS.** It's the first scene in the **Scene tab** of the video
effects tool (`StageFX` → `BillboardFX`, real Times Square plate, nothing
downloaded). Scenes built: on a billboard, a mirror, the beach, a cinema screen, a
TV, a phone in hand, a framed photo, a jumbotron, a magazine, a hologram.

**Why "where is it?" — the real gap:** it's only reachable inside the effects editor,
not from every place you hold a video (Home video button, ready-made tools, Share
sheet). Standing rule: a tool must be reachable everywhere it applies.

**Left:**
- Surface the Scene tab (billboard + all stages) from every video entry point.
- Each scene gets a live preview before Save/Share (preview-before-share rule).
- Audit every video effect against the "wow" bar — rich options per effect (many
  looks, not one), beautiful result, smart defaults.

## D. One engine for ALL file types (audio, video, PDF, music, images, docs)

Tracked in NEXT-BUILD-FIXES.md as the capability engine. Every file opens; the brain
shows only the tools that can truly deliver for that file's type/size/length, each
hidden one with an honest reason; heavy work runs to completion in the background
with accurate progress + a working preview; .VOB and other heavy formats get a
scrubber and get transcoded first when an effect can't read them directly.

## E. UI bugs blocking the "simple" half of simple-and-powerful

In NEXT-BUILD-FIXES.md: Home flicker (show 3 not 6), multi-select everywhere +
swipe-to-select, first-use per-tool explainer. These are the "simple" the tools need
alongside the "powerful" above.

---

## Proposed order (fastest wins first)
1. Scan-skip (B) — near-instant repeat scans. Small, safe, high daily value.
2. Shrink speed+skip (A) — the biggest pain in the recording.
3. Surface billboard + scenes everywhere (C) — the tools exist, just not reachable.
4. Capability engine + .VOB (D) — the big architectural piece.
5. First-use explainers + multi-select (E).
Android port of each trails iOS by one batch (mandatory gate before any Android build).
