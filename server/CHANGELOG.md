# Changelog — Nexus server

## 1.11.2 — 2026-12-27
Only the deploy script changes. No migration. On the VPS, once, after this version is deployed: the commands of "Passer le dépôt de root à son compte" in `docs/DEPLOIEMENT.md`.
- **No more sudo for `git`, `npm` and `.env` in `/opt/nexus`.** The folder can belong to your own account: the deploy script runs `git` and `npm` as the owner of the folder. It still works while the folder belongs to root.

## 1.11.1 — 2026-12-27
- `/health` also gives the server version, for the page that follows the apps of the VPS. No migration.

## 1.11.0 — 2026-12-26
Update the server first, then the agents (1.12.0), then the iPhone app (1.13.0). Older agents and apps keep working. No migration. Mockup: `1-shell-live-v1.png` (`nexus/maquettes-shell-live/`).
- **SHELL shows its output while it runs.** The agent sends it as it comes, and `GET /api/v1/commands/:id` gives the end of it in `output`. It stays in memory, for the phone that sent the command only, and is forgotten when the command ends.
- **SHELL can use PowerShell**: `shell` is `cmd` or `powershell`. `can_powershell` in `GET /api/v1/agents` says whether a PC accepts it.
- SHELL can run for 10 minutes instead of 1. The PC stops it.

## 1.10.0 — 2026-12-26
Only the server changes: agents and apps keep working. No migration. On the VPS, once: `sudo install -m 755 /opt/nexus/server/deploy/nexus-deploy /usr/local/sbin/`. Mockup: `2-downloads-v2.png` (`nexus/maquettes-downloads/`).
- **Downloads, on the server page of the dashboard**: the Windows agent and the iPhone app.
- **The agent has a public link that never changes**, to download it from any PC: "Copy link". That file holds no address and no code, so it asks for both.
- The iPhone app is only in the dashboard. The "iOS app" run on `testing` sends it to the VPS, and no longer leaves a copy on GitHub.

## 1.9.0 — 2026-12-26
Only the server changes: agents and apps keep working. Migration 007 runs at the first start. Mockup: `1-rights-v1.png`, without the PC windows (`nexus/maquettes-rights/`).
- **Rights for each phone, on each PC, in the dashboard.** Click a phone, choose "All PCs" or "Chosen PCs", then tick the commands it may use on each PC. A change applies at once, and cuts a file being downloaded if its right is gone.
- **A new phone sees no PC until it gets a right.** Phones already paired keep every PC. If one of them belongs to someone else, change it after the update.
- A PC without rights does not exist for that phone: no name, status, alert, log or routine. On a PC with some rights, the other commands disappear from the app and are refused. A routine shows only if every step is allowed.
- With chosen commands, a command added in a later version stays off until it is ticked.
- The alert for a newly paired device goes only to phones with "All PCs".
- The server alone applies these rights. Someone who hacks it could lift them, but only on a PC that already approved the phone.

## 1.8.0 — 2026-12-26
Update the server first, then the agents (1.9.0), then the iPhone app (1.11.0). Older agents and apps keep working. No migration.
- **A phone can stop a command it sent**: `POST /api/v1/commands/:id/abort`. The server passes the request to the agent, which answers `ABORTED`, or the real result if it was too late. `GET /api/v1/agents` says in `can_abort` whether a PC can do it.
- An aborted command is a normal line in the journal, not an error.
- `cipher` is now called SEC_CHAT and is in NETWORK. Its command ids do not change.
- The `jammer` icon is the black screen with X eyes, like on the iPhone. `blackout.png`, not used any more, is gone.

## 1.7.0 — 2026-12-26
Update the server first, then the agents (1.8.0), then the iPhone app (1.10.0). Older agents and apps keep working. No migration.
- New command `cipher` in INTEL, and `cipher_wait`, `cipher_send`, `cipher_close`: an encrypted chat between a phone and the person at the PC. The server only passes sealed messages along and has no key to read them; see PROTOCOLE.md. It still sees when a message passes, and its length.
- `cipher` is hidden from the catalogue, so that apps without a chat page do not show it. The logs show one line per chat, never a message.
- New icon `cipher`.

## 1.6.0 — 2026-12-25
Update the server first, then the agents (1.7.0), then the iPhone app (1.9.0). Until its agent is updated, a PC has neither BLIND nor BSOD. No migration.
- New command `jammer` in POWER: covers every screen of the PC with `blackout`, `bsod` or `update`, for `duration` minutes or until `off`. Hidden `jammer_status` gives its state and is never written to disk.
- Removed: `blackout` (BLIND), `bsod`, and their hidden commands. `jammer` replaces them.
- On Android, JAMMER is a plain BLACKOUT switch, with a timer.
- New icon `jammer`.

## 1.5.0 — 2026-12-25
Update the server first, then the agents (1.6.0) by hand one last time, then the iPhone app (1.8.0). Older agents and apps keep working. No migration.
- **The server says which PCs run an old agent.** `GET /api/v1/agents` gives `update`: the version waiting in the `agent/` folder when it is newer than the one on the PC, or `null`. Only for an agent that can update itself.
- `GET /api/v1/agent-update` and `/file` give an agent the signed manifest and the executable. Only a paired agent can read them. The server has no signing key.
- New hidden command `agent_update`. Nothing starts without it, and only a phone can send it.

## 1.4.0 — 2026-12-25
Update the server first, then the agents (1.4.0), then the iPhone app (1.6.0). Older agents and apps keep working. No migration.
- New hidden command `app_list`: the apps a PC can launch. The names are never written to disk, and it stays out of the logs of the app.
- `launch_app` also takes an app of the Start menu, or a program by its name alone (`run:calc.exe`): no folder, no options.
- Dashboard icons redrawn like the iPhone app: `media_launch`, `profiler`, `microphone`, `cmd`, `screenshot`, `popup`, `open_url`, `bsod`, `blackout`, `audio_mute`.

## 1.3.0 — 2026-12-25
Agents and older apps keep working. No migration.
- New category PRANK: Whisper, Open a link, BSOD and Screamer. The Android app shows it as a seventh tab, with a generic icon until its next version.
- `GET /api/v1/commands?agent_id=…`: the last 50 commands sent to one PC, for the logs of the iPhone app 1.5.0.
- `blackout` is now called Blind in the apps. The command id does not change: agents, routines and the saved menu order keep working.
- Dashboard icons redrawn like the iPhone app: `standby`, `blackout`, `spying`, `devices`, `ping`. New icon `prank`.

## 1.2.0 — 2026-12-25
Update the server first, then the agents (1.3.0). Older agents and apps keep working. No migration.
- **Files up to 1 GB, PC to phone.** The server no longer holds the file: when the phone asks for it, the PC sends raw bytes over its own HTTPS connection (`PUT /api/v1/uploads/:transfer_id`) and the server passes them on. No base64. The memory used no longer depends on the size of the file.
- A download that was cut resumes where it stopped (`Range`), for up to 5 minutes after the last byte.
- No limit on the total time. It stops after 60 s without a byte, or if the phone or the PC is revoked.
- While a file is on its way, the PC stays unlocked for that phone.
- An agent older than 1.3.0 still sends base64, 100 MB at most, kept 5 minutes in memory.

## 1.1.1 — 2026-12-25
- The logs of the app only show what you asked for. The reads the app does by itself (what is playing, timers, screens, live stats, sound outputs) are left out of `GET /api/v1/commands`: they filled most of the 50 lines. Processes and Eavesdrop, asked again every few seconds while their page is open, count once per visit. Both apps get it with this server update.

## 1.1.0 — 2026-12-23
Mockup in the Nexus project files: `signed-v1.png` (`nexus/maquettes-signed/`). Update the server, the agents (1.2.0) and the app (1.4.0) together.
- **The server can no longer send a command by itself.** Each command is signed by the phone and checked by the agent; the server only passes it on. A hacked server cannot create, change or replay one. It still sees parameters and results.
- `POST /api/v1/commands` takes `payload`, `signature` and `key` instead of `cmd_id`, `agent_id` and `parameters`. An older app gets `400 INVALID_PARAMETER` and must be updated. An older agent receives nothing: `409 AGENT_OUTDATED`.
- New hidden command `trust_phone`: asks a PC if it knows this phone, and opens the approval window on that PC.
- Dashboard: the command buttons are gone, with `POST /api/commands`. State, logs, results, pairing, rename and revoke stay.
- No migration, no new pairing.

## 1.0.1 — 2026-12-23
No change to the server itself.
- Docs: `network_devices` gives `scanned` and `gateway` from agent 1.1.0, and follows the real network mask.
- Demo: the simulated network returns both fields.

## 1.0.0 — 2026-12-22
First stable version. Same behaviour as 0.24.0. No migration.
- Docs: `PROTOCOLE.md` gives the real size limit of an agent message (it still said 8 MB).

## 0.24.0 — 2026-12-22
0.23.0 is the agent update, in its own pull request.
- **The HACK lock can be turned off for one PC, from one phone** (`PUT /api/v1/unlock/lock`). Turning it off needs a challenge signed with the phone's fingerprint or PIN; a HACK signature is refused. Turning it back on needs nothing and locks the PC at once. The setting survives a restart. Other phones and other PCs keep their lock; a phone paired again starts with every lock on.
- With the lock off, that PC no longer locks after 5 minutes, and that phone's token alone is enough to control it.
- `GET /api/v1/agents`: new field `lock`, for the phone that asks. Migration 006 adds the table `lock_off`.
- Journal: a phone turns a lock off or on.

## 0.22.0 — 2026-12-22
0.21.0 is the agent update, in its own pull request.
- **HACK is now a real lock.** A phone's token is no longer enough to control a PC: the phone signs a one-time challenge with a key that its fingerprint or PIN unlocks (`POST /api/v1/unlock/challenge`, then `POST /api/v1/unlock`). Until then, sending a command, reading a result or a file, and routines answer `423 LOCKED`. Each PC is unlocked separately, and locks again after 5 minutes without use or when the server restarts.
- **Every phone must be paired again once**, with app 0.34.0 or later: pairing now sends the phone's public key (`unlock_key`). An older app can no longer pair or send commands. PCs are not affected. Migration 005 adds the key to the devices table.
- Local detection: when `HOST` opens the server to the network, it answers phones that look for it (UDP 3000). It is off on a VPS behind Caddy.
- Dashboard: the window of an Application code shows the server address to compare with the one on the phone.
- Journal: a phone unlocks a PC, or fails to.

## 0.20.0 — 2026-12-22
- `DELETE /api/v1/me`: a device revokes its own token. The app will use it for "Forget this pairing".
- Commands are limited per app: 60 at once, then 3 per second. Beyond that, `429 TOO_MANY_COMMANDS`, before the request body is read. The dashboard is not limited.
- Wrong tokens are limited per address: after 30 in a minute, every token from that address gets `429 TOO_MANY_ATTEMPTS` until the minute ends, on the API and on the agent WebSocket.
- Results kept in memory (files, screenshots, shell) take 200 MB at most in total. The oldest go first.
- New alert `paired` when a phone or a PC is paired. The app shows it from its next version; older ones ignore it. Migration 004 rebuilds the alerts table and keeps its content.
- `shell`: the command line, its folder and its output are no longer written to the database, only their length. The output stays in memory for 5 minutes, like a screenshot. Lines already stored are not erased: they leave after 30 days as before, and daily backups follow.

## 0.19.0 — 2026-12-22
- `launch_app` and `open_url` move from Media to Intel, next to the other commands that act on the PC session. Media keeps sound and playback only.
- Dashboard: durations use the app's format, `2 h 05 min` and `1 d 4 h` (were `2h 05m` and `1d`).

## 0.18.1 — 2026-12-22
- The Power category has its own icon, `standby` (a power symbol); `shutdown` keeps `power`, drawn bigger. An app older than 0.31.0 does not have `standby` and shows the info icon on the POWER tab.
- Dashboard icons redrawn like the app: `rename`, `power`, `blackout`, `server_red`, `reboot`, `play`. `blackout_off` removed.

## 0.18.0 — 2026-12-21
- `screamer`: new optional parameter `face`, `howler` (default) or `smiler`. The dashboard shows it as a list.

## 0.17.0 — 2026-12-21
- New POWER command `screamer` (held to run), next to BSOD: a face and a scream on every screen of the PC. New icon `screamer`, simulator support.

## 0.16.0 — 2026-12-21
- `file_get`: files up to 100 MB (was 25 MB), timeout 300 s (was 120 s). New limits `DOWNLOAD_BYTES_MAX` and `AGENT_MESSAGE_BYTES_MAX` (the agent WebSocket accepts a 100 MB file in base64). `drop_file` and app requests keep 25 MB.
- Simulator: `file_get` follows the same 100 MB limit.

## 0.15.3 — 2026-12-21
- Dashboard favicon: the new Nexus logo (`\\N` in a hexagon) replaces the temporary server icon.

## 0.15.2 — 2026-12-21
- `eavesdrop`: removed the `save` parameter (the recording feature is gone). The command now takes no parameters, so the earlier `hidden`-parameter workaround is removed too.

## 0.15.1 — 2026-12-21
- `eavesdrop`: the `save` parameter is now marked `hidden`, so the app never shows a text field for it. It is still set by the REC button on the live screen.

## 0.15.0 — 2026-12-21
- New command `eavesdrop` (Intel): live PC-microphone listening, polled like `live_stats`. `volatile`, so the audio is never written to the server's history. Optional `save` records a clip on the PC.

## 0.14.0 — 2026-12-21
- New POWER command `bsod` (held to run): a fake blue screen on the PC. Hidden `bsod_close` and `bsod_status` close it and say whether it is up, for how long and on how many screens. New icon `bsod`, simulator support.

## 0.13.0 — 2026-12-20
- `shell`: new optional parameter `cwd` (260 characters max), the folder the command starts in, for the app's console.
- New command `blackout` (POWER, a toggle) and hidden `blackout_status` (5 s, never written to disk), with the `blackout` icon and simulator support.

## 0.12.1 — 2026-12-18
- `media_previous`, `media_play_pause` and `media_next` icons are back to the earlier ones.

## 0.12.0 — 2026-12-18
- Routines: `GET/POST /api/v1/routines`, `PUT/DELETE /api/v1/routines/:id`, stored per PC (migration 003). Steps are checked when saved; only catalogue commands marked `routine: true` (no result page) are allowed. 1 to 12 steps, 30 routines per PC, `held` when a step asks for confirmation. New error codes `ROUTINE_NOT_FOUND` and `TOO_MANY_ROUTINES`.
- New hidden command `event_log` (never written to disk) for the Profiler's \\LOGS page.
- Daily SQLite backup: a consistent copy (`VACUUM INTO`) in `data/backups/` at start and then once a day, 7 kept. `BACKUP_DIR` and `BACKUP_KEEP` change that.
- New icons: `routine`, `close_square`, and the new `transfer`.
- Simulator: two ready-made routines on Desktop PC (Movie, Leaving) and a fake 7-day event log.

## 0.11.0 — 2026-12-18
- New hidden commands: `now_playing`, `audio_outputs`, `file_search`, `file_rename`, `file_delete` (to the Recycle Bin).
- New command `audio_output_set` (media, `OUTPUT`, icon `audio_output`) with the new parameter type `audio_device`.
- `drop_file` takes an optional `path` (a folder of the user folder) and is now hidden: Files' TRANSFER page uses it.
- New outline icons: `media_previous`, `media_play_pause`, `media_next`, `media_launch`, `audio_output`, `headphones`, `search`, `rename`, `trash`.
- Simulator: a Spotify-like player (play/pause and next change it), three audio outputs, and search, rename, delete and upload into a folder on the fake user folder.
- Tests added (49 pass).

## 0.10.0 — 2026-12-18
- New command `open_url` (media, `OPEN_URL`, icon `open_url`): parameter `url`, type `url`, only http or https, 2048 characters max. No `file:`, `javascript:`, `ms-settings:` or other link that would start a program.
- Power timer: `shutdown`, `restart` and `sleep` take an optional `delay` (new type `minutes`: 5 to 180, steps of 5). New hidden commands `timer_status` and `timer_abort`. See PROTOCOLE.md, "Minuterie d'alimentation".
- LAST RUN (`GET /api/v1/commands`) now also returns each run's `parameters`, so the app can pre-fill the last input.
- Simulator: `open_url`, and a timer that behaves like the agent (one per PC, `NO_TIMER` when there is none).
- Tests added (47 pass).

## 0.9.4 — 2026-12-18
- Dashboard: download the Windows agent (`GET /api/agent/download`), stamped with the server's public address; from an agent pairing code, the code is stamped too, so a double-click on the PC pairs and installs it.
- `agent/` holds the standalone `NexusAgent.exe` (not in git); `AGENT_EXE` in `.env` to put it elsewhere. Tests added.

## 0.9.3 — 2026-12-17
- Short names: Port scan is now `SMAP`, Network scan is now `DISCOVER`.
- Processes and Kill a process use the new `processes` icon (stacked windows); the gear stays for Settings.
- New "PC unavailable" icons (`computer_off`, `computer_off_red`): a dashed outline, no cross.
- Demo: the simulated port scan takes 0.5 to 1.8 s, so the app's loader (after 1 s) can be seen.

## 0.9.2 — 2026-12-17
- `GET /api/v1/commands?agent_id=…&cmd_id=…[&limit=1..10]`: the latest runs of one command on one PC by this app, results included (the app's LAST RUN). Test added.

## 0.9.1 — 2026-12-17
- Catalogue: each command has a `tag`, a short upper-case name for the app's labels (`NET_SCAN`, `SHELL`, `PREVIOUS`, `PLAY_PAUSE`, `NEXT`, `LAUNCH`; otherwise the label in capitals).
- Screenshot is last in Intel.

## 0.9.0 — 2026-12-17
- The Screen category is gone: `screenshot` moves to Intel; `screen_list` and `live_feed` are hidden.
- Category icons: Network uses the router, Intel the spider. `network_devices` gets a new "devices" icon.

## 0.8.2 — 2026-12-17
- New phone icon (clean slab: plain outline, speaker slot and home bar, no waves).

## 0.8.1 — 2026-12-17
- `screen_list` is shown in the menu as "Screens".
- Simulator: a `.env` file in Documents, screen positions (x, y) in `screen_list`.

## 0.8.0 — 2026-12-16
- `clipboard_set` (private text, only its length is kept) and `clipboard_get`.
- `file_list`, `file_get`, `file_preview` on paths relative to the user folder.
- Download commands: file bytes served on `GET /commands/:id/file`.
- `process_list` and `process_kill`.
- Shared limits module, documentation and tests.

## 0.7.0 — 2026-12-16
- Screenshot of chosen screens (`screens` parameter); `screen_list`.

## 0.6.1 — 2026-12-16
- MEDIA order: tracks first, then sound.

## 0.6.0 — 2026-12-16
- `volume_set` (exact level), hidden `volume_get`, `drop_file` from the phone (contents never stored).
- Screen and Media tab icons; docs for files and volume.

## 0.5.0 — 2026-12-16
- Five categories (Power, Screen, Network, Intel, Media); Whisper; `live_stats` hidden; \NEXUS name.

## 0.4.0 — 2026-12-16
- `profile` command; Network scan with the spider icon; Lock.
- Traceroute goes back to the sender by default (with a test).
- Viewfinder screenshot icon; `network_devices` documents partial results and the PC itself.

## Before 0.4.0 — 2026-12-16
- Alerts, `live_stats`, `network_devices`, icons; support for the v0.6 app (wheel, profiler, HUD, home network, sounds).
- Baseline server.
