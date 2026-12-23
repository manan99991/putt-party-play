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
| Health apps | **My app does not have any health features** (from 1.0.23; see "Health" below) |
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

> Find My Phone: the person taps Turn on, and the phone then listens for a whistle so it can ring when it is lost. It
> shows a notification the whole time with a button to turn it off. Sound is checked on the phone and never recorded.

If the task is stopped or delayed:

> The phone can't be found by whistling.

**Media playback is no longer used.** Its permission and its service left the app with Sleep Sounds in 1.0.23, so that part of
the form should disappear once 1.0.23 replaces every active release. **OWNER: if the form still asks, it is about an older
bundle on some track; replace or stop that release.**

**OWNER: one short video, recorded on a real phone.**
1. Open Find My Phone, tap Turn on, show the notification, whistle, tap Found it, turn it off.

No other service type is used. Long jobs finish as ordinary scheduled jobs, which need no declaration.

## Health

1.0.22 was rejected: its form truthfully declared health features, and Google takes those only from an organization account.
1.0.23 has none. Medicine Reminders, Mood Diary, Sleep Sounds with the night recorder, the ingredients reader in Price Check,
the colour-blindness check and the hearing-range check are not compiled into it (`BuildConfig.HEALTH_TOOLS` is false; the code
is in `android/app/src/health`). `android/qa/health_check.py` reads the finished bundle and fails the build if any of it, its
receivers or its words come back, here or in the listing.

People updating keep what they saved. Someone who had medicines saved is told once that reminders have stopped and can view and
export the list. That notice names medicines, but only they can see it.

**OWNER:**
- Every active release on every track has to be 1.0.23 or newer before "no health features" is true for the app as a whole:
  the form covers all of them. Older ones (closed testing 82, internal 398 and later, production 280) still have the tools.
- Don't build with `-PhealthTools=true` for Play until the account is an organization and the form is filled in again.

Left in on purpose, none of them a health feature: a mileage log with the tax office's "medical" rate; the menu reader's
"contains nuts, meat, milk" marks and its line to ask staff about an allergy; the accident report's "someone is hurt" box and
emergency number; and Think it through, which shows a crisis line if someone writes that they want to hurt themselves.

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
- Photos, videos, files, audio, contacts lists, messages and money are worked on inside the phone.
- The IP address a website or Cloudflare sees isn't kept by us.

## Subscription

- Tenzy Pro: `tenzy_pro_month` at $2.99 a month and `tenzy_pro_yearly` at $29.99 a year.
- **OWNER: check that both plans are active and that each has the 7-day free trial offer for new subscribers.** Without the
  offer the app shows no trial, and the listing would be wrong.
- The buying screen shows the trial length, the price after it, that it renews, how to cancel, and a Not now button.

## Store listing

Text and pictures are in `android/fastlane/metadata/android/en-US`. The eight phone pictures were retaken on 22 December (01_home and 02_plan_my_day again on 23 December, without the health tools)
from the app's own pages with made-up content, 1080x1920.

**OWNER: check whether Play Console has listings in other languages.** Only English is in this repo, so an old translation
could still mention clapping.

## Version and update

- Version name 1.0.23. The version code is the CI run number, so it always goes up. On 22 December it was past 520.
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
2. **OWNER:** fill in the forms above and attach the video.
3. Build with **track = production**. A manual build on any other track has Pro switched on for everyone, so an internal
   build must never be promoted to production. CI fails a production or pushed build if Pro isn't locked, and any build if
   something other than a subscription or the reviewers' code opens it (`android/qa/pro_lock_check.py`).
4. **OWNER:** install it on a real phone and run through `docs/ANDROID-PARITY.md`, "Not checked on a real phone".
5. **OWNER:** press release.

## Sources

support.google.com/googleplay/android-developer/answer/ followed by: 11926878 (target version), 13392821 (foreground
services), 14115180 (photos and videos), 14738291 and 16679511 (health), 9900533 (subscriptions), 10787469 (data safety).
ML Kit: developers.google.com/ml-kit/android-data-disclosure
