# Application Android Nexus

Le client mobile du serveur Nexus : appairage, carte du réseau, fiche de chaque PC, toutes les commandes du catalogue, et les logs. Java uniquement, **aucune dépendance** : seulement le SDK Android (minSdk 26, Android 8 ; targetSdk 35).

Interface en anglais, comme le tableau de bord. Code en anglais, commentaires en français.

## Style

Le même langage visuel que le tableau de bord web :

- Noir, blanc, gris. Le rouge est réservé à ce qui demande une action (Shut down, Forget, échec). Ce qui est sélectionné s'inverse : noir sur blanc (fiche du PC, tuile appuyée).
- Tes icônes 16×16, agrandies par multiples entiers sans lissage (`widget/Pixels.java`). Les huit icônes provisoires sont incluses aussi (`px_provisoires_*`).
- Jersey 10 pour les titres, Sofia Sans Semi Condensed pour le texte, JetBrains Mono pour ce qui vient des machines. Les polices sont celles du site, converties en TTF (licences dans `licences/`).
- Angles en marche d'escalier (`CoinDrawable`), lignes de balayage discrètes, titres qui « glitchent » de temps en temps, terminal avec curseur clignotant.
- La carte du réseau reprend celle du web en vertical : chaque paquet qui circule est une vraie requête (rafraîchissement toutes les 3 s, envoi d'une commande, réponse rouge en cas d'échec).

Les animations se coupent si elles sont désactivées dans les réglages d'Android.

## Parcours

1. **Carte** (`HomeActivity`) : le réseau (ce téléphone, le serveur, les PC) et l'onglet Logs. C'est l'écran parent.
2. **Cible** (`TargetActivity`) : toucher un PC ouvre le chargeur pendant que la commande `profile` lit le PC, puis sa fiche : nom, système, processeur, mémoire, temps allumé, IP, utilisateur, et un « threat level » pour rire (`ui/Profiler.java`).
3. **HACK** : maintenir le bouton rouge 0,5 s (un son qui monte, coupé si on relâche). La barre en segments se remplit (« BREACHING… xx % ») ; relâcher avant annule. Grisé si le PC est hors ligne.
4. **ACCESS GRANTED** : un flash glitché d'environ 0,9 s, puis la page des commandes, en affichage simple ou avancé (le dernier choisi). Retour ramène à la carte.

## Deux affichages des commandes

**Simple** (par défaut) : carte → cible → **menu des commandes** → commande.

- **Menu** (l'écran d'arrivée) : toutes les commandes, chaque icône dans un hexagone, 3 par ligne et 4 lignes par page, dans l'ordre du catalogue. On glisse pour changer de page (points en bas). Les noms sont en capitales sous une ligne discrète de « //// ». L'icône de logs en haut à droite passe à l'affichage avancé.
- Toucher une case la **sélectionne seulement** : elle se remplit de blanc et la page de la commande s'ouvre, son icône en très grand dans la case principale du fond. Rien n'est envoyé tant qu'on ne touche pas la grande icône.
- La flèche (ou Retour) d'une commande ramène au menu ; celle du menu ramène à la carte.
- Glisser à gauche ou à droite sur la page d'une commande passe à la commande voisine.
- **Paramètres** : un champ apparaît sous le nom de la commande (message, hôte du ping ou du traceroute, commande shell). On tape, puis on touche l'icône. Ce qui est tapé est gardé pour chaque commande.
- Toucher l'icône envoie : l'écran s'inverse trois fois, l'icône bat pendant l'attente, un flash blanc marque la réussite, l'icône rouge clignote en cas d'échec. Toucher ailleurs ferme seulement le clavier.
- Le résultat tient en une ou deux lignes (`Summary`), la capture d'écran prend la place de l'icône. « Details » ouvre le résultat complet.
- Actions dangereuses (Shut down, Restart, Sleep, Shell) : un premier toucher les arme en rouge, un second dans les 3 secondes les envoie.
- Chaque application déclarée par l'agent devient sa propre commande (Firefox, Spotify…). Seules les commandes que ce PC accepte sont proposées.

**Advanced** : la fiche du PC, le même menu en hexagones (toutes les commandes du catalogue, celles que ce PC refuse en grisé ; toucher ouvre le volet de la commande) et les commandes récentes.

On passe de l'un à l'autre avec l'icône de logs (vers Advanced) ou l'icône écran (vers Simple), pour le même PC. Le choix est retenu.

## Fond et chargeur

- **Fond** (`widget/HexBackdrop.java`) : un pavage sans espace de grands hexagones (environ 225 dp de large) très sombres, chacun coupé par ses diagonales. La case principale (le chargeur, ou l'icône de la commande) est alignée dans le pavage, reste vide et a un contour acier un peu plus clair.
- **Chargeur** (`widget/HexLoader.java`) : un hexagone de la taille d'une case, trait acier fin, petite croix au centre, et un triangle blanc qui avance d'une part dans le sens des aiguilles d'une montre toutes les 80 ms, un pas à la fois ; un nouveau chargeur reprend là où le précédent s'est arrêté. Utilisé pour toutes les attentes (fiche, réseau domestique).

## Fonctions

- **PROFILER** (`profile`, catégorie Profile) : tout le profil du PC d'une seule commande, en trois blocs : système (hôte, OS, processeur, cœurs, mémoire, version de l'agent), session (utilisateur, verrouillée ou non, inactivité, temps allumé, threat level), réseau (IP, MAC, passerelle, DNS, carte) (`ui/ProfileActivity.java`). Remplace System info, Session info et Network info.
- **Live HUD** (`live_stats`, catégorie Profile) : jauges processeur, mémoire, réseau et température en direct, une mesure par seconde, l'une après l'autre et seulement écran visible (`ui/HudActivity.java`). La température n'est pas exposée par tous les PC : « N/A ».
- **Network scan** (`network_devices`, catégorie Network, icône araignée) : le chargeur pendant que le PC balaie son propre sous-réseau privé (requêtes ARP, aucun port sondé), puis une liste simple : nom, IP, fabricant, et « Scan again » (`ui/LanActivity.java`). Le balayage dure au plus ~18 s ; si le temps manque, la liste le dit.
- **Alertes** (réglages, désactivées par défaut) : notification quand un PC appairé passe en ligne ou hors ligne (coupures de moins de 20 s ignorées), et **alerte d'intrusion** quand quelqu'un ouvre une session, la déverrouille ou s'y connecte à distance. Un service au premier plan garde une requête longue vers `GET /api/v1/alerts`, avec une petite notification permanente, sans service extérieur (`alerts/AlertService.java`). Quand le téléphone dort profondément, Android peut retarder une alerte : le lien « Battery settings » permet d'exclure Nexus de l'optimisation de batterie.
- **Traceroute** : champ vide, la route part du PC vers ce téléphone (le serveur remplace l'hôte vide par l'adresse de l'appareil qui envoie la commande).
- **Sons** « verre + cyber » : bips doux à l'écho court, avec un grain numérique (rafale de données à l'envoi, note qui bégaie au succès, notes dégradées et coup sourd à l'échec, montée qui crépite pendant le HACK, impact et accord pour ACCESS GRANTED). Volume bas. Fabriqués à l'avance en PCM 16 bits dans `res/raw/sfx_*.pcm` (`ui/Sfx.java`). Désactivables.

Réglages : roue dentée sur la carte (Sounds, Alerts).

## Icônes

Le catalogue du serveur utilise maintenant les mêmes icônes que l'app (œil pour Port scan, vagues pour le volume, `phone`, `server`, `session`, `hud`, `router`). `Pixels.ALIASES` garde les anciens noms pour un serveur pas encore mis à jour. Nouvelles icônes dessinées : `screenshot` (un viseur, remplace le carré pointillé), `hexmenu` (un hexagone et six points), `computer_off` / `computer_off_red` (PC hors ligne), `session` (Session info), `hud` (Live HUD), `spider` (Network scan, ton icône), `profiler` (PROFILER, ton icône). L'icône de l'application : un N en pixels dans un hexagone, « glitché » avec un fantôme rouge.

## Écrans

| Écran | Rôle |
|---|---|
| `BootActivity` | Vérifie le jeton, charge le catalogue et les agents ; chaque ligne du terminal est une vraie réponse |
| `PairingActivity` | Adresse du serveur et code **Application** du tableau de bord |
| `TargetActivity` | Cible : chargeur, fiche du PC, HACK maintenu, ACCESS GRANTED |
| `SimpleActivity` | Affichage simple : une grande icône, menu en hexagones, toucher l'icône pour envoyer |
| `HomeActivity` | Onglet Network (carte) et Logs (50 dernières commandes de ce téléphone) ; roue dentée = réglages, oubli de l'appairage |
| `AgentActivity` | Affichage avancé : fiche du PC, menu en hexagones, commandes récentes |
| `CommandSheet` | Volet du bas : formulaire, confirmation, suivi en direct, résultat |
| `HudActivity` | Live HUD : jauges en direct |
| `ProfileActivity` | PROFILER : chargeur, puis le profil en trois blocs |
| `LanActivity` | Network scan : chargeur, puis liste des appareils du réseau local |
| `alerts/AlertService` | Écoute des alertes en arrière-plan, notifications |

Une commande grisée (affichage avancé) reste touchable et dit pourquoi : PC hors ligne, `shell` non activé sur le PC, `live_feed` pas encore disponible.

## Compiler

1. Ouvrir ce dossier dans Android Studio (version récente).
2. Laisser Gradle se synchroniser. Si Android Studio propose de mettre à jour le plugin Android (AGP 8.11.1 ici), accepter.
3. Run ▶ sur le téléphone branché en USB (débogage USB activé).

Sans Android Studio : `gradlew.bat assembleDebug`, l'APK est dans `app/build/outputs/apk/debug/`.

`nexus-debug.apk`, livré à côté, est déjà compilé : on peut l'installer directement (autoriser l'installation depuis cette source). Il est signé avec une clé de débogage : pour l'installer depuis Android Studio ensuite, il faudra d'abord désinstaller celui-ci.

## Tester avec le serveur sur le PC

1. Sur le PC, dans le `.env` du serveur : `HOST=0.0.0.0`, puis `npm start` (ou `npm run demo`).
2. Autoriser le port 3000 dans le pare-feu Windows pour le réseau privé.
3. Dans le tableau de bord : Add a device → **Application**.
4. Dans l'app : adresse `http://IP-DU-PC:3000` (par exemple `http://192.168.1.20:3000`) et le code.

Un code d'agent saisi par erreur crée un faux PC sur le serveur : l'app le signale, il faut le révoquer dans le tableau de bord.

## Sécurité

- Le jeton est chiffré en AES-GCM avec une clé du Keystore Android, qui ne quitte pas le téléphone (`data/TokenStore.java`). Il n'est jamais mis dans une URL, et les redirections ne sont pas suivies (elles feraient perdre l'en-tête).
- Pas de sauvegarde Android ni de transfert : `allowBackup="false"`.
- `http://` est autorisé pour le réseau local de développement. Une adresse `http://` hors réseau local est affichée en rouge : sur le VPS, utiliser `https://` (Caddy).
- « Forget this pairing » efface le jeton du téléphone seulement. Pour l'invalider côté serveur : Revoke dans le tableau de bord. Si le serveur refuse le jeton (révoqué), l'app revient d'elle-même à l'appairage.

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

Compilé hors Gradle (aapt, javac, dx, apksigner) et parcouru de bout en bout avec Robolectric contre `npm run demo` : appairage, démarrage, carte, cible (chargeur, fiche, HACK relâché trop tôt puis maintenu, ACCESS GRANTED), affichage avancé (menu, System info, Ping, Shut down, Shell grisé, Screenshot), passage en simple, Logs, réglages ; en simple : armement de Shut down, System info, Screenshot, message saisi sous l'icône, échec de traceroute, menu en hexagones à l'arrivée (sélection, page 2 en glissant, retour commande → menu → carte), Live HUD, réseau domestique, alertes (une vraie alerte d'intrusion reçue du serveur de démo). **Pas encore testé sur un vrai téléphone**, ni avec Gradle et Android Studio.
