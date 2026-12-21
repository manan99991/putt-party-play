# Tool upgrades (branch `tenzy-upgrades-21dec`)

For the release after the one in App Review. Updated 21 Dec 2026, evening.

How to read it. **State** is what the tool was like when its code was read in this pass. *not re-read* means exactly that: the only
evidence is the December audit's score and the older tests, so it is not a claim that the tool works. **Written**: the change is in the code.
**CI**: its output test passed on the build Mac, with the run number. **Phone**: someone looked at it on a real iPhone.

**CI: no test in this document has passed yet.** Two runs compiled (50904450297, 50913385832) but were stopped before any result came
out. The commits after 57f7a0ba have not been compiled either.

## Whole-app changes

| Change | Reaches | Test | Written | CI | Phone |
|---|---|---|---|---|---|
| Several items from every picker; the rest wait in line ("2 of 5") | 30+ pickers, Home, file page, ready-made tools | PickSeveralTests | yes | no | to check: swipe |
| Readable segmented control | 68 places (not the Share sheet) | SegmentsTests | yes | no | no |
| One standard video colour | 12 effect and export paths | EffectFidelityTests | yes | no | to check: HDR clip |
| One recording clock | 4 record buttons | VoiceMemoTests | yes | no | to check: microphone |
| Describe it builds every job named, in order, and says what it can't do | Home box, Build your own | PlanCompleteTests, PlannerCorpusTests | yes | no | no |
| A photo or video that won't load is explained | every photo and video picker | PDFPageTruthTests | yes | no | no |
| PDF pages shown and saved the way readers show them, one at a time | Redact, Annotate, Sign, Convert, Organize, Make Searchable, Read aloud, PDF flows | PDFPageTruthTests | yes | no | no |
| Finished files never replace each other | audio tools, Animate, Video Studio, PDF Convert, Zip | PDFPageTruthTests | yes | no | no |
| Long jobs on the Lock Screen and in the Dynamic Island, with time left; says when iOS paused it | every tool page, ready-made tools, shrink batches | JobLiveTests | yes | no | to check: yes |
| First-visit explainer: what it does, what it can't | 35 tools | ToolGuideTests | yes | no | no |
| Videos made smaller, silent or sound-only inside the Share sheet | Share sheet | ShareVideoTests | yes | no | to check: memory limit, real share |

## Tools

| Tool | State | What was found | What changed | Test | Written | CI | Phone |
|---|---|---|---|---|---|---|---|
| Photo Studio (`studio`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Pro Camera (`procam`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Video (`video`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Format Fixer (`formatfix`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Fit Under a Limit (`fitit`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Privacy Scrubber (`scrub`) | works | Loading read. A picture that can't be read did nothing. | Says so. | older tests only | yes | no | no |
| Identify (`identify`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Long Screenshot (`stitch`) | works | Read. A free turn is only used when it works; says why when the shots don't line up. Holds up to 12 shots in memory. | nothing needed so far | older tests only | - | no | no |
| QR & Wi‑Fi (`qrwifi`) | works | Photo scan read. A photo that wouldn't load did nothing. | Explained (shared loader). | PDFPageTruthTests (loader) | yes | no | no |
| Cleaner (`cleaner`) | weak | Controls read: the picked choice was unreadable. | Own segmented control. | SegmentsTests | yes | no | no |
| Shrink Videos (`shrinkvideos`) | weak | One video at a time on big batches; its text promised more than it did. | Two at a time, progress by size; Lock Screen progress; true wording. | BatchRunTests | yes | no | to check: speed, heat |
| Shrink Photos (`shrinkphotos`) | works | Run read; shares Shrink Videos' page. | Two at a time. | BatchRunTests | yes | no | no |
| Free up space (`reclaim`) | weak | Controls and run read: picked choice unreadable; one video at a time. | Segments; two at a time; Lock Screen progress. | SegmentsTests, BatchRunTests | yes | no | to check: speed, heat |
| Scan (`scan`) | works | Import read only: a very long PDF would fill the memory. | 60 pages at most, and names the tools that take any length. | older tests only | yes | no | no |
| Data Grabber (`datagrab`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Redact (`pdfredact`) | failing | A locked or damaged PDF did nothing at all. Pages stored turned (most scanners) were cut off. A 100-page PDF filled the memory. | One right page renderer; pages one at a time; says why. A page that can't be made stops the job instead of going missing. | PDFPageTruthTests, RedactProofTests | yes | no | no |
| Receipts & Bills (`sorted`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Search My Photos (`memory`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Warranty & Receipts (`warranty`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Text Studio (`textstudio`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Think it through (`thinking`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Medicine Reminders (`medreminder`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Price Watch (`pricewatch`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Photo to Checklist (`planner`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Morning Summary (`brief`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Mood Diary (`daydiary`) | works | Recording part read: the clock started while the permission question was up. | Shared clock. | VoiceMemoTests | yes | no | to check: microphone |
| Plan My Day (`untangle`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Menu Assistant (`menu`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Business Cards (`cards`) | weak | Handles, slogans and template filler taken as the name. | The name that agrees with the email wins. | CardReadingTests | yes | no | no |
| Annotate (`pdfannotate`) | failing | Same three faults as Redact. | Same fix. | PDFPageTruthTests | yes | no | no |
| Convert (`pdfconvert`) | failing | Turned pages cut off; every page held at full size; a locked PDF said nothing. | Same fix; results no longer overwrite each other. | PDFPageTruthTests, PDFTablesTests | yes | no | no |
| Organize Pages (`pdfpages`) | weak | All page pictures made on the main thread before anything showed; a locked PDF added as a second file was not explained. | Pages drawn when needed; says why. | PDFPageTruthTests | yes | no | no |
| Sign (`pdfsign`) | failing | On a turned page the signature landed somewhere else than on screen; long PDFs filled the memory. | Same renderer on screen and in the file. | PDFPageTruthTests | yes | no | no |
| Protect (`pdfprotect`) | works | Loading and saving read. Unlocks a locked file; output reopened to check. | nothing needed so far | PDFPageTruthTests (locking) | - | no | no |
| Make Searchable (`pdfsearchable`) | weak | Held every page of a long scan in memory: the very job it is for. | Page by page. | PDFPageTruthTests (engine) | yes | no | no |
| Fill a Form (`pdfform`) | works | Loading and saving read. Locked and damaged files are explained; output reopened to check. | nothing needed so far | older tests only | - | no | no |
| Make a Zip (`zipmaker`) | weak | Every file held in memory twice: a long video would close the app. | Written piece by piece; checked by reading it back. | PDFPageTruthTests (zip) | yes | no | no |
| Video Studio (`celebrate`) | weak | One billboard photo, cut off on wide video; HDR clips written as ordinary colour. | 4 photo billboards, tall and wide, fitted to the frame; wind on snow, petals and embers. Other scenes are still drawings. | EffectFidelityTests, StageFXTests | yes | no | to check: HDR clip |
| Social Video (`post`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Funny Moments (`funny`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Beat Reel (`beatreel`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Movie Trailer (`trailer`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Animate (`animate`) | failing | Every 2nd photo upside down in Whoosh; white came out grey in all 25 styles; pages stopped dead, dust rose. | Engine colours, camera, page physics, wind. | EffectFidelityTests | yes | no | to check: motion feel |
| Collage (`collage`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Face Emoji (`faceemoji`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Meme Maker (`meme`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Put Me In… (`scenes`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Comic Strip (`comicstrip`) | failing | Opened Apple's drawing window once per panel; one photo gave the same picture four times. | One batch, one look, four real shots. | ComicPanelsTests | yes | no | to check: Apple's drawing |
| Sticker Maker (`sticker`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Audio Convert (`audioconvert`) | works | Read. Making a new file replaced one being sent. | Same fix. No Stop button on a long job: still missing. | PDFPageTruthTests (names) | yes | no | no |
| Compress Audio (`audiocompress`) | works | Read. Same. | Same. | PDFPageTruthTests (names) | yes | no | no |
| Ringtone (`ringtone`) | works | Saving read. Same. | Same. | PDFPageTruthTests (names) | yes | no | no |
| Trim & Fade (`audioedit`) | works | Read. Same. | Same. | PDFPageTruthTests (names) | yes | no | no |
| Join & Speed (`audiomix`) | failing | Two files with the same name: the second result replaced the first. | Each result in its own folder. | PDFPageTruthTests (names) | yes | no | no |
| Name My Audio (`audiotags`) | works | Saving read. Same. | Same. | PDFPageTruthTests (names) | yes | no | no |
| Audio Cleanup (`audioclean`) | works | Read. Same. | Same. | PDFPageTruthTests (names) | yes | no | no |
| Meeting Notes (`meetingnotes`) | weak | Always the phone's own language. | Pick the spoken language; translate. | VoiceMemoTests | yes | no | to check: a real non-English recording |
| Change a Voice (`soundboard`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Translate (`translate`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Voice → Notes (`voicenotes`) | failing | No clock while recording; offered languages the phone can't do. | One clock across pauses; the phone's own languages; translate the words. | VoiceMemoTests | yes | no | to check: microphone, other languages |
| Scam Check (`shield`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Contacts (`contacts`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Flashlight+ (`light`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Find My Phone (`findphone`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Fix It (`fixit`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| What Am I Agreeing To? (`terms`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Subscriptions (`subfinder`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Can I Park Here? (`parksign`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Split the Bill (`billsplit`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Car Accident Kit (`accident`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Home Inventory (`inventory`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Measure (`measure`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| GPS Dashboard (`gpsdash`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Audio Lab (`audiolab`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Sleep Sounds (`rest`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| See & Read (`seeread`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Color Vision (`colorvision`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| File Opener (`fileviewer`) | weak | A whole zip was read into memory to list it; old videos had no pause or scrub. | Read where it lies; player rewritten with pause, scrub and time. | LegacyVideoDecoderTests, LegacyVideoTests | yes | no | to check: sound of a real .vob |
| Price Check (`pricecheck`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Vault (`vault`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Invoices & Quotes (`invoice`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Business Miles (`mileage`) | weak | Read. Everything typed by hand, miles too. | Works out the road miles between two places; offers the drives the phone noticed. | PriceReadTests, BusinessBooksTests | yes | no | to check: a real route |
| Price List (`pricelist`) | weak | Read. Everything typed by hand. | Reads a photo of a list, menu or price board, to check before adding. | PriceReadTests | yes | no | to check: a real menu photo |
| Notes from Speech (`speechnotes`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |
| Audio Editor (`audiostudio`) | *not re-read* | | whole-app changes only | older tests only | - | no | no |

34 of 85 read in this pass, some only in part (it says which part). 51 still to read.

## Ways in

Ways that work the same for every tool, so they are not repeated in each row:

- **Opens from its tile, search or a link**: ToolSmokeTests opens every tool in the list and scrolls it. It proves the page opens, not that the job works.
- **Siri, Shortcuts, Control Center, widget link**: all open a tool by its id. EntryPointTests.testEveryToolIdOpensFromOutside sends every id through (written, not passed). Speaking to Siri: gap.
- **Tapping a notification**: AlertOpensPageTests and ReminderRealTests cover the routing. A finished-job alert for each tool: gap.
- **Opening a finished item again from My stuff**: gap for every tool.
- **Denied permission** and **a very large file**: gap, apart from the long PDF and the big zip in PDFPageTruthTests.
- **Several runs in a row**: FlowMatrixTests (11 flows, 6 times) and EntryPointTests (every page opened three times), written, not passed. Leftover camera or microphone use: gap, needs a phone.

"written" below means EntryPointTests hands that kind of file, good and damaged, to the tool's real page and checks that the page took it
and visibly changed. It does not check the finished file; the flows' finished files are checked in FlowMatrixTests.

| Tool | Page opens | Handed a file (Home, start buttons, file page, Share sheet, ready-made) | Its own camera | Its own recorder | Finished output checked |
|---|---|---|---|---|---|
| Photo Studio (`studio`) | ToolSmokeTests | photo: written | CameraButtonTests | n/a | ToolFlowTests |
| Pro Camera (`procam`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Video (`video`) | ToolSmokeTests | video: written | CameraButtonTests | n/a | ToolFlowTests |
| Format Fixer (`formatfix`) | ToolSmokeTests | n/a | n/a | n/a | ToolFlowTests |
| Fit Under a Limit (`fitit`) | ToolSmokeTests | PDF, photo, video: written | CameraButtonTests | n/a | ToolFlowTests |
| Privacy Scrubber (`scrub`) | ToolSmokeTests | photo: written | CameraButtonTests | n/a | ToolFlowTests |
| Identify (`identify`) | ToolSmokeTests | photo: written | gap | n/a | not looked up |
| Long Screenshot (`stitch`) | ToolSmokeTests | n/a | n/a | n/a | ToolFlowTests |
| QR & Wi‑Fi (`qrwifi`) | ToolSmokeTests | n/a | n/a | n/a | ToolFlowTests |
| Cleaner (`cleaner`) | ToolSmokeTests | n/a | n/a | n/a | SegmentsTests (written) |
| Shrink Videos (`shrinkvideos`) | ToolSmokeTests | n/a | n/a | n/a | BatchRunTests (written) |
| Shrink Photos (`shrinkphotos`) | ToolSmokeTests | n/a | n/a | n/a | BatchRunTests (written) |
| Free up space (`reclaim`) | ToolSmokeTests | n/a | n/a | n/a | SegmentsTests, BatchRunTests (written) |
| Scan (`scan`) | ToolSmokeTests | photo: written | gap | n/a | ToolFlowTests |
| Data Grabber (`datagrab`) | ToolSmokeTests | n/a | n/a | n/a | ToolFlowTests |
| Redact (`pdfredact`) | ToolSmokeTests | PDF: written | n/a | n/a | PDFPageTruthTests, RedactProofTests (written) |
| Receipts & Bills (`sorted`) | ToolSmokeTests | n/a | gap | n/a | ToolFlowTests |
| Search My Photos (`memory`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Warranty & Receipts (`warranty`) | ToolSmokeTests | n/a | gap | n/a | not looked up |
| Text Studio (`textstudio`) | ToolSmokeTests | n/a | n/a | n/a | ToolFlowTests |
| Think it through (`thinking`) | ToolSmokeTests | n/a | n/a | gap | not looked up |
| Medicine Reminders (`medreminder`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Price Watch (`pricewatch`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Photo to Checklist (`planner`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Morning Summary (`brief`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Mood Diary (`daydiary`) | ToolSmokeTests | n/a | n/a | gap | VoiceMemoTests (written) |
| Plan My Day (`untangle`) | ToolSmokeTests | n/a | n/a | gap | not looked up |
| Menu Assistant (`menu`) | ToolSmokeTests | photo: written | n/a | n/a | not looked up |
| Business Cards (`cards`) | ToolSmokeTests | photo: written | gap | n/a | CardReadingTests (written) |
| Annotate (`pdfannotate`) | ToolSmokeTests | PDF: written | n/a | n/a | PDFPageTruthTests (written) |
| Convert (`pdfconvert`) | ToolSmokeTests | PDF: written | n/a | n/a | PDFPageTruthTests, PDFTablesTests (written) |
| Organize Pages (`pdfpages`) | ToolSmokeTests | PDF: written | n/a | n/a | PDFPageTruthTests (written) |
| Sign (`pdfsign`) | ToolSmokeTests | PDF: written | n/a | n/a | PDFPageTruthTests (written) |
| Protect (`pdfprotect`) | ToolSmokeTests | PDF: written | n/a | n/a | PDFPageTruthTests (locking) (written) |
| Make Searchable (`pdfsearchable`) | ToolSmokeTests | PDF: written | n/a | n/a | PDFPageTruthTests (engine) (written) |
| Fill a Form (`pdfform`) | ToolSmokeTests | PDF: written | n/a | n/a | not looked up |
| Make a Zip (`zipmaker`) | ToolSmokeTests | PDF, recording, file: written | n/a | n/a | PDFPageTruthTests (zip) (written) |
| Video Studio (`celebrate`) | ToolSmokeTests | photo, video: written | CameraButtonTests | n/a | EffectFidelityTests, StageFXTests (written) |
| Social Video (`post`) | ToolSmokeTests | video: written | CameraButtonTests | n/a | SocialPostTests |
| Funny Moments (`funny`) | ToolSmokeTests | video: written | CameraButtonTests | n/a | not looked up |
| Beat Reel (`beatreel`) | ToolSmokeTests | video: written | CameraButtonTests | n/a | BeatReelTests |
| Movie Trailer (`trailer`) | ToolSmokeTests | video: written | CameraButtonTests | n/a | TrailerTests |
| Animate (`animate`) | ToolSmokeTests | photo: written | n/a | n/a | EffectFidelityTests (written) |
| Collage (`collage`) | ToolSmokeTests | photo: written | n/a | n/a | not looked up |
| Face Emoji (`faceemoji`) | ToolSmokeTests | photo: written | n/a | n/a | not looked up |
| Meme Maker (`meme`) | ToolSmokeTests | photo: written | n/a | n/a | not looked up |
| Put Me In… (`scenes`) | ToolSmokeTests | photo: written | n/a | n/a | not looked up |
| Comic Strip (`comicstrip`) | ToolSmokeTests | photo: written | n/a | n/a | ComicPanelsTests (written) |
| Sticker Maker (`sticker`) | ToolSmokeTests | photo: written | n/a | n/a | not looked up |
| Audio Convert (`audioconvert`) | ToolSmokeTests | recording, video: written | n/a | n/a | PDFPageTruthTests (names) (written) |
| Compress Audio (`audiocompress`) | ToolSmokeTests | recording, video: written | n/a | n/a | PDFPageTruthTests (names) (written) |
| Ringtone (`ringtone`) | ToolSmokeTests | video: written | n/a | n/a | PDFPageTruthTests (names) (written) |
| Trim & Fade (`audioedit`) | ToolSmokeTests | recording, video: written | n/a | n/a | PDFPageTruthTests (names) (written) |
| Join & Speed (`audiomix`) | ToolSmokeTests | recording, video: written | n/a | n/a | PDFPageTruthTests (names) (written) |
| Name My Audio (`audiotags`) | ToolSmokeTests | recording: written | n/a | n/a | PDFPageTruthTests (names) (written) |
| Audio Cleanup (`audioclean`) | ToolSmokeTests | recording, video: written | n/a | n/a | PDFPageTruthTests (names) (written) |
| Meeting Notes (`meetingnotes`) | ToolSmokeTests | recording, video: written | n/a | n/a | VoiceMemoTests (written) |
| Change a Voice (`soundboard`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Translate (`translate`) | ToolSmokeTests | n/a | CameraButtonTests | gap | not looked up |
| Voice → Notes (`voicenotes`) | ToolSmokeTests | n/a | n/a | gap | VoiceMemoTests (written) |
| Scam Check (`shield`) | ToolSmokeTests | photo: written | n/a | n/a | ToolFlowTests, ScamCorpusTests |
| Contacts (`contacts`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Flashlight+ (`light`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Find My Phone (`findphone`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Fix It (`fixit`) | ToolSmokeTests | n/a | gap | n/a | not looked up |
| What Am I Agreeing To? (`terms`) | ToolSmokeTests | text: written | n/a | n/a | not looked up |
| Subscriptions (`subfinder`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Can I Park Here? (`parksign`) | ToolSmokeTests | n/a | gap | n/a | not looked up |
| Split the Bill (`billsplit`) | ToolSmokeTests | n/a | gap | n/a | not looked up |
| Car Accident Kit (`accident`) | ToolSmokeTests | n/a | gap | n/a | not looked up |
| Home Inventory (`inventory`) | ToolSmokeTests | n/a | gap | n/a | not looked up |
| Measure (`measure`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| GPS Dashboard (`gpsdash`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Audio Lab (`audiolab`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Sleep Sounds (`rest`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| See & Read (`seeread`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Color Vision (`colorvision`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| File Opener (`fileviewer`) | ToolSmokeTests | file: written | n/a | n/a | LegacyVideoDecoderTests, LegacyVideoTests (written) |
| Price Check (`pricecheck`) | ToolSmokeTests | n/a | CameraButtonTests | n/a | not looked up |
| Vault (`vault`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Invoices & Quotes (`invoice`) | ToolSmokeTests | n/a | n/a | n/a | InvoiceTests |
| Business Miles (`mileage`) | ToolSmokeTests | n/a | n/a | n/a | BusinessBooksTests |
| Price List (`pricelist`) | ToolSmokeTests | n/a | n/a | n/a | BusinessBooksTests |
| Notes from Speech (`speechnotes`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |
| Audio Editor (`audiostudio`) | ToolSmokeTests | n/a | n/a | n/a | not looked up |

"not looked up": older tests may cover it; that has not been checked, so it is not counted as tested.

## Ready-made flows

96 flows. FlowMatrixTests runs every one on a realistic file (photos stored sideways, with a location) and judges the finished file, then on a damaged and an
empty one. Written, not passed. Flows that need speech, translation, Apple Intelligence, a real face or subject lifting may come out UNPROVEN on the build Mac and then need a phone.

| Flow | Ends on |
|---|---|
| Read a receipt into your expenses (`receipt-to-row`) | `run-receipt-to-row` |
| Shrink a photo to under 2 MB (`photo-under-2mb`) | `run-photo-under-2mb` |
| Make a photo safe to share (`safe-to-share`) | `run-safe-to-share` |
| Turn a business card into a contact (`card-to-contact`) | `run-card-to-contact` |
| Turn a poster into a calendar event (`poster-to-event`) | `run-poster-to-event` |
| Turn a whiteboard into a task list (`whiteboard-to-tasks`) | `run-whiteboard-to-tasks` |
| Make a passport photo (`passport-photo`) | `run-passport-photo` |
| Hide faces and numbers in a photo (`hide-sensitive`) | `run-hide-sensitive` |
| Sum up long text in 3 sentences (`short-summary`) | `run-short-summary` |
| Cut the subject out of a photo (`sticker`) | `run-sticker` |
| Turn a photo of a table into a spreadsheet (`table-to-sheet`) | `run-table-to-sheet` |
| Pull out links, emails and phone numbers (`links-and-numbers`) | `run-links-and-numbers` |
| Tidy up pasted text (`tidy-text`) | `run-tidy-text` |
| Check if a message is a scam (`scam-check`) | `run-scam-check` |
| Strip the tracking from a link (`clean-link`) | `run-clean-link` |
| Find the best deal on a shelf photo (`shelf-best-deal`) | `run-shelf-best-deal` |
| Turn a photo into a searchable PDF (`photo-to-pdf`) | `run-photo-to-pdf` |
| Turn text or a link into a QR code (`text-to-qr`) | `run-text-to-qr` |
| Find out what this is (`what-is-this`) | `run-what-is-this` |
| Scan pages into one PDF (`scan-to-pdf`) | `run-scan-to-pdf` |
| Sign a form and send it (`sign-and-send`) | `run-sign-and-send` |
| Receipt into this month's expense sheet (`receipt-run`) | `run-receipt-run` |
| WhatsApp a number without saving it (`whatsapp-no-save`) | `run-whatsapp-no-save` |
| Share my contact as a QR code (`contact-qr`) | `run-contact-qr` |
| Shrink a video under 25 MB and email it (`video-email`) | `run-video-email` |
| Shrink a video for chat (under 16 MB) (`video-chat`) | `run-video-chat` |
| Grab a still from a video (`video-still`) | `run-video-still` |
| Remove the sound from a video (`video-quiet`) | `run-video-quiet` |
| Turn a receipt into a return-by reminder (`return-by`) | `run-return-by` |
| Turn a Wi-Fi sign into a join code (`wifi-sign`) | `run-wifi-sign` |
| Put both sides of an ID on one page (`id-both-sides`) | `run-id-both-sides` |
| Hide, strip and shrink a photo to share (`share-shield`) | `run-share-shield` |
| Watermark a copy of my ID (`id-copy-watermarked`) | `run-id-copy-watermarked` |
| Passport photo: 35x45 mm under 50 KB (`portal-photo`) | `run-portal-photo` |
| Turn a voice memo into written notes (`memo-to-notes`) | `run-memo-to-notes` |
| Turn a meeting recording into tasks (`memo-to-tasks`) | `run-memo-to-tasks` |
| Check if a QR code is safe (`qr-safe`) | `run-qr-safe` |
| Translate a sign or menu into English (`sign-to-english`) | `run-sign-to-english` |
| Save a web page as a clean PDF (`page-to-pdf`) | `run-page-to-pdf` |
| Sum up a web page in 3 sentences (`page-summary`) | `run-page-summary` |
| Read it aloud, listen later (`listen-later`) | `run-listen-later` |
| Shrink a PDF under 5 MB and email it (`pdf-email`) | `run-pdf-email` |
| Join PDFs into one (`pdf-join`) | `run-pdf-join` |
| Keep just the first page of a PDF (`pdf-first-page`) | `run-pdf-first-page` |
| Cut a video's first 30 s, tall for stories (`video-story`) | `run-video-story` |
| Turn a video into a GIF (`video-gif`) | `run-video-gif` |
| Write out what was said in a video (`video-words`) | `run-video-words` |
| Photos into one collage (`photo-collage`) | `run-photo-collage` |
| Send where I am (`where-i-am`) | `run-where-i-am` |
| Turn photos into a GIF (`photos-gif`) | `run-photos-gif` |
| Turn photos into a flipbook (`photos-flipbook`) | `run-photos-flipbook` |
| Turn a photo into a sticker (`sticker-maker`) | `run-sticker-maker` |
| Put an emoji over every face (`emoji-faces`) | `run-emoji-faces` |
| Make a meme (`meme`) | `run-meme` |
| Decorate a video for a celebration (`video-celebrate`) | `run-video-celebrate` |
| Post a video to TikTok, Reels or Shorts (`video-post`) | `run-video-post` |
| Make a boomerang GIF from a video (`video-boomerang`) | `run-video-boomerang` |
| Change video speed (`video-fast`) | `run-video-fast` |
| Turn a photo into a pencil sketch (`photo-sketch`) | `run-photo-sketch` |
| Turn a photo into a comic (`photo-comic`) | `run-photo-comic` |
| Make a recording sound like a chipmunk (`voice-chipmunk`) | `run-voice-chipmunk` |
| Make a voice sound deep (`voice-deep`) | `run-voice-deep` |
| Make a voice sound like helium (`voice-helium`) | `run-voice-helium` |
| Make a voice sound like a giant (`voice-giant`) | `run-voice-giant` |
| Make a voice sound like a robot (`voice-robot`) | `run-voice-robot` |
| Make a voice sound like an alien (`voice-alien`) | `run-voice-alien` |
| Make a voice sound like a monster (`voice-monster`) | `run-voice-monster` |
| Make a voice sound like a walkie-talkie (`voice-walkie`) | `run-voice-walkie` |
| Make a voice echo like in a cave (`voice-cave`) | `run-voice-cave` |
| Make a voice sound like a ghost (`voice-ghost`) | `run-voice-ghost` |
| Make a voice sing in tune (`voice-autotune`) | `run-voice-autotune` |
| Make a voice sound like an announcer (`voice-announcer`) | `run-voice-announcer` |
| Make a voice sound like an old radio (`voice-radio`) | `run-voice-radio` |
| Turn a voice into a whisper (`voice-whisper`) | `run-voice-whisper` |
| Give a video a funny voice (`video-voice`) | `run-video-voice` |
| Make a before-and-after reveal (`before-after`) | `run-before-after` |
| Get a product photo ready to sell online (`photo-sell`) | `run-photo-sell` |
| Read a foreign letter out loud in English (`letter-listen`) | `run-letter-listen` |
| Sum up a lecture recording in 5 sentences (`lecture-summary`) | `run-lecture-summary` |
| Turn a meeting into tasks and email them (`meeting-email`) | `run-meeting-email` |
| Turn a voice memo into Spanish speech (`voice-spanish`) | `run-voice-spanish` |
| Sign a form and make it a PDF under 1 MB (`form-portal`) | `run-form-portal` |
| Scan a document to a PDF under 1 MB (`doc-portal`) | `run-doc-portal` |
| Watermark my ID and shrink it for upload (`id-portal`) | `run-id-portal` |
| Make a captioned tall clip for Reels (`reel-captions`) | `run-reel-captions` |
| Email the first minute of a video (`video-minute-email`) | `run-video-minute-email` |
| Sum up a PDF in 5 sentences (`pdf-summary`) | `run-pdf-summary` |
| Translate a PDF into English (`pdf-english`) | `run-pdf-english` |
| Listen to a PDF read aloud (`pdf-listen`) | `run-pdf-listen` |
| Hear a web page in English (`page-listen`) | `run-page-listen` |
| Email the tasks on a whiteboard (`whiteboard-email`) | `run-whiteboard-email` |
| Copy the words from a photo (`photo-words`) | `run-photo-words` |
| Hear the words in a photo (`photo-listen`) | `run-photo-listen` |
| Check a screenshot of a chat for scams (`chat-scam`) | `run-chat-scam` |
| Tidy and rewrite a message more clearly (`rewrite-clear`) | `run-rewrite-clear` |
| Turn an email signature into a contact (`signature-contact`) | `run-signature-contact` |

## Still to do, in order

1. Get the tests above to run and pass; fix what they find.
2. Read the other 51 tools.
3. Fill the gaps in "Ways in".
4. Custom-tool reliability: the planner sets are written (235 working + 118 held out, on top of the first 96) and unscored. Not started: a second method per step, Continue from here, iOS continued processing (needs `BGTaskSchedulerPermittedIdentifiers` and a background mode in ios/project.yml, which belongs to the release branch), try before save, "This isn't right".
5. Standout features: none started (conditions and for-each, show it once, learning defaults, ask your stuff, Siri and Share sheet to completion, share by link with a preview).
6. Live widgets; photo versions of the mirror, beach, cinema, TV, phone, frame, jumbotron and magazine scenes.
