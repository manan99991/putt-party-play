# Android ↔ iOS parity gap (19 Dec 2026, branch `build-integration`)

Owner (19 Dec) installed the 1.0.21 Android sideload APK and reported Android is badly behind iOS. This doc records
the **actual current state of `build-integration`** (not wip-next2), grounded in code evidence, so we stop guessing.
It supersedes the 14 Dec `Android_Parity_Audit.md` for the owner's confirmed failures and the standing rules; that
file's 84-tool table is still the per-tool base and is referenced, not re-derived, here.

Status legend: **OK** (present, matches iOS by code) · **GAP** (missing/behind on Android) · **STALE** (already fixed
in `build-integration` — the owner's APK predated the fix) · **CHECK** (needs a device run to confirm).

---

## A. The owner's 5 confirmed failures (19 Dec)

### 1. MP4 "open in another app" + freeze — **GAP (real, top priority, never-freeze violation)**
`android/.../tools/power/FileViewerToolScreen.kt` → `VideoRenderer` (lines 644–679). For a **modern** video
(`old == false`: mp4/mov/m4v/3gp/webm/mkv the phone can decode) it decodes **one still frame**, overlays a play
arrow, and the only control is `HPrimaryButton("Play video", OpenInNew) { openExternally(...) }` (line 674) — which
fires `Intent.createChooser(ACTION_VIEW, "Open with")` (line 209). So a standard mp4 never plays in-app; it hands off
to another app. Only **legacy** formats get an in-app player (`LegacyVideoPlayer`, lines 662/666). iOS plays every
video in-app. `androidx.media3` (transformer/effect/common) is a dependency but `media3-exoplayer`/`media3-ui` are
**not**, and `android.widget.VideoView` is unused.
**Fix:** play every decodable video in-app on a `SurfaceView`-backed player (VideoView or media3 ExoPlayer), prepared
off the main thread; keep `LegacyVideoPlayer` only for formats the system can't decode; drop external-open as the
default. Device test: play a real .mp4, assert it reaches a playing/started state with no ANR. *(Fix in progress this
session — see §D.)*

### 2. Preview before Save/Share — **mostly STALE, needs full sweep (CHECK)**
The specific screen the owner named, Video Effects, **already has a preview** on `build-integration`:
`tools/studio/VideoEffectsScreen.kt` has a `Preview` button (line 261), builds a first-seconds preview via
`VideoEffects.make(..., preview = true)` (line 90) and plays it in `ResultPlayer` (line 150) before the full Save
(line 262). So "video effects have no preview" was the **stale APK**. The standing rule ("preview before save/share on
every output") still needs a **tool-by-tool sweep** across all output tools (photo/pdf/audio/batch) to confirm each
has an in-app preview — not yet exhaustively verified.

### 3. Video effects behind iOS (billboard / scenes) — **partial GAP (CHECK + real)**
`VideoEffectsScreen` has tabs: Time Machine, Faces, **Background** (scenes / "put me in a place"), Music, Look, Light,
Motion, Texture, Words (lines 155–156) — so the scene/background set is present. But there is **no "billboard" /
"advertisement on the road" effect** on Android: `grep -rn Billboard android/` returns nothing, while iOS ships
`ios/.../Engines/BillboardFX.swift`. **Fix:** port BillboardFX to Android as a Background/Look option with preview.
Also compare look/vibe/motion counts vs iOS (14 Dec audit: Android had ~¼ of iOS looks/vibes) — **CHECK** current
counts.

### 4. Find My Phone still "3 claps", rework not applied — **GAP (real)**
`tools/findphone/FindPhoneScreen.kt`: `BigToggle("Clap 3 times", ...)` (line 166) sits as an equal primary option
beside Whistle (167). Phone Guard exists (69) and a **Test run** exists (196) with a note (197), but the owner's
rework is **not** applied: clap is not demoted off the featured row, the page does not lead with Phone Guard + a
ring/flash you trigger, and clap sensitivity isn't reworked. Whistle is present (good). **Fix:** demote clap, lead
with Phone Guard + ring/flash, keep Whistle prominent, fix clap sensitivity, keep Test-run + precautionary note —
matching the iOS `FindPhoneView` rework. (Confirm the iOS rework itself is final before mirroring.)

### 5. Home scrolls on entry — **CHECK (design says it shouldn't; likely overflow on his device)**
`ui/HomeTabsScreen.kt` header comment (line 347) states "It fits one screen; nothing scrolls," but a tab body uses
`verticalScroll(rememberScrollState())` (line 459) and `ui/HomeScreen.kt` enables scroll only as an **overflow
fallback** (`userScrollEnabled = scroll` where `scroll` is true only when rows exceed the height, lines 578–582). So
scrolling is meant to appear only when tiles overflow the screen — which likely happened on the owner's device/density.
**Fix:** tighten Home tile density / row budget so the default tab fits one screen at common densities; verify on the
emulator at phone sizes that no scroll appears. **CHECK on device.**

---

## B. Standing-rules checklist (whole-app, owner's recurring requirements)

| Rule | Android status | Evidence / note |
|---|---|---|
| Preview before Save/Share on every output | **CHECK** | Video Effects OK (§A2). Needs sweep across photo/pdf/audio/batch output screens. |
| No horizontal/sideways scrollers | **CHECK** | Not yet audited on build-integration. |
| No vertical scroll on entry/Home | **CHECK/GAP** | Overflow-fallback scroll exists (§A5). |
| Working close button on every screen | **CHECK** | Not yet audited. |
| Every tool reachable from every place it applies | **CHECK** | Business tab reactive-toggle fixed (1.0.20); broader reachability not swept. |
| Landing-point rule (output lands in right native place) | **CHECK** | `ReadyToPost.saveVideo` used by effects; not swept app-wide. |
| Per-tool notifications with Test-run | **PARTIAL** | FindPhone has Test-run; not swept across tools. |
| Full effects set incl. billboard/scenes | **GAP** | Billboard missing (§A3). |
| Find-My-Phone rework | **GAP** | §A4. |
| Instant file handling, in-app preview/play | **GAP** | Video play is the big one (§A1). |
| Brain / "think it through" behavior | **CHECK** | ThinkingScreen present; behavior parity not verified. |
| Bulk shrink-and-reclaim | **GAP (deferred both platforms)** | Not built on either; queued. |

## C. Per-tool parity (delta since the 14 Dec `Android_Parity_Audit.md`)

The 14 Dec audit (84 iOS tools: 35 same, 39 thinner, 10 missing, 14 Android-only) remains the base table. Since then,
on `build-integration`, these have landed/changed on Android (so the audit's "missing/thin" rows are partly outdated):
all 11 audio tools; the 10 previously-missing tools now have pages (sticker, menu, contacts, cards, textstudio,
planner, untangle, audiolab, seeread, measure — several device-proven, see that file's progress table); Video Effects
now has an in-app preview; File Viewer plays legacy video in-app and multi-select landed (1.0.20); Business tab toggle
is reactive; Settings has restore/manage/privacy/terms. **Still thin vs iOS (needs re-measure):** Video Studio
looks/vibes/Time-Machine counts, Billboard effect (missing), GPS Dashboard, Pro Camera modes, Photo Studio modes,
Sleep Sounds, Price Check modes, Warranty. A fresh full side-by-side read at `build-integration` is still owed to
refresh all 84 rows; this doc has refreshed only the owner-named areas with evidence.

## D. Priority plan (fix order, each proven on android-device.yml before "done")

1. **Video plays in-app (never freeze / never open-elsewhere)** — §A1. *In progress this session.*
2. **Preview-before-save sweep** — §A2/§B: audit every output tool, add missing in-app previews.
3. **Video effects: port BillboardFX + confirm scene set + raise look/vibe counts to iOS** — §A3.
4. **Find-My-Phone rework** — §A4.
5. **Home fits one screen (no scroll)** — §A5.
6. Then the broader standing-rules sweep (close buttons, scrollers, reachability, landing points, per-tool notifications)
   and a refreshed 84-row table.

**Honesty note:** several 19-Dec complaints were a **stale APK** (previews, some ported tools) — real on an old build,
already fixed on `build-integration`. The genuinely open gaps are video-in-app-play, billboard, the FindPhone rework,
the home-scroll density, and the un-swept standing rules. Nothing here is "done" until a device run (run id recorded)
proves the real behaviour on a fresh unlocked APK.
