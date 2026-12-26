# Changelog — Nexus agent (Windows)

## 1.12.0 — 2026-12-26
Update the server first (1.11.0). The iPhone app 1.13.0 shows the new parts.
- **SHELL sends its output while the command runs**, twice a second at most.
- **SHELL can use Windows PowerShell 5.1** instead of cmd. It follows the same `"shell": true` in `config.json`, and starts without your profile. `.ps1` scripts follow the execution policy of the PC.
- A command can run for 10 minutes instead of 55 seconds. It goes on if the connection drops, for 10 minutes at most.
- A very long output keeps its end instead of its start.
- Fixed: a command that leaves a program open, such as `start notepad`, answered only once that program was closed.
- Fixed: in the console, a `for` loop stopped after its first turn.

## 1.11.2 — 2026-12-26
Server and app unchanged.
- SEC_CHAT: once the line is cut, the red cross closes the window at once instead of doing nothing until the countdown ends.

## 1.11.1 — 2026-12-26
Server and app unchanged.
- **Fixed for real: SEC_CHAT opens above the window you are typing in.** The fix of 1.11.0 did not work on Windows. The window that approves a new phone gets the same correction.
- The text field says `click to answer` until you click the chat. It showed a cursor although what you typed went to the other window.
- **The phone's name no longer shows in SEC_CHAT.** The window, its messages and its opening say `Anonymous`.

## 1.11.0 — 2026-12-26
Server and app unchanged.
- **Fixed: SEC_CHAT could open behind other windows.** It now goes above all of them, still without taking the keyboard, and comes back on top when a message arrives. Its opening animation and the window that approves a new phone had the same flaw, and are fixed too.

## 1.10.0 — 2026-12-26
Server and app unchanged. No rebuild needed on a PC unless you want this cleanup.
- **Eavesdrop listens silently, on purpose.** The notice the docs promised never actually showed (the code that drew it was never called). Removed that dead code and corrected the docs. A phone with the Eavesdrop right can open the mic with nothing shown on the PC.

## 1.9.0 — 2026-12-26
Needs server 1.8.0 and iPhone app 1.11.0 for ABORT. Mockup: `1-abort-v1.png` (`nexus/maquettes-abort/`).
- **The phone can stop a running command.** DISCOVER, TRACEROUTE, PING and the download of UPDATE stop on the way. SHELL closes the program and everything it started. What a command had already done is not undone.
- A command that cannot be cut, such as SCREENSHOT, SCREAMER or LAUNCH once Windows has been asked, ends normally and gives its real result.
- CIPHER is now SEC_CHAT, in the window too. A line cut during the opening animation no longer shows the window.

## 1.8.0 — 2026-12-26
Needs server 1.7.0 and iPhone app 1.10.0. Mockups: `3-pc-v2.png` and `6-icon-v3.png`, choice K (`nexus/maquettes-chat/`).
- **CIPHER: an encrypted chat with an approved phone.** The phone opens it, and a window appears on the PC with nothing to accept. Enter sends. The red cross or Alt+F4 cuts the line on both sides, and so do 2 minutes without the phone.
- Messages are encrypted from end to end (P-256, HKDF-SHA256, AES-256-GCM) with new keys for each chat. The keys and the messages stay in memory and disappear with the window: nothing is written to disk.
- The PC proves who it is with an identity key, created the first time and kept in `cipher.bin`, encrypted with DPAPI. The phone remembers it. If that file is deleted, the phone asks whether to trust the new key.
- One chat at a time. The same phone replaces its own chat; another phone gets `CHAT_BUSY`.

## 1.7.0 — 2026-12-25
Needs server 1.6.0 and iPhone app 1.9.0. Mockups: `6-jammer-v5.png` (`nexus/maquettes-jammer/`).
- New commands `jammer` and `jammer_status`. A window covers every screen, cursor hidden, in one of three modes: `blackout` (all black), `bsod` (the fake crash) or `update` (a fake Windows update whose % never ends). Nothing crashes, installs or restarts.
- Esc and Alt+F4 do nothing. It stops from the phone (`mode: off`), at the end of `duration` (5 to 180 minutes) if one was given, or after 2 minutes without the server. Ctrl+Alt+Del still works: it belongs to Windows.
- The windows come back on top when another program takes the front, and follow screens that disappear and come back.
- `blackout` sends the "off" signal once. If a monitor wakes up, it shows only black, and the signal is not repeated: that would switch it on and off again and again.
- Removed: `blackout`, `blackout_status`, `bsod`, `bsod_close`, `bsod_status`. `jammer` replaces them.

## 1.6.0 — 2026-12-25
Needs server 1.5.0. Install it by hand one last time on each PC. Mockup: `nexus/maquettes-update/`.
- **Update from the phone.** `agent_update` downloads the version shown on the phone, checks it, and restarts the agent. The agent never asks for an update by itself, and Windows does not restart.
- The new version must be signed with the owner's key (`keygen`, `sign`), which never goes on the server. A wrong signature, a changed file, another version than the one approved, or an older one is refused.
- The new version is on trial until it holds its connection for 30 s. If it crashes or cannot connect while the server answers, the old one comes back.
- Without a public key in `UpdateKey.cs`, updates stay off and the phone shows nothing.

## 1.5.0 — 2026-12-25
Mockup in the Nexus project files: `2-takeover.mp4` (`nexus/maquettes-whisper/`), without the label and the sender.
- **WHISPER takes over every screen** instead of opening a small box. The screen tears, the Nexus triangles cover it, and the message lands in big blocks, one per sentence, the last one in red. Nothing says where it comes from.
- It stays until someone presses a key or clicks, once the whole message is shown. Escape closes it at any time. The screen then comes back as it was.
- The text gets smaller to fit, up to 500 characters. It is shown in capitals. Alphabets missing from the pixel font use Segoe UI.
- On a locked PC the message waits for the unlock. Several messages show one after the other.

## 1.4.0 — 2026-12-25
Needs server 1.4.0 for the list of apps.
- **LAUNCH works without `config.json`.** `app_list` gives the apps of the Start menu, and `launch_app` starts them. The phone only gets a name and a fingerprint, never a path. The apps of `config.json` stay in the list, for portable programs or arguments.
- `launch_app` also starts a program by its name (`calc.exe`), looked up in the Windows folders and among the programs registered with Windows. No folder, no options. `logoff.exe` is refused: it closes the session at once.
- **A phone can no longer add or rename files where they would run by themselves** (`PROTECTED_FOLDER`): `AppData` (Start menu, startup), the PowerShell profile folders, and names starting with a dot. Without this, a phone could launch a file it had just sent.

## 1.3.0 — 2026-12-25
- **Files up to 1 GB, PC to phone** (needs server 1.2.0). `file_get` only describes the file. When the phone downloads it, the agent sends the raw bytes in small pieces over its own HTTPS connection. The file is never held in memory and there is no base64.
- A cut download resumes from any byte, unless the file changed on the PC.
- The server can only ask for a file that an approved phone has just requested, and the path is checked again each time.
- The PC does not go to sleep while a file is being sent.
- With an older server, `file_get` works as before: base64, 100 MB at most.

## 1.2.2 — 2026-12-25
- `restart` (now or with a timer) uses `shutdown.exe /g` instead of `/r`: Windows signs the last user back in and locks the PC, so the agent comes back by itself. It also reopens the apps that support it.
- This needs Windows' automatic restart sign-on, which some PCs turn off. Without it, someone still has to sign in, as before. It does not apply if the user had signed out.

## 1.2.1 — 2026-12-23
- An agent downloaded **with a code** now pairs the PC with that server, even if the PC was already paired. It used to keep the old pairing and ignore the code. Apps, shell and approved phones are kept. If the code is refused, the old pairing stays and the update goes on.
- Downloaded without a code, it is still a plain update: the pairing is kept.
- The PC gets a new entry on the server. Revoke the old one in the dashboard.

## 1.2.0 — 2026-12-23
Mockup in the Nexus project files: `signed-v1.png` (`nexus/maquettes-signed/`). Needs server 1.1.0 and app 1.4.0: update the three together. The pairing is kept.
- **The agent only obeys a phone approved on this PC.** Each command carries the phone's signature. The agent refuses a command that is unsigned, changed, meant for another PC, older than 5 minutes or already received. A hacked server can no longer send one.
- New command `trust_phone`: a window shows the code of an unknown phone, with **Refuse** and **Approve**. Approve only if the phone shows the same code. Closing the window or 2 minutes without an answer refuses. After 3 refusals in 10 minutes, no more windows.
- Approved phones are in `config.json`, under `phones`. To remove one, delete its line and restart the agent. A new pairing keeps them.

## 1.1.0 — 2026-12-23
- `network_devices` follows the real network mask. It always scanned the 254 addresses around the PC, so it missed devices on a network wider than /24 without saying so. Now up to a /22 (1022 addresses); on a wider network, the /22 around the PC.
- The result gives the real `subnet`, the part `scanned`, and the `gateway` address. The PC's own /24 is scanned first, in case time runs out.
- A /22 sends about four times more ARP requests than before, from up to 256 threads instead of 64. A /24 behaves as before.

## 1.0.0 — 2026-12-22
First stable version. Same behaviour as 0.18.0. The pairing is kept.

## 0.18.0 — 2026-12-22
- Plain `http://` is refused outside the local network, at pairing and at start (it was only a warning): the token would be readable on the way. The token is not sent. Still allowed: `localhost`, private addresses (`10.x`, `172.16` to `172.31`, `192.168.x`, local IPv6), names ending in `.local`, `.lan` or `.home.arpa`, and names without a dot.
- **A PC paired with an `http://` address on the internet stops connecting after this update.** Give the server `https://`, then pair the PC again.

## 0.17.0 — 2026-12-21
- `screamer`: second face. The optional parameter `face` picks `howler` (the first one, default) or `smiler`. Same scream, shake and flashes.

## 0.16.1 — 2026-12-21
- Blackout: the screens command now goes through a hidden window of the agent instead of being broadcast to every open window, where a single app reacting to it could turn the screens back on right away.

## 0.16.0 — 2026-12-21
- New command `screamer`: a face jumps out on every monitor with a scream, shaking and flashing in negative, for 2.6 s. It closes by itself; Esc or Alt+F4 closes it sooner. Image and sound are original and embedded in the agent.
- During the scream the PC is unmuted and set to 60 %, then put back as it was, unless someone changed the volume meanwhile. Never more than 3 flashes per second.
- A locked PC answers `SESSION_LOCKED`.

## 0.15.0 — 2026-12-21
- `file_get`: files up to 100 MB (was 25 MB, `Limits.DownloadMaxBytes`). `drop_file` keeps 25 MB. Needs server 0.16.0, which accepts the larger message.

## 0.14.3 — 2026-12-21
- Eavesdrop: each poll now returns a `levels` array (one value per waveform bar), computed from the current audio chunk, instead of a single `level`. The app's bars bounce in place with the live sound.

## 0.14.2 — 2026-12-21
- Eavesdrop: removed the clip recording (the `save` parameter and the WAV written to Downloads\NEXUS). Live listening is unchanged; the PC still shows its notice when listening starts.
- Eavesdrop: the waveform level is now scaled to about −12 dBFS full scale instead of the full 16-bit range, so normal microphone input moves the oscilloscope much more.

## 0.14.1 — 2026-12-21
- BSOD: the blue screen now takes the foreground. Before, Windows kept the app you were using in front (keyboard focus, taskbar above, Esc not reaching the blue screen).

## 0.14.0 — 2026-12-21
- New command `eavesdrop`: listens to the PC's default microphone live and streams it in short PCM chunks the phone plays back. The agent keeps the mic open only while the phone keeps asking, and releases it a few seconds after the last request. With `save=1` it also writes a WAV to Downloads\NEXUS and returns its path when stopped. The agent shows a notice on the PC itself when listening starts and when recording starts, so it can never run silently.

## 0.13.0 — 2026-12-21
- New commands `bsod`, `bsod_close` and `bsod_status`: a fake Windows 10/11 blue screen on every monitor, on top of everything, cursor hidden, the % creeping up to 100. It is only a window of the agent: nothing crashes and no app closes. Esc or Alt+F4 closes it on the PC.

## 0.12.0 — 2026-12-20
- `shell` takes an optional `cwd`: the command starts in that folder (or the user folder if it does not exist), and the result carries `cwd`, the folder after the command, so the app's console keeps the folder between commands. Without `cwd`, nothing changes.
- New commands `blackout` and `blackout_status`. `blackout` puts every screen to sleep (`SC_MONITORPOWER`, like after the Windows idle delay; the PC keeps running), or wakes them if the agent turned them off. Any mouse or keyboard input after the blackout means Windows woke the screens on the PC: the state says so with `woken_s`.

## 0.11.0 — 2026-12-18
- New command `event_log`: the last 7 days from the System and Application logs (boots, shutdowns and who asked, sleep and wake, unexpected shutdowns, blue screens, program crashes and hangs, Windows updates), plus up-since time, crashes over 7 days and a pending restart (read from the registry). No admin rights needed; the Security log (failed sign-ins) is not read.

## 0.10.0 — 2026-12-18
- `now_playing`: what Windows' media controls show (app, title, artist, position, duration), from the Windows media session API. The agent now targets Windows 10 2004 (build 19041) or later.
- `audio_outputs` and `audio_output_set`: list the active outputs (name, adapter, kind) and make one the default for all three Windows roles.
- `file_search` (names in a folder and below, 50 results, 8 s), `file_rename` (never moves or overwrites), `file_delete` (Recycle Bin only, never a permanent delete). Like the other file commands, they all stay inside the user folder.
- `drop_file` takes an optional `path`, so Files can send into the folder you're in.

## 0.9.0 — 2026-12-18
- New command `open_url`: opens an http or https link in the default browser (anything else is refused).
- Power timer: `shutdown`, `restart` and `sleep` with `delay` (5 to 180 minutes) answer right away and act later. Shut down and restart are handed to Windows (`shutdown.exe /t`), so they still happen if the agent stops; sleep is counted by the agent and picked up again if the agent restarts. One timer at a time, kept in `%LOCALAPPDATA%\Nexus\timer.json`.
- New commands `timer_status` (action, due time, seconds left, total) and `timer_abort` (`NO_TIMER` when there is none). A power command run right away cancels the timer first.

## 0.8.1 — 2026-12-18
- Standalone exe: `dotnet publish -r win-x64` gives one `NexusAgent.exe` (about 37 MB, .NET included).
- Reads the server address (and pairing code) that the server appends to the exe when downloaded from the dashboard.
- `setup`, and a double-click on the downloaded exe: pairs (asking only for what is missing, 3 tries), copies itself to `%LOCALAPPDATA%\Nexus\bin`, adds itself to Windows startup and starts. Run again on a newer download to update; the pairing is kept.

## 0.8.0 — 2026-12-18
- Runs silently in the background: no console window (WinExe).
- Starts at each Windows logon (`install`), with no admin rights, in the user's session so screenshots, lock, volume and clipboard keep working.
- Watchdog: restarts the agent if it crashes (5 s, then doubling up to 5 min); does not restart after a revoked token, a missing pairing or a protocol mismatch, and shows a Windows message if the agent cannot start.
- New commands: `install`, `uninstall`, `start`, `stop`, `status`; `console` runs it the old way, in a window with the live log. `autostart on|off` still works.
- The `logon` session event is only sent on a real logon, never on a restart after a crash.
- Crashes are written to agent.log.

## 0.7.1 — 2026-12-17
- `file_preview` opens files by their content: text (`.env`, files without an extension…) or images (PNG, JPEG, GIF, BMP, WEBP).
- `screen_list` returns each screen's position (x, y).

## 0.7.0 — 2026-12-16
- `clipboard_set` and `clipboard_get` (Win32, message-only window).
- `file_list`, `file_get`, `file_preview` inside the user folder only; links refused.
- `process_list` grouped by name with CPU over 0.5 s; `process_kill`.
- Command ids and size limits in one place.

## 0.6.1 — 2026-12-16
- `volume_set` no longer fails when the sound was not muted (S_FALSE is not an error).

## 0.6.0 — 2026-12-16
- Screenshot of chosen screens (stitched); `screen_list`.

## 0.5.0 — 2026-12-16
- `volume_set` (exact level), `volume_get`, `drop_file` into Downloads\NEXUS.

## 0.4.0 — 2026-12-16
- `profile` command: system, session and network at once.

## 0.3.1 — 2026-12-16
- Home network: dedicated ARP threads, 18 s budget, physical adapter preferred.

## Before 0.3.1 — 2026-12-16
- `live_stats`, `network_devices`, session events; support for the v0.6 app.
- Baseline agent.
