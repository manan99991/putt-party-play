# Tool upgrades (branch `tenzy-upgrades-21dec`)

For the release after the one in App Review. **State** is from reading the code in this pass where it says "Read"; otherwise it
is the December audit's score (docs/Tool_Wow_Audit.md), not re-checked here, and is marked *audit*. **Status**: `written` = in code,
`CI` = its output test passed (run id below), `phone` = still needs an eye on a real iPhone. Nothing is "done" on this page.

## Whole-app changes

| Change | Reaches | Proof |
|---|---|---|
| Several items from every picker; one-at-a-time tools line the rest up ("2 of 5 · Next one") | 30+ pickers, Home, file page, ready-made tools | PickSeveralTests |
| Swipe across to pick | Apple's photo and Files pickers (built in), SmartPhotoPicker, Contacts, Cleaner Select | swipe itself: existing UI test + phone |
| Segments instead of the system segmented control | all 68 places in the app (not the share sheet) | SegmentsTests, all themes |
| One standard video colour; HDR clips tone-mapped | 12 effect / export paths | EffectFidelityTests; HDR clip needs the phone |
| One recording clock | 4 record buttons | VoiceMemoTests |
| "Describe it": every job said is built, in order, with the words' settings; what can't be done is said | Home box, Build your own | PlanCompleteTests, PlannerCorpusTests |

## Tools

| Tool | State | What was found | Upgrade / status |
|---|---|---|---|
| Photo Studio (`studio`) | works *audit* | not re-read in this pass | whole-app changes only |
| Pro Camera (`procam`) | works *audit* | not re-read in this pass | whole-app changes only |
| Video (`video`) | works *audit* | not re-read in this pass | whole-app changes only |
| Format Fixer (`formatfix`) | works, plain *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Fit Under a Limit (`fitit`) | works *audit* | not re-read in this pass | whole-app changes only |
| Privacy Scrubber (`scrub`) | works *audit* | not re-read in this pass | whole-app changes only |
| Identify (`identify`) | works *audit* | not re-read in this pass | whole-app changes only |
| Long Screenshot (`stitch`) | works, plain *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| QR & Wi‑Fi (`qrwifi`) | works *audit* | not re-read in this pass | whole-app changes only |
| Cleaner (`cleaner`) | weak | Read (controls). Picked choice unreadable. | Segments (own colours). SegmentsTests |
| Shrink Videos (`shrinkvideos`) | weak | See wow list: speed on big batches. | Planned |
| Shrink Photos (`shrinkphotos`) | works, plain *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Free up space (`reclaim`) | weak | Read (controls). Picked choice unreadable. | Segments |
| Scan (`scan`) | works *audit* | not re-read in this pass | whole-app changes only |
| Data Grabber (`datagrab`) | works *audit* | not re-read in this pass | whole-app changes only |
| Redact (`pdfredact`) | works *audit* | not re-read in this pass | whole-app changes only |
| Receipts & Bills (`sorted`) | works *audit* | not re-read in this pass | whole-app changes only |
| Search My Photos (`memory`) | works *audit* | not re-read in this pass | whole-app changes only |
| Warranty & Receipts (`warranty`) | works *audit* | not re-read in this pass | whole-app changes only |
| Text Studio (`textstudio`) | works *audit* | not re-read in this pass | whole-app changes only |
| Think it through (`thinking`) | works *audit* | not re-read in this pass | whole-app changes only |
| Medicine Reminders (`medreminder`) | works *audit* | not re-read in this pass | whole-app changes only |
| Price Watch (`pricewatch`) | works *audit* | not re-read in this pass | whole-app changes only |
| Photo to Checklist (`planner`) | works *audit* | not re-read in this pass | whole-app changes only |
| Morning Summary (`brief`) | works *audit* | not re-read in this pass | whole-app changes only |
| Mood Diary (`daydiary`) | works | Read (recording part). Clock started while the permission question was up. | Shared clock |
| Plan My Day (`untangle`) | works *audit* | not re-read in this pass | whole-app changes only |
| Menu Assistant (`menu`) | works *audit* | not re-read in this pass | whole-app changes only |
| Business Cards (`cards`) | weak | Parser read. Handles, slogans and template filler taken as name or company. | Fixed; the name that agrees with the email wins. CardReadingTests |
| Annotate (`pdfannotate`) | works *audit* | not re-read in this pass | whole-app changes only |
| Convert (`pdfconvert`) | works *audit* | not re-read in this pass | whole-app changes only |
| Organize Pages (`pdfpages`) | works *audit* | not re-read in this pass | whole-app changes only |
| Sign (`pdfsign`) | works *audit* | not re-read in this pass | whole-app changes only |
| Protect (`pdfprotect`) | works *audit* | not re-read in this pass | whole-app changes only |
| Make Searchable (`pdfsearchable`) | works *audit* | not re-read in this pass | whole-app changes only |
| Fill a Form (`pdfform`) | works *audit* | not re-read in this pass | whole-app changes only |
| Make a Zip (`zipmaker`) | works, plain *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Video Studio (`celebrate`) | weak | Read. One billboard photo, cut off on wide video; HDR clips written as ordinary colour; the Scene tab's other places are flat drawings. | 4 photo billboards, tall + wide, masked to the frame; standard colour for every effect; wind on snow/petals/embers. Still drawn, not photos: mirror, beach, cinema, TV, phone, frame, jumbotron, magazine |
| Social Video (`post`) | works *audit* | not re-read in this pass | whole-app changes only |
| Funny Moments (`funny`) | works *audit* | not re-read in this pass | whole-app changes only |
| Beat Reel (`beatreel`) | works *audit* | not re-read in this pass | whole-app changes only |
| Movie Trailer (`trailer`) | works *audit* | not re-read in this pass | whole-app changes only |
| Animate (`animate`) | failing | Read, and its Mac renders looked at. Whoosh turned every 2nd photo upside down (the camera lean added up); white came out mid grey in all 25 styles (HDR film curve + lamps); on 9:16 the last photo hid the next. Pages stopped dead between turns; dust rose instead of blowing. | Fixed in code: engine colours, camera, page physics, wind. EffectFidelityTests |
| Collage (`collage`) | works *audit* | not re-read in this pass | whole-app changes only |
| Face Emoji (`faceemoji`) | works *audit* | not re-read in this pass | whole-app changes only |
| Meme Maker (`meme`) | works *audit* | not re-read in this pass | whole-app changes only |
| Put Me In… (`scenes`) | works *audit* | not re-read in this pass | whole-app changes only |
| Comic Strip (`comicstrip`) | failing | Read. Opened Apple's drawing window once per panel; one photo became the same picture four times. | One batch, one look, only the finished comic; four real shots. ComicPanelsTests |
| Sticker Maker (`sticker`) | works *audit* | not re-read in this pass | whole-app changes only |
| Audio Convert (`audioconvert`) | works, plain *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Compress Audio (`audiocompress`) | works, plain *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Ringtone (`ringtone`) | works *audit* | not re-read in this pass | whole-app changes only |
| Trim & Fade (`audioedit`) | works *audit* | not re-read in this pass | whole-app changes only |
| Join & Speed (`audiomix`) | works *audit* | not re-read in this pass | whole-app changes only |
| Name My Audio (`audiotags`) | works *audit* | not re-read in this pass | whole-app changes only |
| Audio Cleanup (`audioclean`) | works *audit* | not re-read in this pass | whole-app changes only |
| Meeting Notes (`meetingnotes`) | weak | Read. Always the phone's own language. | Pick the spoken language; translate. Needs a non-English real recording |
| Change a Voice (`soundboard`) | works *audit* | not re-read in this pass | whole-app changes only |
| Translate (`translate`) | works *audit* | not re-read in this pass | whole-app changes only |
| Voice → Notes (`voicenotes`) | failing | Read. No clock at all; languages from a list that included ones only Apple's servers can do. | One clock across pauses; the phone's own language list; translate the words. VoiceMemoTests |
| Scam Check (`shield`) | works *audit* | not re-read in this pass | whole-app changes only |
| Contacts (`contacts`) | works, plain *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Flashlight+ (`light`) | works, plain *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Find My Phone (`findphone`) | works *audit* | not re-read in this pass | whole-app changes only |
| Fix It (`fixit`) | works *audit* | not re-read in this pass | whole-app changes only |
| What Am I Agreeing To? (`terms`) | works *audit* | not re-read in this pass | whole-app changes only |
| Subscriptions (`subfinder`) | works *audit* | not re-read in this pass | whole-app changes only |
| Can I Park Here? (`parksign`) | works *audit* | not re-read in this pass | whole-app changes only |
| Split the Bill (`billsplit`) | works *audit* | not re-read in this pass | whole-app changes only |
| Car Accident Kit (`accident`) | works *audit* | not re-read in this pass | whole-app changes only |
| Home Inventory (`inventory`) | works *audit* | not re-read in this pass | whole-app changes only |
| Measure (`measure`) | works *audit* | not re-read in this pass | whole-app changes only |
| GPS Dashboard (`gpsdash`) | works *audit* | not re-read in this pass | whole-app changes only |
| Audio Lab (`audiolab`) | works *audit* | not re-read in this pass | whole-app changes only |
| Sleep Sounds (`rest`) | works *audit* | not re-read in this pass | whole-app changes only |
| See & Read (`seeread`) | works *audit* | not re-read in this pass | whole-app changes only |
| Color Vision (`colorvision`) | works *audit* | not re-read in this pass | whole-app changes only |
| File Opener (`fileviewer`) | works, plain *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Price Check (`pricecheck`) | works *audit* | not re-read in this pass | whole-app changes only |
| Vault (`vault`) | works *audit* | not re-read in this pass | whole-app changes only |
| Invoices & Quotes (`invoice`) | works *audit* | not re-read in this pass | whole-app changes only |
| Business Miles (`mileage`) | weak *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Price List (`pricelist`) | weak *audit* | not re-read in this pass | below the bar: see the audit's spec; not started |
| Notes from Speech (`speechnotes`) | works *audit* | not re-read in this pass | whole-app changes only |
| Audio Editor (`audiostudio`) | works *audit* | not re-read in this pass | whole-app changes only |

## Ready-made flows

96 flows. They run the same engines as the tools, so a fix above reaches them; what differs is listed.

| Flow | Change in this pass |
|---|---|
| Read a receipt into your expenses (`receipt-to-row`) | whole-app changes only |
| Shrink a photo to under 2 MB (`photo-under-2mb`) | whole-app changes only |
| Make a photo safe to share (`safe-to-share`) | whole-app changes only |
| Turn a business card into a contact (`card-to-contact`) | card reading |
| Turn a poster into a calendar event (`poster-to-event`) | whole-app changes only |
| Turn a whiteboard into a task list (`whiteboard-to-tasks`) | whole-app changes only |
| Make a passport photo (`passport-photo`) | whole-app changes only |
| Hide faces and numbers in a photo (`hide-sensitive`) | whole-app changes only |
| Sum up long text in 3 sentences (`short-summary`) | whole-app changes only |
| Cut the subject out of a photo (`sticker`) | whole-app changes only |
| Turn a photo of a table into a spreadsheet (`table-to-sheet`) | whole-app changes only |
| Pull out links, emails and phone numbers (`links-and-numbers`) | whole-app changes only |
| Tidy up pasted text (`tidy-text`) | whole-app changes only |
| Check if a message is a scam (`scam-check`) | whole-app changes only |
| Strip the tracking from a link (`clean-link`) | whole-app changes only |
| Find the best deal on a shelf photo (`shelf-best-deal`) | whole-app changes only |
| Turn a photo into a searchable PDF (`photo-to-pdf`) | whole-app changes only |
| Turn text or a link into a QR code (`text-to-qr`) | whole-app changes only |
| Find out what this is (`what-is-this`) | whole-app changes only |
| Scan pages into one PDF (`scan-to-pdf`) | whole-app changes only |
| Sign a form and send it (`sign-and-send`) | whole-app changes only |
| Receipt into this month's expense sheet (`receipt-run`) | whole-app changes only |
| WhatsApp a number without saving it (`whatsapp-no-save`) | whole-app changes only |
| Share my contact as a QR code (`contact-qr`) | whole-app changes only |
| Shrink a video under 25 MB and email it (`video-email`) | whole-app changes only |
| Shrink a video for chat (under 16 MB) (`video-chat`) | whole-app changes only |
| Grab a still from a video (`video-still`) | whole-app changes only |
| Remove the sound from a video (`video-quiet`) | whole-app changes only |
| Turn a receipt into a return-by reminder (`return-by`) | whole-app changes only |
| Turn a Wi-Fi sign into a join code (`wifi-sign`) | whole-app changes only |
| Put both sides of an ID on one page (`id-both-sides`) | whole-app changes only |
| Hide, strip and shrink a photo to share (`share-shield`) | whole-app changes only |
| Watermark a copy of my ID (`id-copy-watermarked`) | whole-app changes only |
| Passport photo: 35x45 mm under 50 KB (`portal-photo`) | whole-app changes only |
| Turn a voice memo into written notes (`memo-to-notes`) | clock on Record; several recordings at once; language list; translate the words |
| Turn a meeting recording into tasks (`memo-to-tasks`) | whole-app changes only |
| Check if a QR code is safe (`qr-safe`) | whole-app changes only |
| Translate a sign or menu into English (`sign-to-english`) | whole-app changes only |
| Save a web page as a clean PDF (`page-to-pdf`) | whole-app changes only |
| Sum up a web page in 3 sentences (`page-summary`) | whole-app changes only |
| Read it aloud, listen later (`listen-later`) | whole-app changes only |
| Shrink a PDF under 5 MB and email it (`pdf-email`) | whole-app changes only |
| Join PDFs into one (`pdf-join`) | whole-app changes only |
| Keep just the first page of a PDF (`pdf-first-page`) | whole-app changes only |
| Cut a video's first 30 s, tall for stories (`video-story`) | whole-app changes only |
| Turn a video into a GIF (`video-gif`) | whole-app changes only |
| Write out what was said in a video (`video-words`) | whole-app changes only |
| Photos into one collage (`photo-collage`) | whole-app changes only |
| Send where I am (`where-i-am`) | whole-app changes only |
| Turn photos into a GIF (`photos-gif`) | whole-app changes only |
| Turn photos into a flipbook (`photos-flipbook`) | Animate engine: colour, page physics |
| Turn a photo into a sticker (`sticker-maker`) | whole-app changes only |
| Put an emoji over every face (`emoji-faces`) | whole-app changes only |
| Make a meme (`meme`) | whole-app changes only |
| Decorate a video for a celebration (`video-celebrate`) | whole-app changes only |
| Post a video to TikTok, Reels or Shorts (`video-post`) | whole-app changes only |
| Make a boomerang GIF from a video (`video-boomerang`) | whole-app changes only |
| Change video speed (`video-fast`) | whole-app changes only |
| Turn a photo into a pencil sketch (`photo-sketch`) | whole-app changes only |
| Turn a photo into a comic (`photo-comic`) | one photo, already one job; look unchanged |
| Make a recording sound like a chipmunk (`voice-chipmunk`) | whole-app changes only |
| Make a voice sound deep (`voice-deep`) | whole-app changes only |
| Make a voice sound like helium (`voice-helium`) | whole-app changes only |
| Make a voice sound like a giant (`voice-giant`) | whole-app changes only |
| Make a voice sound like a robot (`voice-robot`) | whole-app changes only |
| Make a voice sound like an alien (`voice-alien`) | whole-app changes only |
| Make a voice sound like a monster (`voice-monster`) | whole-app changes only |
| Make a voice sound like a walkie-talkie (`voice-walkie`) | whole-app changes only |
| Make a voice echo like in a cave (`voice-cave`) | whole-app changes only |
| Make a voice sound like a ghost (`voice-ghost`) | whole-app changes only |
| Make a voice sing in tune (`voice-autotune`) | whole-app changes only |
| Make a voice sound like an announcer (`voice-announcer`) | whole-app changes only |
| Make a voice sound like an old radio (`voice-radio`) | whole-app changes only |
| Turn a voice into a whisper (`voice-whisper`) | whole-app changes only |
| Give a video a funny voice (`video-voice`) | whole-app changes only |
| Make a before-and-after reveal (`before-after`) | whole-app changes only |
| Get a product photo ready to sell online (`photo-sell`) | whole-app changes only |
| Read a foreign letter out loud in English (`letter-listen`) | whole-app changes only |
| Sum up a lecture recording in 5 sentences (`lecture-summary`) | whole-app changes only |
| Turn a meeting into tasks and email them (`meeting-email`) | whole-app changes only |
| Turn a voice memo into Spanish speech (`voice-spanish`) | clock; several at once |
| Sign a form and make it a PDF under 1 MB (`form-portal`) | whole-app changes only |
| Scan a document to a PDF under 1 MB (`doc-portal`) | whole-app changes only |
| Watermark my ID and shrink it for upload (`id-portal`) | whole-app changes only |
| Make a captioned tall clip for Reels (`reel-captions`) | whole-app changes only |
| Email the first minute of a video (`video-minute-email`) | whole-app changes only |
| Sum up a PDF in 5 sentences (`pdf-summary`) | whole-app changes only |
| Translate a PDF into English (`pdf-english`) | whole-app changes only |
| Listen to a PDF read aloud (`pdf-listen`) | whole-app changes only |
| Hear a web page in English (`page-listen`) | whole-app changes only |
| Email the tasks on a whiteboard (`whiteboard-email`) | whole-app changes only |
| Copy the words from a photo (`photo-words`) | whole-app changes only |
| Hear the words in a photo (`photo-listen`) | whole-app changes only |
| Check a screenshot of a chat for scams (`chat-scam`) | whole-app changes only |
| Tidy and rewrite a message more clearly (`rewrite-clear`) | whole-app changes only |
| Turn an email signature into a contact (`signature-contact`) | whole-app changes only |

## Wow list and extension work

| Idea | Status |
|---|---|
| Finish jobs inside the Share sheet (video too) | not started |
| Live progress on the Lock Screen, live widgets | not started |
| Real-photo mirror, cinema, TV, phone, frame, jumbotron scenes | not started (same mask method as the billboards) |
| Faster large video batches | not started |
| Plain first-use explainer per tool | not started |
| File kinds: open what can be opened, say why not | partly there already (old video converts to MP4 first); not re-checked |
