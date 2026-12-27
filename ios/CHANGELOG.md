# Changelog — Nexus iPhone app

## 1.16.0 — 2026-12-27
Mockup: `2-files-crossings-v2.png`, E (`nexus/maquettes-files-hex/`).
- **FILES: three small hexagons on the crossings of the background** replace the big one: transfer, rename, delete. The list shows about 3 more files while one is chosen.
- **Tap a chosen file again to open it.** Before, that second tap unselected it: now a tap on the background does, and the ticks stay.
- Delete is still held 0.5 s: its own hexagon fills with red, and the files that will go turn red.

## 1.15.0 — 2026-12-26
Mockup: `4-core-turn-v1.mp4` (`nexus/maquettes-menu/`).
- **CORE turns under the finger.** Drag the ring: every command moves along it, with a tick at each place. Let go and it settles on the nearest place; flick it and it spins on, then stops on a place.
- The seventh and eighth commands turn with the others. From the ninth, they stay below.
- On the ring, a swipe turns it instead of changing tab: tap the tab, or swipe above or below the ring.
- Turning does not change the sorted order. Sorting puts the ring back to its first place.

## 1.14.0 — 2026-12-26
Mockups: `2-core-and-setting-v1.png` and `3-strips-v1.png` (`nexus/maquettes-menu/`).
- **SETTINGS › Menu layout: GRID | CORE | STRIPS**, for every PC and every tab, ROUTINES too. GRID is the menu as it was, and stays the default.
- **CORE**: the icon of the category in the center, its commands on the corners of the big hexagon. From the seventh, they go on down the background, then the page scrolls.
- **STRIPS**: one row per command, with its name in large and what it does. The second line also says which ones run at once, the time of a command that runs, and the number of steps of a routine.
- The order you sorted is the same in the three layouts, and sorting works in each.

## 1.13.0 — 2026-12-26
Needs server 1.11.0 and agent 1.12.0; with an older agent, SHELL stays as it was. Mockup: `1-shell-live-v1.png` (`nexus/maquettes-shell-live/`).
- **SHELL console: the output shows while the command runs**, with the time counting under it. If you stop the command or it fails, what had arrived stays.
- **CMD | POWERSHELL**, in the console and in RUN. It is one choice for both, remembered. In the console, the folder and the history stay when you switch.
- A command can run for 10 minutes instead of 1. The red stop ends it at any time.
- A long output shows its last 200 lines instead of its first ones, and a progress bar shows only its last state.

## 1.12.0 — 2026-12-26
Mockup: `media-wave-v1.mp4`, A and B (`nexus/maquettes-media-wave/`).
- MEDIA: PREVIOUS, PLAY_PAUSE, NEXT and MUTE now send the command wave from their hexagon in the menu, behind the text. It follows SETTINGS › Command wave (LINES, TRIANGLES or OFF), like the other commands. The cyan check stays. A new tap restarts the wave.

## 1.11.2 — 2026-12-26
- PC offline: the red lightning no longer disappears after a tap. It blinks once, then stays.
- PC offline: the lightning now also shows when the PC leaves while a result is on the page (after SHUT_DOWN, for example). Before, it waited for a tap.
- After a command or an UNLOCK that fails, the app checks at once if the PC is still there, instead of up to 4 s later.

## 1.11.1 — 2026-12-26
- The app no longer crashes after ABORT or KILL. The red diamond could disappear while the finger was still on it, and the app then read the position of a button that was gone. DELETE and TRUST use the same button.

## 1.11.0 — 2026-12-26
ABORT needs server 1.8.0 and agent 1.9.0; with an older agent the button does not show. Mockups: `1-abort-v1.png` (`nexus/maquettes-abort/`), `9-icons-same-size.png` (`nexus/maquettes-jammer/`), `transfer-arrows-v2.mp4` (`nexus/maquettes-transfer/arrows/`), `opening-wave-v2.mp4`, choice A (`nexus/maquettes-opening-wave/`).
- **ABORT: stop a command that is still running.** After 1 s, a red diamond comes with the timer bar on every command page. Hold it 0.5 s and the PC really stops the command. If it was too late, or if the command cannot be cut, the page shows its real result. For UPDATE, it only works during the download.
- In the SHELL console, the send button turns into a red stop after 1 s: one tap closes the program and everything it started.
- An aborted command is not a failure: no red, no sound, STOP in LOGS.
- **CIPHER is now SEC_CHAT, in NETWORK**, after SMAP.
- SEC_CHAT no longer opens after you leave its page while the line was opening, and closing LINE CUT no longer opens the chat again.
- The SHELL and SEC_CHAT icons are solid: the lines of the hexagon no longer show through them.
- KILL, ABORT, DELETE (routine) and TRUST: the hold is now meant to start the moment the finger lands. iOS could keep the touch for a moment first, most of all in PROCESSES since its pages slide sideways.
- JAMMER shows the X eyes in the menu, like its BLACKOUT mode. The icon no longer changes when the page opens.
- The screen has the same size and the same stand in the three JAMMER icons.
- TRANSFER: the bottom arrow moves by 3 pixels instead of 1.
- WAVE is faster (0.75 s) and no longer opens a circle in the black: each hexagon lights up, and the menu fades in inside it, over the previous page.

## 1.10.0 — 2026-12-26
Needs server 1.7.0 and agent 1.8.0. With an older one, nothing changes. Mockups: `2-phone-v2.png` and `6-icon-v3.png`, choice K (`nexus/maquettes-chat/`).
- **CIPHER, in INTEL: a chat with the person at the PC.** A window opens on the PC as soon as you open the line, with nothing to accept there. Hold a message to copy it.
- Messages are encrypted from end to end: the server passes them along without being able to read or change them. Nothing is stored. When either side cuts the line, the keys and the messages are gone on both.
- Leaving the page keeps the line open: the menu shows its time, or the number of new messages. The red hexagon cuts it. The line is also cut when the app stays in the background for 2 minutes.
- The iPhone remembers the key of each PC. If it changes, the chat does not open until you hold TRUST.

## 1.9.4 — 2026-12-26
Mockups: `1-title-v1.png`, choice B, and `2-title-v1.png` (`nexus/maquettes-titles/`).
- **New titles.** Every white label has two grey bars on the left and a cut corner at the bottom right: page titles, which still fill the line, and in a smaller size the section labels and the names under the hexagons (menu, Agent map, SMAP).

## 1.9.3 — 2026-12-26
- Fixed: TRIANGLES showed the whole menu at once, under the flashing triangles. The menu now shows only behind the triangles that have passed.

## 1.9.2 — 2026-12-25
Mockup: `opening-wave-v1.mp4` (`nexus/maquettes-opening-wave/`), choice C added next to WAVE.
- **New opening animation: TRIANGLES.** The triangles of the background flash white, then cyan, from the center out, and the menu shows behind them. SETTINGS › Opening animation is now IRIS | WAVE | TRIANGLES | OFF.
- WAVE is slower: 1.1 s at a steady speed instead of 0.66 s, most of it over in the first 0.3 s.
- Fixed: with WAVE chosen, opening a PC that was still unlocked, or unlocking after the session expired under a page, showed a growing or shrinking hexagon that looked like IRIS. The chosen wave now plays there too. A tap still skips it.

## 1.9.1 — 2026-12-25
- SHELL, RUN mode: the field no longer fills itself with `8 characters` (or another number). The server keeps only the length of a shell command, and the app put that text back as if you had typed it.

## 1.9.0 — 2026-12-25
Needs server 1.6.0 and agent 1.7.0. With an older agent, a PC has neither BLIND nor BSOD. Mockups: `6-jammer-v5.png` and `7-modes-v2.png` (`nexus/maquettes-jammer/`).
- **JAMMER, in POWER.** It covers every screen of the PC with one of three modes: BLACKOUT (all black), BSOD (a fake crash) or UPDATE (a fake Windows update that never ends). It replaces BLIND and BSOD. The app remembers the last mode.
- Hold to start, tap to stop. It stays until you stop it, or for 5 to 180 minutes with TIMER. The page shows the mode, the time and the number of screens. If the PC loses the server, it stops after 2 minutes.
- **Modes look the same everywhere**: a MODE rail at the top of the page for JAMMER, SHELL, SCREAMER, CLIPBOARD and file transfers.
- **Swipe through the modes.** Left or right changes the mode first, then the command.
- Each JAMMER mode has its own icon. SHELL shows `>` for RUN and the terminal for CONSOLE.

## 1.8.0 — 2026-12-25
Needs server 1.5.0 and agent 1.6.0. With an older one, nothing changes. Mockup: `nexus/maquettes-update/`, icon 1.
- **UPDATE: you choose when an agent updates.** When the server has a newer agent than a PC, the Agent map marks that PC with a white edge, a small crowned skull and `update 1.6.0`. A white square marks the POWER tab.
- UPDATE shows in POWER only while an update waits. Hold it: the PC downloads the version shown, checks its signature and restarts the agent. Windows does not restart.
- The page says which version came back: `UPDATED`, or `UPDATE FAILED` when the PC went back to the old one. Hold again to retry.
- Not a notification on the lock screen: the mark shows when you open the app.

## 1.7.0 — 2026-12-25
Mockup: `nexus/maquettes-views/`, choice A.
- **Agent map and PROFILER: swipe left or right to change page.** The page follows the finger, and so does the white block of the rail. Let go before half way and it comes back.
- A tap on the rail slides the pages too, in 0.24 s, instead of changing at once.
- Agent map: the rail is now MAP | SETTINGS | LOGS. With many PCs, the names above the logs scroll sideways: LOGS is last, so no page is hidden behind them.
- Each page keeps its place in its list when you come back to it.

## 1.6.0 — 2026-12-25
Needs server 1.4.0 and agent 1.4.0. With an older one, LAUNCH stays one hexagon per app of `config.json`. Mockups: `nexus/maquettes-launch/`.
- **LAUNCH: every app of the PC.** One hexagon in INTEL opens the list of the Start menu. Type a few letters to filter, tap an app to start it. The list stays open, and the last three are on top.
- Type a program name, like `calc.exe`, to run it even if it is not in the list. Only a name: no folder, no options.
- Routines: the LAUNCH step opens the same list.
- LAUNCH left the Hold to run settings: a tap starts the app.
- New icons, solid and meaner: NETWORK and MEDIA tabs, PROFILER, EAVESDROP, SHELL, SCREENSHOT, LAUNCH, WHISPER, OPEN_URL, BSOD, BLIND and MUTE (drawn by Antoine). Mockups: `nexus/maquettes-dedsec/`.
- PC offline: the main hexagon is clear, with the SHUT_DOWN lightning in red instead of a black cross on red. Tap it to check again right away: the icon glitches, then the page comes back, or you hear the failure sound and read STILL OFFLINE. Same thing on the unlock page and on a command page.

## 1.5.4 — 2026-12-25
- UNLOCK is a tap, so the hexagon no longer fills. After Face ID, the white triangle turns while the PC answers, as for a command. After 1 s, the loading bar shows under UNLOCK.
- The menu opens as soon as the PC says yes: no more minimum wait, and the check shows for 0.4 s instead of 0.75 s.
- The rising sound and vibration are gone from UNLOCK, replaced by the sound of a sent command. Mockup: `nexus/maquettes-unlock/`.

## 1.5.3 — 2026-12-25
- Loading bar when the end is not known (DISCOVER, PROCESSES, FILES, RETRYING...): it no longer bounces back and forth. It leaves from the left, stretches, and its tail catches up at the right, once every three turns of the hexagon.

## 1.5.2 — 2026-12-25
- PROCESSES and FILES: the row you choose moves to the middle of the list. In PROCESSES it stays there when its rank changes, until you scroll. Ticking more files does not move the list more than needed.
- PROCESSES: FREEZE / RESUME no longer moves.
- KILL (and ABORT) react as soon as the finger lands: a touch that iOS reported slightly moved was ignored, and KILL redrew the whole process list first.

## 1.5.1 — 2026-12-25
- TRANSFER: DOWNLOADING... is bigger, the loading bar sits lower under the hexagon, and the arrows move in step with the white triangle.
- PROCESSES: KILL fills two triangles of the hexagon background, at the bottom of the screen. Its hint moved above it, under the facts.

## 1.5.0 — 2026-12-25
Update the server to 1.3.0 first: the PRANK tab comes from it. Mockups: `nexus/maquettes-categories/`.
- **New PRANK tab**: WHISPER, OPEN_URL, BSOD and SCREAMER. A menu you sorted keeps its order; the four commands move to PRANK, except those you had already put in another tab.
- **PROCESSES is a page of PROFILER**: LIVE | PROCESSES | LOGS. The list takes the whole height; the facts and KILL only show once a program is chosen, and the hold bar takes the place of the facts. If results open in the PANEL, PROCESSES keeps its place in the menu.
- **LOGS left the bottom bar**, still six tabs. The LOGS page of the Agent map has a rail to show one PC only, with its own last 50 commands.
- The close hexagon is red again.
- SETTINGS and LOGS scroll inside the same frame as SHELL.
- Agent map: the rail sits lower, clear of the block above it.
- Command wave: it now visibly starts from the main hexagon. Its edge lights up first, then the light leaves from it. The wave also waits until the screen is no longer inverted. It lasts 0.82 s instead of 0.74 s.
- FILES: the list and the heights of its rows always come from the same folder. Drawn from two different ones, the app could have closed. Never seen, found while reading the code.
- BLACKOUT is now called BLIND (needs server 1.3.0; an older one still shows BLACKOUT in the menu).
- New icons: POWER tab (thinner), BLIND, SMAP, DISCOVER, PING and the PRANK tab. Mockup: `nexus/maquettes-icones/icons-v2/`.

## 1.4.0 — 2026-12-25
Needs server 1.2.0 and agent 1.3.0. With an older one, files stay limited to 100 MB.
- **TRANSFER: files up to 1 GB**, instead of 100 MB.
- iOS now downloads the file by itself: it keeps coming when you leave the app or lock the iPhone, and resumes after a network cut. The next file of the list is asked for when iOS wakes the app up, which can take a moment; with the app open it is immediate.
- A file that finished while the app was closed is still saved in Files/Nexus.
- Before each file, the app checks that there is enough space on the iPhone (`no space`).
- Closing the TRANSFER page, or swiping the app away, still stops the transfer.
- **Sort the menu**: the hexagon at the end of the title of a command tab. Drag a command where you want it; hold it over another tab to move it there. The check mark ends, `RESET ALL` brings back the normal order. Mockup: `nexus/maquettes-sort/`.
- The order is kept on this iPhone, the same for every PC. Pages and swiping follow it (`\\INTEL\BSOD`). A command added later goes to the end of its own tab.

## 1.3.0 — 2026-12-25
Code review: no screen changes.
- Fixed: lock the phone during a long command, and the app could say it failed although the PC had finished. The time the app is suspended no longer counts, and it asks once more before giving up.
- Fixed: on a slow server, a late answer could replace a newer state of the PC (BSOD, BLACKOUT, timer, what is playing, online or not). One read at a time, and an outdated answer is dropped.
- Fixed: after EAVESDROP, the music of another app can resume.
- Fixed: the console history is erased with the pairing, not only when the app quits.
- Smoother: screenshots and text files are read outside the app's main thread, and the rows of FILES are measured once per folder instead of on every frame. The logs reuse their date formats.
- Every push now runs the unit tests in the simulator, after building the app.

## 1.2.0 — 2026-12-25
UX review. Mockups in the Nexus project files: `nexus/maquettes-review/`.
- UNLOCK, PAIR, SAVE, ADD and EDIT change and vibrate as soon as your finger lands. They still run when it lifts: slide off to cancel.
- Unlock: cancelling Face ID quietly goes back to LOCKED, without the red text and the failure sound. The status says FACE ID while iOS asks. After 1 s without an answer from the PC, the loader and "waiting for" take the place of "breaching · 100 %".
- A PC you used less than 5 min ago opens straight on its menu from the Agent map, without Face ID. The server keeps the same 5 min limit as before. Closing the app forgets it, and a PC set to lock again asks at once.
- Opening animation: IRIS or WAVE starts straight away. The typed lines are gone.
- Media: Previous, Play / Pause, Next and Mute run with one tap in the menu, then show a check. Their edge is brighter. Hold one to open its page. If the command is set to Hold to run, a tap opens its page as before.
- Agent map: SETTINGS is now in the rail, next to MAP and LOGS. A tap on the server only shows this phone and Forget this pairing.
- "Show results in SCREEN | PANEL" and "Open the panel by itself" are now in SETTINGS, once for every command, instead of on each command page. The choices made per command are not kept.
- White labels are titles only. What you tap (SEARCH, REFRESH, ADD STEP, DELETE, UP, DOWN, REMOVE, PASTE, FREEZE) is an outlined button that fills and vibrates under your finger.
- Bigger text in the rails and the check boxes, darker category in the page titles.
- Check boxes: a check mark when on, empty when off. The close hexagon is black with a grey edge: red is for danger. The current level of the volume is grey.
- Fixed: RENAME in Files left the action hexagon over the keyboard.
- Fixed: "type message first" stayed red once you had typed.
- Fixed: an offline PC said "unlocks when it comes back". It never unlocks by itself: UNLOCK shows when it is back.
- LOGS only shows what you asked for, with server 1.1.1.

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
