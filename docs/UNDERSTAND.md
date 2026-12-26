# What is this, and what do they want

One engine answers both, on the phone, for every way in. iPhone is written; this is what Android copies, step by step. Nothing is sent, nothing is
kept but the kinds people corrected (counts only). Change a rule here and in both apps together.

| Part | iPhone file | Android |
|---|---|---|
| Type from the bytes | Engines/WhatIsItType.swift | same steps, pure Kotlin |
| Word model | Engines/WhatIsItModel.swift + Resources/whatisit.bin | same file, same tokens |
| Joining and deciding | Engines/WhatIsIt.swift + Resources/whatisit.json | same file, same marks |
| Kind to jobs, names | Engines/WhatIsItJobs.swift | same table, own tool ids (ToolRoutes) |
| Looking at it | Engines/WhatIsItEyes.swift, WhatIsItSeen.swift | ML Kit text, labels, faces, codes |
| What they want | Engines/Wish.swift | same steps |
| The page | Tools/GuideView.swift (`thePage`), Tools/GivenPage.swift | same order of rows |
| Tests | WhatIsItPageTests, WhatIsItScoreTests | the same test set |

## 1. The type (at once)

From the file's own bytes; the name's ending only when the bytes say nothing. photo, gif (more than one frame), video, audio, pdf, word, sheet, slides,
text, web, link, contact, event, email, book, zip, other. State: fine, empty, damaged (cut off: no end mark, no list of contents), locked. An MP4 with no
picture track is audio. A ZIP box is looked into: word/, xl/, ppt/, container.xml, opendocument, iwa. Plain bytes that read as text are sorted by their first
lines (BEGIN:VCARD, BEGIN:VCALENDAR, From:/Subject:, <html, a lone address).

## 2. What it's about (about a second)

1. The phone's reader gives the words with their places; its other readers give labels, faces, animals and codes.
2. The word model: whole words, word pairs and four-letter pieces hashed into 16384 slots, plus 46 marks of the layout, give a chance for each of 33 kinds.
3. Joining: those chances and 13 marks (how much writing, faces, codes, screenshot, wide) and groups of labels give the final chance for 43 kinds.
4. Proof: items, tax and tip that come to the printed total (`adds`) leave only receipt, restaurant-bill, invoice and bill in the running.
5. Only one thing it can be: a passport's two printed lines (id); three or more boxes to type in (form); the careful scam check on a message (scam-like).

**Sure** from 0.65 for papers and 0.8 for kinds that are mostly picture (`pictured`: menu, person, product, place, handwriting, whiteboard, price-tag, food, plant, animal, map, list, address, code), and never for the loose kinds: writing, book-page, poster, slides, object, plain-photo. Every confident mistake on the open pictures was one of
those. Sure: "This looks like a restaurant bill". Not sure: only the plain type, which is always true, and "Is it one of these?" with the likeliest two. "Not
right?" shows every kind on one page; what the person says wins.

Words given as words: one line that is a parcel number, link or phone number by its shape; rows with the same number of tabs or commas (table); code; then the
word model, with a question mark, a greeting, a day with an hour, and short lines counted in.

Sound: twenty seconds are listened to, talk or music from 0.7. Video: vertical, long (over 3 minutes), slow motion (over 100 pictures a second), screen recording.

Several together: more than half of one kind says so (receipts, pages of one paper); otherwise "5 together".

The names below are shared with the sentence reader. **Never rename one.**

## 3. The page

Card · Open · jobs · "Something else? Tell me" · "All tools for photos". Usable at once: the jobs re-order when the subject arrives. Title: "What now?".

**Card.** The picture; what it is; one line a person uses ("Total $48.20 · 3 Dec" when a receipt is said surely, "3 min · 15 MB", "2 pages · 14 KB", "23 words"); a file's own name
only when a person gave it one. Not sure: "Is it a restaurant bill?" Yes / Other, or "Is it one of these?" with two when the second is a real rival (a third of the first's
chance or more, and 0.12). Yes makes it sure at once.

**Several photos.** One row above Open that never jumps: "Looking at 5 photos", then "Read 5 receipts" counting up, or "Make a collage" when there are none. The job that row does isn't
repeated below. The first, middle and last photo tell what they are together. Eight or fewer are held at 2048 pixels, up to twenty at 1400, more at 900; the files stay whole beside them.

**In a message.** A day still to come: "Remind me Sat 26 Dec". Its time only when the words decide it (am, pm, from 13 on, dinner, breakfast); "7:30" alone is asked: morning or evening? No
time in the text: asked too. A time that isn't there is never put in. A whole address: Directions. A whole number: Call. Money: "Is it a scam?" comes second. None of these for a message with
scam signs.

**Job buttons.** One letter size. Two side by side when a name fits half the page in two lines with no word broken; a longer one has its own row. Exactly one is lit when it's sure, none when
it isn't. The letters follow the phone's text size; at the large ones there is one column.

Jobs: sure, the kind's own list. Not sure, the first job of each of the likeliest four, then their second ones. Copy the words (six words or more) and Read the
code (a QR code) are always among the first four when it isn't sure. Sure, with a second kind at 0.15 or more: its first job comes third. Dropped: what this phone can't do, the same name twice. A page of words also gets Turn into Word, fourth.

`*` is a ready-made flow, the rest are tools.

### Photos
| Kind | Jobs, best first |
|---|---|
| restaurant-bill | billsplit, *receipt-run, warranty, scan, translate, *photo-words |
| receipt | *receipt-run, warranty, *return-by, scan, datagrab, translate |
| bill | sorted, scan, *receipt-run, translate, *photo-listen, shield |
| invoice | sorted, *receipt-run, scan, datagrab, pdfsign, translate |
| statement | subfinder, datagrab, vault, scrub, scan, sorted |
| expense-sheet | datagrab, scan, *photo-words, translate |
| table | datagrab, scan, *photo-words, translate |
| form | pdfform, scan, pdfsign, terms, translate, *photo-listen |
| contract | terms, pdfsign, scan, *photo-listen, translate, *photo-words |
| letter | *photo-listen, scan, translate, *photo-words, sorted, shield |
| id | vault, scan, scrub, *photo-words |
| business-card | cards, *photo-words, translate, scan |
| menu | menu, translate, *photo-listen, *photo-words |
| poster | *poster-to-event, translate, *photo-words, identify, studio |
| ticket | *poster-to-event, scan, vault, qrwifi, *photo-words, datagrab |
| medicine-label | medreminder, *photo-listen, translate, identify, *photo-words |
| food-label | translate, *photo-listen, identify, *photo-words |
| price-tag | pricecheck, identify, translate, *photo-words |
| parking-sign | parksign, translate, *photo-words |
| whiteboard | planner, *whiteboard-email, scan, *photo-words, translate |
| handwriting | *photo-words, planner, scan, translate, *photo-listen |
| list | planner, *photo-words, *whiteboard-email, scan, translate |
| timetable | planner, datagrab, *poster-to-event, scan, *photo-words |
| map | *photo-words, *photo-listen, translate, scan |
| address | *photo-words, translate, *photo-listen, scan |
| book-page | *photo-listen, *photo-words, translate, scan |
| homework | thinking, scan, *photo-words, translate |
| recipe | planner, *photo-words, translate, *photo-listen, scan |
| cv | scan, *photo-words, translate, textstudio |
| slides | *photo-words, scan, translate, *photo-listen |
| writing | *photo-words, translate, *photo-listen, scan, identify |
| chat | *photo-words, translate, textstudio, shield, scrub, stitch |
| email | textstudio, *photo-words, shield, *poster-to-event, translate |
| scam-like | shield, *photo-words, scrub, translate |
| error | fixit, *photo-words, translate, textstudio |
| code | *photo-words, fixit, translate |
| qr | qrwifi, shield, identify, *photo-words |
| person | studio, sticker, scrub, scenes, collage, animate |
| animal | sticker, identify, studio, meme, animate, collage |
| plant | identify, studio, sticker, animate |
| food | identify, studio, sticker, meme |
| product | identify, pricecheck, *photo-sell, inventory, studio, sticker |
| object | identify, studio, *photo-sell, inventory, fixit, sticker |
| place | studio, identify, animate, scrub, collage |
| plain-photo | studio, scrub, fitit, identify, sticker, animate |

### PDFs
Any other PDF: pdfsign, pdfconvert, *pdf-summary, *pdf-email, pdfpages, *pdf-listen. Scanned: pdfsearchable, pdfconvert, pdfsign, *pdf-email, pdfpages, pdfform. Locked: pdfprotect (take the password off).

| Kind | Jobs, best first |
|---|---|
| restaurant-bill | sorted, pdfconvert, *pdf-email |
| receipt | sorted, pdfconvert, *pdf-email |
| bill | sorted, pdfconvert, *pdf-email, pdfprotect |
| invoice | sorted, pdfsign, pdfconvert, *pdf-email |
| statement | subfinder, pdfconvert, pdfprotect, pdfredact |
| form | pdfform, pdfsign, terms, *pdf-email |
| contract | terms, pdfsign, pdfannotate, *pdf-summary |
| letter | *pdf-listen, pdfsign, pdfconvert, *pdf-summary |
| id | pdfprotect, pdfredact, pdfconvert |
| ticket | pdfconvert, *pdf-email, pdfpages |
| slides | *pdf-summary, pdfconvert, pdfpages, *pdf-email |
| book-page | *pdf-listen, *pdf-summary, pdfconvert, pdfannotate |
| cv | pdfconvert, *pdf-email, pdfannotate, pdfsign |
| homework | pdfannotate, pdfform, pdfconvert |
| expense-sheet | pdfconvert, *pdf-email, pdfpages |
| menu | pdfconvert, *pdf-listen |

### Words
| Kind | Jobs, best first |
|---|---|
| message | textstudio, translate, *tidy-text, shield |
| scam-like | shield, translate, *tidy-text |
| email | textstudio, shield, *signature-contact, translate |
| question | thinking, translate, textstudio |
| event | *own-text-event, translate, untangle |
| list | untangle, translate, *tidy-text, thinking |
| recipe | translate, *tidy-text, *short-summary |
| contract | terms, *short-summary, translate |
| web-link | *page-to-pdf, *text-to-qr, shield, *clean-link |
| phone | *whatsapp-no-save, shield, *text-to-qr |
| address | *links-and-numbers, *text-to-qr, translate |
| tracking-number | *links-and-numbers, *text-to-qr |
| code | *tidy-text, textstudio |
| table | *own-text-table, translate |
| receipt | *own-text-expense, translate |
| writing | *short-summary, textstudio, translate, *listen-later, *tidy-text |

Video, sound, GIF and the rest: `WhatIsItJobs.jobs`.

### What a tool takes
`ToolHandoff.tools(for:)` is the one list of what takes what; "All tools" is made from it. A photo goes to a PDF tool as a one-page PDF. A PDF goes to Translate,
Fine Print, Sorted, Scam Check and the text tool as its words (typed, or read from the first six pages), and to Data Grab and Subscriptions as pictures of its pages.
WhatIsItPageTests fails when a job isn't a tool, can't take the thing, has no name, or a tool that takes a type is missing.

## 4. What they want

One decision, `Wish.read`: do, open, build, find, ask, unclear. With a thing in hand, in this order: "open it";
"every time…" (build); a small sum (answered); several steps the planner is sure of (run on this very thing); the job whose sentences are nearest. From 0.62 with a
clear lead it starts; from 0.34 up to three are offered; under that Tenzy says it can't and shows the closest. "This" and "it" become the file's noun for the planner.
Examples per job are in `Wish.said` and `NearTools.said`; add an example, never a rule. None may be a sentence of the test set.

### The rules and the sentence reader (agreed 24 Dec)
`Wish.read` is the only door for every box, on both phones. `Wish.reader` (a `SentenceReader`) gives its opinion there; it never decides by itself. One function,
`Wish.settle(rules, heard, offered, asked)`, weighs the two:
- both say the same: do it
- they differ: the reader's plan only when `planChance` is high, its steps fit together, it's among what this thing can go to (`offered`) and it doesn't clash with a "don't"; otherwise one question with both as choices
- a language in which the reader is worse than the rules: the rules alone
- a question about the thing ("is this ok to sign") never starts an action, whoever says so
Nothing starts on `wantChance` alone. The plan's own checks come after it. For tools a phone doesn't have the reader stays silent.

IN: the sentence, and marks of the thing in hand, never its contents. `kind`: photo, screenshot, video, audio, pdf, text, link, contact, sheet, word, zip, other, none.
`count`: 1, 2-5, more. `shows`: the names above, several allowed; "unsure" alone or with the likeliest two; and vertical, long, screen-recording, speech, typed-pdf,
scanned-pdf, locked-pdf, same-kind, same-paper, mixed, handwriting. A name it doesn't know counts as "none". The sentence wins over a wrong mark.

OUT: `want` (do, open, build, find, ask, unclear); `start` (what the steps begin from); for every step and tool a score, "wanted" or "must not happen", and an order; "none" for what
Tenzy can't do; values as places in the sentence: size, seconds, time, language, pages, count, speed, words, dimensions, format, password, number, platform, person.
`plans`: up to three, best first, each a list of step names in order (the builder's ids, "tool-…" for whole tools, send-mail, send-message, send-whatsapp); `planChance`: how sure it is of the first plan as a whole; `chains`: the same plans as real chains with their values.
`scores`: every tool, sorted, for the search box.

## 5. Measuring

`.github/what-lab`: 326 real openly licensed photos (list and licences only; the job fetches them and deletes them), 138 made papers, 84 odd files, 36 texts, 100 sentences, each with
its right answers written first and a part kept apart. Real and made are always given separately. `python3 train/train.py`, `train/fit.py`, `train/export.py` make the two
resource files. Open pictures and practice photos tune; the apart part is only scored.

## Android port brief: the five upgrades (26 Dec)

Port against the head of `tenzy-understand`. Copy the model files as they are (`Resources/whatisit.bin`, `whatisit.json`).

1. **On-device model** (`Engines/WhatIsItAI.swift`). On Android, use Gemini Nano through ML Kit GenAI where the phone has it.
   - Give it the photo plus the words the camera read, and the list `WhatIsItJobs.choices`.
   - It returns `{kind, sure}`.
   - `merge` is pure; port it exactly:
     - settle only when `sure`, the kind is the engine's first or second, it isn't a loose kind, and it isn't chat/e-mail/error on a screenshot;
     - otherwise put the model's kind first among the two guesses.
   - Without the model, nothing changes.
2. **Clues** (`Engines/WhatIsItHints.swift`, pure).
   - `fromName` reads words in the file's own name; phone names (IMG_, PXL_, Screenshot) say nothing.
   - `PictureOrigin.of` uses the image's EXIF/TIFF: a "Screenshot" user comment means screenshot; camera make, lens, exposure or f-number means camera.
   - Never read location fields.
   - A screenshot counts as a screen. A camera photo doesn't top as chat, e-mail or error when a paper kind scores at least half as much.
   - Android's share sheet doesn't reliably say which app sent a file either, so don't rely on it.
3. **Detectors and layout cues.**
   - `Joining.cues` (dose / seat-or-date+time / money / money-on-few-words) are four extra base marks, the same regexes as `cues()` in `train/fit.py`. The joining layer expects 17 base marks.
   - In `paper()`: medicine (strength + dose word), ticket (seat or date+time, plus a code), price sign (money on 15 words or fewer). Each moves its kind first only when it's already in the top three, and never above the sure cut.
4. **Learning.**
   - Store "was>now" counts locally; nothing leaves the phone.
   - Two corrections in one direction, and none back, put that kind first. It never makes an answer sure.
   - Settings > Privacy has "Forget what I taught it".
5. **One quick question.** When unsure, the card shows the two likeliest kinds (from `maybe`, then `likely`, skipping writing/photo/object) as buttons, plus "Other". Food and Place are choices.

**Sure cuts:**
- 0.95 for `printed` (ticket, parking sign, medicine label, business card, price tag, menu)
- 0.8 for `pictured`
- 0.65 for the rest
- loose kinds are never stated

**Tests to mirror:** `HandyToolsTests/WhatIsItHintsTests.swift`, plus `.github/what-lab/lab.swift` SCORE lines on the same read-outs.
