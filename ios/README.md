# Nexus — iPhone app

The Android app, in Swift: same screens, same values, same protocol (`server/docs/PROTOCOLE.md`). SwiftUI, CryptoKit and nothing outside the iOS SDK. iOS 18 or later, iPhone only, portrait.

## Install it from a Windows PC

No Mac and no paid Apple account. Apple asks for a new signature every 7 days with a free account.

1. Install [AltServer](https://altstore.io) on the PC, then AltStore on the iPhone (AltServer icon, Install AltStore). On the iPhone, turn on Settings, Privacy & Security, Developer Mode.
2. On GitHub, open the last green "iOS app" run (Actions), and download the `Nexus-ipa` file at the bottom of its page. Unzip it: `Nexus.ipa` is inside.
3. Send `Nexus.ipa` to the iPhone, then AltStore, My Apps, **+**, and pick the file.

Every 7 days, with the PC on and AltServer running on the same Wi-Fi: AltStore, My Apps, Refresh All. The pairing stays. Always sign with the same Apple account: another one cannot read the keys, and the iPhone would have to be paired again.

The `.ipa` holds no server address, account or key.

## Where files go

TRANSFER saves in the Files app, On My iPhone, Nexus. SAVE adds a screenshot to Photos. Removing the app also removes that Nexus folder: move the files you want to keep.

## Build and tests

There is no Mac in the project: `.github/workflows/ios.yml` builds the app on GitHub at each push that touches `ios/`, and runs its unit tests on merges into `testing`. The full tests take about 30 minutes, so they only run by hand: Actions, iOS app, Run workflow (GitHub shows it once the workflow is on `main`).

| Step | What |
|---|---|
| Unsigned .ipa | the app for a real iPhone, unsigned |
| Test | unit tests, then the whole path (pair, unlock, approve, run commands, forget) against `npm run demo`, on a simulated iPhone 13. The images are in `screenshots`, and small ones in the log of the Screenshots step (`SHOT` lines, base64 JPEG) |

With a Mac: open `Nexus.xcodeproj` in Xcode 27.

The project uses folders that Xcode reads by itself: a new file in `Nexus/` is built without editing `project.pbxproj`.

## Layout

| Folder | What |
|---|---|
| `Nexus/App` | start of the app, open pages, page transition |
| `Nexus/Data` | REST API, session, Keychain, keys |
| `Nexus/Look` | colors, durations, fonts, hexagons and shared components |
| `Nexus/Screens` | one file per screen |
| `Nexus/Resources` | fonts, icons and sounds, copied from `android/` (`sofia_semibold.ttf` got a name of its own: iOS finds fonts by name, and both Sofia files had the same; so did the seven `nexus_title_*.ttf`) |

The simulator has no Secure Enclave on GitHub: it uses an ordinary key, only there (`Data/PhoneKeys.swift`). Face ID itself does not always open there either: test it on a real iPhone.
