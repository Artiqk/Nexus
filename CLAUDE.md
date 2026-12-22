# Nexus: working rules

Antoine's personal project: control Windows PCs from an Android phone through a self-hosted server. Look inspired by Watch Dogs, inspired only: no logo, name, visual or sound from the game.

## How to work with Antoine (most important)

1. **Mockup first, then wait for his go.** For any feature or UI change: recap the plan, make mockups (PNG), and wait for an explicit "go" before writing code. Never start building on your own initiative.
2. Small, testable steps. One version at a time.
3. Say plainly when an idea has a flaw.
4. Be thrifty with tokens (no needless checks), but keep the full tests.
5. Each version: bump the version, add a CHANGELOG entry in each component touched, open a PR. No APK to deliver.

## Code rules

- Android: Java only (no Kotlin), no AndroidX, no dependencies beyond the Android SDK (minSdk 26, targetSdk 35).
- Code and UI text in English. Code comments in French.
- New screens and commands follow `docs/UI-CONVENTIONS.md` and use its vocabulary (HACK screen, Menu, Command page, Panel, Rail, Agent map...).
- `shell` can only be enabled locally on the PC (`config.json`), never from the server.

## Layout

| Folder | What | Version lives in | Check |
|---|---|---|---|
| `server/` | Node.js 22, Express, `ws`, built-in SQLite; REST API for the app, WebSocket for agents, local dashboard | `package.json` | `npm run check` (lint, types, tests); `npm run demo` for a simulated network on :3001 |
| `agent/` | Windows agent, C# .NET 10, windowless, started by the HKCU `Run` key | `src/NexusAgent/NexusAgent.csproj` `<Version>` | `dotnet build -c Release` (also builds on Linux), `dotnet run --project tests` (update checks) |
| `android/` | Android app | `app/build.gradle` `versionName` / `versionCode` | see below |
| `docs/` | UI conventions and their sheets | | |

- Protocol between the three: `server/docs/PROTOCOLE.md` (a server test checks it matches the catalogue). Architecture: `server/docs/ARCHITECTURE.md`.
- Command catalogue: `server/src/catalogue/definitions.js`. The app reads categories, icons and order from the server.
- Adding a command touches all three: catalogue + PROTOCOLE.md (server), a class in `agent/src/NexusAgent/Commands/` + `CommandRegistry.Create()` (agent), the app only if it needs its own screen.
- If docs disagree, trust: the code, then PROTOCOLE.md / ARCHITECTURE.md, then the CHANGELOGs, then the READMEs. The Android README describes the base app; the CHANGELOG is current.

## Android build

The Gradle path (`gradlew assembleDebug`) has never been tested. Builds so far were done without Gradle: aapt, javac 8, retrolambda, dx, apksigner, signed with a debug keystore (password `android`, alias `debug`). That script, the keystore, the SDK jars and the Robolectric screenshot run live in the Nexus project files (`nexus/git/build-tools/`, `nexus/git/rtest-src.tgz`), not in this repo. Before the Robolectric run, restart `node simulator/demo.js` in `server/`: a run changes its state.

## Outside the repo

Mockups, specs (e.g. `CTOS-SPEC.md`) and their sources are in the Nexus project files (`nexus/maquettes-*`). `NexusAgent.exe` is not in git: build it with `dotnet publish` (see `server/agent/README.md`) and drop it in `server/agent/`.
