# Changelog — Nexus iPhone app

## 0.1.1 — 2026-12-24
- Pairing: the cyan check comes to the center of the screen, like the one of the HACK screen.

## 0.1.0 — 2026-12-24
Mockup in the Nexus project files: `iphone-v2.png` (`nexus/maquettes-iphone/`), without its back hexagon. The screens are those of Android 1.7.0.
- First version: start, pairing, agent map and HACK screen, with the backdrop, the page transition, the sounds and the vibrations of the Android app.
- UNLOCK asks for Face ID or the passcode. Its key and the one that signs commands are made in the Secure Enclave and never leave the iPhone. The token is in the Keychain.
- First unlock of a PC: the code of the iPhone is shown on both screens, and the PC approves it.
- Tapping the server on the map opens the page of this iPhone, where the pairing can be forgotten. Swiping from the left edge goes back.
- GitHub builds the app without a signature, for AltStore, and takes screenshots of each screen on a simulated iPhone 13.
- Not there yet: the commands (after ACCESS GRANTED, the map comes back), the logs and the options.
