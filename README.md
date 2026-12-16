# Agent Windows Nexus

L'agent C# qui relie un PC Windows au serveur Nexus. Il suit `docs/PROTOCOLE.md` du serveur (protocole version 1).

Version 0.2.0 : appairage, connexion WebSocket, et tout le catalogue du serveur sauf `live_feed` (pas encore défini côté serveur).

## Comment il tourne

C'est un programme console normal, lancé dans la session de l'utilisateur. Sa fenêtre affiche le journal en direct ; la fermer, ou Ctrl+C, arrête l'agent. Le même journal est écrit dans `%LOCALAPPDATA%\Nexus\agent.log`.

Il tourne dans la session, et non comme service Windows, parce que verrouiller l'écran, capturer le bureau ou afficher un message n'est possible que depuis la session. Conséquence : rien ne marche avant l'ouverture de session.

## Prérequis

- Windows 10 ou 11
- Le SDK .NET 10 pour compiler : `winget install Microsoft.DotNet.SDK.10`

## Compiler et lancer

```powershell
cd src\NexusAgent
dotnet build -c Release
```

L'exécutable est dans `src\NexusAgent\bin\Release\net10.0-windows\NexusAgent.exe`.

1. Dans le tableau de bord du serveur, créer un code d'appairage de type agent.
2. Appairer le PC, une seule fois :
   ```powershell
   .\NexusAgent.exe pair http://127.0.0.1:3000 K7QF-2M9X
   ```
3. Lancer l'agent :
   ```powershell
   .\NexusAgent.exe
   ```
4. Pour qu'il se lance à chaque ouverture de session (sa fenêtre s'ouvrira alors toute seule) :
   ```powershell
   .\NexusAgent.exe autostart on
   ```
   `autostart off` l'enlève. On le voit aussi dans Gestionnaire des tâches > Applications de démarrage.

## Fichiers

Tout est dans `%LOCALAPPDATA%\Nexus` :

| Fichier | Contenu |
|---|---|
| `config.json` | Adresse du serveur, identité de l'appareil, applications, shell |
| `token.bin` | Le jeton, chiffré avec DPAPI : illisible depuis un autre compte Windows ou un autre PC |
| `agent.log` | Le journal, remplacé par `agent.log.old` au-delà de 1 Mo |

## config.json

`pair` remplit `server`, `device_id` et `name`. Le reste se règle à la main, puis on relance l'agent. Un nouvel appairage garde `apps` et `shell`.

```json
{
  "server": "http://127.0.0.1:3000",
  "device_id": "AGENT-001",
  "name": "PC Bureau",
  "apps": [
    { "id": "firefox", "name": "Firefox", "path": "C:\\Program Files\\Mozilla Firefox\\firefox.exe" },
    { "id": "notepad", "name": "Notepad", "path": "C:\\Windows\\notepad.exe", "arguments": ["C:\\notes.txt"] }
  ],
  "shell": false
}
```

- `apps` : les applications de `launch_app`. Le serveur ne reçoit que `id` et `name`. `path` doit mener à un `.exe` ; les `arguments` sont passés un par un. Sans application, `launch_app` n'est pas annoncée.
- `shell` : `true` active la commande `shell` (cmd.exe). Faux par défaut, et réglable uniquement ici : quelqu'un qui prendrait le contrôle du serveur ne peut pas l'activer.

## Comportement réseau

- Le jeton part dans l'en-tête `Authorization`, jamais dans l'URL.
- Après une coupure, l'agent se reconnecte en doublant l'attente : 1 s, 2 s, 4 s, jusqu'à 30 s.
- Un ping WebSocket toutes les 20 s détecte une connexion morte (Wi-Fi coupé, sortie de veille).
- Il signale au serveur les ouvertures, verrouillages et déverrouillages de session (`SessionWatcher.cs`), pour l'alerte du téléphone. Son propre démarrage avec la session compte comme une ouverture. Un événement survenu hors connexion part au retour du serveur (20 au plus).
- Il s'arrête sans insister si le serveur refuse le jeton (`401`), s'il est révoqué (`4001`, le jeton est alors effacé), remplacé par une autre connexion (`4000`), ou si le protocole ne correspond pas (`4002`, `4003`).

## Le code

| Fichier | Rôle |
|---|---|
| `Program.cs` | Point d'entrée et sous-commandes |
| `Pairing.cs` | Échange du code d'appairage contre le jeton |
| `TokenStore.cs` | Jeton chiffré avec DPAPI |
| `AgentConfig.cs`, `AgentPaths.cs` | Configuration et emplacements |
| `AgentConnection.cs` | WebSocket : `hello`, réception des commandes, réponses, reconnexion |
| `Commands/` | Une classe par commande (ou par famille : alimentation, audio, média), et `CommandRegistry`, la liste fermée annoncée au serveur |
| `Native.cs` | Les fonctions Windows appelées directement |
| `SessionWatcher.cs` | Événements de session Windows envoyés au serveur |
| `Autostart.cs` | Démarrage avec la session, par la clé `Run` de l'utilisateur |

Ajouter une commande : écrire une classe qui implémente `ICommand` dans `Commands/`, puis l'ajouter dans `CommandRegistry.Create()`. Ses paramètres se lisent avec `Parameters.Read(parameters, "nom1", …)`, qui refuse toute clé non déclarée.

## Résultats des commandes

| `cmd_id` | Résultat |
|---|---|
| `shutdown`, `restart`, `sleep` | `{ "accepted": true }`, envoyé **avant** d'agir |
| `screenshot` | `{ "mime": "image/jpeg", "data", "screens", "width", "height" }` : tous les écrans, ou ceux de `screens` (« 1,2 ») côte à côte ; `NO_SUCH_SCREEN` si un numéro n'existe pas, `SCREEN_UNAVAILABLE` si la session est verrouillée |
| `screen_list` | `{ "screens": [{ "number", "width", "height", "primary" }] }`, numérotés de gauche à droite |
| `ping` sans `host` | `{ "reply": "pong" }` |
| `ping` avec `host` | `{ "host", "sent", "received", "average_ms" }`, ou `HOST_UNREACHABLE` |
| `traceroute` | `{ "host", "address", "reached", "hops": [{ "hop", "address", "ms" }] }`, 30 sauts au plus ; sans hôte saisi, le serveur envoie l'adresse de l'appareil qui a lancé la commande |
| `port_scan` | `{ "open": [{ "port", "protocol", "process" }] }` : TCP en écoute et UDP de ce PC, comme `netstat -ano` |
| `mute`, `volume_set`, `volume_get` | `{ "volume", "muted" }` ; `mute` bascule, `volume_set` règle le niveau exact `level` (0 à 100, rétablit le son), `volume_get` lit seulement |
| `drop_file` | `{ "name", "folder", "size" }` : le fichier `data` (base64, 25 Mo au plus) enregistré sous `name` dans Téléchargements\NEXUS ; seul le nom est gardé, jamais un chemin, et un fichier existant n'est jamais écrasé (« nom (2).ext ») |
| `clipboard_set` | `{ "length" }` : `text` remplace le texte du presse-papiers ; le journal ne garde que sa longueur. `CLIPBOARD_BUSY` si un autre programme le tient ouvert |
| `clipboard_get` | `{ "text", "length", "truncated" }`, 100 000 caractères au plus ; `CLIPBOARD_EMPTY` sans texte |
| `file_list` | `{ "path", "entries": [{ "name", "kind", "size", "items", "modified", "created" }], "truncated" }` : un dossier du dossier de l'utilisateur, dossiers d'abord, 500 éléments au plus ; `kind` vaut `folder`, `text`, `image` ou `other`. Ni éléments cachés ou système, ni liens symboliques ou jonctions |
| `file_get` | `{ "name", "size", "mime", "modified", "data" }` : le fichier `path` entier en base64, 25 Mo au plus (`FILE_TOO_BIG`) |
| `file_preview` | texte : `{ "kind": "text", "name", "size", "text", "truncated" }`, le premier Mo (UTF-8 ou BOM, sinon page de code Windows) ; image : `{ "kind": "image", "name", "size", "mime", "data" }`, 10 Mo au plus ; autre : `NOT_PREVIEWABLE` |
| `process_list` | `{ "processes": [{ "name", "count", "cpu_percent", "ram_mb", "path", "killable" }] }` : regroupés par nom, processeur mesuré sur 0,5 s ; `killable` est faux pour une autre session, le dossier Windows, ou l'agent lui-même |
| `process_kill` | `{ "name", "killed", "remaining" }` : toutes les copies du programme `name` ; `NO_SUCH_PROCESS`, ou `NOT_KILLABLE` si une seule copie est protégée |
| `profile` | `{ "system": { "hostname", "os", "cpu", "cores", "memory_gb", "memory_used_percent" }, "session": { "user", "domain", "locked", "idle_seconds", "uptime_seconds" }, "network": { "interface", "description", "ipv4", "gateway", "dns", "mac", "speed_mbps" } }` ; une partie illisible vaut `null` |
| `live_stats` | `{ "cpu_percent", "ram_used_mb", "ram_total_mb", "net_rx_kbps", "net_tx_kbps", "cpu_temp_c" }` ; la température vaut `null` si Windows ne l'expose pas (compteur « Thermal Zone Information ») |
| `network_devices` | `{ "subnet", "devices": [{ "ip", "mac", "name", "vendor", "self" }], "partial" }` : une requête ARP par adresse du /24 privé de la carte principale (une vraie carte Ethernet ou Wi-Fi passe avant un VPN ou une carte virtuelle), aucun port sondé ; 64 threads dédiés, 18 s au plus, `partial` si le temps a manqué ; fabricant d'après la liste IEEE (`Resources/oui.txt.gz`), `NO_NETWORK` hors réseau privé |
| `message_box` | `{ "shown": true, "text" }`, sans attendre qu'on ferme la fenêtre |
| `lock` | `{ "locked": true }`, ou `LOCK_FAILED` |
| `media_play_pause`, `media_previous`, `media_next` | `{ "pressed": true }` |
| `launch_app` | `{ "app_id", "name", "pid" }`, `UNKNOWN_APP` ou `LAUNCH_FAILED` |
| `shell` | `{ "exit_code", "stdout", "stderr" }`, arrêtée au bout de 55 s (`TIMEOUT`) |

Les chemins (`path`) sont relatifs au dossier de l'utilisateur (`C:\Users\nom`). L'agent les vérifie lui-même : ni `..`, ni lecteur, ni lien symbolique ou jonction en chemin. Tout ce qui sortirait de ce dossier est refusé avec `OUTSIDE_USER_FOLDER`.

Une commande que l'agent n'annonce pas est refusée avec `NOT_ALLOWED`, un paramètre invalide avec `INVALID_PARAMETER`, une erreur imprévue avec `AGENT_ERROR`.
