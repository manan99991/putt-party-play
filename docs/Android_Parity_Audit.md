# Android parity audit (14 Dec 2026)

Manan's rule: the Android app matches the iPhone tool for tool and feature for feature. This is the gate before any
store submit. This audit compares every iPhone tool (`TOOLS` in `ios/HandyTools/App.swift`, 84 tools) with Android
(`ALL_TOOLS` in `android/.../ui/HomeScreen.kt`) on branch `wip-next2` at `7fb44df0c`.

How it was checked: each pair's screens were read side by side (every on-screen line, option and button), plus the
engines behind them, the Home tabs (`HomeShelves`) and the Build-your-own steps and ready-made tools. "Same" means the
same job, inputs, main options and output were found on both. It is a reading check, not a phone check.

Since the first quick id diff, the 11 audio tools have landed on Android (merge `7b2ae311b`), so they are no longer missing.

## Summary

| | Count |
|---|---|
| iPhone tools | 84 |
| Same on Android (light check) | 35 |
| On Android with fewer features | 39 |
| Missing on Android | 10 |
| Android-only tools | 14 |

Biggest gaps, by how many people they touch:
1. **Missing tools on Home's "Most loved" (free on iPhone):** Sticker Maker, Menu Assistant. Measure is free on iPhone and missing.
2. **Missing Pro tools on Home:** Contacts (its own tool), Business Cards, Text Studio, Photo to Checklist, Plan My Day, Audio Lab.
3. **Thin versions of big tools:** Sleep Sounds (iPhone: 20+ sounds, mixing, ready mixes, bedtime nudge, night recorder;
   Android: a few noises and a timer), Video Studio (iPhone has ~4x the looks, vibes and Time Machine styles), GPS Dashboard
   (no trip computer, HUD, speed warning or meter alert), Pro Camera (no scene coaching, video modes or guided shots),
   Photo Studio (no product photo, profile picture, fix-a-dull-photo or passport rule check), Data Grabber (no auto kind,
   contacts, calendar or Excel), Price Check (1 of 5 modes), Warranty (no fuzzy search, return window, claim pack, alerts).
4. **Build your own:** 2 iPhone steps missing on Android (`postTo`, `videoCelebrate`) and 35 iPhone ready-made tools missing
   (11 voice presets, the portal/ID-photo ones, listen-to/summary ones, the business promo ones).

## Progress (branch `android-parity`, updated 14 Dec)

The 10 missing tools now have Android pages. "Proven" means the build and the on-device tests passed in CI. "Built"
means the code compiled and its unit tests pass, but no device run has checked its output yet. The last column lists
what the iPhone still does that the Android port does not.

| Tool | Commit | Status | Still short of the iPhone |
|---|---|---|---|
| `sticker` Sticker Maker | 1a5bc03 | Proven: build 49329201637, device 49329207711 | WhatsApp packs are still stickers only (no animated WebP). Copy shares the picture through the clipboard as a link. |
| `menu` Menu Assistant | 21a9f10 | Proven: build 49332770567, device 49332775300 | Fixing misread words covers one-letter slips only (no dictionary). |
| `contacts` Contacts | 21a9f10 | Built; unit-tested; in the passing builds; no device test of the page | Can't create groups, add or remove a photo, or plan a call or visit with drive time. |
| `cards` Business Cards | b70623d | Proven: a printed card read correctly in device run 49338014264 | Doesn't set the contact's photo. |
| `textstudio` Text Studio | b70623d | Built; no device test | The AI rewrites (shorter, tone, reply, subject lines) need Gemini Nano. Other phones get rule-based fixes only. |
| `planner` Photo to Checklist | 4ee99d3 | Proven: device 49338014264 (whiteboard read with ticks) | Sends to the calendar as an .ics file and a checklist share. Android has no system Reminders app to write into. |
| `untangle` Plan My Day | 817ab91 | Proven: device 49338014264 (UI test checks the plan, Done re-timing and the picture) | No in-app list of nearby stores with drive times, and no "show my list when I get here" alerts (needs a places service and geofencing). Opens Maps search instead. Worry or decision text isn't sent on to Think it through. |
| `audiolab` Audio Lab | 53b31ce | Proven: device 49345782380 (page test: preset, tone, eject), build 49348150391. The tone and pitch maths are unit-tested; the sound itself isn't checked on the device | Nothing known. |
| `seeread` See & Read | d2f656f | Proven: device 49345782380 (a drawn sign described with its text; a yellow-on-black frame checked pixel by pixel) | Read text opens the Lens page rather than sitting inside the hub. People are counted by faces (the iPhone counts upper bodies). |
| `measure` Measure | 3e89dc1 | Fallbacks proven: device 49345782380 (no-AR phone offers the ruler and photo; a made-up photo measured 20.1 cm). The ARCore path has never run on a real AR phone | Whole-room floor plan (iPhone LiDAR only), and a photo with the numbers drawn on. ARCore is optional; phones without it get the screen ruler and measuring from a photo. |

Fixed along the way: each new tool's real page had been registered before a placeholder with the same route, and the
placeholder replaced it. Now the new tools are left out of the placeholder loop.

Home: "Thinking tools" is now "Think it through" on Home, as on the iPhone, and "Plan my day" is the new tool.

Build your own: `postTo` ("Get it ready to post") is ported (unit tests in build 49348150391; the finish card hasn't been run on a device), with the iPhone's planner words, the ready-made "Post a
video to TikTok, Reels or Shorts" and Post it's own finish card. `videoCelebrate` is still missing, because Android has
no Celebrate engine yet (50 celebrations with decorations and a greeting kept clear of faces).

Not started yet: the other 34 ready-made tools and the partial tools listed below.

## Progress (branch `android-parity-partials`, updated 14 Dec)

The partial tools brought up to the iPhone. "Proven" means the build passed and the on-device test
(`PartialsOnDeviceTest`, made-up input, checks real output) passed in CI. The last column is what the iPhone still
does that the Android port does not.

| Tool | Commit | Status | Still short of the iPhone |
|---|---|---|---|
| `rest` Sleep Sounds | e8f3651 | Proven: build 49357233264, device 49370480743 | 21 sounds synthesised sample-for-sample like the iPhone, 3-sound mixes, 6 ready mixes, fade-out timer, bedtime nudge, night recorder. Lock-screen control is the notification's Stop only (no media session scrubber). Play Console needs the media-playback + microphone foreground-service declaration (see rulebook). |
| `pricecheck` Price Check | e68c49c | Proven: device 49370480743 | All 5 modes. Nothing known. |
| `pdfprotect` Protect | e68c49c | Proven: device 49370480743 | Nothing known. Non-Latin watermark text is drawn as a picture (PDFBox's built-in font is Latin only). |
| `warranty` Warranty & Receipts | e68c49c | Proven: device 49370480743 | Nothing known. |
| `gpsdash` GPS Dashboard | 8fc0dd7 | Proven: device 49370480743 | Trip computer, speed warning, HUD, meter countdown all ported. Find my car opens the Parked tool. |
| `parked` Auto-park (save my spot hands-free) | 37343c0 | Proven: device 49376795072 | GPS-speed drive/park detection (no activity chip on Android), spot picked to 25/50/100/500 m, "Car parked" notification opening Find my car, all on-device. Background location is requested only when Parking is switched on, with a plain reason (Manan accepted this on iOS). **Needs Manan's approval of the Play background-location declaration before a production submit — see below. Do not submit.** |
| `datagrab` Data Grabber | 8fc0dd7 | Proven: device 49370480743 | The AI tidy-up of messy text (iPhone: on-device model) isn't ported; Gemini Nano is on few phones. |
| `studio` Photo Studio jobs | 8fc0dd7 | Proven: device 49370480743 | Product photo, profile picture and fix-a-photo done. Passport photo with rule check and the cut-out on your own photo backdrop are not ported yet. |
| `light` Flashlight+ | a7bf4dd | Proven: device 49370480743 | "Flash when someone calls" opens the system setting (Android's own flash alerts) with a Test run; the app can't flash the LED for calls itself without a call-screening role. |
| `zipmaker` Make a Zip | a7bf4dd | Proven: device 49370480743 | File list, rename, shrink photos, strip location, email fit. The audit's "password zip" was wrong: the iPhone has none either. |
| `shield` Scam Check | a7bf4dd | Proven: device 49370480743 | Newest screenshot and "warn my family" done. Nothing known. |
| `pdfconvert` Convert | a7bf4dd, 56dad79 | Proven: device 49370480743 | Page range, the iPhone's 3 sizes, PNG, word count, tables to Excel. Nothing known. |
| `procam` Pro Camera | c9e24a4 | Proven: build 49366600978, device 49370480743 (looks, report PDF, guided flow; a real shot on the emulator camera) | Scene reading uses ML Kit labels and faces instead of Apple Vision (no text-line count, so "page spotted" relies on labels). Android auto-exposure can't be given a slowest shutter, so action/pet/page scenes hold the frame rate up instead (30 fps = never slower than 1/30 s, not 1/500 s). White balance is 5 presets, not a Kelvin slider. No RAW, focus peaking, zebras or histogram yet. Video stabilisation is on/off (no "cinematic extended"). |
| `pdfannotate` Annotate | — | Checked: already matches | Same 6 colours, highlight and pen, undo and clear page as the iPhone. The audit row was out of date. |
| `comicstrip` Comic Strip | — | Not matched | The iPhone's extra looks come from Apple's Image Playground, which has no Android equivalent. |
| `thinking` Think it through | 8111868 | Proven: build 50185967608 (unit: ThinkBrainTest, ThinkNumbersTest), device 50185970660 (a decision renders both options on a weighable board with the even-lean label; a worry gives the money + work guidance, real steps and the finance caution) | The one box, matched to the iPhone's built-in engine: reads what you typed (worry, decision, to-dos, how a message comes across, places near you) and answers that — weighable decision board with a live lean, "The numbers" worked out exactly from your own amounts, a region crisis-help card, message tone variants, small steps with break-down, and it reads Plan My Day's hand-off (`ThinkSeed`) on open. Short of the iPhone: text + paste input only (no speech or screenshot-OCR input), no saved-conversation history list, no one-step-at-a-time focus screen. The kinds that need a language model to write fresh prose — explain, reword, plan something new, recipe, time estimate — say so honestly and point back to what it can answer on-device; Android has no on-device LLM yet, the same floor the iPhone shows without Apple Intelligence, so the model-written refinement chips and a decision "reply you could send" aren't shown. |
| `stitch` Long Screenshot | 8111868 | Proven: build 50193066214 (unit StitchEngineTest), device 50193069642 | Auto-orders shots from any pick order, de-dupes the shared status/nav chrome, measures and removes each pair's overlap, marks the joins; reorder/drop/reverse controls. Still iPhone-only: "use my latest screenshots", PDF-into-A4-pages export, and hide-faces-before-sharing. |
| `colorvision` Color Vision | 3b660e2 | Proven: build 50193066214 (unit ColorToolsTest), device 50193069642 | Four jobs matched: See clearer (daltonise), Simulate (Viénot, in linear light), Sample a colour (tap to name + "do these match?" via CIE Lab ΔE), Which type? (six-round odd-one-out check). Live-camera modes and single-hue highlight stay iPhone-only. |
| `codes` QR & Wi-Fi | 339d561 | Proven: build 50195599824 (unit LinkCleanerTest), device 50195602589 | A scanned link reveals its true destination (LinkCleaner unwraps redirectors, strips tracking); Open/Copy use the clean link. Styled QR looks (round dots, centre image), batch codes and the printable Wi-Fi card stay to do. |
| `converter` Format Fixer | 339d561 | Proven: build 50195599824 (unit FormatPurposeTest), device 50195602589 | Adds the iPhone's "What's it for?" job-worded targets (website won't open it, keep see-through, smallest, print, just the sound). Converter already did photos/PDF/audio/video; a single mixed photo+video batch and metadata-strip remain. |
| `scrubber` Privacy Scrubber | 887818b | Proven: build 50197305649, device 50197308189 | Adds the location card ("This photo contains your location") read from EXIF before scrubbing. Already had face/text detection, the four looks (pixelate/blur/block/emoji), drag-to-add and metadata strip. Per-detected-box tap-toggle stays a group toggle on Android. |
| `sorted` Receipts & Bills | 5cae4a0 | Proven: build 50199763714 (unit SortedEngineTest), device 50199766143 | Adds the pay-link caution: when a bill carries a link, the card names where it really goes (via LinkCleaner) so a lookalike biller is spotted before paying. Still short: fix-fields-before-saving, reminder choice + Test run, and the My-letters list. |
| `lens` Lens | 71bd417 | Proven: device 50205379319 (app built + on-device tests) | Adds "Save as audio" — the read-aloud text is synthesised to a real WAV via on-device TTS and handed to the share sheet (a keepable file, the right landing point). Lens already had Listen + Gist. Still short of the iPhone: link/PDF input, sentence-skip + time-left, and the plain-English label view. |
| `docs` Scan | cfd795c, 744e731f, 6bc531fa | Proven: device 50203104164 (watermark), 50225323983 (reorder + split), 50243457136 (size-limit + bill reminder) | **At parity.** Adds "watermark for a copy", page reorder, "Split into separate PDFs", **size-limit export** (keeps the searchable text layer by downsampling images, not rasterizing — DocEngine.exportSearchablePdfUnderBytes) and **reminder from a scanned bill** (BillDue reads a due date off the OCR; BillReminder sets a one-shot, Test run, opens the Scan tab). Already had per-page Color/Grayscale/B&W and rotation. |
| `cleanup` Cleaner | 12917c2, e164b29f, 928eec45 | Proven: device 50203104164 (Free 1 GB), 50228988216 (Quick Sort), 50231685594 (clean reminder) | At parity. Adds "Free 1 GB — the biggest first", the Quick Sort swipe-to-tidy screen (card deck: Quick 20 / This month / Free 1 GB / Free 5 GB / Screenshots / Videos; swipe keep-right, delete-left; pile review; system/recoverable-Trash delete), and "Notify me when it's time to clean" (a daily inexact-alarm nudge once screenshots pass a number you pick, with a Test run, opening the Cleaner). Screenshots with/without-people split was already present (ShotsReview). (Big-video "notify" ships in Shrink Videos; low-space nudge is the one remaining smart-alert.) |
| `identify` Identify | — | Closest alternative shipped | Android names objects (with a confidence %) and reads barcodes via ML Kit image labelling — the honest closest alternative. Plant/breed naming needs an on-device fine-grained classifier Google doesn't bundle on Android, so it isn't a dead end but it isn't the iPhone's species/breed names. |
| `voice` Voice → Notes | — | Checked: already matches | Android shows the transcript, a Summary and To-dos (as tabs); the iPhone shows them in one card — a layout choice, the content is at parity. The audit row was out of date. |
| `medreminder` Medicine Reminders | — | Checked: already matches | Caregiver + refill are already there: followUps, shareText/import a list to another phone ("tenzy-meds:"), weekSummary, the caregiver update text, refillMessage + the crossed-refill alert. The audit row was out of date. |
| `animate` Animate | 670a20f, aaa39543 | Proven: device 50225323983 (flipbook print), 50243457136 (music-on-beat) | **At parity.** Android has the 26 styles, the paper-flipbook print, and now **add-your-music-on-the-beat** (BeatSync: on-device tempo detect, cuts snapped to whole beats, song re-encoded to AAC and muxed in). The "where will you post it" platform sizes were already in the Shape picker (Reels/TikTok/Shorts, Square, Portrait, YouTube) — that row was stale. |
| `pdfpages` Organize Pages | 8263adc | Proven: build 50209892883 (unit PdfPagesLogicTest), device 50209895815 | The audit's "drag-reorder grid" was stale — the iPhone's `PDFPagesView` uses up/down arrow buttons too, not a drag grid. The real iPhone extras over Android were the quick-actions: now added Turn all, Undo all (rebuilds the first order from the source pages, shown only once edited) and a per-row "was page N · 90°" line. Still iPhone-only: "Fix upside-down pages" (an on-render orientation heuristic). |

Done on this branch (18 Dec, last four tools): **Scan** size-limit export + reminder-from-bill (now at parity); **Animate**
add-your-music-on-the-beat (now at parity; platform sizes were already present); **Video** — the one-place hub (shrink/trim/
convert/mute/extract-audio/GIF/social), new route "video" with a Home tile; **Search My Photos** (`memory`) now reads all
photos AND videos with OCR + ML Kit labels, battery/thermal-aware and resumable, ranked with "why it matched". All four
proven green (device 50243457136, build 50242159403).

Still short of the iPhone (not this branch): Receipts & Bills (fix fields before saving, reminder choice, Test run, My
letters), Lens (link/PDF input, sentence skip, plain-English label), Identify (plants/breeds — needs a classifier model
Android doesn't bundle; names objects + barcodes today), Social Video (burned-in captions via the builder branch's
`videoCaptions`, and the cover-frame picker), Translate (two-way conversation layout). Video Studio vibes and sparkle are
left for the rebuild-effects worker.

## Needs Manan's approval — Play background-location declaration (do not submit)

Auto-park (`parked`) is built, green and shipping-ready, but ACCESS_BACKGROUND_LOCATION means Google Play's
**App content → Location permissions** form must be filled before a production release. It is NOT submitted. The
app only asks for background location after the person turns Parking on, with a plain reason, and nothing leaves
the phone. Draft answers for Manan to approve, then paste in the Play Console (App content → Sensitive app
permissions → Location):

- **Which feature uses background location:** "Save where I parked" (auto-park) in the GPS Dashboard / Where I Parked tool.
- **Why the app needs it in the background:** To notice, with no action from the user, when a drive ends and the car is
  parked, and save the spot so they can walk back to it later — the car is parked while the app is closed, so the fix
  must be read in the background.
- **Is foreground access enough? No.** The event to capture (getting out of the car) happens while the app is not open.
- **How often / why continuous:** A coarse fix about every 30 s or 20 m only while Parking is switched on; it stops as
  soon as Parking is switched off.
- **User benefit (shown to the user):** "Tenzy saves where you parked by itself, so you never lose your car."
- **Data handling:** On-device only. No location is uploaded, shared or collected (matches the Data safety form).
- **Demo video Play requires:** a short screen recording showing — (1) opening Where I Parked, (2) turning Parking on,
  (3) the system background-location prompt and the in-app reason shown first, (4) a simulated drive ending with the
  "Car parked" notification, (5) turning Parking off. (To be recorded from the release build on Manan's phone.)

If Manan would rather not take on the background-location review, the fallback is already shipped and is not a dead
end: manual "Save this spot", the Control Center / quick-save, and Find my car all work without background location,
and the page explains how to turn hands-free saving on in Settings.

## Missing on Android

| iPhone tool | What it does on iPhone | Android today |
|---|---|---|
| `sticker` Sticker Maker | Cuts out people/pets/things from one or many photos, 10 sticker styles (edge colour, comic outline, neon glow, drop shadow, backdrop), optional words, animated stickers, copy to chats, save, printable sticker sheet PDF | Only the builder `sticker` step (one plain sticker). No tool. |
| `menu` Menu Assistant | Reads a menu photo, translates dishes, prices in your money, what's in each, diet filter, "What should I order?" picks, allergy caution | Nothing |
| `cards` Business Cards | Scans one card or a whole stack (front/back pairing), each card a contact to check, duplicates detected, "Where did you meet?" note, follow-up reminder, LinkedIn search, share as QR | Capture (in Docs) reads one card and opens the contacts app; no stack, no review, no duplicate check |
| `contacts` Contacts | Own tool: find contacts that match (no email, no birthday...), act on many at once, merge duplicates, scheduled backup, move between accounts, ask for details | Pieces live inside Clean Up (duplicates, empty contacts, .vcf) and a transfer dialog; "Ask for details" is its own tile. No contacts tool. |
| `textstudio` Text Studio | Fix spelling, make shorter/longer, bullets, summarize, rewrite formal/casual, draft a reply (yes/no/ask/thank), subject lines | Text Tools: case changes, trim spaces, counts. No fix, shorten, bullets, summary, reply. |
| `planner` Photo to Checklist | Photo of a whiteboard, wall calendar, list or week plan becomes a tickable planner with dated items and an 8:00 morning note (with Test run) | Nothing |
| `untangle` Plan My Day | To-dos plus how you feel → a timed plan; voice input, screenshot input, nudges as each step starts, add to reminders, share as picture, nearby places | Thinking tools' "My Day" lays tasks by time only; no mood, no timed plan, no nudges |
| `audiolab` Audio Lab | Instrument tuner (guitar strings, reference pitch), tone generator, speaker test (left/right, sweep, hearing check, bass rattle), eject water | Nothing (Instruments has a sound meter only) |
| `measure` Measure | AR tape measure and room scan | Nothing (needs ARCore, a new dependency) |
| `seeread` See & Read (hub) | Read text, describe the scene, magnifier (freeze, high contrast looks, light) | Android's See & Read is the reader only; no magnifier, no describe-scene |

(`seeread` counts as missing because two of its three jobs are absent; its reader half is compared under Lens below.)

## On Android with fewer features

| iPhone tool | Android tool | Missing on Android |
|---|---|---|
| `studio` Photo Studio | `media` Media Studio | Job picker (product listing photo on white with shadow, profile picture, fix a dark/dull photo with before/after, passport with rule check, score, guide lines and 4x6 sheet, cut-out with blurred/own-photo backdrops, 2x upscale) |
| `video` Video | `video` (new hub) + `media` + `gifmaker` | **Ported 18 Dec (device 50243457136):** a dedicated Video hub (route "video") with Shrink-to-a-size, Trim, Convert to MP4, Mute, Audio only, GIF, and For-social reshape — routes to VideoSteps/MediaEngine. Still iPhone-only: trim's drag-ends filmstrip (Android uses a range slider), "best part" finder, and the save-and-delete-original. |
| `formatfix` Format Fixer | `converter` | Photos and videos set separately in one batch, job-worded targets ("website won't open it", "keep see-through"), metadata stripped from every file |
| `scrub` Privacy Scrubber | `scrubber` | Location card ("this photo contains your location"), tap boxes to toggle, block/pixelate/sticker looks |
| `qrwifi` QR & Wi-Fi | `codes` | Styled codes (round dots, centre picture, caption, scan-tested), batch codes, printable Wi-Fi card, "where this link really goes" safety check before opening |
| `cleaner` Cleaner | `cleanup` | Quick Sort (swipe keep/delete), "free 1 GB biggest first", screenshots with/without people split, videos sent to you, burst extras, "notify me when it's time to clean" |
| `scan` Scan | `docs` | Per-page looks (enhance, black and white), page reorder, reminder from a scanned bill, watermark for a copy, size limit / split on export |
| `datagrab` Data Grabber | `scancsv` | Auto-detect receipt/card/event/table, contact and calendar outputs, header row switch, Excel (.xlsx) |
| `warranty` Warranty & Receipts | `receipts` | Fuzzy search, return window, alerts before return/warranty end with Test run, claim pack PDF, problem photo |
| `sorted` Receipts & Bills | `sorted` | Fix fields before saving, reminder choice + "again on the day", Test run, My letters list, pay-link caution |
| `memory` Search My Photos | `memory` | **Ported 18 Dec (device 50243457136):** now indexes all photos AND videos with OCR + ML Kit image labels (was screenshots only), battery/thermal-aware + resumable, ranked search with "why it matched" ("Shows dog 82%" / "Says: …"). Still iPhone-only: a one-line AI answer (needs Gemini Nano) and true when-app-closed background indexing (no WorkManager — resumes on next open). |
| (See & Read's reader) | `lens` | Link and PDF input, sentence skip and time left, save as audio, plain-English view of a label |
| `thinking` Think it through | `thinking` | Decisions with options and a best pick, plans, follow-up questions, "more simply / more detail / another angle", suggested replies |
| `voicenotes` Voice → Notes | `voice` | Comparable (Android has more trimming). Missing: summary card with to-dos in the iPhone layout |
| `light` Flashlight+ | `flashlight` | Emergency light (SOS on LED and screen with siren), auto-off timer, "flash when someone calls" setup |
| `procam` Pro Camera | `procam` | Scene coaching, video modes (sports, low light, interview, walk and talk, cinematic), guided shots (rental car, moving in, selling, damaged parcel) into a dated PDF, white balance, long exposure |
| `celebrate` Video Studio | `videofx` | Vibes (old print, 1950s, home movie, VHS, breaking news...), "How much" levels, words styles; Time Machine has fewer looks |
| `gpsdash` GPS Dashboard | `gpsdash` + `parked` | Trip computer, speed warning, windshield HUD, meter countdown, share exact location |
| `rest` Sleep Sounds | `rest` | Sound library (rain, waves, fire, birds, bowl...), up to 3 layered with levels, ready-made mixes, fade-out timer, bedtime nudge, night recorder |
| `colorvision` Color Vision | `colorvision` | Live camera, "which type am I?" check, name a colour, "do these match?", highlight one colour, simulate for family |
| `animate` Animate | `animate` | 26 styles vs Android's set, add your music on the beat, "where will you post it" sizes, print a paper flipbook |
| `pricecheck` Price Check | `pricecheck` | Cart vs budget, sale price stacking, split the bill, decode a label (Android has best deal only) |
| `pdfprotect` Protect | `pdfprotect` | Watermark every page (who it's for, burned in), block printing/copying, make a strong password |
| `pdfconvert` Convert | `pdfconvert` | Page range, image quality, Word-style text export (check) |
| `pdfpages` Organize Pages | `pdfpages` | At parity (both use arrow buttons — the "drag grid" row was stale). Turn all, Undo all and per-row "was page N" now ported. iPhone-only: Fix upside-down pages. |
| `zipmaker` Make a Zip | `zipmaker` | Password zip, file list preview |
| `identify` Identify | `identify` | Plants and breeds named (Android names objects and barcodes) |
| `post` Social Video | `post` | Checked 18 Dec: the engine already matches (all 14 platforms, per-app plan/steps, captions-with-tags, splits, size limits, groups, prepare, send) and neither phone shows the plan steps in the UI — so the audit's "per-app checklist" note was wrong. Two real gaps remain: (1) burned-in on-screen captions of what's said (iOS has a Captions toggle; Android's recogniser-based caption burn lives on `android-parity-builder` as `videoCaptions`, not on this branch yet), and (2) the cover-frame picker (iOS lets you choose the opening still). |
| `stitch` Long Screenshot | `stitch` | Auto overlap trim preview controls |
| `medreminder` Medicine Reminders | `medreminder` | Caregiver share and refill flows are lighter |
| `findphone` Find My Phone | `findphone` | Phone Guard options lighter |
| `comicstrip` Comic Strip | `comicstrip` | Fewer panel styles |
| `audioconvert`, `audioedit`, `audiomix`, `ringtone`, `meetingnotes` | same ids | Ported 14 Dec with stated differences: no AIFF/CAF, join is sound only, ringtone via Sound settings, meeting file reading needs Android 13 |
| `translate` Translate | `translate` | Conversation mode layout and offline pack prompts differ |
| `pdfannotate` Annotate | `pdfannotate` | Fewer pen colours/shapes |
| `shield` Scam Check | `safety` | Comparable (Android adds link, number and QR checks). Missing: "warn my family" share text, "newest screenshot" button |

## Same on Android (light check)

fitit, shrinkvideos, shrinkphotos, pricewatch, brief, daydiary, pdfsign, pdfsearchable, pdfform, pdfredact, funny,
beatreel, trailer, collage, faceemoji, meme, scenes, fixit, terms, subfinder, parksign, billsplit, accident, inventory,
fileviewer, vault, invoice, mileage, pricelist, audiotags, soundboard, audioclean, audiocompress, speechnotes,
audiostudio.

## Android-only tools

docs (Docs & Capture hub), converter, instruments, share (Share & Connect), network, myphone, hearing, quick, storage,
wallet, parked (iPhone: inside GPS Dashboard), details (iPhone: inside Contacts), texttools, scansort/more hubs.

## Build your own

- Steps: iPhone 62, Android 60. Missing on Android: `postTo` (get a video ready to post), `videoCelebrate` (decorate a video).
- Ready-made tools: 35 iPhone ones not on Android: voice-alien, voice-announcer, voice-autotune, voice-cave, voice-ghost,
  voice-giant, voice-helium, voice-monster, voice-radio, voice-robot, voice-spanish, voice-walkie, voice-whisper,
  chat-scam, doc-portal, form-portal, id-portal, lecture-summary, letter-listen, meeting-email, page-listen, pdf-english,
  pdf-listen, pdf-summary, photo-listen, photo-sell, photo-words, photos-flipbook, reel-captions, rewrite-clear,
  signature-contact, video-celebrate, video-minute-email, video-post, whiteboard-email.

## Where tools are reached

- Home tabs: every Android tool has a tile (unit-tested). The iPhone tabs hold `menu`, `cards`, `measure`, `sticker`,
  `planner`, `untangle`, `contacts`, `audiolab`, `textstudio` — none exist on Android, so those tiles are missing there.
- Search: both search the catalog by name and keywords; the missing tools can't be found on Android.
- File screen and Share: out of scope here (File Opener / share-in work is on `fix-file-open`).

## Build order (this branch)

1. Sticker Maker, Menu Assistant (free, Home "Most loved" on iPhone)
2. Contacts, Business Cards, Text Studio, Photo to Checklist, Plan My Day, Audio Lab
3. Build your own: `postTo`, `videoCelebrate`, the 35 ready-made tools
4. The partial tools, biggest first: Sleep Sounds, Price Check, Data Grabber, Warranty, PDF Protect, Photo Studio jobs
5. Measure needs ARCore (a new dependency and a Play declaration check): ask Manan before adding it.

Progress against this list is logged in `docs/iOS_Parity_Log.md`.
