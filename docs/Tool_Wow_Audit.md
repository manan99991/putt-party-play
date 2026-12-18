# Tenzy Tool Wow Audit (rebuild-wow)

Every tool in the catalog, scored 1–5 against the **gold-book bar** (A1–D6 / the owner's "point of amazement"):
solves one real job uniquely and better than the built-in/commodity app · obvious + effortless on first open
("wow, I didn't know I needed this") · smart defaults that auto-produce the best result · beautiful one-screen
page · preview-before-save/share · lands in the right native place · notification where it fits · never freezes ·
no sideways scrollers · working close button.

**Score key.** 5 = standout, best-in-class, a genuine "didn't know I needed this". 4 = clearly beats the
commodity/built-in with a real wow detail (the bar). 3–3.5 = competent and well-built but commodity-feeling,
no standout moment, or overlaps another tool → **elevation target**. Below 3 = would dead-end or under-deliver.

**Basis.** Tools marked `[code]` were read at source on `wip-next2`. Tools marked `[blurb+DP]` were scored from the
catalog entry (`App.swift` `TOOLS`) plus `docs/Tool_Deep_Pass.md` (10 Dec real-input run) and `docs/tools-v2.md`
engine notes. The whole codebase is mature and already past "fine" almost everywhere — this audit is deliberately
strict so the genuinely-below-bar tools stand out.

Catalog source of truth: `ios/HandyTools/App.swift` → `TOOLS` (84 entries incl. 2 hubs). Android mirror:
`android/app/src/main/java/com/handytools/app/ui/HomeShelves.kt` (61 tool areas) + `tools/`.

---

## Ranked summary — the tools below the bar (elevate lowest-first)

| Rank | id | Tool | Score | Platform | One-line why it's below the bar |
|---|---|---|---|---|---|
| 1 | audioconvert | Audio Convert | 3.0 | iOS+And | Pure format swap; no wow moment, overlaps Compress/Format Fixer |
| 2 | audiocompress | Compress Audio | 3.0 | iOS+And | Commodity shrink; the job is a step inside Fit-Under-a-Limit |
| 3 | mileage | Business Miles | 3.0 | iOS only | Manual log only; no auto-detect, no address, feels like a form |
| 4 | pricelist | Price List | 3.0 | iOS only | A data-entry screen; nothing auto-built, no photo import |
| 5 | daydiary | Mood Diary | 3.5 | iOS+And | One-tap log is nice but gives nothing back — no trend/streak/month view |
| 6 | faceemoji | Face Emoji | 3.5 | iOS+And | Single-purpose; one emoji per face, no auto-pick, lives under Scrubber |
| 7 | light | Flashlight+ | 3.5 | iOS+And | Patterns/Morse are good but buried; reads as a flashlight, not a wow |
| 8 | stitch | Long Screenshot | 3.5 | iOS+And | Solid merge; no auto-crop of chrome shown, no "web page in one tap" |
| 9 | formatfix | Format Fixer | 3.5 | iOS+And | Competent batch convert; doesn't diagnose *why* a file won't open |
| 10 | zipmaker | Make a Zip | 3.5 | iOS+And | Well-built but a commodity zip; the delight is hidden |
| 11 | fileviewer | File Opener | 3.5 | iOS+And | Broad but passive — opens, then dead-ends on "now what?" |
| 12 | contacts | Contacts | 3.5 | iOS+And | Backup/dedupe/merge; no merge preview, no "who's missing a birthday" |
| 13 | shrinkphotos | Shrink Photos | 3.5 | iOS+And | Overlaps Fit-Under-a-Limit + Cleaner; narrow slice |
| 14 | shrinkvideos | Shrink Videos | 3.5 | iOS+And | Overlaps Video + Cleaner; narrow slice |

Everything else scores **4 or 5** (see full tables below).

**Fold-or-cut flags** (reasoning in the per-tool notes): `shrinkphotos`/`shrinkvideos` overlap `fitit`+`cleaner`;
`audioconvert`/`audiocompress` overlap each other and `formatfix`'s audio path. Recommendation is **elevate, not cut**
(owner rule: a built tool must stay reachable from every door) — but the elevation for each is explicitly to give it a
job the overlapping tool does *not* do, so it earns its tile.

---

## Page 1 — Photo, video & sharing

| id | Tool | Score | Basis | Why / wow detail |
|---|---|---|---|---|
| studio | Photo Studio | 5 | blurb+DP | Fix/brighten/cut-out/passport/resize/convert; DP added looks (Natural/Vivid/Warm/B&W), shadow lift, own-backdrop + soft shadow. Best-in-class. |
| procam | Pro Camera | 5 | tools-v2 | Manual ISO/shutter/focus/WB, RAW+HEIF, peaking, zebras, histogram, frame-averaged long exposure. |
| video | Video | 4 | tools-v2 | Shrink-to-limit with bitrate read-out, trim without re-encode, GIF, mute, chainable, background-safe. |
| formatfix | Format Fixer | **3.5** | [code] | Per-type batch convert + strip metadata + inline playback. Good, but it never tells the user *why* their file won't open — see elevation. |
| fitit | Fit Under a Limit | 4.5 | tools-v2 | Exact byte target across photo/video/PDF with named presets (2 MB portal, gov photo…). Near-unique. |
| scrub | Privacy Scrubber | 4.5 | blurb+DP | GPS/metadata on a map, auto-boxes faces/text, paints them out, clean export. |
| identify | Identify | 4 | DP | DP added Apple Visual Look Up badge (exact dish + recipes), tableware demoted for food. |
| stitch | Long Screenshot | **3.5** | [code] | Auto overlap removal + "use the screenshots I just took" + PDF pages. Competent; wow is hidden — see elevation. |
| qrwifi | QR & Wi‑Fi | 4 | tools-v2 | Smart scan results, make link/Wi‑Fi/contact/batch codes, printable Wi‑Fi card. |
| cleaner | Cleaner | 4 | [code] | Near-duplicate detection, keeps screenshots with faces, background pre-scan, deletes via iOS sheet. |
| shrinkvideos | Shrink Videos | **3.5** | blurb+DP | DP: five-biggest pre-picked, total shown. Overlaps Video+Cleaner — see fold/elevate. |
| shrinkphotos | Shrink Photos | **3.5** | blurb+DP | Overlaps Fit-Under-a-Limit+Cleaner — see fold/elevate. |

## Page 2 — Scan, read & organize

| id | Tool | Score | Basis | Why / wow detail |
|---|---|---|---|---|
| scan | Scan | 5 | tools-v2 | Clean scan → saved signature + ink + typed fields → OCR → **searchable PDF** (invisible text layer), under-size, split. |
| datagrab | Data Grabber | 4.5 | tools-v2 | Receipt→CSV/expense row, card→vCard, flyer→.ics, table→CSV. |
| pdfredact | Redact | 4 | blurb | True black-out (RedactProofTests reads the PDF back to prove text is gone). |
| sorted | Receipts & Bills | 4.5 | blurb+DP | "Explain this letter", due dates → reminders, amounts. AI. |
| memory | Search My Photos | 4.5 | DP | DP hardened: whole-word match, kind detectors, value-only answers. Unique on-phone. |
| warranty | Warranty & Receipts | 4 | blurb | Files receipts, warns before warranty/return date ends. |
| textstudio | Text Studio | 4.5 | DP | Fix/rewrite/shorten/reply with answer chips (Yes / Yes but later / No / Ask). |
| thinking | Think it through | 5 | DP | DP added real arithmetic (ThinkNumbersTests), options with pros/cons + a best pick, detailed plan. |
| translate | Translate | 5 | tools-v2 | Text + **Talk** two-way spoken conversation + photo OCR, Apple on-device. |
| voicenotes | Voice → Notes | 4.5 | tools-v2 | Rolling on-device transcript, summary + to-dos, saved searchable notes. |
| shield | Scam Check | 5 | DP | Explained verdict, callback-scam advice, 7726/FTC, newest-screenshot one-tap, Home handoff. |
| contacts | Contacts | **3.5** | [code] | Backup→.vcf, dedupe, safe merge, birthdays. Commodity; no merge preview or birthday-gap finder — see elevation. |

## Page 3 — Tools, sensors & accessibility

| id | Tool | Score | Basis | Why / wow detail |
|---|---|---|---|---|
| light | Flashlight+ | **3.5** | [code] | Patterns, SOS, **Morse-a-message**, full-screen tones, front mirror. Rich but reads as a flashlight — see elevation. |
| findphone | Find My Phone | 4 | blurb | Clap or whistle and it rings on silent. Genuine wow. |
| fixit | Fix It | 4.5 | blurb | Snap a warning light / error code / stain / dying plant → what it means + the fix. |
| measure | Measure | 4.5 | tools-v2 | AR tape: distance chains, area (Newell), height from floor, LiDAR mesh. |
| gpsdash | GPS Dashboard | 4 | tools-v2 | Speed/heading/altitude, trip computer, windshield HUD, park & walk back. |
| audiolab | Audio Lab | 4 | tools-v2 | Chromatic tuner (NSDF), tone generator, L/R + sweep tests, 165 Hz water eject. |
| rest | Sleep Sounds | 4.5 | tools-v2 | Synthesized rain/ocean/fire mixes (never loop), fading timer, **night recorder keeps only loud moments**. |
| seeread | See & Read | 4.5 | blurb | Magnify + read aloud + simplify + describe scene. Strong accessibility. |
| colorvision | Color Vision | 4 | [code] | Live daltonize (protan/deutan/tritan), highlight one hue, name the colour, simulate; photo or camera. |
| fileviewer | File Opener | **3.5** | [code] | Opens almost anything (EPUB/MOBI/CBZ/EML/SQLite/RAW + QuickLook). Broad but passive — see elevation. |
| pricecheck | Price Check | 4 | blurb | Unit-price compare, allergen/ingredient check in the store. |
| vault | Vault | 4.5 | tools-v2 | AES-GCM under biometric Keychain, camera-direct, shred, ID-expiry reminders. |

## Page 4 — PDF family

| id | Tool | Score | Basis | Why |
|---|---|---|---|---|
| pdfannotate | Annotate | 4 | blurb | Highlight/draw/markup. |
| pdfconvert | Convert | 4 | blurb | PDF→images/text, copy text. |
| pdfpages | Organize Pages | 4 | DP | Drag reorder, rotate, remove, extract. |
| pdfsign | Sign | 4.5 | blurb | Saved signature, sign where asked (SignWhereAskedTests). |
| pdfprotect | Protect | 4 | blurb | Password/encrypt, watermark, unlock. |
| pdfsearchable | Make Searchable | 4.5 | tools-v2 | OCR invisible text layer; findString proves it. |
| pdfform | Fill a Form | 4 | blurb | Fillable fields + checkboxes on phone. |
| zipmaker | Make a Zip | **3.5** | [code] | Progress + readback verify + photo-shrink + GPS-strip + email note + KeepShare. Well-built but commodity — see elevation. |

## Page 5 — Audio family

| id | Tool | Score | Basis | Why |
|---|---|---|---|---|
| audioconvert | Audio Convert | **3.0** | [code] | M4A/WAV/AIFF/CAF swap, preview, MP3-read-not-write note. No wow — see elevation. |
| audiocompress | Compress Audio | **3.0** | [code] | Quality level or size target, compare sizes, takes video sound. Commodity — see elevation. |
| ringtone | Ringtone | 4 | blurb | Trim ≤30 s → .m4r with set-it steps. Lands in the right place. |
| audioedit | Trim & Fade | 4 | DP | Trim, fades, cut silences, **"best part" 6/15/30 s finder** (BestPartTests). |
| audiomix | Join & Speed | 4 | blurb | Join clips, change speed without chipmunk. |
| audiotags | Name My Audio | 4.5 | [code] | 4 Dec wow rebuild: Shazam title/artist/album + official cover, or names a voice note from what's said with a waveform cover. |
| audioclean | Audio Cleanup | 4.5 | blurb | Noise reduction + normalize, before/after compare. |
| meetingnotes | Meeting Notes | 4.5 | blurb | Who-said-what, summary, to-dos, ready follow-up email. |
| soundboard | Change a Voice | 4 | [code] | 10 voices; character voices formant-preserve so speech stays intelligible. |

## Page 6 — everyday / travel

| id | Tool | Score | Basis | Why |
|---|---|---|---|---|
| menu | Menu Assistant | 5 | DP | Up to 6 pages read as one menu, sections/prices/tags, picks in your language + original. |
| cards | Business Cards | 4 | blurb | Cards → contacts (vCard). |
| findphone | (see Page 3) | — | — | — |
| fixit | (see Page 3) | — | — | — |

## Pages 7 — Video studio family

| id | Tool | Score | Basis | Why |
|---|---|---|---|---|
| celebrate | Video Studio | 5 | DP | Live-preview faces/backgrounds/music/looks; festival packs. |
| post | Social Video | 4.5 | blurb | One video sized for every platform, hashtags/caption. |
| funny | Funny Moments | 4.5 | DP | **Just-the-moment** (~8 s) + frame preview at the slider. |
| beatreel | Beat Reel | 4.5 | blurb | Clips cut to our music's beat. |
| trailer | Movie Trailer | 4.5 | blurb | Clips → epic trailer with narrator + title cards. |
| animate | Animate | 4.5 | blurb | Photos → video (Ken Burns, boomerang, cube…). |
| collage | Collage | 4 | DP | Tap-to-hero, remove, shuffle, caption / today's date. |
| comicstrip | Comic Strip | 4 | blurb | Photos → inked comic with speech bubbles. |
| sticker | Sticker Maker | 5 | DP | Clean cut-out, **10 animated styles**, word ideas that fit the photo, sticker-drawer landing. |
| meme | Meme Maker | 4 | [code] | 4 Dec remake: 3 AI captions for what's in the photo + six looks shown at once. |
| scenes | Put Me In… | 4 | blurb | Face into a funny scene. |
| faceemoji | Face Emoji | **3.5** | [code] | One emoji per face. Single-purpose, no auto-pick, lives under Scrubber — see elevation. |

## Page 8 / 9 / 10 — my day, business, life admin

| id | Tool | Score | Basis | Why |
|---|---|---|---|---|
| medreminder | Medicine Reminders | 4.5 | blurb | Scan the label, Taken button, refills. |
| pricewatch | Price Watch | 4 | blurb | Watch a shop page, notify on drop. On-phone, unusual. |
| planner | Photo to Checklist | 4 | DP | Snap a board/list → tick off; misread filter. |
| brief | Morning Summary | 4 | blurb | Doses/bills/birthdays/weather in one note. |
| daydiary | Mood Diary | **3.5** | [code] | One-tap good/bad + voice note; DP fixed late-night day. Gives nothing back — see elevation. |
| untangle | Plan My Day | 4.5 | DP | To-dos → timed plan, fixed times pinned, feel-based. |
| invoice | Invoices & Quotes | 4.5 | blurb | PDF invoice/quote, numbering, unpaid list, overdue card, 3/mo free. |
| mileage | Business Miles | **3.0** | [code] | Manual log + IRS rate + spreadsheet export. Feels like a form — see elevation. |
| pricelist | Price List | **3.0** | [code] | A data-entry list that feeds Invoices. Nothing auto-built — see elevation. |
| terms | What Am I Agreeing To? | 4.5 | tools-v2 | AI 4-part walkthrough + 110-term glossary + red-flag clauses. |
| subfinder | Subscriptions | 4 | blurb | Finds recurring charges + yearly cost from a statement. |
| parksign | Can I Park Here? | 4.5 | blurb | Snap a sign → yes/no/until-when. |
| billsplit | Split the Bill | 4.5 | blurb | Snap receipt → who owes what, tip. |
| accident | Car Accident Kit | 4.5 | blurb | What-to-do + other-driver details + photos + report. |
| inventory | Home Inventory | 4 | blurb | What you own with photos/values for insurance. |

## Hubs

| id | Tool | Score | Why |
|---|---|---|---|
| speechnotes | Notes from Speech | 4.5 | Hub over Voice→Notes + Meeting Notes, both strong. |
| audiostudio | Audio Editor | 4.5 | Hub over Trim&Fade / Ringtone / Join&Speed / Cleanup. |

---

## Elevation specs (every tool scoring < 4)

Each spec: the one wow move that takes it over the bar, plus the smart default, the preview, the landing point, and
the real-output test to prove it. iOS first, then Android parity. New strings → 8 languages keys-only in both
`translations.json`.

### 1. audioconvert — Audio Convert (3.0 → target 4.5)
- **Wow move:** rename it to the *job*, not the format. One primary action **"Make it play everywhere"** that
  auto-targets M4A/AAC (the universally-playable default) and, when the input is a video, pulls its audio without
  asking. The format grid moves under "More formats" for the rare power user.
- **Smart default:** detect the input; if it already plays everywhere, say so and offer only "make it smaller"
  (hand to audiocompress) instead of a pointless re-encode. Batch multiple files in one pass.
- **Preview:** built-in player on the result (exists) + "plays on iPhone, Android, Windows, Mac" reassurance line.
- **Landing:** share sheet (exists). **Notify** on finish when backgrounded.
- **Test:** `AudioConvertWowTests` — feed a `.caf` + a muted check; assert output UTI is AAC/M4A and duration within
  0.1 s of source; feed a video, assert audio-only output with the source's sample rate.

### 2. audiocompress — Compress Audio (3.0 → 4.5)
- **Wow move:** a single **"Fit my email" / "Fit a text"** smart target that picks the bitrate to land just under
  the real limit (10 MB mail, 16 MB iMessage, 25 MB Gmail) at the best quality that fits — same spirit as Fit-Under-
  a-Limit but for audio, which that tool doesn't cover. Shows the exact landed size vs limit.
- **Smart default:** pick "Fit my email" automatically; quality levels become "More".
- **Preview + compare:** play result, size before→after (exists). **Guard:** a failed run must not consume quota.
- **Test:** `AudioCompressFitTests` — assert output bytes `< limit` and `> 0.6·limit` (not needlessly tiny) and
  playable, for 10/16/25 MB targets on a generated 3-min tone.

### 3. mileage — Business Miles (3.0 → 4.5)
- **Wow move:** stop making people type. **"Where from / where to"** autocompletes real addresses (MapKit local
  search) and fills the distance automatically; a saved **Home / Office / Client** gives one-tap round trips. Optional
  significant-location auto-logging (ask once) that proposes "You drove 14 mi today — business?" with a swipe.
- **Smart default:** today's date, last vehicle, IRS rate auto-updated per tax year; one-tap "same as yesterday".
- **Preview + landing:** year-end **accountant pack** = a real .csv/.numbers that opens in Numbers/Excel (owner's
  landing-point rule), not a throwaway. Month + year deduction at a glance.
- **Test:** `MileageAutoTests` — address A→B returns a plausible distance; CSV export reads back with the right row
  count, totals, and IRS-rate math to the cent.

### 4. pricelist — Price List (3.0 → 4.5)
- **Wow move:** **build the list from a photo** of your existing paper price list / menu / spreadsheet (OCR → rows),
  so a new user has a full catalogue in seconds instead of typing. Per-customer / tiered pricing.
- **Smart default:** currency + tax from the device; "most-used" items float to the top for quick-add in Invoices.
- **Preview + landing:** the clean customer PDF previews before share; items flow into Invoices & Quotes with no
  retyping (exists — strengthen the handoff).
- **Test:** `PriceListOCRTests` — a rendered price-list image parses to the expected name/price rows; PDF export
  reads back the row count and a known price.

### 5. daydiary — Mood Diary (3.5 → 4.5)
- **Wow move:** give something back. After a tap, show **your month as a line/dots** and a one-sentence insight
  ("3 good days in a row", "Tuesdays tend to dip"), and a **streak**. The log becomes a mirror, not a black hole.
- **Smart default:** today pre-selected, one-tap save; before-4am counts for the day just ended (DP fix — keep).
- **Preview + notify:** gentle evening reminder (set-once + Test run). Tapping it opens the diary page (not Home).
- **Test:** `MoodTrendTests` — a seeded month of entries produces the right streak count and the right "best/worst
  weekday" summary string.

### 6. faceemoji — Face Emoji (3.5 → 4.5)
- **Wow move:** **auto-cover every face in one tap** with a sensible emoji, sized and angled to each face, with a
  per-face tap to change or reveal. Add a **blur / sticker / sunglasses** choice beyond a flat emoji. Works on video,
  not just photos.
- **Smart default:** all faces covered on open; the user *reveals* exceptions rather than placing each.
- **Preview + landing:** the covered image/video previews before save/share; stays reachable from every photo/video
  door and from Scrubber.
- **Test:** `FaceEmojiAutoTests` — a multi-face fixture returns one covering per detected face at the face's bounds.

### 7. light — Flashlight+ (3.5 → 4.5)
- **Wow move:** promote the thing nobody else has to the top: **"Signal for help"** — type a word, it flashes real
  Morse + screen-red strobe (SOS pre-filled), with a plain "flashing SOS" readout. Make the hero moment the message,
  not the torch.
- **Smart default:** steady torch on open (what people came for); patterns/Morse one tap below, each tap-to-toggle.
- **Preview:** the Morse readout shows the dots/dashes for the typed word before/while sending.
- **Test:** `MorseTests` — "SOS" and a sample word map to the correct on/off timing sequence (dot/dash/gap units).

### 8. stitch — Long Screenshot (3.5 → 4.5)
- **Wow move:** **auto-trim the repeated chrome** (status bar, nav bar, keyboard) and *show* the seams it removed, so
  the join is invisibly clean — and a one-line "removed 3 duplicate bars" proof. Auto-pick the just-taken burst.
- **Smart default:** "use the screenshots I just took" already exists — make it the hero and auto-order them.
- **Preview + landing:** tall preview before save; PDF-into-pages option (exists). Save to Photos / share.
- **Test:** `StitchChromeTests` — two overlapping fixtures merge to the expected height with the overlap removed
  (height ≈ sum − overlap), seam count asserted.

### 9. formatfix — Format Fixer (3.5 → 4.5)
- **Wow move:** **diagnose, don't just convert.** On import, name the exact problem in plain words ("This is a HEIC —
  many sites and Windows can't open it") and offer the one fix as the primary button. Turn a converter into an
  "it finally opens" fixer.
- **Smart default:** target format auto-chosen per input for "opens everywhere" (HEIC→JPG, MOV→MP4); per-type grid
  stays under "More".
- **Preview + landing:** inline playback / image preview before save (exists); share sheet.
- **Test:** `FormatDiagnoseTests` — a HEIC and a MOV each return the expected plain-words diagnosis + recommended
  target; converted output has the target UTI.

### 10. zipmaker — Make a Zip (3.5 → 4.5)
- **Wow move:** make the delight visible — **"one file, opens on any phone or computer"** front and centre, with the
  photo-shrink + GPS-strip presented as a one-tap **"email-ready"** choice (it's already in code, just buried under a
  toggle). Offer a **password-protected zip** for sensitive files (nothing else on the phone does this simply).
- **Smart default:** detect photos → suggest "email-ready" automatically; smart archive name from the files.
- **Preview + landing:** file list + total + readback verify (exists); KeepShare (exists).
- **Test:** `ZipWowTests` — email-ready path produces a smaller zip that reads back with the right file count and no
  GPS in the contained JPEGs; password path round-trips.

### 11. fileviewer — File Opener (3.5 → 4.5)
- **Wow move:** never dead-end — after opening, offer **"do something with it"**: a file that won't preview routes to
  Format Fixer; a doc offers **extract text / extract images / read aloud / search inside**; a book remembers your
  place. Turn a passive viewer into the "any file, then act on it" hub.
- **Smart default:** best reader auto-chosen (exists); the top action matches the file kind.
- **Preview + landing:** renders in place (exists); share/save on.
- **Test:** `FileOpenerActionsTests` — for a .docx assert extractable text; for an unpreviewable type assert the
  Format-Fixer handoff is offered (not a dead end).

### 12. contacts — Contacts (3.5 → 4.5)
- **Wow move:** a **merge preview** ("these 2 look like the same person — keep both numbers?") before any permanent
  merge, and a **"missing birthdays / missing details"** finder that turns cleanup into a guided tidy. Backup first
  (exists, keep).
- **Smart default:** propose the safe merges, let the user confirm as a batch with swipe-to-select.
- **Preview + landing:** .vcf backup lands in Files; birthday reminders land in the calendar.
- **Test:** `ContactsMergePreviewTests` — a fixture with a known dup pair proposes exactly that merge and preserves
  both phone numbers in the preview model.

### 13 & 14. shrinkphotos / shrinkvideos — (3.5 → 4.5)
- **Fold-or-elevate decision:** keep the tiles (discoverability for "free up space"), but give them the job
  Fit-Under-a-Limit doesn't: **space recovery with proof**. Hero = "Free up N GB" with the biggest offenders
  pre-picked (DP already did five-biggest for video) and a **before/after quality A–B** so the user trusts it's the
  same picture. Replace-in-place option that routes deletes through iOS's own sheet (recoverable).
- **Smart default:** pre-pick the biggest; show GB reclaimable up top; one primary button.
- **Preview + landing:** A–B quality compare before replace; completion notify when backgrounded.
- **Test:** `SpaceRecoverTests` — picks the N largest, computes reclaimed bytes correctly, and the shrunk output is
  under target while SSIM/quality stays above a floor on a generated image/video.

---

## Platform parity note
All 14 elevation targets exist on **both** iOS and Android except `mileage` and `pricelist` (iOS only — Android has
`parked`/`business` tiles but not these two; Android parity for them is a later step per `docs/android-parity.md`).
Elevate iOS first, port the validated batch to Android before any store submit (owner's standing rule).

## Addendum — code-read corrections (be honest about method)

The ranked table above was a first pass scored mostly from catalog blurbs + Deep-Pass history. Reading the actual
source of the "below-bar" tools changed several scores **upward** — the blurbs undersell tools that have already been
elevated. Recording this so the audit is truthful, not just tidy:

| id | first-pass | after code-read | what the code actually already has |
|---|---|---|---|
| audioconvert | 3.0 | **3.75** | "What's it for?" purpose chips that auto-pick the format, batch convert, extract-from-video, silent-file detection, honest video-sound sizing. The smart-default wow move I "proposed" is already built; only the single hero action + "already plays everywhere" detection remain. |
| audiocompress | 3.0 | **3.75** | A full "Fit under a size" mode (1/5/10/20/25 MB) with `AudioConvert.level(fitting:)` choosing the best quality that fits, size compare, video sound, honest "trim it first" guidance. My proposed "Fit my email" is essentially there — only the named mail/iMessage presets as a one-tap default remain. |
| faceemoji | 3.5 | **4.0** | Auto-covers **every** face on open; tap to uncover; handles video (`VideoFormat.fitRect`). My "no auto-pick" claim was wrong. |
| daydiary | 3.5 | **3.75 → 4.25 (elevated)** | Already had a colour-calendar Review + `streak` + `tally`. Real gap was narrower: no weekday-pattern insight and the look-back gave only raw colour. **Elevated this run** (see below). |
| zipmaker | 3.5 | **3.75** | Progress + readback-verify + photo-shrink + GPS-strip + email note + KeepShare already present; only surfacing the "email-ready" one-tap + a password-zip remain. |
| fileviewer | 3.5 | **3.75** | Custom readers for EPUB/MOBI/CBZ/EML/SQLite/RAW beyond QuickLook, "open from anywhere" card, text-instead-of-blank handling. Remaining gap: the "now do something with it" action chain. |

**Net:** the genuinely below-bar set is smaller and sharper than the first pass implied. The tools with a *confirmed*
real gap on code inspection are **mileage** (free-text entry only — no MapKit address autocomplete, no auto-detect) and
**pricelist** (no photo/OCR import — only `SwiftUI`+`PDFKit`), both iOS-only. The rest sit at 3.75–4 and need a single
hero-action/wow-surfacing tweak rather than a rebuild. Lesson for the next pass: score from source, not blurbs.

## Elevated this run

### daydiary — Mood Diary (3.75 → 4.25) — built, CI-pending
The look-back now gives something back. New pure engine `DayDiary.insight(_:today:cal:)` + `Insight` struct computes,
over every logged day, the weekday that tends to go **best** or **worst** (only when one clearly stands out — ≥5 days,
≥2 samples that weekday, a real lean) plus the overall good-day percentage; surfaced inside the **locked** Review
(privacy boundary kept — it's an aggregate, the notes stay behind the PIN), computed off the main thread (never-freeze).
- Files: `ios/HandyTools/Engines/DayDiary.swift` (`parseKey`, `insight`, `Insight`, `DiaryStore.allDays()`),
  `ios/HandyTools/Tools/DayDiaryView.swift` (Review insight lines), 3 new strings ×8 languages in both `translations.json`.
- Proof: `ios/HandyToolsTests/MoodTrendTests.swift` — asserts bright/hard weekday on a seeded Sat-good/Mon-hard set,
  the streak over a consecutive run, the quiet-until-enough-data guard, no-false-pattern on 50/50 days, and parseKey↔key.
  (Real-output assertions, not "it opened".) CI run id recorded once ios-check completes on rebuild-wow.

## How each elevation is proven
Per the gold-book Proof gate: build green on `ios-check.yml` (Mac, serial — do not cancel other branches' runs) and
Android CI green (`android.yml` compiles `test`; run `android-device.yml` before calling green), a **real-output**
engine/flow test that asserts the improved OUTPUT (not just that the screen opens), and a light+dark screenshot pass
against C1–C7. This doc's score-before→after and the CI run id are recorded here as each tool is elevated.
