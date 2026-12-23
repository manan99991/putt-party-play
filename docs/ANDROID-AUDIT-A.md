# Android audit A

Tester A, 23 Dec 2026. App code of Android 1.0.24 (6541e16d), Pro opened the way the other device tests open it, health tools on. Emulator 1080x2400, three-button navigation, Android 14 and 11.

SEEN = watched on the emulator, with a screenshot or the file it made opened and read. CODE = read in the code, not watched. UNSURE = suspected. "Still in port" / "fixed in port" says what branch tenzy-android-port-24dec had at 3b470bd0; it was read, not run.

Papers, clips and photos are made up (android/qa/audit/make_fixtures.py). The scripts are in android/qa/audit/scripts. Pictures and files of each run are on the ci-logs branch under audit-a-(script).

## Summary

| Tool | Android page | Tested on device | Works | Bugs | Gaps | Looks |
|---|---|---|---|---|---|---|
| Every page (shared parts) | `shared` | yes | partly | 2 | 0 | 5 |
| Photo Studio | `media` | yes | partly | 4 | 2 | 0 |
| Privacy Scrubber | `scrubber` | first page | partly | | 5 | 1 | 0 |
| Video | `video` | first page | partly | | 1 | 2 | 0 |
| Format Fixer | `converter` | first page | partly | | 0 | 0 | 1 |
| Fit Under a Limit | `fitit` | first page | partly | | 1 | 1 | 1 |
| Identify | `identify` | first page | partly | | 1 | 0 | 0 |
| Long Screenshot | `stitch` | first page | partly | | 0 | 1 | 0 |
| QR & Wi‑Fi | `codes, share` | first page | partly | | 1 | 1 | 1 |
| Pro Camera | `procam` | first page | partly | 0 | 0 | 0 |
| Cleaner | `cleanup` | first page | partly | | 3 | 0 | 1 |
| Shrink Videos | `shrinkvideos` | first page | partly | | 0 | 0 | 1 |
| Shrink Photos | `shrinkphotos` | first page | partly | | 0 | 0 | 1 |
| Free up space | `reclaim` | first page | partly | | 0 | 0 | 1 |
| Scan | `docs` | yes | partly | | 3 | 1 | 2 |
| Data Grabber | `scancsv` | first page | partly | | 2 | 0 | 0 |
| Redact | `pdfredact` | first page | partly | | 0 | 0 | 0 |
| Annotate | `pdfannotate` | first page | partly | | 0 | 0 | 0 |
| Convert | `pdfconvert` | yes | partly | 3 | 1 | 0 |
| Organize Pages | `pdfpages` | yes | mostly | 3 | 1 | 0 |
| Sign | `pdfsign` | first page | partly | | 0 | 0 | 0 |
| Protect | `pdfprotect` | first page | partly | | 0 | 0 | 0 |
| Make Searchable | `pdfsearchable` | first page | partly | | 0 | 0 | 0 |
| Fill a Form | `pdfform` | first page | partly | | 0 | 0 | 0 |
| Receipts & Bills | `sorted` | first page | partly | | 3 | 0 | 0 |
| Search My Photos | `memory` | first page | partly | | 0 | 0 | 0 |
| Warranty & Receipts | `receipts` | first page | partly | | 2 | 0 | 0 |
| Text Studio | `textstudio` | first page | partly | | 0 | 0 | 0 |
| Think it through | `thinking` | first page | partly | | 0 | 0 | 1 |
| Medicine Reminders | `medreminder` | first page | partly | | 0 | 0 | 1 |
| Price Watch | `pricewatch` | first page | partly | | 0 | 0 | 1 |
| Photo to Checklist | `planner` | first page | partly | | 1 | 0 | 0 |
| Morning Summary | `brief` | first page | partly | | 0 | 0 | 0 |
| Mood Diary | `daydiary` | first page | partly | | 0 | 0 | 0 |
| Plan My Day | `untangle` | first page | partly | | 0 | 0 | 0 |
| Menu Assistant | `menu` | first page | partly | | 0 | 0 | 0 |
| Business Cards | `cards` | first page | partly | | 1 | 0 | 0 |
| Make a Zip | `zipmaker` | first page | partly | | 0 | 0 | 0 |
| Video Studio | `videofx` | first page | partly | | 0 | 0 | 0 |
| Social Video | `post` | first page | partly | | 0 | 0 | 1 |
| Funny Moments | `funny` | first page | partly | | 1 | 0 | 0 |
| Beat Reel | `beatreel` | yes | mostly | 2 | 1 | 1 |
| Movie Trailer | `trailer` | yes | mostly | 2 | 0 | 0 |
| Animate | `animate` | first page | partly | | 0 | 0 | 0 |

Total: 41 bugs (1 blocks the job, 4 wrong result, 31 annoying, 5 small), 12 gaps against the iPhone, 19 looks.

## Bugs, worst first

| # | How bad | Tool | Bug | Evidence | Where | Good fix |
|---|---|---|---|---|---|---|
| 1 | blocks the job | Convert | A PDF with a password shows "locked.pdf · 0 pages". "Turn into photos" then does nothing at all, and there is no way to pick another file except leaving. | SEEN | PdfConvertScreen.kt:167. Still in port. | Ask for the password, or say it's locked with a button to Protect, and always offer "Choose a different PDF". |
| 2 | wrong result | Privacy Scrubber | The switch "Strip location & metadata" does nothing. Off or on, the copy is the same. | CODE | ScrubberToolScreen.kt:99 and :236 are its only uses. Still in port. | Remove it and say the copy never carries location, as the iPhone does, or make it work. |
| 3 | wrong result | Cleaner | "Review" on Duplicate copies opens with every copy already picked, the one to keep too. "Move to Trash" then bins all copies of the photo. The iPhone says "keep one". | CODE | CleanupToolScreen.kt:295 (picks all items of any group), CleanupEngine.kt:61-63. Still in port. | Start with all but the best of each group picked, and never let the last one be picked without a warning. |
| 4 | wrong result | Cleaner | "Free 1 GB, the biggest first" takes from the same list, so it can bin every copy of a photo as well. | CODE | CleanupEngine.kt:49-50 | Leave one of each group out. |
| 5 | wrong result | Scan | Capture reads the wrong total off a clear receipt: 2.49 (the first item) where the receipt says TOTAL $28.36. "Save receipt + total" would file 2.49. | SEEN | ReceiptRules.kt:52-68: labels and amounts come back as two columns and are paired from the wrong end. The port branch changes this; it needs this receipt as a test. | Pair by where the words stand on the page, and check the items add up. |
| 6 | annoying | Every page (shared parts) | The "Have a look first" preview is see-through: the page behind shows through it, so names, buttons and text lie on top of each other. Every tool that ends in this preview has it (Scan, Merge, Convert "Share all", Converter "See them all"). | SEEN | tools/LookFirst.kt:66 paints with colorScheme.background, which is clear on the Aurora theme. Still in port. | Paint AuroraGround (or Look.Navy) behind the dialog. |
| 7 | annoying | Every page (shared parts) | At the largest text size button labels are cut: "Pic", "Cam", "Vide", "Take a", "From", "Photogra", "Read a", "Scan cards with the", "Choose a photo or"; Share & Connect's main button shows a paperclip and no word at all. | SEEN | ui/Theme.kt:390 and :408, a fixed height and no line limit. | heightIn(min) instead of height, centred text, and let a row of buttons wrap to one per line at large text. |
| 8 | annoying | Photo Studio | Photos can only be chosen one at a time, on every tab. | SEEN | MediaToolScreen.kt:210. Port: several, in line. | Several, with one shared result list. |
| 9 | annoying | Photo Studio | Leave the page after a photo is done and come back: the photo and the result are gone, with no word about it. | SEEN | MediaToolScreen.kt:101 (kept only while a job runs) | Keep the last result until a new photo is chosen. |
| 10 | annoying | Photo Studio | "Remove bg" and "Passport" need a part from Google Play that is fetched at first use. When it isn't there the page says "still downloading, give it a moment" even if nothing is downloading, and Passport quietly gives a plain crop. | CODE | MediaToolScreen.kt:313-341, 392-396 | Fetch it when the page opens, show how far it is, and carry on by itself when it lands. |
| 11 | annoying | Privacy Scrubber | The main button is cut at normal text size: "Pick phot". | SEEN | ScrubberToolScreen.kt:203, three buttons in one row with an icon | Two rows. |
| 12 | annoying | Privacy Scrubber | With several photos, "Save" saves only the one on screen, while "Share all" sends all. Nothing says so. | CODE | ScrubberToolScreen.kt:326-331 | "Save all" when there are several. |
| 13 | annoying | Video | One video at a time. | CODE | VideoHubScreen.kt:126. Port: several, in line. | As port. |
| 14 | annoying | Fit Under a Limit | One file at a time. | CODE | FitItScreen.kt:101-104 | Several, each fitted. |
| 15 | annoying | Identify | One photo at a time. | CODE | IdentifyToolScreen.kt:91 | Several, one answer each. |
| 16 | annoying | Cleaner | "Review" on Large videos also starts with every video picked. | CODE | CleanupToolScreen.kt:295 | Start with none. |
| 17 | annoying | Scan | The first tab, Capture, takes one photo at a time, so a stack of receipts can't go in. | SEEN | CaptureToolScreen.kt:183 | Several. |
| 18 | annoying | Scan | Scanned pages are kept only while the page is open: Back or a tab of another tool throws them away with no warning. | CODE | DocumentsToolScreen.kt:88-91. Port: the last scan is kept (ac39fed8). | As port. |
| 19 | annoying | Data Grabber | One photo at a time: four receipts can't become one sheet. | CODE | ScanCsvScreen.kt:128 | Several, one row each, as iPhone's ManyReceiptsView. |
| 20 | annoying | Convert | After turning 3 pages into photos the bright "Share" sends only page 1. The button for all 3 is the last one, under "Start again". | SEEN | PdfConvertScreen.kt:125 | Share and Save mean all pages. |
| 21 | annoying | Convert | Leave and come back: the photos are gone. | SEEN | PdfConvertScreen.kt (state not kept) | Keep the last result. |
| 22 | annoying | Organize Pages | A page moves one place per tap. In a 60-page file, page 60 to the front is 59 taps. | SEEN | PdfPagesScreen.kt | Hold and drag, plus "move to…". |
| 23 | annoying | Organize Pages | Only one PDF can be added at a time. | SEEN | PdfPagesScreen.kt:117 | OpenMultipleDocuments. |
| 24 | annoying | Organize Pages | A removed page can't be put back, and leaving loses the order. | SEEN | PdfPagesScreen.kt | "Undo all" as on the iPhone; keep the work. |
| 25 | annoying | Receipts & Bills | A photo that can't be opened does nothing: no message. | CODE | SortedScreen.kt:78 returns in silence. Still in port. | Say so. |
| 26 | annoying | Receipts & Bills | The photo is opened on the main thread, so the page stands still with a big one. | CODE | SortedScreen.kt:78 | Off the main thread. |
| 27 | annoying | Receipts & Bills | One photo at a time. | CODE | SortedScreen.kt:84. Port: several. | As port. |
| 28 | annoying | Warranty & Receipts | The date read off the receipt can't be changed, though the warranty and the return day are counted from it. A receipt with no date gets today. | CODE | ReceiptKeeperScreen.kt:285 | Tap the date to change it; say when it was guessed. |
| 29 | annoying | Warranty & Receipts | One receipt at a time. | CODE | ReceiptKeeperScreen.kt:133 | Several. |
| 30 | annoying | Photo to Checklist | One photo at a time. | CODE | PlannerScreen.kt:208 | Several. |
| 31 | annoying | Business Cards | "My cards have a back side" is cut by its switch, and the switch hangs over the edge of the card. | SEEN | BusinessCardsScreen.kt:211, Theme.kt:556. Still in port. | Give the words the space left over (weight) and let them wrap. |
| 32 | annoying | Funny Moments | The finished video can't be saved, only shared. | CODE | FunnyScreen.kt:103. Still in port. | Save next to Share. |
| 33 | annoying | Beat Reel | The finished reel can't be saved, only shared. | SEEN | BeatReelScreen.kt:71. Still in port. | Save next to Share. |
| 34 | annoying | Beat Reel | After "Make my reel" the progress and Stop are under the bottom edge of the screen; only a sliver of a line shows. | SEEN | BeatReelScreen.kt:95-103 | Scroll to it, or put it in place of the button. |
| 35 | annoying | Movie Trailer | The finished trailer can't be saved, only shared. | SEEN | TrailerScreen.kt:69. Still in port. | Save next to Share. |
| 36 | annoying | Movie Trailer | Progress and Stop are under the bottom edge after "Make my trailer". | SEEN | TrailerScreen.kt | As Beat Reel. |
| 37 | small | Photo Studio | The size box cuts its text: "2×2 in" loses "@300dpi", "4×6 in · 6" loses "copies". | SEEN | MediaToolScreen.kt:546 | Short text, or two lines. |
| 38 | small | Privacy Scrubber | A photo that can't be opened is dropped in silence when others open. | CODE | ScrubberToolScreen.kt:134 | Say how many couldn't be opened. |
| 39 | small | Privacy Scrubber | "Style" is shown for a video but the video is always covered with the same dark block. | CODE | ScrubberToolScreen.kt:236-243, ScrubberEngine.kt:347 takes no style | Hide it for video, or use it. |
| 40 | small | QR & Wi‑Fi | Share & Connect tells Android people to use AirDrop, which only Apple has. | SEEN | ShareToolScreen.kt:263, :274. Still in port. | "Quick Share, or a messaging app". |
| 41 | small | Data Grabber | "Save as Excel" and "Save CSV" don't save: they open the share sheet, with no look at the file first. | CODE | ScanCsvScreen.kt:180, :304-308 | Show it, then Save and Share. |

## Couldn't be tested here

- Pro Camera's lens, exposure, focus, long exposure: the emulator's camera is a drawing.
- Cutting people out (Remove bg, Passport, Product photo, Profile picture): the part comes from Google Play and the test phone has no Play account.

## Tool by tool

### Every page (shared parts) (`shared`)

The same fault shows in many tools; one fix each.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The "Have a look first" preview is see-through: the page behind shows through it, so names, buttons and text lie on top of each other. Every tool that ends in this preview has it (Scan, Merge, Convert "Share all", Converter "See them all"). | BUG | annoying | SEEN | tools/LookFirst.kt:66 paints with colorScheme.background, which is clear on the Aurora theme. Still in port. | Paint AuroraGround (or Look.Navy) behind the dialog. |
| At the largest text size button labels are cut: "Pic", "Cam", "Vide", "Take a", "From", "Photogra", "Read a", "Scan cards with the", "Choose a photo or"; Share & Connect's main button shows a paperclip and no word at all. | BUG | annoying | SEEN | ui/Theme.kt:390 and :408, a fixed height and no line limit. | heightIn(min) instead of height, centred text, and let a row of buttons wrap to one per line at large text. |
| A darker box with hard edges shows inside the header card and other glass cards on almost every page. | LOOKS | annoying | SEEN | ui/Glass.kt, the shadow under a see-through panel. Port says "no dark box in cards" (9e5cafc5). | Draw the glow outside the panel only. |
| Header pictures are in two styles: old neon line icons (Media Studio, Converter, Scrubber, Codes, Share & Connect, Clean Up, Docs & Capture, Data Grabber, Receipts) next to the new 3D ones. Free up space and Video Studio have none. | LOOKS | annoying | SEEN | ui/PowerTool.kt:88, no art_(route) picture for these. | Add the iPhone's art for each. |
| Page names don't match the tile that opens them or the iPhone: tile "Free up space" opens "Clean Up" while the page called "Free up space" is another tool; "Keep receipts" opens "Receipts"; "Track a bill" opens "Sorted"; "What is this?" opens "Identify". iPhone names: Photo Studio, Format Fixer, Privacy Scrubber, QR & Wi-Fi, Cleaner, Warranty & Receipts, Receipts & Bills, Search My Photos. | LOOKS | annoying | SEEN | ui/HomeShelves.kt:56-78, ui/HomeScreen.kt:126-400 | One name per tool, the iPhone's, on tile, page and search. |
| The header card and the line under it often say the same thing twice (Free up space, Shrink Photos, Animate, Redact, Funny Moments), and at large text the first button is pushed off the screen (Video, Animate, Social Video). | LOOKS | annoying | SEEN | ui/PowerTool.kt:109-119 | One line only, and the short header once text is large. |
| A cold start shows a plain black screen with nothing on it for about 3 seconds on the emulator. | LOOKS | small | SEEN | MainActivity / launch theme | Show the brand mark until the first page is drawn. How long it lasts on a phone isn't known. |

### Photo Studio (`media`)

Shrinking a 5.7 MB photo to under 1 MB gave a real 890 KB file at full size; Save and Share both handed it over.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Photos can only be chosen one at a time, on every tab. | BUG | annoying | SEEN | MediaToolScreen.kt:210. Port: several, in line. | Several, with one shared result list. |
| Leave the page after a photo is done and come back: the photo and the result are gone, with no word about it. | BUG | annoying | SEEN | MediaToolScreen.kt:101 (kept only while a job runs) | Keep the last result until a new photo is chosen. |
| "Remove bg" and "Passport" need a part from Google Play that is fetched at first use. When it isn't there the page says "still downloading, give it a moment" even if nothing is downloading, and Passport quietly gives a plain crop. | BUG | annoying | CODE | MediaToolScreen.kt:313-341, 392-396 | Fetch it when the page opens, show how far it is, and carry on by itself when it lands. |
| The size box cuts its text: "2×2 in" loses "@300dpi", "4×6 in · 6" loses "copies". | BUG | small | SEEN | MediaToolScreen.kt:546 | Short text, or two lines. |
| 9 tabs in tool words (Shrink, Remove bg, Strip location…). The iPhone asks "What's it for?" and "Where is it going?", then does the right steps. | GAP | annoying | SEEN | MediaToolScreen.kt:88 | Port the iPhone's first question. |
| No camera button. The iPhone has Take a photo. | GAP | small | CODE | MediaToolScreen.kt:533-540 | Add rememberCamera, as the other tools do. |

### Privacy Scrubber (`scrubber`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The switch "Strip location & metadata" does nothing. Off or on, the copy is the same. | BUG | wrong result | CODE | ScrubberToolScreen.kt:99 and :236 are its only uses. Still in port. | Remove it and say the copy never carries location, as the iPhone does, or make it work. |
| The main button is cut at normal text size: "Pick phot". | BUG | annoying | SEEN | ScrubberToolScreen.kt:203, three buttons in one row with an icon | Two rows. |
| With several photos, "Save" saves only the one on screen, while "Share all" sends all. Nothing says so. | BUG | annoying | CODE | ScrubberToolScreen.kt:326-331 | "Save all" when there are several. |
| A photo that can't be opened is dropped in silence when others open. | BUG | small | CODE | ScrubberToolScreen.kt:134 | Say how many couldn't be opened. |
| "Style" is shown for a video but the video is always covered with the same dark block. | BUG | small | CODE | ScrubberToolScreen.kt:236-243, ScrubberEngine.kt:347 takes no style | Hide it for video, or use it. |
| No Stop and no time left while a video is scrubbed. | GAP | annoying | CODE | ScrubberToolScreen.kt:355-362 | WorkProgress with Stop. |

### Video (`video`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| One video at a time. | BUG | annoying | CODE | VideoHubScreen.kt:126. Port: several, in line. | As port. |
| No Stop, and a bar that only slides: "Working… 12s", no time left. | GAP | annoying | CODE | VideoHubScreen.kt:271-275 | Media3 gives real progress; use it, with Stop. |
| Missing against the iPhone: speed up or slow down, slow the best moment, GIF from photos, GIF start point and speed, your own size limit, record a clip, "Use this as the source" for a second job. | GAP | annoying | CODE | VideoHubScreen.kt:62-75, iPhone VideoView | Port them. |

### Format Fixer (`converter`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The first thing on the page is "Free up space in bulk", which has nothing to do with changing a format, and it touches the button under it. | LOOKS | annoying | SEEN | ConverterToolScreen.kt:286. Still in port. | Take it out here. |

### Fit Under a Limit (`fitit`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| One file at a time. | BUG | annoying | CODE | FitItScreen.kt:101-104 | Several, each fitted. |
| No Stop, and for a photo no real progress. | GAP | annoying | CODE | FitItScreen.kt:172 | WorkProgress with Stop. |
| The first thing on the page is "Free up space in bulk", touching the row under it; the tool's own "From Photos" is a plain button and "Choose a PDF" the bright one. | LOOKS | annoying | SEEN | FitItScreen.kt:119-128. Still in port. | Take it out; lead with one "Choose a photo, video or PDF". |

### Identify (`identify`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| One photo at a time. | BUG | annoying | CODE | IdentifyToolScreen.kt:91 | Several, one answer each. |

### Long Screenshot (`stitch`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Both buttons are plain ones; nothing leads. The iPhone leads with the screenshots you just took. | GAP | small | SEEN | StitchToolScreen.kt:182-190 | Make the latest screenshots the bright button when there are any. |

### QR & Wi‑Fi (`codes, share`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Share & Connect tells Android people to use AirDrop, which only Apple has. | BUG | small | SEEN | ShareToolScreen.kt:263, :274. Still in port. | "Quick Share, or a messaging app". |
| Missing against the iPhone: many codes from a list of links with one printable page, a picture in the middle of the code, a caption under it. | GAP | annoying | CODE | iPhone QRWifiView | Port them. |
| Two tools make and scan QR codes (Codes, and Share & Connect with Make QR, Scan and Wi-Fi). The same job is offered twice. | LOOKS | annoying | SEEN | CodesToolScreen.kt, ShareToolScreen.kt:131 | One QR & Wi-Fi tool; Share & Connect keeps only sending a file. |

### Pro Camera (`procam`)

The emulator's camera draws a cartoon room; lens, exposure and focus need a phone.

### Cleaner (`cleanup`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| "Review" on Duplicate copies opens with every copy already picked, the one to keep too. "Move to Trash" then bins all copies of the photo. The iPhone says "keep one". | BUG | wrong result | CODE | CleanupToolScreen.kt:295 (picks all items of any group), CleanupEngine.kt:61-63. Still in port. | Start with all but the best of each group picked, and never let the last one be picked without a warning. |
| "Free 1 GB, the biggest first" takes from the same list, so it can bin every copy of a photo as well. | BUG | wrong result | CODE | CleanupEngine.kt:49-50 | Leave one of each group out. |
| "Review" on Large videos also starts with every video picked. | BUG | annoying | CODE | CleanupToolScreen.kt:295 | Start with none. |
| "Free up space in bulk" is the first button on this page too, above its own Scan. | LOOKS | small | SEEN | CleanupToolScreen.kt:286 | Below the scan. |

### Shrink Videos (`shrinkvideos`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The two buttons and the card below touch each other with no gap. | LOOKS | small | SEEN | ReclaimScreen.kt:200-203 | 8 dp between. |

### Shrink Photos (`shrinkphotos`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Text, button and second button touch with no gap. | LOOKS | small | SEEN | ReclaimScreen.kt:193-203 | 8 dp between. |

### Free up space (`reclaim`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| No header picture; the text touches the button; the header says the same as the text. | LOOKS | small | SEEN | ReclaimScreen.kt:193 | As above. |

### Scan (`docs`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Capture reads the wrong total off a clear receipt: 2.49 (the first item) where the receipt says TOTAL $28.36. "Save receipt + total" would file 2.49. | BUG | wrong result | SEEN | ReceiptRules.kt:52-68: labels and amounts come back as two columns and are paired from the wrong end. The port branch changes this; it needs this receipt as a test. | Pair by where the words stand on the page, and check the items add up. |
| The first tab, Capture, takes one photo at a time, so a stack of receipts can't go in. | BUG | annoying | SEEN | CaptureToolScreen.kt:183 | Several. |
| Scanned pages are kept only while the page is open: Back or a tab of another tool throws them away with no warning. | BUG | annoying | CODE | DocumentsToolScreen.kt:88-91. Port: the last scan is kept (ac39fed8). | As port. |
| Missing against the iPhone: corner handles to fix the page edges by hand, pages as JPGs, look for every page at once, a PDF opened as pages, put a removed page back. | GAP | annoying | CODE | DocumentsToolScreen.kt, iPhone ScanView and PageEdges | Port them. |
| "Detected: Receipt" is dark green on dark blue and can hardly be read. | LOOKS | annoying | SEEN | CaptureToolScreen.kt | Lime or white. |
| Scanned pages lie in a strip that scrolls sideways. | LOOKS | small | CODE | DocumentsToolScreen.kt:240. Still in port. | Wrap. |

### Data Grabber (`scancsv`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| One photo at a time: four receipts can't become one sheet. | BUG | annoying | CODE | ScanCsvScreen.kt:128 | Several, one row each, as iPhone's ManyReceiptsView. |
| "Save as Excel" and "Save CSV" don't save: they open the share sheet, with no look at the file first. | BUG | small | CODE | ScanCsvScreen.kt:180, :304-308 | Show it, then Save and Share. |

### Redact (`pdfredact`)

### Annotate (`pdfannotate`)

### Convert (`pdfconvert`)

A 3-page PDF became 3 sharp photos; a table became a right .xlsx (numbers as numbers).

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A PDF with a password shows "locked.pdf · 0 pages". "Turn into photos" then does nothing at all, and there is no way to pick another file except leaving. | BUG | blocks the job | SEEN | PdfConvertScreen.kt:167. Still in port. | Ask for the password, or say it's locked with a button to Protect, and always offer "Choose a different PDF". |
| After turning 3 pages into photos the bright "Share" sends only page 1. The button for all 3 is the last one, under "Start again". | BUG | annoying | SEEN | PdfConvertScreen.kt:125 | Share and Save mean all pages. |
| Leave and come back: the photos are gone. | BUG | annoying | SEEN | PdfConvertScreen.kt (state not kept) | Keep the last result. |
| Only page 1 of the photos is shown; the iPhone shows them all. | GAP | small | SEEN | PdfConvertScreen.kt | A grid of pages. |

### Organize Pages (`pdfpages`)

Contract plus scan, reversed: 6 pages in the right order in the file.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A page moves one place per tap. In a 60-page file, page 60 to the front is 59 taps. | BUG | annoying | SEEN | PdfPagesScreen.kt | Hold and drag, plus "move to…". |
| Only one PDF can be added at a time. | BUG | annoying | SEEN | PdfPagesScreen.kt:117 | OpenMultipleDocuments. |
| A removed page can't be put back, and leaving loses the order. | BUG | annoying | SEEN | PdfPagesScreen.kt | "Undo all" as on the iPhone; keep the work. |
| No "Fix upside-down pages". | GAP | small | CODE | iPhone PDFPagesView | Port it. |

### Sign (`pdfsign`)

### Protect (`pdfprotect`)

### Make Searchable (`pdfsearchable`)

### Fill a Form (`pdfform`)

### Receipts & Bills (`sorted`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A photo that can't be opened does nothing: no message. | BUG | annoying | CODE | SortedScreen.kt:78 returns in silence. Still in port. | Say so. |
| The photo is opened on the main thread, so the page stands still with a big one. | BUG | annoying | CODE | SortedScreen.kt:78 | Off the main thread. |
| One photo at a time. | BUG | annoying | CODE | SortedScreen.kt:84. Port: several. | As port. |

### Search My Photos (`memory`)

### Warranty & Receipts (`receipts`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The date read off the receipt can't be changed, though the warranty and the return day are counted from it. A receipt with no date gets today. | BUG | annoying | CODE | ReceiptKeeperScreen.kt:285 | Tap the date to change it; say when it was guessed. |
| One receipt at a time. | BUG | annoying | CODE | ReceiptKeeperScreen.kt:133 | Several. |

### Text Studio (`textstudio`)

### Think it through (`thinking`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The header still describes an older tool ("deduped tasks, each already wired to your phone's apps"). | LOOKS | small | SEEN | ui/HomeScreen.kt:164 | The iPhone's words. |

### Medicine Reminders (`medreminder`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| At the largest text the two lines of the name run into each other and the bar shows only "Medicine". | LOOKS | small | SEEN | ui/PowerTool.kt:101, :114 | A line height that follows the size. |

### Price Watch (`pricewatch`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| "Watch a page" touches the example card above it. | LOOKS | small | SEEN | PriceWatchScreen.kt | 8 dp. |

### Photo to Checklist (`planner`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| One photo at a time. | BUG | annoying | CODE | PlannerScreen.kt:208 | Several. |

### Morning Summary (`brief`)

### Mood Diary (`daydiary`)

### Plan My Day (`untangle`)

### Menu Assistant (`menu`)

### Business Cards (`cards`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| "My cards have a back side" is cut by its switch, and the switch hangs over the edge of the card. | BUG | annoying | SEEN | BusinessCardsScreen.kt:211, Theme.kt:556. Still in port. | Give the words the space left over (weight) and let them wrap. |

### Make a Zip (`zipmaker`)

### Video Studio (`videofx`)

### Social Video (`post`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| 14 app tiles come first; "Choose a video" is under the fold, so the first screen has no way to start. The apps are shown as single letters (T, I, F). | LOOKS | annoying | SEEN | PostItScreen.kt:160-193 | Video first, apps after; real app marks where allowed. |

### Funny Moments (`funny`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The finished video can't be saved, only shared. | BUG | annoying | CODE | FunnyScreen.kt:103. Still in port. | Save next to Share. |

### Beat Reel (`beatreel`)

5 clips and photos became a 19-second tall reel with music in 2 min 16 s on the emulator; the file plays.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The finished reel can't be saved, only shared. | BUG | annoying | SEEN | BeatReelScreen.kt:71. Still in port. | Save next to Share. |
| After "Make my reel" the progress and Stop are under the bottom edge of the screen; only a sliver of a line shows. | BUG | annoying | SEEN | BeatReelScreen.kt:95-103 | Scroll to it, or put it in place of the button. |
| "Share" where the iPhone has "Post it", which goes on to the right app. | GAP | small | SEEN | BeatReelScreen.kt:71 | Offer Social Video. |
| The finished tall video sits against the left edge with an empty strip beside it. | LOOKS | small | SEEN | StudioParts.kt ResultPlayer | Centre it. |

### Movie Trailer (`trailer`)

4 clips became a trailer in 6 min 13 s on the emulator.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The finished trailer can't be saved, only shared. | BUG | annoying | SEEN | TrailerScreen.kt:69. Still in port. | Save next to Share. |
| Progress and Stop are under the bottom edge after "Make my trailer". | BUG | annoying | SEEN | TrailerScreen.kt | As Beat Reel. |

### Animate (`animate`)

