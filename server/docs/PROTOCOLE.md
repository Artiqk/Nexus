# Protocole Nexus, version 1

Ce document est la référence pour écrire l'agent C# et l'application Android. Un test vérifie que les commandes et les codes d'erreur listés ici sont bien ceux du code.

Tout est en JSON, encodé en UTF-8. Les dates sont des millisecondes depuis 1970.

## 1. Appairage (agent et application)

L'administrateur crée un code dans le tableau de bord. L'appareil l'échange une seule fois :

```
POST /api/v1/pairing
{ "code": "K7QF-2M9X" }
```

Une application ajoute `unlock_key`, sa clé publique de déverrouillage (voir « Déverrouillage ») : EC P-256, SPKI en base64. Sans elle, `400 INVALID_PARAMETER`, et le code reste valable.

```
201
{ "device_id": "AGENT-001", "type": "agent", "name": "PC Bureau", "token": "nxs_..." }
```

Le jeton n'est donné qu'à ce moment-là. À stocker chiffré : DPAPI (`ProtectedData`) sous Windows, une clé du Keystore sous Android.

Toutes les requêtes suivantes portent l'en-tête :

```
Authorization: Bearer nxs_...
```

Jamais le jeton dans l'URL : les URL finissent dans les logs.

`http://` n'est accepté par l'agent que sur le réseau local (`localhost`, adresses privées, noms en `.local`, `.lan`, `.home.arpa` ou sans point). Partout ailleurs, `https://`.

Après 30 jetons refusés en une minute depuis une même adresse IP, tous ceux de cette adresse reçoivent `429 TOO_MANY_ATTEMPTS` jusqu'à la fin de la minute, valables ou non. Ce n'est pas une révocation : garder le jeton et réessayer plus tard.

### Trouver le serveur sur le réseau local

Pour ne pas taper l'adresse, l'application envoie `NEXUS?1` en UDP à `255.255.255.255`, port 3000 (toujours ce port, même si `PORT` change). Le serveur répond à l'expéditeur :

```
{ "nexus": 1, "name": "HOME-SERVER", "url": "http://192.168.1.10:3000", "port": 3000 }
```

`url` vaut `PUBLIC_URL`, ou `null` si elle n'est pas réglée : prendre alors l'adresse d'où vient la réponse, avec `port`. Le serveur ne répond qu'aux adresses privées, et seulement si `HOST` l'ouvre au réseau.

N'importe quelle machine du réseau peut répondre à sa place. L'application montre donc l'adresse et n'envoie rien avant que l'utilisateur ne le demande ; le tableau de bord affiche la bonne adresse à côté du code.

## 2. API REST (application)

| Route | Effet |
|---|---|
| `GET /api/v1/me` | L'appareil connecté (aussi ouverte aux agents) |
| `DELETE /api/v1/me` | L'appareil révoque son propre jeton, répond `204` (aussi ouverte aux agents) |
| `GET /api/v1/agent-update` | Agents seulement : la dernière version signée (voir « Mise à jour de l'agent ») |
| `GET /api/v1/agent-update/file` | Agents seulement : son exécutable |
| `GET /api/v1/catalogue` | Catégories et commandes : libellés, `tag` (nom court en majuscules, ex. `SMAP`, `DISCOVER`), icônes, paramètres, `confirm`, `planned`, `hidden`, `routine` |
| `GET /api/v1/agents` | Les agents, leur état, les commandes et applications de chacun, et `update` : la version plus récente à installer (`agent_update`), ou `null` |
| `GET /api/v1/agents/:id` | Un agent |
| `POST /api/v1/unlock/challenge` | Demande un défi pour déverrouiller un PC (voir « Déverrouillage ») |
| `POST /api/v1/unlock` | Déverrouille un PC avec le défi signé |
| `PUT /api/v1/unlock/lock` | Coupe ou remet le verrou d'un PC pour ce téléphone |
| `POST /api/v1/commands` | Envoie une commande, répond `202` tout de suite |
| `GET /api/v1/commands/:request_id` | Son état, et son résultat une fois finie |
| `POST /api/v1/commands/:request_id/abort` | Demande au PC d'arrêter cette commande, répond `202` (voir « Arrêter une commande ») |
| `GET /api/v1/commands/:request_id/file` | Le fichier rendu par `file_get` ou `file_preview`, en octets (voir « Fichiers ») |
| `GET /api/v1/commands[?agent_id=…]` | Les 50 dernières commandes de cette application (LOGS), vers tous les PC ou vers celui-là, sans ses relectures automatiques (`now_playing`, `timer_status`, `live_stats`, `cipher_wait`…). `process_list` et `eavesdrop`, relancées en continu par leur page, ne comptent qu'une fois par visite |
| `GET /api/v1/commands?agent_id=…&cmd_id=…[&limit=1..10]` | Les derniers lancements de cette commande sur ce PC par cette application, résultats compris (LAST RUN) |
| `GET /api/v1/alerts` | Alertes : PC en ligne ou hors ligne, sessions Windows (voir plus bas) |
| `GET /api/v1/routines?agent_id=…` | Les routines d'un PC (voir plus bas) |
| `POST /api/v1/routines` | Crée une routine, répond `201` |
| `PUT /api/v1/routines/:id` | La remplace (nom, étapes, options) |
| `DELETE /api/v1/routines/:id` | La supprime, répond `204` |

Envoyer une commande :

```
POST /api/v1/commands
{ "payload": "{\"agent_id\":\"AGENT-001\",\"cmd_id\":\"ping\",\"parameters\":{\"host\":\"1.1.1.1\"},\"at\":1765890000000,\"nonce\":\"b1c9...\"}",
  "signature": "MEUCIQ...", "key": "MFkwEwYH..." }
```

La commande est dans `payload`, signée par le téléphone : voir « Commandes signées ».

```
202
{ "request_id": "f55fe7e1-...", "status": "waiting", ... }
```

Puis interroger `GET /api/v1/commands/:request_id` (toutes les 300 à 500 ms) jusqu'à `done` ou `failed`.

Une application peut envoyer 60 commandes d'un coup, puis 3 par seconde. Au-delà : `429 TOO_MANY_COMMANDS`, et la commande n'est pas enregistrée.

`cmd_id` désigne le type de commande, `request_id` un envoi précis.

### Droits d'un téléphone (serveur 1.9.0)

Réglés dans le tableau de bord : tous les PC, ou une liste de commandes PC par PC. Un téléphone qui vient d'être appairé n'a aucun droit. L'application n'a rien à vérifier elle-même :

- Un PC sans aucun droit n'est pas dans `GET /api/v1/agents`, et répond `404 AGENT_NOT_FOUND` partout ailleurs. Ses alertes, ses routines et les commandes déjà envoyées ne sont plus données.
- Pour un PC permis, `commands` ne contient que les commandes accordées. Les autres sont refusées avec `409 COMMAND_NOT_ALLOWED`, pour les envoyer comme pour lire un ancien résultat. `apps` est vide sans `launch_app`, `update` est `null` sans `agent_update`.
- Une routine n'est donnée que si chacune de ses étapes est permise ; sinon `404 ROUTINE_NOT_FOUND`.
- Dans le catalogue, `rights` donne les droits dont un seul suffit pour une commande cachée (`timer_status` suit `shutdown`, `restart` ou `sleep`). `inside` et `sensitive` ne servent qu'au tableau de bord.

L'agent ne connaît pas ces droits : il obéit à tout téléphone approuvé sur le PC.

### Arrêter une commande (serveur 1.8.0, agent 1.9.0)

`POST /api/v1/commands/:request_id/abort`, sans corps, par le téléphone qui l'a envoyée. Seulement si `can_abort` vaut `true` dans `/agents` ; sinon `409 AGENT_OUTDATED`. La réponse dit que la demande est partie, pas que la commande est arrêtée : continuer à lire `GET /api/v1/commands/:request_id`. Elle finit `failed` avec `ABORTED` si le PC l'a arrêtée, ou avec son vrai résultat si c'était trop tard ou si elle ne peut pas être coupée. Ce qu'elle avait déjà fait n'est pas annulé.

### Lire la sortie d'une commande en cours (serveur 1.11.0, agent 1.12.0)

Pendant que `shell` tourne, `GET /api/v1/commands/:request_id` donne aussi `output` : `{ "stdout", "stderr" }`, la fin de ce qui est déjà écrit (16 000 caractères chacun). Chaque lecture remplace la précédente. `null` avant la première ligne, avec un agent plus ancien, et une fois la commande finie : `result` porte alors la sortie, ou l'échec sans elle.

### Commandes signées

Le serveur transmet les commandes, il ne peut ni en créer ni en changer une : le téléphone signe chacune d'elles, et c'est l'agent qui vérifie.

- `payload` : un texte JSON, `{ "agent_id", "cmd_id", "parameters", "at", "nonce" }`. `at` est l'heure du téléphone en millisecondes, `nonce` un identifiant unique (64 caractères au plus). Le serveur et l'agent le lisent tel qu'il a été signé, sans jamais le réécrire.
- Texte signé, en UTF-8 : `nexus-command:1:` suivi de `payload`. ECDSA P-256 avec SHA-256, signature DER en base64.
- `key` : la clé publique des commandes du téléphone, SPKI en base64. Ce n'est pas `unlock_key` : celle-ci ne signe qu'après l'empreinte, celle des commandes signe tant que le PC est déverrouillé.
- L'agent garde les clés approuvées dans son `config.json`. Une clé inconnue n'a droit qu'à `trust_phone`.
- Il refuse un `payload` fait pour un autre PC, signé à plus de 5 minutes de son heure ou avant son propre démarrage, ou un `nonce` déjà vu.

**Approuver un téléphone.** Après chaque déverrouillage, le téléphone envoie `trust_phone` sans paramètre : `{ "approved": true }`, et il continue. Sinon il montre son code et renvoie `trust_phone` avec `name` : l'agent ouvre une fenêtre sur le PC avec le même code, et répond `{ "approved": true }`, ou échoue avec `PHONE_REFUSED`, `APPROVAL_TIMEOUT` (2 minutes), `APPROVAL_BUSY` (une fenêtre est déjà ouverte) ou `APPROVAL_BLOCKED` (3 demandes sans approbation en 10 minutes).

Le code vient de la clé seule, des deux côtés : les 80 premiers bits du SHA-256 de la clé (les octets SPKI), 5 bits par caractère, dans l'alphabet `23456789ABCDEFGHJKLMNPQRSTUVWXYZ`, en quatre groupes de quatre. Un serveur qui donnerait sa propre clé ferait apparaître un autre code.

Un agent qui n'annonce pas `trust_phone` ne vérifie pas les signatures : le serveur ne lui envoie rien (`409 AGENT_OUTDATED`).

### Déverrouillage

Le jeton seul ne suffit pas à commander un PC. Le téléphone prouve d'abord que son propriétaire est là : il signe un défi avec une clé du Keystore que seuls l'empreinte ou le code du téléphone débloquent.

```
POST /api/v1/unlock/challenge
{ "agent_id": "AGENT-001" }
→ { "challenge": "q1w2...", "expires_in": 30000 }

POST /api/v1/unlock
{ "agent_id": "AGENT-001", "signature": "MEUCIQ..." }
→ { "idle_ms": 300000 }
```

- Texte signé, en UTF-8 : `nexus-unlock:1:<device_id>:<agent_id>:<challenge>`. ECDSA P-256 avec SHA-256, signature DER en base64.
- Un défi sert une seule fois, même raté. Après 10 refus en une minute, `429 TOO_MANY_ATTEMPTS` pour ce téléphone.
- Le PC reste ouvert à ce téléphone tant qu'il s'en sert. Après `idle_ms` sans requête sur ce PC, ou après un redémarrage du serveur, il se reverrouille.
- PC verrouillé : `423 LOCKED` pour envoyer une commande, lire un résultat ou un fichier, et pour les routines. La liste des agents, les alertes et `GET /api/v1/commands` sans filtre (sans résultats) restent ouvertes.
- Verrou coupé : `PUT /api/v1/unlock/lock` avec `{ "agent_id": "AGENT-001", "on": false, "signature": "MEUCIQ..." }` → `{ "lock": false }`. La signature porte sur `nexus-lock-off:1:<device_id>:<agent_id>:<challenge>`, avec un défi demandé comme ci-dessus : une signature de déverrouillage est refusée. Le réglage vaut pour ce téléphone et ce PC, et survit à un redémarrage. Ce PC ne se reverrouille plus, et `POST /api/v1/unlock` l'ouvre sans signature.
- Remettre le verrou (`"on": true`) ne demande pas de signature, et reverrouille le PC tout de suite.
- `lock`, dans `GET /api/v1/agents`, dit si le verrou est actif pour ce téléphone (`true` par défaut).
- Téléphone appairé sans clé (avant le serveur 0.22.0) : `403 PAIR_AGAIN`. Il faut l'appairer à nouveau.

### Alertes

Le téléphone apprend sans le demander qu'un PC passe en ligne ou hors ligne, ou qu'une session Windows s'ouvre ou se déverrouille. Pas de service de notification extérieur : une requête longue.

```
GET /api/v1/alerts
→ { "cursor": 41, "alerts": [] }

GET /api/v1/alerts?after=41&wait=25
→ { "cursor": 42, "alerts": [{ "id": 42, "at": 1765890000000, "kind": "session", "agent_id": "AGENT-001", "agent_name": "Desktop PC", "detail": { "event": "unlock", "user": "antoine", "session_id": 1 } }] }
```

Sans `after`, la réponse est immédiate et donne le curseur actuel : on écoute à partir de maintenant. Avec `after`, le serveur répond dès qu'une alerte arrive, ou au bout de `wait` secondes (25 au plus) avec une liste vide. Relancer aussitôt avec le nouveau `cursor` : il peut avancer même si la liste est vide.

`kind` vaut `online`, `offline`, `session` ou `paired`. Pour `paired`, un appareil vient d'être appairé : `agent_id` et `agent_name` sont les siens, même si c'est un téléphone, et `detail` vaut `{ "type": "application" }` ou `{ "type": "agent" }`. Seuls les téléphones qui ont tous les PC la reçoivent. Ignorer un `kind` inconnu. Une coupure de moins de 20 secondes ne produit aucune alerte, ni au départ ni au retour. Après un redémarrage du serveur, un PC déjà signalé en ligne revient sans alerte.

### Routines

Une suite de commandes d'un PC, enregistrée sur le serveur et jouée par le téléphone : il envoie chaque étape avec `POST /api/v1/commands`, attend sa fin, puis passe à la suivante. Le serveur ne lance rien lui-même.

```
POST /api/v1/routines
{ "agent_id": "AGENT-001", "name": "Movie", "stop_on_failure": true, "wait_between": false,
  "steps": [{ "cmd_id": "volume_set", "parameters": { "level": "30" } }, { "cmd_id": "launch_app", "parameters": { "app_id": "vlc" } }] }
→ 201 { "id": 3, "agent_id": "AGENT-001", "name": "Movie", "steps": [...], "stop_on_failure": true, "wait_between": false, "held": false, "created_at": ..., "updated_at": ... }
```

- Seules les commandes marquées `routine: true` dans le catalogue servent d'étape : celles qui n'ont pas de page de résultat. Leurs paramètres sont vérifiés à l'enregistrement.
- Une étape peut porter `note` (40 caractères au plus) : le texte que le téléphone affiche à côté d'elle, comme le nom d'une sortie audio.
- Nom de 1 à 24 caractères, 1 à 12 étapes, 30 routines par PC au plus (`TOO_MANY_ROUTINES`).
- `held` vaut `true` si une étape demande une confirmation (`confirm`) : toute la routine se lance alors en tenant le bouton.
- `stop_on_failure` (par défaut `true`) arrête la routine à la première étape en échec ; `wait_between` attend 2 secondes entre deux étapes.

### États

| État | Sens |
|---|---|
| `waiting` | Envoyée à l'agent, qui n'a pas encore réagi |
| `running` | L'agent a commencé |
| `done` | Réussie, `result` est rempli |
| `failed` | Échouée, `error` contient `code` et `message` |

Un agent est `offline`, `online` ou `busy`. `busy` signifie « au moins une commande en cours ». Ce n'est pas un verrou : un agent peut en exécuter plusieurs à la fois.

### Erreurs

```
{ "error": { "code": "AGENT_OFFLINE", "message": "Desktop PC is offline." } }
```

Se fier à `code`, le texte peut changer.

| HTTP | Codes |
|---|---|
| 400 | `INVALID_JSON`, `INVALID_PARAMETER`, `UNKNOWN_COMMAND`, `INVALID_NAME`, `INVALID_TYPE` |
| 401 | `UNAUTHORIZED`, `INVALID_CODE` |
| 403 | `FORBIDDEN`, `UNLOCK_REFUSED`, `PAIR_AGAIN` |
| 404 | `NOT_FOUND`, `AGENT_NOT_FOUND`, `COMMAND_NOT_FOUND`, `DEVICE_NOT_FOUND`, `FILE_NOT_AVAILABLE`, `ROUTINE_NOT_FOUND` |
| 409 | `AGENT_OFFLINE`, `AGENT_OUTDATED`, `COMMAND_NOT_ALLOWED`, `TOO_MANY_ROUTINES` |
| 413 | `BODY_TOO_LARGE` |
| 423 | `LOCKED` |
| 429 | `TOO_MANY_ATTEMPTS`, `TOO_MANY_COMMANDS` |
| 500 | `INTERNAL_ERROR` |
| 501 | `NOT_IMPLEMENTED` |

`INVALID_NAME`, `INVALID_TYPE` et `DEVICE_NOT_FOUND` ne concernent que l'API du tableau de bord.

Une commande acceptée peut ensuite passer à `failed` avec : `TIMEOUT`, `AGENT_DISCONNECTED`, `SERVER_RESTARTED`, `SEND_FAILED`, `ABORTED`, ou un code choisi par l'agent.

## 3. WebSocket (agent)

Une seule route REST est réservée aux agents : `PUT /api/v1/uploads/:transfer_id` (voir « Gros fichiers »).

Connexion à `/ws/agent`, avec l'en-tête `Authorization`. En C# : `ClientWebSocket.Options.SetRequestHeader`.

### L'agent se présente, dans les 5 secondes

```
{
  "type": "hello",
  "protocol_version": 1,
  "agent_version": "0.1.0",
  "hostname": "PC-BUREAU",
  "os": "Windows 11",
  "commands": ["trust_phone", "ping", "lock", "launch_app"],
  "apps": [{ "id": "firefox", "name": "Firefox" }],
  "can_abort": true,
  "can_powershell": true
}
```

`can_abort` : cet agent comprend « abort » (voir « Le serveur arrête une commande »). `can_powershell` (agent 1.12.0) : `shell` accepte le paramètre `shell` ; sans lui, l'agent le refuse avec `INVALID_PARAMETER`.

`commands` est la liste de ce que **ce PC** accepte. `apps` est la liste des applications lançables, définie dans la configuration locale de l'agent : le serveur ne transmet qu'un identifiant, jamais un chemin. Celles du menu Démarrer se lisent à part, avec `app_list`.

### Le serveur envoie une commande

```
{ "protocol_version": 1, "type": "command", "request_id": "f55fe7e1-...", "payload": "{...}", "signature": "MEUCIQ...", "key": "MFkwEwYH...", "sender": "192.168.1.50", "stream": true }
```

`payload`, `signature` et `key` sont ceux du téléphone (voir « Commandes signées »). `request_id`, `sender` (l'adresse IP du téléphone, vue par le serveur) et `stream` ne sont pas signés : `sender` ne sert qu'à `traceroute` sans `host`, et `stream: true` dit que ce serveur sait demander un fichier à part (voir « Fichiers »).

Refus de l'agent : `BAD_SIGNATURE`, `WRONG_PC`, `EXPIRED`, `REPLAYED`, `PHONE_NOT_APPROVED`, `NOT_ALLOWED`.

### Le serveur arrête une commande

```
{ "protocol_version": 1, "type": "abort", "request_id": "f55fe7e1-..." }
```

L'agent interrompt la commande et répond `failed` avec `ABORTED`. Finie entre-temps ou inconnue, il ignore le message. Ce message n'est pas signé : un serveur peut déjà empêcher une commande d'arriver, et celui-ci ne peut rien lancer.

### L'agent répond

```
{ "type": "running", "request_id": "f55fe7e1-..." }
{ "type": "result", "request_id": "f55fe7e1-...", "status": "done", "result": { "reply": "pong" } }
```

Entre les deux, `shell` envoie ce qu'elle a déjà écrit, deux fois par seconde au plus et seulement si c'est nouveau. Chaque message porte la fin de la sortie entière, pas la suite du précédent ; le serveur en garde 20 000 caractères chacun, en mémoire, jusqu'au résultat :

```
{ "type": "output", "request_id": "f55fe7e1-...", "stdout": "Reply from 192.168.1.1…", "stderr": "" }
```

En cas d'échec :

```
{ "type": "result", "request_id": "f55fe7e1-...", "status": "failed", "error": { "code": "HOST_UNREACHABLE", "message": "..." } }
```

Au-delà d’environ 134 Mo par message (un fichier de 100 Mo en base64, plus 1 Mo), la connexion est coupée : voir `AGENT_MESSAGE_BYTES_MAX` dans `src/shared/limits.js`. Compresser les captures d'écran en JPEG.

### L'agent signale les sessions Windows

À tout moment après le `hello`, sans `request_id` :

```
{ "type": "session_event", "event": "unlock", "user": "antoine", "session_id": 1 }
```

`event` : `logon`, `logoff`, `lock`, `unlock`, `remote_connect`, `remote_disconnect`. `user` est facultatif (100 caractères au plus). Le serveur en garde 20 par minute et par agent au plus.

### Mise à jour de l'agent

Rien ne démarre tout seul. Le serveur compare la version de chaque agent à celle de `NexusAgent.exe.json`, posé à côté de l'exécutable, et la donne dans `update` (`GET /api/v1/agents`) si elle est plus récente et que l'agent annonce `agent_update`. Le téléphone envoie alors la commande signée `agent_update`, avec cette version. L'agent demande le manifeste, en HTTP, avec son jeton :

```
GET /api/v1/agent-update
→ { "version": "0.20.0", "size": 38797312, "sha256": "9f86d081…", "signature": "MEUCIQ…" }

GET /api/v1/agent-update/file
→ l'exécutable, en octets
```

`404` : aucune mise à jour sur ce serveur. `signature` est une signature ECDSA P-256 / SHA-256 (DER, en base64) du texte suivant, en UTF-8, chaque ligne finie par `\n` :

```
nexus-agent-update-v1
0.20.0
38797312
9f86d081…
```

Le serveur ne fait que transmettre : il n'a pas la clé. L'agent contrôle la signature avec la clé publique qu'il contient, puis la taille et le SHA-256 du fichier, et refuse une version qui n'est pas plus récente que la sienne. Il répond `done`, puis redémarre dans la nouvelle version. Si elle ne tient pas sa connexion, l'ancienne revient : `agent_version` et `connected_since` disent laquelle est là.

Codes d'échec : `UPDATE_NOT_FOUND` (rien sur le serveur), `UPDATE_CHANGED` (le serveur a maintenant une autre version que celle demandée), `UPDATE_REFUSED` (signature, fichier ou version), `UPDATE_FAILED` (téléchargement), `UPDATE_BUSY` (une mise à jour est déjà en cours).

### Codes de fermeture

| Code | Raison | Que faire |
|---|---|---|
| 1001 | Le serveur s'arrête | Se reconnecter |
| 4000 | Une autre connexion du même agent a pris la place | S'arrêter |
| 4001 | Appareil révoqué | S'arrêter, effacer le jeton |
| 4002 | Pas de `hello` à temps | Corriger l'agent |
| 4003 | `protocol_version` non gérée | Mettre l'agent à jour |

Un refus `401` à la connexion signifie que le jeton n'est plus valable : inutile d'insister. Dans les autres cas, se reconnecter en doublant l'attente (1 s, 2 s, 4 s, jusqu'à 30 s).

### Règles pour l'agent

1. Vérifier la signature, `cmd_id` et les paramètres lui-même, sans faire confiance au serveur.
2. Ne jamais construire une ligne de commande par concaténation : passer les arguments un par un (`ProcessStartInfo.ArgumentList`).
3. Pour `shutdown`, `restart` et `sleep`, envoyer `done` **avant** d'agir. Sinon la commande finit en `AGENT_DISCONNECTED`.
4. `shell` : absent de `commands` tant qu'il n'a pas été activé à la main sur le PC.

## 4. Commandes

| `cmd_id` | Paramètres | Délai max |
|---|---|---|
| `trust_phone` | `name` facultatif, 60 caractères max : demande l'approbation sur le PC | 130 s |
| `shutdown`, `restart`, `sleep` | `delay` facultatif : minutes, de 5 à 180 par pas de 5 ; vide, tout de suite | 10 s |
| `agent_update` | `version` : celle montrée sur le téléphone (voir « Mise à jour de l'agent ») | 600 s |
| `timer_status` | | 5 s |
| `timer_abort` | | 10 s |
| `screenshot` | `screens` facultatif : numéros d'écrans séparés par des virgules (`1,2`) ; vide, tous les écrans | 20 s |
| `screen_list` | | 5 s |
| `profile` | | 15 s |
| `event_log` | | 15 s |
| `live_stats` | | 5 s |
| `network_devices` | | 30 s |
| `ping` | `host` facultatif | 15 s |
| `traceroute` | `host` facultatif : vide, la route vers l'appareil qui envoie la commande | 90 s |
| `port_scan` | | 20 s |
| `mute`, `volume_get` | | 10 s |
| `volume_set` | `level`, entier de 0 à 100 | 10 s |
| `now_playing`, `audio_outputs` | | 5 s |
| `audio_output_set` | `id` : l'identifiant d'une sortie donné par `audio_outputs` | 10 s |
| `drop_file` | `name` (200 caractères max), `data` : le fichier en base64, 25 Mo max une fois décodé ; `path` facultatif : un dossier du dossier de l'utilisateur (vide, Téléchargements\NEXUS) | 120 s |
| `file_get` | `path` : un fichier du dossier de l'utilisateur, 1 Go max | 300 s |
| `file_list` | `path` facultatif : un dossier du dossier de l'utilisateur ; vide, le dossier lui-même | 15 s |
| `file_search` | `path` facultatif (dossier de départ), `query` : une partie du nom, 100 caractères max | 15 s |
| `file_rename` | `path` : un fichier ou un dossier, `name` : son nouveau nom (200 caractères max, sans dossier) | 15 s |
| `file_delete` | `path` : un fichier ou un dossier, envoyé à la Corbeille | 30 s |
| `file_preview` | `path` : un fichier texte ou image du dossier de l'utilisateur | 60 s |
| `clipboard_set` | `text`, 100 000 caractères max | 10 s |
| `clipboard_get` | | 10 s |
| `cipher` | `offer` : la clé de cette discussion, créée par le téléphone, SPKI en base64 | 10 s |
| `cipher_wait` | `chat`, `after` : le rang du dernier message reçu (0 au début) | 30 s |
| `cipher_send` | `chat`, `n` : le rang du message (1 pour le premier), `sealed` : le message chiffré, 8100 caractères max | 10 s |
| `cipher_close` | `chat` | 10 s |
| `process_list` | | 15 s |
| `process_kill` | `name` : le nom d'un programme (`chrome.exe`), 260 caractères max | 15 s |
| `message_box` | `text`, 500 caractères max | 10 s |
| `shell` | `command`, 2000 caractères max ; `shell` facultatif : `cmd` ou `powershell` (Windows PowerShell 5.1), vide, `cmd`, seulement si `can_powershell` vaut `true` dans `/agents` ; `cwd` (facultatif, 260) : le dossier de départ, et le résultat porte alors `cwd`, le dossier après la commande (console de l'app). Ni la ligne, ni le dossier, ni la sortie ne sont écrits sur le disque du serveur : la sortie reste 5 minutes en mémoire. L'agent l'arrête au bout de 10 minutes (`TIMEOUT`) | 610 s |
| `lock` | | 10 s |
| `screamer` | `face` facultatif : `howler` ou `smiler` ; vide, `howler` | 10 s |
| `jammer` | `duration` facultatif : minutes, 5 à 180 par pas de 5 ; vide, jusqu'à l'arrêt. `mode` facultatif : `blackout`, `bsod`, `update` ou `off` ; vide, bascule de `blackout` | 10 s |
| `eavesdrop` | | 10 s |
| `jammer_status` | | 5 s |
| `media_play_pause`, `media_previous`, `media_next` | | 10 s |
| `app_list` | | 15 s |
| `launch_app` | `app_id` : un identifiant de `apps` ou de `app_list`, ou `run:` et un nom de programme (`run:calc.exe`) | 20 s |
| `open_url` | `url` : un lien `http` ou `https`, 2048 caractères max | 15 s |
| `live_feed` | pas encore disponible | |

`screenshot` répond `{ "mime": "image/jpeg", "data": "<Base64>", "screens": "1,2", "width", "height" }` (PNG accepté) : les écrans choisis sont assemblés côte à côte, de gauche à droite, en une seule image. `screen_list` (cachée) répond `{ "screens": [{ "number": 1, "width": 2560, "height": 1440, "primary": true }] }`, numérotés de gauche à droite (puis de haut en bas). Les autres résultats sont des objets libres : le tableau de bord affiche leurs champs.

`port_scan` liste les ports ouverts du PC lui-même, sans sonder d'autre machine : `{ "open": [{ "port": 445, "protocol": "tcp", "process": "System" }] }`.

**Fichiers, du téléphone vers le PC** (`drop_file`) : le fichier part en base64 dans `parameters.data`, 25 Mo au plus une fois décodé. C'est le seul envoi dont le corps peut dépasser 16 Ko (34 Mo au plus, lu après l'authentification). Son contenu va à l'agent et n'est jamais écrit : la base, l'historique et les logs ne gardent que sa taille (`"data": "2.4 MB"`). L'agent l'enregistre dans Téléchargements\NEXUS sous le seul nom du fichier, sans jamais écraser. Le tableau de bord ne l'envoie pas (« Only from the phone »).

**Chemins** (type `path`) : toujours relatifs au dossier de l'utilisateur Windows (`C:\Users\antoine`), avec `/` ou `\` : `Documents`, `Downloads/NEXUS/note.txt`. Le serveur refuse un lecteur (`C:`), un chemin qui commence par `/` ou `\`, un `.` ou `..` entre deux séparateurs, et les caractères interdits par Windows. L'agent vérifie à nouveau, sur le chemin complet résolu, et refuse tout ce qui sort du dossier de l'utilisateur, y compris par un raccourci ou une jonction (`OUTSIDE_USER_FOLDER`).

**Gérer les fichiers** (FILES, toujours dans le dossier de l'utilisateur) : `file_search` cherche les noms qui contiennent `query` dans `path` et ses sous-dossiers, les plus proches d'abord, et répond `{ "path", "query", "results": [{ "path": "Documents\\Invoices\\invoice-2026-11.pdf", "name", "kind", "size" }], "truncated", "elapsed_ms" }` (50 résultats, 8 s au plus). `file_rename` répond `{ "path", "name" }` avec le nouveau chemin, ou `ALREADY_EXISTS` ; il ne déplace jamais. `file_delete` envoie à la Corbeille (récupérable, jamais d'effacement définitif) et répond `{ "path", "recycled": true }`. Le dossier de l'utilisateur lui-même ne peut être ni renommé ni supprimé (`OUTSIDE_USER_FOLDER`). `drop_file` (avec `path`) et `file_rename` refusent les endroits où Windows ou un terminal exécute les fichiers tout seul (`PROTECTED_FOLDER`) : `AppData`, les dossiers `PowerShell` et `WindowsPowerShell` de Documents, et tout nom qui commence par un point.

`file_list` (FILES, et TRANSFER vers le téléphone) répond `{ "path": "Documents", "entries": [{ "name": "notes.txt", "kind": "text", "size": 1234, "modified": 1765890000000, "created": 1765800000000 }, { "name": "Photos", "kind": "folder", "items": 42, "modified": …, "created": … }], "truncated": false }`. `kind` vaut `folder`, `text`, `image` ou `other` ; les dossiers viennent d'abord, puis tout par nom. Les éléments cachés ou système et les liens sont omis, 500 éléments au plus (`truncated`). `items` s'arrête à 1000.

**Fichiers, du PC vers le téléphone** (`file_get`, `file_preview`) : ces commandes sont `download`. L'agent répond le contenu en base64 dans `result.data` ; le serveur le retire du résultat JSON, qui reçoit `"download": true`, et le sert en octets sur `GET /api/v1/commands/:request_id/file` (`application/octet-stream`, avec sa taille : l'application affiche la progression). Comme une capture, il reste 5 minutes en mémoire et n'est jamais écrit ; ensuite `FILE_NOT_AVAILABLE`. Seule l'application qui l'a demandé peut le lire.

- `file_get` répond `{ "name", "size", "mime", "modified", "stream": true }` : la description seule, le fichier reste sur le PC (voir ci-dessous). Plus de 1 Go : `FILE_TOO_BIG`. Un agent d'avant 1.3.0, ou un serveur d'avant 1.2.0 (sans `stream` dans la commande) : le fichier en base64 dans `data`, 100 Mo au plus.
- `file_preview` répond, pour un texte, `{ "kind": "text", "name", "size", "text", "truncated" }` (le premier Mo, décodé en UTF-8 ou selon son BOM, sinon dans la page de code de Windows), et pour une image, `{ "kind": "image", "name", "size", "mime" }` plus le fichier (10 Mo au plus, sinon `FILE_TOO_BIG`). Un autre type : `NOT_PREVIEWABLE`.

**Gros fichiers** (`file_get` avec `stream`) : les octets ne sont ni gardés par le serveur ni convertis en base64. Quand le téléphone demande `GET /api/v1/commands/:request_id/file`, le serveur écrit à l'agent :

```
{ "protocol_version": 1, "type": "upload", "request_id": "f55fe7e1-...", "transfer_id": "0b9c...", "offset": 0 }
```

L'agent ouvre le fichier et l'envoie depuis `offset`, tel quel, avec son jeton. `Content-Length` doit valoir la taille annoncée moins `offset` :

```
PUT /api/v1/uploads/:transfer_id        → 204 quand tout est passé
```

- Le serveur relie les deux connexions : si le téléphone ralentit, le PC aussi. Un `transfer_id` ne sert qu'une fois, et seulement à l'agent à qui il a été donné (`FILE_NOT_AVAILABLE` sinon).
- L'agent n'envoie que le fichier d'un `file_get` signé qu'il a déjà accepté, tant qu'il n'a ni changé de taille ni de date. Sinon il répond `{ "type": "upload_failed", "request_id", "transfer_id", "message" }`, et le téléphone reçoit `FILE_NOT_AVAILABLE`.
- **Reprise** : la réponse au téléphone porte `ETag` et `Accept-Ranges: bytes`. Après une coupure, `Range: bytes=N-` avec `If-Range` reprend à l'octet N (`206`). Possible pendant 5 minutes après le dernier octet. Une nouvelle demande remplace l'ancienne connexion.
- Une coupure côté PC coupe aussi la connexion du téléphone : un fichier est complet seulement si sa taille est celle de `Content-Length`.
- Délais : 45 s pour que le PC commence (reconnexion comprise), puis 60 s au plus sans un octet. La durée totale n'est pas limitée. Tant que le fichier avance, le PC reste déverrouillé pour ce téléphone.

**Presse-papiers** : `clipboard_set` remplace le texte du presse-papiers du PC et répond `{ "length" }`. Le texte n'est jamais gardé : l'historique ne garde que sa longueur (`"text": "27 characters"`). `clipboard_get` (cachée, temporaire comme une capture) répond `{ "text", "length", "truncated" }`, 100 000 caractères au plus ; sans texte dans le presse-papiers : `CLIPBOARD_EMPTY`.

**Discussion chiffrée** (SEC_CHAT ; serveur 1.7.0, agent 1.8.0, iPhone) : le téléphone et la personne au PC s'écrivent, le serveur fait passer des messages qu'il ne peut ni lire, ni changer, ni inventer. Les quatre commandes sont cachées : l'application iPhone montre `cipher` elle-même.

1. Le téléphone crée une paire de clés P-256 pour cette seule discussion et envoie la clé publique dans `cipher` (`offer`). La commande est signée : l'agent sait de quel téléphone elle vient.
2. L'agent crée la sienne, ouvre la fenêtre et répond `{ "chat", "key", "ephemeral", "signature" }` : `chat` est l'identifiant de la discussion, `key` la clé d'identité du PC (toujours la même, gardée dans son profil Windows), `ephemeral` la clé de cette discussion, `signature` celle du texte ci-dessous par la clé d'identité (ECDSA P-256, SHA-256, DER). Les clés sont en SPKI base64.

```
nexus-cipher:1:<agent_id>:<clé des commandes du téléphone>:<offer>:<key>:<ephemeral>:<chat>
```

3. Le téléphone retient `key` à la première discussion. Ensuite, une autre clé est refusée tant que l'utilisateur ne l'a pas acceptée. Un serveur piraté avant la première discussion pourrait donc se faire passer pour le PC, pas après.
4. Clés des messages : ECDH P-256 entre les deux clés de la discussion, puis HKDF-SHA256 (sel : le SHA-256 du texte signé ; info : `phone` pour ce qu'écrit le téléphone, `pc` pour ce qu'écrit le PC), 32 octets.
5. Un message : son texte en UTF-8 (2000 caractères max), chiffré en AES-256-GCM. Le nonce de 12 octets est le rang `n` en gros-boutiste, `sealed` est le texte chiffré suivi de l'étiquette de 16 octets, en base64. Chaque sens compte ses messages à partir de 1.

`cipher_wait` répond dès que le PC a écrit, ou après 20 s sans rien : `{ "messages": [{ "n": 3, "sealed" }], "closed": false }`, les messages qui suivent `after`, 20 au plus. `closed` : la discussion a été fermée sur le PC. `cipher_send` répond `{ "n" }` ; le même `n` renvoyé est accepté sans être montré deux fois. Un message sauté, changé ou rejoué coupe la discussion.

Une seule discussion par PC : le même téléphone remplace la sienne, un autre reçoit `CHAT_BUSY`. `CHAT_CLOSED` : cette discussion n'existe plus. `SESSION_LOCKED` : le PC est verrouillé. Sans nouvelle du téléphone pendant 2 minutes, le PC coupe. Rien n'est gardé : les clés et les messages ne vivent qu'en mémoire, et le serveur ne note que la longueur des messages.

**Minuterie d'alimentation** : avec `delay`, `shutdown`, `restart` et `sleep` répondent tout de suite `{ timer: { action, due, remaining_s, total_s } }` (`due` en ISO 8601, les durées en secondes) et agissent plus tard. Une seule minuterie par PC : la dernière remplace la précédente, une action immédiate l'annule. `timer_status` répond la même description `{ action, due, remaining_s, total_s }`, ou `{ action: null }` sans minuterie. `timer_abort` répond `{ aborted }` (l'action annulée), ou l'erreur `NO_TIMER`. L'agent confie l'arrêt et le redémarrage à Windows (`shutdown.exe /t`), qui tient même si l'agent s'arrête ; la mise en veille est comptée par l'agent.

**Jammer** (serveur 1.6.0, agent 1.7.0 ; remplace `blackout` et `bsod`) : `jammer` couvre tous les écrans du PC d'une fenêtre de l'agent, au premier plan, curseur caché. `mode` : `blackout` (noir, et les écrans sont mis en veille une fois), `bsod` (faux écran bleu) ou `update` (fausse mise à jour de Windows) ; un mode remplace celui qui était affiché, et `off` arrête. Rien ne plante ni ne s'installe. Il répond l'état, comme `jammer_status` : `{ up: true, mode, elapsed_s, remaining_s, total_s, screens }` (`remaining_s` et `total_s` : `null` sans `duration`), ou `{ up: false, mode: null }`. Échap et Alt+F4 ne le ferment pas sur le PC ; Ctrl+Alt+Suppr reste à Windows. Il s'arrête aussi à la fin de `duration`, après 2 minutes sans connexion au serveur, ou si l'agent s'arrête. Session verrouillée : `SESSION_LOCKED`.

**Liens** : `open_url` ouvre `url` dans le navigateur par défaut du PC et répond `{ "url" }`. Le serveur puis l'agent n'acceptent que `http` et `https` : un lien ne peut pas lancer un programme ni ouvrir un fichier (`file:`, `ms-settings:`…).

**Programmes** : `process_list` répond `{ "processes": [{ "name": "chrome.exe", "count": 14, "cpu_percent": 12.5, "ram_mb": 1830.4, "path": "C:\\Program Files\\…\\chrome.exe", "killable": true }] }`, regroupés par nom et triés par processeur. `cpu_percent` est mesuré sur une demi-seconde, rapporté à tout le processeur. `killable` vaut `false` pour Windows et ses services (autre session, dossier Windows, ou l'agent lui-même). `process_kill` ferme toutes les copies du programme `name` et répond `{ "name", "killed", "remaining" }` ; `NO_SUCH_PROCESS` s'il n'en reste aucune, `NOT_KILLABLE` si c'est un programme protégé.

**Applications** : `app_list` (cachée) répond `{ "apps": [{ "id": "start:3f0c9a51e27b84d6", "name": "Steam" }] }`, les applications de la configuration de l'agent et celles du menu Démarrer de Windows, par nom. `start:` porte une empreinte, jamais un chemin, stable d'un démarrage à l'autre. `launch_app` répond `{ "app_id", "name", "pid" }` (`pid` vaut `null` quand Windows ne le donne pas), ou `UNKNOWN_APP`, `UNKNOWN_PROGRAM`, `PROGRAM_BLOCKED` ou `LAUNCH_FAILED`. Avec `run:`, le nom est seul, sans dossier ni option : l'agent le cherche dans les dossiers de Windows et parmi les programmes enregistrés auprès de Windows (« App Paths »), jamais dans le PATH. `logoff.exe` est refusé (`PROGRAM_BLOCKED`).

**Média en cours** : `now_playing` (cachée) répond ce que Windows montre dans ses contrôles média : `{ "state": "playing", "app": "Spotify", "title", "artist", "position_s", "duration_s" }`, ou `{ "state": null }` quand rien ne joue ni n'est en pause. `state` vaut `playing` ou `paused` ; les durées sont en secondes, ou `null` quand l'application ne les donne pas.

**Sorties audio** : `audio_outputs` (cachée) répond `{ "outputs": [{ "id": "{0.0.0.00000000}.{…}", "name": "Speakers", "adapter": "Realtek(R) Audio", "kind": "speakers", "default": true }] }`, les sorties actives seulement, celle par défaut d'abord. `kind` vaut `headphones`, `speakers` ou `display` (HDMI, DisplayPort), pour l'icône. `audio_output_set` en fait la sortie par défaut de Windows (les trois rôles) et répond `{ "id", "name" }`, ou `NO_SUCH_OUTPUT` si elle n'est plus branchée.

`volume_set` règle le volume à `level` (0 à 100) et rétablit le son ; `volume_get` (cachée) lit seulement le niveau. Les deux répondent `{ "volume", "muted" }`.

`live_stats` est cachée (`hidden`) : elle n'apparaît pas dans les menus, mais alimente les jauges en direct de l'écran Profiler. Elle répond des mesures instantanées, interrogées environ toutes les secondes par l'application : `{ "cpu_percent": 12.5, "ram_used_mb": 9120, "ram_total_mb": 32768, "net_rx_kbps": 140.2, "net_tx_kbps": 12.0, "cpu_temp_c": 48 }`. `cpu_temp_c` vaut `null` si Windows ne la donne pas.

`network_devices` liste les appareils du réseau local du PC : `{ "subnet": "192.168.1.0/24", "scanned": "192.168.1.0/24", "gateway": "192.168.1.1", "devices": [{ "ip": "192.168.1.1", "mac": "AA:BB:CC:DD:EE:FF", "name": "router.lan", "vendor": null, "self": false }], "partial": false }`. L'agent ne regarde que son propre sous-réseau privé et rien d'autre, selon son vrai masque, un /22 au plus : sur un réseau plus grand, `scanned` est le /22 autour du PC et `subnet` le réseau entier. `scanned` et `gateway` manquent avant l'agent 1.1.0, qui ne balayait que le /24 du PC. Le balayage dure au plus 18 s environ ; `partial` vaut `true` si le temps a manqué et que des appareils peuvent manquer.

**Journal du PC** : `event_log` (cachée, jamais écrite sur le disque) répond les 7 derniers jours lus dans les journaux System et Application de Windows, sans droits d'administrateur : `{ "up_since": 1765890000000, "crashes_7d": 2, "pending_restart": true, "pending_reason": "Windows Update", "events": [{ "at", "kind", "title", "details": { "SOURCE": "Application Error · 1000", "APP": "Discord.exe 1.0.9175", "MODULE": "ntdll.dll", "CODE": "0xc0000374" } }] }`. `kind` vaut `boot`, `shutdown`, `sleep`, `crash` ou `update` ; les plus récents d'abord, 200 au plus. Pas d'échecs de connexion : le journal Security demande les droits d'administrateur.

`profile` répond tout le profil du PC d'un coup : `{ "system": { "hostname", "os", "cpu", "cores", "memory_gb", "memory_used_percent" }, "session": { "user", "domain", "locked", "idle_seconds", "uptime_seconds" }, "network": { "interface", "description", "ipv4", "gateway", "dns", "mac", "speed_mbps" } }`.

`traceroute` sans `host` : l'agent prend `sender`, l'adresse IP de l'appareil qui envoie la commande telle que le serveur la voit (derrière Caddy, la vraie adresse du client).

`message_box` doit répondre dès que la fenêtre est affichée, sans attendre que quelqu'un la ferme.

**Screamer** : `screamer` montre un visage et joue un cri sur tous les écrans du PC pendant 2,6 s, puis se ferme seul (Échap ou Alt+F4 avant). Il répond dès l'affichage `{ shown: true, screens, sound }` (`sound` : `false` sans sortie audio). Le son du PC est rétabli et mis à 60 % pendant le cri, puis remis comme avant. `face` choisit le visage (agent 0.17.0). Session verrouillée : `SESSION_LOCKED` ; déjà à l'écran : `SCREAMER_BUSY`. Au plus 3 éclairs par seconde (épilepsie photosensible).

**Eavesdrop** : `eavesdrop` est interrogée en continu par l'application. Le premier appel démarre l'écoute du micro du PC ; chaque appel rend l'audio capté depuis le précédent : `{ sample_rate, channels, bits, pcm, levels }` (`pcm` en base64, 16 bits mono ; `levels` : une valeur par barre de l'onde). Sans appel pendant 3 s, l'agent rend le micro. Volatile : rien n'est gardé dans l'historique du serveur.
