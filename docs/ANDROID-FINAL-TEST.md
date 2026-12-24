# Android: the last test before the store, by someone who fixed none of these tools

Cases written on 23 Dec 2026 before reading any of the fixers' tests. Each says what an ordinary person would expect. Results go in the last column.

Phone: Android 14 emulator, driven one tap at a time from outside the app. "Free" is a second phone without Pro. All files are made up.

## Where it stands

Tested commit: f051058d8 (both repair branches joined). Runs: [51396676113](https://github.com/manan99991/putt-party-play/actions/runs/51396676113) (Pro) and [51396681200](https://github.com/manan99991/putt-party-play/actions/runs/51396681200) (free). Every step's pictures and what the page said are on the branches `tenzy-hands-out` and `tenzy-hands-out-free`, one folder per step; "P014" below is step 14 of the first, "F011" step 11 of the second.

<!--RESULTS-->
## Wrong, worst first

**The frozen candidate is b4ac00165** (build 51463041133, green). I repeated every fault below marked Fixed on it, except 11 (the slow phone) and 24, which I last saw right on e1be425ac. All held. Steps P054-055 (receipts, table, 30 photos, chat, video, locked and empty PDF, copies, full phone; branch `tenzy-hands-out`) and F033 (free phone, large text, autorun, no internet; run [51464455857](https://github.com/manan99991/putt-party-play/actions/runs/51464455857)). Sentence sets 8 and 9 ran on [51464452565](https://github.com/manan99991/putt-party-play/actions/runs/51464452565), branch `tenzy-hands-out-b`.

Faults as found on f051058d8. 4, 10 and 14 are fixed as sentences (P042, P047). **Fixed** means I saw it fixed myself, on the phones built from 2f634092a (runs [51442218681](https://github.com/manan99991/putt-party-play/actions/runs/51442218681) and [51442224656](https://github.com/manan99991/putt-party-play/actions/runs/51442224656), steps P039-041 and F025-027), or on the port branch and fix-a's branch together (497295749, runs [51447397904](https://github.com/manan99991/putt-party-play/actions/runs/51447397904) and [51447401359](https://github.com/manan99991/putt-party-play/actions/runs/51447401359), steps P042-046 and F028-030).

| # | What happens | What it should do | Step | Who has it |
|---|---|---|---|---|
| 1 | A rupee receipt for 1,065.76 is listed, added to the expense sheet and sent to Excel as **65.76**. The reader takes the rupee sign for an "F" and the rule then drops "1,". Its date, 05/12/2026, becomes 12 May | 1,065.76 INR, 5 December, or marked "needs a look" | P008, P012-014 | receipts (fix-a). **Fixed** (F028: 1065.76, 5 Dec 2026) |
| 2 | Keep it as a receipt, German receipt of 16.55: fills in **58.03** (every number added up) and today's date. No warning | 16.55, 3 Dec 2026 | P029 | receipts (fix-a). **Fixed** (P044: 16.55, 3 Dec 2026) |
| 3 | Copy a table: when one cell isn't read, the rest of the row slides left, so **prices stand under Qty in the saved Excel file** (2 of 6 orders). The clock "9:41" becomes the heading; order numbers are added up | Each value under its own heading, a blank where a cell wasn't read | P020-021 | table reader (fix-a). **Fixed** (P043: every value under its heading in the Excel file) |
| 4 | Describe it: "take the password off a pdf and shrink it" builds Shrink + **Lock with a password**, the opposite | Take off, then shrink, or say it can't | P023-024 | Describe it (af3446) |
| 5 | Make one PDF from 30 photos gives **20 pages** and one grey line. "Do the other 10" is under 20 rows and makes a second PDF | One PDF, 30 pages | P025, P029 | Build / BuilderScreen (af3446). **Fixed** (P042: 30 pages) |
| 6 | That PDF is **55 MB** for 5.6 MB of photos: they're stored unpacked | About the size of the photos | P025 | ChainRunner.onePdf (af3446). **Fixed** (P042: 7.0 MB for 30 photos; still about as big as the photos) |
| 7 | Join screenshots: three chat shots that overlap by 350 px. Says shots 1 and 2 share nothing, and **messages come twice** (6802 px tall, about 5770 is right) | One chat, nothing doubled | P021 | StitchEngine (fix-a). **Fixed** (P046: messages 1 to 43, each once, 5840 px) |
| 8 | A German receipt, read perfectly, is called "not a receipt" and left out | Read: SUMME, MwSt | P008, P014 | receipts (fix-a). **Fixed** (F028: read, tax 1.48) |
| 9 | Split a bill, same receipt: the sum and both tax lines are listed as dishes, so the bill is about double; dollars instead of euros | Four dishes, 16.55 EUR | P029 | receipts (fix-a). **Fixed** (P046: four items, EUR 16.55) |
| 10 | Describe it: "remove the background and put me on a beach" builds the cut-out only. The beach is dropped without a word | Say what's missing | P023-024 | Describe it (af3446) |
| 11 | Slow phone: reading is given up after 10 seconds a photo, then "Looking for receipts..." just vanishes. Nothing says four receipts weren't read | "Couldn't read 4 photos. Try again" | P010-011 | PaperFinds, ManyFiles (af3446). **Fixed** (P051: over 100 s a photo, waits, says how far, reads right) |
| 12 | A PDF with a password, Open: "can't be opened on this phone's viewer" | Ask for the password | P017 | File Viewer (af3446). **Fixed** |
| 13 | Free phone: a shared photo or video lists Pro tools without a Pro mark; only tapping tells | A Pro mark in the list | F011 | share page (af3446). **Fixed** |
| 14 | "Join 3 pdfs, number the pages and lock" is refused whole because of the page numbers | Build the rest, say what's missing | P023 | Describe it (af3446) |
| 15 | An empty PDF is offered every PDF tool; Open shows Hex and "Ask us to support this file type" | "This file is empty" | P016-017 | File Viewer (af3446). **Fixed** |
| 16 | Largest text: Home's tiles are cut to "Phot", "Vide", "Audi" | Whole words | F002 | HomeTabsScreen (af3446). **Fixed** |
| 17 | A shared screenshot of a table has "Copy a table" as job 14, two screens down | Among the first jobs | P016-017 | share page (af3446). **Fixed** (P061: "Copy the table" is the first card) |
| 18 | Edit a video, Shrink: a 15.2 MB clip opens with 25 MB picked and comes out at **20.3 MB**, bigger than it went in | Never bigger; a limit below its size | P032 | video tool (fix-a). **Fixed** (P046: starts at 10 MB, 8.8 MB out, 14 s, upright) |
| 19 | Keep it as a receipt, blurred photo of 186.38: fills in **3.25**, an item's price, and today's date. No warning | 186.38, or empty with "check this" | P032 | receipts (fix-a). **Fixed** (P044: 86.38 with "Check this total". The number is still wrong, but it asks) |
| 20 | Free up space: "0 videos ... your photos are tidy" on a phone with 3 videos. Only pictures were allowed, and it doesn't say so | Ask for videos too | P035-036 | CleanupEngine (fix-a). **Fixed** (F030: it now checks the 3 videos) |
| 21 | Free up space misses two pairs of the same picture, saved again as a messenger does. The iPhone finds them | The iPhone's rule (sameContent) | P035-036 | CleanupEngine (fix-a). **Fixed** (F029: both pairs, one of each kept) |
| 22 | A full phone: "Couldn't convert this video. It may be protected or damaged" | Say the phone is full | P031 | video tool (fix-a). **Fixed** (P045: "Your phone is full") |
| 23 | Home's box: "autorun" finds "No tool does that yet", though Smart autoruns exists | Offer Smart autoruns | F020 | Home (af3446). **Fixed** (F033: Smart autoruns first) |
| 24 | Lock a PDF: "Watermark every page, CONFIDENTIAL" is already on. Someone who only wants a password sends a stamped contract. The iPhone starts the same way (PDFProtectView, useMark = true) | Off until asked for, on both phones | P040-041 | Lock a PDF (sent to af3446). **Fixed** (P048: off until asked for) |
| 25 | Free phone: Home's "Medicines, Never miss a dose, Add" has no Pro mark and leads to the Pro page | A Pro mark | F026 | Home (af3446). **Fixed** (F033: PRO beside the button) |
| 26 | Translate without internet: "Downloading the Spanish pack" for the 75 seconds I watched, never that there's no internet | "No internet" at once | F027 | Translate (sent to af3446). **Fixed** (F033: "Couldn't download... Connect once" within 8 s) |
| 27 | Large and largest text: a shop's name breaks inside the word ("GREENFI / ELD") on the receipts card | Break between words | F025 | ManyFiles (af3446). **Fixed** (F033: whole words, except a very long one at the largest size) |
| 28 | Free phone, Describe it: the "This will:" page doesn't say a step is Pro. Tapping Build it opens the Pro page | A Pro mark on the step, before the tap | F032-033 | Describe it (af3446). **Fixed** (F034: PRO beside the step) |
| 29 | Describe it: "under 200 KB" can give 201.6 KB, because the limit is worked out as 204.8 KB. | Never over the size said | P056, P058 | Chain.kt line 995 (af3446). **Fixed** (P061: 149 KB and 174 KB) |
| 30 | My tools: tools for different sizes have the same name, "Shrink to size". | The size in the name | P057 | Describe it (af3446). **Fixed** (P061: "Shrink to 300 KB", "Shrink to 200 KB") |
| 31 | **A built tool that turns a photo of a table into a spreadsheet still makes the old wrong file**: prices under Qty in 2 of 6 orders, two quantities missing, the clock "9:41" as the heading. Copy a table itself is fixed (fault 3); the steps Read the words + Text to spreadsheet don't use that fix. The iPhone's steps give the right file. **Open** | The same table reader behind both | B005 | Build steps (fix-a, af3446) |

![Receipts: list, Excel, Keep receipts, Split a bill](final-test/receipts.jpg)
![Copy a table, its Excel file, Join screenshots](final-test/table.jpg)
![30 photos into one PDF, its end, a locked PDF, an empty PDF](final-test/thirty.jpg)
![Describe it: password off, a sentence](final-test/describe.jpg)
![Free phone: no Pro mark, then the lock](final-test/free.jpg)
![Now: free Home at three text sizes, receipts at the largest, autorun found, the plan page](final-test/home-free.jpg)

## Not tested

- Anything after d7df3d36d.
- A real phone, the real camera, real notifications, Play purchases. Everything ran on an Android 14 emulator.
- Reading a QR code from a photo (P7), a real run of Show it once (B3), turning an autorun on overnight, Spanish pages (X5), and the 40-page PDF beyond opening, signing, locking and keeping pages.
- What Free up space says when videos are refused: Android gave the permission without asking.

## Works

- First start on a new phone without any permission: clear, optional, gets to Home (P001, F001).
- "Medicines" is whole at large and largest text (F002).
- All helpers: 92 helpers, 8 groups, counts right, nothing listed twice (F014).
- Dark, crooked receipt: Greenfield Hardware, 28 Nov 2026, 186.38, tax 13.41, Visa (P004). Long receipt 118.45 USD, 19 Dec. Excel file opens and matches the page (P014).
- Adding to the expense sheet, opening My sheets (P014).
- Files with no ending are known for what they are; HEIC opens (P016).
- PDF password: a wrong one is said to be wrong, the right one works; the saved file opens without (P018).
- Excel, Word, German CSV (1.234,50 kept) and zip are shown readable (F011).
- Bill photo: Northside Water & Sewer, 75.45, due 9 Jan 2027, reminder the day before (P020). Business card: name, job, company right (P029).
- Describe it: 300 KB and no location, PDF into Spanish, GIF without sound, receipts into Excel, black and white, email at the end (P022-024). Pizza and renaming files are plainly refused.
- Leaving in the middle of 30 photos, coming back, turning the phone: the job goes on and finishes (P025).
- Refused camera, photos or microphone: says what's missing and has Open settings (P028).
- Without internet: receipts, scan and downloaded languages work (F015-018).
- Phone with 60 MB left: the PDF is still made (P030).
- Turning the phone while typing, and the phone closing the app in the background: the words are still there (P031).
- Hide faces: the face is covered in the saved file, and nothing hidden is left in it (P032).
- GIF: 3 seconds, 20 frames, 480 x 270, plays (P037).
- Own tool: described, saved, counted in My stuff, and offered first when a photo is shared (P037-038).
- Smart autoruns: all 12 explain themselves, with a time and a Test run. The receipts one asks for photos, counts as it goes and finds the blurred receipt with "No day could be read" (P034-035).
- German: share pages, receipts and jobs are fully translated (F022).
- Make a PDF searchable: 34 words found, really in the saved file (P040). Sign a PDF: the name is on page 1 of the saved file, all 40 pages are there (P041).
- No crash in the app's crash log in my steps. The owner found one after f051058d8 (joining photos into one PDF closes the app on 2f634092a and b5fb5921b) and says it's fixed; I haven't tried that yet.

## Newest: e11919bb8 (24 Dec, release candidate 1.0.25)

Phones: [51658475640](https://github.com/manan99991/putt-party-play/actions/runs/51658475640) (steps 098-109), [51658479110](https://github.com/manan99991/putt-party-play/actions/runs/51658479110) (015-016), [51658482652](https://github.com/manan99991/putt-party-play/actions/runs/51658482652) (free, 038), [51683368414](https://github.com/manan99991/putt-party-play/actions/runs/51683368414) (110-113), [51683373097](https://github.com/manan99991/putt-party-play/actions/runs/51683373097) (free, 039).

**Answer: no, not this commit.** Faults 38 and 39 break privacy promises; 40 and 41 give wrong results.

| # | What happens | Step | Who has it |
|---|---|---|---|
| 38 | **"Hide faces and location" on a video: the copy still says where it was filmed**, though the page says it forgets that. Seen with a film without faces or words | 113 | af3446. Open |
| 39 | **Edit a video, To MP4: the place stays**, though the page says "Location and device details are dropped". Also seen, without a promise on the page that I know of: Mute, Shrink, Trim, Turn, Change a file's format | 098, 100, 110, 113 | af3446. Open |
| 40 | Calendar event: a day counted from another day loses its time. "at noon" and "9:30" become 09:00 to 09:00 the next day | 102 | af3446. Open |
| 41 | A French request about the last minute of a video gives "Keep only the first 60 seconds" | 015 (second phone) | af3446. Open |

Right: every old fault I repeated held (receipts, bill, tables, 30 photos, chat, video size, locked and empty PDF, copies, full and very slow phone, Pro marks, large text, no internet, 31:29 read aloud, 40:00 voice). "14 days from Nov 28" is 12 December. "The first minute" is 60 seconds. Two cut films are named as damaged at once, two films damaged inside when they are changed. All nine odd films came through 2x whole. **No hidden part of a film came through** in Mute, To MP4, Audio only, 2x, GIF, Turn, Shrink, Trim, Convert or Hide. Shrink big photos kept the place and put the originals in the trash. No crash of Tenzy; one crash of the emulator's own video reader.

Not proven: a smaller film taking its original's place, and "Smaller videos" with a failed save. This emulator can't make the smaller copy.

Sets 12 and 13 again (known sentences): 24 and 28 of 40.

## Before that: 34a053b55 (24 Dec, version 1.0.25)

Phones: [51597326573](https://github.com/manan99991/putt-party-play/actions/runs/51597326573) (steps 075-097), [51597330557](https://github.com/manan99991/putt-party-play/actions/runs/51597330557) (010-013), [51597335847](https://github.com/manan99991/putt-party-play/actions/runs/51597335847) (free, 035-037). A newer release commit is on its way; nothing here speaks for that one.

**Fit to try on a phone: yes, for this commit.** Nothing was lost, nothing crashed, and the old faults I repeated held.

- **Old faults:** receipts, bill, table, 30 photos into one PDF, chat, video size, locked and empty PDF, copies, full phone, very slow phone, Pro marks, largest text, no internet: all held.
- **Faults 32, 33, 34 and 36 are fixed.** The crooked table is right at 1 and 2.2 degrees, in Copy a table (2.2) and the built tool. The long text read aloud lasts 31:29. The 40-minute recording comes back as 40:00. The contact's family name is right.
- **Fault 35 is fixed for Run, not for Copy:** in a built tool, Copy still stands below the whole result (step 080). The Fix or rewrite text page itself wasn't tried again.
- **Fault 37 is still open:** "return the drill, 14 days from Nov 28" becomes an event on 28 November.
- **Originals, Shrink big photos:** with the place allowed, refused, and with only some photos allowed, the smaller copy kept the place each time (steps 083, 087, 088, 090). The originals went to the phone's trash after Android asked. A motion photo was left alone with the reason. In the refused case the place was still in what Tenzy read, so I never saw it act on a hidden place.
- **Originals, Shrink big videos:** the slow-motion film was left alone with the reason. The ordinary films were left too: "this phone couldn't make or check a smaller copy". So a smaller film taking an original's place was not seen here.
- **New speeds:** 10x faster gives 1.4 s from 14 s, with sound. 3x slower finished on the page, but I couldn't open its file.

| Set | App | Right | Right after one tap | Wrong, but shown in the plan | Plan and result differ | Refused though it can | First two | Asked one question that leads to the right plan |
|---|---|---|---|---|---|---|---|---|
| 12 | Android | 18 | 6 | 6 | 0 | 10 | **24 of 40** | 0 |
| 13 | Android | 16 | 12 | 7 | 0 | 5 | **28 of 40** | 1 (also under one tap) |

Same sentences as before, so this shows what changed and isn't a fresh test. "Plan and result differ" was not checked again with new runs of these sentences.

## Before that: 1e370ca88 (24 Dec, sentence sets 12 and 13, long inputs)

Phones: [51543492313](https://github.com/manan99991/putt-party-play/actions/runs/51543492313) (steps 064-074) and [51543496370](https://github.com/manan99991/putt-party-play/actions/runs/51543496370) (006-009). Answers were written and sealed before any run. The sentences stay out of this file until the iPhone is scored too.

| Set | App | Right | Right after one tap | Wrong, but shown in the plan | Plan and result differ | Refused though it can | First two | Asked one question that leads to the right plan |
|---|---|---|---|---|---|---|---|---|
| 12 | Android | 16 | 6 | 7 | 0 | 11 | **22 of 40** | 0 (one question asked, neither answer helped) |
| 13 | Android | 17 | 12 | 6 | 0 | 5 | **29 of 40** | 1 (also counted under one tap) |

**The bar (38 of 40) isn't met.** English: 32 of 54. Other languages: 19 of 26.

The 29 misses by cause: 12 everyday words not understood, so nothing or a far-off tool is offered; 8 a step missing or the wrong step, and not said; 5 a number or setting changed or dropped, and not said; 4 joining several files refused or left out.

20 built tools were tried on real files and I found no plan that differed from its result. I opened 14 of the finished files (one, read aloud, only for its length). The rest I saw only on the page, or they stopped with a plain reason. Two more tools couldn't be tried as described: their plan translates a PDF or a menu photo without reading it first, so the tool isn't offered when that PDF or photo is shared.

| # | What happens | Step | Who has it |
|---|---|---|---|
| 32 | **A printed table photographed slightly crooked gives a wrong spreadsheet.** 1 degree: rows split in two, a 6 read as 9. 2.2 degrees: 17 rows by 3 columns, prices and totals twice. Only "3 cells may be misread" is said. The same photo straight is right in Copy a table; in the ready-made tool only "Oak" is wrong ("0ak"; the empty price is empty on the paper too) | P064, P067-068, P074 | tables (fix-a). Open |
| 33 | **Read it aloud, as a step, reads about 3,900 of 30,000 letters** and says nothing | Pro phone | ExtraSteps.kt (sent). Open |
| 34 | **Change your voice: a 40-minute recording comes back as 10 minutes**, "Your new voice is ready". The limit is only on the empty page | Pro phone | SoundboardScreen.kt (sent). Open |
| 35 | Fix or rewrite text with 30,000 letters: the style buttons weren't reached in 60 swipes, nor Copy in 90 more. In a built tool Run is 31 swipes down | P071, P074 | text page (af3446). Open |
| 36 | A contact from a card with "..., DDS" gets the family name "DDS" | Pro phone | contacts (fix-a). Open |
| 37 | A calendar event from a to-do list puts a phone-call line in as the place | B008 | events (fix-a). Open |

Right: a rewrite of all 30,000 letters, an event with commas in it (also in Chicago time), a locked PDF of 40 pages, three scanned pages into one locked PDF. No crash in the logs.

## Before that: d7df3d36d (24 Dec)

Build 51506904069 is green. Phones: [51509945662](https://github.com/manan99991/putt-party-play/actions/runs/51509945662) (Pro, every fault again, P059-063), [51509951638](https://github.com/manan99991/putt-party-play/actions/runs/51509951638) (free, F034), [51512809662](https://github.com/manan99991/putt-party-play/actions/runs/51512809662) (sentence sets 10 and 11 and real files, B003-005).

- **Every earlier fault marked Fixed held on a repeat**, the very slow phone and the lock page included. New: a blurred receipt's date is now empty with "Check the date".
- One old fault is still there by another way in: number 31.

Two more fresh sets, their answers written and sealed before any run. The sentences are kept out of this file until both apps are done with them.

| Set | App | Right | Right after one tap | Wrong, but shown in the plan | Plan and result differ | Refused though it can | First two |
|---|---|---|---|---|---|---|---|
| 10 | Android | 28 | 4 | 6 | 0 | 2 | **32 of 40** |
| 11 | Android | 20 | 2 | 11 | 1 | 6 | **22 of 40** |
| 10 | iPhone (39d4bf564) | 24 | 4 | 10 | 0 | 2 | **28 of 40** |
| 11 | iPhone (39d4bf564) | 20 | 3 | 11 | 0 | 6 | **23 of 40** |

Bar: 38 of 40, and 0 where plan and result differ. **Not met on either app.** On Android 19 built tools ran on real files. One gave a wrong file: number 31.

## Describe it on the frozen candidate: the two sets that decide

80 new sentences on b4ac00165, typed into Home on a Pro phone; every plan was built. 24 weren't English. Bar: 38 of 40 right or right after one tap, and 0 where plan and result differ.

| Set | Right | Right after one tap | Wrong, but shown in the plan | Plan and result differ | Refused though Tenzy can | Right in the first two |
|---|---|---|---|---|---|---|
| 8 | 30 | 2 | 3 | 0 | 5 | **32 of 40** |
| 9 | 26 | 5 | 7 | 0 | 2 | **31 of 40** |

**The bar isn't met.** Nothing did the opposite of what was asked. Every sentence with its score: [describe-it-sets-8-9.tsv](final-test/describe-it-sets-8-9.tsv).

How "plan and result differ" was checked: in all 80 the built tool had the plan's steps. I ran 10 built tools on real files and opened 9 of the results (steps P056-058); only 4 of those sentences are from the two sets. Nine did what the plan said (the turned video only by what the page showed: 7.0 MB for "smaller than 8 MB"; I couldn't open that file; and a small name tag stayed readable-sized where the plan said "all writing"). **One didn't:** "make my photo black and white and shrink it to 200 KB" says "smaller than 200 KB" and gave 206,456 bytes (201.6 KB) for one photo, twice out of twice; another photo came out at 169 KB. The cause: KB is divided by 1000 and then multiplied by 1,048,576 (builder/Chain.kt line 995), so "200 KB" lets through 204.8 KB. An upload form with a hard limit refuses it.

Worst of the misses: "take where and when out of my photo and turn it into a pdf" leaves the location out of the steps (it says so, as "take where"); "hide the text but leave the faces alone" covers both.

Also seen: two tools for different sizes are both named "Shrink to size" in My tools, so nobody can tell the 300 KB one from the 200 KB one.

## Describe it, the seven earlier sets (278 fresh sentences)

Run through the planner alone, not on a phone. Each set was new when it was run; the owner then fixed what was wrong in it.

| Set | Right, or plainly said it can't | Wrong | Of those, without a word on the page |
|---|---|---|---|
| 1 | 26 of 40 | 14 | 10 |
| 2 | 28 of 40 | 12 | 9 |
| 3 | 28 of 40 | 12 | 8 |
| 4 | 29 of 40 | 11 (5 are refusals of things Tenzy can do) | 2 |
| 5 | 21 of 40 (one wasn't new) | 19 (9 are refusals or halves of things Tenzy can do) | 10 |
| 6 | 29 of 40 (one wasn't new) | 11 (10 are refusals or halves of things Tenzy can do) | 1 |
| 7 | 22 of 40 (two weren't new) | 18 (13 are refusals of things Tenzy can do) | 3 to 5 |

Before set 4 the owner changed the rule itself: a tool is built only when it starts from the thing that was named and every step was asked for. That took the silent mistakes from 8 to 2. What's left is mostly caution: "put these four photos in a grid" and "hide my kid's face in this video" are refused, though Tenzy has both. Set 5 did worse again: "take the sound from one video and save it as my ringtone" builds Remove the sound, the opposite. The mark set for this (at most 1 wrong, none silently) wasn't reached. Set 6 came close, set 7 not. What softens it: the page shows every step, tried on a sample, before anything is saved.

## The cases

| # | What the person does | What they'd expect |
|---|---|---|
| H1 | Opens Tenzy for the first time, free, no permissions given | Told what it is, gets to Home without being stuck |
| H2 | Reads Home; taps each thing on it once | Everything leads somewhere, nothing repeated or cut |
| H3 | All helpers: reads the whole list, opens each of group A's tools | Every one opens on a page that says what to do |
| H4 | Types what they need: "make photo smaller", "sign a pdf", "what did I spend", "scan", "qr", "asdfgh" | The right tool first; plain words when nothing fits |
| H5 | Largest text size | Nothing broken in two or cut ("Medicines") |
| S1 | Shares one crooked dark receipt (IMG_2041) | Offered receipt jobs first. Greenfield Hardware, 11/28/2026, $186.38, tax 13.41, four items |
| S2 | Shares four receipts, one in euro, one in rupees, one with a very long name | One sheet with four rows: 186.38 USD, 16.55 EUR (not 20.00), 1065.76 INR, 118.45 USD, right dates (3 Dec, not 12 March). Currencies never added together |
| S3 | Shares a blurred receipt | Says it can't read it, or marks what it isn't sure of |
| S4 | Shares 30 photos | Sensible jobs for 30, all 30 used or told how many |
| S5 | Shares a 40-page PDF | PDF jobs; the page count is right |
| S6 | Shares a PDF with a password | Asks for it, wrong one is said to be wrong, right one works |
| S7 | Shares an iPhone photo (HEIC) | Opens; can become a JPG that opens anywhere |
| S8 | Shares a screenshot of a table | Offers a spreadsheet; 6 orders, 5 columns, amounts right |
| S9 | Shares files with no ending: a PDF called "statement", a photo called "photo_from_mum" | Known for what they are |
| S10 | Shares an empty PDF, a broken photo | Said in plain words, no crash |
| S11 | Shares a mix: photo, PDF, video | Offered what works for all, or told why not |
| S12 | Shares Excel, Word, German CSV, zip | Shown readable; 1.234,50 not mangled |
| S13 | Shares text and a link | Useful jobs |
| P1 | Shrinks a photo under 500 KB; Hide where it was taken | File under 500 KB, no GPS inside |
| P2 | PDF: keep pages 38-40, join two, shrink, sign | Pages right when opened |
| P3 | PDF: takes a password off, puts one on | Opens without; asks again with |
| P4 | Scan / Documents: crooked bill photo | Straight, readable; amount due 75.45, due Jan 9, 2027 |
| P5 | Copy a table to Excel | See S8 |
| P6 | Join three chat screenshots | One long picture, 45 messages, none doubled or lost |
| P7 | QR code photographed at an angle | Wi-Fi name and password read |
| P8 | Video: trim, shrink, no sound; a clip with no sound; an upright .mov | Length, size, turned the right way |
| P9 | Hide faces, redact numbers | Really covered in the saved file |
| P10 | GIF, collage from 30 photos, slideshow | Made, with the right number |
| P11 | Clean up: duplicates (holiday 16/17, 23/24) | Finds the two pairs, never takes both |
| B1 | Build your own: picks steps by hand, runs, saves, finds it again in My stuff | Works the next day |
| B2 | Describe it: 20 sentences a person might type, some impossible | Builds what was said, or says plainly what it can't |
| B3 | Show it once | Repeats what was shown |
| A1 | Smart autoruns: reads each, turns one on, Test run | Explains itself, asks for permission, test proves it |
| X1 | No internet: receipts, PDF, scan, translate | On-phone jobs work; others say what they need |
| X2 | Denies photos, camera, notifications | Told what is missing, a way to fix it, not stuck |
| X3 | Phone nearly full | Said so, nothing lost |
| X4 | Turns the phone, leaves mid-job, comes back, phone closes the app | Job and typing still there |
| X5 | Spanish, German | No English left in the pages I pass |
| F1 | Free phone: uses a Pro tool, reaches a limit | Told before the work, not after |

