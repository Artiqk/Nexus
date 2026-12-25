# Changelog — Nexus iPhone app

## 1.2.0 — 2026-12-25
Needs server 1.2.0 and agent 1.3.0. With an older one, files stay limited to 100 MB.
- **TRANSFER: files up to 1 GB**, instead of 100 MB.
- iOS now downloads the file by itself: it keeps coming when you leave the app or lock the iPhone, and resumes after a network cut. The next file of the list is asked for when iOS wakes the app up, which can take a moment; with the app open it is immediate.
- A file that finished while the app was closed is still saved in Files/Nexus.
- Before each file, the app checks that there is enough space on the iPhone (`no space`).
- Closing the TRANSFER page, or swiping the app away, still stops the transfer.

## 1.1.0 — 2026-12-25
- New command wave: a short light runs through the hexagon background when a command starts, behind the text, and is gone after 0.7 s. It replaces the squares.
- Settings, Command wave: LINES (the lines light up), TRIANGLES (the lines, and a faint light in the triangles) or OFF. TRIANGLES is the default; if the wave was off, it stays off.
- The wave is played by Core Animation, outside the app's main thread.

## 1.0.1 — 2026-12-25
- Smoother animations: the page transition, the trip of a menu cell to its page, the opening IRIS and the packets of the maps are now played by Core Animation, outside the app's main thread. A page that takes time to build no longer makes them stutter.
- The hexagon background is painted once and shared by the pages, instead of once per page.
- The menu only redraws the cells that changed when the PC is read again, every 4 s.
- Launch screen: plain black, no more black block on the hexagons.
- Bottom bar of the menu: black, and down to the bottom of the screen.

## 1.0.0 — 2026-12-24
The iPhone app has the screens of Android 1.7.0. Same code as 0.8.0.
- Left out on purpose: alerts, the Battery settings link, the Screens page, the choice of app icon, sending a file from the phone to the PC, and searching for the server on the local network.

## 0.8.0 — 2026-12-24
Last step of the iPhone plan: the comparison with Android 1.7.0.
- The select sound plays only when a command runs, no longer when you pick a command, a file or a tab.
- The big icon in the centre hexagon is 20% smaller: 128 points instead of 160.
- Settings: the panel stays open behind Hold to run and Face ID lock, and is there when you go back.
- Settings: sliding a finger up over the title weight scrolls the panel instead of changing the weight.
- Sounds off also turns off the vibrations that go with the sounds.
- Smoother opening of the unlock page: iOS is asked whether the iPhone has a passcode away from the screen thread, and the page asks the server for news only once it is open.
- Smoother page transitions: the outline of the growing hexagon is only painted inside the screen, and a tap no longer starts the vibration engine again.

## 0.7.0 — 2026-12-24
Step 5 of the iPhone plan, second part. The screens are those of Android 1.7.0.
- Agent map, \\LOGS: the last 50 commands sent from this phone, to every PC, with the PC and the error code.
- Settings, a tap on the server: sounds, opening animation (IRIS, WAVE or OFF), command wave, title font (PIXEL, PLEX, INTER, ALBERT) and its weight.
- Hold to run: choose the commands you hold 0.5 s.
- Face ID lock: choose the PCs that ask for Face ID at UNLOCK. Turning it off asks for Face ID once.
- Opening animation: WAVE, a wave of cyan hexagons, is now drawn.

## 0.6.0 — 2026-12-24
Step 5 of the iPhone plan, first part. The screens are those of Android 1.7.0.
- Routines: tap one in the menu to open its page, tap the hexagon to run its steps one after the other. If a step is held, or if the routine was changed outside this phone, hold the hexagon 0.5 s. Leaving the page stops the steps that have not started.
- Routine editor: name, steps (add, move, remove), stop at the first failure, wait 2 s between steps, delete. Closing with unsaved changes asks for a second tap.

## 0.5.0 — 2026-12-24
Step 4 of the iPhone plan, second part. The screens are those of Android 1.7.0.
- EAVESDROP: now in the menu. Plays the PC microphone live, even with the silent switch on. A tap on the hexagon stops it.
- PROFILER: live CPU, RAM, network and temperature gauges, then the profile of the PC. The \\LOGS page shows its last 7 days.
- DISCOVER: the map of the local network and its list, which folds.
- SMAP: the number of open ports, the often attacked ones first in red.
- TRACEROUTE: one line per hop with its time, the biggest jump in red.

## 0.4.0 — 2026-12-24
Step 4 of the iPhone plan, first part. The screens are those of Android 1.7.0.
- PROCESSES: the open programs, grouped by name, sorted by CPU or RAM with a tap on the column. The list refreshes every 3 s, FREEZE stops it. Tap a program for its facts, hold KILL 0.5 s to close it.
- SHELL: a MODE rail on the command page, RUN or CONSOLE. The console keeps its folder and its history as long as the app runs.
- iOS no longer changes the quotes and dashes typed in a command field.

## 0.3.1 — 2026-12-24
- Smoother animations: a page is drawn before its transition starts, sounds and vibrations no longer hold up the screen, open pages are not rebuilt at each transition, and the map only redraws its moving packets.
- The screen inverts for at least 0.12 s under a tap on a command, even a very quick one.
- The big icon of a command page has the size it has on Android: 160 points instead of 176.

## 0.3.0 — 2026-12-24
Step 3 of the iPhone plan: files and screenshots. The screens are those of Android 1.7.0.
- FILES: folders with their path, shortcuts, sections and types. Tap a file to choose it, tap its box to tick it. The action hexagon opens it, transfers it, renames it, or moves it to the Recycle Bin when held 0.5 s. Search, refresh, and back goes up one folder.
- Text files open with numbered lines, images in full screen: pinch, drag, double tap.
- TRANSFER: the files arrive one after the other in the Nexus folder of the Files app (On My iPhone), without replacing another file. Files that failed can be tried again. The screen stays on during a transfer. As on Android, only from the PC to the phone.
- SCREENSHOT opens its own page: tap the picture to zoom, SAVE adds it to Photos. The picture in the Panel opens and is saved too.
- Files and Screenshot open their page by themselves; RESULT IN on the command page keeps them in the Panel.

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
