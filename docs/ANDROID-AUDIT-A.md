# Android audit A

Tester A, 23 Dec 2026. App code of Android 1.0.24 (6541e16d), Pro opened the way the other device tests open it, health tools on. Emulator 1080x2400, three-button navigation, Android 14 and 11.

SEEN = watched on the emulator, with a screenshot or the file it made opened and read. CODE = read in the code, not watched. UNSURE = suspected. "Still in port" / "fixed in port" says what branch tenzy-android-port-24dec had at 3b470bd0; it was read, not run.

Papers, clips and photos are made up (android/qa/audit/make_fixtures.py). The scripts are in android/qa/audit/scripts. Pictures and files of each run are on the ci-logs branch under audit-a-(script).

## Summary

| Tool | Android page | Tested on device | Works | Bugs | Gaps | Looks |
|---|---|---|---|---|---|---|
| Every page (shared parts) | `shared` | yes | partly | 9 | 0 | 8 |
| Photo Studio | `media` | yes | partly | 10 | 2 | 0 |
| Privacy Scrubber | `scrubber` | yes | partly | 11 | 1 | 0 |
| Video | `video` | yes | mostly | 5 | 2 | 0 |
| Format Fixer | `converter` | yes | mostly | 1 | 0 | 2 |
| Fit Under a Limit | `fitit` | yes | mostly | 2 | 1 | 2 |
| Identify | `identify` | yes | mostly | 2 | 1 | 0 |
| Long Screenshot | `stitch` | yes | no | 4 | 2 | 1 |
| QR & Wi‑Fi | `codes, share` | yes | mostly | 3 | 0 | 2 |
| Pro Camera | `procam` | yes | mostly | 0 | 1 | 0 |
| Cleaner | `cleanup` | yes | partly | 8 | 0 | 1 |
| Shrink Videos | `shrinkvideos` | yes | mostly | 1 | 0 | 1 |
| Shrink Photos | `shrinkphotos` | yes | mostly | 0 | 0 | 3 |
| Free up space | `reclaim` | yes | mostly | 2 | 0 | 1 |
| Scan | `docs` | yes | partly | 9 | 1 | 3 |
| Data Grabber | `scancsv` | yes | partly | 5 | 0 | 0 |
| Redact | `pdfredact` | yes | mostly | 5 | 0 | 0 |
| Annotate | `pdfannotate` | yes | mostly | 3 | 0 | 0 |
| Convert | `pdfconvert` | yes | partly | 4 | 1 | 0 |
| Organize Pages | `pdfpages` | yes | mostly | 3 | 1 | 0 |
| Sign | `pdfsign` | yes | mostly | 2 | 0 | 1 |
| Protect | `pdfprotect` | yes | mostly | 1 | 0 | 1 |
| Make Searchable | `pdfsearchable` | yes | yes | 0 | 0 | 0 |
| Fill a Form | `pdfform` | yes | partly | 1 | 1 | 1 |
| Receipts & Bills | `sorted` | yes | partly | 4 | 0 | 1 |
| Search My Photos | `memory` | yes | mostly | 2 | 0 | 1 |
| Warranty & Receipts | `receipts` | yes | partly | 10 | 0 | 0 |
| Text Studio | `textstudio` | yes | partly | 3 | 0 | 0 |
| Think it through | `thinking` | yes | partly | 2 | 0 | 2 |
| Medicine Reminders | `medreminder` | yes | mostly | 2 | 0 | 1 |
| Price Watch | `pricewatch` | yes | partly | 1 | 0 | 1 |
| Photo to Checklist | `planner` | yes | partly | 3 | 1 | 0 |
| Morning Summary | `brief` | yes | mostly | 0 | 1 | 0 |
| Mood Diary | `daydiary` | yes | mostly | 1 | 0 | 0 |
| Plan My Day | `untangle` | yes | mostly | 1 | 0 | 0 |
| Menu Assistant | `menu` | yes | no | 1 | 0 | 0 |
| Business Cards | `cards` | yes | partly | 3 | 0 | 0 |
| Make a Zip | `zipmaker` | yes | yes | 1 | 0 | 1 |
| Video Studio | `videofx` | yes | mostly | 1 | 0 | 1 |
| Social Video | `post` | yes | no | 3 | 0 | 1 |
| Funny Moments | `funny` | yes | mostly | 1 | 0 | 1 |
| Beat Reel | `beatreel` | yes | mostly | 2 | 1 | 1 |
| Movie Trailer | `trailer` | yes | mostly | 2 | 0 | 0 |
| Animate | `animate` | yes | mostly | 1 | 0 | 1 |

Total: 135 bugs (8 blocks the job, 38 wrong result, 71 annoying, 18 small), 17 gaps against the iPhone, 39 looks.

Fixed so far: 135 of 135 bugs; still open: 0 blocks the job, 0 wrong result, 0 annoying, 0 small. A test named beside a fix is what holds it.

## Bugs, worst first

| # | How bad | Tool | Bug | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|---|
| 1 | blocks the job | Every page (shared parts) | Sharing or opening ONE file into Tenzy doesn't offer the tool for it. A PDF gets five ready-made jobs (shrink, join, sum up, translate, listen) and no Sign, Fill, Redact, Annotate, Organize, Convert, Protect or Searchable. A photo gets about 33 ready-made rows and no Photo Studio, Scrubber, Fit, Stitch, Cards, Menu, Planner, Bills or Warranty. A video gets no Video, Video Studio, Social Video, Funny or Reel. | SEEN | tools/builder/BuilderScreen.kt:84-111. The iPhone's list per kind is Engines/ToolHandoff.swift:52. | Put the real tools first, in the iPhone's order, then the ready-made ones. | port 61da02a7 · SeveralFilesOnDeviceTest |
| 2 | blocks the job | Long Screenshot | Up, Down and Remove beside each shot were pushed off the screen by full-width buttons, so shots couldn't be put in order. | SEEN | tools/power/StitchToolScreen.kt | Each button gets its share of the row. | fix-a 37982399 · StitchFitOnDeviceTest |
| 3 | blocks the job | Cleaner | Duplicate copies: Review opens with EVERY copy ticked, the one to keep too. One tap on "Move 5 to Trash" and Android's Allow took all three copies of one photo and both of another. None was left in the gallery. They can be brought back from the bin for 30 days. | SEEN | tools/power/CleanupToolScreen.kt:295. Still in port at 0da9e63f. | Open with "Keep best" already applied, and never let the last copy be ticked without asking. | fix-a 00741fb · CleanerKeepsOneOnDeviceTest, KeepOneTest · on 1.0.24 all 3 and all 2 copies went, only the single photo was left (OldCleanerOnDeviceTest, run 51415231061) |
| 4 | blocks the job | Convert | A PDF with a password shows "locked.pdf · 0 pages". "Turn into photos" then does nothing at all, and there is no way to pick another file except leaving. | SEEN | PdfConvertScreen.kt:167. Still in port. | Ask for the password, or say it's locked with a button to Protect, and always offer "Choose a different PDF". | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 5 | blocks the job | Think it through | "Plan a 3 day trip to Boston with two kids", "plan a birthday party" and "my landlord won't fix the heating, what do I do" all answer "This one needs an AI model" and nothing more. | SEEN | tools/thinking/ThinkBrain.kt:403. The iPhone always gives an answer. | Give a starter plan for trips, parties and disputes, never an empty page. | fix-a 154ad3b · ThinkBrainTest, WordsOnDeviceTest |
| 6 | blocks the job | Menu Assistant | A clear one-page menu was never read: after a minute "Reading this menu is taking too long", four times out of four, and nothing of what it had read was shown. | SEEN | tools/menu/MenuScreen.kt:98, the time limit; MenuOcr.kt reads the photo many times | Read once and show it, then improve; at the limit show what there is. | fix-a 154ad3b · PapersOnDeviceTest |
| 7 | blocks the job | Social Video | A tall clip that needs no change: "Ready for TikTok", then a box "Can't play this video". Posting, keeping and sharing use the same missing file (read, not watched). The app takes the photo picker's address for a file on disk, and there is no such file. This will happen on any phone. | SEEN | tools/postit/PostIt.kt:174 `out += File(cur.path)`. Still in port. | Copy the picked video into the app's cache first. | fix-a 6e74f2a · SocialVideoOnDeviceTest |
| 8 | blocks the job | Social Video | A normal wide 10-second video: "That couldn't be made from this video, try another", within seconds, and again on Try again. The cause is being looked at in the next run. | SEEN | tools/builder/VideoSteps.kt:131-142, called from tools/postit/PostIt.kt:168. The same clip was made tall in Video, which crops instead. | If the blurred edges fail, crop or add plain bars, and never end here. | fix-a 4a4deac · SocialVideoOnDeviceTest |
| 9 | wrong result | Every page (shared parts) | On that page the lines under the names are wrong: "Photos into one collage: Strip location", "Turn photos into a GIF: Strip location", "Join PDFs into one: Keep some pages", "Both sides of an ID: Add a watermark". | SEEN | tools/builder/BuilderScreen.kt, the ready-made list | Say what the job does. | port 61da02a7 · SeveralFilesOnDeviceTest shows the page; the lines were read |
| 10 | wrong result | Photo Studio | Redact's "Find numbers & emails" misses a card number written in groups of four (4111 1111 1111 1111) and leaves the area code of a phone number showing. It says "2 boxes" as if done. | SEEN | tools/power/MediaToolScreen.kt:128 and :382: each word is tested alone and needs five characters. Still in port. | Test the whole line, then box the words the match covers. | fix-a 7852c75 · PersonalTextTest, ReadFixesOnDeviceTest · failed on 1.0.24 on purpose (OldPrivacyOnDeviceTest, run 51394158963) |
| 11 | wrong result | Photo Studio | After Passport, the bottom "Save / Share" card stays while you use Product photo, Profile picture or Fix a photo. It still holds the passport sheet, so Save there gives the wrong picture. Two Save buttons are on the page, for two different pictures. | SEEN | tools/power/MediaToolScreen.kt:184 clearResult isn't called when the tab changes | Clear it on a tab change and keep one Save and Share. | fix-a 7852c75 · ReadFixesOnDeviceTest |
| 12 | wrong result | Photo Studio | "Find numbers & emails" left the edge of the first digit showing beside its black box. | SEEN | tools/power/MediaToolScreen.kt | A box a little wider than the reader's own. | fix-a · ReadFixesOnDeviceTest |
| 13 | wrong result | Privacy Scrubber | "Pixelate", the style it starts with, doesn't hide a face: the person is easy to recognise, and digits can nearly be read. The blocks are 12 dots wide whatever the photo's size, so a normal phone photo is hidden even less. | SEEN | tools/power/ScrubberEngine.kt:189-190. The iPhone uses 12 blocks across the whole face and starts with solid black (Engines Scrubber, ScrubView.swift:30). Still in port. | 12 blocks across, never dots; start with black bars. | fix-a 7852c75 · ScrubberBlocksTest, ReadFixesOnDeviceTest · on 1.0.24 a face finder still finds faces in the copy (same run) |
| 14 | wrong result | Privacy Scrubber | The switch "Strip location & metadata" does nothing. Off or on, the copy is the same. | CODE | ScrubberToolScreen.kt:99 and :236 are its only uses. Still in port. | Remove it and say the copy never carries location, as the iPhone does, or make it work. | fix-a 7852c75 |
| 15 | wrong result | Privacy Scrubber | A long clip: "it couldn't be looked through" on one phone, because the frame reader gives nothing more after one stumble. | SEEN | tools/power/ScrubberEngine.kt look() | Start a fresh reader and go on. | fix-a 80164dd1 · scrubvid script |
| 16 | wrong result | Privacy Scrubber | A face or word the finder loses for more than half a second (a turned head, a blurred word) is uncovered in between. | CODE | tools/power/ScrubberEngine.kt Seen.at | Cover it all the way between two sightings up to two seconds apart. | fix-a 235358e7 · ScrubberSeenTest, SafetyFixesOnDeviceTest |
| 17 | wrong result | Video | Shrink opens with 25 MB for a 15 MB clip and makes it bigger (20 MB). | SEEN | power/VideoHubScreen.kt, VideoMake.kt | A limit below its size; never bigger than it was. | fix-a a343acc1c and port 8d401fb43 · OneReaderOnDeviceTest |
| 18 | wrong result | Video | A full phone: "It may be protected or damaged". | SEEN | power/VideoHubScreen.kt failText and seven other pages | Say the phone is full. | fix-a a343acc1c (the rule is tested, a really full phone was not) |
| 19 | wrong result | Fit Under a Limit | After a photo, choose a PDF: contract.pdf (4 KB) says "Now 6.0 MB", the photo's size. | SEEN | tools/fitit/FitItScreen.kt:104-109 | Read the PDF's own size and wait for it. | fix-a 4a4deac · StitchFitOnDeviceTest |
| 20 | wrong result | Long Screenshot | Three chat screenshots picked in the right order came out as 2, 3, 1: the start of the chat is at the bottom. The page asks you to put them in order, then ignores it. It says "Joined in 2 places" although one join has nothing in common. | SEEN | tools/power/StitchEngine.kt:132 always reorders with inferOrder. Still in port. My screenshots have evenly spaced bubbles, which is harder than some chats. | Keep the person's order unless it clearly fails, and say which pair shares nothing, as the iPhone does. | fix-a 7852c75 · StitchEngineTest, StitchFitOnDeviceTest |
| 21 | wrong result | Long Screenshot | Three chat shots with a clock that moved on "don't share anything", and the shared messages come twice. | SEEN | power/StitchEngine.kt | A bar with something changing in it is still the bar; how alike is measured on what is drawn, not on the background. | fix-a 8fa17dab8 · StitchEngineTest, ReceiptsOnDeviceTest |
| 22 | wrong result | Cleaner | "Free 1 GB, the biggest first" takes from the same list, so it can bin every copy of a photo as well. | CODE | CleanupEngine.kt:49-50 | Leave one of each group out. | fix-a 00741fb · CleanerKeepsOneOnDeviceTest |
| 23 | wrong result | Cleaner | "Checked all 46 photos and 0 videos … tidy" with 3 videos on the phone: another page had asked for photos only, and Cleaner never asked for videos. | SEEN | tools/power/CleanupToolScreen.kt | Ask for videos too, or say they weren't checked. | fix-a 39e7b1cab (read, not run: taking a permission away ends the app) |
| 24 | wrong result | Cleaner | The same picture saved again, as a messenger does, isn't found: only bytes were compared. | SEEN | tools/spaceclean/SpaceCleanerEngine.kt | The iPhone's rule: same shape and every small patch equal; look-alikes never. | fix-a 39e7b1cab · SamePictureTest, CleanerKeepsOneOnDeviceTest |
| 25 | wrong result | Free up space | When the phone couldn't make or check a smaller film, the page said the copy "would have looked different". One frame the reader couldn't open was enough. | SEEN | tools/shrink/ShrinkEngine.kt worstVideoMatch | Fresh reader, the film's key frames, and the true reason in words. | fix-a d2ac9e586, d1cb2c1b3 · SpaceOnDeviceTest |
| 26 | wrong result | Scan | An electricity bill is called a Receipt, dated 15 Nov 2026 (the start of the period), and offered a warranty reminder instead of its due date. | SEEN | tools/power/CaptureToolScreen.kt, ReceiptRules.kt | Bills first: "amount due" and "due date" on the page make it a bill. | fix-a 119957e · PaperKindsTest, PapersOnDeviceTest |
| 27 | wrong result | Scan | Capture reads the wrong total off a clear receipt: 2.49 (the first item) where the receipt says TOTAL $28.36. "Save receipt + total" would file 2.49. | SEEN | ReceiptRules.kt:52-68: labels and amounts come back as two columns and are paired from the wrong end. The port branch changes this; it needs this receipt as a test. | Pair by where the words stand on the page, and check the items add up. | port, fix-a 119957e · PapersOnDeviceTest |
| 28 | wrong result | Scan | A clear receipt dated 12/14/2026 came back with no date, and would be filed under today; 12/14/26 was read as the year 26. | SEEN | CaptureEngine.kt parseDate, ReceiptVault.guessDate | Mend what the camera misreads in a day; read numbers by hand. | fix-a 235358e7 · PaperKindsTest, PapersOnDeviceTest |
| 29 | wrong result | Data Grabber | A plain table (item, quantity, price, total) is opened as a Receipt: quantities are joined to names ("Desk lamp 4") and the price column is lost. | SEEN | tools/scancsv, the choice of kind | Straight columns with a heading row are a table. | fix-a 119957e · PaperKindsTest, PapersOnDeviceTest |
| 30 | wrong result | Data Grabber | A business card gives the company "Brightwave Solar" as the person's name and loses "Maria Lopez". It goes into Contacts that way. | SEEN | tools/scancsv, shared with tools/cards (CardReader) | The line above the job title, or the one that matches the email, is the name. | fix-a 119957e · PaperKindsTest, ReadFixesOnDeviceTest |
| 31 | wrong result | Data Grabber | One cell that isn't read moves the rest of its row to the left; the clock becomes the heading; order numbers are added up. | SEEN | scancsv/ScanCsvScreen.kt | Each value by where it stands, a second look at a blank, clock and title left out. | fix-a 450f040f5 · TablePlacesTest, ReceiptsOnDeviceTest |
| 32 | wrong result | Convert | "Turn into text" ignores the pages you chose, and when a PDF mixes typed and scanned pages only the typed words come out. | CODE | tools/pdf/PdfConvertScreen.kt:198 and :66-67 | Use the chosen pages, and read the scanned ones too. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 33 | wrong result | Sign | "Use this signature" drops one in the middle of the page at once; then "Sign where it asks" adds the right ones and leaves the first behind, so the signed file has a stray signature over the page. | SEEN | tools/pdf/PdfSignScreen.kt | Take the untouched first one away when the lines are signed. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 34 | wrong result | Fill a Form | After "Fill & preview" the picture shows an EMPTY form: no text, no tick, no choice. The file itself is filled. Anyone would think it failed. | SEEN | tools/pdf/PdfCore.kt:71-77 draws the page with PdfRenderer, which leaves form answers out. | Draw it with pdfbox, or from a flattened copy. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 35 | wrong result | Receipts & Bills | An appointment letter for Jan 12 2027, 2:30 PM is given the date the letter was written (Dec 10 2026), then says "That moment has passed". | SEEN | tools/sorted/SortedEngine.kt:48 keyDate. It should take the next date still to come, so the appointment's own date was not recognised; the cause is not traced | Prefer a date with a time or near "appointment", "due", "on". | fix-a 119957e · PaperKindsTest, PapersOnDeviceTest |
| 36 | wrong result | Warranty & Receipts | A $784.28 receipt was read as 2210.24, and the claim pack prints that. | SEEN | tools/receipts, ReceiptRules.kt | Pair words and amounts by row (port does this; test with warranty.jpg). | port, fix-a 119957e · PapersOnDeviceTest |
| 37 | wrong result | Warranty & Receipts | "2 YEAR MANUFACTURER WARRANTY" is on the receipt, but "No warranty" is picked. | SEEN | tools/receipts/ReceiptKeeperScreen.kt | Read "N year" near "warranty" and "return within N days". | fix-a 119957e · PapersOnDeviceTest |
| 38 | wrong result | Warranty & Receipts | WRONG MONEY: ₹1,065.76 is filed as 65.76, ₹640.00 is read as 7640.00, a German 16,55 as 58.03, a blurred 186.38 as 3.25, none with a warning. | SEEN | receipts/ReceiptRules.kt; the reader gives F, 7, 1, { or * for ₹ and puts spaces inside amounts | Amounts as printed in every grouping; a sign taken off only when the sums say so; "Check this total" when nothing bears it out or the photo is too blurred; no total made up. | fix-a 450f040f5, 3cdd39660 · ReceiptWordsTest, ReceiptsOnDeviceTest, OneReaderOnDeviceTest |
| 39 | wrong result | Warranty & Receipts | 05/12/2026 on a rupee receipt becomes 12 May. | SEEN | receipts/ReceiptVault.kt, power/CaptureEngine.kt | The day first where the paper's country writes it so, else by the phone's region. | fix-a 450f040f5 · same tests |
| 40 | wrong result | Warranty & Receipts | A German receipt read perfectly is "not a receipt". | SEEN | power/CaptureEngine.kt classify | Total, tax and till words in all nine languages, and readers for Hindi, Japanese and Chinese. | fix-a 450f040f5 · same tests |
| 41 | wrong result | Warranty & Receipts | Split a bill lists the total and both tax lines as things people ate, in dollars for euros. | SEEN | billsplit/BillSplitScreen.kt | The same rules, the receipt's own money, tax already in the prices not added again. | fix-a 450f040f5, 39e7b1cab · ReceiptsOnDeviceTest |
| 42 | wrong result | Text Studio | "Make it shorter" dropped the request itself: "Can you send me the budget file by Friday?" went and only the background stayed. | SEEN | tools/textstudio/TextStudioScreen.kt:122, TextRules.kt | Never drop a question or a date. | fix-a 267c366 · TextRulesTest, WordsOnDeviceTest |
| 43 | wrong result | Price Watch | With no price found on the page it still starts to watch, and the test notice says "example.com is 0". | SEEN | tools/pricewatch | Say no price was found and ask for the number. | fix-a 267c366 · PriceWatchTest, ReadFixesOnDeviceTest |
| 44 | wrong result | Photo to Checklist | "Return library books by Dec 30" gets no date, and "Pick up Leo at 4pm" no time, so Today and This week stay empty after 10 things were added. Only weekday names, today and tomorrow are understood. | SEEN | tools/planner/BoardReader.kt:143-155 | Read month and day, 12/30 and times. | fix-a 8f31901 · BoardReaderTest, PapersOnDeviceTest |
| 45 | wrong result | Business Cards | The first card is saved as "Brightwave Solar", with no company and no "Maria Lopez". | SEEN | tools/cards, CardReader | As Data Grabber. | fix-a 119957e · PaperKindsTest, ReadFixesOnDeviceTest |
| 46 | wrong result | Business Cards | Three cards in one photo become one person: Brightwave Solar, Head of Sales, at Studio Nair. | SEEN | tools/cards | Split the photo by card, or say "one card per photo". | fix-a 119957e · CardsTogetherTest, PapersOnDeviceTest |
| 47 | annoying | Every page (shared parts) | On the shared-file page, tapping a job's name does nothing. Only the small word "Run" works, though the page says "Pick one. It runs right away". | SEEN | tools/builder/BuilderScreen.kt:100-109, the row has no tap of its own | Make the whole row tappable. | port 61da02a7 |
| 48 | annoying | Every page (shared parts) | That page doesn't show what was shared (no picture, no name), shows the same list whatever the photo is (receipt first for a photo of a person), and gives a damaged photo or a locked PDF the full list with no warning. | SEEN | tools/builder/BuilderScreen.kt:84-111 | Thumbnail and name at the top, order by what it is, and a plain word when it can't be read. | port 61da02a7 |
| 49 | annoying | Every page (shared parts) | Mood Diary's PIN, review and page dialogs are see-through in the same way as the preview, so the PIN page can't be read. | SEEN | ui/Theme.kt:362 makes the background clear on Aurora; used in DayDiaryScreen.kt:282-287 and 433-434, MonthlyReviewScreen.kt:239, VaultScreen.kt:383, FaceToFace.kt:47, ContactsTransferDialog.kt:95. Port says fixed (32691577), not run by me. | One shared dialog ground. | fix-a 2c0db239f · SweepOnDeviceTest (this report first said the port had fixed it; it had not) |
| 50 | annoying | Every page (shared parts) | The words beside a switch run under the switch: "A note at 8:00 with what's due that day", "My cards have a back side". | SEEN | ui/Theme.kt:556 | Give the words the space left over and let them wrap. | port 61da02a7 |
| 51 | annoying | Every page (shared parts) | The "Have a look first" preview is see-through: the page behind shows through it, so names, buttons and text lie on top of each other. Every tool that ends in this preview has it (Scan, Merge, Convert "Share all", Converter "See them all"). | SEEN | tools/LookFirst.kt:66 paints with colorScheme.background, which is clear on the Aurora theme. Still in port. | Paint AuroraGround (or Look.Navy) behind the dialog. | port (SolidDialog) |
| 52 | annoying | Every page (shared parts) | At the largest text size button labels are cut: "Pic", "Cam", "Vide", "Take a", "From", "Photogra", "Read a", "Scan cards with the", "Choose a photo or"; Share & Connect's main button shows a paperclip and no word at all. | SEEN | ui/Theme.kt:390 and :408, a fixed height and no line limit. | heightIn(min) instead of height, centred text, and let a row of buttons wrap to one per line at large text. | port 61da02a7 |
| 53 | annoying | Photo Studio | Result size and "Done" from the job before stay when the tab changes (Redact opens with "381 KB result" from Strip location; Product photo fails and still says "Done"). | SEEN | tools/power/MediaToolScreen.kt:184 | As above. | fix-a 7852c75 |
| 54 | annoying | Photo Studio | Photos can only be chosen one at a time, on every tab. | SEEN | MediaToolScreen.kt:210. Port: several, in line. | Several, with one shared result list. | port (one after another) |
| 55 | annoying | Photo Studio | Leave the page after a photo is done and come back: the photo and the result are gone, with no word about it. | SEEN | MediaToolScreen.kt:143-154 (kept only while a job runs) | Keep the last result until a new photo is chosen. | fix-a: the job goes on, and the result waits on the page and under Results in My stuff until it is saved or cleared. The iPhone's Photo Studio loses it too (StudioView.swift keeps it only in the view): an iPhone bug. · JobsKeepOnDeviceTest |
| 56 | annoying | Photo Studio | "Remove bg" and "Passport" need a part from Google Play that is fetched at first use. When it isn't there the page says "still downloading, give it a moment" even if nothing is downloading, and Passport quietly gives a plain crop. | CODE | tools/power/MediaToolScreen.kt, removeBackground and passport | Fetch it when the page opens, show how far it is, and carry on by itself when it lands. | fix-a 0666553 |
| 57 | annoying | Privacy Scrubber | Scrolling with a finger on the photo paints a stripe down it instead ("Hiding 62 areas", then 121, 180, 239). The photo fills the width, so this happens to everyone. | SEEN | tools/power/ScrubberToolScreen.kt:282 | A "Brush" switch, or two fingers to scroll and a plain word. | fix-a 7852c75 |
| 58 | annoying | Privacy Scrubber | After choosing photos the page stays at the top; the photo is below the fold and nothing says it's ready. | SEEN | tools/power/ScrubberToolScreen.kt:203-260 | Photo first, switches after. | fix-a 7852c75 |
| 59 | annoying | Privacy Scrubber | The main button is cut at normal text size: "Pick phot". | SEEN | ScrubberToolScreen.kt:203, three buttons in one row with an icon | Two rows. | fix-a 7852c75 |
| 60 | annoying | Privacy Scrubber | With several photos, "Save" saves only the one on screen, while "Share all" sends all. Nothing says so. | CODE | ScrubberToolScreen.kt:326-331 | "Save all" when there are several. | fix-a 7852c75 |
| 61 | annoying | Video | Leave after a result and come back: video and result are gone. | SEEN | tools/power/VideoHubScreen.kt | Keep the last result. | fix-a: the job goes on, and the result waits on the page and under Results in My stuff until it is saved or cleared. The iPhone keeps it (JobBus). · JobsKeepOnDeviceTest |
| 62 | annoying | Video | One video at a time. | CODE | VideoHubScreen.kt:126. Port: several, in line. | As port. | port (one after another) |
| 63 | annoying | Format Fixer | "See them all" is see-through over the page. Same fault as "Have a look first". | SEEN | tools/LookFirst.kt:66. Port says fixed. | As above. | port (SolidDialog) |
| 64 | annoying | Fit Under a Limit | One file at a time. | CODE | FitItScreen.kt:101-104 | Several, each fitted. | port (one after another) |
| 65 | annoying | Identify | One photo at a time. | CODE | IdentifyToolScreen.kt:91 | Several, one answer each. | port (one after another) |
| 66 | annoying | Long Screenshot | "Save & share" only opens the share sheet. Nothing says whether it was saved. | SEEN | tools/power/StitchToolScreen.kt | Save and Share as two buttons. | fix-a f592b111, 37982399 · StitchFitOnDeviceTest |
| 67 | annoying | QR & Wi‑Fi | "Send another way (AirDrop, Nearby Share...)" is cut off in its button. | SEEN | tools/power/ShareToolScreen.kt:263 | Two or three words. | fix-a 4a4deac |
| 68 | annoying | QR & Wi‑Fi | Only one file can be sent at a time, and one picture scanned at a time. | SEEN | tools/power/ShareToolScreen.kt, CodesToolScreen.kt | Several. | port (one after another) |
| 69 | annoying | Cleaner | Quick Sort's title sits under the clock and its Close under the phone's own buttons, and Back from it leaves the whole tool. | SEEN | QuickSortScreen.kt:177, no bar padding and no BackHandler | Page insets and a BackHandler. | fix-a 00741fb |
| 70 | annoying | Cleaner | It says "694.7 MB of photos and videos scanned" with 18 MB of photos on the phone. That's the storage in use, not photos. | SEEN | tools/power/CleanupEngine.kt:77 | Add up what was scanned. | fix-a 00741fb |
| 71 | annoying | Cleaner | "Review" on Large videos also starts with every video picked. | CODE | CleanupToolScreen.kt:295 | Start with none. | fix-a 00741fb |
| 72 | annoying | Shrink Videos | A film that has only just reached the phone can't be shrunk: Android's list has no length for it yet. | SEEN | tools/shrink/ShrinkEngine.kt video() | Read the length from the film. | fix-a 3f56336c8 · SpaceOnDeviceTest |
| 73 | annoying | Free up space | Saying Deny to Android's question left the new copies beside the originals and ended the page as if done, with no way to try again. | CODE | tools/reclaim/ReclaimScreen.kt | Take the copies back, say nothing changed, keep the results. | fix-a 2c0db239f · SpaceOnDeviceTest |
| 74 | annoying | Scan | Photos added from Library keep the table round the paper, though the page says "edges are found automatically". | SEEN | tools/power/DocumentsToolScreen.kt | Cut to the paper, as with the camera and as the iPhone does. | fix-a 3a19dfc · PaperEdgesTest |
| 75 | annoying | Scan | Leave and come back: all pages are gone. | SEEN | tools/power/DocumentsToolScreen.kt:106. Port keeps the last scan (ac39fed8). | As port. | port |
| 76 | annoying | Scan | "Save receipt + total" gives a grocery receipt a one-year warranty ("356d"). | SEEN | tools/power/CaptureToolScreen.kt | No warranty unless the paper says so or the person picks one. | fix-a 119957e · PapersOnDeviceTest |
| 77 | annoying | Scan | The first tab, Capture, takes one photo at a time, so a stack of receipts can't go in. | SEEN | CaptureToolScreen.kt:183 | Several. | port (one after another) |
| 78 | annoying | Scan | What Capture read lands under the bottom edge with no move to it. | SEEN | tools/power/DocsToolScreen.kt | Bring it into view. | fix-a f3115761 · PapersOnDeviceTest |
| 79 | annoying | Data Grabber | One photo at a time: four receipts can't become one sheet. | CODE | ScanCsvScreen.kt:128 | Several, one row each, as iPhone's ManyReceiptsView. | port: several receipts picked together are checked in a list and go into one sheet or one Excel file (ManyFiles) |
| 80 | annoying | Redact | It says "Redacted, the hidden text is gone" while a bar under it still says "Checking the hidden words are really gone". That took over 2 minutes on the emulator, with no Stop. | SEEN | tools/pdf/PdfRedactScreen.kt | Say it once the check is done. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 81 | annoying | Redact | A finger on the page draws instead of scrolling, and the page fills most of the screen, so the "Redact & preview" button below it is hard to reach. My swipes up the middle never got there. Only a swipe in the narrow edge beside the page can scroll. | SEEN | tools/pdf/PdfRedactScreen.kt:108-110. The same in Annotate (PdfAnnotateScreen.kt:135) and in Sign. | Keep the main button fixed at the bottom of the screen. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 82 | annoying | Redact | "Find personal details" blacks out whole lines: the rent clause and the deposit went, but the tenant's name, Sam Taylor, stayed. | SEEN | tools/pdf/PdfMarks.kt, the finder | Box the number or address only, and offer names. | fix-a 86b02d0 · PdfMarksTest |
| 83 | annoying | Redact | A PDF with a password: "It may be damaged or locked with a password", and nowhere to type it. | SEEN | tools/pdf/PdfCore.kt | Ask for the password. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 84 | annoying | Redact | Back loses every box with no warning. | CODE | tools/pdf/PdfRedactScreen.kt, all kept with remember | Keep the work, or ask. | fix-a 86b02d0 |
| 85 | annoying | Annotate | Swiping up the page to reach "Apply & preview" draws a line down the page each time (19 marks in my run). The button wasn't reached. | SEEN | tools/pdf/PdfAnnotateScreen.kt:135-138 | Button fixed at the bottom; two fingers scroll. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 86 | annoying | Annotate | "Start again" on the finished page only goes back to editing, the same as the button under it (Redact, Sign and Form too). | CODE | tools/pdf/PdfCore.kt | Start again = choose a PDF. | fix-a 6e74f2a |
| 87 | annoying | Convert | After turning 3 pages into photos the bright "Share" sends only page 1. The button for all 3 is the last one, under "Start again". | SEEN | PdfConvertScreen.kt:125 | Share and Save mean all pages. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 88 | annoying | Convert | Leave and come back: the photos are gone. | SEEN | PdfConvertScreen.kt (state not kept) | Keep the last result. | fix-a: the job goes on, and the result waits on the page and under Results in My stuff until it is saved or cleared. The iPhone loses it too (PDFConvertView.swift): an iPhone bug. · JobsKeepOnDeviceTest |
| 89 | annoying | Organize Pages | Leaving loses the new order. | CODE | tools/pdf/PdfPagesScreen.kt, kept with remember | Keep the work. | fix-a 86b02d0 · asks first |
| 90 | annoying | Organize Pages | A page moves one place per tap. In a 60-page file, page 60 to the front is 59 taps. | SEEN | PdfPagesScreen.kt | Hold and drag, plus "move to…". | fix-a 86b02d0 · PdfToolsTest |
| 91 | annoying | Organize Pages | Only one PDF can be added at a time. | SEEN | PdfPagesScreen.kt:117 | OpenMultipleDocuments. | port |
| 92 | annoying | Sign | The signature box opens half under the bottom edge, and a finger in it or on the page draws or does nothing, so "Use this signature" is out of reach until you find the edge to scroll by. | SEEN | tools/pdf/PdfSignScreen.kt, PdfUi.kt:163-185 | Open the pad as its own page with its buttons in view. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| 93 | annoying | Protect | It opens with a CONFIDENTIAL watermark and a password both switched on. With no password typed the Protect button is grey and nothing says why. | SEEN | tools/pdf/PdfProtectScreen.kt | "Type a password, or switch it off". | fix-a 4a4deac |
| 94 | annoying | Receipts & Bills | A photo that can't be opened does nothing: no message. | CODE | SortedScreen.kt:78 returns in silence. Still in port. | Say so. | fix-a 4a4deac |
| 95 | annoying | Receipts & Bills | The photo is opened on the main thread, so the page stands still with a big one. | CODE | SortedScreen.kt:78 | Off the main thread. | fix-a 4a4deac |
| 96 | annoying | Receipts & Bills | One photo at a time. | CODE | SortedScreen.kt:84. Port: several. | As port. | port (one after another) |
| 97 | annoying | Search My Photos | The keyboard's tick doesn't search; only the Search button does. | SEEN | tools/memory/MemoryScreen.kt | Search on the tick, and as you type. | fix-a 4a4deac |
| 98 | annoying | Warranty & Receipts | Back from a receipt leaves the whole tool, and an unsaved one is lost. | SEEN | tools/receipts/ReceiptKeeperScreen.kt has no BackHandler. Still in port. | BackHandler, and ask before dropping one. | fix-a 119957e |
| 99 | annoying | Warranty & Receipts | The items list holds the shop, its address, the serial number and "RETURN WITHIN 30 DAYS". | SEEN | ReceiptRules.kt | Only lines with a price. | fix-a 119957e · PapersOnDeviceTest |
| 100 | annoying | Warranty & Receipts | The date read off the receipt can't be changed, though the warranty and the return day are counted from it. A receipt with no date gets today. | CODE | ReceiptKeeperScreen.kt:279 | Tap the date to change it; say when it was guessed. | fix-a 119957e |
| 101 | annoying | Warranty & Receipts | One receipt at a time. | CODE | ReceiptKeeperScreen.kt:133 | Several. | port (one after another) |
| 102 | annoying | Text Studio | "Rewrite, more formal" gave back the very same words and said "Rewritten". | SEEN | tools/textstudio/TextRules.kt:92-96 only swaps slang and short forms | Say nothing needed changing, or change "Can you" to "Could you please". | fix-a 267c366 · TextRulesTest |
| 103 | annoying | Text Studio | Text and result are gone when you leave and come back. | SEEN | tools/textstudio/TextStudioScreen.kt:107 | Keep the draft. | fix-a 267c366 · WordsOnDeviceTest |
| 104 | annoying | Think it through | Denver or Chicago: no for or against and no pick, only empty boxes, and "My lease ends in March" became part of the second option's name. | SEEN | tools/thinking/ThinkBrain.kt | End the option at the full stop and fill in what the text says. | fix-a 4a4deac · ThinkBrainTest |
| 105 | annoying | Medicine Reminders | A medicine added at 11:51 for 8:00 is at once "Missed?" in red and counts as 0 of 1. | SEEN | tools/health | Start counting from the next time. | fix-a 4a4deac · MedLogicTest |
| 106 | annoying | Photo to Checklist | An empty box on the board is read as a letter: "J Buy paint", "J Pick up Leo". The heading "Saturday" became a task. | SEEN | tools/planner/BoardReader.kt:88 knows only o, O, 0 and D | When several lines start with the same lone letter, drop it. | fix-a 8f31901 · BoardReaderTest |
| 107 | annoying | Photo to Checklist | One photo at a time. | CODE | PlannerScreen.kt:208 | Several. | port (one after another) |
| 108 | annoying | Mood Diary | The PIN page is see-through and calls itself "My Day". | SEEN | DayDiaryScreen.kt:282-287 | Solid ground, right name. | fix-a 2c0db239f · SweepOnDeviceTest |
| 109 | annoying | Plan My Day | The plan is gone once the app is closed. | SEEN | tools/untangle/UntangleScreen.kt:97, kept in memory only | Save today's plan. | fix-a 4a4deac |
| 110 | annoying | Business Cards | "My cards have a back side" is cut by its switch, and the switch hangs over the edge of the card. | SEEN | BusinessCardsScreen.kt:211, Theme.kt:556. Still in port. | Give the words the space left over (weight) and let them wrap. | port 61da02a7 |
| 111 | annoying | Video Studio | After choosing a video the page doesn't show it. The first thing is a slider "How much" that does nothing yet, and Preview and Save are grey. | SEEN | tools/videofx | The video on top; slider after a style is picked. | fix-a f592b111 |
| 112 | annoying | Social Video | One video at a time, and after it fails there is no button to choose another. | SEEN | tools/postit/PostItScreen.kt:125, :133 | Add it. | fix-a 6e74f2a |
| 113 | annoying | Funny Moments | The finished video can't be saved, only shared. | CODE | FunnyScreen.kt:103. Still in port. | Save next to Share. | fix-a 4a4deac |
| 114 | annoying | Beat Reel | The finished reel can't be saved, only shared. | SEEN | BeatReelScreen.kt:71. Still in port. | Save next to Share. | fix-a 4a4deac |
| 115 | annoying | Beat Reel | After "Make my reel" the progress and Stop are under the bottom edge of the screen; only a sliver of a line shows. | SEEN | BeatReelScreen.kt:95-103 | Scroll to it, or put it in place of the button. | fix-a 4a4deac |
| 116 | annoying | Movie Trailer | The finished trailer can't be saved, only shared. | SEEN | TrailerScreen.kt:69. Still in port. | Save next to Share. | fix-a 4a4deac |
| 117 | annoying | Movie Trailer | Progress and Stop are under the bottom edge after "Make my trailer". | SEEN | TrailerScreen.kt | As Beat Reel. | fix-a 4a4deac |
| 118 | small | Every page (shared parts) | A ready-made job gives its result the name "Tenzy-result.pdf" or "Tenzy-result.jpg", not the file's own name. | SEEN | tools/builder/BuilderScreen.kt | "contract (smaller).pdf". | port 61da02a7 |
| 119 | small | Photo Studio | A damaged photo opens as an empty dark box with no word. | SEEN | tools/power/MediaToolScreen.kt | "This photo is damaged". | fix-a f592b111 |
| 120 | small | Photo Studio | The finished GIF can't be watched; a still picture is shown. | SEEN | tools/power/MediaToolScreen.kt | Play it. | fix-a f592b111 |
| 121 | small | Photo Studio | The size box cuts its text: "2×2 in" loses "@300dpi", "4×6 in · 6" loses "copies". | SEEN | MediaToolScreen.kt:547 | Short text, or two lines. | fix-a 7852c75 |
| 122 | small | Privacy Scrubber | A damaged photo in a pair is taken as a photo ("Photo 1") with nothing said. | SEEN | tools/power/ScrubberToolScreen.kt:134 | Say which one can't be opened. | fix-a 7852c75 |
| 123 | small | Privacy Scrubber | A photo that can't be opened is dropped in silence when others open. | CODE | ScrubberToolScreen.kt:134 | Say how many couldn't be opened. | fix-a 7852c75 |
| 124 | small | Privacy Scrubber | "Style" is shown for a video but the video is always covered with the same dark block. | CODE | ScrubberToolScreen.kt:236-243, ScrubberEngine.kt:347 takes no style | Hide it for video, or use it. | fix-a 7852c75 |
| 125 | small | Video | The result lands below the fold with no scroll to it, and right after choosing the video it reads "0:00 · -". | SEEN | tools/power/VideoHubScreen.kt:271-300 | Scroll to it; "Reading..." until known. | fix-a f592b111 |
| 126 | small | Identify | A damaged photo is called "Sky 83%". | SEEN | tools/power/IdentifyToolScreen.kt | Say it can't be read. | fix-a f592b111 |
| 127 | small | QR & Wi‑Fi | Share & Connect tells Android people to use AirDrop, which only Apple has. | SEEN | ShareToolScreen.kt:263, :274. Still in port. | "Quick Share, or a messaging app". | fix-a 4a4deac |
| 128 | small | Cleaner | "The older ones are already selected" shows with nothing selected when there are few screenshots. | SEEN | tools/power/CleanupToolScreen.kt | Only when it is true. | fix-a f592b111 |
| 129 | small | Scan | "Page removed" with no way to bring it back. | SEEN | tools/power/DocumentsToolScreen.kt | Undo. | port |
| 130 | small | Data Grabber | "Save as Excel" and "Save CSV" don't save: they open the share sheet, with no look at the file first. | CODE | ScanCsvScreen.kt:180, :304-308 | Show it, then Save and Share. | fix-a f592b111 |
| 131 | small | Annotate | "Save to my files" never says it saved, and says nothing if it fails. All PDF tools. | CODE | tools/pdf/PdfCore.kt:110-112 | "Saved", or why not. | fix-a 6e74f2a |
| 132 | small | Search My Photos | Each result's picture is opened on the main thread, so a long list will stutter. | CODE | tools/memory/MemoryScreen.kt | Load them in the background. | fix-a f592b111 |
| 133 | small | Medicine Reminders | The test notice isn't marked as a test. | SEEN | tools/health | Add "Test". | fix-a 4a4deac |
| 134 | small | Make a Zip | After Save nothing says it saved. | SEEN | tools/zip/ZipScreen.kt | "Saved". | fix-a 6e74f2a |
| 135 | small | Animate | While it works there is a thin line and Stop: no words, no time left. | SEEN | tools/animate | WorkProgress. | fix-a 4a4deac |

## Couldn't be tested here

- Pro Camera's lens, exposure, focus, long exposure: the emulator's camera is a drawing.
- Cutting people out (Remove bg, Passport, Product photo, Profile picture): the part comes from Google Play and the test phone has no Play account.

## Tool by tool

### Every page (shared parts) (`shared`)

The same fault shows in many tools; one fix each.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| Sharing or opening ONE file into Tenzy doesn't offer the tool for it. A PDF gets five ready-made jobs (shrink, join, sum up, translate, listen) and no Sign, Fill, Redact, Annotate, Organize, Convert, Protect or Searchable. A photo gets about 33 ready-made rows and no Photo Studio, Scrubber, Fit, Stitch, Cards, Menu, Planner, Bills or Warranty. A video gets no Video, Video Studio, Social Video, Funny or Reel. | BUG | blocks the job | SEEN | tools/builder/BuilderScreen.kt:84-111. The iPhone's list per kind is Engines/ToolHandoff.swift:52. | Put the real tools first, in the iPhone's order, then the ready-made ones. | port 61da02a7 · SeveralFilesOnDeviceTest |
| On that page the lines under the names are wrong: "Photos into one collage: Strip location", "Turn photos into a GIF: Strip location", "Join PDFs into one: Keep some pages", "Both sides of an ID: Add a watermark". | BUG | wrong result | SEEN | tools/builder/BuilderScreen.kt, the ready-made list | Say what the job does. | port 61da02a7 · SeveralFilesOnDeviceTest shows the page; the lines were read |
| On the shared-file page, tapping a job's name does nothing. Only the small word "Run" works, though the page says "Pick one. It runs right away". | BUG | annoying | SEEN | tools/builder/BuilderScreen.kt:100-109, the row has no tap of its own | Make the whole row tappable. | port 61da02a7 |
| That page doesn't show what was shared (no picture, no name), shows the same list whatever the photo is (receipt first for a photo of a person), and gives a damaged photo or a locked PDF the full list with no warning. | BUG | annoying | SEEN | tools/builder/BuilderScreen.kt:84-111 | Thumbnail and name at the top, order by what it is, and a plain word when it can't be read. | port 61da02a7 |
| Mood Diary's PIN, review and page dialogs are see-through in the same way as the preview, so the PIN page can't be read. | BUG | annoying | SEEN | ui/Theme.kt:362 makes the background clear on Aurora; used in DayDiaryScreen.kt:282-287 and 433-434, MonthlyReviewScreen.kt:239, VaultScreen.kt:383, FaceToFace.kt:47, ContactsTransferDialog.kt:95. Port says fixed (32691577), not run by me. | One shared dialog ground. | fix-a 2c0db239f · SweepOnDeviceTest (this report first said the port had fixed it; it had not) |
| The words beside a switch run under the switch: "A note at 8:00 with what's due that day", "My cards have a back side". | BUG | annoying | SEEN | ui/Theme.kt:556 | Give the words the space left over and let them wrap. | port 61da02a7 |
| The "Have a look first" preview is see-through: the page behind shows through it, so names, buttons and text lie on top of each other. Every tool that ends in this preview has it (Scan, Merge, Convert "Share all", Converter "See them all"). | BUG | annoying | SEEN | tools/LookFirst.kt:66 paints with colorScheme.background, which is clear on the Aurora theme. Still in port. | Paint AuroraGround (or Look.Navy) behind the dialog. | port (SolidDialog) |
| At the largest text size button labels are cut: "Pic", "Cam", "Vide", "Take a", "From", "Photogra", "Read a", "Scan cards with the", "Choose a photo or"; Share & Connect's main button shows a paperclip and no word at all. | BUG | annoying | SEEN | ui/Theme.kt:390 and :408, a fixed height and no line limit. | heightIn(min) instead of height, centred text, and let a row of buttons wrap to one per line at large text. | port 61da02a7 |
| A ready-made job gives its result the name "Tenzy-result.pdf" or "Tenzy-result.jpg", not the file's own name. | BUG | small | SEEN | tools/builder/BuilderScreen.kt | "contract (smaller).pdf". | port 61da02a7 |
| A darker box with hard edges shows inside the header card and other glass cards on almost every page. | LOOKS | annoying | SEEN | ui/Glass.kt, the shadow under a see-through panel. Port says "no dark box in cards" (9e5cafc5). | Draw the glow outside the panel only. | port 4a534114 or earlier (read, not tested here) |
| Header pictures are in two styles: old neon line icons (Media Studio, Converter, Scrubber, Codes, Share & Connect, Clean Up, Docs & Capture, Data Grabber, Receipts) next to the new 3D ones. Free up space and Video Studio have none. | LOOKS | annoying | SEEN | ui/PowerTool.kt:88, no art_(route) picture for these. | Add the iPhone's art for each. | port e60f8244 (read, not tested here) |
| Page names don't match the tile that opens them or the iPhone: tile "Free up space" opens "Clean Up" while the page called "Free up space" is another tool; "Keep receipts" opens "Receipts"; "Track a bill" opens "Sorted"; "What is this?" opens "Identify". iPhone names: Photo Studio, Format Fixer, Privacy Scrubber, QR & Wi-Fi, Cleaner, Warranty & Receipts, Receipts & Bills, Search My Photos. | LOOKS | annoying | SEEN | ui/HomeShelves.kt:56-78, ui/HomeScreen.kt:126-400 | One name per tool, the iPhone's, on tile, page and search. | port e60f8244 (read, not tested here) |
| The header card and the line under it often say the same thing twice (Free up space, Shrink Photos, Animate, Redact, Funny Moments), and at large text the first button is pushed off the screen (Video, Animate, Social Video). | LOOKS | annoying | SEEN | ui/PowerTool.kt:109-119 | One line only, and the short header once text is large. | port e60f8244 (read, not tested here) |
| Home search finds the right tool for 16 of 16 plain asks, but "warranty" puts Scan & Sort above Keep receipts, "zip" adds Test my internet and "wifi" puts QR code last. | LOOKS | small | SEEN | ui/HomeScreen.kt:444-455 | Weigh the tool's own words more. | port e60f8244 (read, not tested here) |
| Two-line titles on the shared-file page lie on top of each other. | LOOKS | small | SEEN | tools/builder/BuilderScreen.kt | Line height that follows the size. Port says fixed. | port 4a534114 or earlier (read, not tested here) |
| Home's tile text is cut ("find your pho...", "big vi..."). | LOOKS | small | SEEN | ui/HomeTabsScreen.kt | Shorter words. Port changes Home (32691577). | port 4a534114 or earlier (read, not tested here) |
| A cold start shows a plain black screen with nothing on it for about 3 seconds on the emulator. | LOOKS | small | SEEN | MainActivity / launch theme | Show the brand mark until the first page is drawn. How long it lasts on a phone isn't known. | port e60f8244 (read, not tested here) |

### Photo Studio (`media`)

Shrink, strip location (nothing hidden left in the file), GIF, passport sheet, profile and fix gave real files. Shrinking 5.7 MB to under 1 MB gave 890 KB at full size.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| Redact's "Find numbers & emails" misses a card number written in groups of four (4111 1111 1111 1111) and leaves the area code of a phone number showing. It says "2 boxes" as if done. | BUG | wrong result | SEEN | tools/power/MediaToolScreen.kt:128 and :382: each word is tested alone and needs five characters. Still in port. | Test the whole line, then box the words the match covers. | fix-a 7852c75 · PersonalTextTest, ReadFixesOnDeviceTest · failed on 1.0.24 on purpose (OldPrivacyOnDeviceTest, run 51394158963) |
| After Passport, the bottom "Save / Share" card stays while you use Product photo, Profile picture or Fix a photo. It still holds the passport sheet, so Save there gives the wrong picture. Two Save buttons are on the page, for two different pictures. | BUG | wrong result | SEEN | tools/power/MediaToolScreen.kt:184 clearResult isn't called when the tab changes | Clear it on a tab change and keep one Save and Share. | fix-a 7852c75 · ReadFixesOnDeviceTest |
| "Find numbers & emails" left the edge of the first digit showing beside its black box. | BUG | wrong result | SEEN | tools/power/MediaToolScreen.kt | A box a little wider than the reader's own. | fix-a · ReadFixesOnDeviceTest |
| Result size and "Done" from the job before stay when the tab changes (Redact opens with "381 KB result" from Strip location; Product photo fails and still says "Done"). | BUG | annoying | SEEN | tools/power/MediaToolScreen.kt:184 | As above. | fix-a 7852c75 |
| Photos can only be chosen one at a time, on every tab. | BUG | annoying | SEEN | MediaToolScreen.kt:210. Port: several, in line. | Several, with one shared result list. | port (one after another) |
| Leave the page after a photo is done and come back: the photo and the result are gone, with no word about it. | BUG | annoying | SEEN | MediaToolScreen.kt:143-154 (kept only while a job runs) | Keep the last result until a new photo is chosen. | fix-a: the job goes on, and the result waits on the page and under Results in My stuff until it is saved or cleared. The iPhone's Photo Studio loses it too (StudioView.swift keeps it only in the view): an iPhone bug. · JobsKeepOnDeviceTest |
| "Remove bg" and "Passport" need a part from Google Play that is fetched at first use. When it isn't there the page says "still downloading, give it a moment" even if nothing is downloading, and Passport quietly gives a plain crop. | BUG | annoying | CODE | tools/power/MediaToolScreen.kt, removeBackground and passport | Fetch it when the page opens, show how far it is, and carry on by itself when it lands. | fix-a 0666553 |
| A damaged photo opens as an empty dark box with no word. | BUG | small | SEEN | tools/power/MediaToolScreen.kt | "This photo is damaged". | fix-a f592b111 |
| The finished GIF can't be watched; a still picture is shown. | BUG | small | SEEN | tools/power/MediaToolScreen.kt | Play it. | fix-a f592b111 |
| The size box cuts its text: "2×2 in" loses "@300dpi", "4×6 in · 6" loses "copies". | BUG | small | SEEN | MediaToolScreen.kt:547 | Short text, or two lines. | fix-a 7852c75 |
| 9 tabs in tool words (Shrink, Remove bg, Strip location…). The iPhone asks "What's it for?" and "Where is it going?", then does the right steps. | GAP | annoying | SEEN | MediaToolScreen.kt:100 | Port the iPhone's first question. | fix-a: "What's it for?" first, with the iPhone's jobs and words · ReadFixesOnDeviceTest |
| No camera button. The iPhone has Take a photo. | GAP | small | CODE | tools/power/MediaToolScreen.kt, the button row | Add rememberCamera, as the other tools do. | fix-a |

### Privacy Scrubber (`scrubber`)

Faces, text, both photos and a video were covered.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| "Pixelate", the style it starts with, doesn't hide a face: the person is easy to recognise, and digits can nearly be read. The blocks are 12 dots wide whatever the photo's size, so a normal phone photo is hidden even less. | BUG | wrong result | SEEN | tools/power/ScrubberEngine.kt:189-190. The iPhone uses 12 blocks across the whole face and starts with solid black (Engines Scrubber, ScrubView.swift:30). Still in port. | 12 blocks across, never dots; start with black bars. | fix-a 7852c75 · ScrubberBlocksTest, ReadFixesOnDeviceTest · on 1.0.24 a face finder still finds faces in the copy (same run) |
| The switch "Strip location & metadata" does nothing. Off or on, the copy is the same. | BUG | wrong result | CODE | ScrubberToolScreen.kt:99 and :236 are its only uses. Still in port. | Remove it and say the copy never carries location, as the iPhone does, or make it work. | fix-a 7852c75 |
| A long clip: "it couldn't be looked through" on one phone, because the frame reader gives nothing more after one stumble. | BUG | wrong result | SEEN | tools/power/ScrubberEngine.kt look() | Start a fresh reader and go on. | fix-a 80164dd1 · scrubvid script |
| A face or word the finder loses for more than half a second (a turned head, a blurred word) is uncovered in between. | BUG | wrong result | CODE | tools/power/ScrubberEngine.kt Seen.at | Cover it all the way between two sightings up to two seconds apart. | fix-a 235358e7 · ScrubberSeenTest, SafetyFixesOnDeviceTest |
| Scrolling with a finger on the photo paints a stripe down it instead ("Hiding 62 areas", then 121, 180, 239). The photo fills the width, so this happens to everyone. | BUG | annoying | SEEN | tools/power/ScrubberToolScreen.kt:282 | A "Brush" switch, or two fingers to scroll and a plain word. | fix-a 7852c75 |
| After choosing photos the page stays at the top; the photo is below the fold and nothing says it's ready. | BUG | annoying | SEEN | tools/power/ScrubberToolScreen.kt:203-260 | Photo first, switches after. | fix-a 7852c75 |
| The main button is cut at normal text size: "Pick phot". | BUG | annoying | SEEN | ScrubberToolScreen.kt:203, three buttons in one row with an icon | Two rows. | fix-a 7852c75 |
| With several photos, "Save" saves only the one on screen, while "Share all" sends all. Nothing says so. | BUG | annoying | CODE | ScrubberToolScreen.kt:326-331 | "Save all" when there are several. | fix-a 7852c75 |
| A damaged photo in a pair is taken as a photo ("Photo 1") with nothing said. | BUG | small | SEEN | tools/power/ScrubberToolScreen.kt:134 | Say which one can't be opened. | fix-a 7852c75 |
| A photo that can't be opened is dropped in silence when others open. | BUG | small | CODE | ScrubberToolScreen.kt:134 | Say how many couldn't be opened. | fix-a 7852c75 |
| "Style" is shown for a video but the video is always covered with the same dark block. | BUG | small | CODE | ScrubberToolScreen.kt:236-243, ScrubberEngine.kt:347 takes no style | Hide it for video, or use it. | fix-a 7852c75 |
| No Stop and no time left while a video is scrubbed. | GAP | annoying | CODE | ScrubberToolScreen.kt:355-362 | WorkProgress with Stop. | fix-a 7852c75 |

### Video (`video`)

Under 5 MB gave 4.8 MB; trim 5 s, mute, GIF, sound only and 9:16 all gave right files.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| Shrink opens with 25 MB for a 15 MB clip and makes it bigger (20 MB). | BUG | wrong result | SEEN | power/VideoHubScreen.kt, VideoMake.kt | A limit below its size; never bigger than it was. | fix-a a343acc1c and port 8d401fb43 · OneReaderOnDeviceTest |
| A full phone: "It may be protected or damaged". | BUG | wrong result | SEEN | power/VideoHubScreen.kt failText and seven other pages | Say the phone is full. | fix-a a343acc1c (the rule is tested, a really full phone was not) |
| Leave after a result and come back: video and result are gone. | BUG | annoying | SEEN | tools/power/VideoHubScreen.kt | Keep the last result. | fix-a: the job goes on, and the result waits on the page and under Results in My stuff until it is saved or cleared. The iPhone keeps it (JobBus). · JobsKeepOnDeviceTest |
| One video at a time. | BUG | annoying | CODE | VideoHubScreen.kt:126. Port: several, in line. | As port. | port (one after another) |
| The result lands below the fold with no scroll to it, and right after choosing the video it reads "0:00 · -". | BUG | small | SEEN | tools/power/VideoHubScreen.kt:271-300 | Scroll to it; "Reading..." until known. | fix-a f592b111 |
| No Stop, and a bar that only slides: "Working… 12s", no time left. | GAP | annoying | CODE | VideoHubScreen.kt:271-275 | Media3 gives real progress; use it, with Stop. | fix-a: real progress, time left and Stop (VideoMake.kt) · GapsOnDeviceTest |
| Missing against the iPhone: speed up or slow down, slow the best moment, GIF from photos, GIF start point and speed, your own size limit, record a clip, "Use this as the source" for a second job. | GAP | annoying | CODE | VideoHubScreen.kt:62-75, iPhone VideoView | Port them. | fix-a: speed, GIF start and speed, a limit of your own, record a clip, the result as the next source, GIF from photos (opens the ready-made job). "Slow the best moment" isn't on the iPhone's Video page either · GapsOnDeviceTest |

### Format Fixer (`converter`)

Four photos to JPG, four photos to one PDF, a PDF to 3 pictures and a video to M4A all came out right.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| "See them all" is see-through over the page. Same fault as "Have a look first". | BUG | annoying | SEEN | tools/LookFirst.kt:66. Port says fixed. | As above. | port (SolidDialog) |
| The first thing on the page is "Free up space in bulk", which has nothing to do with changing a format, and it touches the button under it. | LOOKS | annoying | SEEN | ConverterToolScreen.kt:286. Still in port. | Take it out here. | port 4a534114 or earlier (read, not tested here) |
| "Converted" and "Done" sit under a second bright button, and results have names like "Converted-1798028762144.jpg". | LOOKS | small | SEEN | tools/power/ConverterToolScreen.kt | Keep the photo's own name. | fix-a: the photo's own name; Convert steps back once done |

### Fit Under a Limit (`fitit`)

A 6.0 MB photo came out at 1.96 MB, full size.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| After a photo, choose a PDF: contract.pdf (4 KB) says "Now 6.0 MB", the photo's size. | BUG | wrong result | SEEN | tools/fitit/FitItScreen.kt:104-109 | Read the PDF's own size and wait for it. | fix-a 4a4deac · StitchFitOnDeviceTest |
| One file at a time. | BUG | annoying | CODE | FitItScreen.kt:101-104 | Several, each fitted. | port (one after another) |
| No Stop, and for a photo no real progress. | GAP | annoying | CODE | FitItScreen.kt:172 | WorkProgress with Stop. | fix-a |
| The first thing on the page is "Free up space in bulk", touching the row under it; the tool's own "From Photos" is a plain button and "Choose a PDF" the bright one. | LOOKS | annoying | SEEN | FitItScreen.kt:119-128. Still in port. | Take it out; lead with one "Choose a photo, video or PDF". | fix-a |
| "Different photo/video" is cut in its button. | LOOKS | small | SEEN | tools/fitit/FitItScreen.kt | "Another photo". | fix-a |

### Identify (`identify`)

Cat 99%. A receipt is only "Paper".

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| One photo at a time. | BUG | annoying | CODE | IdentifyToolScreen.kt:91 | Several, one answer each. | port (one after another) |
| A damaged photo is called "Sky 83%". | BUG | small | SEEN | tools/power/IdentifyToolScreen.kt | Say it can't be read. | fix-a f592b111 |
| No exact name (breed, plant, product). The iPhone hands the photo to Apple's visual lookup. | GAP | small | CODE | iPhone IdentifyView | Offer Google Lens with the photo. | fix-a: Google Lens gets the photo when asked. The hand-over needs Google's app: not seen on the emulator |

### Long Screenshot (`stitch`)

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| Up, Down and Remove beside each shot were pushed off the screen by full-width buttons, so shots couldn't be put in order. | BUG | blocks the job | SEEN | tools/power/StitchToolScreen.kt | Each button gets its share of the row. | fix-a 37982399 · StitchFitOnDeviceTest |
| Three chat screenshots picked in the right order came out as 2, 3, 1: the start of the chat is at the bottom. The page asks you to put them in order, then ignores it. It says "Joined in 2 places" although one join has nothing in common. | BUG | wrong result | SEEN | tools/power/StitchEngine.kt:132 always reorders with inferOrder. Still in port. My screenshots have evenly spaced bubbles, which is harder than some chats. | Keep the person's order unless it clearly fails, and say which pair shares nothing, as the iPhone does. | fix-a 7852c75 · StitchEngineTest, StitchFitOnDeviceTest |
| Three chat shots with a clock that moved on "don't share anything", and the shared messages come twice. | BUG | wrong result | SEEN | power/StitchEngine.kt | A bar with something changing in it is still the bar; how alike is measured on what is drawn, not on the background. | fix-a 8fa17dab8 · StitchEngineTest, ReceiptsOnDeviceTest |
| "Save & share" only opens the share sheet. Nothing says whether it was saved. | BUG | annoying | SEEN | tools/power/StitchToolScreen.kt | Save and Share as two buttons. | fix-a f592b111, 37982399 · StitchFitOnDeviceTest |
| No warning that a part between two shots is missing, and no "take one more". | GAP | annoying | CODE | iPhone StitchView | Port it. | fix-a 7852c75 and Add more · StitchFitOnDeviceTest |
| Both buttons are plain ones; nothing leads. The iPhone leads with the screenshots you just took. | GAP | small | SEEN | StitchToolScreen.kt:182-190 | Make the latest screenshots the bright button when there are any. | fix-a: Use my latest screenshots leads |
| "3 in this order" touches "Reverse order", and Up and Down are three full-width buttons away from their pictures. | LOOKS | small | SEEN | tools/power/StitchToolScreen.kt:192-215 | Arrows on each picture. | fix-a: arrows under each picture · StitchFitOnDeviceTest |

### QR & Wi‑Fi (`codes, share`)

Read a Wi-Fi code from a picture, made one, saved it.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| "Send another way (AirDrop, Nearby Share...)" is cut off in its button. | BUG | annoying | SEEN | tools/power/ShareToolScreen.kt:263 | Two or three words. | fix-a 4a4deac |
| Only one file can be sent at a time, and one picture scanned at a time. | BUG | annoying | SEEN | tools/power/ShareToolScreen.kt, CodesToolScreen.kt | Several. | port (one after another) |
| Share & Connect tells Android people to use AirDrop, which only Apple has. | BUG | small | SEEN | ShareToolScreen.kt:263, :274. Still in port. | "Quick Share, or a messaging app". | fix-a 4a4deac |
| Two tools make and scan QR codes (Codes, and Share & Connect with Make QR, Scan and Wi-Fi). The same job is offered twice. | LOOKS | annoying | SEEN | CodesToolScreen.kt, ShareToolScreen.kt:131 | One QR & Wi-Fi tool; Share & Connect keeps only sending a file. | fix-a: only QR & Wi-Fi · GapsOnDeviceTest |
| "Tested: a phone camera reads it" is dark green on dark blue and can hardly be read. | LOOKS | small | SEEN | tools/power/CodesToolScreen.kt | Lime. | port 4a534114 (the colour follows the theme) |

### Pro Camera (`procam`)

A photo (Pro, As shot, Vivid, Dramatic, Black & white) was taken and saved, and a 10-second clip filmed and played.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| Missing against the iPhone: red edges that show what is sharp, stripes on what is too bright. | GAP | annoying | CODE | iPhone ProCameraView, tools/power/ProCameraToolScreen.kt | Port them. | fix-a, under Manual · ProMarksTest. Not seen on a real camera |

### Cleaner (`cleanup`)

Moving to the bin and the "Trash (5)" tab work.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| Duplicate copies: Review opens with EVERY copy ticked, the one to keep too. One tap on "Move 5 to Trash" and Android's Allow took all three copies of one photo and both of another. None was left in the gallery. They can be brought back from the bin for 30 days. | BUG | blocks the job | SEEN | tools/power/CleanupToolScreen.kt:295. Still in port at 0da9e63f. | Open with "Keep best" already applied, and never let the last copy be ticked without asking. | fix-a 00741fb · CleanerKeepsOneOnDeviceTest, KeepOneTest · on 1.0.24 all 3 and all 2 copies went, only the single photo was left (OldCleanerOnDeviceTest, run 51415231061) |
| "Free 1 GB, the biggest first" takes from the same list, so it can bin every copy of a photo as well. | BUG | wrong result | CODE | CleanupEngine.kt:49-50 | Leave one of each group out. | fix-a 00741fb · CleanerKeepsOneOnDeviceTest |
| "Checked all 46 photos and 0 videos … tidy" with 3 videos on the phone: another page had asked for photos only, and Cleaner never asked for videos. | BUG | wrong result | SEEN | tools/power/CleanupToolScreen.kt | Ask for videos too, or say they weren't checked. | fix-a 39e7b1cab (read, not run: taking a permission away ends the app) |
| The same picture saved again, as a messenger does, isn't found: only bytes were compared. | BUG | wrong result | SEEN | tools/spaceclean/SpaceCleanerEngine.kt | The iPhone's rule: same shape and every small patch equal; look-alikes never. | fix-a 39e7b1cab · SamePictureTest, CleanerKeepsOneOnDeviceTest |
| Quick Sort's title sits under the clock and its Close under the phone's own buttons, and Back from it leaves the whole tool. | BUG | annoying | SEEN | QuickSortScreen.kt:177, no bar padding and no BackHandler | Page insets and a BackHandler. | fix-a 00741fb |
| It says "694.7 MB of photos and videos scanned" with 18 MB of photos on the phone. That's the storage in use, not photos. | BUG | annoying | SEEN | tools/power/CleanupEngine.kt:77 | Add up what was scanned. | fix-a 00741fb |
| "Review" on Large videos also starts with every video picked. | BUG | annoying | CODE | CleanupToolScreen.kt:295 | Start with none. | fix-a 00741fb |
| "The older ones are already selected" shows with nothing selected when there are few screenshots. | BUG | small | SEEN | tools/power/CleanupToolScreen.kt | Only when it is true. | fix-a f592b111 |
| "Free up space in bulk" is the first button on this page too, above its own Scan. | LOOKS | small | SEEN | CleanupToolScreen.kt:286 | Below the scan. | fix-a: below the scan |

### Shrink Videos (`shrinkvideos`)

Found, shrunk, compared, kept, and the original in Android's bin after its own question (ReadFixesOnDeviceTest). The reminder over 1 GB with a stand-in count, once a day, and its tap opens the page (SpaceOnDeviceTest). Not possible here: making a 4K film smaller; this emulator hands back 1920x1080, and then the film is left as it is.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| A film that has only just reached the phone can't be shrunk: Android's list has no length for it yet. | BUG | annoying | SEEN | tools/shrink/ShrinkEngine.kt video() | Read the length from the film. | fix-a 3f56336c8 · SpaceOnDeviceTest |
| The two buttons and the card below touch each other with no gap. | LOOKS | small | SEEN | ReclaimScreen.kt:200-203 | 8 dp between. | fix-a |

### Shrink Photos (`shrinkphotos`)

5.7 MB to 3.0 MB, "looks the same", with a preview. The last step (keep the copy, bin the original) was not reached by my script.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| "1 items" and "Keep 1 smaller copies". | LOOKS | small | SEEN | tools/reclaim/ReclaimScreen.kt:254 | One photo, one copy. | fix-a |
| "Biggest 20" and "Biggest 50" both light up when there are few photos, and the tick boxes touch the pictures. | LOOKS | small | SEEN | tools/reclaim/ReclaimScreen.kt:205-214 | Hide the ones that make no difference. | fix-a |
| Text, button and second button touch with no gap. | LOOKS | small | SEEN | ReclaimScreen.kt:193-203 | 8 dp between. | fix-a |

### Free up space (`reclaim`)

The same, with a photo. Photos and a film in one batch, 25 photos at once, and Deny then Allow (SpaceOnDeviceTest).

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| When the phone couldn't make or check a smaller film, the page said the copy "would have looked different". One frame the reader couldn't open was enough. | BUG | wrong result | SEEN | tools/shrink/ShrinkEngine.kt worstVideoMatch | Fresh reader, the film's key frames, and the true reason in words. | fix-a d2ac9e586, d1cb2c1b3 · SpaceOnDeviceTest |
| Saying Deny to Android's question left the new copies beside the originals and ended the page as if done, with no way to try again. | BUG | annoying | CODE | tools/reclaim/ReclaimScreen.kt | Take the copies back, say nothing changed, keep the results. | fix-a 2c0db239f · SpaceOnDeviceTest |
| No header picture; the text touches the button; the header says the same as the text. | LOOKS | small | SEEN | ReclaimScreen.kt:193 | As above. | fix-a (gap), port e60f8244 (picture) |

### Scan (`docs`)

Three pages became a 3-page PDF whose words can be found.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| An electricity bill is called a Receipt, dated 15 Nov 2026 (the start of the period), and offered a warranty reminder instead of its due date. | BUG | wrong result | SEEN | tools/power/CaptureToolScreen.kt, ReceiptRules.kt | Bills first: "amount due" and "due date" on the page make it a bill. | fix-a 119957e · PaperKindsTest, PapersOnDeviceTest |
| Capture reads the wrong total off a clear receipt: 2.49 (the first item) where the receipt says TOTAL $28.36. "Save receipt + total" would file 2.49. | BUG | wrong result | SEEN | ReceiptRules.kt:52-68: labels and amounts come back as two columns and are paired from the wrong end. The port branch changes this; it needs this receipt as a test. | Pair by where the words stand on the page, and check the items add up. | port, fix-a 119957e · PapersOnDeviceTest |
| A clear receipt dated 12/14/2026 came back with no date, and would be filed under today; 12/14/26 was read as the year 26. | BUG | wrong result | SEEN | CaptureEngine.kt parseDate, ReceiptVault.guessDate | Mend what the camera misreads in a day; read numbers by hand. | fix-a 235358e7 · PaperKindsTest, PapersOnDeviceTest |
| Photos added from Library keep the table round the paper, though the page says "edges are found automatically". | BUG | annoying | SEEN | tools/power/DocumentsToolScreen.kt | Cut to the paper, as with the camera and as the iPhone does. | fix-a 3a19dfc · PaperEdgesTest |
| Leave and come back: all pages are gone. | BUG | annoying | SEEN | tools/power/DocumentsToolScreen.kt:106. Port keeps the last scan (ac39fed8). | As port. | port |
| "Save receipt + total" gives a grocery receipt a one-year warranty ("356d"). | BUG | annoying | SEEN | tools/power/CaptureToolScreen.kt | No warranty unless the paper says so or the person picks one. | fix-a 119957e · PapersOnDeviceTest |
| The first tab, Capture, takes one photo at a time, so a stack of receipts can't go in. | BUG | annoying | SEEN | CaptureToolScreen.kt:183 | Several. | port (one after another) |
| What Capture read lands under the bottom edge with no move to it. | BUG | annoying | SEEN | tools/power/DocsToolScreen.kt | Bring it into view. | fix-a f3115761 · PapersOnDeviceTest |
| "Page removed" with no way to bring it back. | BUG | small | SEEN | tools/power/DocumentsToolScreen.kt | Undo. | port |
| Missing against the iPhone: corner handles to fix the page edges by hand, pages as JPGs, look for every page at once, a PDF opened as pages, put a removed page back. | GAP | annoying | CODE | DocumentsToolScreen.kt, iPhone ScanView and PageEdges | Port them. | fix-a: corners by hand, pages as JPGs, a PDF opened as pages (20 at most, the iPhone takes 60), a removed page put back. A look already goes to every page · ReadFixesOnDeviceTest, PageCornersTest |
| "Detected: Receipt" is dark green on dark blue and can hardly be read. | LOOKS | annoying | SEEN | CaptureToolScreen.kt | Lime or white. | port 4a534114 (the colour follows the theme) |
| "Merge → one PDF" is cut at normal text size, and Word Finder shows Add folder and Add files twice. | LOOKS | small | SEEN | tools/power/DocumentsToolScreen.kt | One pair of buttons. | fix-a |
| Scanned pages lie in a strip that scrolls sideways. | LOOKS | small | CODE | DocumentsToolScreen.kt:240. Still in port. | Wrap. | fix-a |

### Data Grabber (`scancsv`)

A receipt came out right (28.36, every line) as .xlsx; an appointment letter became the right calendar entry.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| A plain table (item, quantity, price, total) is opened as a Receipt: quantities are joined to names ("Desk lamp 4") and the price column is lost. | BUG | wrong result | SEEN | tools/scancsv, the choice of kind | Straight columns with a heading row are a table. | fix-a 119957e · PaperKindsTest, PapersOnDeviceTest |
| A business card gives the company "Brightwave Solar" as the person's name and loses "Maria Lopez". It goes into Contacts that way. | BUG | wrong result | SEEN | tools/scancsv, shared with tools/cards (CardReader) | The line above the job title, or the one that matches the email, is the name. | fix-a 119957e · PaperKindsTest, ReadFixesOnDeviceTest |
| One cell that isn't read moves the rest of its row to the left; the clock becomes the heading; order numbers are added up. | BUG | wrong result | SEEN | scancsv/ScanCsvScreen.kt | Each value by where it stands, a second look at a blank, clock and title left out. | fix-a 450f040f5 · TablePlacesTest, ReceiptsOnDeviceTest |
| One photo at a time: four receipts can't become one sheet. | BUG | annoying | CODE | ScanCsvScreen.kt:128 | Several, one row each, as iPhone's ManyReceiptsView. | port: several receipts picked together are checked in a list and go into one sheet or one Excel file (ManyFiles) |
| "Save as Excel" and "Save CSV" don't save: they open the share sheet, with no look at the file first. | BUG | small | CODE | ScanCsvScreen.kt:180, :304-308 | Show it, then Save and Share. | fix-a f592b111 |

### Redact (`pdfredact`)

36 boxes in 3 pages; the file has no readable text left at all, so nothing can be lifted out.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| It says "Redacted, the hidden text is gone" while a bar under it still says "Checking the hidden words are really gone". That took over 2 minutes on the emulator, with no Stop. | BUG | annoying | SEEN | tools/pdf/PdfRedactScreen.kt | Say it once the check is done. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| A finger on the page draws instead of scrolling, and the page fills most of the screen, so the "Redact & preview" button below it is hard to reach. My swipes up the middle never got there. Only a swipe in the narrow edge beside the page can scroll. | BUG | annoying | SEEN | tools/pdf/PdfRedactScreen.kt:108-110. The same in Annotate (PdfAnnotateScreen.kt:135) and in Sign. | Keep the main button fixed at the bottom of the screen. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| "Find personal details" blacks out whole lines: the rent clause and the deposit went, but the tenant's name, Sam Taylor, stayed. | BUG | annoying | SEEN | tools/pdf/PdfMarks.kt, the finder | Box the number or address only, and offer names. | fix-a 86b02d0 · PdfMarksTest |
| A PDF with a password: "It may be damaged or locked with a password", and nowhere to type it. | BUG | annoying | SEEN | tools/pdf/PdfCore.kt | Ask for the password. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| Back loses every box with no warning. | BUG | annoying | CODE | tools/pdf/PdfRedactScreen.kt, all kept with remember | Keep the work, or ask. | fix-a 86b02d0 |

### Annotate (`pdfannotate`)

A drawn line is in the file and the words stay selectable. Highlighting was not hit by my drags, so it is untested.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| Swiping up the page to reach "Apply & preview" draws a line down the page each time (19 marks in my run). The button wasn't reached. | BUG | annoying | SEEN | tools/pdf/PdfAnnotateScreen.kt:135-138 | Button fixed at the bottom; two fingers scroll. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| "Start again" on the finished page only goes back to editing, the same as the button under it (Redact, Sign and Form too). | BUG | annoying | CODE | tools/pdf/PdfCore.kt | Start again = choose a PDF. | fix-a 6e74f2a |
| "Save to my files" never says it saved, and says nothing if it fails. All PDF tools. | BUG | small | CODE | tools/pdf/PdfCore.kt:110-112 | "Saved", or why not. | fix-a 6e74f2a |

### Convert (`pdfconvert`)

A 3-page PDF became 3 sharp photos; a table became a right .xlsx (numbers as numbers).

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| A PDF with a password shows "locked.pdf · 0 pages". "Turn into photos" then does nothing at all, and there is no way to pick another file except leaving. | BUG | blocks the job | SEEN | PdfConvertScreen.kt:167. Still in port. | Ask for the password, or say it's locked with a button to Protect, and always offer "Choose a different PDF". | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| "Turn into text" ignores the pages you chose, and when a PDF mixes typed and scanned pages only the typed words come out. | BUG | wrong result | CODE | tools/pdf/PdfConvertScreen.kt:198 and :66-67 | Use the chosen pages, and read the scanned ones too. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| After turning 3 pages into photos the bright "Share" sends only page 1. The button for all 3 is the last one, under "Start again". | BUG | annoying | SEEN | PdfConvertScreen.kt:125 | Share and Save mean all pages. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| Leave and come back: the photos are gone. | BUG | annoying | SEEN | PdfConvertScreen.kt (state not kept) | Keep the last result. | fix-a: the job goes on, and the result waits on the page and under Results in My stuff until it is saved or cleared. The iPhone loses it too (PDFConvertView.swift): an iPhone bug. · JobsKeepOnDeviceTest |
| Only page 1 of the photos is shown; the iPhone shows them all. | GAP | small | SEEN | PdfConvertScreen.kt | A grid of pages. | fix-a 6e74f2a · JobsKeepOnDeviceTest |

### Organize Pages (`pdfpages`)

Contract plus scan, reversed: 6 pages in the right order in the file.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| Leaving loses the new order. | BUG | annoying | CODE | tools/pdf/PdfPagesScreen.kt, kept with remember | Keep the work. | fix-a 86b02d0 · asks first |
| A page moves one place per tap. In a 60-page file, page 60 to the front is 59 taps. | BUG | annoying | SEEN | PdfPagesScreen.kt | Hold and drag, plus "move to…". | fix-a 86b02d0 · PdfToolsTest |
| Only one PDF can be added at a time. | BUG | annoying | SEEN | PdfPagesScreen.kt:117 | OpenMultipleDocuments. | port |
| No "Fix upside-down pages". | GAP | small | CODE | iPhone PDFPagesView | Port it. | fix-a · ReadFixesOnDeviceTest, PdfToolsTest |

### Sign (`pdfsign`)

"Sign where it asks" put a signature and the date on all three pages; the signature is remembered.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| "Use this signature" drops one in the middle of the page at once; then "Sign where it asks" adds the right ones and leaves the first behind, so the signed file has a stray signature over the page. | BUG | wrong result | SEEN | tools/pdf/PdfSignScreen.kt | Take the untouched first one away when the lines are signed. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| The signature box opens half under the bottom edge, and a finger in it or on the page draws or does nothing, so "Use this signature" is out of reach until you find the edge to scroll by. | BUG | annoying | SEEN | tools/pdf/PdfSignScreen.kt, PdfUi.kt:163-185 | Open the pad as its own page with its buttons in view. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| "Sign where it asks" is cut to "Sign where it". | LOOKS | small | SEEN | tools/pdf/PdfSignScreen.kt | One line each. Port says buttons grow. | port 4a534114 or earlier (read, not tested here) |

### Protect (`pdfprotect`)

Locked with AES-256: the right password opens it, a wrong one doesn't. Unlocking works, and a wrong password gets a plain word.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| It opens with a CONFIDENTIAL watermark and a password both switched on. With no password typed the Protect button is grey and nothing says why. | BUG | annoying | SEEN | tools/pdf/PdfProtectScreen.kt | "Type a password, or switch it off". | fix-a 4a4deac |
| "Bottom edge" is cut, and the strength slider is squeezed beside the colours. | LOOKS | small | SEEN | tools/pdf/PdfProtectScreen.kt | Own line. | fix-a |

### Make Searchable (`pdfsearchable`)

A 3-page scan came back with every word right when searched.

### Fill a Form (`pdfform`)

The file holds the answers.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| After "Fill & preview" the picture shows an EMPTY form: no text, no tick, no choice. The file itself is filled. Anyone would think it failed. | BUG | wrong result | SEEN | tools/pdf/PdfCore.kt:71-77 draws the page with PdfRenderer, which leaves form answers out. | Draw it with pdfbox, or from a flattened copy. | fix-a 6e74f2a · PdfFixesOnDeviceTest |
| A form with no real boxes can't be filled here. The iPhone reads its lines and makes the boxes. Port says done (cb783d0e). | GAP | annoying | CODE | iPhone PDFFormView | As port. | port cb783d0e (read, not tested here) |
| The choice shows as "[Monthly]" with brackets, and its list is see-through over the fields. | LOOKS | small | SEEN | tools/pdf/PdfMarkup.kt:230 | Take the value out of the list. | fix-a, fix-b |

### Receipts & Bills (`sorted`)

An electricity bill was read right ($142.67, due Jan 8 2027) and was still there after a restart.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| An appointment letter for Jan 12 2027, 2:30 PM is given the date the letter was written (Dec 10 2026), then says "That moment has passed". | BUG | wrong result | SEEN | tools/sorted/SortedEngine.kt:48 keyDate. It should take the next date still to come, so the appointment's own date was not recognised; the cause is not traced | Prefer a date with a time or near "appointment", "due", "on". | fix-a 119957e · PaperKindsTest, PapersOnDeviceTest |
| A photo that can't be opened does nothing: no message. | BUG | annoying | CODE | SortedScreen.kt:78 returns in silence. Still in port. | Say so. | fix-a 4a4deac |
| The photo is opened on the main thread, so the page stands still with a big one. | BUG | annoying | CODE | SortedScreen.kt:78 | Off the main thread. | fix-a 4a4deac |
| One photo at a time. | BUG | annoying | CODE | SortedScreen.kt:84. Port: several. | As port. | port (one after another) |
| The whole raw text comes before the answer and pushes it under the fold; "Make sense of it" stays bright once done. | LOOKS | annoying | SEEN | tools/sorted/SortedScreen.kt | Answer first, text folded away. | fix-a · GapsOnDeviceTest |

### Search My Photos (`memory`)

"milk", "electric bill" and "cat" each found the right photo.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| The keyboard's tick doesn't search; only the Search button does. | BUG | annoying | SEEN | tools/memory/MemoryScreen.kt | Search on the tick, and as you type. | fix-a 4a4deac |
| Each result's picture is opened on the main thread, so a long list will stutter. | BUG | small | CODE | tools/memory/MemoryScreen.kt | Load them in the background. | fix-a f592b111 |
| The page is called Memory; the tile says Find a photo; the iPhone says Search My Photos. | LOOKS | small | SEEN | ui/HomeScreen.kt | One name. | port e60f8244 (read, not tested here) |

### Warranty & Receipts (`receipts`)

Delete says "Recently deleted"; the test notice came.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| A $784.28 receipt was read as 2210.24, and the claim pack prints that. | BUG | wrong result | SEEN | tools/receipts, ReceiptRules.kt | Pair words and amounts by row (port does this; test with warranty.jpg). | port, fix-a 119957e · PapersOnDeviceTest |
| "2 YEAR MANUFACTURER WARRANTY" is on the receipt, but "No warranty" is picked. | BUG | wrong result | SEEN | tools/receipts/ReceiptKeeperScreen.kt | Read "N year" near "warranty" and "return within N days". | fix-a 119957e · PapersOnDeviceTest |
| WRONG MONEY: ₹1,065.76 is filed as 65.76, ₹640.00 is read as 7640.00, a German 16,55 as 58.03, a blurred 186.38 as 3.25, none with a warning. | BUG | wrong result | SEEN | receipts/ReceiptRules.kt; the reader gives F, 7, 1, { or * for ₹ and puts spaces inside amounts | Amounts as printed in every grouping; a sign taken off only when the sums say so; "Check this total" when nothing bears it out or the photo is too blurred; no total made up. | fix-a 450f040f5, 3cdd39660 · ReceiptWordsTest, ReceiptsOnDeviceTest, OneReaderOnDeviceTest |
| 05/12/2026 on a rupee receipt becomes 12 May. | BUG | wrong result | SEEN | receipts/ReceiptVault.kt, power/CaptureEngine.kt | The day first where the paper's country writes it so, else by the phone's region. | fix-a 450f040f5 · same tests |
| A German receipt read perfectly is "not a receipt". | BUG | wrong result | SEEN | power/CaptureEngine.kt classify | Total, tax and till words in all nine languages, and readers for Hindi, Japanese and Chinese. | fix-a 450f040f5 · same tests |
| Split a bill lists the total and both tax lines as things people ate, in dollars for euros. | BUG | wrong result | SEEN | billsplit/BillSplitScreen.kt | The same rules, the receipt's own money, tax already in the prices not added again. | fix-a 450f040f5, 39e7b1cab · ReceiptsOnDeviceTest |
| Back from a receipt leaves the whole tool, and an unsaved one is lost. | BUG | annoying | SEEN | tools/receipts/ReceiptKeeperScreen.kt has no BackHandler. Still in port. | BackHandler, and ask before dropping one. | fix-a 119957e |
| The items list holds the shop, its address, the serial number and "RETURN WITHIN 30 DAYS". | BUG | annoying | SEEN | ReceiptRules.kt | Only lines with a price. | fix-a 119957e · PapersOnDeviceTest |
| The date read off the receipt can't be changed, though the warranty and the return day are counted from it. A receipt with no date gets today. | BUG | annoying | CODE | ReceiptKeeperScreen.kt:279 | Tap the date to change it; say when it was guessed. | fix-a 119957e |
| One receipt at a time. | BUG | annoying | CODE | ReceiptKeeperScreen.kt:133 | Several. | port (one after another) |

### Text Studio (`textstudio`)

Fix put five spelling slips right (not the small t in "thursday"); reply and subject lines are usable.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| "Make it shorter" dropped the request itself: "Can you send me the budget file by Friday?" went and only the background stayed. | BUG | wrong result | SEEN | tools/textstudio/TextStudioScreen.kt:122, TextRules.kt | Never drop a question or a date. | fix-a 267c366 · TextRulesTest, WordsOnDeviceTest |
| "Rewrite, more formal" gave back the very same words and said "Rewritten". | BUG | annoying | SEEN | tools/textstudio/TextRules.kt:92-96 only swaps slang and short forms | Say nothing needed changing, or change "Can you" to "Could you please". | fix-a 267c366 · TextRulesTest |
| Text and result are gone when you leave and come back. | BUG | annoying | SEEN | tools/textstudio/TextStudioScreen.kt:107 | Keep the draft. | fix-a 267c366 · WordsOnDeviceTest |

### Think it through (`thinking`)

A to-do list and a worry are handled well.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| "Plan a 3 day trip to Boston with two kids", "plan a birthday party" and "my landlord won't fix the heating, what do I do" all answer "This one needs an AI model" and nothing more. | BUG | blocks the job | SEEN | tools/thinking/ThinkBrain.kt:403. The iPhone always gives an answer. | Give a starter plan for trips, parties and disputes, never an empty page. | fix-a 154ad3b · ThinkBrainTest, WordsOnDeviceTest |
| Denver or Chicago: no for or against and no pick, only empty boxes, and "My lease ends in March" became part of the second option's name. | BUG | annoying | SEEN | tools/thinking/ThinkBrain.kt | End the option at the full stop and fill in what the text says. | fix-a 4a4deac · ThinkBrainTest |
| A big empty gap above and below "New", so the answer starts under the fold. | LOOKS | annoying | SEEN | tools/thinking | Remove the gap. | fix-a 37982399 |
| The header still describes an older tool ("deduped tasks, each already wired to your phone's apps"). | LOOKS | small | SEEN | ui/HomeScreen.kt:164 | The iPhone's words. | port e60f8244 (read, not tested here) |

### Medicine Reminders (`medreminder`)

Kept after a restart; the notice has Taken and Snooze.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| A medicine added at 11:51 for 8:00 is at once "Missed?" in red and counts as 0 of 1. | BUG | annoying | SEEN | tools/health | Start counting from the next time. | fix-a 4a4deac · MedLogicTest |
| The test notice isn't marked as a test. | BUG | small | SEEN | tools/health | Add "Test". | fix-a 4a4deac |
| At the largest text the two lines of the name run into each other and the bar shows only "Medicine". | LOOKS | small | SEEN | ui/PowerTool.kt:101, :114 | A line height that follows the size. | port e60f8244 (read, not tested here) |

### Price Watch (`pricewatch`)

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| With no price found on the page it still starts to watch, and the test notice says "example.com is 0". | BUG | wrong result | SEEN | tools/pricewatch | Say no price was found and ask for the number. | fix-a 267c366 · PriceWatchTest, ReadFixesOnDeviceTest |
| "Watch a page" touches the example card above it. | LOOKS | small | SEEN | PriceWatchScreen.kt | 8 dp. | fix-a |

### Photo to Checklist (`planner`)

Lists were kept after a restart.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| "Return library books by Dec 30" gets no date, and "Pick up Leo at 4pm" no time, so Today and This week stay empty after 10 things were added. Only weekday names, today and tomorrow are understood. | BUG | wrong result | SEEN | tools/planner/BoardReader.kt:143-155 | Read month and day, 12/30 and times. | fix-a 8f31901 · BoardReaderTest, PapersOnDeviceTest |
| An empty box on the board is read as a letter: "J Buy paint", "J Pick up Leo". The heading "Saturday" became a task. | BUG | annoying | SEEN | tools/planner/BoardReader.kt:88 knows only o, O, 0 and D | When several lines start with the same lone letter, drop it. | fix-a 8f31901 · BoardReaderTest |
| One photo at a time. | BUG | annoying | CODE | PlannerScreen.kt:208 | Several. | port (one after another) |
| No "To Reminders", and no test of the 8:00 note until it is on. | GAP | annoying | CODE | iPhone PlannerView | Tenzy's own reminder for each item. | fix-a: Android has no Reminders app to send to, so each item with a day gets a Tenzy reminder; Test run is there before the note is on · PlannerLogicTest, GapsOnDeviceTest |

### Morning Summary (`brief`)

Switched on, Test run sent a notice marked Test.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| No weather or what to wear, and the time and test aren't shown until it's switched on. | GAP | annoying | SEEN | tools/brief | Show them with the switch off. | fix-a: the time and Test run before it is on · GapsOnDeviceTest. The weather can't be done: Android has no weather service of its own, so the person's place would go to a weather company (docs/ANDROID-PARITY.md, NoWeatherPromiseTest) |

### Mood Diary (`daydiary`)

Mood, words and voice note kept after a restart.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| The PIN page is see-through and calls itself "My Day". | BUG | annoying | SEEN | DayDiaryScreen.kt:282-287 | Solid ground, right name. | fix-a 2c0db239f · SweepOnDeviceTest |

### Plan My Day (`untangle`)

A sensible plan; picture and calendar file shared.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| The plan is gone once the app is closed. | BUG | annoying | SEEN | tools/untangle/UntangleScreen.kt:97, kept in memory only | Save today's plan. | fix-a 4a4deac |

### Menu Assistant (`menu`)

The emulator is slow, so a phone may manage. It read a receipt in under 10 s there.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| A clear one-page menu was never read: after a minute "Reading this menu is taking too long", four times out of four, and nothing of what it had read was shown. | BUG | blocks the job | SEEN | tools/menu/MenuScreen.kt:98, the time limit; MenuOcr.kt reads the photo many times | Read once and show it, then improve; at the limit show what there is. | fix-a 154ad3b · PapersOnDeviceTest |

### Business Cards (`cards`)

Two of three cards right; Save all adds each once and skips those already there.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| The first card is saved as "Brightwave Solar", with no company and no "Maria Lopez". | BUG | wrong result | SEEN | tools/cards, CardReader | As Data Grabber. | fix-a 119957e · PaperKindsTest, ReadFixesOnDeviceTest |
| Three cards in one photo become one person: Brightwave Solar, Head of Sales, at Studio Nair. | BUG | wrong result | SEEN | tools/cards | Split the photo by card, or say "one card per photo". | fix-a 119957e · CardsTogetherTest, PapersOnDeviceTest |
| "My cards have a back side" is cut by its switch, and the switch hangs over the edge of the card. | BUG | annoying | SEEN | BusinessCardsScreen.kt:211, Theme.kt:556. Still in port. | Give the words the space left over (weight) and let them wrap. | port 61da02a7 |

### Make a Zip (`zipmaker`)

Six files in, six files out, right names, location removed.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| After Save nothing says it saved. | BUG | small | SEEN | tools/zip/ZipScreen.kt | "Saved". | fix-a 6e74f2a |
| A video has a page icon. | LOOKS | small | SEEN | tools/zip/ZipScreen.kt | Its first picture. | fix-a: a film sign |

### Video Studio (`videofx`)

Golden hour on a 5-second clip took under a minute and the file plays; Share and Save are both there.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| After choosing a video the page doesn't show it. The first thing is a slider "How much" that does nothing yet, and Preview and Save are grey. | BUG | annoying | SEEN | tools/videofx | The video on top; slider after a style is picked. | fix-a f592b111 |
| "Party" shows an empty box for its picture on Android 11 (here and in Beat Reel). | LOOKS | small | SEEN | the mirror-ball sign isn't on older phones | Another picture. | fix-a |

### Social Video (`post`)

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| A tall clip that needs no change: "Ready for TikTok", then a box "Can't play this video". Posting, keeping and sharing use the same missing file (read, not watched). The app takes the photo picker's address for a file on disk, and there is no such file. This will happen on any phone. | BUG | blocks the job | SEEN | tools/postit/PostIt.kt:174 `out += File(cur.path)`. Still in port. | Copy the picked video into the app's cache first. | fix-a 6e74f2a · SocialVideoOnDeviceTest |
| A normal wide 10-second video: "That couldn't be made from this video, try another", within seconds, and again on Try again. The cause is being looked at in the next run. | BUG | blocks the job | SEEN | tools/builder/VideoSteps.kt:131-142, called from tools/postit/PostIt.kt:168. The same clip was made tall in Video, which crops instead. | If the blurred edges fail, crop or add plain bars, and never end here. | fix-a 4a4deac · SocialVideoOnDeviceTest |
| One video at a time, and after it fails there is no button to choose another. | BUG | annoying | SEEN | tools/postit/PostItScreen.kt:125, :133 | Add it. | fix-a 6e74f2a |
| 14 app tiles come first; "Choose a video" is under the fold, so the first screen has no way to start. The apps are shown as single letters (T, I, F). | LOOKS | annoying | SEEN | PostItScreen.kt:160-193 | Video first, apps after; real app marks where allowed. | fix-a: the video first. Real app marks are left out: they are the companies' trademarks · GapsOnDeviceTest |

### Funny Moments (`funny`)

Record scratch: freeze, words and sound in the file, 12.6 s.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| The finished video can't be saved, only shared. | BUG | annoying | CODE | FunnyScreen.kt:103. Still in port. | Save next to Share. | fix-a 4a4deac |
| Progress has no time left. | LOOKS | small | SEEN | tools/studio/StudioParts.kt | As other tools. | fix-a 4a4deac |

### Beat Reel (`beatreel`)

5 clips and photos became a 19-second tall reel with music in 2 min 16 s on the emulator; the file plays.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| The finished reel can't be saved, only shared. | BUG | annoying | SEEN | BeatReelScreen.kt:71. Still in port. | Save next to Share. | fix-a 4a4deac |
| After "Make my reel" the progress and Stop are under the bottom edge of the screen; only a sliver of a line shows. | BUG | annoying | SEEN | BeatReelScreen.kt:95-103 | Scroll to it, or put it in place of the button. | fix-a 4a4deac |
| "Share" where the iPhone has "Post it", which goes on to the right app. | GAP | small | SEEN | BeatReelScreen.kt:71 | Offer Social Video. | fix-a: Post it, for reel, trailer and joke (built, not tapped in a test) |
| The finished tall video sits against the left edge with an empty strip beside it. | LOOKS | small | SEEN | StudioParts.kt ResultPlayer | Centre it. | fix-a 4a4deac |

### Movie Trailer (`trailer`)

4 clips became a trailer in 6 min 13 s on the emulator.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| The finished trailer can't be saved, only shared. | BUG | annoying | SEEN | TrailerScreen.kt:69. Still in port. | Save next to Share. | fix-a 4a4deac |
| Progress and Stop are under the bottom edge after "Make my trailer". | BUG | annoying | SEEN | TrailerScreen.kt | As Beat Reel. | fix-a 4a4deac |

### Animate (`animate`)

Five photos became a 13-second tall video. It took over 8 minutes on the emulator.

| Finding | Kind | How bad | Evidence | Where | Good fix | Fixed in |
|---|---|---|---|---|---|---|
| While it works there is a thin line and Stop: no words, no time left. | BUG | small | SEEN | tools/animate | WorkProgress. | fix-a 4a4deac |
| The finished tall video sits against the left edge. | LOOKS | small | SEEN | tools/animate | Centre it. | fix-a 4a4deac |

