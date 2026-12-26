# What to enter in Play Console for the Android release

Final answers, checked against Google's help pages (21 and 22 December 2026) and against the code. The build enforces what
it can: `android/qa/manifest_check.py` fails it if an ad library, the advertising ID, background location, exact alarms,
full-screen alerts or an undeclared background service appears. Nothing here has been submitted.

**OWNER** marks what only the account owner can do. Text in quote blocks is ready to copy.

## App content forms

| Form | Answer |
|---|---|
| Privacy policy | `https://manan99991.github.io/tenzy/privacy.html`. **OWNER: publish the corrected `docs/privacy.html` from this branch first** |
| Ads | No, my app does not contain ads |
| Advertising ID | No |
| App access | All or some functionality is restricted. Instructions below |
| Target audience | 13-15, 16-17 and 18 and over. Not designed to appeal to children |
| News app | No |
| Government app | No |
| Financial features | My app doesn't provide any financial features |
| Health apps | Medication and treatment management; Mental and behavioral health; Sleep management |
| Content rating | Category: Utility, productivity, communication or other. No to every question about violence, fear, sex, gambling, language, drugs, user chat, sharing location with other users, and buying digital goods from other users. Yes to in-app purchases |

App access, instructions for the reviewer:

> No account or sign-in is needed. Everyday tools are free. The others need Tenzy Pro. To open all of them without buying or
> starting a trial: open Tenzy, tap Settings, scroll to the very bottom and tap "Reviewer access". Type the code given here and
> tap "Open the tools". Every tool is then open on that phone for 14 days. It isn't a subscription and nothing is charged. To
> see the app as a customer does, tap "Reviewer access" again and "Turn off".

Google's form says its reviewers can't buy anything or use a free trial, so the code is needed. **OWNER: paste the code into the
form.** It is kept outside this public repo, which only holds a slow salted hash of it (`ReviewerAccess.kt`). Never write the code
in a file here, a commit message or a log. Five wrong tries mean an hour's wait. To change it, make a new code with a new salt and
hash, and update the form in the same release: older versions keep their old code.

**OWNER:** the content rating certificate and the target audience form need the account owner to submit them.

## Foreground services

**Microphone.** Task: Other.

> Find My Phone: the person taps Turn on, and the phone then listens for a whistle so it can ring when it is lost. The night
> recorder in Sleep Sounds: the person taps to start it, and it listens for snoring and talking until they stop it. Both show
> a notification the whole time with a button to turn them off. Sound for Find My Phone is checked on the phone and never
> recorded. Night recordings stay on the phone.

If the task is stopped or delayed:

> The phone can't be found by whistling, or the night recording has a gap.

**Media playback.**

> Sleep Sounds plays sounds the person starts, and keeps playing with the screen locked while they fall asleep. It is stopped
> from the notification or the app.

If the task is stopped or delayed:

> The sound cuts out while the person is falling asleep.

**OWNER: one short video for each, recorded on a real phone.**
1. Open Find My Phone, tap Turn on, show the notification, whistle, tap Found it, turn it off.
2. Open Sleep Sounds, start the night recorder, show the notification, stop it.
3. Open Sleep Sounds, tap a sound, lock the phone, stop it from the notification.

**Media processing (Android 15 and later) and data sync (Android 14 and earlier).** Task: Other. (Added 25 Dec for Free up gigabytes.)

> Free up gigabytes: the person picks their biggest videos, photos and files and taps Shrink. Tenzy makes smaller copies on the
> phone, one after another, which can take several minutes for a large batch. The work keeps going while the person uses other
> apps, with a notification the whole time that shows the progress and the time left, and it stops on its own when the batch is
> done. Nothing is uploaded; every copy stays on the phone, and nothing replaces an original until the person taps Keep.

If the task is stopped or delayed:

> The shrinking stops part way. The finished copies are kept, and the rest only continue when the person opens Tenzy again,
> so the space they asked for isn't freed.

The CPU is kept awake (WAKE_LOCK) only while that batch runs; it is released when the batch ends or is stopped.

**OWNER: one short video, recorded on a real phone.**
4. Open Free up gigabytes, tap Find the biggest, tap Shrink, show the notification with the bar, go to the home screen, come back, show the results.

No other service type is used. Other long jobs finish as ordinary scheduled jobs, which need no declaration.

## Health

Google takes health features only from an organization account. 1.0.22 was rejected while the account was personal; it is now an
Organization account (Deeyan Productions LLC), so 1.0.23 and later ship with Medicine Reminders, Mood Diary and Sleep Sounds, the health
form stays as in the table above, and the foreground service form as above, night recorder included.

- They only remind, note down and play sound. The store text, the privacy page and the app say that Tenzy is not a medical device.
- Everything they save stays on the phone, so nothing is added to Data safety.
- `android/qa/health_check.py` fails the build unless the finished bundle has all three and the store text, the privacy page and
  this page say so.

**If Google objects anyway:** set `healthTools=false` in `android/gradle.properties`. That leaves every bit of them out of the app
(CI builds and checks such a version on each manual run), cancels their alarms, tells anyone who had medicines saved, once, that
reminders have stopped, and lets them view and export the list. The check then lists what to change in the store text and here,
and the privacy page has to say it too. "No health features" is only true once every active release on every track is such a
build. A later build with the tools sets every reminder again by itself.

Other things that touch on health, under the same three answers. **OWNER: worth a look when the form is open:**
- Price Check explains an ingredients label in plain words (additives, common allergens, calories). If Google's list offers
  nutrition, tick that too.
- Color Vision has a short "Which type?" check and Audio Lab a "How high can you hear?" sweep; both say they aren't medical tests.
- Sound Boost makes the microphone louder in earbuds and says it isn't a hearing aid.
- Plan My Day makes a gentler day for someone who says they feel unwell, and says it isn't a diagnosis.

## Photo and video permissions

Core purpose: broad access is needed. For both photos and videos:

> Clean Up, Free up gigabytes, Shrink and Storage compare the whole library to find duplicates and the largest files, and
> show how much space each takes. Search My Photos finds a photo by the words or things in it. Autoruns the person switches on
> find new receipts, papers and cards. The photo picker can't do this, because the person doesn't know which files are
> duplicates or largest until the whole library has been looked at. Tools that work on chosen pictures use the picker. Nothing
> is uploaded.

This is the declaration most likely to be questioned. If Google refuses it, those tools would have to work on picked files.

## Location and contacts

- Location is used only while the app is open. Background location isn't requested, so its form doesn't apply.
- Contacts are read and written by the Contacts tool, Business Cards, birthdays and the weekly copy.
- From 27 January 2027 Google limits broad contacts access where its picker would do. Recheck before any update after that.

## Data safety

- Does your app collect or share any of the required user data types? **Yes**
- Is all of the user data collected by your app encrypted in transit? **Yes**
- Which account creation methods does your app support? **My app does not allow users to create an account**
- Do you provide a way for users to request that their data is deleted? **No** (we hold none)

| Data type | Collected | Shared | Processed ephemerally | Required or optional | Purposes |
|---|---|---|---|---|---|
| Location: Approximate location | Yes | No | No | Optional | App functionality |
| Location: Precise location | Yes | No | No | Optional | App functionality |
| Personal info: Address | Yes | No | No | Optional | App functionality |
| Personal info: User IDs | Yes | No | No | Optional | App functionality, Analytics |
| App activity: App interactions | Yes | No | No | Required | Analytics |
| App info and performance: Diagnostics | Yes | No | No | Required | App functionality, Analytics |
| App info and performance: Other app performance data | Yes | No | No | Required | App functionality, Analytics |
| Device or other IDs | Yes | No | No | Required | App functionality, Analytics |

Every other type: **not collected**.

Why:
- IDs, diagnostics and interactions come from Google's ML Kit (reading text, faces, objects, translation) and ARCore.
  User IDs come from ARCore, only in Measure and only when signed in to Google.
- Location and address are there because Android's address lookup goes to Google: the Location step in Build your own, the
  place on Pro Camera photos, and the drive time to a contact. Google counts anything sent off the phone, so this is the
  careful answer. "Processed ephemerally" is No (entered 22 December): Google doesn't say how long it keeps a lookup.
- Photos, videos, files, audio, contacts lists, health, messages and money are worked on inside the phone.
- The IP address a website or Cloudflare sees isn't kept by us.

## Subscription

- Tenzy Pro: `tenzy_pro_month` at $2.99 a month and `tenzy_pro_yearly` at $29.99 a year.
- **OWNER: check that both plans are active and that each has the 7-day free trial offer for new subscribers.** Without the
  offer the app shows no trial, and the listing would be wrong.
- The buying screen shows the trial length, the price after it, that it renews, how to cancel, and a Not now button.

## Store listing

Text and pictures are in `android/fastlane/metadata/android/en-US`. The eight phone pictures were retaken on 22 December
from the app's own pages with made-up content, 1080x1920.

**OWNER: check whether Play Console has listings in other languages.** Only English is in this repo, so an old translation
could still mention clapping.

## Version and update

- Version name 1.0.24. The version code is the CI run number, so it always goes up. On 22 December it was past 520.
- Seen in Play Console on 12 December: internal 398 (1.0.19), closed testing 82 (1.0.2), production 280 (1.0.14) as a
  **draft only**. On 5 December production was described as public. **OWNER: look at Production to settle which.**
- Updating over 82, 280 and 398 is tested in CI ("Android on a device", classes = `upgrade`): each old version saves things
  with its own code, this one is installed over it, and everything must still be there with Pro on. The same test checks
  that a phone without Pro meets the lock.
- **OWNER: one update on a real phone with a test subscription.** The emulator has no Play Store, so CI proves the
  remembered Pro status, not a live one.
- Clipboard, screen capture, screen text, notification history, alarms and timers were removed. They had no way in even in
  1.0.2, and what they needed was taken out of the app in the autumn. The web page shortcut is now under Quick buttons.

## Order for release day

1. **OWNER:** publish the corrected privacy page.
2. **OWNER:** fill in the forms above and attach the three videos.
3. Build with **track = production**. A manual build on any other track has Pro switched on for everyone, so an internal
   build must never be promoted to production. CI fails a production or pushed build if Pro isn't locked, and any build if
   something other than a subscription or the reviewers' code opens it (`android/qa/pro_lock_check.py`).
4. **OWNER:** install it on a real phone and run through `docs/ANDROID-PARITY.md`, "Not checked on a real phone".
5. **OWNER:** press release.

## Sources

support.google.com/googleplay/android-developer/answer/ followed by: 11926878 (target version), 13392821 (foreground
services), 14115180 (photos and videos), 14738291 and 16679511 (health), 9900533 (subscriptions), 10787469 (data safety).
ML Kit: developers.google.com/ml-kit/android-data-disclosure
