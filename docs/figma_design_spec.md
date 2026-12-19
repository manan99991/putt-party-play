# Tenzy — Figma design spec (source of truth for the rebuild)

Transcribed from the 56-page Figma export (`IMG_5136.mov`, "tenzy-design-export-with-images.pdf").
Left of each export page = the Figma render; right = the exact layer tree with tokens.
This file is the single source of truth for the rebuild. Every rebuild worker reads it.
**Design style:** dark "aurora + glass" — a near-black indigo background, soft blue/violet aurora
glows, translucent glass cards, glossy "clay" icon tiles, one lime accent.

Values below are transcribed from the export. Where a value was read off a camera frame and is not
100% certain it is marked `(verify)`. The task brief's canonical hexes (#4C68FF, #6A2BD9, #C8F560,
#F5F3FF, #C9C2F5) are honored; note the export page renders color/blue as **#4C6BFF** (used here).

---

## 1. Color tokens — Figma collection "Tenzy" (one mode)

| Variable | Hex | Opacity in use | Used for |
|---|---|---|---|
| `color/bg` | **#070620** | 100% | Screen background |
| `color/glass` | **#1A1650** | **62%** | Glass card / bar / chip fill |
| `color/line` | **#8D7CFF** | **18–40%** (40% on card strokes) | Card borders, dividers, tracks |
| `color/lime` | **#C8F560** | 100% | Accent: primary buttons, active tab, highlights |
| `color/text` | **#F5F3FF** | 100% (70% for the home indicator) | Primary text |
| `color/text2` | **#C9C2F5** | 100% | Secondary text |
| `color/blue` | **#4C6BFF** | unbound | Gradients + aurora glows (brief lists #4C68FF) |
| `color/violet` | **#6A2BD9** | unbound | Gradients, shadows, aurora glows |
| `color/ink` | **#0B0A2A** | 100% | Text/icons on lime or light surfaces |

### 1.1 Non-variable colors (section 3.2)
- **Brand gradient:** `#6A2BD9 → #4C6BFF` — top-to-bottom for fills, left-to-right for gradient borders.
- **Icon colors on clay tiles:** `#FFFFFF`; plus `#F5F3FF`, `#C9C2F5`, `#0B0A2A`, `#C8F560`, and amber accent `#FFD45E`.
- **Clay tile palettes (light → dark):**
  - pink `#FFA6DA → #E0409C`
  - orange `#FFC98A → #F2762E`
  - red `#FFA8A8 → #E5484D`
  - teal `#8CEFE6 → #1FA7B8`
  - yellow `#FFEA94 → #F2B21B`
  - blue `#8FA3FF → #3A55E8`
  - violet `#B79CFF → #6A2BD9`
  - green `#9CF280 → #2DB66A`
- **Photo-placeholder gradients (light → dark):** `#FFC98A → #E0409C`, `#8CEFE6 → #3A55E8`,
  `#9CF280 → #1FA7B8`, `#FFEA94 → #F2762E`, `#8FA3FF → #6A2BD9`.

---

## 2. Typography

- **Font family: Nunito** (every text layer). Weights: **Regular 400, Medium 500, SemiBold 600, Bold 700**.
- Line height is **automatic** unless a layer states `lh=<px>`.
- Type scale actually used (weight / size pt — most-used first): Medium 16, SemiBold 15, Regular 13,
  SemiBold 13, Medium 13, Regular 12, Medium 12, SemiBold 12, Medium 11, Bold 22, SemiBold 16/17,
  Bold 26 (wordmark / section heads), Bold 28, Bold 24, Bold 20, Bold 18, Bold 17, Bold 11 (badges), Bold 10.
  Sizes span **10–28 pt in screens**; **Bold 44** appears only as the four canvas row labels, never in a screen.
- Practical mapping: **hero/section title** Bold 22–26; **card title** SemiBold 16–17; **body**
  Medium/Regular 15–16; **caption/label** Medium 12–13; **badge** Bold 11.

---

## 3. Style recipes (section 3.4) — the glass / clay / aurora system

### `glass r=N` — cards, bars, chips, the Close Button
- fill `#1A1650` @ **62%** (`color/glass`)
- stroke **1px inside** `#8D7CFF` @ **40%** (`color/line`)
- corner radius **N**
- drop shadow **0 / 6 / 22 / 0**, `#6A2BD9` @ **30%**
- background blur **14 Figma units** (Figma CSS emits `backdrop-filter: blur(7px)`)

### `glass-flat r=N`
Same fill, stroke and radius as `glass`, **no shadow, no background blur**.

### `clay(palette) r=N` — glossy rounded icon tiles; tile is a square of side **s = N / 0.3**
- fill `linear-gradient(to bottom, light, dark)` from the palette (§1.1)
- corner radius **0.3 × s**
- inner shadow `0, 0.06s, blur 0.08s`, `#FFFFFF` @ **65%** (top highlight)
- inner shadow `0, −0.08s, blur 0.1s`, `#000000` @ **22%** (bottom shade)
- drop shadow `0, 0.12s, blur 0.28s`, the palette's dark color @ **50%**
- clips content; holds a translucent white "Gloss" ellipse + one white icon

### `photo-placeholder <gradient> r=N`
A top-to-bottom gradient standing in for a photo/video thumbnail, clipped to radius N.

### Aurora background (on every screen)
Screen filled `#070620` (`color/bg`), with **three large "Aurora" ellipses** behind the content,
each a **radial gradient fading from a color to transparent at the edge** (blue `#4C6BFF`, violet `#6A2BD9`).
They sit near the **top** of each screen. On Home the three ellipses are ~420–480 px wide, placed
roughly top-left (`@-140,-110`), mid-right (`@110,250`), and lower (`@160,560`).

---

## 4. Shared components (section 4) — the shell chrome (CORE owns these)

Canvas screen size is **393 × 852** (iPhone). All coordinates below are from the export.

### Status Bar — node 5:13, 393 × 54
- text "9:41" @ 57,16 — **Bold 17** `#F5F3FF`
- rect "Dynamic Island" 126×37 @ 133.5,11 — fill `#000000`, r=19
- signal bars (rects, `#F5F3FF`), wifi icon 17×17 @ 316,17 `#F5F3FF`
- rect "Battery" 25×12 @ 340,20 — stroke 1px inside `#F5F3FF` @50%, r=4; "Battery level" 19×8 fill `#F5F3FF`, r=2.5

### Close Button — node 5:24, 44 × 44, `glass r=22`
- `x` icon 18×18 @ 13,13 — `#F5F3FF`
- **Standing rule:** a round glass X, **top-left** of every tool page.

### Tab Bar — nodes 5:27 (Home) / 5:42 (My stuff) / 5:57 (Settings), 393 × 96
- frame "Bar" 361×64 @ 16,0 — `glass r=32`, clip; row, gap 4, pad 6, three tabs.
- Three tabs, each 113.6×52, r=26:
  - **Active tab** = fill `#C8F560` (`color/lime`) pill; icon 20×20 `#0B0A2A` (`color/ink`); label **SemiBold 13** `#0B0A2A`.
  - **Inactive tab** = transparent; icon 20×20 `#C9C2F5`; label **SemiBold 13** `#C9C2F5` (`color/text2`).
  - Tabs: **Home** (home icon), **My stuff** (folder icon), **Settings** (sliders icon).
- rect "Home Indicator" 134×5 @ 129.5,83 — fill `#F5F3FF` @ **70%**, r=3.

---

## 5. Screens (section 5) — one render + full layer tree per screen

24 iPhone screens, each 393×852. The main/shell screens CORE owns are below; the full per-screen
layer trees live in the export frames (`figframes/full/*.jpg`, pages 6–56). Every screen = Aurora
background + Status Bar (@0,0) + a "Content" frame inset 16 px + the Tab Bar at the bottom.

### 01 Home — node 6:26, 393×852, 173 layers
- fill `#070620`; three "Aurora" ellipses behind content (see §3).
- Status Bar @ 0,0.
- "Content" 361×690 @ 16,58, column, gap 6, justify space-between:
  - **Header:** "Wordmark" — text **"Tenzy" Bold 26** `#F5F3FF`, then **"PRO" badge** 42×20: fill `#C8F560`
    r=10, text "PRO" **Bold 11** `#0B0A2A`. Right side: greeting "Good morning, Maya" **Medium 13** `#C9C2F5`.
  - **"What do you need?"** glass search field (`glass r=26`) with a mic icon on the right.
  - Lime primary action **"Take a photo or video"** (lime button, see §6).
  - Helper rows / "Most loved" clay-tile grid below (clay tiles per §3).
- Tab Bar (Home active) at the bottom.

### 02 My stuff — node 5:42 tab active
Same chrome. Content lists the user's saved helpers / recent results on glass cards; "Build your own"
entry. (Full tree: export pages ~8–9.)

### 03 Settings — Settings tab active
Same chrome. Grouped glass rows (toggles/links). (Full tree: export pages ~10–12.)

### 05 All helpers / 05b PDF helpers
Catalog browse: clay-tile grid of every helper grouped by category; glass section headers.

### 06 File options
The sheet shown when a file/photo/video is held — the set of helpers that apply to that input type
(this is what the placement sweep must keep complete per input type). Glass rows, one lime primary.

### 07 Build a helper / 08a Working / 08 Result / 09 Paywall
- **08a Working:** one glass "working card" — real progress + time left where measurable, a running
  clock otherwise, a Stop control. **Never a frozen spinner, never a fake countdown on an instant action.**
- **08 Result:** the result **first and big** (preview) on a glass card, then Save / Share. Example seen:
  "3 subscriptions found" with a lime "Review and remove these items" primary, then Save / Share row.
- **09 Paywall:** two plans (monthly $2.99 / yearly $29.99, 7-day trial), lime CTA, Terms + Privacy links.

---

## 6. Component looks → how they map to code (`ios/HandyTools/Theme.swift`, `Glass.swift`)

The codebase already has an **`aurora` theme** that is this design. Align it exactly to the tokens above:

| Spec token | Spec value | Current `aurora` theme | Action |
|---|---|---|---|
| `color/bg` | #070620 | #070620 | OK |
| `color/glass` | #1A1650 @62% | surface #1C1852 @70% | **align to #1A1650 @62%** |
| `color/line` | #8D7CFF @40% | border #8D7CFF @40% | OK |
| `color/lime` | #C8F560 | accent #C8F560 | OK |
| `color/text` | #F5F3FF | #F5F3FF | OK |
| `color/text2` | #C9C2F5 | #C9C2F5 @82% | **align to #C9C2F5 (full)** for secondary text |
| `color/ink` | #0B0A2A | onAccent #0A0912 | **align to #0B0A2A** |
| glass shadow | 0/6/22 #6A2BD9 @30% | — | apply on glass cards |
| font | Nunito 400/500/600/700 | system (SF) | **bundle Nunito**; see note |

- **One lime primary button per page** (`primaryButtonHeight = 52`, lime fill, ink `#0B0A2A` label).
- **Glass card** = `glass r=16` (cards), `r=26` (search field / pills), `r=32` (tab bar), `r=22` (close button).
- **Nunito** is a global font change affecting all 6 themes and needs the font files bundled + a
  `Font` extension; do it as its own batch so a build break is isolated. Until then the aurora theme
  matches on color/spacing but renders in SF.

Android mirrors this in `android/app/src/main/.../theme` (Compose) — same hexes, same recipes.
