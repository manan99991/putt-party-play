# Tenzy store rulebook

Read and apply this before any store submission, listing change, new tool, or third-party page.
It is the gate AGENTS.md points at. Keep it in sync with the actual pipeline and privacy policy.

## 1. Ad safety (protects the AdMob account)

- **Never serve live ad units outside a real production build.** Viewing or tapping your own live
  ads is the #1 cause of AdMob account bans (invalid traffic).
  - iOS: live units serve only in an App Store build (receipt check in `ios/HandyTools/Ads/Ads.swift`).
    TestFlight and dev use Google's reserved test units.
  - Android: live units serve only when built with `-PliveAds=true` (`BuildConfig.LIVE_ADS` in
    `android/app/src/main/java/com/handytools/app/ads/Ads.kt`). Debug and the internal-testing
    release use Google's test units.
- Banner sits in a labelled bottom chrome strip ("Ads keep Tenzy free / Remove ads"), fenced with a
  hairline and reserved height — no layout shift, no accidental taps.
- Interstitials: at most once every 3 minutes, only after a tool action completes. Never on launch.
- A rejection during AdMob/App review is **not** a ban. Fix and resubmit on the same account — never
  create a second account to get around a block (that is what turns a fixable rejection permanent).

## 2. Privacy & data declarations (must match `docs/privacy.html`)

- No analytics, no crash SDK, no account. Files stay on device.
- AdMob was removed (Nov 17 2026): no ads, no advertising identifier, no ATT prompt. Nothing is collected. Pro (25 Nov, Manan's pricing): two auto-renewing plans in
  the "Tenzy Pro" group, **monthly $2.99 and yearly $29.99, each with a 7-day free trial** (`fastlane subscriptions`
  sets both; people already on yearly at $19.99 keep their price). Both plans must be Add-for-Review'd with the version,
  each with its App Review screenshot (the current two-plan paywall). Ads for free users come later, once an ad
  network approves the account; until then no ads, no advertising identifier, no ATT prompt.
- The Contacts tool reads and writes contacts on-device only: find duplicates, merge, export a .vcf backup, and copy or move them between the user's own accounts (Gmail/iCloud/phone). Android already declares READ/WRITE_CONTACTS; iOS uses the same Contacts permission. A move always saves a backup first.
  Nothing from Contacts is uploaded or collected; declare accordingly and keep the usage string,
  reviewer notes and privacy policy aligned.
- Apple App Privacy: "Data Not Collected" (no ads, no analytics). Re-check the answers in App Store Connect
  match this before the next submit — they were set when AdMob was still in.
- Play Data safety: no data collected or shared; declare accordingly.
- Network calls the policy must name: See & Read / "Read the page at a link" (the page you give), Price Watch
  (the pages you add, via background refresh only), Daily Brief weather (Apple WeatherKit) and travel times
  (Apple Maps), all only with the person's own setup.
- Keep App Privacy / Data safety answers identical in substance to the privacy policy.

## 2a. The no-ads store build (21 Dec 2026)

- Manan: "we are keeping ads out of this build". The AdMob SDK, consent form, `GADApplicationIdentifier`, tracking string and
  SKAdNetwork list are out of `ios/project.yml`; the finished version is commit `9aa951af`. `ios.yml` fails a build that has
  any of them, or an app or extension without its `PrivacyInfo.xcprivacy`.
- `PrivacyInfo.xcprivacy`: app, ShareExtension and StickyWidget each have one. Reasons used: UserDefaults CA92.1 (own) and
  1C8F.1 (app group); file timestamps C617.1 (own files), 3B52.1 (folders the person picks), DDA9.1 (shown to them); disk
  space 85F4.1 (shown to them). New use of one of those APIs, or one in an extension, means updating the file with it.
- The online cartoon generator (Pollinations, an outside AI) is off: `CartoonMaker.onlineArtOn`. Turning it on needs a
  consent screen naming it (5.1.2), the policy, listing, App Privacy answers and reviewer notes in the same submission.
- Find My Phone is **whistle only**. Never say clap in the app, listing, notes or a permission string.
- Age rating: no advertising, wellness topics yes, medical information infrequent (13+), set by the `Ship-Stage` step.
- The privacy page lives in the `tenzy` website repo; `docs/privacy.html` is its master. It must say Always location is asked
  for automatic parking before the build that asks for it goes to review.

## 3. Honesty of the listing (both stores reject misrepresentation)

- Screenshots and descriptions must match the **shipped build**, not an older or aspirational one.
  Re-capture after any catalog change.
- Do not advertise tools that don't work on the target platform:
  - Android page-3 AI tiles fall back to a "needs Gemini Nano" card on most devices, and `signfill`
    is a Coming-Soon placeholder. These are **excluded** from the Play listing copy and screenshots
    until they genuinely work.
- Positioning (Nov 19 2026, Manan): Tenzy is a **personal assistant** — "Set it once. It's handled." No tool counts
  anywhere (not "30", not "60+", not "90 ready-made"). Never "#1/best/leading/only" (Apple 2.3.7, Play metadata policy),
  no "free"/price/"no ads" in subtitle or screenshots (description only), no competitor names. Medicine copy is
  reminders and logging, never outcomes; the description carries "doesn't give medical advice — check with your
  doctor or pharmacist" (Apple 1.4.1) and the Play listing adds "not a medical device" (Play health policy).
  The Android listing states only what the Android build ships.
- The listing must represent the **free/Pro split honestly**: thirteen tools are free (`Tool.freeIDs`: Flashlight,
  Find My Phone, QR & Wi-Fi, See & Read, Measure, Cleaner, Translate, Vault, and since 25 Nov Home's "Most loved" row — Scan, What is
  this?, Read a menu, Sign a PDF, Make a sticker — plus Find my car), plus 2 saved tools of your own with the free
  builder steps; Invoices & Quotes (Business tab) makes 3 a month free (`Tool.meteredIDs`); the rest are Tenzy Pro.
  Since 28 Nov Home's twelve also show four Pro tools (Contacts, Post a Video, Collage, File Opener), and every Pro tool
  carries a lock on its icon everywhere it appears (`ToolIconBadge`) for anyone not on Pro, so free vs Pro is visible
  before a tap. Do not imply the whole app is free. The paywall screen must show both prices, the 7-day trial terms,
  auto-renew disclosure, and working Terms (EULA) + Privacy links (Guideline 3.1.2).

## 4. Asset specs

- iOS is a **universal** app (iPhone + iPad: `TARGETED_DEVICE_FAMILY=1,2`), so App Store Connect
  requires BOTH screenshot sets — miss either and the version cannot be submitted:
  - iPhone 6.9" display, **1290×2796** (portrait).
  - iPad 13" display, **2064×2752** (portrait).
- Play phone screenshots: each side 320–3840 px and ratio **≤ 2:1** → use **1080×1920** (1080×2400 is
  rejected). 2–8 images.
- Play feature graphic: **1024×500**, no alpha. Play high-res icon: **512×512** PNG.
- Pipeline: `store-screenshots/frame_screenshots.py` frames CI device captures to these sizes.

## 5. Metadata limits

- App Store: name ≤30, subtitle ≤30, keywords ≤100 (comma-separated, no spaces), promotional text
  ≤170, description ≤4000.
- Play: title ≤30, short description ≤80, full description ≤4000.
- Metadata lives in `ios/fastlane/metadata` and `android/fastlane/metadata`; it is the source of truth
  and is pushed by the pipeline, not typed into the console.

## 6. Permissions

- Every requested permission needs a usage string and a one-line reviewer justification
  (`ios/fastlane/metadata/review_information/notes.txt`; Play app-content declarations).
- Adding a tool that needs a new permission = update the usage string, the reviewer notes, the privacy
  policy, and this rulebook in the same change.
- NFC (`android.permission.NFC`, normal/install-time) is declared for the Codes tool, which reads NFC
  tags **on-device only** to show their contents — nothing uploaded or collected, so Data safety /
  App Privacy answers are unchanged. `android.hardware.nfc` is `required="false"` so non-NFC phones
  still install. Normal permissions need no Play declaration and carry no review/rejection risk.

- Build your own, reminders: a tool can carry a reminder the person sets. iOS uses local notifications (asked for when
  the switch is turned on; no usage string exists for notifications, add a reviewer note). Android uses ordinary inexact
  alarms and `RECEIVE_BOOT_COMPLETED` (normal, install-time, no Play declaration) to put reminders back after a restart.
  Never use exact alarms or full-screen intents here: those are reserved for alarm-clock apps and got the Alarm tool removed.
- Build your own, "offer on a new photo or screenshot" (Android only): a system job woken by photo-library changes shows
  a notification; nothing runs until the person taps it. It relies on the already-declared `READ_MEDIA_IMAGES`. The Play
  photo and video permissions declaration must describe this use too before it ships. On-device only, nothing uploaded.
- Build your own inputs: the contact pickers (iOS `CNContactPickerViewController`, Android `ACTION_PICK` on a phone row)
  hand over only the contact the person taps and need no permission. Speech uses the existing microphone and speech strings on iOS
  and the phone's own voice typing on Android.
- Shortcuts actions (iOS) run tools on the device and return the result to the shortcut. No new data leaves the phone.
- Animate's "Add music" (iOS) asks for Media & Apple Music (`NSAppleMusicUsageDescription`) only when the person taps "Show
  songs from the Music app". It lists songs that are on the phone and not copy-protected (`hasProtectedAsset == false`,
  not cloud items) and reads them on-device to put under a video; streamed Apple Music songs are never offered or copied.
  Files picked with "Browse all files" are copied into Tenzy's own Music folder. Nothing is uploaded, so App Privacy is
  unchanged. Never ship songs or loops in the app that Tenzy doesn't own the rights to.
- The photo index (Search My Photos) builds on-device only, and only once photo access is already granted: quietly in
  the foreground (stops on Low Power Mode or a warm phone, pauses between photos), for the ~30 s iOS gives on leaving,
  and as a `BGProcessingTask` (`com.tenzy.toolkit.photoindex`, `requiresExternalPower = true`) to finish while charging.
  `UIBackgroundModes` includes `processing` for this alone; the reviewer note says so. Nothing is uploaded.
- Shortcuts action titles, descriptions and phrases must never contain "iPhone", "iPad", "Apple" or "Siri": App Store Connect rejects the upload (ITMS-90626) after the build has already passed. Say "your device".
- Build your own, steps that can be missing on a phone: `speechText` and `videoCaptions` need on-device speech recognition, `rewrite` needs an
  on-device writing model (never on Android today), `videoCaptions` is iPhone only. The app greys these out and says why. **Never list one
  of them in a store's copy or screenshots for a platform where it is unavailable** (section 3). Speech is recognised on the phone only
  (`requiresOnDeviceRecognition` on iOS, the on-device recogniser on Android); do not add a server fallback.
- Build your own, "Read the page at a link": fetches the one web page the person gave, over https, and keeps its words. Nothing about the
  person is sent besides the request itself, and nothing is collected, so Data safety / App Privacy answers are unchanged. Say this in the
  reviewer notes before a production release.
- Build your own, "Location" input: only when the button is tapped. iOS reuses `NSLocationWhenInUseUsageDescription`, whose wording now names
  this use; Android reuses the already-declared location permissions and asks at the tap. The location is put in the text box and goes
  nowhere unless the person sends the result. Add a reviewer note (iOS) before production.
- Build your own, "Record" (iOS) uses the existing microphone string; recordings stay in the app's temporary folder.
- Build your own, "Translate": iOS uses the system translator, which downloads languages from Apple with the person's consent. Android uses
  ML Kit's on-device translate packs (already used by the Translate tool) plus `com.google.mlkit:language-id` to detect the language on the
  phone. No text is sent to a server by Tenzy.
- A PDF password set in "Lock with a password" is stored with the tool on the device and stripped from shared tools. Do not log it.
- The iPhone share sheet declares `NSExtensionActivationSupportsFileWithMaxCount` and (14 Dec) `…MovieWithMaxCount`, so any file or
  video can be shared to Tenzy. Photos, PDFs and text still run tools right in the sheet; every file gets Open (Apple's own preview) and a
  lime "Open in Tenzy". A share extension has **no supported way to open its app** (Apple DTS: "no supported way … except Today and
  Widgets"), so never use the responder-chain `openURL` trick (a 2.5.1 / private-API rejection risk). Instead the files go into the app
  group (`SharedFileInbox`) and the sheet posts a local "Ready in Tenzy" alert (only if notifications are already allowed; no new
  permission); tapping it, or simply opening Tenzy, lands on the file page. Do not claim video or audio sharing in a listing until Manan
  approves that listing change.
- Every way a file comes in (Home tiles, Open in…, the share sheet, drop, paste, the "Open a File in Tenzy" Shortcuts action, a ZIP's
  contents) lands on the one file page (`FileLanding` → GuideView): Open first, then the tools for that kind. Never a line on Home saying a
  file couldn't be opened. Unknown kinds get Open, Open with another app and "Ask us to support this file type".
- Old video on Android (14 Dec): FFmpeg 7.1, LGPL 2.1 only, built in CI by `android/native/build-ffmpeg.sh` as separate shared
  libraries (decoders, demuxers, parsers, the deinterlacer; no encoders, muxers, network or GPL/non-free parts: the script
  fails the build if GPL creeps in). Never add `--enable-gpl`/`--enable-nonfree`, never link it statically, and keep the
  Privacy screen's Open-source credits (source link + licence text) in step with the version. arm64-v8a + armeabi-v7a
  ship (~4.2 MB / ~3.2 MB); x86_64 is debug-only for the emulator. Conversion is on the phone; nothing new collected.
- Android home-screen shortcuts for tools use the launcher's own pin prompt (`ShortcutManagerCompat.requestPinShortcut`): no permission, the
  person confirms each one. The iPhone My Tools widget reads only tool names from the app group.
- Build your own, the "Just for fun" steps (sticker, emoji over faces, meme text, emoji mosaic, boomerang GIF, speed change, photos as a GIF): all
  drawn on the device, no new permission, nothing sent anywhere, so Data safety / App Privacy answers are unchanged. "Emoji over faces" finds
  faces with the phone's own detector (Vision on iOS, ML Kit on Android, both already in the app). Starting a video tool from a Live Photo is
  iPhone only and uses the system photo picker (no photo-library permission): **never mention Live Photos in the Play listing.** Do not describe
  any of these as a "face animator", "deepfake" or "AI" feature: nothing animates or alters a face, and the stores review those claims harder.
- Build your own, "Recent results": the last 20 results are copied into the app's own folder so they survive closing the screen. They never
  leave the phone, are not backed up by Tenzy anywhere, and the person can remove one or clear them all. Results can hold personal things (a
  signed form, a face), so never read, upload or show them outside that screen. Data safety / App Privacy answers are unchanged.
- Build your own, tool links: `docs/t.html` is our own page on the website. The tool rides after "#" in the link, which a browser never sends
  to a server, and the page has no scripts, fonts or images from anywhere else and no analytics: keep it that way. A link never carries
  recipients, reminder times or a PDF password. Manan approved publishing it on 12 Nov 2026 and it is live at `manan99991.github.io/tenzy/t.html` (the `tenzy` website repo holds
  the published copy; keep the two files the same). Any later change to the page is a public change and needs his yes again. `ToolLink.live`
  (iOS) and `ToolLink.LIVE` (Android) switch link and QR sharing on or off. Android declares a `tenzy://import` link filter; an
  imported tool is only saved to My tools, never run by itself.
- Outside the app (24 Nov): Control Center / Lock Screen / Action-button controls (Save where I parked, Scan, What is this?,
  Translate) and the Shortcuts action "Save Where I Parked" (made for an automation when the car's Bluetooth disconnects)
  all **open Tenzy** and do the work in the foreground with the existing when-in-use location (the automation steps offer
  CarPlay or Bluetooth disconnecting). A pin only uses a fresh fix taken after saving began (ParkFix), never the phone's
  remembered old one. The parking meter shows as a Live Activity on the Lock Screen
  and in the Dynamic Island (`NSSupportsLiveActivities`, local only, no push), started when the person sets a meter and
  ended when it's cancelled or the car is cleared. Nothing is collected. Reviewer note before production: say the controls
  and the Shortcuts action open the app, and the Live Activity is the meter countdown.
- **24 Dec 2026, App Review refused 1.2.69 for two things, both out since 1.2.71 and guarded by `.github/tools/no-tracking.py` and `built-app.sh`:**
  CallKit (guideline 5, China) may not be in the app in any form: a busy microphone is told from the sound session refusing, an interruption or dead
  silence (`MicCheck`). `location` in `UIBackgroundModes` (2.5.4) needs a feature that follows the way live, on a screen recording. Every background mode,
  permission and entitlement needs a feature the reviewer finds in a minute on iPhone **and** iPad, with the steps in the review notes; where one can't
  work on an iPad, its page says so there instead of showing nothing.
- Automatic parking since 24 Dec: visits (Always, no background mode), the motion history and one single fix; "Parked near here" unless exact; iPhone only.
  The GPS way below is history, kept in `ios/Parked`, with the drives-into-mileage autorun that needed it.
- Automatic parking (25 Nov, Manan: "build around existing permissions"): GPS Dashboard > "Save my spot automatically", **off by
  default**. Uses only When In Use location and Motion & Fitness (both already declared; the two usage strings now name this
  use) plus `UIBackgroundModes: location` and a `CLBackgroundActivitySession` started when the person switches it on (iPhone
  shows the blue location indicator while the session is held). 30 Nov: the session is **let go while the phone rests at
  home** (still 20+ min within 150 m of a home place learned from a night-time still stretch, stored on the phone only) so the
  arrow is not shown all day; it returns when Tenzy is opened or relaunched, and the motion chip's history finds a drive made
  meanwhile. Known limit without Always: a drive that starts at home while Tenzy is closed is only seen when Tenzy is next opened. **4 Dec (Manan chose "C"): the background session is gone** — the blue pill was always on and read as battery-hungry. Turning it on asks While Using, then Always once (purpose string names this use). With Always: significant changes + visits wake Tenzy (no pill, `showsBackgroundLocationIndicator` off), GPS runs only while driving. If Always is declined: nothing runs in the background, no pill, no nagging — the drive is picked up from the motion history on next open, plus one tap Save and the Control Center button; Find my car offers "Allow Always in Settings". Reviewer note must explain Always for parking. Cell-level accuracy off the road, full GPS only
  while the motion chip or speed says driving; the spot is saved on the phone when the person walks away (or after three minutes
  still), with a local notification and a "Not my car" undo. Nothing is uploaded, so App Privacy stays "Data Not Collected".
  Reviewer note explains it (BACKGROUND LOCATION). The privacy policy's parking line is live. Android port: same switch, foreground-service-free design to
  be chosen at port time (Android background location is a Play declaration; ask before adding it).
  - **Android auto-park (14 Dec, parity port):** GPS Dashboard / Find my car > "Save my spot automatically", **off by default**.
    Foreground-service-free: location is requested in the background through a `PendingIntent` (`AutoParkReceiver`), no ongoing
    notification. A drive is read from **GPS speed alone** (`AutoParkRules.driving(speed >= carSpeed)`) — Android has no activity
    chip here, and activity recognition is a separate permission Manan has not yet approved, so it is **not used**. Turning the
    switch on shows a plain "why" screen (`ParkingWhyBackground`) first, then asks for `ACCESS_FINE_LOCATION`, then
    `ACCESS_BACKGROUND_LOCATION` (Android 10+ asks for background separately). **Never a dead end if background is declined:**
    nothing runs in the background, the manual "Save this spot" still works, the spot is picked up when Tenzy is next opened, and the
    page shows a Settings shortcut. The pin is written to the same `parked_spot` prefs the manual Find my car reads; the alert is the
    "Car parked" notification on the existing `gpsdash` channel, opening Find my car. Nothing is uploaded, so Data safety stays "no
    data collected".
    **PLAY BACKGROUND-LOCATION DECLARATION (Manan must approve this text in Play Console › App content › before any Play release
    that ships `ACCESS_BACKGROUND_LOCATION`; don't submit until then):**
    *"Tenzy uses location in the background only for the optional 'Save my spot automatically' feature in GPS Dashboard / Find my
    car, which the user turns on themselves. When on, Tenzy detects from GPS that a drive has ended and saves where the car was
    parked so the user can walk back to it, even if Tenzy is closed. Background location is not used for any other feature, and is
    never used when the feature is switched off. All location data stays on the device — it is never uploaded, sold or shared, and
    Tenzy has no servers. The feature works (saving when the app is next opened) without background access, so declining it is not a
    dead end."* A short screen-recording of turning the switch on and the explanation screen accompanies the declaration. Keep this
    text, the in-app "why" screen, the usage strings and the privacy policy in step.
- Smart autoruns (25–26 Nov, My stuff > Set an autorun): each is **off until the person switches it on**, runs once or twice a
  day (or once a week) as a `BGProcessingTask` (`com.tenzy.toolkit.smartruns`, already in `BGTaskSchedulerPermittedIdentifiers`;
  `processing` now serves the photo index and this), and only **prepares** results for review: nothing is added to a sheet,
  saved, sent, posted or deleted until the person taps, and deletions always go through iOS's own confirmation. Uses only
  permissions already declared: Photos (read/write, to read the day's receipts, pages, photos and videos and save results),
  Contacts (weekly .vcf copy into Files › Tenzy and the app's iCloud Drive folder; Bring back restores from it), Speech
  (voice memos from a folder the person picks; `requiresOnDeviceRecognition`, never a server), Reminders (to-dos, on tap),
  notifications (only when something is waiting; drives, invoices and contacts stay silent when nothing is). Everything is
  on the phone, so App Privacy stays "Data Not Collected". The reviewer note's Photos, Contacts, Speech and Background lines
  name the autoruns. Habit offers (a Home card) use only a local log of which days each tool id was opened (30 days).
  The privacy policy's Autoruns section is live.
  Android (26 Nov, Settings › Smart autoruns): the same rules — off until switched on, an ordinary inexact alarm at each
  chosen time (no exact-alarm or background-location permission), a quick look and a notification only when something is
  waiting; the work runs when the person opens it, and nothing is added, saved, sent or deleted without their tap — deletions
  go through Android's own confirmation, to the bin where the phone has one. Uses only permissions already declared
  (photos/videos read, contacts read/write, notifications); voice memos only where the phone has an on-device recogniser
  (never a server); contacts copies stay in Tenzy's own files on the phone. Drives (mileage) is NOT on Android: it needs
  activity recognition, a new permission — ask Manan before adding it. Data safety stays "no data collected".
- Camera button in tools (26 Nov): tools that work on a photo or video offer "Take a photo" / "Record" beside "From Photos",
  and the smart photo picker has a Camera button (not for screenshots). It uses the existing camera and microphone strings
  (both now name this use) and the system camera screen; nothing new is collected. If the camera is off for Tenzy, the
  button says so and offers Settings. The privacy page's camera and microphone lines name the Take a photo / Record buttons in
  tools (live 27 Nov, Manan's yes). Android (26 Nov): Scrubber, Identify, Data Grabber, Receipts, Sorted,
  See & Read and GIF Maker have the same button (`rememberCamera`), using the CAMERA permission the app already declares,
  asked for only on the first tap; the phone's own camera app takes the picture into Tenzy's cache. Nothing new collected.
- Video wow round (26 Nov, iPhone first): Beat Reel, Movie Trailer, Funny Moments, and Celebrate's Background and Funny tabs.
  All music, hits and sound effects are synthesised on the phone (`Synth`); never add a song, loop or sample Tenzy doesn't
  own. The trailer's narrator is the phone's own text-to-speech voice (`AVSpeechSynthesizer`, on the device) spoken low and
  slow: never call it a famous voice, a real person, voice cloning or "AI". Background (blur, colour pop, backdrops) finds the
  person with the phone's own detector (Vision person segmentation); Funny faces (big head, tiny head, big eyes, stretchy,
  wobbly) find faces with Vision and warp that area like a fairground mirror. Describe them as playful effects only, never
  as "AI", "deepfake", "face swap" or "face animator", and never claim they make a face talk or move. Nothing new is
  collected or sent; no new permission (recording uses the camera button's strings). App Privacy / Data safety unchanged.
  Android (26 Nov) has them too — Beat Reel, Movie Trailer, Funny Moments, and Video Effects' Background and Funny tabs — the
  narrator is the phone's own TextToSpeech, the person is found with ML Kit selfie segmentation and faces with ML Kit face
  detection, both bundled and run on the phone (nothing sent, no new permission). Keep them out of the Play listing and
  screenshots until a Play build with them has shipped and Manan has said yes to the listing change.
- Video Studio (26 Nov, iPhone first; was "Video Effects"): one tool for face and body effects, what's behind the person,
  the music, looks and words, ending in Save or a tap on where it's being posted. Faces (`FaceFun`): the phone's own face
  landmarks and body pose (Vision, on the device) place every effect; heads and warps are fairground-mirror bends, skin and
  mood effects recolour or soften the face, and every sticker (shades, crown, moustache, ears, hats…) is drawn by Tenzy from
  plain shapes in `FaceStickers` — never add emoji glyphs, artwork, characters or brand looks from anywhere else. Same wording
  rule as above: playful effects, never "AI", "deepfake", "face swap" or "face animator"; "Beautiful" is a soft-skin look,
  never described as slimming, medical or making anyone "better". Music: Tenzy's own (`Synth`) or the person's own sound
  file picked in Files (no Music-library permission here; the file is copied to Tenzy's temporary folder, never uploaded);
  the screen says to post their own song only where they have the right to it. Their own photo behind them comes from the
  system photo picker (no permission). Posting only makes the file ready, saves it and opens the other app: Tenzy never
  posts for anyone. Nothing new is collected or sent, no new permission: App Privacy / Data safety unchanged. Keep "Video
  Studio" and these effects out of the store listings and screenshots until Manan has said yes to a listing change.
- Shrink Photos / Shrink Videos (29 Nov, iPhone first): re-save big videos as HEVC and JPEG/PNG photos as HEIC on the
  phone, offered only when a frame-by-frame (videos) or whole-picture (photos) check says they look the same and the
  saving is real. The new copy goes into Photos with the original's date, place and favourite mark; the original is
  deleted only through iPhone's own prompt (Recently Deleted, 30 days). Uses the Photos read/write access already
  declared; nothing new collected or sent, no new permission. The "videos over 1 GB" reminder is a smart alert
  (existing background refresh, local notification). Don't promise "no quality loss" in a listing as an absolute;
  "same picture" with the check described is accurate.
- Recently deleted inside Tenzy (29 Nov): in-app deletes (helpers, results, notes, receipts, sheets…) are kept in the
  app's own folder for 30 days, then removed. On the phone only; Data safety / App Privacy unchanged. The Vault's
  Delete still shreds on purpose.
- "Change the voice" changes speed, pitch and tone (echo, radio, whisper, a sung auto-tune, a stadium announcer). Do not
  describe it as voice cloning or as sounding like a real person.
- Build your own, Pro steps: only the 10 basic steps are free (`Block.freeStepIDs` / `FREE_STEP_IDS`, matched on both
  phones): Read text, Tidy text, Summarize, Find links/emails/phones, Clean tracking, Make a QR code, Wi-Fi join code,
  Contact as a QR code, WhatsApp link, Translate. Every other step is a Pro step (`isProStep`). A free user can see the
  Pro steps (marked "Pro"/locked in the picker) but can't add, save or run a tool that uses one — `Chain.needsPro` gates
  the add-step menu, Save, and the run screen, all pointing at the paywall. Keep this set, the paywall copy, and the
  listing's free/Pro paragraph in step. The 10 free steps align with the 7 free built-in tools; don't quietly widen it.
- Build your own, free vs Pro: building and running tools is **unlimited for everyone** (free included), and so is receiving a tool from a
  shared link. The free tier **keeps `BuilderLimits.freeSaved` (2) of your own saved tools**; saving a 3rd from the editor, Duplicate, or the
  in-app Paste opens the paywall instead (the built tool is not lost — the editor stays open, and Save works once the person is Pro). Pro lifts
  the cap. The number lives in `BuilderLimits` on both phones (one source, unit-tested); keep the paywall copy ("Build unlimited tools") and this
  rule in step. A tool opened from a shared link at launch is not gated, so the sharing growth loop stays open even past the cap.
- Listing changes for Build your own are drafted in `docs/listing-draft.md`. That file is not pushed by the pipeline; copy
  from it into the metadata folders only after the features ship and Manan approves.

- Sticker Maker on Android (14 Dec, parity port): cut-outs use Google's on-device subject cut-out (a one-time Play-services
  model download, asked for at the first cut). "Add to WhatsApp" uses WhatsApp's own sticker-pack API: an exported, read-only
  `StickerPackProvider` (`<applicationId>.stickercontentprovider`, readable only with WhatsApp's `com.whatsapp.sticker.READ`)
  hands WhatsApp the pack the person just made, after they tap Add in WhatsApp's own box. Packs live in the app's files; nothing
  is uploaded or collected, no new permission, so Data safety stays "no data collected". Never describe it as an official
  WhatsApp feature or use WhatsApp's logo in the listing.
- Measure on Android (14 Dec, parity port): uses Google Play Services for AR (ARCore), approved as "AR Optional"
  (`<meta-data android:name="com.google.ar.core" android:value="optional"/>`, no required AR `uses-feature`), so the app
  still installs on every phone. Phones without ARCore get the on-screen ruler and measuring from a photo, never a dead end.
  Installing ARCore is offered only when the person taps it. Google's ARCore terms require this line in the app, and it is
  on the Measure page: "This application runs on Google Play Services for AR (ARCore), which is provided by Google and
  governed by the Google Privacy Policy." Before release, check the Data safety form for ARCore (Google's guidance lists
  what Play Services for AR may collect).
- See & Read's Describe scene (14 Dec): camera frames are labelled on the phone (ML Kit image labels, faces, text). Only
  on Gemini Nano phones is the sentence reworded by the on-device model. Nothing is uploaded. The page says it is
  "not a mobility or safety aid".

## 7. Release gating (nothing ships by accident)

- iOS TestFlight: `TESTFLIGHT_ENABLED=true` + commit trailer `Ship-Build=YES`. (29 Nov, Manan: faster turnaround,
  same quality.) TestFlight waits for the build and the core tests (`tests` matrix); the real-file and every-page
  checks (`realinput`) run in the same run alongside it. Any red there is fixed before the next build. One build a day.
- iOS App Store submit: `STORE_SUBMIT_ENABLED=true` + commit trailer `Ship-Store=YES`
  The store job refuses to submit unless a run with every `tests` and `realinput` job green exists for the same app code.
  (`fastlane release` → deliver; release held for a manual tap after approval).
- Android: builds every push; auto-publishes to the Play **internal** track once
  `PLAY_SERVICE_ACCOUNT_JSON` is set; listing pushed by `fastlane listing` (best-effort).
- A plain push builds and tests only — it never deploys or submits.
- Android asks Google Play for a newer build each time the app is opened from cold and shows Play's own full-screen update step
  (`MainActivity.checkForUpdate`, `com.google.android.play:app-update`). It can be backed out of, by design: a failed download must never
  lock anyone out. This applies to every track, production included; revisit before a production release if asking on every open is too much
  for the public (Play's update priority can limit it to important releases).

## 8. Fixing a failing test (Manan, 23 Nov: "stop repeating the same failures")

- **No re-send on an unproven fix.** A test that failed a TestFlight run is fixed, then proven green on its own
  through `ios/REPRO_TESTS.txt` (the iOS crash repro workflow, ~20 min) before `Ship-Build=YES` goes on any commit.
- **Same failure twice = the theory was wrong.** Stop changing code; add diagnostics that print what the app actually saw
  (values, indices, points) and run them alone first. Never change a threshold to make a check pass.
- **Find when it last passed.** `git log` the code under test between the last green run and the first red one, and read
  that diff before guessing. (23 Nov: the dissolve check broke when the simulator pop-out was switched off, not from drawing.)
- **Prove the mechanism, not the hope.** A fix that depends on something being called (a delegate, a callback, an event)
  must show it was called, in a test or a printed trace.
- **A new or changed workflow copies ios.yml's simulator setup** (erase, boot, on-screen keyboard, `simctl privacy grant`
  for every permission) before any test. 11 Dec: the staging check skipped it; a test's "Allow photos?" popup hung the run
  90 min, and two earlier failures ("Failed to terminate") were blamed on the time limits instead. Tests never call
  `requestAuthorization`; they read the status and fail in a second if it isn't granted.
- **Never wait blind on a long run.** Every test job runs `hangwatch.sh` so its log reaches ci-logs (`ios-live-<part>`)
  every 10 min. A run past its normal time is read live and cancelled, not waited out. Never drop a time limit that
  is catching a failure; the limit is the evidence, so read what it caught.
- **Set a time cap from a measured run, not a guess.** 11 Dec: the staging check's cap was guessed at 75 min; a run
  that was passing everything (build + unit ~50 min, smoke ~28) was cut off at smoke Part 8. Cap = measured time + ~25%.
  When a cap cuts off a passing run, prove only the unrun tests through `ios/REPRO_TESTS.txt`; never rerun the lot.
- **A run that was cut off proves nothing it didn't print.** 11 Dec: the staging check hit its cap and I called "every unit
  test passed" from the annotations, but the step that writes failures as annotations never ran. One unit test
  (SmartRunsTests, a stale expected wording) had failed, and it blocked the 1.2.68 TestFlight upload. Before saying
  anything passed, grep the live log (`ios-live-<part>/tests-so-far.txt`) for `failed` and `with [1-9] failure`.

- Find My Phone (11 Dec) listens on the microphone in the background only after the person taps Turn on (UIBackgroundModes `audio`,
  already declared for Rest), on-device, nothing recorded or kept, and stops after the time they pick (1, 4, 8 h or until stopped). Phone Guard
  reads the accelerometer (no permission needed) and battery state, and uses Face ID / the passcode (LocalAuthentication) to stop its alarm.
  The Face ID usage string, the reviewer notes and the listing all say so. Never market it as working when Tenzy is closed: iOS stops it.
- Find My Phone on Android (12 Dec): a foreground service of type `microphone` (`FOREGROUND_SERVICE_MICROPHONE`), started only
  from the Turn on / Test run button while the app is open (Android 14 refuses a mic service started from the background), with
  an ongoing "listening" notification and a Turn off button. **Play Console needs the foreground-service declaration for
  microphone (with a short video) before a release that includes it goes out.** The lock-screen picture uses `SET_WALLPAPER`
  (normal, install-time). Phone Guard stops only through the phone's own screen lock (`createConfirmDeviceCredentialIntent`).
- Sleep Sounds on Android (14 Dec, parity port): the mix and the night recorder keep going with the screen locked through
  one foreground service, `RestService`, of type `mediaPlayback|microphone` (`FOREGROUND_SERVICE_MEDIA_PLAYBACK`, new, normal and
  install-time; `FOREGROUND_SERVICE_MICROPHONE` was already declared). Media playback while a sound plays, microphone only while
  the night recorder listens, both started only from a tap in the app, with an ongoing notification and a Stop button; it ends
  by itself when neither is on. **Play Console's foreground-service declaration must list media playback (sleep sounds) and
  name the night recorder under microphone before a release with it goes out.** Clips stay in the app's files (WAV), deletes go
  to Recently deleted; nothing is uploaded, so Data safety is unchanged. The bedtime nudge is an inexact daily alarm.
- Swift type-check timeouts (11 Dec, HomeInventory.totals): a one-line `.map { (tuple) }.sorted { a == b ? x : y }`, nested ternaries
  inside string interpolation, or `dict[k, default: (0, 0)].0 += …` can make the compiler give up ("unable to type-check this expression
  in reasonable time"), and the whole check fails with 0 tests run. We can't compile off the Mac, so write these as plain loops,
  `if/else` and explicitly typed `let`s from the start, one step per line.
- CI log uploads (12 Dec): ci-logs holds ~2.2 GB of screenshots and renders at its tip. publish-log.sh used to fetch all of it on
  every upload, and hangwatch uploads every 10 min, so a check spent its time downloading instead of testing, hit the 105-min cap,
  and then hung in "Publish build log". It now fetches trees only (`--filter=blob:none`) and uses `write-tree --missing-ok`
  (plain write-tree quietly downloads every file to verify the tree): ~2 s per upload. Never add a step that checks out ci-logs.
  To read logs from outside: `git fetch --depth 1 --filter=blob:none origin ci-logs` then `git show FETCH_HEAD:<file>`; a normal
  fetch grew the local clone to 14 GB and filled the disk.
- Title-casing (12 Dec): Swift `.capitalized` turns "24TH" into "24Th". Use the `titleCase` helper (AccidentKit.swift) for names and
  addresses read from documents.
- Apple Private Cloud Compute (12 Dec, Small Business Program approved 11 Dec). The cloud path is built and OFF behind the
  `TENZY_PCC` Swift flag: ThinkBrain, Describe it (ChainPlanner) and AIEngine.run go cloud-first via `AIEngine.bestSessions`,
  with the phone's model as fallback. Receipts, scans, IDs, memes and comics stay on the phone (personal documents, and each
  person's cloud allowance is small and daily). To switch it on, only AFTER Apple grants the entitlement:
  0. Requested 13 Dec 2026 at developer.apple.com/contact/request/private-cloud-compute — Request ID XU3AK3WUY7. Apple emails the
     answer; once granted it shows at the top of the App ID's Capability Requests tab.
  GRANTED 13 Dec 2026 (Apple email "You can now use Access to models on Private Cloud Compute entitlement").
  The Fastfile now reads the entitlement key from the App Store profile and, when present, adds it to the entitlements
  and builds with TENZY_PCC — so steps 2 happen by themselves once step 1 is done.
  1. Manan ticks Private Cloud Compute on the App ID (developer.apple.com › Identifiers › com.tenzy.toolkit › Capability Requests).
  2. Add `com.apple.developer.private-cloud-compute` = true to HandyTools.entitlements and `TENZY_PCC` to
     SWIFT_ACTIVE_COMPILATION_CONDITIONS for the app target in project.yml; Fastfile must regenerate the App Store profile.
  3. Change copy that says AI answers never leave the phone (AIEngine.availabilityReason, Think "on your phone" lines,
     privacy policy, listing, reviewer notes) to name Apple's Private Cloud Compute (nothing stored, nobody sees it).
     App Privacy label stays "Data Not Collected": Tenzy has no server and Apple keeps nothing.
     DONE 14 Dec: Settings switch "Use Apple's private cloud" (AIEngine.userAllowsCloud); receipts, scans, papers, photo
     search, Lens/Capture and quick jobs pass `cloud: false`; privacy policy, App Store description (9 languages) and
     reviewer notes name PCC. Review notes are capped at 4000 characters and sit near it; trim before adding.
  Requires iOS 27, an Apple Intelligence iPhone, iCloud sign-in and a connection; free to us while enrolled in the Small
  Business Program and under 2M first-time downloads (Apple gives 6 months' notice past that).
- Clap detection (12 Dec): a passing off-device bench proves only its own random sounds. The Swift test, with a different
  random generator, put the first clap exactly on a music beat, and the one-running-streak logic lost it. Port every app test
  to the off-device harness (scratchpad clap/swifttests.py reproduces the Swift tests sample for sample) and run 12+ seeds
  before changing the detector. Current logic: search for the best evenly spaced run on every sharp sound (v11).
- Cloud AI (12 Dec): every text AI call goes through AIEngine.bestSessions / AIEngine.generate / AIEngine.run. Never create
  a LanguageModelSession directly for text; photo reading (Attachment) and the permissive scam reader stay on the phone.
  Wording that promises "on your phone" for AI answers switches on AIEngine.cloudOn.
- **Keeping wip-next2 level with a ship commit (12 Dec):** fast-forwarding wip-next2 to the `Ship-Build=YES` commit re-ran the
  whole staging check on code already proven green, queued on the same Mac as the TestFlight run. Push that catch-up with a
  `[skip ci]` commit, or leave wip-next2 behind until the next real change.
- What Am I Agreeing To? (12 Dec): explains terms, privacy policies and "we've updated our terms" emails in plain words. Rules
  scanner on every phone + AI write-up (`AIEngine.generate`, cloud-first once PCC is on) answering in the phone's language. A
  link is fetched only when the person gives one (or the email they shared links to the terms): one https request, nothing about
  them sent. The last version checked per company is kept on the phone (Application Support/Terms) to show what changed.
  **Never market or word it as legal advice** (Apple 1.4 / Play's misleading-claims policy): the page, the shared summary and the
  listing all say "not legal advice — ask a lawyer or the company".
- Ask for details (12 Dec): Contacts sends a link to manan99991.github.io/tenzy/d.html with the request after "#"; the friend's
  answers come back the same way (after "#", never sent to any server) and open Tenzy via tenzy://details?d=…. No server, no
  account, nothing stored online, free to run. Tenzy shows what came and saves only on a tap; it adds to a matched contact
  (same phone/email) and never overwrites what's there. Never read CNContactNoteKey (needs an Apple entitlement).
- **A new Home tile changes PromiseTests' tab counts (12 Dec).** `PromiseTests.testHomeAndToolsTabsReachEveryTool` holds the number
  of tiles per tab, and it only runs in the TestFlight workflow, not the staging check, so the 1.2.69 run went red on counts
  alone. Whenever HomeShelves changes, update that table in the same commit.
- **A tool's first job asks for notifications, and on a fresh simulator that alert can swallow the next tap (12 Dec).** The 1.2.69
  re-send went red only on `testFinishedPhotoOpensFullSizeAndCloses`: the tap meant for the photo dismissed "Tenzy would like to
  send you notifications", and the "still visible" card then slid the photo down. A UI test that taps right after a job finishes
  must clear springboard alerts (Allow / Don't Allow) and retry the tap once the layout settles.
- **Android: a suspend call (`.await()`) inside a non-inline lambda doesn't compile (12 Dec).** `joinToString { … await() }` failed
  CI; `map`/`forEach`/`runCatching` are inline and fine. Use a plain `for` loop when in doubt.
- **Android: every `Icons.Outlined.X` on a new tile needs its own import line in HomeScreen.kt (12 Dec).** A `sed` with a `$` anchor
  silently matched nothing and CI failed on unresolved icons. Insert imports with an exact-string replace and grep that they landed.
