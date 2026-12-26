# Agent Windows Nexus

L'agent C# qui relie un PC Windows au serveur Nexus. Il suit `docs/PROTOCOLE.md` du serveur (protocole version 1).

Version : voir `CHANGELOG.md`. Appairage, connexion WebSocket, et tout le catalogue du serveur sauf `live_feed` (pas encore défini côté serveur).

## Comment il tourne

Depuis 0.8.0, l'agent est une application sans fenêtre : il tourne en arrière-plan, sans console, et se lance tout seul à chaque ouverture de session Windows.

- **Démarrage** : par la clé `Run` de l'utilisateur (`HKCU\Software\Microsoft\Windows\CurrentVersion\Run`). Pas besoin de droits administrateur, et on le voit dans Gestionnaire des tâches > Applications de démarrage.
- **Surveillance** : la clé lance une petite surveillance silencieuse qui lance l'agent lui-même (deux `NexusAgent.exe` dans le Gestionnaire des tâches, c'est normal). Si l'agent plante, elle le relance après 5 s, puis 10, 20… jusqu'à 5 min entre deux essais ; après 10 min sans plantage, on repart de 5 s. Elle ne le relance pas quand il s'arrête pour de bon (jeton révoqué, PC non appairé, protocole différent) ; si l'agent ne peut pas démarrer, un message Windows le dit.
- **Pourquoi pas un service Windows** : un service tourne dans la session 0, sans bureau. Captures d'écran, verrouillage, volume, presse-papiers et messages n'y marchent pas. Une tâche planifiée « à l'ouverture de session » aurait demandé les droits administrateur, et sa relance après échec ne voit pas un plantage du programme. La clé `Run` + la surveillance font la même chose, sans droits particuliers. Conséquence, comme avant : rien ne marche avant l'ouverture de session.
- **Faux réveils évités** : seul le lancement à l'ouverture de session envoie l'événement `logon` au téléphone ; une relance après plantage ou un `start` n'en envoient pas.
- Tout est écrit dans `%LOCALAPPDATA%\Nexus\agent.log` (les lignes de la surveillance commencent par `Watchdog:`).

## Le plus simple : télécharger depuis le tableau de bord

Le serveur (0.9.4 et plus) propose l'agent au téléchargement : un seul `NexusAgent.exe` d'environ 37 Mo, .NET inclus, rien d'autre à installer. Il contient déjà l'adresse du serveur, et le code d'appairage s'il a été téléchargé depuis la fenêtre d'un code agent.

1. Dans le tableau de bord : **Add a device** > Agent > **Download the agent with this code** (ou **Downloads** sur la fiche du serveur, le code sera alors demandé).

   Sans accès au tableau de bord : https://github.com/Artiqk/Nexus/releases/download/agent/NexusAgent.exe, qui demande l'adresse du serveur et le code.
2. Double-cliquer sur le fichier. Une fenêtre appaire le PC, copie l'agent dans `%LOCALAPPDATA%\Nexus\bin`, l'ajoute au démarrage de Windows et le lance. Le fichier téléchargé peut ensuite être supprimé.
3. SmartScreen (« Éditeur inconnu ») : **Informations complémentaires** > **Exécuter quand même**. L'exécutable n'est pas signé ; Defender peut aussi demander une exclusion.

Mise à jour : télécharger la nouvelle version et double-cliquer dessus. L'appairage est gardé, sauf si le fichier a été téléchargé avec un code : le PC est alors appairé à ce serveur. L'ancienne version est arrêtée et remplacée. `NexusAgent.exe setup` fait la même chose en ligne de commande.

Construire l'exécutable autonome (à déposer dans `agent/` du serveur) :

```powershell
cd src\NexusAgent
dotnet publish -c Release -r win-x64 -o publish
```

Ça marche aussi depuis Linux ou macOS.

## Prérequis

- Windows 10 ou 11
- Le SDK .NET 10 pour compiler : `winget install Microsoft.DotNet.SDK.10`

## Compiler

```powershell
cd src\NexusAgent
dotnet build -c Release
```

L'exécutable est dans `src\NexusAgent\bin\Release\net10.0-windows\`. Copier tout ce dossier à un endroit fixe, par exemple `C:\Nexus\Agent` : Windows relancera l'agent depuis là à chaque démarrage.

## Installer

Dans PowerShell, depuis ce dossier :

1. Dans le tableau de bord du serveur, créer un code d'appairage de type agent.
2. Appairer le PC, une seule fois :
   ```powershell
   .\NexusAgent.exe pair http://127.0.0.1:3000 K7QF-2M9X
   ```
3. Installer : démarrage silencieux à chaque ouverture de session, et lancement tout de suite :
   ```powershell
   .\NexusAgent.exe install
   ```
4. Vérifier :
   ```powershell
   .\NexusAgent.exe status
   ```

L'agent étant une application sans fenêtre, PowerShell n'attend pas sa réponse : l'invite peut s'afficher avant ses lignes. Appuyer sur Entrée pour la retrouver, ou ajouter `| Out-Host` à la commande pour que PowerShell attende.

## Commandes

| Commande | Effet |
|---|---|
| `setup` | Appaire si besoin, copie l'exécutable dans `%LOCALAPPDATA%\Nexus\bin`, l'installe et le lance. Ce que fait un double-clic sur l'exécutable téléchargé. |
| `install` | Démarrage à chaque ouverture de session + lancement tout de suite. Arrête d'abord une version qui tournerait déjà (mise à jour). |
| `uninstall` | Arrête l'agent et le retire du démarrage. L'appairage et `config.json` restent dans `%LOCALAPPDATA%\Nexus` ; supprimer ce dossier pour tout effacer. |
| `start` / `stop` | Démarre / arrête l'agent en arrière-plan, sans toucher au démarrage automatique. Double-cliquer sur `NexusAgent.exe` revient à `start` (ou à `setup` si le PC n'est pas appairé, ou pour un exécutable téléchargé lancé hors de son dossier d'installation). |
| `status` | Appairage, état, démarrage automatique et dernières lignes du journal. |
| `console` | Lance l'agent dans sa propre fenêtre avec le journal en direct, comme avant 0.8.0 (arrêter d'abord l'agent en arrière-plan avec `stop`). Ctrl+C ou fermer la fenêtre l'arrête. |
| `pair <serveur> <code>` | Appaire ce PC. |
| `keygen <fichier>` | Crée la clé qui signe les mises à jour, une seule fois (voir « Mettre à jour »). |
| `sign <fichier>` | Signe cet exécutable avec cette clé. |

`autostart on` et `autostart off` marchent encore : ce sont `install` et `uninstall`.

## Mettre à jour

Depuis 1.6.0, l'agent se met à jour depuis le téléphone, si l'exécutable a été compilé avec une clé publique dans `UpdateKey.cs`. Rien ne démarre tout seul : l'app montre qu'une version attend, et UPDATE se maintient. Une version plus ancienne demande une dernière installation à la main.

### Préparer la clé, une seule fois

1. Sur son propre PC, jamais sur le serveur : `NexusAgent.exe keygen E:\nexus-update.pem`, de préférence sur une clé USB. Le dossier de l'utilisateur est refusé, car le téléphone et le serveur peuvent y lire des fichiers.
2. Coller la clé publique affichée dans `src/NexusAgent/UpdateKey.cs`. Elle n'est pas secrète.
3. Garder une copie hors ligne du fichier et du mot de passe. Sans eux, chaque PC redemande une installation à la main ; avec eux et le contrôle du serveur, quelqu'un peut installer ce qu'il veut sur tous les PC.

### Publier une version

Augmenter `<Version>` et fusionner dans `testing` suffit : GitHub compile, signe et dépose l'agent sur le VPS (`server/docs/DEPLOIEMENT.md`). La clé et son mot de passe y sont donc aussi, dans les secrets de l'environnement `production`. À la main :

1. Augmenter `<Version>` dans `NexusAgent.csproj`, puis `dotnet publish -c Release -r win-x64 -o publish`.
2. Sur le PC qui a la clé : `NexusAgent.exe sign E:\nexus-update.pem`, avec l'exécutable qui vient d'être compilé. Il écrit `NexusAgent.exe.json` à côté.
3. Copier les deux fichiers dans le dossier `agent/` du serveur, le `.exe` puis le `.json`.

### Ce que fait chaque PC

- Il ne demande rien au serveur avant la commande `agent_update`, signée par le téléphone et portant la version montrée à l'écran.
- Il refuse une mauvaise signature, un fichier modifié, une autre version que celle demandée, ou une version qui n'est pas plus récente.
- L'agent redémarre, pas Windows. Une minuterie d'alimentation continue ; un JAMMER ou un WHISPER affiché se ferme.
- La nouvelle version va dans son propre dossier, `%LOCALAPPDATA%\Nexus\bin\<version>`. L'ancienne n'est ni déplacée ni modifiée.
- La surveillance met la nouvelle à l'essai. Une connexion tenue 30 s l'adopte, et la clé `Run` pointe alors vers elle. Si elle s'arrête avant, ou n'arrive pas à se connecter alors que le serveur répond (5 contrôles de suite, un par minute), l'ancienne revient. On peut réessayer depuis le téléphone.
- `config.json` n'est jamais modifié : une mise à jour ne peut pas changer le réglage de `shell`.

Tout est écrit dans `agent.log`. Le mode `console` ne se met pas à jour.

### À la main

Copier les nouveaux fichiers par-dessus l'ancien dossier après `.\NexusAgent.exe stop` (Windows refuse de remplacer un exécutable en cours), puis `.\NexusAgent.exe install`.

## Fichiers

Tout est dans `%LOCALAPPDATA%\Nexus` :

| Fichier | Contenu |
|---|---|
| `config.json` | Adresse du serveur, identité de l'appareil, applications, shell |
| `token.bin` | Le jeton, chiffré avec DPAPI : illisible depuis un autre compte Windows ou un autre PC |
| `cipher.bin` | La clé d'identité du PC pour SEC_CHAT, chiffrée avec DPAPI ; effacée, le téléphone demande s'il faut croire la nouvelle |
| `bin\` | L'agent installé, et un dossier par version reçue |
| `update.json` | La dernière mise à jour reçue |
| `agent.log` | Le journal, remplacé par `agent.log.old` au-delà de 1 Mo |

## config.json

`pair` remplit `server`, `device_id` et `name`. Le reste se règle à la main, puis on relance l'agent. Un nouvel appairage garde `apps`, `shell` et `phones`.

```json
{
  "server": "http://127.0.0.1:3000",
  "device_id": "AGENT-001",
  "name": "PC Bureau",
  "apps": [
    { "id": "firefox", "name": "Firefox", "path": "C:\\Program Files\\Mozilla Firefox\\firefox.exe" },
    { "id": "notepad", "name": "Notepad", "path": "C:\\Windows\\notepad.exe", "arguments": ["C:\\notes.txt"] }
  ],
  "shell": false,
  "phones": {
    "MFkwEwYHKoZIzj0CAQYI...": "Pixel 8"
  }
}
```

- `apps` : des applications à ajouter à celles du menu Démarrer, que `launch_app` connaît déjà (un programme portable, ou des arguments). Le serveur ne reçoit que `id` et `name`. `path` doit mener à un `.exe` ; les `arguments` sont passés un par un.
- `shell` : `true` active la commande `shell` (cmd.exe et Windows PowerShell). Faux par défaut, et réglable uniquement ici : quelqu'un qui prendrait le contrôle du serveur ne peut pas l'activer.
- `phones` : les téléphones approuvés dans la fenêtre de l'agent, clé publique et nom. L'agent refuse toute commande signée par une autre clé. Pour retirer un téléphone, supprimer sa ligne et relancer l'agent.

## Comportement réseau

- Le jeton part dans l'en-tête `Authorization`, jamais dans l'URL.
- `http://` est refusé hors du réseau local, à l'appairage comme au démarrage (`ServerAddress.cs`) : le jeton serait lisible en chemin.
- Après une coupure, l'agent se reconnecte en doublant l'attente : 1 s, 2 s, 4 s, jusqu'à 30 s.
- Un ping WebSocket toutes les 20 s détecte une connexion morte (Wi-Fi coupé, sortie de veille).
- Il signale au serveur les ouvertures, verrouillages et déverrouillages de session (`SessionWatcher.cs`), pour l'alerte du téléphone. Son propre démarrage avec la session compte comme une ouverture. Un événement survenu hors connexion part au retour du serveur (20 au plus).
- Il s'arrête sans insister si le serveur refuse le jeton (`401`), s'il est révoqué (`4001`, le jeton est alors effacé), remplacé par une autre connexion (`4000`), ou si le protocole ne correspond pas (`4002`, `4003`).

## Le code

| Fichier | Rôle |
|---|---|
| `Program.cs` | Point d'entrée et sous-commandes |
| `Pairing.cs` | Échange du code d'appairage contre le jeton |
| `ServerAddress.cs` | Quelles adresses `http://` sont locales |
| `TokenStore.cs` | Jeton chiffré avec DPAPI |
| `AgentConfig.cs`, `AgentPaths.cs` | Configuration et emplacements |
| `AgentConnection.cs` | WebSocket : `hello`, réception des commandes, réponses, reconnexion |
| `Commands/` | Une classe par commande (ou par famille : alimentation, audio, média), et `CommandRegistry`, la liste fermée annoncée au serveur |
| `SignedCommands.cs` | Vérifie la signature de chaque commande, et garde les téléphones approuvés |
| `CipherLine.cs`, `CipherIdentity.cs` | SEC_CHAT : chiffrement de la discussion, clé d'identité du PC (`cipher.bin`, DPAPI) |
| `Native.cs` | Les fonctions Windows appelées directement |
| `SessionWatcher.cs` | Événements de session Windows envoyés au serveur |
| `Autostart.cs` | Démarrage avec la session, par la clé `Run` de l'utilisateur |
| `Watchdog.cs` | La surveillance : lance l'agent, le relance s'il plante, signal d'arrêt partagé |
| `Commands/AgentUpdateCommand.cs`, `UpdateFiles.cs` | Mise à jour : télécharge et vérifie ; ses fichiers sur le disque. L'essai et le retour en arrière sont dans `Watchdog.cs` |
| `UpdateManifest.cs`, `UpdateKey.cs`, `UpdateSigning.cs` | Contrôle de la signature, clé publique, `keygen` et `sign`. Vérifiés par `dotnet run --project tests` |
| `Setup.cs`, `Embedded.cs` | Installation en un double-clic ; réglages ajoutés par le serveur à la fin de l'exécutable |
| `Terminal.cs` | Rattache les sous-commandes à la console qui les lance (l'agent n'a pas de fenêtre) |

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
| `file_get` | `{ "name", "size", "mime", "modified", "stream" }` : décrit le fichier `path`, 1 Go au plus (`FILE_TOO_BIG`) ; `FileUploads.cs` l'envoie ensuite quand le serveur le demande. Serveur d'avant 1.2.0 : le fichier dans `data`, en base64, 100 Mo au plus |
| `file_preview` | texte : `{ "kind": "text", "name", "size", "text", "truncated" }`, le premier Mo (UTF-8 ou BOM, sinon page de code Windows) ; image : `{ "kind": "image", "name", "size", "mime", "data" }`, 10 Mo au plus ; autre : `NOT_PREVIEWABLE` |
| `process_list` | `{ "processes": [{ "name", "count", "cpu_percent", "ram_mb", "path", "killable" }] }` : regroupés par nom, processeur mesuré sur 0,5 s ; `killable` est faux pour une autre session, le dossier Windows, ou l'agent lui-même |
| `process_kill` | `{ "name", "killed", "remaining" }` : toutes les copies du programme `name` ; `NO_SUCH_PROCESS`, ou `NOT_KILLABLE` si une seule copie est protégée |
| `profile` | `{ "system": { "hostname", "os", "cpu", "cores", "memory_gb", "memory_used_percent" }, "session": { "user", "domain", "locked", "idle_seconds", "uptime_seconds" }, "network": { "interface", "description", "ipv4", "gateway", "dns", "mac", "speed_mbps" } }` ; une partie illisible vaut `null` |
| `live_stats` | `{ "cpu_percent", "ram_used_mb", "ram_total_mb", "net_rx_kbps", "net_tx_kbps", "cpu_temp_c" }` ; la température vaut `null` si Windows ne l'expose pas (compteur « Thermal Zone Information ») |
| `network_devices` | `{ "subnet", "scanned", "gateway", "devices": [{ "ip", "mac", "name", "vendor", "self" }], "partial" }` : une requête ARP par adresse du réseau privé de la carte principale, selon son masque, un /22 au plus (`scanned` : la partie balayée) (une vraie carte Ethernet ou Wi-Fi passe avant un VPN ou une carte virtuelle), aucun port sondé ; un thread dédié pour 4 adresses (256 au plus pour un /22), 18 s au plus, `partial` si le temps a manqué ; fabricant d'après la liste IEEE (`Resources/oui.txt.gz`), `NO_NETWORK` hors réseau privé |
| `message_box` | `{ "shown": true, "text" }`, sans attendre qu'on le ferme : le message prend tous les écrans jusqu'à une touche ou un clic (Échap à tout moment) ; session verrouillée, il attend le déverrouillage ; plusieurs messages passent l'un après l'autre |
| `lock` | `{ "locked": true }`, ou `LOCK_FAILED` |
| `jammer` | `{ "up", "mode", "elapsed_s", "remaining_s", "total_s", "screens" }` : une fenêtre de l'agent couvre chaque écran (`blackout`, `bsod` ou `update`), rien ne plante ni ne s'installe. Échap et Alt+F4 ne ferment pas : `off` l'arrête, ou la fin de `duration`, ou 2 min sans serveur. `SESSION_LOCKED`, `JAMMER_FAILED` |
| `jammer_status` | la même description, `{ "up": false }` si rien n'est affiché |
| `cipher` | `{ "chat", "key", "ephemeral", "signature" }` : ouvre la fenêtre de discussion chiffrée (`server/docs/PROTOCOLE.md`) ; `CHAT_BUSY` si un autre téléphone discute déjà |
| `cipher_wait`, `cipher_send`, `cipher_close` | reçoit, envoie, coupe ; `CHAT_CLOSED` si la discussion n'existe plus |
| `screamer` | `{ "shown": true, "screens", "sound" }` : un visage et un cri sur tous les écrans pendant 2,6 s, son à 60 % puis remis comme avant (`sound` est faux sans sortie audio) ; `face` : `howler` (par défaut) ou `smiler` ; `SESSION_LOCKED`, `SCREAMER_BUSY` ou `SCREAMER_FAILED` |
| `media_play_pause`, `media_previous`, `media_next` | `{ "pressed": true }` |
| `app_list` | `{ "apps": [{ "id", "name" }] }` : les applications de `config.json` et du menu Démarrer |
| `launch_app` | `{ "app_id", "name", "pid" }`, `UNKNOWN_APP`, `UNKNOWN_PROGRAM` (`run:calc.exe`, sans dossier ni option), `PROGRAM_BLOCKED` (`logoff.exe`) ou `LAUNCH_FAILED` |
| `shell` | `{ "exit_code", "stdout", "stderr" }`, la sortie part aussi au fur et à mesure ; arrêtée au bout de 10 minutes (`TIMEOUT`) |

Les chemins (`path`) sont relatifs au dossier de l'utilisateur (`C:\Users\nom`). L'agent les vérifie lui-même : ni `..`, ni lecteur, ni lien symbolique ou jonction en chemin. Tout ce qui sortirait de ce dossier est refusé avec `OUTSIDE_USER_FOLDER`. Le téléphone ne peut ni déposer ni renommer dans `AppData`, dans les dossiers de profil de PowerShell, ni un nom qui commence par un point (`PROTECTED_FOLDER`).

Une commande que l'agent n'annonce pas est refusée avec `NOT_ALLOWED`, un paramètre invalide avec `INVALID_PARAMETER`, une erreur imprévue avec `AGENT_ERROR`.
