# Nexus UI conventions

Approved by Antoine on 20/12/2026, item by item, with the sheets in `ui-conventions/`.
Every new command or screen follows these rules. A rule marked **(to build)** is decided but not in the app yet (state at app 0.15.2).

Sheets:
1. `conventions-1-main-hex.png`: main hex placement and states
2. `conventions-2-diamond.png`: diamond, tap vs hold
3. `conventions-3-timer-bar.png`: timer bar
4. `conventions-4-text-parts-colours.png` + `conventions-4b-check-switch.png`: text, small parts, colours, check hex
5. `conventions-5-result-switch.png`: rail switch, SCREEN | PANEL, switching animation

---

## 0. Vocabulary (the words we both use)

Use these words in messages, mockups, changelogs and code comments. A word names a role, not an exact look.

### Screens
| Word | What it is | Code |
|---|---|---|
| **HACK screen** | The lock of a PC: bullet info, the UNLOCK diamond, then the phone's fingerprint or PIN (unless the lock is off for that PC). First unlock of a PC: the code of the phone replaces the bullet info until the PC approves it. Skipped when the PC was used less than 5 min ago (iPhone 1.2.0) | TargetActivity, BulletInfo |
| **Pairing screen** | Server (found on the local network, or typed), code, the PAIR diamond | PairingActivity |
| **Menu** | Category pages with the small hexagons. On iPhone (1.14.0), SETTINGS › Menu layout: **GRID** (three columns), **CORE** or **STRIPS** | SimpleMenu, HexMenuView; HexMenu, MenuGrid |
| **Command page** | One command at a time, swipe left/right to the next | SimpleActivity, CommandStage |
| **Result screen** | Full screen opened by a command (Port scan, Profiler, Screens…) | one Activity per tool |
| **Tool screen** | A result screen you work in (Files, Transfer, Processes, Console, the routine editor): the only kind with a close hex | FilesActivity, RoutineEditActivity… |
| **Result block** | The framed, scrolling list of a result screen (SMAP, DISCOVER), in the SHELL frame: thin grey edge, scan lines, backdrop showing through | ResultBlock, ResultBody |
| **Strip** | One line of a result block: a filled label (number or icon), the text, a note on the right. Tap: its facts open under it | ResultBlock.strip |
| **Verdict hex** | A main hex that holds the answer as a number (SMAP) | VerdictHex |
| **Device map** | The router and the devices around it (DISCOVER). Small above the open list, spread out when the list is folded | DeviceMap |
| **Panel** | The sheet that slides up from the bottom (was "details sheet") | CommandSheet |
| **Agent map** | The PC selection page | HomeActivity, NetworkMapView |

### Background and shapes
| Word | What it is | Code |
|---|---|---|
| **Backdrop** | The grid of big hexagons with their triangles, facets and scan lines. Same on every page, built around the screen centre. Discreet: it must never compete with the text | HexBackdrop |
| **Tile** | One hexagon of the backdrop | – |
| **Centre tile** | The tile at the screen centre. The main hex always sits on it | HexBackdrop.setMain |
| **Main hex** | The big hexagon of a command page or of HACK: thick grey edge, plain triangle lines inside (no fill, no texture), and the **cross** | HexBackdrop |
| **Cross** | The thick grey ±30° cross inside the main hex. **Always there**, in every state (under the icon, the loader, the fills). Only the done check and the offline lightning replace it (Android still has the agent-down X) | HexBackdrop |
| **Menu hex** | A small hexagon in the menu, one per command | HexMenuView |
| **Check hex** | A small hexagon used as an option box: check mark when on, empty when off (iPhone 1.2.0; Android still has the cross) | HexCheck |
| **Tool button** | Outlined black button, white edge and word (light red for DELETE). Fills under the finger, with a tap vibration. A white label is a title, never a button (iPhone 1.2.0) | ToolTag |
| **Diamond** | Two grid triangles under the bottom tip of the main hex: the one extra action of a screen | DiamondButton |
| **Action hex** | iPhone (1.16.0): three small hexagons on the crossings of the backdrop, radius 40, icons only, grey edge: transfer at the top, rename on the left, delete in red on the right. Android: a hexagon as big as the main hex, cut in up to four actions, icons only: open on top, rename on the left, delete in red on the right, transfer at the bottom. Files only, shown while a file is selected | ActionHex, FileZone |
| **Rail** | The switch between two options (or three): a line, a white block under the chosen one | RailSwitch |
| **Timer bar** | Big thin word + caption + line + elapsed time, for any job over 1 s | TimerBar |
| **Slash block** | A still block of dark grey pixel slashes behind the arrows and DOWNLOADING... Transfer only, while files arrive | TransferActivity.slashes |
| **Close hex** | Small red filled hexagon with a thin black cross (was the close square, 0.27) | HexGlyph.close |
| **Tab bar** | Bottom nav bar; the active tab is cyan | TabBar |
| **Hex zoom** | The main hex, edge in cyan, that grows past the screen with the new page inside when you open a page, and shrinks back to the centre tile when you go back | HexZoom |

### States
| Word | Look |
|---|---|
| **Idle** | Grey edge, white icon, cross behind it |
| **Loader** | One white grid triangle in the main hex, cross on top, after 1 s (UNLOCK: at once, iPhone 1.5.4) |
| **Done flash** | Cyan fill + black **check**, 0.4 s |
| **Fail blink** | Red icon blinking |
| **Down** | The PC is offline or the server unreachable: clear hex, grey edge, the SHUT_DOWN lightning in red. A tap glitches it and checks again: pale triangle and `> CHECKING`, then one blink, the failure sound and `STILL OFFLINE` (iPhone 1.6.0; Android still has the red fill + black X) |
| **Active** | **Cyan edge** that stays: something you started still runs on the PC |
| **Drain** | The cyan edge empties as a countdown runs |
| **Hold fill** | The main hex fills one triangle at a time while you hold: red for hold to run and ABORT. HACK is a tap: the loader turns after Face ID, then the timer bar after 1 s (iPhone 1.5.4; Android still fills white by itself after the fingerprint) |
| **Busy** | A diamond shown as an outline while its action runs or while it is held |
| **Inverted** | The whole screen flips to black on white while the icon is pressed |

### Text
| Word | What it is | Example |
|---|---|---|
| **Tag** | Black on white label, pixel font, `\\NAME`, two grey bars on the left and a cut corner at the bottom right (iPhone 1.9.4, `Slab`: 17 pt of bars and a 10 pt corner on a page title, 8 and 5 on a smaller tag) | `\\INTEL`, `\\NET_SCAN` |
| **Path tag** | Page title, category grey | `\\NETWORK\SMAP` |
| **Status tag** | Line under the main hex: cyan when active, grey when idle, red if the PC changed it | `\\SCREENS OFF · 2:14` |
| **Hint line** | Lowercase, says what the next tap does | `hold to run` |
| **Bullet info** | HACK page facts: square bullet, spaced caps, 3 lines max | `▪ ANTOINE · UNLOCKED · IDLE 12 MIN` |
| **Agent line** | Line above the path tag: bullet, PC name in spaced caps, status on the right | `▪ DESKTOP PC    online · 3 ms` |
| **Caption** | Small grey spaced caps above a rail or under a timer bar word | `RESULT IN` |

### Gestures and feedback
| Word | Meaning |
|---|---|
| **Tap** | Short touch: runs or toggles |
| **Hold** | Touch kept 0.5 s (`Timing.HOLD_MS`), with rising sound and vibration |
| **Swipe** | Left/right between the modes of a command, between commands and between the pages of a rail, up/down for the panel |
| **Tick** | Light vibration (swipe, rail switch) |
| **Granted** | ACCESS GRANTED sound + strong vibration |

---

## 1. Main hex (sheet 1)

- Always on the **centre tile**; the backdrop is built around it, so it never jumps between pages. The menu has no main hex but keeps the same grid.
- Inside: plain triangle lines and the cross, always. No fill, no texture.
- **Hold to run**: the main hex fills red, one triangle at a time. Release early = nothing happens.
- **Active**: cyan edge as long as the state lasts (Jammer on, Eavesdrop listening, timer). Tap the hex again to stop. A command that is active keeps its **menu hex** cyan too, and so does a command left while it runs, with its elapsed time.
- **Runs at once** (iPhone 1.2.0): Previous, Play / Pause, Next and Mute run with a tap on their menu hex, marked by a brighter edge. White while the PC answers, then the done check. Hold opens the page.
- **Sorting the menu** (iPhone 1.4.0): the sort hexagon at the end of the menu title, white with a check while sorting. Edges are lighter and nothing runs; the command under the finger is white with a cyan edge, its place a dashed cyan hex. Held half a second over a tab, it moves there. ROUTINES takes no command.
- **CORE** (iPhone 1.14.0): the category icon in grey on the centre tile, which is not a button, and the menu hexes on its six corners, clockwise from the top. Fewer than six spread out; more go on down the grid. A drag that starts on the ring turns it (iPhone 1.15.0): up to eight commands move along it, a tick at each place, and it always stops on a place. Icons stay upright.
- **STRIPS** (iPhone 1.14.0): one row per command with a cut corner, black icon on a white square, name, then a grey note of a few words (`MenuNotes`: a new command needs one). Running: cyan square, edge and note. Under the finger: the whole row is white.
- **Opens a list** (iPhone 1.6.0): LAUNCH has no page of its own in the menu, a tap opens its list. There, a tap on a row starts the app at once: white row while the PC answers, then `✓ started` in cyan. Swiping between command pages still shows its main hex, which opens the list.
- **Left, then finished**: nothing opens by itself. The menu hex keeps a `DONE` mark (cyan) or `FAILED` (red) until it is opened, and its tab a small square of the same colour.
- **A new agent version waits**: the PC on the Agent map gets a white edge, the UPDATE icon in black on a white square at its top right corner, and `update 1.6.0` in white. UPDATE shows in POWER only then, and that tab gets a white square.
- **Drain**: countdowns (power timer) empty the cyan edge; the hex shows the time left.
- Under the hex: status tag, then hint line.
- A slider under the hex (Volume, power timer) puts its number on the left of the hex's tip and its note or box on the right, so the hex stays on the centre tile.

## 2. Diamond (sheet 2)

- Two grid triangles under the main hex bottom tip. **One diamond per screen, max.** Files is the one exception: its **action hex** groups several actions.
- The main hex is the command; the diamond is the one extra action (UNLOCK, ABORT, GET, KILL, DELETE, REC).
- **ABORT** (iPhone): comes with the timer bar, after 1 s, on every Command page whose command still runs, and stops it on the PC. Held 0.5 s. In the SHELL console, the send hex turns into a red stop, one tap. An aborted command is never red: `\\ABORTED · 6.4 s`, STOP in LOGS. If the PC could not stop it in time, its real result shows.
- **Rest**: filled. White = normal, red = dangerous (ABORT, KILL, DELETE), steel grey = something is still missing, the hint line says what (PAIR).
- Only UNLOCK has the **edge**: a V inside, along the two bottom sides, in the color of the word (`DiamondButton.showEdge()`).
- **Held or busy**: outline only. Holding fills the **main hex**, never the diamond.
- Dangerous diamonds are always held. Sliding off cancels, like letting go; coming back does not resume.
- **Under the finger**: outline at once, with a tap vibration; it runs when the finger lifts (iPhone 1.2.0).
- Label: one short verb in caps. A diamond can change label while busy (REC → STOP, text only, no dot).

### Action hex (Files)

- It sits on the backdrop grid, two steps under the screen centre (one step on a short screen). The grid never moves for it.
- Tapping a row chooses one file, the **white file**: its row is inverted, and tapping another row moves it. iPhone (1.16.0): tapping it again opens it, and a tap on the background unselects it. Open and rename always use the white file.
- Tapping a box (or the type tag) ticks a file: grey row, filled check hex. Ticks build the group for transfer and delete, and tapping rows does not clear them. With no tick, transfer and delete use the white file.
- The number of ticked files shows beside the arrows and the bin.
- While delete is held, and until it ends, the rows that will go are red.
- An action that cannot be used is steel grey (iPhone: dark edge and icon); tapping it plays the failure sound and the hint says why. Open and rename are grey when several files are ticked and none is white.
- Delete is held: the hex fills red from the bin (iPhone: only the hex of the bin fills). The facts of the file sit on both sides of the top tip (iPhone: of the transfer hex); the timer bar takes their place while an action runs (iPhone: under the transfer hex, like a failure).
- Nothing selected: no hex, the list takes the full height, the hint says `tap a file to select it` (iPhone: `tap to select · tap again to open`).

### Transfer page

- The main hex stays on the centre tile. Under its tip: the timer bar for the whole transfer, then the list of every file.
- One row per file: cyan `✓` when saved, inverted with a cyan bar while it arrives, grey while it waits, red `✗` with the reason if it failed. The list follows the current file until you scroll it.
- The page stays open at the end. After a failure, a tap on the hex retries only the failed files.

### Chat page (Sec_chat, iPhone 1.10.0)

- Opening the page opens the line. The state at the right of the PC name is cyan while it is open: `line open · 2:08`. Leaving the page keeps it open: cyan main hex and menu hex, with the time, or `2_NEW` when messages wait.
- The log is a result block, with the skull behind it. Our messages are white blocks on the right, with the cut corner; the other side's are black with a white edge, on the left. The two grey bars stand on the inner side. A name and an hour open each series.
- A message that comes in starts as noise, then settles. One that has not reached the PC yet is dimmed.
- Leaving before the PC has answered gives up: no line opens. The close hex cuts the line first; the page stays on `LINE CUT.`, and a second tap leaves it.
- A PC whose key changed: red icon, `\\NOT THE SAME PC KEY`, and the diamond TRUST, held.

## 3. Timer bar (sheet 3)

- Any job longer than 1 s shows the timer bar under the main hex (under the diamond if there is one), centred vertically in the gap between the hex (or diamond) and the rail at the bottom. Never for quick commands.
- Input fields hide while the timer bar shows (the caption already names the target) and come back with the result.
- A result screen that loads by itself shows it where the list will be, after 1 s.
- Unknown length (scan): a cyan segment sweeps the line from left to right, never back: its head leaves, it stretches, its tail catches up. One sweep lasts three turns of the hexagon loader (1.44 s). Android still bounces at constant speed.
- Known progress (trace, ports, transfer): the line fills cyan, % on the right.
- Steps (routines): fills step by step, the caption names the step.
- Live states (Eavesdrop, Jammer, power timer): elapsed time only, no fill.

## 4. Text, small parts, colours (sheets 4, 4b)

- **All UI text in English.** Code in English, comments in French.
- Title font: pixel (Jersey 10) by default, or IBM Plex Sans, Inter Display or Albert Sans with the Title font option (weight 100 to 700 for Plex, 900 for the others, 600 by default). Every "pixel font" in this document means the chosen one; always get it from `Ui.pixel()`.
- Tags: black on white, pixel font, caps, `_` for spaces, short (server `tag` field for long names). Section headers use tags; the old `////` lines go when a screen is touched. In a list right under tag buttons (Files), the section header is a grey **caption** with a thin line instead, so it does not look like a button.
- Header of every screen about a PC: the **agent line** (`AgentLine`), then the path tag right under it. The agent line is a square bullet and the PC name in small spaced caps on the left, the status or the facts of the result in grey on the right. The bullet and the status are red only when the PC is offline or the server unreachable. A long name is cut, the status keeps its place. The Agent map and pairing use the same line with `NEXUS`. An opened file or picture keeps its file name as title.
- Durations: `42 s`, `3 min`, `2 h 05 min`, `1 d 4 h` (`Format.span`). "Ago" on a PC keeps one unit: `2 h ago`.
- Diamonds and tags in capitals; ordinary buttons (panel, forms) as `Save`, `Cancel`, `Rename`.
- Hint line in lowercase; status after `·`.
- Close: Android back everywhere, close hex only on tool screens (at the right of the path tag) and on an opened file or picture.
- A block that scrolls between the tag and the bottom (SETTINGS, LOGS, SHELL, results) has the SHELL frame (iPhone 1.4.1).
- Tab bar: active tab cyan (icon + bar). No page number on category pages.
- Check hex: on = filled white with a black check mark, off = empty.
- Smallest text: 11 pt captions, 17 pt check hex labels, 18 pt rail labels (iPhone 1.2.0). On a white label, the category is `#5B646A`.
- **Colours** (from `Palette` only):
  - black, grey, white: everything by default. The backdrop stays dim so the interface reads first.
  - **cyan = good or still running**: access granted, done check, active edge, drain, timer bar, active tab, active menu hex. Never danger.
  - **red = danger or failure**: failure, agent down, danger diamond, hold-to-run fill, close hex, the LIVE recording light. Never success.

## 5. Rail and the result switch (sheet 5)

- Every two-option switch is a **rail**: two labels, a grey line, a white block under the chosen one; chosen label white, other grey. A grey caption above says what it is about; in the options, the name on the left replaces it. ON / OFF reads OFF | ON.
- **The modes of a command** (Jammer, Shell, Screamer, Clipboard, Drop / Get file) are a rail at the **top** of its page, right under the title, full width, caption `MODE` (iPhone 1.9.0). A swipe goes through the modes first, then to the next command. A mode may have its own icon in the main hex (Jammer; Shell: `>` for RUN, the terminal for CONSOLE); the menu keeps one icon per command. The rail hides while the command is active. Shell has a second rail, `SHELL` CMD | POWERSHELL (iPhone 1.13.0): under MODE for RUN, under the title in the console, dimmed while a command runs.
- Three or four options (Command wave, Opening animation): the same rail in as many parts.
- Switching: the block stretches to the new side, spans both, labels swap halfway, then the tail snaps in (about 160 ms), light tick, no sound.
- iPhone 1.2.0: where a result opens is one choice for all commands, in SETTINGS: `Show results in` SCREEN | PANEL and `Open the panel by itself` OFF | ON. The command page has no bottom row. On Android, until it is ported:
- PAGE | DETAILS becomes **`RESULT IN` SCREEN | PANEL**: where a command's result opens. When PANEL is chosen, an **AUTO** check hex shows at the right end of the bottom row, its text on the same line as SCREEN and PANEL (the panel slides up by itself). Commands without a result screen show AUTO PANEL there.
- Settings live in one place: behind the gear on the Agent map (Android), in its rail MAP | SETTINGS | LOGS (iPhone 1.7.0). The menu's last tab is `\\LOGS` on Android; on iPhone (1.5.0) the logs are only on the Agent map, with a rail ALL | one choice per PC that slides sideways when it is too long.
- The command counter (`08/24`) ends the agent line, after the status.
- A rail that changes the whole page (Agent map, PROFILER) also changes with a swipe (iPhone 1.7.0, `RailPager`): the page and the white block follow the finger, and a tap slides the pages in 0.24 s. Title, backdrop and rail stay still.
- Same rail for `\\LIVE | \\PROCESSES | \\LOGS` (Profiler; no PROCESSES on Android, where it has its own page) and ↓ PHONE | ↑ PC (Transfer).

## 6. Feedback

- Five sounds only: launch (a command is sent, or released on its page), success confirmation, hold rise, failure, ACCESS GRANTED. Menu taps are silent.
- **Command wave** (SETTINGS: LINES, TRIANGLES or OFF): it leaves the main hex when a command starts. MEDIA commands that run at once from the menu send the same wave from their own hexagon, with the cyan check (iPhone 1.12.0).
- Vibrations follow the Sounds setting: tick on swipe and rail switch, rise on hold, double on failure, strong on granted, tap vibration.
- A new sound needs a mockup round first.

## 7. Motion

- **Every page opens with the hex zoom**: the main hex grows past the screen, new page inside it (300 ms). Back: it shrinks to the centre tile, previous page around it (200 ms). It lives in `NexusActivity`, so a new screen gets it for free: never add another page transition. Only HACK to the menu has its own opening: IRIS, WAVE or TRIANGLES (iPhone 1.9.2), straight away (iPhone 1.2.0: no typed lines). On iPhone, WAVE and TRIANGLES also play when you open a PC that is still unlocked, and after a session that expired under a page.
- Menu to command page: the menu hex grows into the main hex, and returns to its cell on back. The backdrop never moves.
- What slides in also slides out (panel, opened picture, short message).
- A list that changes shows where things go: folders slide left going in and right going up, process rows travel to their new place.
- On HACK, the full white hex stays `Timing.FULL_HEX_MS` before the cyan check, or its last triangle is never seen.
- A chosen row moves to the middle of its list (Files, Processes), and stays there until a finger scrolls.
- Files: the action hex (iPhone: each of the three) grows from its centre while the list shrinks and brings the chosen file to its middle (`Timing.ACTIONS_OPEN_MS`), and the reverse. A transfer has no ready step: its page opens with the loader already running.
- Live values glide to the next reading, then rest.
- Durations and easings live in `Timing` only. Everything stops with Android's "remove animations" (`Pixels.calm`).

## 8. Checklist for a new command

1. Catalogue entry: category, short `tag`, icon, `confirm` if dangerous, `routine: true` if no result page.
2. Icon: 16 px pixel art, same style as the others. The **transfer arrows** are Antoine's: they stay as they are, do not redraw or replace them.
3. One-shot or toggle? Toggle → active cyan edge + status tag, tap the hex again to stop.
4. Over 1 s? → timer bar.
5. An extra action? → one diamond (red + held if destructive).
6. Status tag and hint line in English (§4).
7. Mockup with these rules, Antoine's go, then code.

## Decisions on the v0.14 commands

- Eavesdrop live: main hex edge cyan, red dot + red "LIVE" as the recording light.
- REC diamond: filled white "REC" at rest; outline + "STOP" while recording. STOP saves to Downloads\NEXUS.
- Jammer (replaces Blackout and BSOD): held to start, tap to stop.
