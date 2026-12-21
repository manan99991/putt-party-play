# Tenzy — must-fix before the NEXT TestFlight build

Manan is testing on-device. **Do not promote a build until he says testing is done
AND every open item below is fixed.** He was explicit: don't miss a single one.

Branch: `ios-reconciled-20dec`. Promote to `handytools` only on his go.

## Animation effects (Animate3D) — test pass 20 Dec
- [x] **Washed-out photos** in flipbook, pageturn, whoosh AND cube — photo surfaces were
      PBR-lit. Now unlit (.constant). **CONFIRMED FIXED via Mac render (commit 8405f663):**
      flipbook, cube, whoosh, dust, pageturn all show true vibrant colours, no wash.
- [x] **Dust** redesigned to wind-blown — **CONFIRMED via render:** the photo frays from the
      edge into specks that stream downwind and fade. Can tune denser/finer later if wanted.
- [ ] **Whoosh shows the photo upside down** — the render shows it UPRIGHT, because the test
      uses synthetic images with no rotation metadata. The bug is almost certainly the real
      photo/video's EXIF orientation not being applied in the tunnel. NEEDS a render test
      with a real oriented image (improve the harness) to reproduce + fix.
- [ ] **Flipbook flip looks mechanical** — page render is clean (washout gone); the flip
      MOTION needs judging from the mp4 / on-device, then easing/curl tuning.
- [ ] **Cartoon/comic** — processes each photo one-by-one (4×), shows the API/"thinking"
      bubble during processing, and shows the intermediate effect steps. Should process ALL
      photos in one go and show ONLY the final comic — no per-image bubble, no step preview.
      (Separate pipeline from Animate3D; build + verify carefully.)

## VERIFICATION GAP (important)
The 3D effects render with SceneKit, which needs macOS/Metal. This cloud box is Linux
and the Mac bridge is a sandbox without a renderer — so I CANNOT render these effects to
check the end result, which is exactly what Manan asked ("check the end result before you
finalize"). Fixes above are correct in direction + match in-file precedent, but are not
pixel-verified. REAL FIX: add a Mac-CI step (the tenzy-mac runner) that renders a few
frames of each effect to PNGs and uploads them as artifacts, so every effect change is
eyeballed before it ships. Until then, effect fixes need Manan's on-device check.

## Fixed (on branch, awaiting his on-device confirm)
- [x] **Home flicker on tab change** — Most loved now always 3 tiles in one row and the
      fit ladder no longer flips tile counts mid-layout (that 6↔3 flip was the flicker).
- [x] **Shrink too slow for 20–50 videos** — skip already-HEVC videos (iPhone records
      HEVC; re-encoding them saves nothing but cost 1:45+ each). Only H.264/ProRes get
      encoded. Result explains HEVC videos + points to Video → "Shrink to a size limit".
- [x] **Scan re-scanned the whole library every time** — sizes cached by asset id; first
      scan full, repeat scans only measure new media.
- [x] **Scenes buried** — moved the Scenes tab next to Vibes (was 5th of 13) so all 11
      places are the first thing seen.
- [x] **Billboard effect — black edges / video not filling the screen** — the quad
      was measured against the output canvas, so a portrait video cover-cropped the
      plate and left the plate's black screen showing around the video. Now the quad
      rides WITH the drawn plate and the clip is cover-cropped to the screen aspect,
      so the video fills the whole billboard at any aspect. Proven off-device on a
      9:16 portrait clip against the real plate. commit (billboard-fill)
- [x] **PDF protect — password security hole** — hard gate at the encrypt step
      (refuses unless password ≥4 chars AND password == confirm) + show-password
      eye on all 3 fields + live match status. commit 4d911fe5
- [x] **Find My Phone — remove clap** — clap trigger gone, default off, whistle +
      anti-theft kept, tile renamed "Whistle to find it". commits 63f9998e / 4d911fe5
- [x] **Free up space — "Find biggest photos and videos" stuck** — added a scanning
      stage with live "Checked N…" progress. commit 03a3b4a6 (verify on device)
- [x] **New neon bolt-T app icon** — shipped (build 50687846686, in TestFlight)

## Open — MUST fix before next build
- [ ] **Home flicker on tab change** (My Stuff → Home: draws 6 tiles, drops to 3).
      Root cause: FitSteps re-renders the grid at several scales before it settles.
      Also: drop the "Most loved" 6-up, show 3. NEEDS a recording to fix exactly.
- [ ] **Multi-select everywhere** (DECISION 20 Dec: "let the tool decide"). Home carries a
      multi-item selection forward; the tool chosen next handles it — batch tools run on
      each, combine tools merge, single-only tools apply to each. Core-flow change (Given
      must hold multiple payloads; tool chooser + each tool updated), so build it verified,
      not rushed. Entry points: Home video/photo/file buttons + every picker.
- [ ] **Swipe-to-select** multiple files (drag across) — in-app multi grids.
- [ ] **Scenes are buried** — all 11 scenes (billboard, mirror, beach, Times Square,
      cinema, TV, phone, frame, jumbotron, magazine, hologram) EXIST and live in the
      Scene tab, but that tab is one of 13 in a horizontal scroller, so Manan saw
      "only one billboard effect and nothing else". Surface the scenes so they're
      visible without hunting — and reachable from every video entry point.
- [ ] **First-use per-tool explainer** — one-time, very simple: what the tool CAN and
      CANNOT do + how it works + a simple demo explanation (incl. the video tools).
- [ ] **.VOB (and heavy video) — no scrubber/progress bar** in the player.
- [ ] **.VOB — video effects didn't apply.** Part of the capability engine below.
- [ ] **File/video capability decision engine** (the big one). Every file must at least
      OPEN. The "brain" classifies by format + size + length and shows only the tools
      that can truly deliver, each hidden one with an honest reason. Effects apply to
      the WHOLE video with accurate progress + ETA + a working placeholder/preview;
      unprocessable formats get transcoded first with a clear "preparing" step.
      Draft rules (Manan said I decide): short (≤2 min, ≤500 MB) → all tools incl. GIF/
      effects; long/heavy (>10 min OR >2 GB) → open, shrink, convert, trim only (no GIF/
      effects), with a reason shown.

## Open — carry-over / housekeeping (confirm before build)
- [ ] **Android port** of every iOS-first change above (billboard, flicker fix,
      onboarding dark recolor, free-up-space scan, new icon, clap removal, PDF fix).
      Mandatory gate before any Android store build.
- [ ] **Smoke tests assert real OUTPUT**, not just that a screen opens (so a dead/
      under-delivering tool fails the suite).
- [ ] **AdMob** stays wired but OFF (masterEnabled=false). Decide AdMob-linked vs
      cold-launch cost. Remove dead `pub-5414801919054534` from docs/app-ads.txt.

## Needed from Manan to fix the UI items right (not guess)
- A 3–5s screen recording of: the Home flicker, and the single-video pick.
  Or green-light to run the mobileqa/Appium harness against the connected iPhone.
