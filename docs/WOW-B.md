# Group B: what each tool is up against, and what it gets (branch `tenzy-wow-b`)

Started 24 Dec 2026. In order of how many people are likely to use it (a judgement, there are no usage numbers). **Compiled** means it builds; **tested** names the test that
judged the finished file or answer. Nothing here has been on a phone. State: `planned`, `written`, `compiled`, `tested`.

| # | Tool | People use instead | Where ours is thinner today | What it gets | Proof | Phone must check | State |
|---|---|---|---|---|---|---|---|
| 1 | Translate | Apple Translate, Google Translate | Fixed list of 20 languages; you must say which language it is; a photo's translation is a block of text, not on the photo; nothing is kept | The phone's own full list; works out the language; the translation drawn on the photo, to save or send; earlier translations kept | WowPaperTests | the translation itself, live | written |
| 2 | Convert (PDF) | Adobe, iLovePDF | No Word file; page choice ignored for text; one picture a page only | Word document with headings, paragraphs and pages; pages chosen count for text and Word; all pages as one long picture | WowPDFTests: the .docx is opened and read back | opens in Word, Pages | written |
| 3 | Annotate | iPhone Markup, Adobe | **Quality lost:** every page became a picture. Two kinds of mark, one thickness, no zoom | Page stays as it was (sharp, exact words, links). Underline, strike out, arrow, box, words; three thicknesses; highlight sits on the line; pinch to zoom; undo and redo | WowPDFTests | finger drawing, pinch | written |
| 4 | Organize Pages | Files app, iLovePDF | One page at a time; no blank page, photos or page numbers; split only one by one | Tick many, then turn, move, copy, remove or save as their own PDF; blank page; photos as pages; page numbers; split every so many pages; undo | WowPDFTests | dragging | written |
| 5 | Redact | Adobe Pro (paid) | **Quality lost:** every page became a picture without words. A name had to be boxed on each page by hand | Type a word or a name: gone on every page, just that word. Only pages with a box are redrawn, and stay searchable. Offers the same words elsewhere. Pinch to zoom | WowPDFTests: words looked for in the file | finger drawing | written |
| 6 | Make Searchable | Adobe Scan | **Quality lost:** pages redrawn at 2000 px, typed pages too | Pages untouched, words laid on top; pages that have words are left alone and counted | WowPDFTests | - | written |
| 7 | Contacts | Apple Contacts, Cleaner apps | No look at the merged card before merging; names in capitals and numbers without a country are fixed one by one | See the merged card first; tidy names and numbers in one go, with a list of what changes | WowEverydayTests | real address book | written |
| 8 | Text Studio | Apple Writing Tools, Grammarly | You can't see what was changed; one try back; no wish of your own | Changes marked, each can be put back; every version kept; "Tell it how"; translate | WowEverydayTests | Apple Intelligence | written |
| 9 | Medicine Reminders | Apple Health, Medisafe | No history to show a doctor; "as needed" medicines can't be logged; a dose can't be skipped or logged at the real time | As-needed log with the last time taken; skip; real time; month history; a PDF for the doctor | WowEverydayTests | alerts | written |
| 10 | Receipts & Bills | Notes, bill apps | Repeating bills entered every time; only $ £ € ₹; the letter's picture isn't kept | Repeats by itself; every currency; the page kept with it; monthly total by currency | WowEverydayTests | camera | written |
| 11 | Make a Zip | Files app | **Quality lost:** taking out the place re-saved each photo. No folders; too big for email had no answer | Place taken out without touching the picture; folders; split into zips that fit an email | WowEverydayTests | - | written |
| 12 | Protect (PDF) | Adobe, Files app | One file at a time; links lost | Several files, one password; links kept | WowEverydayTests | - | written |
| 13 | Voice → Notes | Voice Memos, Otter | The recording isn't kept with the words; no way to jump to a moment | The sound kept with the words; open a note, tap a line to hear it, find a word, change the words, ask about it | WowTalkTests | microphone | written |
| 14 | Meeting Notes | Otter, Granola | Turns can't be named; no way to ask about the meeting; past meetings aren't kept | Name the turns; find any word and hear it; ask about it; past meetings kept with their sound | WowTalkTests | real meeting | written |
| 15 | Notes from Speech | - | Leads to 13 and 14 | Shows the latest notes from both | WowTalkTests | - | written |
| 16 | Scam Check | Bitdefender Scamio, Truecaller | One screenshot at a time | Several screenshots as one talk; phone numbers and emails checked too; what to do if you already paid | WowTalkTests | - | written |
| 17 | Photo to Checklist | Reminders, Google Keep | Nothing can be typed in or changed after reading | Type things in, change, date, time, alert, order; repeat; share as a list | WowTalkTests | camera | written |
| 18 | Plan My Day | Structured, Tiimo | Lengths can't be set; breaks between fixed times | Length for each step, drag to order, free time shown, to the calendar, kept until the day is over | WowTalkTests | - | written |
| 19 | Think it through | ChatGPT, Goblin Tools | Without Apple Intelligence some answers are general | Dates, loans, saving, rent or buy and sums worked out exactly; messages, preparations and time estimates answered on every phone | WowThinkTests | Apple Intelligence | written |
| 20 | Subscriptions | Rocket Money | No entry by hand, dollars only, monthly or yearly only | Add and change by hand; currency as printed; weekly, 3 and 6 months; price rises pointed out; share the list | WowLifeTests | - | written |
| 21 | Menu Assistant | Google Lens | Allergies are a filter only; nothing to hand the waiter | A card for the waiter in their language with your order and what you can't eat | WowLifeTests | translation | written |
| 22 | Mood Diary | Daylio | Only good or bad; no typed words; no way to take it out | Four shades (one tap stays), typed words, what you did; what went with good days; export | WowLifeTests | microphone | written |
| 23 | Fix It | Google Lens, YouTube | Steps can't be ticked; past fixes gone | Steps to tick, kept; Whirlpool and Miele codes, two more car lights | WowLifeTests | camera | written |
| 24 | What Am I Agreeing To? | ChatGPT, ToS;DR | No question of your own; opt-out needs writing yourself | Ask about these terms, answered with the line it comes from; opt-out, cancel and delete letters written; a reminder before the deadline | WowLifeTests | - | written |
| 25 | Can I Park Here? | SpotAngels | Only now; English signs | Any day and time, and how long you can stay; signs in five more languages; pay, disabled, bus, taxi | WowLifeTests | real signs | written |
| 26 | Car Accident Kit | Insurer apps | One other car; no drawing; no witness details by hand-over | Several cars, a sketch, damage spots, your own details kept | WowLifeTests | camera, licence | written |
| 27 | Price List | Square, Excel | No groups, no pictures, no spreadsheet | Groups, spreadsheet in and out, raise all prices by a percentage, undo | WowLifeTests | - | written |

## Built, for Android to match

Words in quotes are the English on screen; the other eight languages are in `ios/HandyTools/translations.json` under the same English.

- **Translate**: languages from the phone's own list. The language is worked out from the text; when unsure it asks. A photo's translation is drawn on the photo, each line on its own patch in the
  background's colour, letters as large as the original and smaller only until they fit. History: last 200, starred ones stay on top; deleted ones go to Recently deleted.
- **Convert (PDF)**: Word file with headings, paragraphs, bullets, tables and a page break for each page; scans are read first. One long picture: up to 16,000 dots high, then a next one. The page
  choice counts for every kind of result.
- **Annotate**: highlight, underline, strike out, draw, arrow, box, words; thin, middle, thick; undo and redo; pinch to zoom. The page stays as it was, never a picture.
- **Organize Pages**: tick many; rotate, move, copy, delete, save as their own PDF; blank page; photos as pages; page numbers; split every so many pages.
- **Redact**: type a word: it is hidden on every page; names of 2 or 3 letters only as whole words. A page with a box becomes a picture (about 200 dpi) with the black in it; a word a fifth or more
  under black counts as hidden whole, and a word mostly under black is blacked whole. A page with no box goes over as it is only if it holds nothing unseen (no pictures, layers, notes to itself,
  invisible, covered, written-over or outside-the-page words); else it is made afresh too. Details, outline, notes, form values, attachments and links naming a hidden word are removed. Visible words are
  written back for search, but next to black only the page's own word, clear of every box by half its height; when unsure, left out. The finished file is checked; Share and "gone, not just covered"
  appear only after a clean check, else a copy of pictures only, with no words, checked; if even that fails, no copy and the boxes stay. The PDF is opened again every 4 pages so a long one doesn't
  fill the memory.
- **Make Searchable**: pages untouched; a page with 200 letters or more is left alone and counted, unless every page is asked for.
- **Protect**: several PDFs at once, one password.
- **Make a Zip**: folders; "in several zips for email" at 18 MB each; the place is removed by changing the file's details only (JPEG, HEIC, PNG, WebP, TIFF, RAW, MOV, MP4), picture bytes identical.
- **Text Studio**: changes marked, each can be put back; every version kept; "Your way" (own wish); a warning when a number, date or name got lost, with a second try that keeps them; Translate.
- **Contacts**: the merged card is shown before merging; tidy names and numbers in one go with a list of old and new.
- **Medicine Reminders**: as needed (gap in hours, most a day, "too early" said with the reason), skip, taken at another time, month history, PDF for the doctor over 30, 90 or 365 days. Log kept 400
  days. "Tenzy reminds you, your doctor or pharmacist advises."
- **Receipts & Bills**: type one in; repeats weekly, monthly, every 3 months, yearly; currency as printed; total for each currency; the page is kept.
- **Voice → Notes**: "Keep the sound with the words" (on). AAC, written as it's spoken; a next stretch goes behind the first. A note opens: play, 10 seconds back and forward, 1, 1.5 and 2 times; tap a
  line's time to hear it; "Find a word"; "Who?"; "Change the words"; "Ask about it"; share the words or the sound (.m4a). Nothing understood in 3 seconds or more: the sound is kept all the same.
- **Meeting Notes**: "Past meetings", kept by itself with its sound (a video: only the sound). Turns split at pauses over 1.2 seconds; names are put by the person, never guessed.
- **Ask about it** (notes, meetings, terms): the lines it comes from are always shown; at least 45 % of what was asked must be in a line, else "I didn't find that in here."
- **Notes from Speech**: the latest 5 from both.
- **Scam Check**: up to 10 screenshots read as one talk, repeated lines once. Free mail address speaking for a company, look-alike domains, +1 900 and Caribbean numbers, numbers from another country.
  "Did something happen already?": Gave my card, Sent money, Bought gift cards, Sent crypto, Gave a code or password, Gave my ID details, Installed an app, Only tapped the link.
- **Photo to Checklist**: a line for each thing, with day, time and "every Sunday / every day / weekdays / monthly / yearly" read from the words. A tick on a repeating one moves it on; a 31st goes to the
  last day of a short month and back. Alerts: the 20 soonest.
- **Plan My Day**: "45 min", "2 hours", "half an hour" in a line set its length; 5 minutes less or more (15 above an hour), from 5 minutes to 12 hours; "Free: …" for gaps of 10 minutes or more.
- **Think it through**: worked out, not asked of a model: days between dates, a date so many days on, a loan's monthly payment, what to save a month or week, renting or buying, sums and units.
  Ten kinds of message in Short, Warm and Firm; eight preparations; nine time estimates.
- **Subscriptions**: every week, month, 3 months, 6 months, year, from the dates of the charges; "Went up from …"; add, change, delete; a new statement never undoes what was typed.
- **Menu**: + on a dish; total in both currencies; "Card for the waiter" in 10 languages (en es fr de it pt ja zh ko hi), sentences fixed, never machine-translated.
- **Mood Diary**: Good/Great or Hard/Very hard after the one tap; 12 things to tick; typed words; "What went with your good days" from 10 days on, 4 days with and without, 20 points apart.
- **Fix It**: steps can be ticked and are kept (30 fixes); Whirlpool F8E1, F9E1, F5E2, Sud, LC; Miele F11, F12, F13, F33, F70; AdBlue/DEF and reduced power lights.
- **What Am I Agreeing To?**: letters to opt out, cancel or have data deleted, only where the terms fit; the address found in the terms; reminder 3 days before the deadline.
- **Can I Park Here?**: another day or time; stay 1, 2, 4, 8, 12 or 24 hours; Spanish, French, German, Italian, Portuguese signs; 24-hour clocks. Mended: "TOW-AWAY ZONE" below a ban with hours used to
  forbid parking all day.
- **Car Accident Kit**: more cars; nine damage spots; sketch with cars that turn by 45 degrees, on its own page of the report; your details kept for next time.
- **Price List**: groups as headings in the PDF; all prices by a percentage, to the cent, 0.50, whole numbers or .99, with undo; CSV in and out (comma, semicolon or tab).

## Changed 25 Dec, for Android to match

- Every chip, small button, field and "How to use" / "What it does" row is at least 44 points tall; hint text in empty fields is the normal secondary grey, not the faintest.
- A row of several actions uses quiet outlined buttons; a page has one bright button (Organize Pages first).
- Annotate: highlighting the same words again joins with the highlight already there (same colour, same line) instead of darkening it.
- Shorter words: Contacts and Photo to Checklist intros; Scam Check "Warn my family" and "Forward it to 7726 (free)", each with a small line below; Park "Take a photo"; Organize "One PDF per page".
- PDF letters: the place of each letter skips the line breaks the text holds (iPhone counts them differently); Word tables and Redact depend on it.
- List of contents: kept when marking or watermarking (the top entry has no title of its own).
