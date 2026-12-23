# Android 1.0.24, audit B: the shell and 41 tools

Tester: independent, did not write this code. Branch `tenzy-android-audit-b`, app code unchanged from 1.0.24.
Device: Android 15 emulator, 1080x2400, three-button navigation, nothing granted beforehand. Pro was opened with the debug build's preview switch, except where the locks were the thing tested.
Evidence: **SEEN** = on that device, screenshot looked at (named `session-NN/picture`, on branch `ci-logs` under `audit-b/`). **CODE** = read, with file:line under `android/app/src/main/java/com/handytools/app/`. **UNSURE** = needs a real phone.
Files used are made up: photographed-looking receipts, sign, menu, statement, PDFs, spoken recordings, clips, NASA's public-domain portrait.

**63 bugs: 9 that block a job or lose work, 10 wrong results, 31 annoying, 13 small.** The gaps against the iPhone are in the tool tables.


## Summary

Bug counts show the bugs in the list below that touch that page, so one bug can count on several rows. Gaps are against the iPhone.

| Page or tool | Tested on device | Works | Bugs | Gaps |
|---|---|---|---|---|
| Home and tabs | yes | partly | 6 | 4 |
| All helpers, search | yes | partly | 3 | 1 |
| Share sheet, Open with, file pages | yes | partly | 7 | 2 |
| Ready-made tools | yes | partly | 9 | 2 |
| Build your own, Describe it | yes | partly | 4 | 5 |
| Smart autoruns | yes | partly | 3 | 1 |
| My stuff, sheets, results, Recently deleted | yes | partly | 4 | 1 |
| Settings | yes | partly | 3 | 5 |
| Welcome | yes | partly | 1 | 1 |
| Paywall and locks | yes, not buying | yes | 1 | 0 |
| Permissions | yes | yes | 0 | 1 |
| Languages | yes, Spanish | partly | 2 | 1 |
| Themes | yes | partly | 3 | 1 |
| Notifications and reminders | yes | partly | 3 | 1 |
| Widgets, icon shortcuts | yes | none exist | 1 | 1 |
| Collage | yes | yes | 0 | 2 |
| Face Emoji | yes | partly | 1 | 2 |
| Meme Maker | yes | yes | 0 | 1 |
| Put Me In… | yes | no | 1 | 1 |
| Comic Strip | yes | partly | 1 | 1 |
| Sticker Maker | yes | no | 1 | 0 |
| Audio Convert | yes | yes | 1 | 2 |
| Compress Audio | yes | partly | 2 | 1 |
| Ringtone | yes | yes | 0 | 0 |
| Trim & Fade | yes | yes | 0 | 1 |
| Join & Speed | yes | yes | 1 | 2 |
| Name My Audio | yes | partly | 2 | 1 |
| Audio Cleanup | yes | yes | 0 | 0 |
| Meeting Notes | yes | not here | 2 | 4 |
| Change a Voice | yes | yes | 1 | 0 |
| Translate | yes | partly | 2 | 0 |
| Voice → Notes | yes | partly | 1 | 0 |
| Scam Check | yes | yes | 1 | 0 |
| Contacts | yes | yes | 1 | 0 |
| Flashlight+ | yes | page only | 0 | 0 |
| Find My Phone | yes | yes | 0 | 0 |
| Fix It | yes | page only | 0 | 0 |
| What Am I Agreeing To? | yes | partly | 1 | 0 |
| Subscriptions | yes | no | 1 | 0 |
| Can I Park Here? | yes | yes | 0 | 1 |
| Split the Bill | yes | no | 1 | 3 |
| Car Accident Kit | yes | partly | 1 | 3 |
| Home Inventory | yes | partly | 2 | 2 |
| Measure | yes | page only | 1 | 0 |
| GPS Dashboard | yes | yes | 2 | 0 |
| Audio Lab | yes | partly | 0 | 1 |
| Sleep Sounds | yes | yes | 0 | 0 |
| See & Read | yes | partly | 2 | 1 |
| Color Vision | yes | yes | 0 | 1 |
| File Opener | yes | partly | 4 | 0 |
| Price Check | yes | partly | 1 | 2 |
| Vault | yes | yes | 2 | 0 |
| Invoices & Quotes | yes | yes | 2 | 1 |
| Business Miles | yes | partly | 3 | 5 |
| Price List | yes | yes | 1 | 2 |
| Notes from Speech | yes | yes | 0 | 0 |
| Audio Editor | yes | yes | 0 | 0 |

## BUGS, worst first (for the fixer)

Severity: A blocks the job or loses the person's work, B wrong result, C annoying, D small.

| # | Sev | Where | What happens | Evidence | Cause in code | Good fix | Fixed in |
|---|---|---|---|---|---|---|---|
| 1 | A | Sharing or picking several files (owner's report) | Only Open, Share, and a list of names. No tool takes the set. Names are numbers (1000000021.jpg), no thumbnails, so they can't be told apart. | SEEN auditB-01/003 | power/FileOptionsScreen.kt `ManyFiles` | Offer the tools that take several (one PDF, expense sheet, collage, zip, shrink all, join PDFs, join recordings), and run them on all. Thumbnails. | fixed: 9e5cafc5 (SeveralFilesOnDeviceTest, PickersTest) |
| 2 | A | One shared or picked file: most tools missing | A PDF is offered 5 ready-made flows and **none** of Sign, Fill, Black out, Mark up, Organize, Convert, Lock, Searchable. A photo isn't offered Collage, Meme, Face Emoji, Sticker Maker, Photo studio, Receipts, Split the Bill. A video isn't offered Edit, Video Studio, GIF maker, Reel. Only sound gets its tools. | SEEN auditB-01/005 to 012 | builder/BuilderScreen.kt:84 lists only `ChainOffers.forKind`; `OpenInAudioTool` is the only bridge to real tools | List the real tools for that kind first, handed the file, as the iPhone file page does. | fixed: 61da02a7 (SeveralFilesOnDeviceTest oneFileOffersEveryTool, onePdfOffersEveryTool) |
| 3 | A | Business tab | Settings promises "Adds a Business tab to Home". The section is made with **no tools** (`emptyList()`), and the job list nobody shows. Invoices, miles and price list can then only be found by searching. | SEEN auditB-09/009, 011: nothing new on Home, a Business shelf with "0". CODE ui/HomeShelves.kt `val business = Shelf("business", …, emptyList())`; `businessJobs` has no caller in ui | Same | Show `businessJobs` in All helpers and on Home, as iPhone BuilderView.swift:1543 and 1653. | fixed: 61da02a7 (HomeBusinessTabTest) |
| 4 | A | Sticker Maker, Put Me In… | Neither ever worked on this phone, for a clear portrait and a clear cat, in two tries 25 minutes apart. Sticker says "Couldn't find a person, pet or thing"; Put Me In says it needs a download. Same engine, two reasons, so one is untrue. No Try again. In Put Me In the scenes stay tappable and do nothing. | SEEN auditA-02/023 to 030, auditA-05/011 to 020. UNSURE if a real phone gets the download | sticker/StickerMakerScreen.kt `cut` treats an engine failure as "nothing found"; scenes/ScenesScreen.kt:100 any error = "needs a download" | Tell "not downloaded", "failed" and "nothing found" apart; show the download with progress; Try again; a bundled fallback cut-out. | fix-b: people cut out by the finder inside Tenzy; the download is waited for, with progress and Try again; pets roughly without it |
| 5 | A | "Have a look first" (before share or save, used by many tools) | The page behind shows through, so titles and tables lie on top of each other and can't be read, and **Save and Share sit under the phone's buttons**. | SEEN auditA-06/009 | tools/LookFirst.kt:62 paints `colorScheme.background`, which Theme.kt:362 makes transparent in Aurora, the default theme; the dialog also doesn't get the bottom inset | Paint a solid theme colour; measure insets inside the dialog. | fixed: 32691577, bcb38deb, e7078118 (SolidDialog; SeveralFilesOnDeviceTest looks at what shows through) |
| 6 | A | Settings: Rate Tenzy, Send feedback, links | With no app on the phone to open the link, **Tenzy closes** ("Tenzy hit a snag last time" at the next start). Seen on Rate Tenzy; the same unguarded call is behind feedback (no mail app) and the web links. | SEEN auditA-07/023, 024 (Rate); CODE for the others | ui/SettingsScreen.kt:107, 132, 143, 147, 152, 167, 181, 185: `startActivity` with nothing around it | One safe opener that says "No app here can open this" and offers Copy. | fixed: 61da02a7 (OutsideTest) |
| 7 | A | Shared or picked files, when Android closes Tenzy in the background | Coming back shows "Nothing came through from that app": the photos chosen are gone. | SEEN auditA-07/019, 020 | power/FileOptionsScreen.kt `FileArrivals` lives in memory only; so does `filepage/{i}` | Copy what arrives into the app's own folder and keep the list on disk, as the iPhone's shared folder does. | fixed: 61da02a7 (SeveralFilesOnDeviceTest pickedFilesComeBackAfterThePhoneClosesTenzy) |
| 8 | A | Voice → Notes: a recording not saved by hand | Press Back while recording, or close the app before tapping Save note, and the recording is gone. Nothing warns. | SEEN auditB-08/015, 016 (Back), auditB-06/003 to 005 (restart) | power/VoiceToolScreen.kt:275 records into the cache and keeps no trace of it | Keep it as a note as soon as it stops; Undo to throw away. | fix-b: kept as a note on Stop, Back and leaving, in every recording tool |
| 9 | A | Opening an Excel file, Tenzy's own sheets included | Only the words are ever shown, never the numbers or the table; many sheets show "no readable text found in this document". A small budget sheet with six numbers opened empty. Tenzy's own expense sheet is written the way that shows nothing. | SEEN auditD-01/034; CODE | power/FileViewerEngine.kt:678 reads only `xl/sharedStrings.xml`; Tenzy's writer (scancsv/DataGrab.kt:147) puts words in the cells instead | A table view of the cells. builder/BuilderInputs.kt:190 `sheetText` already reads them. | fixed: 32691577 (table view of a sheet, plain test) |
| 10 | B | Expense sheet, "Read a receipt", Split the Bill, Subscriptions, Receipts, autorun receipts, Price Check | Words are taken column by column, so names and prices come apart. The app's own sample receipt (total 14.82, tax 1.10) gives an expense row with **total 1.10** and items with **no prices**. Subscriptions reads "Spotify $15.49" from a statement that says Netflix 15.49, Spotify 11.99, and misses Netflix, Hulu, Adobe and Planet Fitness. Split the Bill finds no items on a clear receipt. | SEEN auditC-01 (receipt and expense-sheet jobs), auditC-02/001, auditA-05/036, 041 | ML Kit `.text` used as is: tools/builder/ChainRunner.kt:166, billsplit/BillSplitScreen.kt `read`, subfinder/SubFinderScreen.kt:79, receipts/ReceiptKeeperScreen.kt:120, autoruns/PaperFinds.kt:117, sorted/SortedScreen.kt:80, power/PriceCheckToolScreen.kt:71 | The app already has the cure: `rowsText()` in scancsv/ScanCsvScreen.kt:80 (joins pieces on the same line). Use one shared reader everywhere a photo becomes text. | fixed: fix-b for Subscriptions, Price Check, Scam Check, Terms, See & Read (ToolsBTest, ToolsBOnDeviceTest); cb783d0e and 0da9e63f for receipts and bills |
| 11 | B | Autorun "New receipts into my expense sheet" | 4 receipts found, all 4 shop names wrong: "HOT DOG" (Portillo's), "USB-C CABLE" (Best Buy), "BANANAS" (Jewel-Osco), "Store 1905 Plainfield IL" (Home Depot). A **bank statement** ($263.90) and a **restaurant menu** ($104.00) are offered as receipts, already ticked. | SEEN auditA-06/029, 030 | PaperFinds.kt:116 on, plus bug 10 | Shop = the top line of the paper by position; never a line that has a price beside it. Statements and menus (many dates / many prices, no TOTAL) are not receipts. Let the name be changed on this page. | fixed: 0da9e63f (receipt corpus tests) |
| 12 | B | Describe it | Of 40 plain jobs, 21 built something that doesn't do the job or said it couldn't; most of those keep the asked-for name without a warning. See the table below. "Put my receipts into one PDF" makes a tool with that name that reads text and makes no PDF. | SEEN auditC-01, auditC-02/001 | builder/Chain.kt:531 `ChainPlanner.rules` returns at the first word it knows | Port the iPhone's planner (every job named, in order; says what it can't do). | fixed: 24c8559d (PlannerAnswersTest) |
| 13 | B | Removing a reminder | Gone for good, nothing said, not in Recently deleted. | SEEN auditA-06/025, 026 | OwnReminders.kt:101 | Put it in the bin like the rest. | fixed: 4a534114 (code read, no test) |
| 14 | B | Home Inventory: taking a thing off the list | Deleted for good, photo too. | CODE inventory/HomeInventoryScreen.kt:112, HomeInventory.kt:73 | Same | Recently deleted (iPhone has it). | fix-b |
| 15 | B | Name My Audio | A recording with no date in it gets the album "Recordings · **January 1904**". | SEEN auditB-04/038 | audio/AudioTagsScreen.kt:82 | Ignore dates before 1990, use the file's own. | fix-b |
| 16 | B | See & Read, reading a letter | Lines read in the wrong order: "Your water bill of / Pay online or by / a $15 late fee. / $84.20 is due on January 12". Read aloud, that's a wrong letter. | SEEN auditB-05/002 | seeread/SeeReadScreen.kt, lens/LensScreen.kt:79: ML Kit `.text`, as in bug 10 | The shared row reader. | fix-b |
| 17 | B | What Am I Agreeing To? | "We can change prices at any time" in the pasted text is not mentioned in the explanation, though it's the sentence people most need. | SEEN auditB-06/020 to 023; CODE: no rule for prices in tools/terms | terms/ has no such rule | Add a price-change rule. | fix-b |
| 18 | B | "Sum up a PDF in 5 sentences" | A one-page lease comes back almost whole, 12 lines with headings, account number and email address, as its "summary". | SEEN auditD-01/014 | Lines without a full stop are counted as one sentence | Split on lines too; leave out headings and numbers. | fixed: fix-b the rule (VoiceText.sumUp), 4a534114 uses it (ToolsBTest) |
| 19 | B | "Read a receipt into your expenses" | Shows raw "Item,Price" text: the address, date, "VISA **** 4821" and "THANK YOU" are listed as things bought, all with no price. It isn't put in any sheet, whatever the name says. The total is right here. | SEEN auditD-01/005, 006 | tools/power/CaptureEngine.kt:320, and the order of the words | Fix the reading; drop lines that aren't items; show a table; add it to the sheet. | open in part, shared: fix-b leaves out lines that aren't goods (ToolsBTest); the job still puts nothing in a sheet although its name says so (builder/Chain.kt, NEEDS-SHARED-B) |
| 20 | C | The whole phone, once Tenzy is installed | Tapping a date on the phone's home screen now asks "Open with: Tenzy or Calendar"; opening a folder asks "Tenzy or Files". Tenzy claims every content link, not only files. | SEEN auditA-06/033, auditC-02/017, auditD-03/002 (the date opened "File options, 1798029853037, Unknown binary") | AndroidManifest.xml: VIEW filter with scheme `content` and no type, plus `*/*` | Drop the filter without a type; list real file types; never `vnd.android.cursor.*` or `vnd.android.document/directory`. | fixed: 61da02a7 (code read: the manifest lists real file types only) |
| 21 | C | Back in Build your own, ready-made tools and the share page | Back (and the X) from a finished result goes straight Home: the result page, the tool list and anything half built are gone. | SEEN auditC-02/008, auditC-03/011 | No BackHandler in builder/BuilderScreen.kt for `editing`, `running`, `showMine`, `showTemplates`, `given…` | BackHandler per level; ask before dropping an unsaved tool. | fixed: 24c8559d (code read: Back goes up one level) |
| 22 | C | Several photos through one tool | Each result is shown only as "123 characters" or "45 KB"; the words are never shown. When one fails, its "Photo 1" label vanishes and the card grows into a big empty box. | CODE BuilderScreen.kt `BatchItem.of`; SEEN auditC-02/006 | Same | Show each result, openable; put the note under the name. | fixed: 9e5cafc5, 32691577 (code read) |
| 23 | C | Reminder alert | Tapping "Call Mum" opens **Build your own**. | SEEN auditA-04/029, 030 | builder/OwnReminders.kt:126 default route | Open My stuff at that reminder. | fixed: 4a534114 (code read: an alert opens My stuff) |
| 24 | C | Bottom of every tab (owner's report) | Dead strip above the tab bar; twice as high on Settings. All helpers doesn't fit and its last row is cut. | SEEN auditA-01/006, 025 | ui/HomeScreen.kt: `NavBarSpace()` and then `navigationBarsPadding()` in the tab bar; SettingsScreen adds a third | Remove `NavBarSpace()` from both. | fixed: 9e5cafc5 (ShellOnDeviceTest, three buttons and gestures) |
| 25 | C | Smart autoruns, Receipts waiting | The last rows and their switches lie under the phone's own buttons. | SEEN auditA-04/024, auditA-06/029 | autoruns/AutorunsScreen.kt has no bottom inset | Pad the list's end. | fixed: 0da9e63f (PagesOnDeviceTest) |
| 26 | C | Buttons with two words side by side | Second line cut in half: "Photograph receipt", "Choose a photo of someone", "Send to accountant", "Measure from a photo", "Ruler on the screen". | SEEN auditA-05/016, 035; auditA-06/007; auditB-03/035 | ui/Theme.kt:385 fixed height, text free to wrap | `heightIn(min)`, centred, shorter words. | fixed: 0da9e63f (PagesOnDeviceTest) |
| 27 | C | Comic Strip | The preview draws the comic at half size in the corner of a mostly white page; the finished picture is different. A person's head is cut off in the first panel. | SEEN auditA-02/019, 021; auditA-05/022 | comic/ComicScreen.kt: `render(…, f.w / 2, f.h / 2)` shown without filling its frame; no face-aware crop | Fill the frame; crop around faces, as Collage does. | fix-b, and speech bubbles leave the face free |
| 28 | C | Face Emoji | The emoji is cut off square on its right and lower edge while editing. | SEEN auditA-05/008 | faceemoji/FaceEmojiScreen.kt, face overlay | Let the text measure freely. | fix-b |
| 29 | C | Largest text size | Home's "Save spot" and "Add" shrink to a green line; Settings' Pro card becomes a huge empty box with only "Manage"; Find My Phone's switches run off the edge; Build shows "My", "Templa". | SEEN auditC-03/013, 019, 020, 033 | Fixed heights in ui/HomeTabsScreen.kt `TodayCard`, `LovedTile`; unweighted text in SettingsScreen | Heights that grow. | fixed: 0da9e63f, b5f7848e (PagesOnDeviceTest bigText at 1.3, pictures looked at; Android 14's larger sizes not tried; "Medicines" breaks in two on Home) |
| 30 | C | Welcome's "What do you want help with?" | Six of the seven choices do nothing: Home no longer has the tabs they pick. | CODE ui/OnboardingScreen.kt:85 writes TAB_KEY; HomeTabsScreen.kt:346 reads it and never shows it | Same | Use the choices to order Home, or drop the question. | fixed: 4a534114 (code read) |
| 31 | C | Pages with a two-line title | The lines overlap ("What to do with this photo"). | SEEN auditB-01/005 | ui/Theme.kt:518, 28 sp with the default line height | Set lineHeight. | fixed: 32691577 (code read) |
| 32 | C | Phone's own buttons | Dark grey on dark blue, almost invisible, on every page; white bar on the paywall. | SEEN every sheet | `enableEdgeToEdge()` follows the phone's light mode, not the app's theme | Pass dark bar styles for dark themes. | fixed: b5f7848e (PagesOnDeviceTest lightTheme) |
| 33 | C | Reminder set in My stuff | Nothing visible happens: the confirmation is below the fold and the cursor stays in the box. | SEEN auditA-04/028 | MyStuffScreen.kt | Scroll to it, close the keyboard. | fixed: 4a534114 (code read: the card scrolls into view, the keyboard goes) |
| 34 | C | Errors and "is ready" lines | Red and dark green on dark blue, about 3:1 contrast, below the 4.5:1 needed. | SEEN auditA-02/021, 023 | Theme.kt:100, 101 | Lighter tones for dark themes. | fixed: 4a534114 (code read) |
| 35 | C | A file Tenzy may not read | Called "Unknown binary · unknown size" and "Ask us to support this file type". | SEEN auditB-01/014 (xlsx, zip, csv, txt sent without a permission) | FileOptionsScreen.kt | Say it couldn't be opened and to share it again. | fixed: 61da02a7 (code read) |
| 36 | C | Meeting Notes | Every failure of the phone's speech engine is told as "No speech was found in this recording". | SEEN auditB-04/050 (clear speech; the emulator has no working engine), CODE MeetingNotesScreen.kt:65, FileTranscriber.kt returns null for every error | Same | Pass the reason on. | fix-b: says what stopped it |
| 37 | C | Languages (Spanish checked) | Half English: share and file page titles, every ready-made name and step, Build's tiles, Translate's tabs, languages and phrases, Scam Check's examples, the descriptions of Voice, Translate, Safety and File Viewer, paywall lines. Screen readers get English button names always. "Añadir" is cut in half on Home. | SEEN auditC-04/001 to 015 | Strings not passed through `I18n.t`; ui/Theme.kt `HPrimaryButton` sets `contentDescription = text` untranslated | Pass all through `t`; a check that fails on a string with no translation; let Home's buttons grow. | fixed: f92cfaf5 (EveryWordTranslatedTest: every sentence, tool and step in all nine; screen readers get the translated button name) |
| 38 | C | File Opener | Pick a file and a second page ("File options") asks to tap Open again. For a CSV it offers "Share my contact as a QR code" and "Send where I am", nothing for a table. | SEEN auditB-05/007 to 010 | power/FileOptionsScreen.kt | Open it at once; offer table jobs for tables. | fixed: 4a534114 (code read: a sheet, a letter or a zip opens at once) |
| 39 | C | Business Miles, "Send spreadsheet" | Sends a .csv, not a spreadsheet; the table before sending says "scroll sideways for more columns". | SEEN auditA-06/009 | business/MileageScreen.kt | A real .xlsx (the app already writes them for the expense sheet) and rows that fit the page. | fix-b: a real .xlsx |
| 40 | C | Search | "remove background" lists Sticker and "Clean up a recording" before the background tool; "fix blurry photo" gives Hide faces, Quick buttons and Copy a table; a reminder sentence lists 9 tools that have nothing to do with it. | SEEN auditA-04/031, 036; auditA-07/021 | Search scoring matches single words anywhere | Score the tool's own keywords first; hide weak matches when there is a strong one. | open in part, shared: 4a534114 and e60f8244 put the photo tool first for "remove background" and "fix blurry photo" (looked up in a plain test); "remind me to call Mum at 6" still lists 7 tools that have nothing to do with it (ui/MeaningSearch.kt) |
| 41 | C | Midnight look | White words on bright cyan buttons, hard to read. | SEEN auditC-04/020 to 023 | ui/Theme.kt, Midnight `onPrimary` | Dark words on that button. | fixed: 4a534114 (code read: Midnight's words on a button are dark) |
| 42 | C | Long audio jobs (Convert, Compress, Join, Name, Meeting Notes, Change a Voice) | No Stop once it's working. | SEEN auditB-04/004; CODE: no Stop or Cancel in those screens | audio/AudioJobs.kt | A Stop beside the bar. | fix-b: Stop in every sound tool |
| 43 | C | More than 20 photos in a ready-made tool | Only 20 are taken, nothing is said. | CODE | builder/BuilderScreen.kt:940 `uris.take(20)` | Say "20 at a time, 14 more to go" and carry on. | fixed: 61da02a7 (code read) |
| 44 | C | Opening a shared tool link | The tool is added at once, unseen, again each time the link is opened. | CODE | MainActivity.kt `importTool` | Show it first with Add and Not now, as the iPhone does. | fixed: 61da02a7 (code read) |
| 45 | C | Scam Check | After "Check it" the page looks unchanged: the verdict is below the fold, under three more buttons, also after "Scan a screenshot". | SEEN auditB-06/015, 019 | power/SafetyToolScreen.kt | Scroll to the verdict; check a screenshot at once. | fix-b |
| 46 | C | Drop-down lists | See-through: the names lie on top of the page's own words (Translate's languages; the same component is used for menus in Invoices, Price List, Vault, Contacts, Build and Fill a Form). | SEEN auditB-08/007 (Translate); CODE for the others | Aurora's surface colours are part transparent (ui/Theme.kt:316) | A solid colour for menus. | fix-b in Translate, Invoices, Price List, Vault, Contacts; Build and Fill a Form: shared parts |
| 47 | C | Translate, a photo | The new words are tiny on black strips, the old ones stick out beside them, and headings are run together with dishes. The language isn't recognised: an Italian menu is read "from English" and comes back nearly unchanged, with no hint. | SEEN auditB-08/008, 009 | power/TranslateToolScreen.kt | Find the language; paint over the whole old line; one line at a time. | fix-b: own language found, each line in its place, the paper's own colour |
| 48 | C | Business card to contact | The email address on the card is left out, and the result is shown as code ("BEGIN:VCARD"), "0 KB". | SEEN auditD-01/012 | Card reading; result view for .vcf | Read it as iPhone does; show a contact card with Add to contacts. | fixed: fix-b the email address; 4a534114 shows it as a contact card with Add to contacts (code read) |
| 49 | C | Results of ready-made tools | All files are called "Tenzy-result". Three receipts give three rows "0 KB · CSV", and nothing says they went into this month's sheet. | SEEN auditD-01/010, 025 | builder/TextTidy.kt:162; BuilderScreen.kt | Name from the job and date; "Added to Expenses December", with a button to open it. | fixed: 32691577 (code read) |
| 50 | C | A note (.txt) in File Opener | Long lines run off the side, with line numbers as in code. | SEEN auditD-01/040 | power/FileViewer screen | Wrap plain text. | fixed: 61da02a7 (code read) |
| 51 | D | Counts | "1 rooms", "1 drives", "1 items", "42.5000 mi". | SEEN auditA-03/029, auditA-06/007, 018 | | Plurals; one decimal. | fix-b for inventory and miles |
| 52 | D | Vault | Says deleted items are in "Settings › Recently deleted"; it's in My stuff. | SEEN auditA-06/015 | vault/VaultScreen.kt | Right place. | fix-b, also the note after every delete |
| 53 | D | Changing the phone's language | Read once when the app starts, so an open app keeps the old language. | CODE I18n.kt `load`, called only in HandyApp.kt:27 | | Reload on configuration change. | fixed: 4a534114 (code read) |
| 54 | D | Compress Audio | "High quality ≈ 434 KB" offered for a 422 KB file. | SEEN auditB-04/026 | | Hide levels that aren't smaller. | fix-b |
| 55 | D | Car Accident Kit | "Make the report" is grey and doesn't say what is missing. | SEEN | accident/AccidentKitScreen.kt | Say what is missing. | fix-b |
| 56 | D | Invoice PDF | A very large total runs over the word "Total". | SEEN | invoice PDF drawing | Shrink the number to fit. | fix-b |
| 57 | D | My stuff | Reminders are counted as "autorun on". | SEEN | ui/MyStuffScreen.kt | Own word and count. | fixed: 4a534114 (code read) |
| 58 | D | Two tools with one name | "See & Read" is the title of both the camera Lens page and the See & Read page. Page names differ from their tiles: Sleep sounds/Rest, Speedometer/GPS Dashboard, Is this a scam?/Safety, Voice. | SEEN | route titles | One name each, the tile's. | fixed: e60f8244 (everyToolHasItsOwnName: the page has its tile's name) |
| 59 | D | Where I Parked | Opened from Home with the old neon car, while GPS Dashboard has its own Find my car with another look. Two pages for one job. | SEEN auditB-06/038, 040 | routes for parking | One page. | fix-b: one page, Where I Parked, opened from Home and from GPS Dashboard; a spot saved before is there (ToolsBOnDeviceTest parkingIsOnePageAndTheSavedSpotIsKept) |
| 60 | D | Collage from one photo | Gives the same photo with black bars, no word that it needs two. | SEEN auditD-01/007 | builder | Ask for another photo. | fixed: e60f8244 (code read: the builder asks for two); the Collage tool asks too (fix-b) |
| 61 | D | Names of steps | "Join PDFs into one: Keep some pages", "Photos into one collage: Strip location", "Send where I am: Tidy text" (offered for any text file). | SEEN auditD-01/007, 036, 044 | builder/Templates | Say what is done; offer only what fits. | fixed: 4a534114, e60f8244 (code read: collages, joined PDFs and Send where I am say what is done) |
| 62 | D | A table in File Opener | "3 rows, scroll sideways for more columns" for two rows that fit. | SEEN auditD-01/037 | power/FileViewer screen | Count without the heading; show the hint only when it's true. | fixed: 61da02a7 (code read) |
| 63 | D | An alert or shortcut that points to a page this version doesn't have | Tenzy closes. Made to happen with a wrong page name; a person could meet it from an old shortcut after an update. | SEEN auditD-03 log | MainActivity.kt:175 and the `openTool` above it call `navigate` with nothing around it | Go Home when the page isn't there. | fixed: 61da02a7 (code read) |

### Pickers that take one item (owner's report), all of them in this group
CODE: Build your own Photo, Video, Audio, PDF and File tiles (BuilderScreen.kt:177, 178), ready-made video and recording tools (1072, 1075), Face Emoji, Meme, Put Me In, Color Vision, Fix It, Can I Park, Split the Bill, See & Read and its PDF, Price Check, Translate photo, Scam Check, Vault, contact photo, Trim, Ringtone, Cleanup, Compress, Name My Audio, Meeting Notes, Change a Voice. The iPhone takes several and keeps the rest in line ("2 of 5").

## Tool by tool: what works, and what the iPhone has that Android doesn't

GAP rows are CODE unless said: iPhone from docs/TOOL-UPGRADES.md and the Swift source, Android by searching that tool's source for the feature. "Kind" is GAP or LOOKS; bugs are in the list above.

### The shell

| Page | Kind | How bad | Finding | Good fix |
|---|---|---|---|---|
| Home | GAP | blocks the job | Business tools aren't on Home after turning the switch on (bug list) | Port the iPhone's Business tab |
| Home | LOOKS | annoying | The app's icon is the old blue "t"; the mark inside the app is another picture again. iPhone: lime lightning T. SEEN auditC-04/033 | The iPhone's icon everywhere |
| Home | LOOKS | small | Same car picture for Find my car and Speedometer; same picture for Free up space and Shrink videos; "Save spot" laps over the picture. SEEN auditC-04/036 | Own art; more room |
| All helpers | LOOKS | small | Rows not in line (44 and 38 dp pictures), counts cut off. SEEN auditA-01 | One picture size |
| Share sheet | GAP | blocks the job | iPhone does the job inside the sheet (shrink, silent, sound only, words out, several into one PDF or sheet). Android only opens Tenzy | At least: jobs at the top of the page it opens |
| File pages | GAP | blocks the job | iPhone lists the real tools for the file; Android ready-made ones only (bug list) | Same list as iPhone |
| Every picker | GAP | annoying | iPhone takes several and keeps the rest in line, "2 of 5" | Shared picker |
| Build your own | GAP | annoying | No "only if" rules, no Show it once, no "This isn't right", no try on your own files, no carry-on from here | Port |
| My stuff | GAP | annoying | No "Ask your stuff" | Port |
| Settings | GAP | annoying | No Language choice, no Alerts page, no Help and how-tos, no "Looks after your phone", no own Permissions page | Port |
| Smart autoruns | GAP | annoying | Names found on receipts can't be corrected before adding | Editable row |
| Home Screen | GAP | annoying | No widgets (iPhone: Next up, My Tools, Quick Tools, sticker) and no shortcuts on a long press of the icon. SEEN auditC-04/041 | Glance widgets; static and own-tool shortcuts |
| Notifications | GAP | annoying | No progress alert for long jobs with time left, as iPhone's Lock Screen | A progress notification |
| Notifications | LOOKS | small | The small picture is three plain lines, not Tenzy's | Own icon |
| Welcome | LOOKS | annoying | Pictures of tools the app no longer has (clipboard, alarm, screenshot). SEEN auditA-01 | New pictures |
| Themes | LOOKS | small | Outside Aurora the tool pages use another layout with no art. SEEN auditC-04/031, 034 | One layout |
| First pages of tools | LOOKS | annoying | The same description twice, and the header card still takes a third of the page after a file is picked. SEEN auditB-05/013 to 015 | Fold the header once something is picked |
| Words | LOOKS | small | British and American spelling mixed (colour/Color, licence). SEEN auditB-05/004 | American in English |

### The tools

| Tool | On device | Works | What was done and seen | GAP vs iPhone | LOOKS |
|---|---|---|---|---|---|
| Collage | yes | yes | 4 photos, layout, save, share | Put a removed photo back; says how many didn't load | |
| Face Emoji | yes | partly | Found the face, saved | Several photos; undo | Emoji cut off while editing |
| Meme Maker | yes | yes | Made and saved | Several photos | |
| Put Me In… | yes | no | Cut-out never ran | Make it move | Scenes tappable and dead |
| Comic Strip | yes | partly | Made and saved | A drawn look per panel | Preview half size |
| Sticker Maker | yes | no | "Couldn't find a person, pet or thing" on clear photos | | |
| Audio Convert | yes | yes | song.mp3 made into M4A, WAV and OGG, saved (auditE-01/001 to 006); two files picked at once | FLAC out; Stop | |
| Compress Audio | yes | partly | Works; offers a "smaller" file that is bigger | Stop | |
| Ringtone | yes | yes | Cut and saved | | |
| Trim & Fade | yes | yes | Cut and saved | Cut a piece out of the middle | |
| Join & Speed | yes | yes | Two files joined, saved, shared (auditB-07) | Same loudness; one song fading into the next | |
| Name My Audio | yes | partly | Saved; wrong 1904 album | Many files at once | |
| Audio Cleanup | yes | yes | Cleaned and played | | |
| Meeting Notes | yes | not here | Emulator has no speech engine; message untrue | Pick the spoken language, translate, to-dos into reminders; Stop | |
| Change a Voice | yes | yes | Effect played | | |
| Translate | yes | partly | Typed English to Spanish right, pack downloaded with progress and Cancel. Photo translated, poorly (auditB-06, auditB-08) | | Live camera | English tabs in other languages |
| Voice → Notes | yes | partly | Recorded, clock runs. Unsaved recording lost. No speech engine here, so no words | | Languages the phone can do; translate the words | Old neon picture |
| Scam Check | yes | yes | Fake parcel text and its screenshot judged right with reasons (auditB-06/016) | | Several photos | Old neon picture |
| Contacts | yes | yes | Made-up people: search, missing details, one duplicate found, contact page (auditB-06/024 to 033). Merged two into one (auditB-08/014) | | Big gap in the contact window; 20 counters before any person |
| Flashlight+ | yes | page only | Emulator has no light | | |
| Find My Phone | yes | yes | On, notification, off. Whistle not heard here | | |
| Fix It | yes | page only | Page and photo step | | Plain coloured squares |
| What Am I Agreeing To? | yes | partly | Pasted terms explained well; misses the price change | | | No art |
| Subscriptions | yes | no | Wrong prices beside names, four of six missed | | No art |
| Can I Park Here? | yes | yes | Rules read right from a made-up sign | Several signs | No art |
| Split the Bill | yes | no | No items from a clear receipt, and no way to type them | Type in, add and change items; one group message | No art |
| Car Accident Kit | yes | partly | Report made | New and earlier reports; send as text; try smaller photos when it fails | No art |
| Home Inventory | yes | partly | Rooms, items, PDF. Delete is final | Spreadsheet; put back | "1 rooms"; no art |
| Measure | yes | page only | No AR on the emulator; ruler opens | | Two buttons cut |
| GPS Dashboard | yes | yes | Position, dashboard and meter page. Driving not possible here | | | Named Speedometer on its tile |
| Audio Lab | yes | partly | Tuner page, tone | 5 tunings against 13 | |
| Sleep Sounds | yes | yes | Sound and timer. Night recording: see below | | Icons too faint |
| See & Read | yes | partly | Letter read in the wrong order | Freeze and people described need a phone | |
| Color Vision | yes | yes | Corrected photo and compare | Live camera | |
| File Opener | yes | partly | PDF, zip and csv open; Excel doesn't; two taps | | |
| Price Check | yes | partly | Reads labels column by column | Allergens; the cart kept | |
| Vault | yes | yes | PIN, added, relocked, survives restart | | |
| Invoices & Quotes | yes | yes | Made, PDF, shared, paid, survives restart; a half-typed one is kept (auditB-05/025) | Logo | |
| Business Miles | yes | partly | Drives added; .csv out | Kilometres, own rate, change a drive, pick the year, road miles between places | "42.5000 mi" |
| Price List | yes | yes | PDF made and shared | Read from a photo; put a deleted line back | |
| Notes from Speech | yes | yes | Leads to its tools | | |
| Audio Editor | yes | yes | Leads to its tools | | |

## The iPhone's extras in these tools: done, or why Android can't (fix-b)

| Tool | On the iPhone | On Android now | Shown by |
|---|---|---|---|
| Business Miles | Kilometres, your own rate, the year picked, a drive changed by a tap | Done, same words. Kilometres with no rate of your own show no estimate | milesCanBeKilometresAtYourOwnRate, kilometresAreKeptAsTyped |
| Business Miles | "Work out the miles" by road between two places | Not done. Apple gives every app free road distances; Android has nothing like it on the phone. Google's or anyone else's needs a paid key and would send both addresses to a server. A straight line would be shorter than the drive, so it isn't offered | |
| Business Miles | Drives the phone noticed | Not done. It needs location in the background, which was taken out for Google Play on 18 Dec | |
| Invoices & Quotes | Your logo on every page | Done, same size and place | theInvoiceCarriesYourLogo |
| Audio Lab | 13 tunings | Done. A bass's low E (41 Hz) was below what the tuner listened for; now it hears down to 35. The iPhone still starts at 50 | everyInstrumentTheIPhoneTunes, aBassGuitarsLowEIsHeard |
| Meeting Notes | To-dos into Reminders, with who and when | Done, into Tenzy's own reminders in My stuff. Every reminder there has a time, so one with no day said is set for tomorrow at 9:00, and each time is shown | aMeetingsToDosBecomeReminders |
| Meeting Notes, Voice | Pick the spoken language; translate the words | Done on Android 13 and newer. Older Android can't tell an app which languages it knows, so the choice isn't there | theSpokenLanguageIsPickedAndUsed |
| Name My Audio | Many files named in one list | Done | severalRecordingsAreNamedInOneList |
| Name My Audio | Songs recognised (Shazam) | Can't: Shazam's free reader is Apple's; on Android it needs a paid service and sends the sound away | |
| Split the Bill | Type items in; one message for the table | Already there (ac39fed8) | |
| Car Accident Kit | Kept as you go, new report, the last one back, sent as text, smaller photos when the phone is full | Done | theAccidentReportIsKeptAndTheLastOneComesBack, aNearlyFullPhoneStillGetsTheFacts |
| Home Inventory | Share as a spreadsheet | Done | theCartIsStillThereAndTheInventoryIsASheet |
| Collage | Put a photo back; says how many didn't open | Done, and one photo alone is told it needs two | aPhotoTakenOutOfACollageGoesBack |
| Put Me In | Make it move | Done: the picture opens in Animate | someonePutInAScene |
| Contacts, Vault, Invoices, Price List | Lists that drop down | Bug 46: looked at in pictures and measured, one plain colour behind each | theListsInInvoicesAndThePriceListAreSolid, theListInTheVaultIsSolid, theListsInContactsAreSolid |
| Price Check | The cart is kept; how many; tax; start over and back | Done | theCartIsStillThereAndTheInventoryIsASheet |
| Price Check | Allergens on a label | In the build with the health tools only, on purpose (Google's rules for health apps) | |
| Price List | From a photo of a list or menu | Done, checked before anything is added | aPhotoOfAPriceListIsTypedIn, PriceReadTest |
| Color Vision | Live through the camera | Done, with the name of the colour in the ring | theCameraShowsColoursPutRight |
| Comic Strip | A drawn character in each panel | Can't: it is Apple's Image Playground. Google's picture maker for apps isn't on most phones, and any other would send photos to a server | |
| Put Me In | Drawn as an illustration by Apple | Can't, same reason; Android has its own drawn scenes and the cartoon look | |
| Translate | Live camera | Not a gap: the iPhone sends people to Capture for it | |
| Face Emoji | Undo | Not a gap: the iPhone has none | |
| Can I Park Here? | The whole stack of signs in one photo | The same | |

## What only a real phone can show (fix-b)

- The phone's own speech reader: that it hears people, in which languages, and that "one download" brings a language. The tests use a stand-in that answers with Android's own codes.
- Whether Android lets Tenzy finish the cut-out's download after someone leaves on a phone that freezes apps quickly (Android 14 and newer, Samsung). It asks to be kept awake; the test left the app on Android 11 only.
- Google's better cut-out arriving. On the Play Store emulator it is a matter of luck: in five runs the 20 MB came three times (68, 81 and 21 seconds), and twice Play services answered every request with its own internal error (8) for five to nine minutes, whether Tenzy stayed open or not. The emulator has no Google account; a real phone does, and may do better. Until it comes people keep the rough one, are told so, and the next photo asks again.
- The camera: Color Vision's live picture in real light, scanning a licence, a price board on a wall.
- The tuner with real instruments, the whistle in Find My Phone, the flashlight, speakers and water eject.
- Walking back to the car: the arrow, the distance, and the parking alert's time while the phone sleeps.
- Handing stickers to WhatsApp, and sending from Tenzy into the apps people really have.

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
| total of each receipt into my expense sheet | Right steps, wrong total (bug 10) | Steps yes, result no |
| rotate a pdf | Photo into a PDF | No |
| add page numbers to a pdf | Keep some pages | No |
| convert heic to jpg | Convert format, JPG | Yes |
| a funny sticker of my dog | Make a sticker | Yes (cut-out didn't run here) |
| compare prices of two cereals | "I could not tell" | No; Price Check is not offered |
| remind me to take out the trash every Tuesday at 7pm | Reminder, Tue 7:00 PM, with Test it and Undo (SEEN auditE-01/007) | Yes |
| black out names in a pdf | Photo into a PDF | No; Redact is not offered |
| order me a pizza | Nothing; the words vanish from the box | Fair, but it should say so |

## What could not be tested, and why

- Cut-outs (Sticker, Put Me In, remove background) never ran here: Google's cut-out part didn't load on the emulator. Whether a real phone gets it is UNSURE.
- Words from speech (Meeting Notes, Voice, voice memo flows): the emulator has no working speech engine.
- Light, whistle hearing, camera aiming, AR measuring, compass, driving: no such hardware here.
- Buying Pro, restoring, and the Play rating window: no store account.
- Printing, WhatsApp and other apps as the receiver; a real sideways turn (the test turned the phone, pages stayed upright).
- Other phones, older Android versions and gesture navigation.
- Night recording for a whole night; weekly and nightly autoruns at their own hour.
- Pictures, sound and video results were looked at on screenshots; sound was not listened to.

## Safety note

The release signing fallback in `android/app/build.gradle.kts` has passwords written in the code, and the repository is public. Move them to secrets and change them.

## How this was run

Scripts in `android/qa/audit/` drive the app by finger and by its own buttons. On this branch only, `.github/workflows/android-device.yml` has an extra job for them. Doubled text in some invoice, mileage and note screenshots came from the test's typing, not from the app.

## The cut-out on real phones

The fault was in the app, not in the emulator: Google's answer to "please install" only means "asked", and the tools ran at once, before anything had been downloaded, got nothing back and said nobody was in the photo. Any phone where the part isn't there yet does the same the first time. Now the part is also named in the manifest, so Play fetches it with the app.

On an emulator with the Play Store (Android 14) the first request got no answer for 50 seconds while Play services was waking up. Asked again, the 20 MB arrived in two seconds and Google cut out the test cat (run 51358503288). So the download works on a phone with the Play Store, and Tenzy now asks again after 15 quiet seconds. It has not been tried on a real phone. Tenzy works either way.
