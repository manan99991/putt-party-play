# Android and iPhone, tool by tool

21 December 2026, branch `tenzy-android-21dec`. iPhone side: `TOOLS` in `ios/HandyTools/App.swift` at `9aa951af` (85 tools)
and `ChainTemplates` (72 listed ready-made tools). Android side: `ui/HomeScreen.kt`, `ui/ParityTools.kt`,
`tools/audio/AudioTools.kt` and `tools/builder/Chain.kt`.

This is a comparison made by reading code, starting from the 14 to 18 December audits (`Android_Parity_Audit.md`) and
rechecking what changed since. It isn't a phone check. "Same" means the same job, inputs, main options and result.

## Count

| | Before 21 Dec | Now |
|---|---|---|
| Same | 63 | 68 |
| Behind | 19 | 14 |
| Part of it not possible on Android | 3 | 3 |
| Missing | 0 | 0 |
| **Total iPhone tools** | **85** | **85** |

Ready-made tools: before, 34 of the iPhone's were missing. Now none are. Android lists 74, the iPhone 72; the two extra
are Emoji mosaic and Slow motion.

The five that moved up are `sticker` (animated stickers), `menu` (misread words fixed with a dictionary), `cards` (the
contact's photo), `contacts` (plans for calls and visits) and `stitch` (latest screenshots, PDF, private details hidden).
Several others improved without changing group: Photo Studio got the passport check, Social Video got captions, and Video
Studio got vibes, sparkles and celebrations.

## Behind

| iPhone tool | On Android | Still short |
|---|---|---|
| `studio` Photo Studio | `media` | No cut-out placed on your own photo |
| `video` Video | `video` | Trim uses a slider, not a filmstrip. No "best part" finder, no "save and delete the original" |
| `formatfix` Format Fixer | `converter` | Photos and videos can't be mixed in one batch |
| `scrub` Privacy Scrubber | `scrubber` | Found boxes switch on and off as a group, not one by one |
| `qrwifi` QR & Wi-Fi | `codes` | No many-at-once codes, no printable Wi-Fi card |
| `sorted` Receipts & Bills | `sorted` | No fixing of fields before saving, no My letters list |
| `memory` Search My Photos | `memory` | No one-line written answer; indexing carries on only when the app is next opened |
| `brief` Morning Summary | `brief` | No weather (the iPhone uses Apple's weather service) |
| `untangle` Plan My Day | `untangle` | No list of nearby shops with travel times; opens Maps instead |
| `datagrab` Data Grabber | `scancsv` | No AI tidy-up of messy text |
| `translate` Translate | `translate` | Two-way conversation layout differs |
| `seeread` See & Read | `seeread`, `lens` | Reader takes no link or PDF, and has no skip by sentence |
| `post` Social Video | `post` | No cover-picture chooser |
| `celebrate` Video Studio | `videofx` | No Neon edges light, no moving Tokyo or beach backgrounds, can't start from a photo, and the preview is a short clip you ask for rather than live. Vibes, sparkles, celebrations and tags were added on 21 Dec |

## Not possible on Android, or only on some phones

| iPhone tool | Why |
|---|---|
| `identify` Identify | Names of plants and breeds come from Apple's built-in recogniser. Android names objects and barcodes |
| `comicstrip` Comic Strip | The extra drawn looks come from Apple's Image Playground |
| `measure` Measure | Whole-room floor plans need the iPhone's depth sensor. Measuring needs a phone that supports Google's AR |

Also different, but counted as same: Text Studio's rewrites and Think it through's longer answers use the phone's own AI,
which few Android phones have, so others get the built-in rules. Color Vision's live camera view is iPhone only.
Checklists are shared or sent to the calendar because Android has no single Reminders app.

## Same

procam, fitit, stitch, cleaner, shrinkvideos, shrinkphotos, reclaim, scan, pdfredact, warranty, textstudio, thinking,
medreminder, pricewatch, planner, daydiary, menu, cards, pdfannotate, pdfconvert, pdfpages, pdfsign, pdfprotect,
pdfsearchable, pdfform, zipmaker, funny, beatreel, trailer, animate, collage, faceemoji, meme, scenes, sticker,
audioconvert, audiocompress, ringtone, audioedit, audiomix, audiotags, audioclean, meetingnotes, soundboard, voicenotes,
shield, contacts, light, findphone, fixit, terms, subfinder, parksign, billsplit, accident, inventory, gpsdash, audiolab,
rest, colorvision, fileviewer, pricecheck, vault, invoice, mileage, pricelist, speechnotes, audiostudio.

## The iPhone's December fixes

| Fix | Android |
|---|---|
| Today's receipts, papers and cards are found even if the photo is older | Done, with an on-device test for receipts |
| Shrunk videos are really smaller and look the same | Done; checked frame by frame, dropped if not smaller |
| Paste a link or screenshot when describing a tool | Done, with an on-device test |
| Home stays put when the keyboard opens | Done; not seen on a real phone |
| Readable words on the lime colour | Done |
| Two business cards join only if they are the same person | Done, unit-tested |
| Microphone let go when you leave | Done, unit-tested by scanning the code |
| Sensible file names, and a size note for email in Zip | Done, unit-tested |
| Find My Phone listens for a whistle only | Done |
| Jobs finish after you leave, with a note when ready | Done for Build your own, ready-made tools and bulk shrinking. The other video tools now keep going when you switch apps, but **stop if you leave their page** and don't send a note |

## Not checked on a real phone

Home with the keyboard open, whistle hearing across a room, measuring with the camera, buying and restoring Pro, sleep
sounds overnight, long jobs with the phone locked, captions of real speech, and how the app looks in each language.
