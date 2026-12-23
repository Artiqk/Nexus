# Application Android \\NEXUS

Le client mobile du serveur Nexus : appairage, carte du réseau, fiche de chaque PC, toutes les commandes du catalogue, et les logs. Java uniquement, **aucune dépendance** : seulement le SDK Android (minSdk 26, Android 8 ; targetSdk 35).

Interface en anglais, comme le tableau de bord. Code en anglais, commentaires en français.

> **État :** ce README décrit la base de l'app. Ce qui a été ajouté depuis (onglets \\ROUTINES et SETTINGS, Files et Transfer, minuterie, Shell CONSOLE, BLACKOUT, BSOD, Eavesdrop, conventions d'interface…) est dans `CHANGELOG.md`, la référence pour l'état actuel. Les règles d'interface sont dans `../docs/UI-CONVENTIONS.md`.

## Style

Le même langage visuel que le tableau de bord web :

- Noir, blanc, gris. Le rouge est réservé à ce qui demande une action (Shut down, Forget, échec). Ce qui est sélectionné s'inverse : noir sur blanc (fiche du PC, tuile appuyée).
- Tes icônes 16×16, agrandies par multiples entiers sans lissage (`widget/Pixels.java`). Les huit icônes provisoires sont incluses aussi (`px_provisoires_*`).
- Jersey 10 pour les titres, Sofia Sans Semi Condensed pour le texte, JetBrains Mono pour ce qui vient des machines. L'option Title font (PIXEL, PLEX, INTER, ALBERT) remplace Jersey 10 par `nexus_title_100` à `nexus_title_700` (IBM Plex Sans, une police par graisse de l'option Title weight, réduite à la même taille et renommée comme sa licence l'exige), ou par `assets/nexus_inter.ttf` (Inter Display) ou `assets/nexus_albert.ttf` (Albert Sans), variables de 100 à 900 et réduites de la même façon. Les autres polices sont celles du site, converties en TTF (licences dans `licences/`).
- Angles en marche d'escalier (`CoinDrawable`), lignes de balayage discrètes, titres qui « glitchent » de temps en temps, terminal avec curseur clignotant.
- La carte du réseau reprend celle du web en vertical : chaque paquet qui circule est une vraie requête (rafraîchissement toutes les 3 s, envoi d'une commande, réponse rouge en cas d'échec).

Les animations se coupent si elles sont désactivées dans les réglages d'Android.

## Parcours

1. **Carte** (`HomeActivity`) : le réseau (ce téléphone, le serveur, les PC) et l'onglet Logs. C'est l'écran parent.
2. **HACK** (`TargetActivity`) : toucher un PC ouvre son verrou. Toucher le losange UNLOCK : Android demande l'empreinte ou le code du téléphone, puis l'hexagone se remplit pendant que le serveur ouvre ce PC à ce téléphone. Le réglage « Fingerprint lock » coupe cette demande pour un PC. Au premier déverrouillage d'un PC, l'écran montre le code de ce téléphone, à approuver dans la fenêtre que le PC ouvre avec le même code.
3. **ACCESS GRANTED** : l'hexagone cyan coché, puis le menu. Retour ramène à la carte.
4. Après 5 minutes sans commande, le PC se reverrouille : la commande suivante ramène à HACK, qui rend ensuite la page d'où l'on vient.

## Les commandes

Un seul affichage depuis 0.9.4 (l'affichage avancé, ADV, a été retiré) : carte → cible → **menu des commandes** → commande.

- **Menu** (l'écran d'arrivée) : **une page par catégorie** du catalogue (POWER, SCREEN, NETWORK, INTEL, MEDIA), chaque icône dans un hexagone, 3 par ligne. On glisse à gauche ou à droite pour changer de catégorie ; une page trop longue défile de haut en bas. Le nom de la catégorie est en grand avec « 1/5 » à droite, les noms des commandes en capitales sous une ligne discrète de « //// ».
- **Barre de navigation du bas** (`widget/TabBar.java`) : 5 onglets (icône et nom ; SCREEN : un écran avec un curseur, MEDIA : lecture). L'onglet actif est rempli de blanc, icône inversée ; toucher un onglet va directement à sa page.
- Toucher une case la **sélectionne seulement** : elle se remplit de blanc et la page de la commande s'ouvre, son icône en très grand dans la case principale du fond. Rien n'est envoyé tant qu'on ne touche pas la grande icône.
- Plus de flèche : le geste retour d'Android ramène de la commande au menu, puis du menu à la carte. La barre du haut d'une commande n'a pas de fond : elle s'inverse avec l'écran pendant les flashs.
- Glisser à gauche ou à droite sur la page d'une commande passe à la commande voisine.
- **Paramètres** : un champ apparaît sous le nom de la commande (message, hôte du ping ou du traceroute, commande shell). On tape, puis on touche l'icône. Ce qui est tapé est gardé pour chaque commande.
- Toucher l'icône envoie : l'écran s'inverse trois fois, l'icône bat pendant l'attente, un flash blanc marque la réussite, l'icône rouge clignote en cas d'échec. Toucher ailleurs ferme seulement le clavier.
- **Règle du chargeur** : sans réponse après 0,4 s, l'icône laisse sa place au chargeur en hexagone, dans la même case principale, avec « > running x.x s » dessous. Les commandes instantanées gardent seulement le flash.
- Profiler et Network scan ont leur propre écran : l'écran s'inverse trois fois (avec le son d'envoi) avant qu'il s'ouvre.
- Le résultat tient en une ou deux lignes (`Summary`). « Details » ouvre le résultat complet.
- **Capture d'écran** : l'image prend la place de l'icône. La toucher l'ouvre en plein écran (`ui/Viewer.java`, `widget/ZoomImageView.java`) : pincer ou toucher deux fois pour agrandir, glisser pour se déplacer, le losange SAVE l'enregistre dans Images/NEXUS du téléphone (sans permission depuis Android 10, permission de stockage demandée une fois avant). Toucher l'image ne reprend plus de capture : c'est le bouton « Capture again » dessous.
- **VOLUME** (`volume_set`) : un curseur en 20 segments (pas de 5 %) remplace le champ (`widget/LevelSlider.java`), avec un repère rouge au niveau actuel du PC, lu par `volume_get` (cachée). On glisse, on touche l'icône une fois : le PC passe directement à ce niveau. Mute reste à part.
- **DROP** (`drop_file`, catégorie Intel, icône deux flèches) : toucher la ligne du fichier ouvre le sélecteur d'Android (aucune permission), puis l'icône envoie. Le chargeur montre « > uploading 1.1 / 2.4 MB » avec une barre, puis « dropped in Downloads\NEXUS ». 25 Mo au plus (`ui/Upload.java`).
- **AUTO DETAILS** (`widget/HexCheck.java`) : un petit hexagone sous chaque commande, retenu commande par commande ; coché (rempli avec la croix), le résultat complet s'ouvre tout seul à la fin.
- Plus aucun bouton « again » (Capture again, Run again, Scan again) : on revient et on touche à nouveau.
- Réglage **Send effect** : FLASH (l'écran s'inverse trois fois, par défaut) ou BLINK (seule l'icône clignote une fois).
- Actions dangereuses (Shut down, Restart, Sleep, Shell) : un premier toucher les arme en rouge, un second dans les 3 secondes les envoie.
- Chaque application déclarée par l'agent devient sa propre commande (Firefox, Spotify…). Seules les commandes que ce PC accepte sont proposées.



## Fond et chargeur

- **Fond** (`widget/HexBackdrop.java`) : un pavage sans espace de grands hexagones (environ 225 dp de large) très sombres, chacun coupé par ses diagonales. La case principale (le chargeur, ou l'icône de la commande) est alignée dans le pavage, reste vide et a un contour acier un peu plus clair.
- **Chargeur** (`widget/HexLoader.java`) : un hexagone de la taille d'une case, trait acier fin, petite croix au centre, et un triangle blanc qui avance d'une part dans le sens des aiguilles d'une montre toutes les 80 ms, un pas à la fois ; un nouveau chargeur reprend là où le précédent s'est arrêté. Utilisé pour toutes les attentes (fiche, réseau domestique).

## Fonctions

- **PROFILER** (`profile`, catégorie Intel) : en haut, **LIVE** : processeur, mémoire, réseau et température en direct (`live_stats`, une mesure par seconde, l'une après l'autre et seulement écran visible) ; chaque jauge a sa valeur en grand, une barre en segments et l'historique des 20 dernières mesures (`widget/LiveMeter.java`). La température n'est pas exposée par tous les PC : « N/A ». Dessous, tout le profil du PC d'une seule commande, en trois blocs : système (hôte, OS, processeur, cœurs, mémoire, version de l'agent), session (utilisateur, verrouillée ou non, inactivité, temps allumé, threat level), réseau (IP, MAC, passerelle, DNS, carte) (`ui/ProfileActivity.java`). Remplace System info, Session info et Network info.
- **Live HUD** n'est plus une commande à part : fondu dans le PROFILER. `live_stats` reste au catalogue, marquée `hidden` (jamais montrée dans les menus).
- **WHISPER** (`message_box`, catégorie Intel) : l'ancien « Show a message ».
- **BSOD** (`bsod`, catégorie Power) : faux écran bleu sur le PC, tenu pour lancer ; bord cyan et temps écoulé tant qu'il est affiché, un toucher le ferme (`bsod_close`). `bsod_status` est relu toutes les 5 s pour voir une fermeture sur le PC.
- **Network scan** (`network_devices`, catégorie Network, icône araignée) : le chargeur pendant que le PC balaie son propre sous-réseau privé (requêtes ARP, aucun port sondé), puis une carte (`widget/DeviceMap.java`) : le routeur au milieu, dix appareils autour, l'icône devinée d'après le nom (`ui/DeviceIcon.java`) ; dessous, une liste qui se replie (`ui/LanActivity.java`). Le balayage dure au plus ~18 s ; si le temps manque ou si le réseau dépasse un /22, la liste le dit.
- **Alertes** (réglages, désactivées par défaut) : notification quand un PC appairé passe en ligne ou hors ligne (coupures de moins de 20 s ignorées), et **alerte d'intrusion** quand quelqu'un ouvre une session, la déverrouille ou s'y connecte à distance. Un service au premier plan garde une requête longue vers `GET /api/v1/alerts`, avec une petite notification permanente, sans service extérieur (`alerts/AlertService.java`). Quand le téléphone dort profondément, Android peut retarder une alerte : le lien « Battery settings » permet d'exclure Nexus de l'optimisation de batterie.
- **Traceroute** : champ vide, la route part du PC vers ce téléphone (le serveur remplace l'hôte vide par l'adresse de l'appareil qui envoie la commande).
- **Sons** « cyber » : 4 sons nets (confirmation brève au résultat, montée du maintien, échec, ACCESS GRANTED), jamais empilés ; l'envoi et les taps sont muets. Fabriqués en PCM 16 bits dans `res/raw/sfx_*.pcm` (`ui/Sfx.java`). Désactivables.

Réglages : roue dentée sur la carte (Sounds, Alerts).

## Icônes

Le catalogue du serveur utilise maintenant les mêmes icônes que l'app (œil pour Port scan, vagues pour le volume, `phone`, `server`, `session`, `hud`, `router`). `Pixels.ALIASES` garde les anciens noms pour un serveur pas encore mis à jour. Nouvelles icônes dessinées : `screenshot` (un viseur, remplace le carré pointillé), `hexmenu` (un hexagone et six points), `computer_off` / `computer_off_red` (PC hors ligne), `session` (Session info), `hud` (Live HUD), `spider` (Network scan, ton icône), `profiler` (PROFILER, ton icône). L'icône de l'application : un N en pixels dans un hexagone, « glitché » avec un fantôme rouge.

## Écrans

| Écran | Rôle |
|---|---|
| `BootActivity` | Vérifie le jeton, charge le catalogue et les agents ; chaque ligne du terminal est une vraie réponse |
| `PairingActivity` | Serveur, trouvé sur le réseau local (`data/Discovery.java`) ou tapé, et code **Application** du tableau de bord |
| `TargetActivity` | HACK : le verrou d'un PC, ouvert par l'empreinte ou le code du téléphone |
| `LockSettingsActivity` | Fingerprint lock : les PC qui demandent l'empreinte à HACK |
| `SimpleActivity` | Page de commande : une grande icône, menu en hexagones, toucher l'icône pour envoyer |
| `HomeActivity` | Onglet Network (carte) et Logs (50 dernières commandes de ce téléphone) ; roue dentée = réglages, oubli de l'appairage |
| `CommandSheet` | Volet du bas : formulaire, confirmation, suivi en direct, résultat |
| `ProfileActivity` | PROFILER : jauges en direct, puis chargeur et profil en trois blocs |
| `LanActivity` | Network scan : chargeur, puis liste des appareils du réseau local |
| `alerts/AlertService` | Écoute des alertes en arrière-plan, notifications |

Une commande grisée reste touchable et dit pourquoi : PC hors ligne, `shell` non activé sur le PC, `live_feed` pas encore disponible.

## Compiler

1. Ouvrir ce dossier dans Android Studio (version récente).
2. Laisser Gradle se synchroniser.
3. Run ▶ sur le téléphone branché en USB (débogage USB activé).

Sans Android Studio : `gradlew.bat assembleDebug`, l'APK est dans `app/build/outputs/apk/debug/`.

### Clé de signature permanente

Android n'accepte une mise à jour que signée avec la même clé. Créer la clé une seule fois (Android Studio : Build > Generate Signed App Bundle or APK > APK > Create new), hors du dépôt, puis la décrire dans `C:\Users\<nom>\.gradle\gradle.properties`, avec des `/` dans le chemin :

```
NEXUS_KEYSTORE=C:/Users/<nom>/keys/nexus.jks
NEXUS_KEYSTORE_PASSWORD=...
NEXUS_KEY_ALIAS=nexus
```

Le même mot de passe sert au fichier et à la clé. Run ▶, `assembleDebug` et `assembleRelease` signent alors avec elle. Ne jamais mettre ce fichier ni la clé dans git, et garder une copie des deux ailleurs : sans la clé, il faut désinstaller l'app, appairer et approuver le téléphone à nouveau.


## Tester avec le serveur sur le PC

1. Sur le PC, dans le `.env` du serveur : `HOST=0.0.0.0`, puis `npm start` (ou `npm run demo`).
2. Autoriser le port 3000 dans le pare-feu Windows pour le réseau privé.
3. Dans le tableau de bord : Add a device → **Application**.
4. Dans l'app : le serveur est trouvé tout seul (autoriser aussi le port 3000 en UDP dans le pare-feu), sinon « Other address » : `http://IP-DU-PC:3000`. Puis le code.

Un code d'agent saisi par erreur crée un faux PC sur le serveur : l'app le signale, il faut le révoquer dans le tableau de bord.

## Sécurité

- Le jeton est chiffré en AES-GCM avec une clé du Keystore Android, qui ne quitte pas le téléphone (`data/TokenStore.java`). Il n'est jamais mis dans une URL, et les redirections ne sont pas suivies (elles feraient perdre l'en-tête).
- HACK : à l'appairage, le Keystore crée une clé qui ne signe qu'après l'empreinte ou le code du téléphone (`data/UnlockKey.java`). Le serveur vérifie la signature et refuse toute commande sans elle : un jeton volé ne suffit pas à commander un PC, sauf ceux dont le verrou a été coupé (« Fingerprint lock »). Le téléphone doit avoir un verrouillage d'écran.
- Commandes signées : une autre clé du Keystore signe chaque commande (`data/CommandKey.java`), et le PC n'obéit qu'aux téléphones approuvés sur place. Le serveur ne peut donc rien envoyer lui-même. Une routine changée ailleurs que sur ce téléphone est signalée et se maintient pour partir.
- Pas de sauvegarde Android ni de transfert : `allowBackup="false"`.
- `http://` est autorisé pour le réseau local de développement. Une adresse `http://` hors réseau local est refusée, rien n'y est envoyé : sur le VPS, utiliser `https://` (Caddy).
- « Forget this pairing » annule l'accès sur le serveur, puis efface le jeton. Si le serveur ne répond pas, l'app le dit : utiliser alors Revoke dans le tableau de bord. Si le serveur refuse le jeton (révoqué), l'app revient d'elle-même à l'appairage.

## Fichiers

```
app/src/main/java/com/nexus/mobile/
  data/    Api (HTTP), TokenStore (Keystore), Session, modèles Catalogue / Agent / Command
  ui/      Les écrans, le volet des commandes, l'affichage des résultats, les logs
  widget/  Icônes pixel, angles en escalier, glitch, carte réseau, hexagones (fond, chargeur, menu), trajet d'une commande, terminal
app/src/main/res/
  drawable-nodpi/  Tes icônes (px_<nom>.png)
  font/            Polices du site
```

Les résultats s'affichent comme sur le web (`ResultView`) : une commande ajoutée au catalogue du serveur apparaît et s'affiche sans toucher à l'app. Ajouter ses champs à `LABELS` leur donne seulement un libellé lisible.

## Vérifié

Compile avec Gradle (`assembleDebug`). Chaque version du `CHANGELOG.md` a été vérifiée à part ; l'essai complet se fait sur un vrai téléphone.
