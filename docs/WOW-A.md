# Wow pass, group A (branch `tenzy-wow-a`)

26 tools, most used first. "Best alternative" is a judgement from knowing those apps, not a lab test. **State**: planned, written, compiled,
passed (the finished file was judged on a Mac, run named), or phone (only a real iPhone can say). "Compiled" is not "works".

## The list

| Tool | What people use instead | Where ours is thinner | What we add | Proven by | A phone must still check | State |
|---|---|---|---|---|---|---|
| Photo Studio (`studio`) | Apple Photos, Photoroom | One photo at a time; the fix is all or nothing; a fixed photo loses its date, so it lands at today in Photos; no crop, turn or straighten | Same job on up to 30 photos; "How much" from light to strong; crop, turn, straighten; date and place kept | files read back: sizes, dates, brightness | cut-outs of real people, swipe | written |
| Sticker Maker (`sticker`) | iPhone's own stickers | Only drawn moves; the same words on the whole pack | A sticker from a video: the subject itself moves; own words on each sticker | frames and see-through edge of the APNG and GIF | a real video of a pet; pasting in Messages and WhatsApp | written |
| Cleaner (`cleaner`) | CleanMyPhone, iPhone's Duplicates | Only exact copies; no look-alikes, blurry photos or screen recordings | Similar shots and blurry photos on their own page, best only marked, nothing ticked; screen recordings | made libraries with known answers | a real library: speed, choices | written |
| Shrink Photos (`shrinkphotos`) | Photo compressors | A Live Photo would lose its motion; HDR and depth lost; the copy leaves its albums | All kept, or the photo is left alone and it says why | HDR and depth read back; albums in the test library | real Live and portrait photos | written |
| Shrink Videos (`shrinkvideos`) | HandBrake, video compressors | One strength; slow motion and albums not looked after | Three strengths with the size shown first; albums kept; slow motion left alone | size, picture match, frame rate read back | heat, time | written |
| Free up space (`reclaim`) | iPhone Storage page | Same faults; can't look at only videos or only photos | Same fixes; All, Videos or Photos | shared tests | a full phone | written |
| Video Studio (`celebrate`) | CapCut | No trim; no way to compare; a mix you like can't be used again | Trim here; hold to see the original; keep your own looks. No new effects | length and frames of the finished video | feel | written |
| Social Video (`post`) | CapCut, Edits | Tenzy alone picks the part; always blurred sides; "part 1 of 3" isn't on the video | Pick the part; fill the frame and follow the face; part numbers | shape, length and frames | posting in each app | written |
| Identify (`identify`) | Google Lens, Visual Look Up | The tool page has fewer next steps than the ready-made tool; one thing per photo; English names | Tap anything in the photo; same next steps everywhere; names in the person's language | real photos with known answers | Look Up, camera | written |
| Animate (`animate`) | CapCut, Photos memories | No order, no words, speed is only three steps | Move photos, words on each, seconds a photo | order, words and length in the video | feel | written |
| Search My Photos (`memory`) | Photos search | 8 results; no dates; nothing can be done with several | Dates ("last summer"), all results, pick several to share or put in an album | made index with known answers | a real library | written |
| See & Read (`seeread`) | Magnifier, Speechify | Long text can't be picked up later; one page a time | Goes on where you stopped; several pages as one; the word being read is marked | text and position read back | the voice | written |
| Flashlight+ (`light`) | Control Center, Emergency SOS | The emergency page has no "where am I" | Your place on the page, to read out or send | words and timing | the light | written |
| Sleep Sounds (`rest`) | ShutEye, Calm | Clips have no names; a mix can't be kept; only last night | Says what each clip is (snoring, talking, a dog...); own mixes; nights side by side | real recordings through Apple's sound reader | a real night | written |
| GPS Dashboard (`gpsdash`) | Speedometer apps, Strava | A trip is gone when it's reset | Trips kept, with the road on a map, climb, and a GPX or sheet to send | made drives with known distance; the file read back | a drive | written |
| File Opener (`fileviewer`) | Files, Documents | No list of what you opened; no search in a long text | Last files, one tap to open again | the files read back | none | written |
| Color Vision (`colorvision`) | Color Blind Pal | One colour at a time | Every main colour of a photo with its share; tap anywhere on a photo | made pictures with known colours | a colour-blind person | written |
| Face Emoji (`faceemoji`) | Signal, Instagram | Photos cut to 3000 px; 14 emoji; can't be moved; one photo at a time | Full size; any emoji; move, resize; tilts with the head; several photos | pixels of the finished photo | faces, dragging | written |
| Funny Moments (`funny`) | TikTok effects | One joke a video | Several jokes in one video | sound and frames at each moment | is it funny | written |
| Beat Reel (`beatreel`) | CapCut templates | Only our music; clips can't be put in order; tall only | Your own song, cut on its beat; order; tall, square, wide | cuts against the beat | a real song | written |
| Movie Trailer (`trailer`) | iMovie trailers | Tall only, one length | Wide as in the cinema; two lengths; order | shape, length, title frames | the voice | written |
| Comic Strip (`comicstrip`) | Comic apps | 4 panels; bubbles can't be moved | 6 panels; bubbles keep off faces, point at the mouth and can be dragged | the finished picture | Apple's drawing | written |
| Put Me In (`scenes`) | Image Playground | Only our scenes | Your own scene in words, checked first | wording sent to Apple's window | Apple's drawing | written |
| Pro Camera (`procam`) | Halide, Camera | Main lens only; 12 megapixels; no timer, flash, front camera or 4K; volume button does nothing; long exposure at half size | Every lens, 2x, front, pinch, flash, timer, 24 and 48 megapixels, 4K, volume button, 1 s shutter, long exposure at the size the camera sends | the choices (Linux and Mac); the long exposure's picture | nearly everything | written |
| Audio Editor (`audiostudio`) | GarageBand | Choose the job, then the file, each time | Give the file once, then pick jobs one after another | the file handed on | none | written |
| Find My Phone (`findphone`) | Find My | - | Kept, checked, not promoted | older tests | the ring | kept as it is |

Not done here on purpose: a trip that goes on recording with the phone locked (it would show the blue location sign and need new words in the
privacy page and reviewer notes); anything that sends a photo off the phone.

## Proof so far (25 Dec, 02:15 UTC)

Everything compiles, app and tests, with the release merged up to 92557e55e. Only two small test groups have run on a Mac:
- WowDailyTests: 11 of 12 passed. The 12th found a real bug (GPS climb counted the height wobble, 106 m on a 60 m hill), fixed in 0da602687 and not yet re-run on a Mac.
- WowShowTests: 5 passed (among them a finished square Beat Reel cut on the person's own song, beat read back at 0.5 s); then it stuck in Apple's language reader under Put Me In's own-scene check. Fixed in a4262e426 with a 3-second limit; not yet re-run.
- Every other group has not run. No tool is fully proven with its finished file yet, and no page has been looked at.

## Bulk space saving beyond Photos (built 25 Dec; in the release branch as 940e67efd)

Asked for 25 Dec. Built on iPhone: Free up space has "Files too: PDFs, recordings, videos in folders" (FileSpaceView, FileSpace, FileRules).
Proven on a Mac with real files (WowFilesTests, run 51753295841): a 60 s recording 5.3 MB -> 211 KB, same length; a 6-page scanned PDF 890 KB -> 94 KB, every page there;
the scan finds big PDFs, recordings and old files and skips small ones. Pure rules: 16 of 16 on Linux. Still to prove on a Mac: the video-with-sound copy and the original going
to Recently Deleted (the test's own film was the undecodable clip.mov; now replaced by a film made in the test). Differences from the plan below: old files are shown and can be
ticked to go to Recently Deleted; the copy is saved next to the original as "<name> (smaller)". Android: build from the details below once the iPhone video case is green.

**Where it looks.** Free up space gets a fourth choice, "Files", beside All, Videos and Photos. It looks in Tenzy's own files (results, kept work, recordings) and in folders the person picks in Files ("Add a folder", remembered with the system's bookmark, so it is asked once). An app can't look through the whole phone, so it says so in one line: "Tenzy can only look in folders you add."

**What it finds,** biggest first, each with the space it would free:
- Videos in those folders: the same three strengths as Shrink Videos (Same picture, Smaller, Smallest), the same HEVC copy, the same frame-by-frame check.
- PDFs over 2 MB: SizeTarget.pdf, pages kept as text where they are text; shown only when the copy is at least 20% and 300 KB smaller.
- Voice recordings and audio over 5 MB: AAC at the bitrate the audio needs (speech 64 kbit/s mono, music 160 kbit/s stereo), same length checked.
- Old downloads: files not opened for 90 days or more. These are only shown, never shrunk or removed by themselves; the person ticks what goes.

**How it works, the same rules as Photos.**
- Nothing is ticked that wasn't looked at.
- Every copy is made and checked first: same length, same page count, picture match for videos. A copy that fails the check isn't offered, and it says why.
- Each item is previewed before anything changes: play both, open both PDFs side by side, hear both.
- Live progress with the time left, Stop, carries on in the background, notifies when done (only once the person has left the app).
- The copy is saved next to the original under the same name. The original goes to Files' own Recently Deleted (FileManager.trashItem); where a folder has no Recently Deleted, it goes to Tenzy's Recently deleted (AppBin), 30 days. The note about this has a "don't show this for a month" box.
- Swipe to select many. All nine languages.

**How it will be proven.** Real files with known answers: a 40 MB video with sound, a 12 MB scanned PDF, a 30-minute voice memo, an old download. The finished copies are read back for length, pages, picture match and size; the originals are checked to be in Recently Deleted. The pure parts (what counts as big, old, worth it) also run on Linux.

**For Android:** the same four kinds and limits. Folders come from the system folder picker (persisted URI permission), originals go to the system trash where the folder supports it, else to Tenzy's bin.

## What was added, exactly (for Android)

The words are English keys; the other eight languages are in `ios/HandyTools/translations.json`.

**Photo Studio.** Job "Crop, turn or straighten" (Level by itself, any shape, full quality): shapes As it is, square, portrait 4:5, story 9:16, photo 3:2 or 4:3, wide 16:9; quarter
turns, mirror, "Straighten" slider; a photo that leans a little is levelled by itself; drag moves, pinch comes closer; no choice ever leaves an empty corner. "How much smaller / How much" goes from the
original to the full fix. "Do the same to more photos": up to 30, one at a time, a file that fails is named and the rest go on. Every result keeps the original's date, place and camera.

**Sticker Maker.** "From a video": 2 seconds, 12 frames, 0.09 s each, played forwards and back, subject cut out of every frame in one shared box; a slider picks the moment. A frame where nothing was found
borrows the one before; when most have none: "Couldn't find a person, pet or thing to cut out...". "Own words on each sticker".

**Cleaner.** Door "Similar shots and blurry photos" (See them large, side by side. You choose.) to its own page with two lists. Similar: at most 60 s between one photo and the next, same shape, likeness 0.88 or
more to the FIRST of the set (48 x 48 grey, best of small moves and zooms). Blurry: sharpness under 0.35, sharpest of 8 x 8 tiles of a 512 px copy; a photo with nothing to judge by is never called blurry.
Left out of both: pages, cards, tickets, codes, anything mostly text. Exact copies stay under Duplicates. Nothing is ticked; the best is only marked, with why (your favourite, the best faces, the sharpest).
iCloud-only photos are counted as not looked at. Videos has a third list, "Screen recordings" (iPhone's own names: RPReplay, ScreenRecording).

**Shrink Photos, Shrink Videos, Free up space.** Photos: HEIC at 0.85 with date, place, camera, HDR map, depth and mattes carried over and read back; anything missing means no copy. Videos: "Same picture"
(62% of the data if it was HEVC, 50% if H.264; worst frame at least 34 dB), "Smaller" (45/35%; 30 dB), "Smallest" (28/20%; 30 dB; longest side 1920). Always HEVC, HDR stays HDR (10-bit), sound copied as it is.
Never touched: Live Photos, slow motion, cinematic, 3D, bursts, edited ones, a second sound or picture track; how many were left is said. The copy goes into the original's albums under its name, with date,
place and favourite. Free up space can show All, Videos or Photos. Before and after can both be played.

**Video Studio.** Trim at the top; "Hold to compare"; "Your looks": 12 at most, choices only, never someone's photo or song.

**Social Video.** "Whole picture" (soft sides) or "Fill the frame" (cut to 9:16 that follows the face, still for a still face); "Write 1/3, 2/3... on the parts"; "Pick the part myself".

**Identify.** "Point at one thing instead": tap, and the smallest thing found there (1% to 80% of the photo, 8% room) or a 42% square is named by itself. Next steps by kind: plant care and pets, breed, recipe,
where to buy and barcode, Maps and facts, value, about the work. Names in the person's language only when the phone has it installed.

**Animate.** Tap a photo to move, take out (Put it back) or put words on it (up to three lines, low, coming and going with the photo); "Seconds a photo" slider instead of three speeds; Stop.

**Search My Photos.** Times in nine languages (today, yesterday, this/last week, month, year, seasons by hemisphere, month names, years); all results, "Show more (%d)"; pick several to share or put "Into an album".

**See & Read.** "Add a page"; the sentence shown large with the word being read marked; "Go on where you stopped" for a text over a minute long that was begun and not finished (kept on the phone).

**Flashlight+.** Emergency page: "Show my location" (asked only after the tap); place, coordinates, and a message "I need help. I'm here:" with the numbers and a map link.

**Sleep Sounds.** Each clip gets a name from the phone's own sound reader: Snoring, Talking, Coughing, Laughing, Crying, Dog, Cat, Traffic, Weather, Door or knock, Water, Music; nothing when unsure. "Names are a
best guess from the sound, not a sleep test." Filter by name; "Night by night" for 7 nights (6 pm to 2 pm); "Keep this mix", 9 at most.

**GPS Dashboard.** Finish keeps the trip (over 200 m; 200 trips; 4000 points): road on a map, distance, time, moving, average, max, climb; shared as GPX; a deleted trip waits in Recently Deleted.

**File Opener.** "Opened lately": 8 files, 60 MB each, 200 MB in all; a file that had a password is never kept.

**Color Vision.** "Colours in this photo": every colour of at least 2%, up to 8, with its share; tap or drag on the photo names the colour there; saves at full size.

**Face Emoji.** Full size (was cut to 3000 px); "Any other emoji"; drag, pinch, leans with the head; up to 20 photos in line.

**Funny Moments.** "Add another joke": up to 5, 1.5 s apart, each with its own kind, moment and words, placed at the next loudest free moment; saved once, so no loss from saving twice. With "Just the moment": from
5 s before the first to 3 s after the last. Ba-dum-tss is always the end.

**Beat Reel.** "Use my own song": its beat is found, a cut every 2 beats (4 when 2 are shorter than 0.75 s), it starts in the song's loudest part on a beat, "Starts at" moves it beat by beat; no steady beat: a cut
every second, and it says so. Clips can be moved ("They play in this order. Tap one to move it."). Tall 1080 x 1920, Square 1080, Wide 1920 x 1080.

**Movie Trailer.** 31 s or 16 s (one line, slow shot, shots, montage, title, "Coming soon"); Tall or Wide, chosen by most of the clips; long titles shrink until they fit; clips can be moved.

**Comic Strip.** 1 to 6 photos (5 and 6: two to a row, the first of five wide). A bubble goes top left unless the face is there, and its tail points at the mouth, stopping short of it. "Drag a bubble to move it.",
"Put them back".

**Put Me In.** "Your own scene", 120 letters; needs 3 letters; a person's full name is refused with "Real people can't be drawn by name. Say what they look like or do instead."

**Pro Camera.** One row under the picture: each lens the phone has (.5x, 1x, 2x, 3x or 5x), front camera (seen as a mirror, saved the right way round), flash off, when dark, on; timer 3 or 10 s (press again to stop);
"48 MP" where the lens has it, otherwise the 24 megapixel size; 4K for up to 30 pictures a second. Pinch to 10x. Volume and camera button take the shot. Shutter to 1 s. Long exposure up to 2560 px.

**Audio Editor.** "Choose it once, use it in every job below." The recording goes along to each job.
