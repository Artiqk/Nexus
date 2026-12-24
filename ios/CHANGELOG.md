# Changelog — Nexus iPhone app

## 0.2.0 — 2026-12-24
Step 2 of the iPhone plan: the commands. The screens are those of Android 1.7.0.
- UNLOCK opens the menu of the PC, with the opening animation: one tab per category, ROUTINES and LOGS. The hexagon you tap travels to the center of the command's page, and back.
- Command pages: tap to run, hold 0.5 s for the sensitive ones, swipe sideways for the next command, swipe up for the result. Volume, typed text, sleep and shutdown timers with ABORT, audio outputs, screens, clipboard both ways, BLACKOUT, BSOD and SCREAMER.
- A command goes on when you leave its page: the menu shows it in cyan, then DONE or FAILED.
- Results open in the Panel: facts, tables and pictures. AUTO PANEL opens it alone.
- When the session expires, the HACK screen opens over the page, which comes back after UNLOCK.
- Swiping from the left edge goes from the page to the menu, then to the map.
- Not there yet: files and saving a screenshot, the pages of Processes, Shell, Profiler, Eavesdrop, Discover, SMAP and Traceroute (their results open in the Panel), routines, logs and options.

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
