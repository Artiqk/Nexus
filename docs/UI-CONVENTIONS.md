# Nexus UI conventions

Approved by Antoine on 20/12/2026, based on app 0.13.1 and the v0.14 "dramatic commands" mockups.
Purpose: every new command or screen follows these rules, so nobody has to re-decide them each time.

---

## 0. Vocabulary (the words we both use)

Use these names in messages, mockups, changelogs and code comments. The code name is shown so a word always points to one thing. The vocabulary names a role, not an exact look: when the look changes (for example the background rework), the word stays the same.

### Screens
| Word | What it is | Code |
|---|---|---|
| **HACK screen** | First screen: target PC, bullet info, the HACK diamond | TargetActivity |
| **Menu** | The category pages with the small hexagons | SimpleMenu |
| **Command page** | One command at a time, swipe left/right to the next | SimpleActivity + CommandStage |
| **Result screen** | Full screen that opens after a command (Port scan, Files, Processes, Screens…) | *Activity per tool |
| **Tool screen** | A result screen you work in (Files, Transfer, Processes). It's the only kind with a close square | FilesActivity… |
| **Details sheet** | The panel that slides up from the bottom (DETAILS / LAST RUN) | CommandSheet |
| **Agent map** | The PC selection page with the network map | HomeActivity / NetworkMapView |

### Background and shapes
| Word | What it is | Code |
|---|---|---|
| **Backdrop** | The full-screen tiling of big hexagons (130 dp), with facets and scan lines | HexBackdrop |
| **Tile** | One hexagon of the backdrop | – |
| **Main hex** | The big hexagon of a command page, sitting **on a tile** (aligned to the backdrop) | HexBackdrop.setMain |
| **Menu hex** | A small hexagon in the menu, one per command | HexMenuView |
| **Check hex** | Small hexagon option box (AUTO DETAILS) | HexCheck |
| **Diamond** | The action button under a tile's bottom tip, aligned to the backdrop's diagonals. HACK, ABORT, GET, KILL, REC… | DiamondButton |
| **Switch** | Two joined boxes, one filled: PAGE \| DETAILS, PHONE > PC, \\LIVE \| \\LOGS | DirectionToggle |
| **Close square** | Red filled square with a black cross | close_square |
| **Segment bar** | Progress bar made of segments | SegmentBar |
| **Tab bar** | Bottom nav bar with the category tags | TabBar |

### States of the main hex (and of a diamond when it applies)
| Word | Look |
|---|---|
| **Idle** | Grey outline, white icon |
| **Ghost** | Pale triangle behind the icon, right after sending |
| **Loader** | White loading animation after 1 s of waiting |
| **Done flash** | Cyan fill + black **cyan check**, 0.4 s, on success |
| **Fail blink** | Red icon blinking, on failure |
| **Down** | Red fill + black cross: the agent dropped during the command |
| **Active** | **Cyan edge** that stays: something you started is still running on the PC (toggle on, BSOD up, timer) |
| **Drain** | The cyan edge empties as a countdown runs (timer) |
| **Hold fill** | The hex or diamond fills piece by piece while you hold (white, red for a dangerous action) |
| **Busy** | A diamond showing only its outline while its action runs |
| **Inverted** | The whole screen flips to black on white while the icon is pressed |

### Text
| Word | What it is | Example |
|---|---|---|
| **Tag** | Black on white label, pixel font, starts with `\\` | `\\INTEL`, `\\NET_SCAN` |
| **Path tag** | Page title: category in grey, then the command | `\\NETWORK\SMAP` |
| **Status tag** | Line under the main hex showing the current state, cyan when active | `\\SCREENS OFF · 2:14` |
| **Hint line** | Lowercase line near the bottom saying what the next tap does | `hold to run` |
| **Bullet info** | The `›` lines of short facts (HACK screen, mockup notes) | `› covers every screen` |
| **Header** | PC name + online status at the top | `Desktop PC · online · <1 ms` |

### Gestures and feedback
| Word | Meaning |
|---|---|
| **Tap** | Short touch: runs or toggles |
| **Hold** | Touch kept 0.5 s to confirm (rising sound + vibration) |
| **Swipe** | Left/right between commands, up/down for the details sheet |
| **Tick** | Light vibration on swipe |
| **Granted** | The ACCESS GRANTED sound + strong vibration |

---

## 1. Shapes: each shape has one job

| Shape | Meaning | Examples today |
|---|---|---|
| **Hexagon (main, big)** | The command itself. Tapping it runs the command. If the command has an on/off state, tapping it **toggles** it and the hexagon **shows the state** (see §2). | Every command page; BSOD, Blackout, Eavesdrop in v0.14 |
| **Hexagon (small, menu)** | Pick a command. Only the touched one fills, for 180 ms. | SimpleMenu, HexMenuView |
| **Hexagon (check box)** | An option on/off (HexCheck). Filled white + cross when on. | AUTO DETAILS |
| **Diamond** | The **one main action** of a screen that is *not* "run this command": a separate, important or dangerous action. Max **one diamond per screen**. Sits under the bottom tip of a hexagon, aligned with the tiling (`HexBackdrop.alignAbove`). | HACK, ABORT (timer), GET / OPEN / KILL / DELETE, SAVE/REC (Eavesdrop) |
| **Two joined boxes** | A choice between two modes (DirectionToggle). Chosen side filled, other outlined. | PHONE > PC, PAGE \| DETAILS, \\LIVE \| \\LOGS |
| **Red square + black cross** | Close a full-screen tool. Only where Android back is not enough (Files, Transfer, viewers). Everywhere else: Android back. | `close_square` |
| **Segment bar** | Progress of a transfer or an action. | ActionZone |

Rule of thumb: **hexagon = the command, diamond = the big extra action, boxes = mode, check hex = option.**

## 2. Hexagon states (main hexagon on a command page)

| State | Look |
|---|---|
| Idle | Grey outline (`Palette.TRAIT`), white icon |
| Sent, waiting < 1 s | Pale triangle behind the icon |
| Waiting > 1 s | White loader (`Timing.COMMAND_LOADER_AFTER_MS`) |
| Success (one-shot command) | Cyan fill + black check for 0.4 s (`setDone`), silent |
| Failure | Red icon blinks, failure sound + double vibration |
| Agent dropped | Red fill + black cross (`setDown`) |
| **Toggle ON / running in the background** | **Cyan outline**, stays as long as the state lasts (BSOD on screen, screens off, timer running). Optional countdown: the cyan edge drains (`setDrain`) |
| Hold in progress | The hexagon fills part by part (`setFill`), white, red for a dangerous action (ABORT) |

**Cyan border = something you started is still active on the PC.** Tap again (or the diamond, if there is one) to stop it.

Under the hexagon: one **status tag** in cyan while active, e.g. `\\ON SCREEN · 0:42`, `\\SCREENS OFF · 2:14`. Grey/white when idle (`\\SCREENS ON`). Red if the PC changed it on its own (`woken on the PC · 17:51`).

## 3. Colours (from `Palette`, never a local colour)

- **Black / white / greys**: everything by default.
- **Cyan** (`CYAN`): access granted, success, and **active / in progress**. Never for danger. (The Palette comment still says "only HACK": to update.)
- **Red** (`ALERTE`): failure, offline/unreachable, **dangerous action** (KILL, DELETE, ABORT), close button.
- No other colour. A new screen picks colours by role from `Palette`.

## 4. Diamond button rules

- Filled at rest, **outlined only while its action runs** (`DiamondButton.setBusy`), like HACK.
- Text: one short verb in capitals, max ~6 letters (GET, OPEN, KILL, ABORT, SAVE, REC).
- White = normal action, red = destructive/irreversible (KILL, DELETE, ABORT).
- Dangerous diamonds are **held**, never a plain tap (§5).
- Keeps its place even when hidden (INVISIBLE), so the tiling never jumps.

## 5. Tap vs hold

| Hold (0.5 s, `Timing.HOLD_MS`) | Tap |
|---|---|
| Anything that cuts the user off or loses data: shut down, restart, sleep, shell, BSOD, KILL, DELETE, ABORT | Everything else, including toggles that are easy to undo (Blackout, Eavesdrop listen) |

- Commands: `confirm: true` in `server/src/catalogue/definitions.js` = held by default; the user can change it in HOLD TO RUN settings.
- KILL, DELETE, ABORT: always held, not configurable.
- During a hold: rising sound + rising vibration, hexagon or diamond fills; release early = nothing happens.

## 6. Text

- **All UI text in English.** Code in English, comments in French.
- **Tags** `\\NAME`: black on white, left aligned, pixel font, CAPITALS, `_` for spaces, short (`\\NET_SCAN`). Page title = `\\CATEGORY\COMMAND` with the category grey. Section headers use tags too (`Blocks.tagSection`); the old `////` lines are legacy and should go when a screen is touched.
- **Hint line** (bottom of the command page): lowercase, says what the *next* tap does: `tap to turn the screens off`, `hold to run`, `tap the hexagon to stop`.
- Status after `·`: `\\SCREENS OFF · 2:14`, `seen 2 h ago`.
- Server `tag` field for any label longer than ~10 characters.

## 7. Feedback (sound + vibration)

- Only the 4 existing sounds: release confirmation, hold rise, failure, ACCESS GRANTED. Taps and sends are silent. Success result is silent (the cyan flash says it).
- Vibrations follow the Sounds setting: tick on swipe, rise on hold, double on failure, strong on granted.
- A new feature reuses these; it does not add a sound without a mockup round.

## 8. Layout and navigation

- Command page layout is fixed: header (PC name, status) → `\\CATEGORY\COMMAND` tag → main hexagon → status tag → content (waveform, list, slider…) → diamond if any → hint line → PAGE | DETAILS handle + `n/total`.
- Everything aligns with the hexagon tiling of the background (`HexBackdrop`, 130 dp).
- Close = Android back. Red square only for full-screen tools (§1).
- Details panel: swipe up from the bottom, swipe down to close, no cross.

## 9. Checklist for a new command

1. Catalogue entry: category, short `tag`, icon, `confirm` if dangerous, `routine: true` if it has no result page.
2. Icon: 16 px pixel art, outline style like the others.
3. One-shot or toggle? Toggle → cyan border + status tag while active, tap again to stop.
4. Extra main action? → one diamond (white, or red + held if destructive).
5. Hint line + status tag in English, wording as in §6.
6. Mockup with these rules, Antoine's go, then code.

---

## Decisions on the v0.14 commands (20/12)

Settled in the "Add dramatic BSOD, Eavesdrop and Blackout commands" thread, in line with this guide:
- **Eavesdrop live**: main hex edge **cyan** (active). A small red dot is the recording light; the word LIVE stays red as that light, not as a state colour.
- **REC diamond**: filled white "REC" at rest; while recording, outlined + red dot + "STOP". On STOP the clip goes to Downloads\NEXUS.
- **Blackout**: tap toggle that shows the state. **BSOD**: held.

Visual sheet of the vocabulary: [ui-vocabulary.png](ui-vocabulary.png).
