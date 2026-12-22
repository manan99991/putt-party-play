# Android and iPhone, tool by tool

21 December 2026, branch `tenzy-android-21dec`. iPhone side: `TOOLS` in `ios/HandyTools/App.swift` at `9aa951af` (85 tools)
and `ChainTemplates` (72 listed ready-made tools). Android side: `ui/HomeScreen.kt`, `ui/ParityTools.kt`,
`tools/audio/AudioTools.kt` and `tools/builder/Chain.kt`.

This is a comparison made by reading code, starting from the 14 to 18 December audits (`Android_Parity_Audit.md`) and
rechecking what changed since. It isn't a phone check. "Same" means the same job, inputs, main options and result.

## Count

| | Before 21 Dec | After the first round | Now (22 Dec) |
|---|---|---|---|
| Same | 63 | 68 | 80 |
| Left out of this release, agreed on 22 Dec | | | 2 |
| Behind | 19 | 14 | 0 |
| Part of it not possible on Android | 3 | 3 | 3 |
| Missing | 0 | 0 | 0 |
| **Total iPhone tools** | **85** | **85** | **85** |

Ready-made tools: before, 34 of the iPhone's were missing. Now none are. Android lists 74, the iPhone 72; the two extra
are Emoji mosaic and Slow motion.

The five that moved up are `sticker` (animated stickers), `menu` (misread words fixed with a dictionary), `cards` (the
contact's photo), `contacts` (plans for calls and visits) and `stitch` (latest screenshots, PDF, private details hidden).
Several others improved without changing group: Photo Studio got the passport check, Social Video got captions, and Video
Studio got vibes, sparkles and celebrations.

## Left out of this Android release (agreed on 22 December)

| iPhone tool | Still short | Why it isn't built |
|---|---|---|
| `untangle` Plan My Day | No list of nearby shops with travel times; it opens Maps instead | Apple gives this to iPhone apps free. On Android it needs a paid Google service, or sending the person's location to another company |
| `brief` Morning Summary | No weather | Android has no built-in weather service, so the person's rough location would go to a weather company |

## Closed on 22 December

| iPhone tool | On Android | Added |
|---|---|---|
| `studio` Photo Studio | `media` | Cut-out placed on your own photo. Results are shown before they're saved |
| `video` Video | `video` | Filmstrip for trimming, best part finder, preview before saving, "Save and bin the original" (the phone's own bin, 30 days) |
| `formatfix` Format Fixer | `converter` | Photos and videos in one batch |
| `scrub` Privacy Scrubber | `scrubber` | Tap one covered box to show or hide just that one |
| `qrwifi` QR & Wi-Fi | `codes` | Many codes on a printable sheet, a Wi-Fi card for guests, and every code read back before you use it |
| `sorted` Receipts & Bills | `sorted` | Fix the details before keeping, reminders with a test, My letters |
| `memory` Search My Photos | `memory` | A one-line answer with the photo it came from, and indexing overnight while charging |
| `datagrab` Data Grabber | `scancsv` | "Tidy the rows" on phones that have their own AI. Changed numbers are refused |
| `translate` Translate | `translate` | Face to face: each person reads their own half |
| `seeread` See & Read | `seeread`, `lens` | Links, PDFs (scanned ones too), back and skip by sentence, time left |
| `post` Social Video | `post` | Cover-picture chooser |
| `celebrate` Video Studio | `videofx` | Neon edges, Tokyo and beach backgrounds, start from a photo, preview that updates by itself |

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
rest, colorvision, fileviewer, pricecheck, vault, invoice, mileage, pricelist, speechnotes, audiostudio, and since 22 December studio, video, formatfix,
scrub, qrwifi, sorted, memory, datagrab, translate, seeread, post, celebrate.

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
| Jobs finish after you leave, with a note when ready | Done for Build your own, ready-made tools, bulk shrinking, and every tool that makes a video: Video, Format Fixer, Photo Studio, Privacy Scrubber, Beat Reel, Trailer, Funny Moments, Video Studio, Animate, GIFs, Social Video and Fit It. The audio tools keep going too. Android can still stop a very long job when the phone is short of memory |

Nothing on Android mentions either one: screens, notifications, translations and store text are checked by a unit test
(`NoWeatherPromiseTest`). Plan My Day's "Stores near me" opens Maps, or the Maps web page if there's no Maps app.

## Every tool: look first, close, swipe to pick

- **Way in:** every tool is on Home's shelves, in the business section, or one tap from its parent page. Six pages from the
  earliest versions (clipboard, screen capture, screen text, notification history, alarms, timers) couldn't work any more and
  are gone. The web page shortcut is now in Quick buttons.
- **Pro:** a locked tool is locked from the grid, search, alerts and shortcuts, with the app open or closed.
- **Close:** every page that Home, All tools or Settings opens has a way back at the top.
- **Look first:** what a tool makes is shown before it's saved or shared. On 22 December that was added for scans, signed
  and split PDFs, PDF to pictures, joined screenshots as PDF, receipts as PDF or CSV, the mileage CSV, See & Read's sound
  file, a batch of converted files, and PDFs, sounds and pictures from Build your own.
- **Swipe to pick:** hold one and slide over the others in Clean up, Free up space, Shrink, Contacts, Tidy up, files inside
  an archive, and the lines read from a photo in Checklists.
- Contacts, "Merge all": people who only share a number (a home landline) aren't joined. Same name with different numbers
  is shown to check one by one.

This was checked by reading each page's code. The pages the on-device tests open are listed in `androidTest`.

## Not checked on a real phone

Home with the keyboard open, whistle hearing across a room, measuring with the camera, buying and restoring Pro, sleep
sounds overnight, long jobs with the phone locked, captions of real speech, and how the app looks in each language.
