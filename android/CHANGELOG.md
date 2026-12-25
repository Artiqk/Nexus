# Changelog — Nexus Android app

## 1.7.1 — 2026-12-25
- SHELL, RUN mode: the field no longer fills itself with `8 characters` (or another number). The server keeps only the length of a shell command, and the app put that text back as if you had typed it.

## 1.7.0 — 2026-12-23
Mockups in the Nexus project files: `selection-v9.png` and `transfer-list-v1.png`, choice A (`nexus/maquettes-files/`).
- FILES: tapping a file and ticking its box are two different things again. The file you tap turns white, one at a time: open and rename use it, even when other files are ticked. The ticked files are the ones to transfer and delete. With nothing ticked, all four actions use the white file.
- While you hold the bin, the files that will be deleted turn red.
- The number beside the arrows and the bin is the number of ticked files. It shows from one tick.
- TRANSFER: every file is in a list under the hexagon, with a check when it is saved. The current file has its own bar, and the bar above the list is for the whole transfer. The list follows the current file until you scroll it.
- TRANSFER: the page stays open at the end. A file that failed is red with the reason, and a tap on the hexagon retries only the failed ones.

## 1.6.0 — 2026-12-23
Mockup in the Nexus project files: `transfer-stripes-v6.png` (`nexus/maquettes-files/`).
- TRANSFER: while the files arrive, the top says DOWNLOADING... in place of TRANSFERRING. The word and the arrows sit on a still block of dark grey pixel slashes. The word shrinks to stay on one line on a narrow phone.
- The line with the count and total size under it is gone. The count and the size of the current file are still under the hex.

## 1.5.2 — 2026-12-23
- Fixed: holding a command (or ABORT, or a routine) now fills the hexagon to its last triangle before the command leaves. The hold is still 0.5 s.

## 1.5.1 — 2026-12-23
- Build: the app can be signed with a permanent key, described in the Gradle settings of the PC and never in the repository (`android/README.md`). Without it, nothing changes. The app itself is the same as 1.5.0.
- Going from the debug key to the permanent one means uninstalling the app once, then pairing the phone and approving it on each PC again.

## 1.5.0 — 2026-12-23
Mockups in the Nexus project files: `selection-v8.png`, `selection-v8.mp4` and `transfer-ab-v1.mp4`, choice A (`nexus/maquettes-files/`).
- FILES: tapping a file and ticking its box are now the same thing. A selected file is shown in black on white. Tap it again to unselect it.
- The actions are in one hexagon at the bottom: open, rename, transfer and delete, icons only. It grows when a file is selected and the list scrolls to keep that file visible. With nothing selected, the list takes the full height.
- With several files, transfer and delete show how many. Open and rename are grey: they work on one file. A file too big to transfer can now be selected, to open, rename or delete it.
- Delete is still held 0.5 s: the hexagon fills red.
- TRANSFER left the toolbar. Its page starts the download at once, without a second tap.
- SHORTCUTS and USER FOLDER are small grey labels with a line. They no longer look like buttons.
- The background no longer moves when FILES opens.

## 1.4.0 — 2026-12-23
Mockup in the Nexus project files: `signed-v1.png` (`nexus/maquettes-signed/`). Needs server 1.1.0 and agents 1.2.0: update the three together. No new pairing.
- **The phone signs every command**, with a key of its own that never leaves it. The PC only obeys phones approved on that PC, so the server can no longer send a command by itself.
- First unlock of each PC: the HACK screen shows the code of this phone, and the PC opens a window with the same code. Approve it there, within 2 minutes. The next unlocks look the same as before.
- Routines: the phone remembers the ones it saved or ran. If the server returns a different one, the page says `\\CHANGED OUTSIDE THIS PHONE`, shows the real values of the steps and must be held to run. Running it accepts the new version. Routines saved before this version show it once.
- Fixed: sending a file from the TRANSFER page crashed the app.

## 1.3.0 — 2026-12-23
Mockups in the Nexus project files: `results-v3.png` (SMAP) and `results-v6.png` (DISCOVER, choice 1), in `nexus/maquettes-results/`. DISCOVER works with an older agent; the real network mask needs agent 1.1.0.
- **SMAP** has its own page: the number of open ports in the main hex, with the share of often attacked ports in red on its edge. Below, a framed list like SHELL. Often attacked ports come first, on red labels. Tap a port to open its facts under it.
- **DISCOVER** is a map: the router in the middle, the devices around it with an icon, this PC in cyan. The list below shows the name and the full IP address. Tap a device on the map or in the list: it lights up in both, and its maker and MAC address open in the list.
- DISCOVER: tap the `\\LIST` bar or swipe it down to fold the list. The map spreads out with names and addresses. Past 10 devices around the router, the last place counts the others and opens the list.
- DISCOVER: the icon is guessed from the device name (phone, TV, printer, camera, server, router). A name it does not know gets the computer screen. New icons: printer and TV.
- DISCOVER says when a network is too big to be scanned whole, and which part was scanned.
- The backdrop does not move on either page.

## 1.2.0 — 2026-12-23
Mockup in the Nexus project files: `page-hex-v1.mp4` (`nexus/maquettes-page-hex/`), choice B.
- New page transition, the **hex zoom**, in place of the cyan scan line. The main hex grows from the centre tile past the screen, with the new page inside it (0.3 s). On back it shrinks into the centre tile, with the previous page around it (0.2 s). Same on every page. Nothing plays with Android's "remove animations".

## 1.1.2 — 2026-12-23
Mockup in the Nexus project files: `center-v1.png` (`nexus/maquettes-screenshot/`).
- Screenshot page: the picture sits halfway between the page tag and SAVE, with its facts right under it. Before, it stayed at the top with a hole above SAVE. A picture too tall for the space moves down only as far as it fits.

## 1.1.1 — 2026-12-23
Mockup in the Nexus project files: `volume-fixed-grid-v1.png` (`nexus/maquettes-volume/`).
- Fixed: the background moved when opening Volume, and when ticking the timer on Sleep, Restart and Shut down. The hexagon stays on the centre tile. The slider sits higher: the number on the left of the hexagon's tip, `now 35%` or the `\\TIMER` box on the right.

## 1.1.0 — 2026-12-23
Mockup in the Nexus project files: `agent-name-v1.png` (`nexus/maquettes-agent-name/`), choice A.
- The PC name at the top of every screen is now a small line in spaced capitals with a square bullet, right above the page tag. The status is on the same line, at the right. Offline or server unreachable: the bullet and the status are red.
- The command counter (`08/24`) follows the status. The red close hexagon sits at the right of the page tag.
- The Agent map and the pairing screen use the same line with `NEXUS`. The Agent map shows the PCs online first.
- DISCOVER no longer shows the subnet in its header. TRACEROUTE shows the target last.

## 1.0.0 — 2026-12-22
First stable version. Needs server 0.24.0 or later. No new pairing if the phone was paired with app 0.34.0 or later.
- Logs tab of the Agent map: an error replaces `loading…` when the server cannot be reached.

## 0.41.1 — 2026-12-22
Mockup in the Nexus project files: `tick-area-v1.png` (`nexus/maquettes-files/`).
- FILES: the box is easier to tick. The tap area takes the full row height, from the left edge of the row to the end of the type tag. The name and the rest of the row still choose the file. Same look.

## 0.41.0 — 2026-12-22
Mockup in the Nexus project files: `fonts-v8.png` (`nexus/maquettes-fonts/`).
- **Title font** has four choices on its own line: PIXEL (default), PLEX, INTER and ALBERT. PLEX is the old SANS; your choice is kept. INTER is Inter Display, ALBERT is Albert Sans.
- **Title weight** goes from 100 to 900 with INTER and ALBERT, 100 to 700 with PLEX. The weight is shared: 900 shows as 700 on PLEX.
- The HACK diamond now says **UNLOCK**, with an edge along its two bottom sides. The hint, the fingerprint prompt and the settings say unlock too.
- With the lock off for a PC, the tag says `\\SECURITY DISABLED` instead of `\\LOCK OFF`.

## 0.40.1 — 2026-12-22
- No more automatic capitals when you type in a command field, SHELL included. The pairing code keeps its capitals.

## 0.40.0 — 2026-12-22
Mockup in the Nexus project files: `fonts-v6.png` (`nexus/maquettes-fonts/`).
- New option **Title weight** under Title font, when it is on SANS: a slider from 100 to 700, step 100. It starts at 600, the weight used until now. The number shows the new weight while you drag; the screen redraws when you let go.
- Changing the title font or weight keeps the scroll position of the settings.

## 0.39.2 — 2026-12-22
Mockup in the Nexus project files: `granted-v2.png` and `granted-v2.mp4` (`nexus/maquettes-granted/`).
- HACK: the last triangle of the hex is visible. The full white hex stays 0.15 s before the cyan check; before, both came at the same instant.
- HACK: the text that typed itself after ACCESS GRANTED is gone. The menu opens 0.75 s after the check, without waiting for the PC. The user, IP address and uptime are in the Profiler.

## 0.39.1 — 2026-12-22
- Fixed: going back to a command that still runs no longer replays the wave. It plays only when the command is sent.

## 0.39.0 — 2026-12-22
Mockup in the Nexus project files: `tap-lock-v1.png` (`nexus/maquettes-lock/`). The lock setting needs server 0.24.0. No new pairing.
- **HACK is a tap.** Android asks for your fingerprint or PIN at once, then the hex fills by itself in 0.5 s with the same sound while the server checks the phone. Cyan check, facts and menu as before. If the server is slower, the full hex waits for it.
- New option **Fingerprint lock** behind the gear on the Agent map: one OFF | ON rail per PC, ON by default. Turning it off needs your fingerprint or PIN; turning it back on does not. It applies to this phone only.
- With the lock off, HACK says `\\LOCK OFF` and enters without asking, and the PC does not lock again after 5 minutes. Anyone who holds the unlocked phone can control that PC.

## 0.38.0 — 2026-12-22
Mockup in the Nexus project files: `running-v1.png` (`nexus/maquettes-running/`).
- Leaving a command that still runs: its menu hex gets the cyan edge and shows the elapsed time. Open it again to find its loader where it was. Several commands can run at once.
- When it ends, nothing opens by itself any more. A cyan `DONE` or red `FAILED` mark stays on its menu hex until you open it, and a short message shows if that hex is not on screen. The tab keeps a small square, red if a command failed.
- Tapping the marked hex shows the saved result, without running the command again.
- Fixed: opening another command dropped the result of the one still running.
- The marks last as long as the app runs, also when you go to another PC. Blackout, BSOD and the power timer get no mark: their cyan hex already shows the state.

## 0.37.0 — 2026-12-22
Mockup in the Nexus project files: `option-buttons-v1.png` (`nexus/maquettes-vague/`), choice A.
- Options behind the gear follow the UI conventions: Sounds, Alerts and Command wave are OFF | ON rails instead of buttons. Tap the side you want. Like every rail: a light tick, no sound.
- Opening animation is a three-way rail: IRIS | WAVE | OFF.

## 0.36.0 — 2026-12-22
Mockups in the Nexus project files: `shell-send-v2.png` to `shell-send-v4.png` (`nexus/maquettes-shell/`).
- Console: a send hexagon at the right of the chips. A command can be sent without the keyboard. White when there is a command to send, grey outline when the line is empty or a command is running. Enter still works.
- Console: you type inside the terminal, after the path, under the last result. The prompt bar at the bottom is gone. Tap anywhere in the terminal to type. The line hides while a command runs.
- Console: past commands show the folder they ran in.
- Console: the terminal lets the backdrop show through, with light scan lines and a thin grey frame.
Mockup in the Nexus project files: `wave-toggle-v1.png` (`nexus/maquettes-vague/`).
- New option **Command wave** behind the gear on the Agent map: ON (default) or OFF. OFF removes the wave of squares around the main hex while a command, a routine or a transfer runs. The loader, the timer bar and the sounds stay.

## 0.35.1 — 2026-12-22
- Removed SELECT sound in agent selection menu. Replaced it with small tap haptic vibration feedback.

## 0.35.0 — 2026-12-22
Mockup in the Nexus project files: `fonts-v4.png` (`nexus/maquettes-fonts/`).
- New option **Title font** behind the gear on the Agent map: PIXEL (default) or SANS. SANS draws titles, tags, tab names and diamond words in IBM Plex Sans SemiBold. Text, data and icons do not change.
- The font file is IBM Plex Sans scaled to the size of the pixel font, so the layout stays the same. It is named `nexus_title` because its licence reserves the name "Plex" for the original.

## 0.34.2 — 2026-12-22
Mockup in the Nexus project files: `node-only-v1.png` (`nexus/maquettes-logo/node-only/`).
- **NODE** is now the only app icon. The `\\N` icon and the App icon option are gone.
- The launcher opens `BootActivity` directly; the two `activity-alias` entries are removed. A shortcut pinned on the home screen can disappear once after the update: pin it again from the app drawer.

## 0.34.1 — 2026-12-22
- Agent map: tapping a PC or the server plays the launch sound. It was silent. Menu taps stay silent.

## 0.34.0 — 2026-12-22
Needs server 0.22.0. **Pair the phone again once after the update**: the app opens the pairing screen by itself. The phone needs a screen lock.
Mockups in the Nexus project files: `hack-v1.png`, `hack-lock-v1.png` and `typing-v1.mp4` (`nexus/maquettes-hack/`), `pairing-v1.png` (`nexus/maquettes-pairing/`).
- **HACK is a real lock.** After the hold, Android asks for your fingerprint or the phone's PIN, and the server opens that PC to this phone. Until then the server refuses every command, whatever the app does. Opening the app and the Agent map ask for nothing.
- After 5 minutes without a command, or a server restart, the PC locks again: the next command opens the HACK screen (`\\SESSION EXPIRED`), then gives back the page you were on. Send the command again. Back goes to the Agent map.
- HACK screen: standard header and `\\TARGET` tag, status tag and hint under the diamond. Offline or server unreachable: red hex with the X, and no diamond. Sliding off or letting go returns to `\\LOCKED`.
- The PC's user, session, IP address and uptime only show once unlocked. They type themselves above the hex, then the menu opens (after 2 s at most if the PC is slow).
- New pairing screen, following the UI conventions. It finds the server on the local network by itself (2 s at most); "Other address" opens the typed field. The dash of the code types itself, and PAIR is a diamond, grey until there is a server and a full code. Nothing is sent before PAIR. The dashboard shows the address to compare.
- `http://` outside the local network is refused on the pairing screen too.
- Removed: the last code of the old ADV HACK screen.

## 0.33.0 — 2026-12-22
Security fixes (mockup `security-v1.png` in the Nexus project files, `nexus/maquettes-security/`). Needs server 0.20.0.
- "Forget this pairing" cancels the phone's access on the server, then deletes the token. If the server cannot be reached, the app says that the access is not cancelled and offers Retry or Forget anyway.
- `http://` is refused outside the local network, and nothing is sent there (it was only a warning). Still allowed: `localhost`, private addresses, names ending in `.local`, `.lan` or `.home.arpa`, and names without a dot. **A phone paired over `http://` on the internet stops connecting:** give the server `https://`, then pair again.
- Alerts: a notification when a new phone or PC is paired. Only when Alerts is on.

## 0.32.2 — 2026-12-22
- Command page: if the PC stops offering the open command, the app cancels any hold and goes back to the menu. It used to switch to the first command, which a tap or a hold in progress could run.

## 0.32.1 — 2026-12-22
Nine bugs from the 21 December audit.
- Files: if the list reloads while you hold DELETE, the hold is cancelled. It could send the ticked files to the Recycle Bin instead of the selected one. Opening a folder while files are being deleted no longer changes which folder they are deleted from.
- Command page: typing no longer loses focus every 4 seconds.
- Command page: held commands work with Android's "remove animations" on.
- Menu: it follows the PC's command and app list while it is open. A hexagon could open another command.
- Processes: no more crash when the program closes by itself while you hold KILL; the hold is cancelled.
- Processes: `■ STALE` in red replaces `● LIVE` when a refresh fails. The list keeps retrying, also after a failed first load.
- Console: a command that ends after you left the page shows its answer when you come back, instead of `running…`.
- Logs tab: an error replaces `loading…` when the server cannot be reached.
- Alerts: the option goes back to OFF when notifications are refused, and shows OFF when they are blocked in Android settings.

## 0.32.0 — 2026-12-22
Mockup `ui-fixes-v1.png` in the Nexus project files (`nexus/maquettes-coherence/`).
- One header on every result screen: PC name, a grey line of facts, then the path tag (`\\NETWORK\DISCOVER`). Red on that line now only means offline or server unreachable, on the menu and the HACK screen too. The line above an opened file or picture is grey.
- Hold to run and the pairing screen get a tag as title.
- Processes gets the close hex.
- Timer bar after 1 s when a result screen loads by itself, on slow folders and searches in Files, and on SHOT (Screens).
- Holding KILL, DELETE, ABORT, HACK or a red button of the panel: sliding off cancels, even if the finger comes back. The % of a hold is red, like its bar.
- Settings are all behind the gear on the PC list, which opens even when every PC is off. The menu's last tab becomes `\\LOGS`, the last commands sent to this PC. App icon is a rail.
- Launch app and Open URL are in INTEL (needs server 0.19.0).
- One format for durations: `42 s`, `3 min`, `2 h 05 min`, `1 d 4 h`. Ordinary buttons: `Save`, `Cancel`, `Rename`; capitals stay on diamonds and tags.

## 0.31.0 — 2026-12-22
- Icons redrawn: Rename (solid pencil), Blackout (crossed-out monitor), server unreachable (the white server in red, with a cross), Restart and Refresh (thicker arrows, full size), the MEDIA tab (solid play, pure white). Mockup `icons-alternatives-v1.png` in the Nexus project files (`nexus/maquettes-icones/`).
- Shut down: same bolt, bigger. The POWER tab has its own icon, a power symbol. Needs server 0.18.1; with an older server the tab keeps the bolt.
- Blackout: the icon stays the same while the screens are off; the cyan edge shows it is active.

## 0.30.1 — 2026-12-21
- Timer bar, unknown length: the cyan segment moves at constant speed instead of slowing at each end. Still 1.6 s there and back.

## 0.30.0 — 2026-12-21
- SCREAMER: a `FACE` rail under the title, HOWLER (the first face) or SMILER (the new one). The choice is remembered. Also in the panel. Needs server 0.18.0 and agent 0.17.0; HOWLER still works with an older agent. Mockup `face-switch-v1.png` in the Nexus project files (`nexus/maquettes-screamer/`).
- Routine page, editor and step picker follow the UI conventions (mockup `routine-v1.png` in the Nexus project files, `nexus/maquettes-routine/`).
- Routine page: works like a command page. The main hex sits on the centre tile, the steps are above it (they scroll), and EDIT is the diamond under it. Tap, or hold if a step is held: the hex fills red, and sliding off cancels. A long press no longer opens the editor.
- Routine page, running: the loader after 1 s, then the timer bar, step by step; the list follows the running step. Done: cyan check, `\\DONE · 4 STEPS`. Failed: red blinking icon, `\\STOPPED AT STEP 3`.
- Editor: a tool screen like Files, with the close hex. ADD STEP and DELETE are tags, SAVE is the diamond. Tap a step to get UP, DOWN and REMOVE (they replace ≡ and ×). DELETE turns the diamond red, to hold for 0.5 s (was TAP AGAIN).
- Fix: leaving the editor with unsaved changes warns first; closing again drops them.
- Step picker: menu hexes in rows of 3 on the backdrop. A step that needs a value has its own page with the ADD diamond; an output is picked, then added. Android back returns to the choices, then to the editor.

## 0.29.0 — 2026-12-21
- New POWER command SCREAMER, next to BSOD, held to run, with its own icon. Needs server 0.17.0 and agent 0.16.0. Mockups in the Nexus project files (`nexus/maquettes-screamer/`).

## 0.28.0 — 2026-12-21
- One transition for every page: the **scan**. A cyan line runs down the screen and uncovers the new page above it (0.3 s); on back it runs up and uncovers the previous page (0.2 s). It replaces Android's own transition, which changed from phone to phone. Exceptions: HACK to the menu keeps its opening animation, and Android's own screens (file picker, battery settings) keep theirs. Mockups in the Nexus project files (`nexus/maquettes-animations/`).
- Screenshot page: the picture no longer has its own scan reveal, the page scan does it.
- Menu to command page: the tapped hexagon stays white for 60 ms, then grows into the main hex while the others fade, the tabs slide out and the path tag types the command name (0.24 s in all). Back does the reverse (0.16 s).
- Files: going into a folder slides the rows left, going up slides them right, and the path tag types or erases the folder name (0.16 s).
- Processes: on each refresh or sort, the rows slide to their new place, climbing rows on top, and the chosen program stays white all the way (0.22 s).
- The panel slides down when you close it with back or a tap outside. The screenshot grows from its thumbnail to full screen and returns to it; an image opened from Files fades in. Short messages rise into place and drop out.
- Profiler gauges glide to each new reading: the bar fills square by square, the number counts, the history slides left (0.3 s).
- With Android's "remove animations", none of this plays.

## 0.27.4 — 2026-12-21
- Fix: in the menu, the slide between tabs and the scroll after a flick follow the clock, not the screen's refresh rate. On a 120 Hz phone the tab slide ran about twice as fast as on 60 Hz, and a flick stopped twice as soon.

## 0.27.3 — 2026-12-21
- Screenshot page: it gets the hexagon backdrop, lined up on the SAVE diamond. Tap (or pinch) the picture to open it full screen; zooming inside the small frame is gone (mockup `zoom-v1.png` in the Nexus project files, `nexus/maquettes-screenshot/`).
- Opened picture (screenshot page, panel, images in Files): zoom goes much closer, up to 4 phone pixels for one picture pixel (was 6 times the fitted size). Double tap fills the screen. Two fingers move the picture too, and it glides when you let go.
- Opened picture, new look (mockup `zoom-v3.png`): title, red info line and close hex like the text viewer, and the SAVE diamond instead of the square Save button. They hide as soon as you zoom in; one tap brings them back. Saved: the diamond turns to an outline and the hint says so.

## 0.27.2 — 2026-12-21
- Bottom zone of Files and Processes (mockup `delete-hold-v1.png`, option A, in `nexus/maquettes-files/`): the HACK segment bar is replaced by the timer bar without its big word: caption, thin rule, fill, time and %.
- Holding DELETE or KILL fills it in red, with `HOLD TO DELETE · name` (or `HOLD TO KILL`) as caption. The `> deleting … %` line is gone (the bar shows the %).
- Deleting fills it in cyan, file by file, with `DELETING · n/total · name`. Loading a file shows `LOADING`.

## 0.27.1 — 2026-12-21
- Transfer page runs like a command (mockup `transfer-v1.png` in the Nexus project files, `nexus/maquettes-transfer/`). Finger on the main hex: the whole screen inverts. Release: send sound and the wave beats from the hex. After 1 s the loader takes the hex and the transfer icon moves up, small (64 dp), next to `TRANSFERRING` and `n/total · total size`, in place of the bullet lines. The timer bar under the hex shows the file name (no second word), n/total · file size, time and %.
- Transfer icon fixed: the bottom arrow ends one pixel earlier, so its 1 px step no longer cuts the tip. It steps every 150 ms (was 300).
- Transfer done: the cyan check shows alone (the icon stayed on top of it).
- Close hex: its cross has the main hex proportions (0.42 of the radius, was 0.62).

## 0.27.0 — 2026-12-21
- Files redesign (mockup `files-v7.png` in the Nexus project files, `nexus/maquettes-files/`).
- Files: the PC name is the title and the path tag shows only the path (`~\DOCUMENTS\PHOTOS`). Grey parent folders in it open in one tap. Long paths become `~\…\Parent\Folder`.
- Files: SEARCH, REFRESH (reboot icon) and TRANSFER are three tags of the same width under the path tag, icon and word aligned left. REFRESH reads the folder again.
- Files: each file row has a check hex and a type tag (`PDF`, `JPG`…). Tapping the name chooses the file, tapping the check hex ticks it. Sections use `\\SHORTCUTS` and `\\USER_FOLDER` tags instead of the `////` lines.
- Files: the chosen file shows two bullet lines (type · size, modified date) with RENAME and DELETE tags, and the OPEN diamond.
- Files: with files ticked and none chosen, the diamond is DELETE n (red, held 0.5 s): every ticked file goes to the Recycle Bin, one after the other. A failed one does not stop the others; the toast names it.
- Files: going back up returns to where you were in the folder. A folder tapped while another is loading opens right after, instead of being ignored. RENAME opens the keyboard and Enter renames.
- New Transfer page: TRANSFER n (on Files, with files ticked) opens it. It looks like a command page: main hex with the transfer icon, bullet lines (files, size, Downloads/NEXUS). Tap the main hex to download the files, one after the other, with the timer bar `DOWNLOADING...` (n/total · file name, %). While it runs, the bottom arrow of the icon steps 1 px right and back every 300 ms. A failed file is skipped and named at the end; tap again to retry only those. Done: cyan check, then back to Files with the ticks cleared.
- The old TRANSFER sub-page of Files (↓ PHONE | ↑ PC) is gone. Download only for now; sending to the PC stays on the DROP command page.
- Downloads from the PC go up to 100 MB (was 25 MB). Sending to the PC stays at 25 MB.
- Close button of tool screens (Files, Transfer, Console, routines, text viewer): a small red main hex with a thin black cross, instead of the red square.

## 0.26.0 — 2026-12-21
- Screenshot gets its own result screen (opens when RESULT IN = SCREEN, also from SHOT on the Screens page). The picture fills the width inside viewfinder corners, with pinch and double tap to zoom in place. It reveals from top to bottom behind a cyan scan line (0.4 s). Two bullet lines replace the table: screens and size in pixels, then time and file size. The SAVE diamond saves it in Pictures/NEXUS, then turns to an outline and the hint says "saved". The panel is unchanged.

## 0.25.1 — 2026-12-21
- Softer sounds: all five are about 8 dB quieter, rounder (less compression, highs cut above 9 kHz, lighter saturation).
- Launch sound: the end crackle is much lighter and fades out instead of cutting.
- ACCESS GRANTED is shorter (0.17 s instead of 0.55 s) and gentle, without the crackle and the long tail.
- Generator: `gen_family_v20.js` (set b) in the Nexus project files (`nexus/maquettes-sons/v20/`).

## 0.25.0 — 2026-12-21
- New sound set, more "hacking": very high, saturated tones in two bursts, with a digital crackle. All five sounds come from one synth, so they sound like a family.
- New **launch** sound when a command is sent (it was silent) or released on its command page (it played the confirm sound): two short bursts, the second one lower, then a crackle.
- New confirm (two quick rising ticks), failure (lower, the second burst drops and breaks up), hold rise (0.5 s of ticks that climb and speed up) and ACCESS GRANTED.
- Original sounds, inspired by the genre only. Mockups, the tuning console and the generator (`gen_family_v19.js`) are in the Nexus project files (`nexus/maquettes-sons/`).

## 0.24.1 — 2026-12-21
- Fix: after picking the **NODE** icon, Android Studio and `adb` failed with `Activity class {com.nexus.mobile/com.nexus.mobile.IconDefault} does not exist`, because that launcher entry is turned off. `BootActivity` is now exported and is the fixed launch target. The new shared run configuration `android/.run/Nexus.run.xml` opens it in Android Studio. From a shell: `adb shell am start -n com.nexus.mobile/.ui.BootActivity`.

## 0.24.0 — 2026-12-21
- New opening animation from HACK to the menu. The screen goes black and four connection lines type themselves (`> handshake <pc>`, `> session key ...... ok`, `> commands mounted`, `> ready`). Then the menu is revealed in one of two ways: **Iris**, where a cyan hexagon opens from the centre, or **Wave**, where a cyan wave crosses the backdrop tiling. The menu title still decrypts and the tabs still slide up. The red and cyan glitch is gone.
- SETTINGS › Opening animation: a tap cycles through `IRIS` (default), `WAVE` and `OFF`. If the animation was turned off before, it stays off. A tap still skips the animation, and Android's "remove animations" still turns it off.
- Mockups in the Nexus project files (`nexus/maquettes-ouverture/`).

## 0.23.0 — 2026-12-21
- New app icon: `\\N` in pixel blocks inside the six corners of a hexagon, in the app palette (no more red glitch hexagon). A second icon, **NODE** (a server node linked to three PCs, one vertex cyan), can be picked instead.
- SETTINGS: new **App icon** row (`\\N` / `NODE`, with a preview). Each icon is an `activity-alias` of `BootActivity`, and only one is enabled at a time. The launcher may take a few seconds to follow, and a shortcut pinned on the home screen can disappear when the icon changes.
- SETTINGS tab cleaned up: the PC header and the "This PC" facts are gone (the Profiler shows them). The options come first, with one-line descriptions. The last 20 commands from this phone now sit under a full-width `\\LOGS` tag, in their own framed block that scrolls on its own.
- Hold to run: each command shows its icon next to its check hex.
- Mockups in the Nexus project files (`nexus/maquettes-logo/`).

## 0.22.0 — 2026-12-21
- Quieter backdrop: the grid lines, facets, hatching and scan lines are drawn at 70 % of their old intensity, so the interface reads first. Same tiling and facets; the main hex, text and state colours are unchanged, and the inverted screen too. Mockups in the Nexus project files (`nexus/maquettes-fond/`).

## 0.21.0 — 2026-12-21
- Wave on the main hex: when a command leaves (tap released, or hold complete), a wave of chalk squares (16 dp) grows from the main hex in its shape, fading as it spreads (750 ms, up to 6 tile radii). About one square in three stays lit behind it as a trail and fades over 0.5 s. While the command runs, a new wave beats every two loader turns (960 ms); the last ones finish after the result. Off when animations are off. Mockups in the Nexus project files (`nexus/maquettes-vague/`).

## 0.20.0 — 2026-12-21
- CTOS removed: the `\\CTOS` hex, its pages (NET, CITY, TRANSFER, TRACE, DESTRUCT, TRAFFIC, BLACKOUT), its two icons and the location permission are gone. The agent map shows the PCs only again, as in 0.18.3. The code is archived at commit `db316de` (the merge of PR #18), and with the mockups in the Nexus project files (`nexus/maquettes-ctos/`).

## 0.19.1 — 2026-12-21
- CTOS follows the tap rules of the command page: the finger on the main hex inverts the whole screen (black on chalk, tags, rails, captions), sliding off cancels, the confirmation sound plays on release. DESTRUCT holds the same way and fills red while inverted. CITY inverts the map and header too.
- After TRANSFER or TRACE the page shows the done flash (cyan hex, black check).
- Full screens and CITY keep the icon at the page size (it no longer shrinks while transferring).
- The keyboard no longer covers the DOMAIN, FOLDER, REVEAL or ADDRESS field.
- Breach: the main hex shows the usual loader (a white triangle going around) instead of filling up.

## 0.19.0 — 2026-12-21
- New **CTOS** page: fake hacking programs that run on the phone only. Nothing is sent to a PC and nothing real is touched; every effect is visuals, sound and vibration. Open it from the new `\\CTOS` hex on the agent map (fox icon, no link, "phone only"). It stays there even when the server is unreachable.
- Bottom rail `ZONE` NET | CITY. Hidden controls on every full screen: volume down skips to the next step, holding the top-left corner for 2 s leaves.
- NET: type a domain (kept until you change it), pick FIREWALL WEAK (30 s) or HARDENED (90 s), tap the server hex. The full-screen breach runs (scrolling hex dump, `./breach --target`, one white triangle per firewall, a hash locking letter by letter, the timer bar), then ACCESS GRANTED with the granted sound. Tap: a map of the domain's devices, laid out like the agent map with the router in the centre (random each breach: PCs, phone, NAS, printer, CCTV DVR, with fake 10.x addresses).
- Device menu: name, `\\domain\DEVICE`, bullet facts, then TRANSFER, TRACE and DESTRUCT. TRANSFER (↓ DOWNLOAD | ↑ UPLOAD, folder): fake files ticking off, cyan ring, jumping speed, done flash. TRACE (OWNER | LOCATION, reveal text): traceroute table with hops pulsing on the grid, hop 6 times out, then a red crosshair, TARGET FOUND and your text. DESTRUCT (10 S | 30 S, CRACKED | JUST KIDDING): hold to arm, then a red countdown with a strong vibration each second, ending on fake cracked glass or JUST KIDDING. A tap goes back to the device menu.
- CITY: asks for location the first time (if refused, type an address or "lat, lon" instead). Loads roads, traffic lights and buildings within 500 m from OpenStreetMap (Overpass API, the only network call CTOS makes) with the timer bar, then keeps the area on the phone; the 8 last areas are kept and the nearest one is reused without signal. TRAFFIC shows the real lights cycling red and green; tap the hex: a cyan wave takes them down, they blink amber, the edge turns cyan and the status shows the time. BLACKOUT shows warm windows; tap: the grid goes dark, tap again: power comes back from the edges inward. Swipe to switch. A faint `SIM` sits in the corner.
- New permissions: location (CITY only, asked when you first open it).

## 0.18.3 — 2026-12-21
- Eavesdrop: the waveform bars now bounce in place with the current sound instead of scrolling right-to-left. Each bar follows one slice of the live audio, redrawn every update (needs agent 0.14.3). Nothing slides, so it reads as the sound now, not its history.
- Eavesdrop: tapping the hex to stop listening flashes the bars and the hex edge white once as feedback, then closes the screen.

## 0.18.2 — 2026-12-21
- Eavesdrop: removed the REC diamond and the clip-recording feature. The screen now just listens live, with the waveform and the elapsed-time bar. Needs agent 0.14.2 and server 0.15.2.
- Eavesdrop: the waveform reacts much more to normal microphone input (agent now scales the level to a realistic full scale).

## 0.18.1 — 2026-12-21
- Eavesdrop: the command card and sheet no longer show a stray text field for the internal `save` flag. Recording is still controlled by the REC diamond on the live screen. A new `hidden` flag on parameters hides any such app-set parameter from the card and sheet.

## 0.18.0 — 2026-12-21
- New command `Eavesdrop` (Intel): live listening to the PC's microphone. Its own screen plays the audio as it arrives, with a cyan edge while active, the red LIVE light, a waveform, and the elapsed-time bar. The REC diamond records a clip to Downloads\NEXUS on the PC and turns into STOP while recording. The PC shows its own notice when listening and recording start.

## 0.17.0 — 2026-12-21
- New POWER command **BSOD** (needs agent 0.13.0): hold the hex to show a fake blue screen on the PC. While it is up, the main hex keeps a cyan edge and the timer bar shows `ON SCREEN` with the elapsed time only; a plain tap closes it. The menu hex stays cyan with `\\ON 0:42`.
- If someone closes it on the PC (Esc, Alt+F4), the page shows `\\CLOSED ON THE PC · 17:51` in red within 5 s.

## 0.16.0 — 2026-12-20
- Shell: a MODE rail under the title, RUN | CONSOLE (kept between launches). RUN works as before: type one command, hold the icon, RESULT IN and AUTO at the bottom.
- CONSOLE hides the input, RESULT IN and AUTO. A tap (or a hold) on the icon opens the console page.
- Console page: the session history, with each command, its output in grey, errors in red, and a cyan or red square for the exit code. The prompt at the bottom shows the folder, which is kept from one command to the next, so `cd` works. The chips `ipconfig`, `tasklist`, `systeminfo`, `dir` and `↑ last` fill the prompt. The session lasts as long as the app runs, one per PC. Output over 200 lines is cut. Needs agent 0.12.0 and server 0.13.0.
- New command BLACKOUT in POWER, after Lock: a plain tap toggle that puts the PC's screens to sleep, or wakes them. The status tag under the hex shows the state: \\SCREENS ON in grey, \\SCREENS OFF · 2:14 in cyan with a cyan edge that stays and a live timer bar (BLACKOUT, time since the screens went off, no fill), or \\WOKEN ON THE PC · 17:51 in red when someone touched the mouse or keyboard. While the screens are off, the state is read again every 5 s, and the BLACKOUT menu hex stays cyan with the elapsed time.
- The menu can show the power timer and Blackout in cyan at the same time.
- Agent map (the PC selection page) rebuilt with the UI conventions. It sits on the same hex grid as every other page: the server is on the centre tile, and each PC is on one of the tiles next to it, as hexagons the same size as the menu ones, with a `\\NAME` tag and a status line underneath (latency, "1 running" in cyan, or "seen 2 h ago" in red). Routes follow the grid lines without crossing the tags, and packets run along them (grey at rest, cyan while a command is running). An offline PC is a dashed ghost. Only the hexagon you touch fills white, then the HACK screen opens as before.
- Header like the command page: "Nexus", this phone and the server, and the counter of PCs online at the top right (2/3 on). `\\AGENTS` tag. The old NEXUS bar, the Network / Logs tabs and the gear are gone: MAP | LOGS is a rail at the bottom, and tapping the server opens the phone sheet (options, forget pairing).
- Server unreachable: the server alone, in red ("no answer"), with the RETRYING... timer bar (bouncing segment, time since the last answer) between it and the rail. The counter shows ?/3.

## 0.15.2 — 2026-12-20
- Timer bar no longer overlaps input fields (Traceroute, Ping, Whisper…): the field hides while the command runs, since the bar's caption already shows what was typed, and comes back with the result.

## 0.15.1 — 2026-12-20
- Timer bar: centred in the space between the main hex (or ABORT) and the rail at the bottom, instead of low on the page.
- Unknown length: the cyan segment bounces right then back left, slowing at each end, instead of jumping back to the start.
- AUTO sits on the right, its text on the same line as SCREEN and PANEL. The 08/24 counter moves to the top right, next to the PC name.

## 0.15.0 — 2026-12-20
- Rail switch: every two-option switch is now a rail, two labels over a grey line with a white block under the chosen one (chosen label white, the other grey), and a small grey caption above when it helps. Switching takes about 160 ms: the block stretches to the new side, spans both, the labels swap halfway, then the tail snaps in, with a light tick and no sound. Used for the result switch, PHONE > PC | PC > PHONE (Clipboard), ↓ PHONE | ↑ PC (Transfer) and \\LIVE | \\LOGS (Profiler).
- PAGE | DETAILS is now RESULT IN: SCREEN | PANEL. When PANEL is chosen, the AUTO check hex sits next to it (the panel slides up by itself). On commands without a result screen, AUTO DETAILS is now AUTO PANEL.
- Power timer: the time left in the hexagon is about twice as big. The timer bar shows under ABORT as a live state, COUNTDOWN with "SLEEP AT 19:56 · HOLD ABORT TO CANCEL" and the time since the timer was set (00:00:37), white line only, no fill. The same live mode is ready for Eavesdrop, BSOD and Blackout.

## 0.14.0 — 2026-12-20
- One background everywhere: the hex grid is now built around the centre of the screen, so it sits in the same place on every page (HACK, menu, commands, Files, Processes…). The main hexagon goes on the centre tile. Only when a page has no room for it there (Sleep with the timer open, for example) does it move up, with the grid following it.
- Textured grid, inspired by the reference phone screens: facets that are grey, light grey or hatched, kept discreet so the interface stays easy to read. A given tile always keeps the same facets.
- Main hexagon: plain inside (no facets or texture), with its three diagonals like the grid, a thick grey edge, and the ±30° cross always there in the same thick grey (behind the icon, while holding, while active, during a timer). The loader keeps its white triangle. When the agent drops, the black X follows the same ±30° lines.
- Timer bar for long jobs: after 1 s, a big SCANNING... / TRACING... / PINGING... / TRANSFERRING / RUNNING... with a caption (command, target, step), a line that fills in cyan (or a cyan segment sliding when the end isn't known), and the elapsed time 00:00:01.5. It replaces the small "> running 1.5 s" line on command pages. Routines show it too: RUNNING..., step 2 / 4 and the step's name, filled by steps done.
- HACK screen: the PC facts are now three bullet lines in spaced capitals (host · IP, agent · user, locked/unlocked · idle · uptime), and the hexagon sits on the centre tile.
- Tab bar: the active tab is cyan (icon, name and a thin cyan line on top) instead of a white block.
- Menu: no more "1/6" page number, the tab bar already shows where you are. The first row of hexagons snaps onto a row of the grid.
- Output: the main hexagon works now. Tapping it switches to the output with the cyan border, which is the next one after the current one, so tapping again and again cycles through them. Tapping a row only picks it (cyan border); the hexagon does the switch, like every other command. Hold to run applies too.
- Output: the page and the hex background no longer jump up when the list arrives. The last list read from the PC is shown right away and refreshed in place; the very first time, three empty rows hold the space.

## 0.13.1 — 2026-12-18
- Power timer: ABORT sits right under the hexagon, on the background grid like HACK. Holding it fills the hexagon in red, triangle by triangle, and the diamond turns to an outline.
- Previous, Play/Pause and Next have their earlier icons back.
- Profiler: the block headings are tags now, black on white with two slashes (\\LIVE, \\SYSTEM…), like the rest of the app.

## 0.13.0 — 2026-12-18
- Routines: a 6th tab, \\ROUTINES (icon B · SCRIPT; tab labels shrink a bit to fit). Each routine is a hexagon, with a HOLD tag when a step is held; \\NEW creates one.
- A routine's page: the big hexagon and its steps. Tap the icon to run (hold it 0.5 s if any step is held), long-press or EDIT to change it. Steps run one after the other; the edge fills in cyan, each row ticks off, a failure turns it red. Leaving the page stops the steps not yet sent.
- Editor: name, steps (≡ moves a step up, × removes it), + ADD STEP, "stop at the first failure", "wait 2 s between steps", DELETE (tap twice) and SAVE. A held step is outlined in red with HELD, and a red line says the whole routine is held.
- Add a step: the same icons as the menus, grouped by tab, only commands without a result page. Volume asks for a level, Output lists the PC's outputs, Whisper/Clipboard/Open URL ask for their text, each app is its own case.
- Profiler: \\LIVE | \\LOGS at the top. \\LOGS shows up since, uptime, crashes over 7 days and a pending restart, then the last 7 days by day (boot, shutdown, sleep, crash, update) with ALL/BOOT/SLEEP/CRASH/UPDATE filters. Tap a row for what Windows said, in plain words.
- Opening animation from HACK to the menu (0.6 s): the screen tears, then black with the hex grid growing and the PC name typing itself, then the menu title decrypts and the tabs slide up. A tap skips it; Settings › Opening animation turns it off, and so does Android's "remove animations".
- Close buttons are now a filled red square with a black cross.
- Files: \\SEARCH and \\TRANSFER have their icons, and TRANSFER uses the new transfer icon.

## 0.12.0 — 2026-12-18
- Now playing: a strip under \\MEDIA in the menu and on the Previous, Play/Pause, Next, Mute and Volume pages. It shows playing or paused, the app, title, artist and progress, or a dashed "nothing playing". It refreshes every 3 s while it's on screen, and right after a media command.
- New Output card in MEDIA: every audio output of the PC in a list, with the current one in white. Tap a row to switch to it.
- New outline icons for Previous, Play/Pause, Next and the apps, plus Output (A · SWITCH).
- Files: \\SEARCH finds names in this folder and below, and tapping a result opens its folder with the file chosen. \\RENAME uses a small box under the file's details. \\DELETE is held for 0.5 s like KILL and sends the file to the Recycle Bin.
- Files: \\TRANSFER opens a sub-page. ↓ PHONE: tick files, then GET saves them to the phone's Downloads/NEXUS. ↑ PC: SEND picks a phone file and puts it in the folder you're in. The ↓/↑ choice is remembered.
- The Transfer hexagon left the Intel menu, because Files covers it now.

## 0.11.0 — 2026-12-18
- Fix: after opening a command and going back to its category, that command's hexagon no longer stays white. Only the cell you pick fills.
- Haptics: a rising vibration while you hold a command (HACK, hold-to-run, KILL), a heavy click when access is granted, a double buzz on failure, and a light tick on each swipe between commands. They follow the Sounds setting.
- Last input: a command with a text field (Ping, Traceroute, Message, Open URL…) is pre-filled with the last value sent from this phone, read from the logs. Your own typing always wins.
- New command Open URL (MEDIA, "A · OUT" icon): opens an http or https link in the PC's default browser. A \\PASTE button under the field pastes your phone's clipboard.
- Power timer on Shut down, Restart and Sleep: tick \\TIMER and choose 5 to 180 minutes on the slider, then run it as usual. The hexagon becomes the countdown (time left, "\\SLEEP AT 03:17" in cyan, the cyan edge draining). Hold the red ABORT diamond under it for 0.5 s to cancel. The Power menu shows the time left on that command, in cyan. One timer per PC: starting another one warns you that it replaces the first, and running a power command right away also cancels it.

## 0.10.5 — 2026-12-18
- The server icon turns red when the server can't be reached: on the home network map (with "Unreachable" below) and in the phone → server → PC uplink of a command. The phone → server line goes dashed like an offline PC's. It turns white again once the server answers.

## 0.10.4 — 2026-12-18
- Fix: when the server can't be reached, the HACK screen no longer unlocks after the profile times out. The diamond says UNREACHABLE (gray, like OFFLINE), with "server unreachable" below, and HACK stays locked.
- When the server comes back, the screen notices on its next refresh, asks for the profile again and unlocks HACK once it arrives.
- OFFLINE stays for a PC the server reports as gone ("seen 2 h ago"). UNREACHABLE means the phone can't reach the server, so the PC's state is unknown.

## 0.10.3 — 2026-12-17
- The confirm sound now plays when you lift your finger (or when a hold-to-run finishes), not when the result comes back. A successful result is silent; failure keeps its sound.
- A command that succeeds flashes the hexagon solid cyan with the black check (the ACCESS GRANTED look) for 0.4 s, then the icon comes back.

## 0.10.2 — 2026-12-17
- New "PC unavailable" icon: a dashed, fading outline instead of the cross (target screen, network map, uplink).
- New Processes icon: stacked windows. Settings keeps the gear.
- Offline target: the diamond says OFFLINE, with "seen 12 min ago" / "2 h ago" / "3 days ago" below (one unit, rounded down).
- Agent drops while you're on a command: the hexagon turns solid red with a black X (square ends), instead of the red PC icon.
- Thicker marks: the black X and the cyan ACCESS GRANTED check are both 20 dp.
- Command title in one tag: \\NETWORK\SMAP, category in gray, command in black. The small category line above is gone.
- Loading: right after the tap, a faint triangle circles behind the icon; the white loader only takes over after 1 s (was 0.4 s), from the same spot.
- Background texture: every other triangle slightly lighter (facets) plus thin scanlines.
- Needs server 0.9.3 for the SMAP / DISCOVER names and the Processes icon.

## 0.10.1 — 2026-12-17
- New sound set, drier and more cyber: pulsed square waves and digital chirps, almost no echo, same volume for all.
- Only 4 sounds now, and never stacked: a short confirm (once, when a result comes back OK), the HACK / hold-to-run rise, failure, and ACCESS GRANTED.
- Sending a command and plain taps (menus, tabs, rows, toggles) are silent: no more select + send + success chaining.
- Sounds setting text updated. Generator script: `sons-v2/round5/gen_round5.py` in the project files.

## 0.10.0 — 2026-12-17
- Files and Processes: the hexagon background no longer jumps when you pick a file or a program (it lines up with the hidden action button from the start; captions keep a fixed height).
- Processes: a \\FREEZE tag next to LIVE stops the 3 s refresh so rows stay still; it turns into \\RESUME, and LIVE into FROZEN.
- Version 0.10.0 sums up 0.9.3 to 0.9.8: single display, \\NAME tags, aligned menu grid, details panel with a grab bar, LAST RUN.

## 0.9.8 — 2026-12-17
- LAST RUN: back on a command, the handle at the bottom shows LAST RUN (in red if it failed); swipe up or tap to see that run's details, with the time since it ran (« done · 471 ms · 05:16:40 · 2 h ago »). Needs server 0.9.2. Apps (Launch) are not included: they share one command.

## 0.9.7 — 2026-12-17
- Details panel: no more cross or Close link; a bar at the top that you drag down to close it (it follows the finger; let go low enough, or flick, and it slides away). Tapping outside and the back gesture still close it.
- Swiping up now works when it starts on the DETAILS handle too; a tap on it still opens the details.
- Switching PAGE / DETAILS no longer moves the page: the bottom row keeps a fixed height.

## 0.9.6 — 2026-12-17
- Menu grid: columns are half a background hexagon apart, and the background lines up with the first row, so the left and right buttons sit on the centers of the big hexagons.

## 0.9.5 — 2026-12-17
- Black-on-white \\NAME tags replace the lines of slashes: tab titles (\\INTEL), the command name (once, at the top of the command page, under \\NETWORK), under each menu hexagon (as wide as the hexagon) and in the bottom tab bar.
- Short names from the server (\\NET_SCAN, \\SHELL, \\PLAY_PAUSE…); apps use their own name.
- Command page: name at the top, the icon in the middle, the DETAILS handle at the bottom.

## 0.9.4 — 2026-12-17
- The ADV display is gone, with its SIMPLE / ADV button: the app has a single display.
- Settings tab: the PC's facts (hostname, system, agent, connected for, device, apps) and the recent commands from this phone, at the top.
- Result pages (Port scan, Profiler, Network scan…) and Hold to run have no cross: Android's back gesture closes them. Files and Transfer keep a red cross, alone in the top-right corner.

## 0.9.3 — 2026-12-17
- New "devices" icon for Network scan (with server 0.9.0, which also removes the Screen tab, moves Screenshot to Intel, and gives Network the router and Intel the spider).

## 0.9.2 — 2026-12-17
- New phone icon (clean slab: plain outline, speaker slot and home bar, no waves).

## 0.9.1 — 2026-12-17
- Processes: the info block stays fixed outside the list; CPU and RAM sorting fixed (tap again to flip the order); USER PROGRAMS ONLY filter, on by default; the list refreshes live every 3 s (LIVE dot).
- Files: same fixed info block; quick exit button; any file that is text or an image can be opened (`.env`, files without an extension…).
- Hold to run: sensitive commands (Shut down, Restart, Sleep, Shell by default) are held 0.5 s while the hexagon fills. The list is set in Settings › Hold to run. KILL is always held.
- The screen only inverts when the press starts inside the hexagon; sliding out cancels and sends nothing.
- New result pages: Port scan, Traceroute, Screens.
- PAGE | DETAILS toggle at the bottom of commands that have a page, with AUTO next to it when DETAILS is chosen. Swipe up for details still works everywhere.

## 0.9.0 — 2026-12-16
- New commands: CLIPBOARD and TRANSFER, with a phone ↔ PC direction toggle.
- FILES browser with a text viewer and the image viewer.
- PROCESSES grouped by program, sortable, with a held KILL and a loading bar.
- Simple view: FLASH removed, inversion only while holding, details handle and swipe up.
- Clean-code pass: named sizes, timings, limits and command ids; one shared hexagon cross.

## 0.8.4 — 2026-12-16
- Solid main hexagon; BLINK holds while the finger moves; details slide up before filling in.

## 0.8.3 — 2026-12-16
- SCREENSHOT: choose which screens to capture (numbered hexagons, at least one).

## 0.8.2 — 2026-12-16
- Whole-screen BLINK under the finger; SETTINGS tab; cyan check on the simple HACK screen.
- The loader stays on the command page; instant details; screenshot shown in details only.
- 4 dp main hexagon; no flash in the advanced view.

## 0.8.1 — 2026-12-16
- Simple-view HACK screen; VOLUME slider; DROP a file to the PC; AUTO DETAILS; Send effect setting.
- No more "again" buttons; new Screen and Media tab icons.

## 0.8.0 — 2026-12-16
- One menu page per category with a bottom tab bar; a single SIMPLE/ADV button.
- Profiler with live gauges; flash before its own screens; loader after 0.4 s; full-screen screenshot viewer; \NEXUS name.

## 0.7.2 — 2026-12-16
- PROFILER screen; Network scan with the spider icon; glass + cyber sounds; glitched N app icon; traceroute hint.

## 0.7.1 — 2026-12-16
- Faster steady loader; 0.5 s HACK; favourites removed; viewfinder screenshot icon; simple view lands on the command menu.

## 0.7.0 — 2026-12-16
- Target screen with HACK; hexagon menu, backdrop and loader; plain home network list.

## 0.6 — 2026-12-16
- Full-screen wheel, alerts, profiler, HUD, home network list, sounds.

## Baseline — 2026-12-16
- First version of the app.
