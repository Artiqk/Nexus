# Nexus: working rules

Antoine's personal project: control Windows PCs from an Android phone or an iPhone through a self-hosted server. Look inspired by Watch Dogs, inspired only: no logo, name, visual or sound from the game.

## How to work with Antoine (most important)

1. **Mockup first, then wait for his go.** For any feature or UI change: recap the plan, make mockups (PNG), and wait for an explicit "go" before writing code. Never start building on your own initiative.
2. Small, testable steps. One version at a time.
3. Say plainly when an idea has a flaw.
4. Be thrifty with tokens (no needless checks), but keep the full tests.
5. Each version: bump the version, add a CHANGELOG entry in each component touched, open a PR. No APK to deliver.
6. **Branches:** start from `testing` and open PRs into `testing`, never into `main`. `main` only receives merges from `testing`, once Antoine says all is good.

## Code rules

- Android: Java only (no Kotlin), no AndroidX, no dependencies beyond the Android SDK (minSdk 26, targetSdk 35).
- iPhone: Swift and SwiftUI only, no outside library, iOS 18 or later. Same screens and values as Android: port them, no reinvention.
- Code and UI text in English. Code comments in French.
- New screens and commands follow `docs/UI-CONVENTIONS.md` and use its vocabulary (HACK screen, Menu, Command page, Panel, Rail, Agent map...).
- `shell` can only be enabled locally on the PC (`config.json`), never from the server.

## Layout

| Folder | What | Version lives in | Check |
|---|---|---|---|
| `server/` | Node.js 22, Express, `ws`, built-in SQLite; REST API for the app, WebSocket for agents, local dashboard | `package.json` | `npm run check` (lint, types, tests); `npm run demo` for a simulated network on :3001 |
| `agent/` | Windows agent, C# .NET 10, windowless, started by the HKCU `Run` key | `src/NexusAgent/NexusAgent.csproj` `<Version>` | `dotnet build -c Release` (also builds on Linux), `dotnet run --project tests` (update checks) |
| `android/` | Android app | `app/build.gradle` `versionName` / `versionCode` | `./gradlew assembleDebug`, see below |
| `ios/` | iPhone app | `Nexus.xcodeproj` `MARKETING_VERSION` | built and unit-tested by GitHub only when started by hand (`.github/workflows/ios.yml`, Run workflow), once on `testing` after the last PR of a batch, not on each PR; `only: all` adds the UI tests (about 30 min), only before a merge into `main`; no Mac here. on `testing`, the run puts `Nexus.ipa` in the dashboard (Server, Downloads) as soon as it compiles (about 3 min), and nowhere public: tell Antoine without waiting for the tests, and write again only if one fails |
| `docs/` | UI conventions and their sheets | | |

- Protocol between the three: `server/docs/PROTOCOLE.md` (a server test checks it matches the catalogue). Architecture: `server/docs/ARCHITECTURE.md`.
- Command catalogue: `server/src/catalogue/definitions.js`. The app reads categories, icons and order from the server.
- Adding a command touches all three: catalogue + PROTOCOLE.md (server), a class in `agent/src/NexusAgent/Commands/` + `CommandRegistry.Create()` (agent), the app only if it needs its own screen.
- If docs disagree, trust: the code, then PROTOCOLE.md / ARCHITECTURE.md, then the CHANGELOGs, then the READMEs. The Android README describes the base app; the CHANGELOG is current.

## Android build

`./gradlew assembleDebug` in `android/` (Gradle 9.6, JDK 21, SDK platform 35 and build-tools 36.0.0, `ANDROID_HOME` set). The APK is in `app/build/outputs/apk/debug/`, signed with the debug key of the machine that built it. In a cloud session, the SDK packages come from `dl.google.com/android/repository`.

The release key belongs to Antoine: never create it, ask for it, or commit it. His PC describes it in `~/.gradle/gradle.properties` (`NEXUS_KEYSTORE`..., see `android/README.md`). Without it, `assembleDebug` uses the machine's debug key and `assembleRelease` gives an unsigned APK.

## Outside the repo

Mockups, specs (e.g. `CTOS-SPEC.md`) and their sources are in the Nexus project files (`nexus/maquettes-*`). `NexusAgent.exe` is not in git: build it with `dotnet publish` (see `server/agent/README.md`) and drop it in `server/agent/`.
