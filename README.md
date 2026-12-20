# Release hub — one set of store keys for every app

All app and game builds (Tenzy, Reckato, Mini Golf Guardians, Zzzwarm, and any new app) use ONE shared set of
store credentials, saved once as secrets in the `manan99991/putt-party-play` repo. Nothing is re-entered per app.

| Credential | Secret name | Covers | Per app? |
|---|---|---|---|
| App Store Connect API key | `ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_KEY_P8_B64` | every app in the Apple account (uploads, TestFlight, listings, registering new bundle IDs) | No — team-wide |
| Apple Distribution cert | `IOS_DIST_P12_B64` (+ `APPLE_TEAM_ID`) | signs every iOS app; profiles are made automatically through the API | No — shared, expires Oct 2027 |
| Google Play service account | `PLAY_SERVICE_ACCOUNT_JSON` | every app in the "Reckato" Play developer account, once it has account-level permissions | No — account-wide |
| Android upload key | `ANDROID_KEYSTORE_B64` (Tenzy); `~/.local/pp-keys/mgg-upload.jks` on the Mac (MGG) | one app each | Yes — Google requires one per app; make it once, at the app's first build |
| Reckato (Expo) | stored by Expo EAS | Reckato only | — |

## New app checklist (nothing for Manan)
1. Register the bundle ID and create the App Store Connect app through the API key.
2. Create the Android upload key and save it next to the others.
3. Point the app's workflow at the secrets above.

The one manual step Google requires: a brand-new app has to be created in Play Console by hand, and its very first `.aab` uploaded there. The API can't create apps. Every update after that is automatic.

## Check that everything still works
Push any commit to the `creds-check` branch. The read-only check posts its result to the `creds-check-log` branch:
which apps each key can reach, plus the certificate and profile expiry dates. It changes nothing in either store.
