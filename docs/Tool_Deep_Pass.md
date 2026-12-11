# Tool deep pass (real inputs on Manan's iPhone, from 10 Dec)

Each tool: run on real photos / videos / text already on the phone (no camera), judged on correct output,
speed, and what a best-in-class app does that Tenzy doesn't. "Built" = in code on wip-next2.

| Tool | Real input | Works? | Wow gap found | Built |
|---|---|---|---|---|
| File options (pick a photo) | dim food photo | yes | first suggestion was "Fit Under a Limit"; header said only "A photo" | "Make it look better" goal first, dim-photo hint, header names what it sees |
| Photo Studio · Fix | dim food photo | partly | came out 7% darker (exposed for white cloth); one fixed look | never darker when dim, shadows + clarity, looks: Natural / Vivid / Warm / B&W |
| Photo Studio · handoff | food photo from "Send it" | no | opened as Profile picture, "No face found" | face → Profile, else Fix |
| Photo Studio · Cut out | food photo | yes, clean edge | backgrounds are 5 flat colours only; no "your own photo", blur, shadow | blurred photo, your own backdrop photo, soft shadow |
| Think it through | Civic buy vs lease | wrong maths | no arithmetic, wrong "lower upfront", repeated question | The numbers section, filters |
| Plan My Day | 11 PM list with "dentist at 2pm" | wrong | ran to 3 AM; ignored the fixed time | fixed times pinned, tomorrow 8 AM late at night |
| Price Check | 16 oz vs 500 g | maths right | troy-oz switch shifted fields; "saves 0%" | moved, "About the same" |
| Audio tools | none on phone | n/a | no way to try without a file | Record now + Try a sample |
| Helper search | "remove background" | noisy | 27 results | meaning ranking |
| Languages (Spanish) | all screens | partly | How to use, chips, run-time labels in English | 400+ strings, precheck guards |
| Translate | EN→ZH sentence | yes | — | — |
| Text Studio · Fix | misspelt sentence | yes | — | — |
| Receipts & Bills | water bill text | yes | — | — |
| Make a QR code | URL | yes | button said "Run" | names the job |
| File options · Have fun | food photo | partly | Face Emoji / Put Me In offered with no face; Menu Assistant first for a photo with no words | unfitting jobs move to the end |
| Meme Maker | food photo | no | captions were literally "TOP / BOTTOM" | structured AI memes, placeholder filter, topic memes offline |
| Identify | food photo | weak | "Utensil 85%", food last; no exact dish | tableware demoted for food, Apple Visual Look Up badge (exact dish, recipes) |
| Shrink video for chat | 25 s, 46 MB tall recording | size yes, quality no | 296×640 at 8.8 MB when 16 MB allowed | bitrate-matched encode (~950×2060) |
| Run screen | any flow | — | result appeared off screen | scrolls to the result |
| Cut it shorter / Trim | game recording | partly | opened on Shrink; only manual handles | opens on Trim; "Best part" 6/15/30 s finder |
| Funny-voice video | game recording | yes | said "Keeps only the sound" | describes the result |
| Video Studio | game recording | yes, live preview | — | — |
| Today's paper (autorun) | menu photos | yes | title "+E# (Chinese Food)" | misread marks dropped |
| Search My Photos | 9,543 indexed photos | weak | every chip 99+; "Recipe" answered a code; beach → "seat" | whole words, kind detectors, value-only answers, label words |
| Put me in / Make a meme | — | — | no tool art | art added |
| File options · screenshot | fake "Apple Pay, call this number" screenshot | no | offered "Scan papers into clean PDFs"; header "A photo"; Read it had no plain "copy the words" | screenshots recognised, scam signs → Scam Check first, Copy / Hear the words flows |
| Scam Check | same screenshot | yes — 100 "Likely a scam", callback-scam advice, 7726 / FTC | verdict four screens down under the OCR dump; AI note "…scam. it claims"; no handoff from Home | capped text box, one-tap Newest screenshot, handoff, sentence case |
| Collage | 3 food photos | yes | order fixed to pick order (hero = whichever came first); no caption | tap to make the big one, remove, shuffle, caption / today's date |
| Menu (several photos) | 3 pages of one menu | partly | guide offered a collage; Menu read only the first page | menu guess for several photos, every page read as one menu |
| Receipts autorun | Test run, none in 24 h | yes | nothing showed what the job does | "Try it on a sample receipt" (nothing saved) |
| Ask box | "sticker" | partly | tool and ready-made flow for the same job both listed | covered flows dropped |
| Sticker Maker | mussels photo | yes — clean cut, 10 styles, animated | picker opened on email screenshots; empty words box | photo-only picker, word ideas that fit the photo |
| Get the sound out | 30 s screen recording | partly | promised MP3 (iOS can't write it); silent file shown as "100% smaller" | honest titles, silent warning, sound size, "Video sound" name |
| Business tab | tiles | — | plain symbols | tool art |
| Funny Moments | 57 s game recording | yes | whole video rendered for one joke; no picture at the slider | "Just the moment" (~8 s), frame preview at the moment; offered under Make it funny |
| Smart autoruns · Set it up | Home offer for the week film | partly | opened on receipts at the top | scrolls to that autorun |
| Week film Test run | last 7 days | honest "need five moments" | showed nothing of the job | quiet week → film from 30 days |
| Voice memos autorun | saved folder | broken label | "Memos from Matt-renita-cat.mp3" (a file) | a file is forgotten, folder asked again |
| Tidy up | 23 old screenshots | risky | video-call screenshots of family in the delete list | screenshots with faces kept |
| Shrink Videos | 200 videos, 104 GB | partly | all 200 picked by default; Shrink button below the whole list | five biggest picked, total shown, button on top |
| Settings | rows | partly | Recently deleted / Looks after your phone were bare text rows | cards with art |
| Watch how (Settings › Help) | the 3 films | outdated | films show the old Home ("Let's make today easier", Most loved) | to do: re-film with ios-howto after the release build |
| How Tenzy works · Show me one | demo helper | partly | "tool" vs "helper"; Got it squeezed; Hide-faces preview left the drawn face uncovered; closing left a Home page with no tab bar | helper wording, button, real-looking sample portrait, pops back |
| My alerts | screenshots / space | partly | low-space limit stood at 585 GB (typed) | limits capped, reset when silly |
| Menu Assistant | 92-dish Chinese menu photo | yes — sections, prices, tags, translated | picks named dishes in Chinese; one dish "Translating…" until the AI pass ended; one photo at a time | picks in your language + original, no stray "Translating…", up to six pages |
| Recently deleted | contacts bin | confusing | "Nothing deleted" above a list of deleted contacts | wording, one-line rows |
| Photo to Checklist | handwritten sticky-note board | weak | mixed-alphabet misreads kept; AI read ended silently | misreads dropped, honest note when AI can't do better |
| Mood diary | 12:52 AM | wrong day | asked about Friday just after midnight | before 4 AM counts for the day just ended |
| Helper sections | Everyday | — | half-empty page under 9 tiles | its ready-made helpers listed |
| Morning summary | weather | yes | — | — |
| Medicine reminders | add | yes — Scan the label, From Photos | — | — |
| Text Studio · Reply | "can you send the report by Friday?" | yes, but always "yes" | no way to say no / later / ask | answer chips: Yes, Yes but later, No sorry, Ask for details, Thank them |
| Search | "reply to a message" | noisy | art-filter and beat-reel flows listed | short queries keep full answers |
| Recent results | 20 results | partly | videos/sounds/PDFs had no picture and couldn't be opened | thumbnails and icons, Quick Look on tap |
| My helpers · emoji art helper | mussels photo | yes | run page offered Scan a document / Choose a PDF and "all go into one PDF"; "tool" wording | picture helpers take photos only, photo picker without screenshots, "helper" |

## Android parity still to port (iOS-first, per Manan)
- Guide: screenshots + scam signs → Scam Check; Copy/Hear the words flows; menus over several photos; photo-only pickers
- Scam Check: newest screenshot, handoff, capped text box
- Collage: hero pick / remove / shuffle / caption; Menu: several pages; Sticker word ideas
- Funny Moments: just the moment + frame preview; video "sound" titles without MP3; silent-audio warning
- Autoruns: sample receipt, 30-day week film, scroll to the offered autorun, tidy keeps faces, voice folder check
- Shrink videos: five biggest picked; Alerts limits; Recently deleted wording; Sheets totals + clean rows
- Text Studio reply answers; search full-answer filter; diary late-night day; checklist misread filter
- Home: quick answers, alerts page, business art, sections with ready-made list, how-to films re-filmed
