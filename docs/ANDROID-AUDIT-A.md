# Android audit A

Tester A, 23 Dec 2026. App code of Android 1.0.24 (6541e16d), Pro opened the way the other device tests open it, health tools on. Emulator 1080x2400, three-button navigation, Android 14 and 11.

SEEN = watched on the emulator, with a screenshot or the file it made opened and read. CODE = read in the code, not watched. UNSURE = suspected. "Still in port" / "fixed in port" says what branch tenzy-android-port-24dec had at 3b470bd0; it was read, not run.

Papers, clips and photos are made up (android/qa/audit/make_fixtures.py). The scripts are in android/qa/audit/scripts. Pictures and files of each run are on the ci-logs branch under audit-a-(script).

## Summary

| Tool | Android page | Tested on device | Works | Bugs | Gaps | Looks |
|---|---|---|---|---|---|---|
| Every page (shared parts) | `shared` | yes | partly | 7 | 0 | 7 |
| Photo Studio | `media` | yes | partly | 9 | 2 | 0 |
| Privacy Scrubber | `scrubber` | yes | partly | 9 | 1 | 0 |
| Video | `video` | yes | mostly | 3 | 2 | 0 |
| Format Fixer | `converter` | partly | partly | 0 | 0 | 1 |
| Fit Under a Limit | `fitit` | partly | partly | 2 | 1 | 2 |
| Identify | `identify` | yes | mostly | 2 | 1 | 0 |
| Long Screenshot | `stitch` | yes | no | 2 | 2 | 1 |
| QR & Wi‑Fi | `codes, share` | yes | mostly | 3 | 0 | 2 |
| Pro Camera | `procam` | yes | partly | 0 | 1 | 0 |
| Cleaner | `cleanup` | yes | partly | 6 | 0 | 1 |
| Shrink Videos | `shrinkvideos` | partly | partly | 0 | 0 | 1 |
| Shrink Photos | `shrinkphotos` | partly | partly | 0 | 0 | 2 |
| Free up space | `reclaim` | partly | partly | 0 | 0 | 1 |
| Scan | `docs` | yes | partly | 5 | 1 | 3 |
| Data Grabber | `scancsv` | yes | partly | 3 | 0 | 0 |
| Redact | `pdfredact` | partly | partly | 4 | 0 | 0 |
| Annotate | `pdfannotate` | partly | partly | 3 | 0 | 0 |
| Convert | `pdfconvert` | yes | partly | 4 | 1 | 0 |
| Organize Pages | `pdfpages` | yes | mostly | 3 | 1 | 0 |
| Sign | `pdfsign` | partly | partly | 1 | 0 | 1 |
| Protect | `pdfprotect` | yes | mostly | 1 | 0 | 1 |
| Make Searchable | `pdfsearchable` | yes | yes | 0 | 0 | 0 |
| Fill a Form | `pdfform` | yes | partly | 1 | 1 | 1 |
| Receipts & Bills | `sorted` | yes | partly | 4 | 0 | 1 |
| Search My Photos | `memory` | first page | partly | | 0 | 0 | 0 |
| Warranty & Receipts | `receipts` | yes | partly | 6 | 0 | 0 |
| Text Studio | `textstudio` | yes | partly | 3 | 0 | 0 |
| Think it through | `thinking` | yes | partly | 2 | 0 | 2 |
| Medicine Reminders | `medreminder` | yes | mostly | 2 | 0 | 1 |
| Price Watch | `pricewatch` | yes | partly | 1 | 0 | 1 |
| Photo to Checklist | `planner` | yes | partly | 3 | 1 | 0 |
| Morning Summary | `brief` | first page | partly | 0 | 1 | 0 |
| Mood Diary | `daydiary` | yes | mostly | 1 | 0 | 0 |
| Plan My Day | `untangle` | yes | mostly | 1 | 0 | 0 |
| Menu Assistant | `menu` | yes | no | 1 | 0 | 0 |
| Business Cards | `cards` | yes | partly | 3 | 0 | 0 |
| Make a Zip | `zipmaker` | yes | yes | 1 | 0 | 1 |
| Video Studio | `videofx` | partly | partly | 1 | 0 | 1 |
| Social Video | `post` | yes | no | 2 | 0 | 1 |
| Funny Moments | `funny` | yes | mostly | 1 | 0 | 1 |
| Beat Reel | `beatreel` | yes | mostly | 2 | 1 | 1 |
| Movie Trailer | `trailer` | yes | mostly | 2 | 0 | 0 |
| Animate | `animate` | yes | mostly | 1 | 0 | 1 |

Total: 105 bugs (8 blocks the job, 21 wrong result, 61 annoying, 15 small), 17 gaps against the iPhone, 35 looks.

## Bugs, worst first

| # | How bad | Tool | Bug | Evidence | Where | Good fix |
|---|---|---|---|---|---|---|
| 1 | blocks the job | Every page (shared parts) | Sharing or opening ONE file into Tenzy doesn't offer the tool for it. A PDF gets five ready-made jobs (shrink, join, sum up, translate, listen) and no Sign, Fill, Redact, Annotate, Organize, Convert, Protect or Searchable. A photo gets about 33 ready-made rows and no Photo Studio, Scrubber, Fit, Stitch, Cards, Menu, Planner, Bills or Warranty. A video gets no Video, Video Studio, Social Video, Funny or Reel. | SEEN | tools/builder/BuilderScreen.kt:84-111. The iPhone's list per kind is Engines/ToolHandoff.swift:52. | Put the real tools first, in the iPhone's order, then the ready-made ones. |
| 2 | blocks the job | Cleaner | Duplicate copies: Review opens with EVERY copy ticked, the one to keep too. One tap on "Move 5 to Trash" and Android's Allow took all three copies of one photo and both of another. None was left in the gallery. They can be brought back from the bin for 30 days. | SEEN | tools/power/CleanupToolScreen.kt:295. Still in port at 0da9e63f. | Open with "Keep best" already applied, and never let the last copy be ticked without asking. |
| 3 | blocks the job | Redact | A finger on the page draws instead of scrolling, and the page fills most of the screen, so the "Redact & preview" button below it is hard to reach. My swipes up the middle never got there. Only a swipe in the narrow edge beside the page can scroll. | SEEN | tools/pdf/PdfRedactScreen.kt:108-110. The same in Annotate (PdfAnnotateScreen.kt:135) and in Sign. | Keep the main button fixed at the bottom of the screen. |
| 4 | blocks the job | Annotate | Swiping up the page to reach "Apply & preview" draws a line down the page each time (19 marks in my run). The button wasn't reached. | SEEN | tools/pdf/PdfAnnotateScreen.kt:135-138 | Button fixed at the bottom; two fingers scroll. |
| 5 | blocks the job | Convert | A PDF with a password shows "locked.pdf · 0 pages". "Turn into photos" then does nothing at all, and there is no way to pick another file except leaving. | SEEN | PdfConvertScreen.kt:167. Still in port. | Ask for the password, or say it's locked with a button to Protect, and always offer "Choose a different PDF". |
| 6 | blocks the job | Think it through | "Plan a 3 day trip to Boston with two kids", "plan a birthday party" and "my landlord won't fix the heating, what do I do" all answer "This one needs an AI model" and nothing more. | SEEN | tools/thinking/ThinkBrain.kt:403. The iPhone always gives an answer. | Give a starter plan for trips, parties and disputes, never an empty page. |
| 7 | blocks the job | Menu Assistant | A clear one-page menu was never read: after a minute "Reading this menu is taking too long", four times out of four, and nothing of what it had read was shown. | SEEN | tools/menu/MenuScreen.kt:98, the time limit; MenuOcr.kt reads the photo many times | Read once and show it, then improve; at the limit show what there is. |
| 8 | blocks the job | Social Video | A normal wide 10-second video: "That couldn't be made from this video, try another", within seconds, and again on Try again. The cause is being looked at in the next run. | SEEN | tools/builder/VideoSteps.kt:131-142, called from tools/postit/PostIt.kt:168. The same clip was made tall in Video, which crops instead. | If the blurred edges fail, crop or add plain bars, and never end here. |
| 9 | wrong result | Every page (shared parts) | On that page the lines under the names are wrong: "Photos into one collage: Strip location", "Turn photos into a GIF: Strip location", "Join PDFs into one: Keep some pages", "Both sides of an ID: Add a watermark". | SEEN | tools/builder/BuilderScreen.kt, the ready-made list | Say what the job does. |
| 10 | wrong result | Photo Studio | Redact's "Find numbers & emails" misses a card number written in groups of four (4111 1111 1111 1111) and leaves the area code of a phone number showing. It says "2 boxes" as if done. | SEEN | tools/power/MediaToolScreen.kt:128 and :382: each word is tested alone and needs five characters. Still in port. | Test the whole line, then box the words the match covers. |
| 11 | wrong result | Photo Studio | After Passport, the bottom "Save / Share" card stays while you use Product photo, Profile picture or Fix a photo. It still holds the passport sheet, so Save there gives the wrong picture. Two Save buttons are on the page, for two different pictures. | SEEN | tools/power/MediaToolScreen.kt:184 clearResult isn't called when the tab changes | Clear it on a tab change and keep one Save and Share. |
| 12 | wrong result | Privacy Scrubber | "Pixelate", the style it starts with, doesn't hide a face: the person is easy to recognise, and digits can nearly be read. The blocks are 12 dots wide whatever the photo's size, so a normal phone photo is hidden even less. | SEEN | tools/power/ScrubberEngine.kt:189-190. The iPhone uses 12 blocks across the whole face and starts with solid black (Engines Scrubber, ScrubView.swift:30). Still in port. | 12 blocks across, never dots; start with black bars. |
| 13 | wrong result | Privacy Scrubber | The switch "Strip location & metadata" does nothing. Off or on, the copy is the same. | CODE | ScrubberToolScreen.kt:99 and :236 are its only uses. Still in port. | Remove it and say the copy never carries location, as the iPhone does, or make it work. |
| 14 | wrong result | Fit Under a Limit | After a photo, choose a PDF: contract.pdf (4 KB) says "Now 6.0 MB", the photo's size. | SEEN | tools/fitit/FitItScreen.kt:104-109 | Read the PDF's own size and wait for it. |
| 15 | wrong result | Long Screenshot | Three chat screenshots picked in the right order came out as 2, 3, 1: the start of the chat is at the bottom. The page asks you to put them in order, then ignores it. It says "Joined in 2 places" although one join has nothing in common. | SEEN | tools/power/StitchEngine.kt:132 always reorders with inferOrder. Still in port. My screenshots have evenly spaced bubbles, which is harder than some chats. | Keep the person's order unless it clearly fails, and say which pair shares nothing, as the iPhone does. |
| 16 | wrong result | Cleaner | "Free 1 GB, the biggest first" takes from the same list, so it can bin every copy of a photo as well. | CODE | CleanupEngine.kt:49-50 | Leave one of each group out. |
| 17 | wrong result | Scan | An electricity bill is called a Receipt, dated 15 Nov 2026 (the start of the period), and offered a warranty reminder instead of its due date. | SEEN | tools/power/CaptureToolScreen.kt, ReceiptRules.kt | Bills first: "amount due" and "due date" on the page make it a bill. |
| 18 | wrong result | Scan | Capture reads the wrong total off a clear receipt: 2.49 (the first item) where the receipt says TOTAL $28.36. "Save receipt + total" would file 2.49. | SEEN | ReceiptRules.kt:52-68: labels and amounts come back as two columns and are paired from the wrong end. The port branch changes this; it needs this receipt as a test. | Pair by where the words stand on the page, and check the items add up. |
| 19 | wrong result | Data Grabber | A business card gives the company "Brightwave Solar" as the person's name and loses "Maria Lopez". It goes into Contacts that way. | SEEN | tools/scancsv, shared with tools/cards (CardReader) | The line above the job title, or the one that matches the email, is the name. |
| 20 | wrong result | Convert | "Turn into text" ignores the pages you chose, and when a PDF mixes typed and scanned pages only the typed words come out. | CODE | tools/pdf/PdfConvertScreen.kt:198 and :66-67 | Use the chosen pages, and read the scanned ones too. |
| 21 | wrong result | Fill a Form | After "Fill & preview" the picture shows an EMPTY form: no text, no tick, no choice. The file itself is filled. Anyone would think it failed. | SEEN | tools/pdf/PdfCore.kt:71-77 draws the page with PdfRenderer, which leaves form answers out. | Draw it with pdfbox, or from a flattened copy. |
| 22 | wrong result | Receipts & Bills | An appointment letter for Jan 12 2027, 2:30 PM is given the date the letter was written (Dec 10 2026), then says "That moment has passed". | SEEN | tools/sorted/SortedEngine.kt:13 takes the first date | Prefer a date with a time or near "appointment", "due", "on". |
| 23 | wrong result | Warranty & Receipts | A $784.28 receipt was read as 2210.24, and the claim pack prints that. | SEEN | tools/receipts, ReceiptRules.kt | Pair words and amounts by row (port does this; test with warranty.jpg). |
| 24 | wrong result | Warranty & Receipts | "2 YEAR MANUFACTURER WARRANTY" is on the receipt, but "No warranty" is picked. | SEEN | tools/receipts/ReceiptKeeperScreen.kt | Read "N year" near "warranty" and "return within N days". |
| 25 | wrong result | Text Studio | "Make it shorter" dropped the request itself: "Can you send me the budget file by Friday?" went and only the background stayed. | SEEN | tools/textstudio/TextStudioScreen.kt:122, TextRules.kt | Never drop a question or a date. |
| 26 | wrong result | Price Watch | With no price found on the page it still starts to watch, and the test notice says "example.com is 0". | SEEN | tools/pricewatch | Say no price was found and ask for the number. |
| 27 | wrong result | Photo to Checklist | "Return library books by Dec 30" gets no date, and "Pick up Leo at 4pm" no time, so Today and This week stay empty after 10 things were added. Only weekday names, today and tomorrow are understood. | SEEN | tools/planner/BoardReader.kt:143-155 | Read month and day, 12/30 and times. |
| 28 | wrong result | Business Cards | The first card is saved as "Brightwave Solar", with no company and no "Maria Lopez". | SEEN | tools/cards, CardReader | As Data Grabber. |
| 29 | wrong result | Business Cards | Three cards in one photo become one person: Brightwave Solar, Head of Sales, at Studio Nair. | SEEN | tools/cards | Split the photo by card, or say "one card per photo". |
| 30 | annoying | Every page (shared parts) | That page doesn't show what was shared (no picture, no name), shows the same list whatever the photo is (receipt first for a photo of a person), and gives a damaged photo or a locked PDF the full list with no warning. | SEEN | tools/builder/BuilderScreen.kt:84-111 | Thumbnail and name at the top, order by what it is, and a plain word when it can't be read. |
| 31 | annoying | Every page (shared parts) | Mood Diary's PIN, review and page dialogs are see-through in the same way as the preview, so the PIN page can't be read. | SEEN | ui/Theme.kt:362 makes the background clear on Aurora; used in DayDiaryScreen.kt:282-287 and 433-434, MonthlyReviewScreen.kt:239, VaultScreen.kt:383, FaceToFace.kt:47, ContactsTransferDialog.kt:95. Port says fixed (32691577), not run by me. | One shared dialog ground. |
| 32 | annoying | Every page (shared parts) | The words beside a switch run under the switch: "A note at 8:00 with what's due that day", "My cards have a back side". | SEEN | ui/Theme.kt:556 | Give the words the space left over and let them wrap. |
| 33 | annoying | Every page (shared parts) | The "Have a look first" preview is see-through: the page behind shows through it, so names, buttons and text lie on top of each other. Every tool that ends in this preview has it (Scan, Merge, Convert "Share all", Converter "See them all"). | SEEN | tools/LookFirst.kt:66 paints with colorScheme.background, which is clear on the Aurora theme. Still in port. | Paint AuroraGround (or Look.Navy) behind the dialog. |
| 34 | annoying | Every page (shared parts) | At the largest text size button labels are cut: "Pic", "Cam", "Vide", "Take a", "From", "Photogra", "Read a", "Scan cards with the", "Choose a photo or"; Share & Connect's main button shows a paperclip and no word at all. | SEEN | ui/Theme.kt:390 and :408, a fixed height and no line limit. | heightIn(min) instead of height, centred text, and let a row of buttons wrap to one per line at large text. |
| 35 | annoying | Photo Studio | Result size and "Done" from the job before stay when the tab changes (Redact opens with "381 KB result" from Strip location; Product photo fails and still says "Done"). | SEEN | tools/power/MediaToolScreen.kt:184 | As above. |
| 36 | annoying | Photo Studio | Photos can only be chosen one at a time, on every tab. | SEEN | MediaToolScreen.kt:210. Port: several, in line. | Several, with one shared result list. |
| 37 | annoying | Photo Studio | Leave the page after a photo is done and come back: the photo and the result are gone, with no word about it. | SEEN | MediaToolScreen.kt:101 (kept only while a job runs) | Keep the last result until a new photo is chosen. |
| 38 | annoying | Photo Studio | "Remove bg" and "Passport" need a part from Google Play that is fetched at first use. When it isn't there the page says "still downloading, give it a moment" even if nothing is downloading, and Passport quietly gives a plain crop. | CODE | MediaToolScreen.kt:313-341, 392-396 | Fetch it when the page opens, show how far it is, and carry on by itself when it lands. |
| 39 | annoying | Privacy Scrubber | Scrolling with a finger on the photo paints a stripe down it instead ("Hiding 62 areas", then 121, 180, 239). The photo fills the width, so this happens to everyone. | SEEN | tools/power/ScrubberToolScreen.kt:282 | A "Brush" switch, or two fingers to scroll and a plain word. |
| 40 | annoying | Privacy Scrubber | After choosing photos the page stays at the top; the photo is below the fold and nothing says it's ready. | SEEN | tools/power/ScrubberToolScreen.kt:203-260 | Photo first, switches after. |
| 41 | annoying | Privacy Scrubber | The main button is cut at normal text size: "Pick phot". | SEEN | ScrubberToolScreen.kt:203, three buttons in one row with an icon | Two rows. |
| 42 | annoying | Privacy Scrubber | With several photos, "Save" saves only the one on screen, while "Share all" sends all. Nothing says so. | CODE | ScrubberToolScreen.kt:326-331 | "Save all" when there are several. |
| 43 | annoying | Video | Leave after a result and come back: video and result are gone. | SEEN | tools/power/VideoHubScreen.kt | Keep the last result. |
| 44 | annoying | Video | One video at a time. | CODE | VideoHubScreen.kt:126. Port: several, in line. | As port. |
| 45 | annoying | Fit Under a Limit | One file at a time. | CODE | FitItScreen.kt:101-104 | Several, each fitted. |
| 46 | annoying | Identify | One photo at a time. | CODE | IdentifyToolScreen.kt:91 | Several, one answer each. |
| 47 | annoying | Long Screenshot | "Save & share" only opens the share sheet. Nothing says whether it was saved. | SEEN | tools/power/StitchToolScreen.kt | Save and Share as two buttons. |
| 48 | annoying | QR & Wi‑Fi | "Send another way (AirDrop, Nearby Share...)" is cut off in its button. | SEEN | tools/power/ShareToolScreen.kt:263 | Two or three words. |
| 49 | annoying | QR & Wi‑Fi | Only one file can be sent at a time, and one picture scanned at a time. | SEEN | tools/power/ShareToolScreen.kt, CodesToolScreen.kt | Several. |
| 50 | annoying | Cleaner | Quick Sort's title sits under the clock and its Close under the phone's own buttons, and Back from it leaves the whole tool. | SEEN | QuickSortScreen.kt:177, no bar padding and no BackHandler | Page insets and a BackHandler. |
| 51 | annoying | Cleaner | It says "694.7 MB of photos and videos scanned" with 18 MB of photos on the phone. That's the storage in use, not photos. | SEEN | tools/power/CleanupEngine.kt:77 | Add up what was scanned. |
| 52 | annoying | Cleaner | "Review" on Large videos also starts with every video picked. | CODE | CleanupToolScreen.kt:295 | Start with none. |
| 53 | annoying | Scan | "Save receipt + total" gives a grocery receipt a one-year warranty ("356d"). | SEEN | tools/power/CaptureToolScreen.kt | No warranty unless the paper says so or the person picks one. |
| 54 | annoying | Scan | The first tab, Capture, takes one photo at a time, so a stack of receipts can't go in. | SEEN | CaptureToolScreen.kt:183 | Several. |
| 55 | annoying | Scan | Scanned pages are kept only while the page is open: Back or a tab of another tool throws them away with no warning. | CODE | DocumentsToolScreen.kt:88-91. Port: the last scan is kept (ac39fed8). | As port. |
| 56 | annoying | Data Grabber | One photo at a time: four receipts can't become one sheet. | CODE | ScanCsvScreen.kt:128 | Several, one row each, as iPhone's ManyReceiptsView. |
| 57 | annoying | Redact | "Find personal details" blacks out whole lines: the rent clause and the deposit went, but the tenant's name, Sam Taylor, stayed. | SEEN | tools/pdf/PdfMarks.kt, the finder | Box the number or address only, and offer names. |
| 58 | annoying | Redact | A PDF with a password: "It may be damaged or locked with a password", and nowhere to type it. | SEEN | tools/pdf/PdfCore.kt | Ask for the password. |
| 59 | annoying | Redact | Back loses every box with no warning. | CODE | tools/pdf/PdfRedactScreen.kt, all kept with remember | Keep the work, or ask. |
| 60 | annoying | Annotate | "Start again" on the finished page only goes back to editing, the same as the button under it (Redact, Sign and Form too). | CODE | tools/pdf/PdfCore.kt | Start again = choose a PDF. |
| 61 | annoying | Convert | After turning 3 pages into photos the bright "Share" sends only page 1. The button for all 3 is the last one, under "Start again". | SEEN | PdfConvertScreen.kt:125 | Share and Save mean all pages. |
| 62 | annoying | Convert | Leave and come back: the photos are gone. | SEEN | PdfConvertScreen.kt (state not kept) | Keep the last result. |
| 63 | annoying | Organize Pages | Leaving loses the new order. | CODE | tools/pdf/PdfPagesScreen.kt, kept with remember | Keep the work. |
| 64 | annoying | Organize Pages | A page moves one place per tap. In a 60-page file, page 60 to the front is 59 taps. | SEEN | PdfPagesScreen.kt | Hold and drag, plus "move to…". |
| 65 | annoying | Organize Pages | Only one PDF can be added at a time. | SEEN | PdfPagesScreen.kt:117 | OpenMultipleDocuments. |
| 66 | annoying | Sign | The signature box opens half under the bottom edge, and a finger in it or on the page draws or does nothing, so "Use this signature" is out of reach until you find the edge to scroll by. | SEEN | tools/pdf/PdfSignScreen.kt, PdfUi.kt:163-185 | Open the pad as its own page with its buttons in view. |
| 67 | annoying | Protect | It opens with a CONFIDENTIAL watermark and a password both switched on. With no password typed the Protect button is grey and nothing says why. | SEEN | tools/pdf/PdfProtectScreen.kt | "Type a password, or switch it off". |
| 68 | annoying | Receipts & Bills | A photo that can't be opened does nothing: no message. | CODE | SortedScreen.kt:78 returns in silence. Still in port. | Say so. |
| 69 | annoying | Receipts & Bills | The photo is opened on the main thread, so the page stands still with a big one. | CODE | SortedScreen.kt:78 | Off the main thread. |
| 70 | annoying | Receipts & Bills | One photo at a time. | CODE | SortedScreen.kt:84. Port: several. | As port. |
| 71 | annoying | Warranty & Receipts | Back from a receipt leaves the whole tool, and an unsaved one is lost. | SEEN | tools/receipts/ReceiptKeeperScreen.kt has no BackHandler. Still in port. | BackHandler, and ask before dropping one. |
| 72 | annoying | Warranty & Receipts | The items list holds the shop, its address, the serial number and "RETURN WITHIN 30 DAYS". | SEEN | ReceiptRules.kt | Only lines with a price. |
| 73 | annoying | Warranty & Receipts | The date read off the receipt can't be changed, though the warranty and the return day are counted from it. A receipt with no date gets today. | CODE | ReceiptKeeperScreen.kt:285 | Tap the date to change it; say when it was guessed. |
| 74 | annoying | Warranty & Receipts | One receipt at a time. | CODE | ReceiptKeeperScreen.kt:133 | Several. |
| 75 | annoying | Text Studio | "Rewrite, more formal" gave back the very same words and said "Rewritten". | SEEN | tools/textstudio/TextRules.kt:92-96 only swaps slang and short forms | Say nothing needed changing, or change "Can you" to "Could you please". |
| 76 | annoying | Text Studio | Text and result are gone when you leave and come back. | SEEN | tools/textstudio/TextStudioScreen.kt:107 | Keep the draft. |
| 77 | annoying | Think it through | Denver or Chicago: no for or against and no pick, only empty boxes, and "My lease ends in March" became part of the second option's name. | SEEN | tools/thinking/ThinkBrain.kt | End the option at the full stop and fill in what the text says. |
| 78 | annoying | Medicine Reminders | A medicine added at 11:51 for 8:00 is at once "Missed?" in red and counts as 0 of 1. | SEEN | tools/health | Start counting from the next time. |
| 79 | annoying | Photo to Checklist | An empty box on the board is read as a letter: "J Buy paint", "J Pick up Leo". The heading "Saturday" became a task. | SEEN | tools/planner/BoardReader.kt:88 knows only o, O, 0 and D | When several lines start with the same lone letter, drop it. |
| 80 | annoying | Photo to Checklist | One photo at a time. | CODE | PlannerScreen.kt:208 | Several. |
| 81 | annoying | Mood Diary | The PIN page is see-through and calls itself "My Day". | SEEN | DayDiaryScreen.kt:282-287 | Solid ground, right name. |
| 82 | annoying | Plan My Day | The plan is gone once the app is closed. | SEEN | tools/untangle/UntangleScreen.kt:97, kept in memory only | Save today's plan. |
| 83 | annoying | Business Cards | "My cards have a back side" is cut by its switch, and the switch hangs over the edge of the card. | SEEN | BusinessCardsScreen.kt:211, Theme.kt:556. Still in port. | Give the words the space left over (weight) and let them wrap. |
| 84 | annoying | Video Studio | After choosing a video the page doesn't show it. The first thing is a slider "How much" that does nothing yet, and Preview and Save are grey. | SEEN | tools/videofx | The video on top; slider after a style is picked. |
| 85 | annoying | Social Video | One video at a time, and after it fails there is no button to choose another. | SEEN | tools/postit/PostItScreen.kt:125, :133 | Add it. |
| 86 | annoying | Funny Moments | The finished video can't be saved, only shared. | CODE | FunnyScreen.kt:103. Still in port. | Save next to Share. |
| 87 | annoying | Beat Reel | The finished reel can't be saved, only shared. | SEEN | BeatReelScreen.kt:71. Still in port. | Save next to Share. |
| 88 | annoying | Beat Reel | After "Make my reel" the progress and Stop are under the bottom edge of the screen; only a sliver of a line shows. | SEEN | BeatReelScreen.kt:95-103 | Scroll to it, or put it in place of the button. |
| 89 | annoying | Movie Trailer | The finished trailer can't be saved, only shared. | SEEN | TrailerScreen.kt:69. Still in port. | Save next to Share. |
| 90 | annoying | Movie Trailer | Progress and Stop are under the bottom edge after "Make my trailer". | SEEN | TrailerScreen.kt | As Beat Reel. |
| 91 | small | Photo Studio | A damaged photo opens as an empty dark box with no word. | SEEN | tools/power/MediaToolScreen.kt | "This photo is damaged". |
| 92 | small | Photo Studio | The finished GIF can't be watched; a still picture is shown. | SEEN | tools/power/MediaToolScreen.kt | Play it. |
| 93 | small | Photo Studio | The size box cuts its text: "2×2 in" loses "@300dpi", "4×6 in · 6" loses "copies". | SEEN | MediaToolScreen.kt:546 | Short text, or two lines. |
| 94 | small | Privacy Scrubber | A damaged photo in a pair is taken as a photo ("Photo 1") with nothing said. | SEEN | tools/power/ScrubberToolScreen.kt:134 | Say which one can't be opened. |
| 95 | small | Privacy Scrubber | A photo that can't be opened is dropped in silence when others open. | CODE | ScrubberToolScreen.kt:134 | Say how many couldn't be opened. |
| 96 | small | Privacy Scrubber | "Style" is shown for a video but the video is always covered with the same dark block. | CODE | ScrubberToolScreen.kt:236-243, ScrubberEngine.kt:347 takes no style | Hide it for video, or use it. |
| 97 | small | Video | The result lands below the fold with no scroll to it, and right after choosing the video it reads "0:00 · -". | SEEN | tools/power/VideoHubScreen.kt:271-300 | Scroll to it; "Reading..." until known. |
| 98 | small | Identify | A damaged photo is called "Sky 83%". | SEEN | tools/power/IdentifyToolScreen.kt | Say it can't be read. |
| 99 | small | QR & Wi‑Fi | Share & Connect tells Android people to use AirDrop, which only Apple has. | SEEN | ShareToolScreen.kt:263, :274. Still in port. | "Quick Share, or a messaging app". |
| 100 | small | Cleaner | "The older ones are already selected" shows with nothing selected when there are few screenshots. | SEEN | tools/power/CleanupToolScreen.kt | Only when it is true. |
| 101 | small | Data Grabber | "Save as Excel" and "Save CSV" don't save: they open the share sheet, with no look at the file first. | CODE | ScanCsvScreen.kt:180, :304-308 | Show it, then Save and Share. |
| 102 | small | Annotate | "Save to my files" never says it saved, and says nothing if it fails. All PDF tools. | CODE | tools/pdf/PdfCore.kt:110-112 | "Saved", or why not. |
| 103 | small | Medicine Reminders | The test notice isn't marked as a test. | SEEN | tools/health | Add "Test". |
| 104 | small | Make a Zip | After Save nothing says it saved. | SEEN | tools/zip/ZipScreen.kt | "Saved". |
| 105 | small | Animate | While it works there is a thin line and Stop: no words, no time left. | SEEN | tools/animate | WorkProgress. |

## Couldn't be tested here

- Pro Camera's lens, exposure, focus, long exposure: the emulator's camera is a drawing.
- Cutting people out (Remove bg, Passport, Product photo, Profile picture): the part comes from Google Play and the test phone has no Play account.

## Tool by tool

### Every page (shared parts) (`shared`)

The same fault shows in many tools; one fix each.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Sharing or opening ONE file into Tenzy doesn't offer the tool for it. A PDF gets five ready-made jobs (shrink, join, sum up, translate, listen) and no Sign, Fill, Redact, Annotate, Organize, Convert, Protect or Searchable. A photo gets about 33 ready-made rows and no Photo Studio, Scrubber, Fit, Stitch, Cards, Menu, Planner, Bills or Warranty. A video gets no Video, Video Studio, Social Video, Funny or Reel. | BUG | blocks the job | SEEN | tools/builder/BuilderScreen.kt:84-111. The iPhone's list per kind is Engines/ToolHandoff.swift:52. | Put the real tools first, in the iPhone's order, then the ready-made ones. |
| On that page the lines under the names are wrong: "Photos into one collage: Strip location", "Turn photos into a GIF: Strip location", "Join PDFs into one: Keep some pages", "Both sides of an ID: Add a watermark". | BUG | wrong result | SEEN | tools/builder/BuilderScreen.kt, the ready-made list | Say what the job does. |
| That page doesn't show what was shared (no picture, no name), shows the same list whatever the photo is (receipt first for a photo of a person), and gives a damaged photo or a locked PDF the full list with no warning. | BUG | annoying | SEEN | tools/builder/BuilderScreen.kt:84-111 | Thumbnail and name at the top, order by what it is, and a plain word when it can't be read. |
| Mood Diary's PIN, review and page dialogs are see-through in the same way as the preview, so the PIN page can't be read. | BUG | annoying | SEEN | ui/Theme.kt:362 makes the background clear on Aurora; used in DayDiaryScreen.kt:282-287 and 433-434, MonthlyReviewScreen.kt:239, VaultScreen.kt:383, FaceToFace.kt:47, ContactsTransferDialog.kt:95. Port says fixed (32691577), not run by me. | One shared dialog ground. |
| The words beside a switch run under the switch: "A note at 8:00 with what's due that day", "My cards have a back side". | BUG | annoying | SEEN | ui/Theme.kt:556 | Give the words the space left over and let them wrap. |
| The "Have a look first" preview is see-through: the page behind shows through it, so names, buttons and text lie on top of each other. Every tool that ends in this preview has it (Scan, Merge, Convert "Share all", Converter "See them all"). | BUG | annoying | SEEN | tools/LookFirst.kt:66 paints with colorScheme.background, which is clear on the Aurora theme. Still in port. | Paint AuroraGround (or Look.Navy) behind the dialog. |
| At the largest text size button labels are cut: "Pic", "Cam", "Vide", "Take a", "From", "Photogra", "Read a", "Scan cards with the", "Choose a photo or"; Share & Connect's main button shows a paperclip and no word at all. | BUG | annoying | SEEN | ui/Theme.kt:390 and :408, a fixed height and no line limit. | heightIn(min) instead of height, centred text, and let a row of buttons wrap to one per line at large text. |
| A darker box with hard edges shows inside the header card and other glass cards on almost every page. | LOOKS | annoying | SEEN | ui/Glass.kt, the shadow under a see-through panel. Port says "no dark box in cards" (9e5cafc5). | Draw the glow outside the panel only. |
| Header pictures are in two styles: old neon line icons (Media Studio, Converter, Scrubber, Codes, Share & Connect, Clean Up, Docs & Capture, Data Grabber, Receipts) next to the new 3D ones. Free up space and Video Studio have none. | LOOKS | annoying | SEEN | ui/PowerTool.kt:88, no art_(route) picture for these. | Add the iPhone's art for each. |
| Page names don't match the tile that opens them or the iPhone: tile "Free up space" opens "Clean Up" while the page called "Free up space" is another tool; "Keep receipts" opens "Receipts"; "Track a bill" opens "Sorted"; "What is this?" opens "Identify". iPhone names: Photo Studio, Format Fixer, Privacy Scrubber, QR & Wi-Fi, Cleaner, Warranty & Receipts, Receipts & Bills, Search My Photos. | LOOKS | annoying | SEEN | ui/HomeShelves.kt:56-78, ui/HomeScreen.kt:126-400 | One name per tool, the iPhone's, on tile, page and search. |
| The header card and the line under it often say the same thing twice (Free up space, Shrink Photos, Animate, Redact, Funny Moments), and at large text the first button is pushed off the screen (Video, Animate, Social Video). | LOOKS | annoying | SEEN | ui/PowerTool.kt:109-119 | One line only, and the short header once text is large. |
| Two-line titles on the shared-file page lie on top of each other. | LOOKS | small | SEEN | tools/builder/BuilderScreen.kt | Line height that follows the size. Port says fixed. |
| Home's tile text is cut ("find your pho...", "big vi..."). | LOOKS | small | SEEN | ui/HomeTabsScreen.kt | Shorter words. Port changes Home (32691577). |
| A cold start shows a plain black screen with nothing on it for about 3 seconds on the emulator. | LOOKS | small | SEEN | MainActivity / launch theme | Show the brand mark until the first page is drawn. How long it lasts on a phone isn't known. |

### Photo Studio (`media`)

Shrink, strip location (nothing hidden left in the file), GIF, passport sheet, profile and fix gave real files. Shrinking 5.7 MB to under 1 MB gave 890 KB at full size.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Redact's "Find numbers & emails" misses a card number written in groups of four (4111 1111 1111 1111) and leaves the area code of a phone number showing. It says "2 boxes" as if done. | BUG | wrong result | SEEN | tools/power/MediaToolScreen.kt:128 and :382: each word is tested alone and needs five characters. Still in port. | Test the whole line, then box the words the match covers. |
| After Passport, the bottom "Save / Share" card stays while you use Product photo, Profile picture or Fix a photo. It still holds the passport sheet, so Save there gives the wrong picture. Two Save buttons are on the page, for two different pictures. | BUG | wrong result | SEEN | tools/power/MediaToolScreen.kt:184 clearResult isn't called when the tab changes | Clear it on a tab change and keep one Save and Share. |
| Result size and "Done" from the job before stay when the tab changes (Redact opens with "381 KB result" from Strip location; Product photo fails and still says "Done"). | BUG | annoying | SEEN | tools/power/MediaToolScreen.kt:184 | As above. |
| Photos can only be chosen one at a time, on every tab. | BUG | annoying | SEEN | MediaToolScreen.kt:210. Port: several, in line. | Several, with one shared result list. |
| Leave the page after a photo is done and come back: the photo and the result are gone, with no word about it. | BUG | annoying | SEEN | MediaToolScreen.kt:101 (kept only while a job runs) | Keep the last result until a new photo is chosen. |
| "Remove bg" and "Passport" need a part from Google Play that is fetched at first use. When it isn't there the page says "still downloading, give it a moment" even if nothing is downloading, and Passport quietly gives a plain crop. | BUG | annoying | CODE | MediaToolScreen.kt:313-341, 392-396 | Fetch it when the page opens, show how far it is, and carry on by itself when it lands. |
| A damaged photo opens as an empty dark box with no word. | BUG | small | SEEN | tools/power/MediaToolScreen.kt | "This photo is damaged". |
| The finished GIF can't be watched; a still picture is shown. | BUG | small | SEEN | tools/power/MediaToolScreen.kt | Play it. |
| The size box cuts its text: "2×2 in" loses "@300dpi", "4×6 in · 6" loses "copies". | BUG | small | SEEN | MediaToolScreen.kt:546 | Short text, or two lines. |
| 9 tabs in tool words (Shrink, Remove bg, Strip location…). The iPhone asks "What's it for?" and "Where is it going?", then does the right steps. | GAP | annoying | SEEN | MediaToolScreen.kt:88 | Port the iPhone's first question. |
| No camera button. The iPhone has Take a photo. | GAP | small | CODE | MediaToolScreen.kt:533-540 | Add rememberCamera, as the other tools do. |

### Privacy Scrubber (`scrubber`)

Faces, text, both photos and a video were covered.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| "Pixelate", the style it starts with, doesn't hide a face: the person is easy to recognise, and digits can nearly be read. The blocks are 12 dots wide whatever the photo's size, so a normal phone photo is hidden even less. | BUG | wrong result | SEEN | tools/power/ScrubberEngine.kt:189-190. The iPhone uses 12 blocks across the whole face and starts with solid black (Engines Scrubber, ScrubView.swift:30). Still in port. | 12 blocks across, never dots; start with black bars. |
| The switch "Strip location & metadata" does nothing. Off or on, the copy is the same. | BUG | wrong result | CODE | ScrubberToolScreen.kt:99 and :236 are its only uses. Still in port. | Remove it and say the copy never carries location, as the iPhone does, or make it work. |
| Scrolling with a finger on the photo paints a stripe down it instead ("Hiding 62 areas", then 121, 180, 239). The photo fills the width, so this happens to everyone. | BUG | annoying | SEEN | tools/power/ScrubberToolScreen.kt:282 | A "Brush" switch, or two fingers to scroll and a plain word. |
| After choosing photos the page stays at the top; the photo is below the fold and nothing says it's ready. | BUG | annoying | SEEN | tools/power/ScrubberToolScreen.kt:203-260 | Photo first, switches after. |
| The main button is cut at normal text size: "Pick phot". | BUG | annoying | SEEN | ScrubberToolScreen.kt:203, three buttons in one row with an icon | Two rows. |
| With several photos, "Save" saves only the one on screen, while "Share all" sends all. Nothing says so. | BUG | annoying | CODE | ScrubberToolScreen.kt:326-331 | "Save all" when there are several. |
| A damaged photo in a pair is taken as a photo ("Photo 1") with nothing said. | BUG | small | SEEN | tools/power/ScrubberToolScreen.kt:134 | Say which one can't be opened. |
| A photo that can't be opened is dropped in silence when others open. | BUG | small | CODE | ScrubberToolScreen.kt:134 | Say how many couldn't be opened. |
| "Style" is shown for a video but the video is always covered with the same dark block. | BUG | small | CODE | ScrubberToolScreen.kt:236-243, ScrubberEngine.kt:347 takes no style | Hide it for video, or use it. |
| No Stop and no time left while a video is scrubbed. | GAP | annoying | CODE | ScrubberToolScreen.kt:355-362 | WorkProgress with Stop. |

### Video (`video`)

Under 5 MB gave 4.8 MB; trim 5 s, mute, GIF, sound only and 9:16 all gave right files.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Leave after a result and come back: video and result are gone. | BUG | annoying | SEEN | tools/power/VideoHubScreen.kt | Keep the last result. |
| One video at a time. | BUG | annoying | CODE | VideoHubScreen.kt:126. Port: several, in line. | As port. |
| The result lands below the fold with no scroll to it, and right after choosing the video it reads "0:00 · -". | BUG | small | SEEN | tools/power/VideoHubScreen.kt:271-300 | Scroll to it; "Reading..." until known. |
| No Stop, and a bar that only slides: "Working… 12s", no time left. | GAP | annoying | CODE | VideoHubScreen.kt:271-275 | Media3 gives real progress; use it, with Stop. |
| Missing against the iPhone: speed up or slow down, slow the best moment, GIF from photos, GIF start point and speed, your own size limit, record a clip, "Use this as the source" for a second job. | GAP | annoying | CODE | VideoHubScreen.kt:62-75, iPhone VideoView | Port them. |

### Format Fixer (`converter`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The first thing on the page is "Free up space in bulk", which has nothing to do with changing a format, and it touches the button under it. | LOOKS | annoying | SEEN | ConverterToolScreen.kt:286. Still in port. | Take it out here. |

### Fit Under a Limit (`fitit`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| After a photo, choose a PDF: contract.pdf (4 KB) says "Now 6.0 MB", the photo's size. | BUG | wrong result | SEEN | tools/fitit/FitItScreen.kt:104-109 | Read the PDF's own size and wait for it. |
| One file at a time. | BUG | annoying | CODE | FitItScreen.kt:101-104 | Several, each fitted. |
| No Stop, and for a photo no real progress. | GAP | annoying | CODE | FitItScreen.kt:172 | WorkProgress with Stop. |
| The first thing on the page is "Free up space in bulk", touching the row under it; the tool's own "From Photos" is a plain button and "Choose a PDF" the bright one. | LOOKS | annoying | SEEN | FitItScreen.kt:119-128. Still in port. | Take it out; lead with one "Choose a photo, video or PDF". |
| "Different photo/video" is cut in its button. | LOOKS | small | SEEN | tools/fitit/FitItScreen.kt | "Another photo". |

### Identify (`identify`)

Cat 99%. A receipt is only "Paper".

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| One photo at a time. | BUG | annoying | CODE | IdentifyToolScreen.kt:91 | Several, one answer each. |
| A damaged photo is called "Sky 83%". | BUG | small | SEEN | tools/power/IdentifyToolScreen.kt | Say it can't be read. |
| No exact name (breed, plant, product). The iPhone hands the photo to Apple's visual lookup. | GAP | small | CODE | iPhone IdentifyView | Offer Google Lens with the photo. |

### Long Screenshot (`stitch`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Three chat screenshots picked in the right order came out as 2, 3, 1: the start of the chat is at the bottom. The page asks you to put them in order, then ignores it. It says "Joined in 2 places" although one join has nothing in common. | BUG | wrong result | SEEN | tools/power/StitchEngine.kt:132 always reorders with inferOrder. Still in port. My screenshots have evenly spaced bubbles, which is harder than some chats. | Keep the person's order unless it clearly fails, and say which pair shares nothing, as the iPhone does. |
| "Save & share" only opens the share sheet. Nothing says whether it was saved. | BUG | annoying | SEEN | tools/power/StitchToolScreen.kt | Save and Share as two buttons. |
| No warning that a part between two shots is missing, and no "take one more". | GAP | annoying | CODE | iPhone StitchView | Port it. |
| Both buttons are plain ones; nothing leads. The iPhone leads with the screenshots you just took. | GAP | small | SEEN | StitchToolScreen.kt:182-190 | Make the latest screenshots the bright button when there are any. |
| "3 in this order" touches "Reverse order", and Up and Down are three full-width buttons away from their pictures. | LOOKS | small | SEEN | tools/power/StitchToolScreen.kt:192-215 | Arrows on each picture. |

### QR & Wi‑Fi (`codes, share`)

Read a Wi-Fi code from a picture, made one, saved it.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| "Send another way (AirDrop, Nearby Share...)" is cut off in its button. | BUG | annoying | SEEN | tools/power/ShareToolScreen.kt:263 | Two or three words. |
| Only one file can be sent at a time, and one picture scanned at a time. | BUG | annoying | SEEN | tools/power/ShareToolScreen.kt, CodesToolScreen.kt | Several. |
| Share & Connect tells Android people to use AirDrop, which only Apple has. | BUG | small | SEEN | ShareToolScreen.kt:263, :274. Still in port. | "Quick Share, or a messaging app". |
| Two tools make and scan QR codes (Codes, and Share & Connect with Make QR, Scan and Wi-Fi). The same job is offered twice. | LOOKS | annoying | SEEN | CodesToolScreen.kt, ShareToolScreen.kt:131 | One QR & Wi-Fi tool; Share & Connect keeps only sending a file. |
| "Tested: a phone camera reads it" is dark green on dark blue and can hardly be read. | LOOKS | small | SEEN | tools/power/CodesToolScreen.kt | Lime. |

### Pro Camera (`procam`)

A 10-second clip was filmed, played and offered Save and Share. No photo was taken in my run.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Missing against the iPhone: the Pro finish on a photo and clip (level, light, colour), red edges that show what is sharp, stripes on what is too bright. | GAP | annoying | CODE | iPhone ProCameraView, tools/power/ProCameraToolScreen.kt | Port them. |

### Cleaner (`cleanup`)

Moving to the bin and the "Trash (5)" tab work.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Duplicate copies: Review opens with EVERY copy ticked, the one to keep too. One tap on "Move 5 to Trash" and Android's Allow took all three copies of one photo and both of another. None was left in the gallery. They can be brought back from the bin for 30 days. | BUG | blocks the job | SEEN | tools/power/CleanupToolScreen.kt:295. Still in port at 0da9e63f. | Open with "Keep best" already applied, and never let the last copy be ticked without asking. |
| "Free 1 GB, the biggest first" takes from the same list, so it can bin every copy of a photo as well. | BUG | wrong result | CODE | CleanupEngine.kt:49-50 | Leave one of each group out. |
| Quick Sort's title sits under the clock and its Close under the phone's own buttons, and Back from it leaves the whole tool. | BUG | annoying | SEEN | QuickSortScreen.kt:177, no bar padding and no BackHandler | Page insets and a BackHandler. |
| It says "694.7 MB of photos and videos scanned" with 18 MB of photos on the phone. That's the storage in use, not photos. | BUG | annoying | SEEN | tools/power/CleanupEngine.kt:77 | Add up what was scanned. |
| "Review" on Large videos also starts with every video picked. | BUG | annoying | CODE | CleanupToolScreen.kt:295 | Start with none. |
| "The older ones are already selected" shows with nothing selected when there are few screenshots. | BUG | small | SEEN | tools/power/CleanupToolScreen.kt | Only when it is true. |
| "Free up space in bulk" is the first button on this page too, above its own Scan. | LOOKS | small | SEEN | CleanupToolScreen.kt:286 | Below the scan. |

### Shrink Videos (`shrinkvideos`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The two buttons and the card below touch each other with no gap. | LOOKS | small | SEEN | ReclaimScreen.kt:200-203 | 8 dp between. |

### Shrink Photos (`shrinkphotos`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| "Biggest 20" and "Biggest 50" both light up when there are few photos, and the tick boxes touch the pictures. | LOOKS | small | SEEN | tools/reclaim/ReclaimScreen.kt:205-214 | Hide the ones that make no difference. |
| Text, button and second button touch with no gap. | LOOKS | small | SEEN | ReclaimScreen.kt:193-203 | 8 dp between. |

### Free up space (`reclaim`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| No header picture; the text touches the button; the header says the same as the text. | LOOKS | small | SEEN | ReclaimScreen.kt:193 | As above. |

### Scan (`docs`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| An electricity bill is called a Receipt, dated 15 Nov 2026 (the start of the period), and offered a warranty reminder instead of its due date. | BUG | wrong result | SEEN | tools/power/CaptureToolScreen.kt, ReceiptRules.kt | Bills first: "amount due" and "due date" on the page make it a bill. |
| Capture reads the wrong total off a clear receipt: 2.49 (the first item) where the receipt says TOTAL $28.36. "Save receipt + total" would file 2.49. | BUG | wrong result | SEEN | ReceiptRules.kt:52-68: labels and amounts come back as two columns and are paired from the wrong end. The port branch changes this; it needs this receipt as a test. | Pair by where the words stand on the page, and check the items add up. |
| "Save receipt + total" gives a grocery receipt a one-year warranty ("356d"). | BUG | annoying | SEEN | tools/power/CaptureToolScreen.kt | No warranty unless the paper says so or the person picks one. |
| The first tab, Capture, takes one photo at a time, so a stack of receipts can't go in. | BUG | annoying | SEEN | CaptureToolScreen.kt:183 | Several. |
| Scanned pages are kept only while the page is open: Back or a tab of another tool throws them away with no warning. | BUG | annoying | CODE | DocumentsToolScreen.kt:88-91. Port: the last scan is kept (ac39fed8). | As port. |
| Missing against the iPhone: corner handles to fix the page edges by hand, pages as JPGs, look for every page at once, a PDF opened as pages, put a removed page back. | GAP | annoying | CODE | DocumentsToolScreen.kt, iPhone ScanView and PageEdges | Port them. |
| "Detected: Receipt" is dark green on dark blue and can hardly be read. | LOOKS | annoying | SEEN | CaptureToolScreen.kt | Lime or white. |
| "Merge → one PDF" is cut at normal text size, and Word Finder shows Add folder and Add files twice. | LOOKS | small | SEEN | tools/power/DocumentsToolScreen.kt | One pair of buttons. |
| Scanned pages lie in a strip that scrolls sideways. | LOOKS | small | CODE | DocumentsToolScreen.kt:240. Still in port. | Wrap. |

### Data Grabber (`scancsv`)

A receipt came out right (28.36, every line) as .xlsx; an appointment letter became the right calendar entry.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A business card gives the company "Brightwave Solar" as the person's name and loses "Maria Lopez". It goes into Contacts that way. | BUG | wrong result | SEEN | tools/scancsv, shared with tools/cards (CardReader) | The line above the job title, or the one that matches the email, is the name. |
| One photo at a time: four receipts can't become one sheet. | BUG | annoying | CODE | ScanCsvScreen.kt:128 | Several, one row each, as iPhone's ManyReceiptsView. |
| "Save as Excel" and "Save CSV" don't save: they open the share sheet, with no look at the file first. | BUG | small | CODE | ScanCsvScreen.kt:180, :304-308 | Show it, then Save and Share. |

### Redact (`pdfredact`)

Boxes were found and drawn; the finished file is checked in the next run.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A finger on the page draws instead of scrolling, and the page fills most of the screen, so the "Redact & preview" button below it is hard to reach. My swipes up the middle never got there. Only a swipe in the narrow edge beside the page can scroll. | BUG | blocks the job | SEEN | tools/pdf/PdfRedactScreen.kt:108-110. The same in Annotate (PdfAnnotateScreen.kt:135) and in Sign. | Keep the main button fixed at the bottom of the screen. |
| "Find personal details" blacks out whole lines: the rent clause and the deposit went, but the tenant's name, Sam Taylor, stayed. | BUG | annoying | SEEN | tools/pdf/PdfMarks.kt, the finder | Box the number or address only, and offer names. |
| A PDF with a password: "It may be damaged or locked with a password", and nowhere to type it. | BUG | annoying | SEEN | tools/pdf/PdfCore.kt | Ask for the password. |
| Back loses every box with no warning. | BUG | annoying | CODE | tools/pdf/PdfRedactScreen.kt, all kept with remember | Keep the work, or ask. |

### Annotate (`pdfannotate`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Swiping up the page to reach "Apply & preview" draws a line down the page each time (19 marks in my run). The button wasn't reached. | BUG | blocks the job | SEEN | tools/pdf/PdfAnnotateScreen.kt:135-138 | Button fixed at the bottom; two fingers scroll. |
| "Start again" on the finished page only goes back to editing, the same as the button under it (Redact, Sign and Form too). | BUG | annoying | CODE | tools/pdf/PdfCore.kt | Start again = choose a PDF. |
| "Save to my files" never says it saved, and says nothing if it fails. All PDF tools. | BUG | small | CODE | tools/pdf/PdfCore.kt:110-112 | "Saved", or why not. |

### Convert (`pdfconvert`)

A 3-page PDF became 3 sharp photos; a table became a right .xlsx (numbers as numbers).

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A PDF with a password shows "locked.pdf · 0 pages". "Turn into photos" then does nothing at all, and there is no way to pick another file except leaving. | BUG | blocks the job | SEEN | PdfConvertScreen.kt:167. Still in port. | Ask for the password, or say it's locked with a button to Protect, and always offer "Choose a different PDF". |
| "Turn into text" ignores the pages you chose, and when a PDF mixes typed and scanned pages only the typed words come out. | BUG | wrong result | CODE | tools/pdf/PdfConvertScreen.kt:198 and :66-67 | Use the chosen pages, and read the scanned ones too. |
| After turning 3 pages into photos the bright "Share" sends only page 1. The button for all 3 is the last one, under "Start again". | BUG | annoying | SEEN | PdfConvertScreen.kt:125 | Share and Save mean all pages. |
| Leave and come back: the photos are gone. | BUG | annoying | SEEN | PdfConvertScreen.kt (state not kept) | Keep the last result. |
| Only page 1 of the photos is shown; the iPhone shows them all. | GAP | small | SEEN | PdfConvertScreen.kt | A grid of pages. |

### Organize Pages (`pdfpages`)

Contract plus scan, reversed: 6 pages in the right order in the file.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| Leaving loses the new order. | BUG | annoying | CODE | tools/pdf/PdfPagesScreen.kt, kept with remember | Keep the work. |
| A page moves one place per tap. In a 60-page file, page 60 to the front is 59 taps. | BUG | annoying | SEEN | PdfPagesScreen.kt | Hold and drag, plus "move to…". |
| Only one PDF can be added at a time. | BUG | annoying | SEEN | PdfPagesScreen.kt:117 | OpenMultipleDocuments. |
| No "Fix upside-down pages". | GAP | small | CODE | iPhone PDFPagesView | Port it. |

### Sign (`pdfsign`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The signature box opens half under the bottom edge, and a finger in it or on the page draws or does nothing, so "Use this signature" is out of reach until you find the edge to scroll by. | BUG | annoying | SEEN | tools/pdf/PdfSignScreen.kt, PdfUi.kt:163-185 | Open the pad as its own page with its buttons in view. |
| "Sign where it asks" is cut to "Sign where it". | LOOKS | small | SEEN | tools/pdf/PdfSignScreen.kt | One line each. Port says buttons grow. |

### Protect (`pdfprotect`)

Unlocking works, and a wrong password gets a plain word.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| It opens with a CONFIDENTIAL watermark and a password both switched on. With no password typed the Protect button is grey and nothing says why. | BUG | annoying | SEEN | tools/pdf/PdfProtectScreen.kt | "Type a password, or switch it off". |
| "Bottom edge" is cut, and the strength slider is squeezed beside the colours. | LOOKS | small | SEEN | tools/pdf/PdfProtectScreen.kt | Own line. |

### Make Searchable (`pdfsearchable`)

A 3-page scan came back with every word right when searched.

### Fill a Form (`pdfform`)

The file holds the answers.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| After "Fill & preview" the picture shows an EMPTY form: no text, no tick, no choice. The file itself is filled. Anyone would think it failed. | BUG | wrong result | SEEN | tools/pdf/PdfCore.kt:71-77 draws the page with PdfRenderer, which leaves form answers out. | Draw it with pdfbox, or from a flattened copy. |
| A form with no real boxes can't be filled here. The iPhone reads its lines and makes the boxes. Port says done (cb783d0e). | GAP | annoying | CODE | iPhone PDFFormView | As port. |
| The choice shows as "[Monthly]" with brackets, and its list is see-through over the fields. | LOOKS | small | SEEN | tools/pdf/PdfMarkup.kt:230 | Take the value out of the list. |

### Receipts & Bills (`sorted`)

An electricity bill was read right ($142.67, due Jan 8 2027) and was still there after a restart.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| An appointment letter for Jan 12 2027, 2:30 PM is given the date the letter was written (Dec 10 2026), then says "That moment has passed". | BUG | wrong result | SEEN | tools/sorted/SortedEngine.kt:13 takes the first date | Prefer a date with a time or near "appointment", "due", "on". |
| A photo that can't be opened does nothing: no message. | BUG | annoying | CODE | SortedScreen.kt:78 returns in silence. Still in port. | Say so. |
| The photo is opened on the main thread, so the page stands still with a big one. | BUG | annoying | CODE | SortedScreen.kt:78 | Off the main thread. |
| One photo at a time. | BUG | annoying | CODE | SortedScreen.kt:84. Port: several. | As port. |
| The whole raw text comes before the answer and pushes it under the fold; "Make sense of it" stays bright once done. | LOOKS | annoying | SEEN | tools/sorted/SortedScreen.kt | Answer first, text folded away. |

### Search My Photos (`memory`)

### Warranty & Receipts (`receipts`)

Delete says "Recently deleted"; the test notice came.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A $784.28 receipt was read as 2210.24, and the claim pack prints that. | BUG | wrong result | SEEN | tools/receipts, ReceiptRules.kt | Pair words and amounts by row (port does this; test with warranty.jpg). |
| "2 YEAR MANUFACTURER WARRANTY" is on the receipt, but "No warranty" is picked. | BUG | wrong result | SEEN | tools/receipts/ReceiptKeeperScreen.kt | Read "N year" near "warranty" and "return within N days". |
| Back from a receipt leaves the whole tool, and an unsaved one is lost. | BUG | annoying | SEEN | tools/receipts/ReceiptKeeperScreen.kt has no BackHandler. Still in port. | BackHandler, and ask before dropping one. |
| The items list holds the shop, its address, the serial number and "RETURN WITHIN 30 DAYS". | BUG | annoying | SEEN | ReceiptRules.kt | Only lines with a price. |
| The date read off the receipt can't be changed, though the warranty and the return day are counted from it. A receipt with no date gets today. | BUG | annoying | CODE | ReceiptKeeperScreen.kt:285 | Tap the date to change it; say when it was guessed. |
| One receipt at a time. | BUG | annoying | CODE | ReceiptKeeperScreen.kt:133 | Several. |

### Text Studio (`textstudio`)

Fix put five spelling slips right (not the small t in "thursday"); reply and subject lines are usable.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| "Make it shorter" dropped the request itself: "Can you send me the budget file by Friday?" went and only the background stayed. | BUG | wrong result | SEEN | tools/textstudio/TextStudioScreen.kt:122, TextRules.kt | Never drop a question or a date. |
| "Rewrite, more formal" gave back the very same words and said "Rewritten". | BUG | annoying | SEEN | tools/textstudio/TextRules.kt:92-96 only swaps slang and short forms | Say nothing needed changing, or change "Can you" to "Could you please". |
| Text and result are gone when you leave and come back. | BUG | annoying | SEEN | tools/textstudio/TextStudioScreen.kt:107 | Keep the draft. |

### Think it through (`thinking`)

A to-do list and a worry are handled well.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| "Plan a 3 day trip to Boston with two kids", "plan a birthday party" and "my landlord won't fix the heating, what do I do" all answer "This one needs an AI model" and nothing more. | BUG | blocks the job | SEEN | tools/thinking/ThinkBrain.kt:403. The iPhone always gives an answer. | Give a starter plan for trips, parties and disputes, never an empty page. |
| Denver or Chicago: no for or against and no pick, only empty boxes, and "My lease ends in March" became part of the second option's name. | BUG | annoying | SEEN | tools/thinking/ThinkBrain.kt | End the option at the full stop and fill in what the text says. |
| A big empty gap above and below "New", so the answer starts under the fold. | LOOKS | annoying | SEEN | tools/thinking | Remove the gap. |
| The header still describes an older tool ("deduped tasks, each already wired to your phone's apps"). | LOOKS | small | SEEN | ui/HomeScreen.kt:164 | The iPhone's words. |

### Medicine Reminders (`medreminder`)

Kept after a restart; the notice has Taken and Snooze.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A medicine added at 11:51 for 8:00 is at once "Missed?" in red and counts as 0 of 1. | BUG | annoying | SEEN | tools/health | Start counting from the next time. |
| The test notice isn't marked as a test. | BUG | small | SEEN | tools/health | Add "Test". |
| At the largest text the two lines of the name run into each other and the bar shows only "Medicine". | LOOKS | small | SEEN | ui/PowerTool.kt:101, :114 | A line height that follows the size. |

### Price Watch (`pricewatch`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| With no price found on the page it still starts to watch, and the test notice says "example.com is 0". | BUG | wrong result | SEEN | tools/pricewatch | Say no price was found and ask for the number. |
| "Watch a page" touches the example card above it. | LOOKS | small | SEEN | PriceWatchScreen.kt | 8 dp. |

### Photo to Checklist (`planner`)

Lists were kept after a restart.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| "Return library books by Dec 30" gets no date, and "Pick up Leo at 4pm" no time, so Today and This week stay empty after 10 things were added. Only weekday names, today and tomorrow are understood. | BUG | wrong result | SEEN | tools/planner/BoardReader.kt:143-155 | Read month and day, 12/30 and times. |
| An empty box on the board is read as a letter: "J Buy paint", "J Pick up Leo". The heading "Saturday" became a task. | BUG | annoying | SEEN | tools/planner/BoardReader.kt:88 knows only o, O, 0 and D | When several lines start with the same lone letter, drop it. |
| One photo at a time. | BUG | annoying | CODE | PlannerScreen.kt:208 | Several. |
| No "To Reminders", and no test of the 8:00 note until it is on. | GAP | annoying | CODE | iPhone PlannerView | Tenzy's own reminder for each item. |

### Morning Summary (`brief`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| No weather or what to wear, and the time and test aren't shown until it's switched on. | GAP | annoying | SEEN | tools/brief | Show them with the switch off. |

### Mood Diary (`daydiary`)

Mood, words and voice note kept after a restart.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The PIN page is see-through and calls itself "My Day". | BUG | annoying | SEEN | DayDiaryScreen.kt:282-287 | Solid ground, right name. |

### Plan My Day (`untangle`)

A sensible plan; picture and calendar file shared.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The plan is gone once the app is closed. | BUG | annoying | SEEN | tools/untangle/UntangleScreen.kt:97, kept in memory only | Save today's plan. |

### Menu Assistant (`menu`)

The emulator is slow, so a phone may manage. It read a receipt in under 10 s there.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A clear one-page menu was never read: after a minute "Reading this menu is taking too long", four times out of four, and nothing of what it had read was shown. | BUG | blocks the job | SEEN | tools/menu/MenuScreen.kt:98, the time limit; MenuOcr.kt reads the photo many times | Read once and show it, then improve; at the limit show what there is. |

### Business Cards (`cards`)

Two of three cards right; Save all adds each once and skips those already there.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The first card is saved as "Brightwave Solar", with no company and no "Maria Lopez". | BUG | wrong result | SEEN | tools/cards, CardReader | As Data Grabber. |
| Three cards in one photo become one person: Brightwave Solar, Head of Sales, at Studio Nair. | BUG | wrong result | SEEN | tools/cards | Split the photo by card, or say "one card per photo". |
| "My cards have a back side" is cut by its switch, and the switch hangs over the edge of the card. | BUG | annoying | SEEN | BusinessCardsScreen.kt:211, Theme.kt:556. Still in port. | Give the words the space left over (weight) and let them wrap. |

### Make a Zip (`zipmaker`)

Six files in, six files out, right names, location removed.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| After Save nothing says it saved. | BUG | small | SEEN | tools/zip/ZipScreen.kt | "Saved". |
| A video has a page icon. | LOOKS | small | SEEN | tools/zip/ZipScreen.kt | Its first picture. |

### Video Studio (`videofx`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| After choosing a video the page doesn't show it. The first thing is a slider "How much" that does nothing yet, and Preview and Save are grey. | BUG | annoying | SEEN | tools/videofx | The video on top; slider after a style is picked. |
| "Party" shows an empty box for its picture on Android 11 (here and in Beat Reel). | LOOKS | small | SEEN | the mirror-ball sign isn't on older phones | Another picture. |

### Social Video (`post`)

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| A normal wide 10-second video: "That couldn't be made from this video, try another", within seconds, and again on Try again. The cause is being looked at in the next run. | BUG | blocks the job | SEEN | tools/builder/VideoSteps.kt:131-142, called from tools/postit/PostIt.kt:168. The same clip was made tall in Video, which crops instead. | If the blurred edges fail, crop or add plain bars, and never end here. |
| One video at a time, and after it fails there is no button to choose another. | BUG | annoying | SEEN | tools/postit/PostItScreen.kt:125, :133 | Add it. |
| 14 app tiles come first; "Choose a video" is under the fold, so the first screen has no way to start. The apps are shown as single letters (T, I, F). | LOOKS | annoying | SEEN | PostItScreen.kt:160-193 | Video first, apps after; real app marks where allowed. |

### Funny Moments (`funny`)

Record scratch: freeze, words and sound in the file, 12.6 s.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| The finished video can't be saved, only shared. | BUG | annoying | CODE | FunnyScreen.kt:103. Still in port. | Save next to Share. |
| Progress has no time left. | LOOKS | small | SEEN | tools/studio/StudioParts.kt | As other tools. |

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

Five photos became a 13-second tall video. It took over 8 minutes on the emulator.

| Finding | Kind | How bad | Evidence | Where | Good fix |
|---|---|---|---|---|---|
| While it works there is a thin line and Stop: no words, no time left. | BUG | small | SEEN | tools/animate | WorkProgress. |
| The finished tall video sits against the left edge. | LOOKS | small | SEEN | tools/animate | Centre it. |

