# What to enter in Play Console for the Android release

Checked against Google's own help pages on 21 December 2026. The build enforces the parts it can:
`android/qa/manifest_check.py` fails the build if an ad library, the advertising ID, background location, exact alarms,
full-screen alerts or an undeclared background service appears.

Only the account owner can fill these in. Nothing here has been submitted.

## App content

| Form | Answer |
|---|---|
| Privacy policy | https://manan99991.github.io/tenzy/privacy.html. Published on 22 December 2026 from the iPhone branch; `docs/privacy.html` here is the same page. A few lines still need fixing for Android, listed below. |
| Ads | No, the app has no ads |
| Advertising ID | No, the app doesn't use it |
| App access | All parts can be reached without a sign-in. Some tools need Tenzy Pro; add a note that reviewers can start the 7-day free trial |
| Target audience | 13 and over. Not aimed at children |
| News, government, financial features | None. Invoices, bill splitting and price checks don't lend, move or hold money |
| Content rating | Utility. No violence, sexual content, gambling, chat between users or public sharing |
| Health apps | Yes: **Medication and treatment management** (medicine reminders) and **Mental and behavioral health** (mood notes, Think it through). The listing carries the "not a medical device" wording |

## Foreground services

Each type needs a description, what the person loses if it is stopped or delayed, and a link to a short video of them
starting it.

**Microphone** (background audio access)
- What: Find My Phone listens for a whistle after the person taps Turn on. The Sleep Sounds night recorder listens for
  snoring and talking after the person taps to start it.
- If it stops: the phone can't be found by whistling, or the night recording has a gap.
- What the person sees: a notification the whole time, with a button to turn it off.
- Privacy: Find My Phone checks the sound on the phone and records nothing. Night recordings stay on the phone.
- Video: **record both on a real phone.** The "Android Play demo video" workflow shows turning it on, the notification and
  turning it off, but the emulator's pretend microphone never reaches the app, so the phone never rings in it.

**Media playback**
- What: Sleep Sounds keeps playing with the screen locked, started by the person.
- If it stops: the sound cuts out while they fall asleep.
- Video: open Sleep Sounds, tap a sound, lock the phone, stop it from the notification.

No other service type is used. Shrinking and Build your own finish in the background with an ordinary scheduled job,
which needs no declaration.

## Photo and video permissions

Declare **core feature needs broad access**:
- Clean Up, Free up gigabytes, Shrink and Storage compare the whole library to find duplicates and the biggest files.
- Search My Photos looks through all photos for words and things.
- Autoruns look for today's receipts, papers and cards.
- The photo picker isn't enough because the person doesn't know in advance which files are duplicates or biggest.
- Tools that work on chosen pictures use the picker and don't ask for the permission.

This is the declaration most likely to be questioned. If Google refuses it, those tools would have to work on picked
photos only.

## Location and contacts

- Location: only while the app is open. Background location isn't requested, so the background location form doesn't apply.
- Contacts: read and write, for the Contacts tool, Business Cards, birthdays and the weekly copy.
- Coming: from 27 January 2027 Google limits broad contacts access where its picker would do. Recheck before any update
  sent after that date.

## Data safety

Data that Google's built-in parts send off the phone counts as collected, so "No data collected" would be wrong.

- Does the app collect or share user data? **Yes, collects.** Shares: **No**.
- Encrypted in transit: **Yes**.
- Way to ask for deletion: there is no account and we hold no data. Answer **No**.

| Data type | Why it's there | Purpose | Required or optional |
|---|---|---|---|
| Device or other IDs | ML Kit (reading text, faces, objects, translation) and ARCore | App functionality, analytics | Required |
| App info and performance: diagnostics, other performance data | ML Kit and ARCore | App functionality, analytics | Required |
| App activity: app interactions | ML Kit and ARCore count which of their features were used | Analytics | Required |
| Personal info: user IDs | ARCore, only when signed in to Google and only in Measure | App functionality, analytics | Optional |

Not collected: location, contacts, photos, videos, files, audio, messages, health, money and browsing data. They are
worked on inside the phone. The IP address a website or Cloudflare sees when the person opens a link or runs the speed
test isn't kept by us.

## Subscription

- Tenzy Pro: $2.99 a month and $29.99 a year, each with a 7-day free trial for new subscribers.
- The trial must exist as an offer on both plans in Play Console, or the app won't show it. **Not checked from here.**
- The buying screen shows the trial length, the price after it, that it renews, how to cancel, and a Not now button.

## Before pressing release

0. **Build with track = production.** A manual build on any other track has Pro switched on for everyone, so an internal
   build must never be promoted to production.
1. Fix the privacy page's Android gaps (next section) and publish it again.
2. The eight phone screenshots in `android/fastlane` were retaken on 22 December from the app's own pages with made-up
   content (1080x1920). Upload them with the listing.
3. Check whether Play Console holds listings in other languages. Only English is in this repo, so an old translation
   could still mention clapping.
4. Fill in the forms above and attach the videos.
5. Install the release build on a real phone and run through `docs/ANDROID-PARITY.md`, "Not checked on a real phone".

## Version and update

- The version code is the CI run number, so it always goes up. On 22 December it was past 520. The highest seen in Play
  Console on 12 December was 398 (1.0.19, internal). Closed testing had 82 (1.0.2).
- **Check whether production is really live.** On 12 December the console showed production as 280 (1.0.14), **draft
  only**. On 5 December it was described as public. Look at Production before choosing the release notes.
- Version name is 1.0.21.
- Updating over 82, 280 and 398 is tested in CI: run "Android on a device" with classes = `upgrade`. The old version saves
  things with its own code, this one is installed over it, and everything has to be there with Pro still on.
- That test uses the remembered Pro status, because the emulator has no Play. A real subscriber's update still needs one
  check on a phone with a test purchase.
- Clipboard history, notes and alarms saved in 1.0.2 stay on the phone, but those pages have had no way in since the
  October rebuild. Loyalty cards still open from Keep my cards.

## Privacy page: what isn't right for Android yet

- **Voice typing.** The page only names Apple's speech service. On Android some tools use the phone's own speech app,
  usually Google's. Tenzy asks it to work offline, but it can send the sound to Google.
- **Backup.** "Deleting the app deletes all of it" leaves out Android's own backup. If the person has it on, Android can
  keep a copy of Tenzy's saved data in their Google account. Vault items are encrypted before they're saved.
- **Downloads.** Translation languages and some picture features are downloaded from Google the first time. Web to Home
  opens the page at the link you give, for its name and icon. Neither is listed.
- **iPhone only, but not marked so:** weather from Apple Weather, travel times and arrival reminders, Face ID, Apple's
  private cloud, and Image Playground. On Android none of these exist (the Vault uses the phone's own lock).

## Sources

- Target Android version: support.google.com/googleplay/android-developer/answer/11926878
- Foreground services: answer/13392821
- Photos and videos: answer/14115180
- Health apps: answer/14738291 and answer/16679511
- Subscriptions: answer/9900533
- Data safety: answer/10787469
- ML Kit disclosures: developers.google.com/ml-kit/android-data-disclosure
