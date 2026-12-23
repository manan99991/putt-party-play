# Android 1.0.24, audit B: the shell and 41 tools

Tester: independent, did not write this code. Branch `tenzy-android-audit-b`, app code unchanged from 1.0.24.
Device: Android 15 emulator, 1080x2400, three-button navigation, Pro locked as a person gets it (Pro opened with the debug build's preview switch), nothing granted beforehand.
Evidence: **SEEN** = on that device, screenshot looked at (named `session-NN/picture`, on branch `ci-logs` under `audit-b/`). **CODE** = read, with file:line under `android/app/src/main/java/com/handytools/app/`. **UNSURE** = needs a real phone.
Files used are made up: photographed-looking receipts, sign, menu, statement, PDFs, spoken recordings, clips, NASA's public-domain portrait.

STATUS: IN PROGRESS. Rows marked "running" are being filled in.

## BUGS, worst first (for the fixer)

Severity: A blocks the job, B wrong result, C annoying, D small.

| # | Sev | Where | What happens | Evidence | Cause in code | Good fix |
|---|---|---|---|---|---|---|
| 1 | B | Expense sheet, "Read a receipt", Split the Bill, Subscriptions, Receipts, autorun receipts, Price Check | Words are taken column by column, so names and prices come apart. The app's own sample receipt (total 14.82, tax 1.10) gives an expense row with **total 1.10** and items with **no prices**. Subscriptions reads "Spotify $15.49" from a statement that says Netflix 15.49, Spotify 11.99, and misses Netflix, Hulu, Adobe and Planet Fitness. Split the Bill finds no items on a clear receipt. | SEEN auditC-01 (receipt and expense-sheet jobs), auditC-02/001, auditA-05/036, 041 | ML Kit `.text` used as is: tools/builder/ChainRunner.kt:166, billsplit/BillSplitScreen.kt `read`, subfinder/SubFinderScreen.kt:79, receipts/ReceiptKeeperScreen.kt:120, autoruns/PaperFinds.kt:117, sorted/SortedScreen.kt:80, power/PriceCheckToolScreen.kt:71 | The app already has the cure: `rowsText()` in scancsv/ScanCsvScreen.kt:80 (joins pieces on the same line). Use one shared reader everywhere a photo becomes text. |
| 2 | B | Autorun "New receipts into my expense sheet" | 4 receipts found, all 4 shop names wrong: "HOT DOG" (Portillo's), "USB-C CABLE" (Best Buy), "BANANAS" (Jewel-Osco), "Store 1905 Plainfield IL" (Home Depot). A **bank statement** ($263.90) and a **restaurant menu** ($104.00) are offered as receipts, already ticked. | SEEN auditA-06/029, 030 | PaperFinds.kt:116 on, plus bug 1 | Shop = the top line of the paper by position; never a line that has a price beside it. Statements and menus (many dates / many prices, no TOTAL) are not receipts. Let the name be changed on this page. |
| 3 | A | Sharing or picking several files (owner's report) | Only Open, Share, and a list of names. No tool takes the set. Names are numbers (1000000021.jpg), no thumbnails, so they can't be told apart. | SEEN auditB-01/003 | power/FileOptionsScreen.kt `ManyFiles` | Offer the tools that take several (one PDF, expense sheet, collage, zip, shrink all, join PDFs, join recordings), and run them on all. Thumbnails. |
| 4 | A | One shared or picked file: most tools missing | A PDF is offered 5 ready-made flows and **none** of Sign, Fill, Black out, Mark up, Organize, Convert, Lock, Searchable. A photo isn't offered Collage, Meme, Face Emoji, Sticker Maker, Photo studio, Receipts, Split the Bill. A video isn't offered Edit, Video Studio, GIF maker, Reel. Only sound gets its tools. | SEEN auditB-01/005 to 012 | builder/BuilderScreen.kt:84 lists only `ChainOffers.forKind`; `OpenInAudioTool` is the only bridge to real tools | List the real tools for that kind first, handed the file, as the iPhone file page does. |
| 5 | B | Describe it | Of 40 plain jobs, 21 built something that doesn't do the job or said it couldn't; most of those keep the asked-for name without a warning. See the table below. "Put my receipts into one PDF" makes a tool with that name that reads text and makes no PDF. | SEEN auditC-01, auditC-02/001 | builder/Chain.kt:531 `ChainPlanner.rules` returns at the first word it knows | Port the iPhone's planner (every job named, in order; says what it can't do). |
| 6 | A | Business tab | Settings promises "Adds a Business tab to Home". The section is made with **no tools** (`emptyList()`), and the job list nobody shows. Invoices, miles and price list can then only be found by searching. | CODE ui/HomeShelves.kt `val business = Shelf("business", …, emptyList())`; `businessJobs` has no caller in ui | Same | Show `businessJobs` in All helpers and on Home, as iPhone BuilderView.swift:1543 and 1653. |
| 7 | A | Sticker Maker, Put Me In… | Neither ever worked on this phone, for a clear portrait and a clear cat, in two tries 25 minutes apart. Sticker says "Couldn't find a person, pet or thing"; Put Me In says it needs a download. Same engine, two reasons, so one is untrue. No Try again. In Put Me In the scenes stay tappable and do nothing. | SEEN auditA-02/023 to 030, auditA-05/011 to 020. UNSURE if a real phone gets the download | sticker/StickerMakerScreen.kt `cut` treats an engine failure as "nothing found"; scenes/ScenesScreen.kt:100 any error = "needs a download" | Tell "not downloaded", "failed" and "nothing found" apart; show the download with progress; Try again; a bundled fallback cut-out. |
| 8 | A | "Have a look first" (before share or save, used by many tools) | The page behind shows through, so titles and tables lie on top of each other and can't be read, and **Save and Share sit under the phone's buttons**. | SEEN auditA-06/009 | tools/LookFirst.kt:62 paints `colorScheme.background`, which Theme.kt:362 makes transparent in Aurora, the default theme; the dialog also doesn't get the bottom inset | Paint a solid theme colour; measure insets inside the dialog. |
| 9 | C | The whole phone, once Tenzy is installed | Tapping a date on the phone's home screen now asks "Open with: Tenzy or Calendar"; opening a folder asks "Tenzy or Files". Tenzy claims every content link, not only files. | SEEN auditA-06/033, auditC-02/017 | AndroidManifest.xml: VIEW filter with scheme `content` and no type, plus `*/*` | Drop the filter without a type; list real file types; never `vnd.android.cursor.*` or `vnd.android.document/directory`. |
| 10 | C | Back in Build your own, ready-made tools and the share page | Back (and the X) from a finished result goes straight Home: the result page, the tool list and anything half built are gone. | SEEN auditC-02/008, auditC-03/011 | No BackHandler in builder/BuilderScreen.kt for `editing`, `running`, `showMine`, `showTemplates`, `given…` | BackHandler per level; ask before dropping an unsaved tool. |
| 11 | C | Several photos through one tool | Each result is shown only as "123 characters" or "45 KB"; the words are never shown. When one fails, its "Photo 1" label vanishes and the card grows into a big empty box. | CODE BuilderScreen.kt `BatchItem.of`; SEEN auditC-02/006 | Same | Show each result, openable; put the note under the name. |
| 12 | C | Reminder alert | Tapping "Call Mum" opens **Build your own**. | SEEN auditA-04/029, 030 | builder/OwnReminders.kt:126 default route | Open My stuff at that reminder. |
| 13 | B | Removing a reminder | Gone for good, nothing said, not in Recently deleted. | SEEN auditA-06/025, 026 | OwnReminders.kt:101 | Put it in the bin like the rest. |
| 14 | B | Home Inventory: taking a thing off the list | Deleted for good, photo too. | CODE inventory/HomeInventoryScreen.kt:112, HomeInventory.kt:73 | Same | Recently deleted (iPhone has it). |
| 15 | C | Bottom of every tab (owner's report) | Dead strip above the tab bar; twice as high on Settings. All helpers doesn't fit and its last row is cut. | SEEN auditA-01/006, 025 | ui/HomeScreen.kt: `NavBarSpace()` and then `navigationBarsPadding()` in the tab bar; SettingsScreen adds a third | Remove `NavBarSpace()` from both. |
| 16 | C | Smart autoruns, Receipts waiting | The last rows and their switches lie under the phone's own buttons. | SEEN auditA-04/024, auditA-06/029 | autoruns/AutorunsScreen.kt has no bottom inset | Pad the list's end. |
| 17 | C | Buttons with two words side by side | Second line cut in half: "Photograph receipt", "Choose a photo of someone", "Send to accountant", "Measure from a photo", "Ruler on the screen". | SEEN auditA-05/016, 035; auditA-06/007; auditB-03/035 | ui/Theme.kt:385 fixed height, text free to wrap | `heightIn(min)`, centred, shorter words. |
| 18 | B | Name My Audio | A recording with no date in it gets the album "Recordings · **January 1904**". | SEEN auditB-04/038 | audio/AudioTagsScreen.kt:82 | Ignore dates before 1990, use the file's own. |
| 19 | C | Comic Strip | The preview draws the comic at half size in the corner of a mostly white page; the finished picture is different. A person's head is cut off in the first panel. | SEEN auditA-02/019, 021; auditA-05/022 | comic/ComicScreen.kt: `render(…, f.w / 2, f.h / 2)` shown without filling its frame; no face-aware crop | Fill the frame; crop around faces, as Collage does. |
| 20 | C | Face Emoji | The emoji is cut off square on its right and lower edge while editing. | SEEN auditA-05/008 | faceemoji/FaceEmojiScreen.kt, face overlay | Let the text measure freely. |
| 21 | C | Largest text size | Home's "Save spot" and "Add" shrink to a green line; Settings' Pro card becomes a huge empty box with only "Manage"; Find My Phone's switches run off the edge; Build shows "My", "Templa". | SEEN auditC-03/013, 019, 020, 033 | Fixed heights in ui/HomeTabsScreen.kt `TodayCard`, `LovedTile`; unweighted text in SettingsScreen | Heights that grow. |
| 22 | C | Welcome's "What do you want help with?" | Six of the seven choices do nothing: Home no longer has the tabs they pick. | CODE ui/OnboardingScreen.kt:85 writes TAB_KEY; HomeTabsScreen.kt:346 reads it and never shows it | Same | Use the choices to order Home, or drop the question. |
| 23 | C | Pages with a two-line title | The lines overlap ("What to do with this photo"). | SEEN auditB-01/005 | ui/Theme.kt:518, 28 sp with the default line height | Set lineHeight. |
| 24 | C | Phone's own buttons | Dark grey on dark blue, almost invisible, on every page; white bar on the paywall. | SEEN every sheet | `enableEdgeToEdge()` follows the phone's light mode, not the app's theme | Pass dark bar styles for dark themes. |
| 25 | C | Reminder set in My stuff | Nothing visible happens: the confirmation is below the fold and the cursor stays in the box. | SEEN auditA-04/028 | MyStuffScreen.kt | Scroll to it, close the keyboard. |
| 26 | C | Errors and "is ready" lines | Red and dark green on dark blue, about 3:1 contrast, below the 4.5:1 needed. | SEEN auditA-02/021, 023 | Theme.kt:100, 101 | Lighter tones for dark themes. |
| 27 | C | A file Tenzy may not read | Called "Unknown binary · unknown size" and "Ask us to support this file type". | SEEN auditB-01/014 (xlsx, zip, csv, txt sent without a permission) | FileOptionsScreen.kt | Say it couldn't be opened and to share it again. |
| 28 | C | Meeting Notes | Every failure of the phone's speech engine is told as "No speech was found in this recording". | SEEN auditB-04/050 (clear speech; the emulator has no working engine), CODE MeetingNotesScreen.kt:65, FileTranscriber.kt returns null for every error | Same | Pass the reason on. |
| 29 | D | Counts | "1 rooms", "1 drives", "1 items", "42.5000 mi". | SEEN auditA-03/029, auditA-06/007, 018 | | Plurals; one decimal. |
| 30 | D | Vault | Says deleted items are in "Settings › Recently deleted"; it's in My stuff. | SEEN auditA-06/015 | vault/VaultScreen.kt | Right place. |
| 31 | D | Changing the phone's language | Read once when the app starts, so an open app keeps the old language. | CODE I18n.kt `load`, called only in HandyApp.kt:27 | | Reload on configuration change. |
| 32 | D | Compress Audio | "High quality ≈ 434 KB" offered for a 422 KB file. | SEEN auditB-04/026 | | Hide levels that aren't smaller. |

### Pickers that take one item (owner's report), all of them in this group
CODE: Build your own Photo, Video, Audio, PDF and File tiles (BuilderScreen.kt:177, 178), ready-made video and recording tools (1072, 1075), Face Emoji, Meme, Put Me In, Color Vision, Fix It, Can I Park, Split the Bill, See & Read and its PDF, Price Check, Translate photo, Scam Check, Vault, contact photo, Trim, Ringtone, Cleanup, Compress, Name My Audio, Meeting Notes, Change a Voice. The iPhone takes several and keeps the rest in line ("2 of 5").

## Describe it: 40 jobs, what was built (SEEN auditC-01)

| Asked | Built | Right? |
|---|---|---|
| put my receipts into one PDF | Read text, Pull receipt fields | No |
| make a spreadsheet from these receipts | Read text, Pull receipt fields (text, not a sheet) | No |
| combine two PDFs into one | Keep some pages, join on | Yes, odd step name |
| sign a pdf and email it | Shrink the PDF, email | No |
| translate this PDF to Spanish | Translate, starts from text | No, a PDF isn't what it takes |
| summarize a long PDF in 5 lines | Summarize, starts from text | No, same |
| shrink my recording so I can email it | Write out what is said | No |
| trim the silence out of a recording | Write out what is said | No |
| turn a song into a ringtone | "I couldn't tell" | No; the Ringtone tool isn't offered |
| voice memo into words and to-dos | Write out, Find tasks | Yes |
| trim my video to 10 seconds and add captions | Add captions only | No |
| video into an mp3 | Keep only the sound (m4a) | Partly, not said |
| video under 16 MB for WhatsApp | Shrink to 16 MB | Yes |
| photo black and white and shrink it | Black and white only | No |
| crop my photo square for instagram | Strip location, Shrink | No |
| remove the background, png | Cut out, PNG | Yes (cut-out didn't run here) |
| watermark saying Sold | Watermark "For verification only", named "Put both sides of an ID on one page" | No |
| hide faces and location | Hide, Strip, Shrink | Yes |
| 600x600 under 50 KB | Exact size, 50 KB | Yes |
| photos into a slideshow video with music | Shrink a video | No |
| collage from holiday photos | Collage, with a doubt line | Yes |
| scan a business card | Read text, Make a contact | Yes |
| read a menu and translate | Read text, Translate | Yes |
| poster into a calendar event | Read text, Event | Yes |
| QR code for my wifi | Wi-Fi join code | Yes |
| is this text a scam | Check for scams | Yes |
| rewrite my email more formal | Rewrite, formal | Yes, but adds an email ending nobody asked for |
| read this article aloud | Read the page only, no voice | No |
| rename my photos by date | Strip location, Shrink, with a doubt line | No |
| split a bill between 4 friends | "I couldn't tell" | No; Split the Bill isn't offered |
| zip my photos and email them | Shrink, email | No |
| total of each receipt into my expense sheet | Right steps, wrong total (bug 1) | Steps yes, result no |
| rotate a pdf | Photo into a PDF | No |
| add page numbers to a pdf | Keep some pages | No |
| convert heic to jpg, funny sticker, compare prices, reminder, black out a PDF, order a pizza | running (the first run hit its time limit) | |

