# Tool upgrades (branch `tenzy-upgrades-21dec`)

For the release after 1.2.69. Updated 23 Dec 2026.

How to read it. **State** is what the tool was like when its code was read, before any fix. "Works" means the working code was read and no
fault was found or a small one was fixed; it is a reading, not a test, unless the CI column names a test. **Written**: the change is in the
code. **CI**: the tests named, how many passed, and the run. **Phone**: someone looked at it on a real iPhone; nobody has yet, for anything here.

**CI.** The full check 51194966093 (commit 7c713dd9, on the restarted build Mac) is green from start to end: the changed tools' tests, every unit test,
the page tests and the freeze tests. Rows below that name the narrow runs 51182045801, 51187381286 and 51190247405 were proved there first.
Newer than that check: everything in the strength pass below.

**The freeze tests were the Mac.** With memory free, all 6 passed twice. Longest hold: 0.7 to 1.1 s with the test driving the app (limit 1.8 s),
0.4 to 0.6 s when the app is simply opened. A real phone has not been measured.

Where those 0.4 to 0.6 s go (the main thread watched every 2 ms on Home, Contacts and File options, run 51192714041): loading the simulator's own frameworks
and Swift looking up types. The app's own longest piece is about 50 ms, laying out Home. No file, contact, photo or network work was seen on the main thread there.

## Whole-app changes

| Change | Reaches | Test | Written | CI | Phone |
|---|---|---|---|---|---|
| Several items from every picker; the rest wait in line ("2 of 5") | 30+ pickers, Home, file page, ready-made tools | PickSeveralTests | yes | PickSeveralTests: passed 4 (51074541872) | to check: swipe |
| Readable segmented control | 68 places (not the Share sheet) | SegmentsTests | yes | SegmentsTests: passed 1 (51074541872) | no |
| One standard video colour | 12 effect and export paths | EffectFidelityTests | yes | EffectFidelityTests: passed 6 (51074541872) | to check: HDR clip |
| One recording clock | 4 record buttons | VoiceMemoTests | yes | VoiceMemoTests: passed 3 (51074541872) | to check: microphone |
| Describe it builds every job named, in order, and says what it can't do | Home box, Build your own | PlanCompleteTests, PlannerCorpusTests | yes | PlanCompleteTests: passed 4 (51074541872); PlannerCorpusTests: passed 3 (51074541872) | no |
| A photo or video that won't load is explained | every photo and video picker | PDFPageTruthTests | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| PDF pages shown and saved the way readers show them, one at a time | Redact, Annotate, Sign, Convert, Organize, Make Searchable, Read aloud, PDF flows | PDFPageTruthTests | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Finished files never replace each other | audio tools, Animate, Video Studio, PDF Convert, Zip | PDFPageTruthTests | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Long jobs on the Lock Screen and in the Dynamic Island, with time left; says when iOS paused it | every tool page, ready-made tools, shrink batches | JobLiveTests | yes | JobLiveTests: passed 5 (51074541872) | to check: yes |
| First-visit explainer: what it does, what it can't | 35 tools | ToolGuideTests | yes | ToolGuideTests: passed 2 (51074541872) | no |
| Videos made smaller, silent or sound-only inside the Share sheet | Share sheet | ShareVideoTests | yes | ShareVideoTests: passed 4 (51074541872) | to check: memory limit, real share |
| Opening the app: background picture, location, translations, shared folder, contacts, alerts, Siri names and Home's own lists no longer hold the first screen; only the language in use is loaded | every start | FreezeGateTests | yes | FreezeGateTests: passed 6 (51182045801) and again (51190247405) on the restarted Mac | to check: yes |
| A refused permission is explained in the person's language, with a button to Settings | every tool with a message | PermissionTextTests | yes | PermissionTextTests: passed 3 (51074541872) | no |
| A photo too big for the phone's memory opens at a size that fits (50 megapixels; 12 in the Share sheet) | every photo picker, ready-made tools, Share sheet | BigFileTests | yes | BigFileTests: passed 6 (51074541872) | to check: Share sheet |
| One finished alert for each job, back to the page with the result, and "Finished" when nobody knows if it worked | every tool page. Before: 11 tools sent two, 8 opened an unrelated list and lost the open result | FinishedAlertTests | yes | FinishedAlertTests: passed 2 (51074541872) | to check: tap it |
| Results in My stuff: none dropped, cut or lost; texts open in full; a sheet that can't be read is never replaced | My stuff, expense sheets | KeptResultsTests | yes | KeptResultsTests: passed 8 (51074541872) | no |
| One shared phone never makes two people one | Contacts "Merge all", answers to "Ask for details", business cards, the business-card autorun | CodeReviewFixTests, ContactsDuplicatesTests | yes | CodeReviewFixTests: passed 10 (51074541872); ContactsDuplicatesTests: passed 5 (51074541872) | no |
| A tool is named for the language it translates into, also after a starter was changed | My tools, Save, Describe it | CodeReviewFixTests | yes | CodeReviewFixTests: passed 10 (51074541872) | no |
| "If you're unwell" only for people who say they are | Plan My Day | CodeReviewFixTests | yes | CodeReviewFixTests: passed 10 (51074541872) | no |
| Location texts say when Apple Maps is asked | permission texts, Privacy, Set up, parking, Plan My Day | CodeReviewFixTests (permission texts) | yes | CodeReviewFixTests: passed 10 (51074541872) | no |
| Lists are read off the main thread | Home, My stuff, Sheets, Results | KeptResultsTests (a check on the code) | yes | KeptResultsTests: passed 8 (51074541872) | to check: yes |
| Own tools that decide: "if", "unless", "on every page", "line by line" said in Spanish, French, German, Italian, Portuguese, Hindi, Japanese and Chinese, as well as English; step names, rules and the tool’s own name in those languages | Describe it, the step editor, results, Share sheet | StepRuleTests (new requests in RuleRequests) | yes | requests: passed on Linux (51112606058); the rest: compiled (51134604615), not run | to check: yes |
| Show it once: a before and an after become the steps; Tenzy runs them on the "before" and says if the result matches | Build | ShowOnceReadTests, ShowOnceRunTests, ShowOnceTests (screen) | yes | Reading: passed on Linux (51112606058); on real files: passed 7 (51182045801, 51187381286); screen: passed 2 (51182045801) | to check: yes |
| "Next up" widget: what Tenzy will remind you of next, counting down; medicines are never named on it | Home Screen, Lock Screen | NextUpTests, NextUpFeedTests | yes | NextUpTests: passed on Linux (51113707641); feed: passed 1 (51182045801) | to check: yes |
| Long jobs go on in the background with iOS 26’s own continued job (picture and video effects still pause) | every tool page | JobKeeperTests | yes | JobKeeperTests: passed 3 (51182045801) | to check: yes |
| Meter and Morning Summary alerts in the person’s language; coordinates never read 60.0 seconds | GPS Dashboard, Morning Summary | EverydayOutputTests | yes | passed on Linux (51104544747) | to check: no |
| Faces stay covered between looks in a video | Privacy Scrubber | ToolOutputGapTests | yes | passed (51190247405) | to check: no |
| Privacy text matches the published page (22 Dec) | Settings, store text, reviewer notes | none (wording) | yes | n/a | to check: no |
| Every alert, reminder, message to a caregiver, step description and step error in the app's nine languages; alerts already booked change with the language. The Share sheet too: it was English for everyone | whole app, Share sheet | AlertWordsTests, StepRuleTests | yes | AlertWordsTests: passed 3 (51187381286); StepRuleTests: passed 10 (51187381286) | to check: a native speaker for the medicine texts |
| Stop on long jobs, and the work really ends | Meeting Notes, Make Searchable, PDF Convert, Protect, Zip, Fit It, Format Fix, Privacy Scrubber video, Animate styles, video speed, Post It | StopJobTests (searchable PDF, pages to pictures, protect, zip) | yes | StopJobTests: passed 4 (51187381286); the other buttons: compiled only | to check: yes |
| The time left under a progress bar in the app's language | every progress bar | AlertWordsTests does not cover it | yes | compiled only | no |
| Real photos for the mirror, beach, cinema, TV, phone, frame, jumbotron and magazine scenes | Celebrate, Video Studio, ready-made tools | EffectFidelityTests | yes | EffectFidelityTests: passed 6 (51187381286) | to check: how they look |

## Tools

| Tool | State | What was found | What changed | Test | Written | CI | Phone |
|---|---|---|---|---|---|---|---|
| Photo Studio (`studio`) | weak | An older job could finish on a newer photo; quick taps ran two jobs and used two free turns. | The newest tap wins; the picker waits while it works. | StudioTests, ToolOutputQualityTests | yes | passed in the full run (51074541872) | no |
| Pro Camera (`procam`) | broken in part | Every long exposure was saved blown out to white: adding the frames also added how solid they were. | Frames are blended; the light trail and the background are right. Looks checked on a real portrait. | SeeSayShootOutputTests | yes | passed (51187381286); "the Pro finish keeps the face" skipped there | needs a phone: lens, exposure, focus, saving, the face check |
| Video (`video`) | failing | A second video picked while the first was loading could be paired with the first one's "original", which is the one offered for deletion. "1,500" KB was read as 1.5. | The original is only named with the video on screen; numbers read right. | AmountTests (numbers) | yes | AmountTests: passed 2 (51074541872) | no |
| Format Fixer (`formatfix`) | works | Working code read. | nothing needed so far | FormatCoverageTests | - | passed in the full run (51074541872) | no |
| Fit Under a Limit (`fitit`) | works | A locked PDF gave no reason. | Says so. | NeverBiggerTests, ToolOutputQualityTests | yes | passed in the full run (51074541872) | no |
| Privacy Scrubber (`scrub`) | broken in part | In a video, a phone number missed at one look stood readable until the next look; the test's first frame showed it. "Faces and text hidden" was said even when nothing was found. | The whole clip is looked at first, and each find is covered a third of a second before and after as well. Says when nothing was found. Live progress and Stop. | ToolOutputGapTests | yes | passed (51190247405) | needs a phone: faces in a moving video (the simulator can't find faces) |
| Identify (`identify`) | works | A slower answer could land on a newer photo. | Dropped. | IdentifyRealTests | yes | passed in the full run (51074541872) | no |
| Long Screenshot (`stitch`) | works | Read. A free turn is only used when it works; says why when the shots don't line up. Holds up to 12 shots in memory. | nothing needed so far | older tests only | - | no | no |
| QR & Wi‑Fi (`qrwifi`) | works | Photo scan read. A photo that wouldn't load did nothing. | Explained (shared loader). | PDFPageTruthTests (loader) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Cleaner (`cleaner`) | weak | Controls read: the picked choice was unreadable. | Own segmented control. | SegmentsTests | yes | SegmentsTests: passed 1 (51074541872) | no |
| Shrink Videos (`shrinkvideos`) | weak | One video at a time on big batches; its text promised more than it did. | Two at a time, progress by size; Lock Screen progress; true wording. | BatchRunTests | yes | BatchRunTests: passed 3 (51074541872) | to check: speed, heat |
| Shrink Photos (`shrinkphotos`) | works | Run read; shares Shrink Videos' page. | Two at a time. | BatchRunTests | yes | BatchRunTests: passed 3 (51074541872) | no |
| Free up space (`reclaim`) | weak | Controls and run read: picked choice unreadable; one video at a time. | Segments; two at a time; Lock Screen progress. | SegmentsTests, BatchRunTests | yes | SegmentsTests: passed 1 (51074541872); BatchRunTests: passed 3 (51074541872) | to check: speed, heat |
| Scan (`scan`) | works | Import read only: a very long PDF would fill the memory. | 60 pages at most, and names the tools that take any length. | older tests only | yes | no | no |
| Data Grabber (`datagrab`) | works | Working code read. | nothing needed so far | EngineTests | - | passed in the full run (51074541872) | no |
| Redact (`pdfredact`) | failing | A locked or damaged PDF did nothing at all. Pages stored turned (most scanners) were cut off. A 100-page PDF filled the memory. | One right page renderer; pages one at a time; says why. A page that can't be made stops the job instead of going missing. | PDFPageTruthTests, RedactProofTests | yes | PDFPageTruthTests: passed 8 (51074541872); RedactProofTests: passed 1 (51074541872) | no |
| Receipts & Bills (`sorted`) | works | Working code read. One unreadable saved letter hid the rest. | Saved lists read entry by entry. | SafeListTests | yes | SafeListTests: passed 3 (51074541872) | no |
| Search My Photos (`memory`) | works | Read. Asks before building its index; answers only when a value was asked for. | nothing needed so far | PhotoFinderScoreTests, PhotoIndexPacerTests | - | passed in the full run (51074541872) | no |
| Warranty & Receipts (`warranty`) | works | Working code read. | nothing needed so far | SmartReceiptsTests | - | passed in the full run (51074541872) | no |
| Text Studio (`textstudio`) | weak | "Fix" broke web and email addresses, gave an empty box for a very short text, and took odd guesses ("shoud" became "shout"). Said Apple Intelligence was missing when it was busy. | All four fixed; the text is always kept. | SeeSayShootOutputTests, EngineTests | yes | passed (51187381286) | needs a phone: Apple Intelligence rewrites |
| Think it through (`thinking`) | works | Working code read. | nothing needed so far | ThinkNumbersTests | - | passed in the full run (51074541872) | no |
| Medicine Reminders (`medreminder`) | failing | Tapping "Taken" on the Lock Screen could open an empty list, stop the reminders, and erase every medicine at the next save. One unreadable saved medicine made the whole list look empty, and the next save erased it. | Never saved over while locked, and the dose is kept until it opens. Read one by one; the old file is put aside. | LockedPhoneTests, SafeListTests | yes | LockedPhoneTests: passed 3 (51074541872); SafeListTests: passed 3 (51074541872) | no |
| Price Watch (`pricewatch`) | works | Showed every price in dollars, whatever the page used. | The number as it is on the page. 22 Dec: reads ₹1,29,999, 1 299,99 € and €1.299 right, never crashes on a huge number, and its alert is in the person’s language. | PriceWatchOutputTests | yes | passed on Linux (51104544747); Mac not yet | no |
| Photo to Checklist (`planner`) | failing | Opened while the phone was locked, the list looked empty and the next save erased it. Deleting an item was final. | Never saved over while locked; deleted items go to Recently deleted. | LockedPhoneTests | yes | LockedPhoneTests: passed 3 (51074541872) | no |
| Morning Summary (`brief`) | works | Working code read. | nothing needed so far | EverydayOutputTests | - | passed on Linux (51104544747); Mac not yet | no |
| Mood Diary (`daydiary`) | failing | Answering the reminder after a restart, before the first unlock, replaced the diary's key: every earlier day would be unreadable for good. A day that couldn't be opened was written over. A recording was lost if the app closed while it was written out. | The key is only made when there never was one; a day is never written over; the recording is kept first. One recording clock. | DiarySafetyTests, VoiceMemoTests | yes | DiarySafetyTests: passed 4 (51074541872); VoiceMemoTests: passed 3 (51074541872) | to check: microphone |
| Plan My Day (`untangle`) | works | Working code read. | nothing needed so far | UntangleFixedTimeTests | - | passed in the full run (51074541872) | no |
| Menu Assistant (`menu`) | works | Exchange rate "1,234" was read as 1.234. Reads 6 pages at most and doesn't say so. | Rate read right; the page limit is said. | AmountTests (numbers) | yes | AmountTests: passed 2 (51074541872) | no |
| Business Cards (`cards`) | weak | Handles, slogans and template filler taken as the name. | The name that agrees with the email wins. | CardReadingTests | yes | CardReadingTests: passed 3 (51074541872) | no |
| Annotate (`pdfannotate`) | failing | Same three faults as Redact. | Same fix. | PDFPageTruthTests | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Convert (`pdfconvert`) | failing | Turned pages cut off; every page held at full size; a locked PDF said nothing. | Same fix; results no longer overwrite each other. | PDFPageTruthTests, PDFTablesTests | yes | PDFPageTruthTests: passed 8 (51074541872); PDFTablesTests: passed 1 (51074541872) | no |
| Organize Pages (`pdfpages`) | weak | All page pictures made on the main thread before anything showed; a locked PDF added as a second file was not explained. | Pages drawn when needed; says why. | PDFPageTruthTests | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Sign (`pdfsign`) | failing | On a turned page the signature landed somewhere else than on screen; long PDFs filled the memory. | Same renderer on screen and in the file. | PDFPageTruthTests | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Protect (`pdfprotect`) | works | Loading and saving read. Unlocks a locked file; output reopened to check. | nothing needed so far | PDFPageTruthTests (locking) | - | PDFPageTruthTests: passed 8 (51074541872) | no |
| Make Searchable (`pdfsearchable`) | weak | Held every page of a long scan in memory: the very job it is for. | Page by page. | PDFPageTruthTests (engine) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Fill a Form (`pdfform`) | works | Loading and saving read. Locked and damaged files are explained; output reopened to check. | nothing needed so far | older tests only | - | no | no |
| Make a Zip (`zipmaker`) | weak | Every file held in memory twice: a long video would close the app. | Written piece by piece; checked by reading it back. | PDFPageTruthTests (zip) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Video Studio (`celebrate`) | weak | One billboard photo, cut off on wide video; HDR clips written as ordinary colour. | 4 photo billboards, tall and wide, fitted to the frame; wind on snow, petals and embers. Other scenes are still drawings. | EffectFidelityTests, StageFXTests | yes | EffectFidelityTests: passed 6 (51074541872); StageFXTests: passed 3 (51074541872) | to check: HDR clip |
| Social Video (`post`) | weak | A video that didn't load said nothing. | Says why. Damaged videos are refused. | FlowMatrixTests | yes | FlowMatrixTests: passed 4 (51074541872) | no |
| Funny Moments (`funny`) | works | Working code read. | nothing needed so far | SynthTests | - | passed in the full run (51074541872) | no |
| Beat Reel (`beatreel`) | works | Clips that didn't load were left out in silence. | Counted and said. | BeatReelTests | yes | BeatReelTests: passed 3 (51074541872) | no |
| Movie Trailer (`trailer`) | works | Clips that didn't load were left out in silence. | Counted and said. | TrailerTests | yes | TrailerTests: passed 6 (51074541872) | no |
| Animate (`animate`) | failing | Every 2nd photo upside down in Whoosh; white came out grey in all 25 styles; pages stopped dead, dust rose. | Engine colours, camera, page physics, wind. | EffectFidelityTests | yes | EffectFidelityTests: passed 6 (51074541872) | to check: motion feel |
| Collage (`collage`) | works | Photos that didn't load were left out in silence. | Counted and said. | SmartCollageTests | yes | passed in the full run (51074541872) | no |
| Face Emoji (`faceemoji`) | weak | Faces found on the last photo could be put on a new one. | Dropped. | FaceFunTests | yes | passed in the full run (51074541872) | no |
| Meme Maker (`meme`) | weak | Jokes written for the last photo replaced the words on a new one, and words typed meanwhile were lost. | Both kept apart. | MemeWriterTests | yes | passed in the full run (51074541872) | no |
| Put Me In… (`scenes`) | works | A second drawing with the same name replaced the first. | Each is kept. | SeeSayShootOutputTests | yes | passed (51182045801) | needs a phone: Apple's own drawing |
| Comic Strip (`comicstrip`) | failing | Opened Apple's drawing window once per panel; one photo gave the same picture four times. | One batch, one look, four real shots. | ComicPanelsTests | yes | ComicPanelsTests: passed 3 (51074541872) | to check: Apple's drawing |
| Sticker Maker (`sticker`) | works | Read in part (making, saving, moving stickers). | nothing needed so far | CutoutStudioTests, StickerMotionTests | - | passed in the full run (51074541872) | no |
| Audio Convert (`audioconvert`) | works | Read. Making a new file replaced one being sent. | Same fix. No Stop button on a long job: still missing. | PDFPageTruthTests (names) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Compress Audio (`audiocompress`) | works | Read. Same. | Same. | PDFPageTruthTests (names) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Ringtone (`ringtone`) | works | Saving read. Same. | Same. | PDFPageTruthTests (names) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Trim & Fade (`audioedit`) | works | Read. Same. | Same. | PDFPageTruthTests (names) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Join & Speed (`audiomix`) | failing | Two files with the same name: the second result replaced the first. | Each result in its own folder. | PDFPageTruthTests (names) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Name My Audio (`audiotags`) | works | Saving read. Same. | Same. | PDFPageTruthTests (names) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Audio Cleanup (`audioclean`) | works | Read. Same. | Same. | PDFPageTruthTests (names) | yes | PDFPageTruthTests: passed 8 (51074541872) | no |
| Meeting Notes (`meetingnotes`) | weak | Always the phone's own language. | Pick the spoken language; translate. | VoiceMemoTests | yes | VoiceMemoTests: passed 3 (51074541872) | to check: a real non-English recording |
| Change a Voice (`soundboard`) | works | Working code read. | nothing needed so far | VoiceFXTests | - | passed in the full run (51074541872) | no |
| Translate (`translate`) | works | Read. How lines on a photo and long texts are put together is now tested. | nothing needed | SeeSayShootOutputTests | yes | passed (51182045801) | needs a phone: the translation itself, live camera |
| Voice → Notes (`voicenotes`) | failing | No clock while recording; offered languages the phone can't do. | One clock across pauses; the phone's own languages; translate the words. | VoiceMemoTests | yes | VoiceMemoTests: passed 3 (51074541872) | to check: microphone, other languages |
| Scam Check (`shield`) | works | Working code read. | nothing needed so far | ScamCorpusTests | - | ScamCorpusTests: passed 1 (51074541872) | no |
| Contacts (`contacts`) | failing | Moving contacts to another account went ahead when its safety copy had failed, and removed a card whose second number was nowhere else. | No copy, no move; a card is only removed when everything on it is on the other one. | DiarySafetyTests | yes | DiarySafetyTests: passed 4 (51074541872) | no |
| Flashlight+ (`light`) | broken in part | Morse left too long a gap between words, and dropped letters with accents. | Right gap; é is sent as E. | SeeSayShootOutputTests, EngineTests | yes | passed (51182045801) | needs a phone: the light |
| Find My Phone (`findphone`) | works | Read. Comes back after a call. | nothing needed so far | PhoneFinderTests | - | passed in the full run (51074541872) | no |
| Fix It (`fixit`) | works | A slower answer could land on a newer photo. | Dropped. | FixItTests | yes | passed in the full run (51074541872) | no |
| What Am I Agreeing To? (`terms`) | works | An empty page gave no reason. | Says so. | TermsExplainerTests | yes | passed in the full run (51074541872) | no |
| Subscriptions (`subfinder`) | works | A subscription renewing within days got no reminder. | Reminds sooner. | SubFinderTests | yes | SubFinderTests: passed 6 (51074541872) | no |
| Can I Park Here? (`parksign`) | works | A slower answer could land on a newer photo. | Dropped. | ParkSignTests | yes | passed in the full run (51074541872) | no |
| Split the Bill (`billsplit`) | weak | Discounts and service charges were left out of the shares. | Shared out; an incomplete read is said. | BillSplitTests | yes | BillSplitTests: passed 6 (51074541872) | no |
| Car Accident Kit (`accident`) | broken in part | A report that couldn't be written wasn't explained. A long account ran off the page, and the last line of a page could be cut off. The licence reader gave up where the newest reader can't start. | Tries smaller photos, then none, and says which; Try again, Send as text; everything typed is kept. Long accounts go on to more pages, drawn exactly as measured. The older barcode reader as a second try. | AccidentKitTests, ToolOutputGapTests | yes | passed 11 (51190247405); licence passed (51187381286) | needs a phone: camera, a real licence |
| Home Inventory (`inventory`) | weak | Values like 1,200 were read as 1.20. | Read right; a PDF that can't be written says so. | AmountTests | yes | AmountTests: passed 2 (51074541872) | no |
| Measure (`measure`) | works | The photo button did nothing when the picture failed. | Says so; the measurement stays. | MeasureTests | yes | passed in the full run (51074541872) | no |
| GPS Dashboard (`gpsdash`) | works | Working code read. Needs a phone outdoors to judge. | nothing needed so far | EverydayOutputTests | - | passed on Linux (51104544747); Mac not yet | no |
| Audio Lab (`audiolab`) | works | Working code read. | nothing needed so far | TuneGuideTests | - | passed in the full run (51074541872) | no |
| Sleep Sounds (`rest`) | failing | A call or an alarm ended the night listening for good while it still said "Listening"; so did the sleep sound ending. A fan coming on was recorded all night (about 11 MB a minute). The clip being recorded in the morning was lost. | Carries on after a call and says when; steady noise becomes the room's normal; last clip kept; clips a tenth of the size. | NightListenTests | yes | NightListenTests: passed 5 (51074541872) | no |
| See & Read (`seeread`) | works | Faint print read back after each magnifier look; a sign read aloud. | nothing needed | SeeSayShootOutputTests | yes | passed (51187381286); "a person is described" skipped: the simulator can't start that model | needs a phone: people, live camera |
| Color Vision (`colorvision`) | broken in part | "See it as they do" and the "Which type am I?" check used rough numbers. The check's colour pairs were ones a colour-blind person can still tell apart, so it could say "typical" to someone who isn't. | Published models of colour-blind sight; the pairs now vanish for the eye they are meant for. The colour fix itself was good and is unchanged. | SeeSayShootOutputTests, EngineTests | yes | passed (51187381286) | needs a colour-blind person to try the check |
| File Opener (`fileviewer`) | weak | A whole zip was read into memory to list it; old videos had no pause or scrub. | Read where it lies; player rewritten with pause, scrub and time. | LegacyVideoDecoderTests, LegacyVideoTests | yes | LegacyVideoDecoderTests: passed 6 (51074541872); LegacyVideoTests: passed 3 (51074541872) | to check: sound of a real .vob |
| Price Check (`pricecheck`) | works | Working code read. | nothing needed so far | PriceMathSplitTests | - | passed in the full run (51074541872) | no |
| Vault (`vault`) | weak | An index that was there but couldn't be read looked like an empty vault, and the next save would have made it one. | Stays locked and says so; entries read one by one. | SafeListTests (reader only) | yes | SafeListTests: passed 3 (51074541872) | no |
| Invoices & Quotes (`invoice`) | failing | Same locked-phone loss as Medicine Reminders. 1,200 was read as 1.20 and prices lost digits. A failed PDF said nothing. | Read right everywhere; says so. | LockedPhoneTests, AmountTests, InvoiceTests | yes | LockedPhoneTests: passed 3 (51074541872); AmountTests: passed 2 (51074541872); InvoiceTests: passed 8 (51074541872) | no |
| Business Miles (`mileage`) | weak | Read. Everything typed by hand, miles too. | Works out the road miles between two places; offers the drives the phone noticed. | PriceReadTests, BusinessBooksTests | yes | PriceReadTests: passed 6 (51074541872); BusinessBooksTests: passed 5 (51074541872) | to check: a real route |
| Price List (`pricelist`) | weak | Read. Everything typed by hand. | Reads a photo of a list, menu or price board, to check before adding. | PriceReadTests | yes | PriceReadTests: passed 6 (51074541872) | to check: a real menu photo |
| Notes from Speech (`speechnotes`) | works | A page that leads to Meeting Notes and Voice → Notes. | see those two | VoiceMemoTests | - | VoiceMemoTests: passed 3 (51074541872) | no |
| Audio Editor (`audiostudio`) | works | A page that leads to the audio tools. | see those | no output test of its own found | - | no | no |

All 85 have been read, a few only in part (Pro Camera, Sticker Maker, GPS Dashboard, Scan and the ones that say so). What needs a camera, a microphone, GPS or Apple Intelligence can't be judged from code.

## Strength pass: against the best alternative

What made each tool weaker than the best thing people use instead, what was done about it, and what is still weaker. **Proven** names the
run where its real output was tested on the build Mac: 51216959934, 51219189041 and, green from start to end, 51222730191. "Compiled" means
it builds but nothing tests its output.

| Tool | Weaker because | Now | Output test | Proven | Still weaker |
|---|---|---|---|---|---|
| Audio Cleanup | One fixed filter; hiss under the voice stayed | Learns the noise and takes it out under the voice; steady music is left alone | StrengthAudioTests | passed | Street noise that changes all the time |
| Join & Speed | Files joined at different loudness, held whole in memory | Same loudness, optional 2 s blend, written as it goes, Stop | StrengthAudioTests | passed | No waveform to set each join |
| Trim & Fade | Could only keep a part | Can also cut a part out of the middle | StrengthAudioTests | passed | One cut at a time |
| Audio Convert | No lossless small format | FLAC | StrengthAudioTests | passed | No MP3: iPhone has no MP3 writer |
| Compress Audio | Smallest level still big for hours of talk | A level for hours of talk | StrengthAudioTests | passed | - |
| Ringtone | Made a file that needed a computer | A file iPhone can set as the ringtone itself, 29.8 s at most, with the steps | EngineTests, ToolOutputQualityTests | passed | Setting it needs a phone to check |
| Soundboard, Long Screenshot, Sign, Scan | No Stop | Stop, and the work ends | StopJobTests | passed | - |
| Fill a Form | Only PDFs with real form fields | Finds the blanks on flat and scanned forms and fills them, also from My details | StrengthFormTests | passed | Tick boxes and tables on scanned forms |
| Privacy Scrubber, and every ready-made or own tool that hides things | Said "hidden" when nothing was found | Says nothing was found, and to look before sharing: tool page, ready-made tools, own tools, batches, step log, Share sheet | StrengthFormTests | passed | Names written as words aren't found |
| Data Grabber | "1,200" and "Smith, John" split over two cells when pasted; a comma broke a contact card | Pasted cells stay whole; contact cards escaped | StrengthListsTests | passed | Photos only, not PDFs; the table preview scrolls sideways |
| Business Cards | Same contact card fault | Same fix | StrengthListsTests | passed | - |
| QR & Wi-Fi | Contact codes filed under the wrong name; many codes only one by one | Right name; a page of twelve codes with their words, to print | StrengthListsTests | passed | No logo in the middle of a code |
| Home Inventory | Long names cut in the PDF, no spreadsheet, delete was final, big photos slowed the list | All four | StrengthListsTests | passed | One photo an item |
| Price Watch, My reminders | Delete was final | Recently deleted, 30 days | StrengthListsTests | passed | Pages that hide the price from other apps |
| Warranty & Receipts | Said a delete couldn't be undone, which was false | Says it stays 30 days | none (wording) | compiled | - |
| Price Check | Label reader took "eggplant" for egg, "buckwheat" for wheat and coconut milk for dairy, and never looked for sesame, fish, mustard, celery, lupin or sulphites. The cart was emptied by leaving the page | 14 allergens as whole words in nine languages, "may contain" told apart; no health advice. The cart is kept, with how many and tax | StrengthFilesTests | passed | No product database |
| Format Fixer | Photos only from Photos, all in memory, own names lost; a moving GIF became a still; a long video as a GIF played too fast | From Files too, one at a time, own names, GIF to video, one PDF for all, GIF size, opened from Home and the file page | StrengthFilesTests | passed | No RAW settings |
| Video, and GIFs in ready-made tools | GIFs over 72 frames played too fast | Real speed | StrengthFilesTests | passed | - |
| Long Screenshot | 12 shots; put the shots back in its own order after you changed it; joined shots that don't meet without a word; PDF pages cut through a line of text | 30 shots; your order kept; says which two don't meet; pages cut at an empty line | StrengthFilesTests | passed | Joins can't be moved by hand |
| Name My Audio | One file at a time; WhatsApp voice notes failed | A whole folder in one list, names changed there, saved together | StrengthFilesTests | passed | Songs need the internet (Shazam) |
| Vault | One tap in a menu destroyed a file for good; a note couldn't be read in full or changed; no search | Its own Recently deleted, still encrypted, 30 days; notes and secrets open and change; search that never gives a secret away | StrengthFilesTests | passed | No password generator |
| Scan | Leaving the page lost every scanned page; photos of pages were never cut to the page though it said so; a deleted page was gone | "Go on with your last scan"; photos cut to the page, corners can be moved; Put the page back | StrengthPaperTests | passed | No curved-book flattening |
| Morning Summary | Only the next morning was booked: not opening Tenzy for a day ended it | Five mornings ahead, each with that day's facts | StrengthPaperTests | passed | Doesn't read the calendar (would need a new permission) |
| Fit Under a Limit | A PDF always became pictures; turned pages came out cut off; photos and videos only from Photos | Pictures inside are made smaller first and the text stays; turned pages right; from Files | StrengthPaperTests | passed | One file at a time |
| Split the Bill | A misread line couldn't be put right; nothing without a photo; one message per person | Change, add or remove lines and tax, type it in, one message for the group | StrengthPaperTests | passed | No payment links |
| Audio Lab | Five tunings | Thirteen, with drop D, open G and more | StrengthPaperTests | passed | No metronome |
| Collage | Photo strip scrolled sideways; every slider step drew all photos on the main thread; a removed photo was gone | Wraps; drawn in the background; Put it back | SmartCollageTests (older) | compiled | A photo can't be moved inside its frame |
| Invoices & Quotes | Quotes and paid invoices couldn't be opened again; no discount, no logo; leaving lost the form | A list to send again, turn into an invoice or copy; discount; logo; past customers; the form is kept | StrengthBusinessTests | passed | No part payments |
| Business Miles | US miles and US rate only; a drive couldn't be changed; last year's log couldn't be sent in January | Kilometres, own rate, change a drive, pick the year | StrengthBusinessTests | passed | - |
| Meme Maker | The finished file was made again on every redraw, on the main thread | Made once, in the background; starter words in the person's language | MemeWriterTests (older) | compiled | - |
| Measure and Instruments: ruler | Set with a card's long side, which is wider than the screen | The short side, which fits | StrengthBusinessTests | passed | - |
| Expense sheets | Wide sheets slid off the side | One block an entry, with the column's name | none | compiled | - |

## Ways in

Ways that work the same for every tool, so they are not repeated in each row:

- **Opens from its tile, search or a link**: ToolSmokeTests opens every tool in the list and scrolls it. It proves the page opens, not that the job works.
- **Siri, Shortcuts, Control Center, widget link**: all open a tool by its id. EntryPointTests.testEveryToolIdOpensFromOutside sends every id through (passed in 51074541872). Speaking to Siri: gap.
- **Tapping a notification**: AlertOpensPageTests and ReminderRealTests cover the routing; FinishedAlertTests covers the finished-job alert for every tool id (passed in 51074541872). A real tap on a real alert: needs a phone.
- **Opening a finished item again from My stuff**: KeptResultsTests keeps and reopens a photo, PDF, sound, video, sheet and text (passed in 51074541872).
- **Denied permission**: every tool's refusal message was read; all now carry the way to Settings (PermissionTextTests, passed in 51074541872). Actually refusing one: needs a phone.
- **A very large file**: a 168-megapixel photo, a 300-page PDF and a million characters through 12 ready-made tools (BigFileTests, passed in 51074541872). Very long videos: gap.
- **Several runs in a row**: FlowMatrixTests (11 flows, 6 times) and EntryPointTests (every page opened three times), passed in 51074541872. Leftover camera or microphone use: gap, needs a phone.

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
empty one. See its CI state above. Flows that need speech, translation, Apple Intelligence, a real face or subject lifting may come out UNPROVEN on the build Mac and then need a phone.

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

## Own tools (Build your own, Describe it)

| Part | What it does now | Test | CI |
|---|---|---|---|
| Describe it | Rules alone, scored on Linux: 100 of 100 first requests, 235 of 235 working, 114 of 118 held out (96%). Both sets were written by the same author as the rules, the held-out misses were never looked at, and the score checks the steps and the ending, not every setting. | PlannerCorpusTests | PlannerCorpusTests: passed 3 (51074541872) |
| Only if, unless, on every page, line by line | Per step, in the editor and when described. Older saved tools open unchanged. | StepRuleTests | StepRuleTests: passed 9 (51074541872) |
| Second try, and Continue from here | A step that fails is tried once more on a plain copy; a stopped run goes on from its last finished step. The same in the app, the Share sheet and Siri. | ContinueRunTests | ContinueRunTests: passed 4 (51074541872) |
| Checked before it runs | Room, an empty, damaged or locked file, a low battery; the usual time once it has been measured on this phone. | RunCheckTests | RunCheckTests: passed 6 (51074541872) |
| Try it on your own | Every step on your photo, video, file or words in the editor; nothing is kept. | none: the page needs a phone or a UI test | no |
| This isn't right | Under every result: another way for own tools, or an email to the maker without the file. | RunCheckTests | RunCheckTests: passed 6 (51074541872) |
| Shared by link | Steps only; checked and shown before it's added. The word an "only if" looks for does travel, and the sender is told. | ToolLinkSafetyTests | ToolLinkSafetyTests: passed 4 (51074541872) |
| Names | A tool's name matches the choices in it. | StepRuleTests | StepRuleTests: passed 9 (51074541872) |
| Saved lists | One entry that can't be read never empties the list. | SafeListTests | SafeListTests: passed 3 (51074541872) |
| Learns your usual choices | A new step starts at what you picked at least twice lately. Choices from lists only, never words, names or passwords; one tap forgets them. | UsualChoicesTests | UsualChoicesTests: passed 5 (51074541872) |
| Ask your stuff (My stuff tab) | A question answered only with the person's own items: receipts, belongings, tasks, invoices, miles, prices, medicines, results, sheets. Each shows where it lives; no match is said. Never the Vault or the diary. In nine languages, for the common question words. | AskStuffTests | AskStuffTests: passed 7 (51074541872) |

## Still to do, in order

1. A compile and a full check for what came after 7c713dd9.
2. The strength pass over all 85 tools, weakest first.
3. Stop buttons for Soundboard, Long Screenshot, Sign and Scan are written, not compiled yet.
4. The gaps in "Ways in": very long videos, own cameras and recorders.
5. On a real iPhone: everything marked "needs a phone" or "to check".

## Receipts, sharing and scanning (22-23 Dec, from Manan's iPhone)

Proven on the build machine, runs 51230575243, 51233370532 and 51235465205 (last one: everything below together, all green).

| What went wrong | Why | Now | Proof |
|---|---|---|---|
| Send didn't respond; nothing in the Share sheet could be tapped | A second tap either stacked another Share sheet on the first, or landed beside it and closed it; no sign the first tap had worked | One Share button in the whole app (122 places). One tap is one sheet, it dims when pressed, 44 pt, files made off the main thread as Tenzy's own copy. CI refuses any new ShareLink | SendSheetTests (four ways into My sheets, double tap, Save to Files or Copy answers, opens again), ShareButtonTests |
| CSV only | The page promised Excel | Send gives a real .xlsx; CSV is beside it | ShareButtonTests: the file another app receives is opened and read |
| 33 s on "photo 1 of 25" | iCloud photos were waited for up to 40 s each, in front of the others | Photos on the phone first, iCloud last (6 s each, 20 s in all), then "Try them"; Stop; second run instant | ReceiptSweepTests: 25 local photos 2.7 s; iCloud never answering: finds in 2.5 s, over in 15.6 s, never more than 2.9 s without a change |
| "Today", "last 24 hours" | Receipts wait until dealt with | "New receipts into my expense sheet", "Receipts waiting", when taken and when saved; added or skipped never comes back | ReceiptSweepTests, SmartRunsTests, the review page read on screen |
| One receipt three times | Same shop name was needed to call it a copy | Picture, total, date and tax count too; form words are not a shop; tax over 40% is held for a check; no blank dates; Remove and put back | ReceiptSweepTests, SendSheetTests |

## Nothing waits for ever, nothing unread is deleted (23 Dec)

One set of limits, `Shared/Deadline.swift`: a call that doesn't answer is left behind, never waited for. Work that may rightly be long (a video
from iCloud, an export, a transcript) ends only when nothing has moved for a while. `.github/tools/no-endless-wait.py` fails the build on a new wait
outside it. `StallTests` makes each dependency hang.

**Offered for deleting: only what was really looked at**

| Place | Before | Now |
|---|---|---|
| Tidy up photos | A screenshot that couldn't be opened counted as clutter | "Not checked yet", unticked, with Try them. Lists made by older versions are dropped |
| Cleaner, screenshots older than a month | On, never looked at | Looked at with the same rule as Tidy up; people, receipts, tickets stay; the rest counted as not checked |
| Cleaner, videos sent to you | On | Off until you switch it on |
| Cleaner, No people / People / Keep my newest / Select all | An unopened screenshot was "no people" and ticked | Not in either list, never ticked, counted |
| Burst frames (both) | Listed by iPhone's marks alone | Only frames that open on the phone |
| Duplicates | Already right: both copies are read and compared | A damaged photo is skipped after 4 s |
| Quick Sort | A photo could be swiped away before it had appeared | Delete works only once you can see it; "still in iCloud" with Try again |
| Free up space, Shrink, Heavy videos | Already right: original and copy are both read and compared first | |

**Every wait, and what it does now**

| Waits for | Where | Limit | After it |
|---|---|---|---|
| Photos on the phone | all autoruns, finder, cleaner | 4 s a photo | next photo |
| iCloud photos | receipts, cards, papers, collage, week film, finder, tidy | 6 s each, 20 s in all, last | named, with Try them; cards and papers are looked at again next run |
| iCloud originals and videos | picker, Shrink, Free up space, heavy videos, ready to post, week film, Long Screenshot, Search My Photos | 20 s without progress | said so; the picker keeps what's ticked and shows progress and Stop |
| Files from other apps, videos from Photos | file page, Share sheet, video tools | 30 s / 2 min without progress | said so |
| Vision | all 50 places | 8 s (20 s a full page) | the quick reading, or "couldn't be read" with Try again; not asked again for half a minute after two silences |
| Speech | Meeting Notes, Speech to Notes, captions, Voice memos autorun | model 45 s; then 45 s to 3 min without a word | the older recogniser, stretch by stretch; no stretch is skipped |
| Apple Intelligence | every tool that asks it | 25 to 90 s, 8 s for a receipt | the built-in way |
| Maps and addresses | Business Miles, contacts, nearby, drives, location | 6 to 10 s | typed miles, or no address |
| Web | price watch, read a page, song names | 12 to 28 s | said so |
| Exports | every video and sound tool | 60 s standing still (120 s joining sound) | the tool says it couldn't; half files are removed |

