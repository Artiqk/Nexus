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

## Deux affichages

**Simple** (par défaut) : une seule commande à l'écran, son icône en très grand.

- **Roue** (plein écran) : maintenir le doigt 0,2 s n'importe où, ou toucher le bouton roue en bas. Elle occupe tout l'écran sous un grand aperçu (grosse icône, nom, catégorie) qui montre ce qui est visé, même sous le pouce. Icônes à ×4, ×6 sous le doigt ; chaque changement de case vibre. Le doigt la pilote à distance, mouvement pour mouvement, depuis l'endroit où il s'est posé.
  - **Premier anneau** : les 4 **favoris** (les commandes les plus envoyées depuis ce téléphone, marqués d'un coin rouge ; relâcher dessus les lance), puis les catégories. À cette taille, l'anneau tient environ 7 cases : une case « More » montre les catégories suivantes.
  - **Arc** : en sortant de l'anneau, la catégorie visée se verrouille et ses commandes se déplient dans la même direction, 4 au plus, plus « More » s'il y en a d'autres (rester dessus ou la relâcher tourne la page). Revenir sur l'anneau change de catégorie, relâcher au centre referme.
- Glisser à gauche ou à droite passe à la commande voisine ; les flèches du haut (ou le nom) changent de PC.
- **Paramètres** : un champ apparaît sous le nom de la commande (message, hôte du ping ou du traceroute, commande shell). On tape, puis on touche l'icône. Ce qui est tapé est gardé pour chaque commande.
- Toucher l'icône envoie : l'écran s'inverse trois fois, l'icône bat pendant l'attente, un flash blanc marque la réussite, l'icône rouge clignote en cas d'échec. Toucher ailleurs ferme seulement le clavier.
- Le résultat tient en une ou deux lignes (`Summary`), la capture d'écran prend la place de l'icône. « Details » ouvre le résultat complet du mode avancé.
- Actions dangereuses (Shut down, Restart, Sleep, Shell) : un premier toucher les arme en rouge, un second dans les 3 secondes les envoie.
- Chaque application déclarée par l'agent devient sa propre commande (Firefox, Spotify…). Seules les commandes que ce PC accepte sont proposées.

**Advanced** : la carte du réseau, la fiche de chaque PC, toutes les commandes et les logs.

## Fonctions

- **Profiler** : à l'ouverture d'un PC (fiche en mode avancé, changement de PC en mode simple), une barre de balayage passe sur l'icône pendant que `system_info`, `session_info` et `network_info` partent ensemble, puis la fiche s'affiche : nom, système, processeur, mémoire, temps allumé, IP, utilisateur, et un « threat level » pour rire (`ui/Profiler.java`). Un toucher ou Retour la referme. Désactivable.
- **Live HUD** (`live_stats`, catégorie Profile) : jauges processeur, mémoire, réseau et température en direct, une mesure par seconde, l'une après l'autre et seulement écran visible (`ui/HudActivity.java`). La température n'est pas exposée par tous les PC : « N/A ».
- **Home network** (`network_devices`, catégorie Network) : le PC liste les appareils de son propre sous-réseau privé (requêtes ARP, aucun port sondé), affichés en carte radiale autour de la box, puis en liste : nom, IP, MAC, fabricant (`ui/LanActivity.java`).
- **Alertes** (réglages, désactivées par défaut) : notification quand un PC appairé passe en ligne ou hors ligne (coupures de moins de 20 s ignorées), et **alerte d'intrusion** quand quelqu'un ouvre une session, la déverrouille ou s'y connecte à distance. Un service au premier plan garde une requête longue vers `GET /api/v1/alerts`, avec une petite notification permanente, sans service extérieur (`alerts/AlertService.java`). Quand le téléphone dort profondément, Android peut retarder une alerte : le lien « Battery settings » permet d'exclure Nexus de l'optimisation de batterie.
- **Sons** : bips carrés très courts, fabriqués à la volée (aucun fichier) : deux montants à l'envoi, trois notes au succès, deux graves à l'échec (`ui/Sfx.java`). Désactivables.

Réglages : roue dentée en mode avancé (Sounds, Profiler, Alerts).

On passe de l'un à l'autre avec l'icône écran (vers Simple) ou l'icône de logs (vers Advanced). Le choix est retenu.

## Icônes

Le catalogue du serveur utilise maintenant les mêmes icônes que l'app (œil pour Port scan, vagues pour le volume, `phone`, `server`, `session`, `hud`, `router`). `Pixels.ALIASES` garde les anciens noms pour un serveur pas encore mis à jour. Nouvelles icônes dessinées : `wheel` (bouton de la roue), `computer_off` / `computer_off_red` (PC hors ligne), `session` (Session info), `hud` (Live HUD), `router` (Home network). L'icône de l'application est l'éclair.

## Écrans

| Écran | Rôle |
|---|---|
| `BootActivity` | Vérifie le jeton, charge le catalogue et les agents ; chaque ligne du terminal est une vraie réponse |
| `PairingActivity` | Adresse du serveur et code **Application** du tableau de bord |
| `SimpleActivity` | Affichage simple : une grande icône, toucher pour envoyer |
| `HomeActivity` | Onglet Network (carte) et Logs (50 dernières commandes de ce téléphone) ; roue dentée = réglages, oubli de l'appairage |
| `AgentActivity` | Fiche du PC, commandes par catégorie, commandes récentes |
| `CommandSheet` | Volet du bas : formulaire, confirmation, suivi en direct, résultat |
| `HudActivity` | Live HUD : jauges en direct |
| `LanActivity` | Carte et liste des appareils du réseau local |
| `alerts/AlertService` | Écoute des alertes en arrière-plan, notifications |

Une commande grisée reste touchable et dit pourquoi : PC hors ligne, `shell` non activé sur le PC, `live_feed` pas encore disponible.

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
  widget/  Icônes pixel, angles en escalier, glitch, carte réseau, trajet d'une commande, terminal
app/src/main/res/
  drawable-nodpi/  Tes icônes (px_<nom>.png)
  font/            Polices du site
```

Les résultats s'affichent comme sur le web (`ResultView`) : une commande ajoutée au catalogue du serveur apparaît et s'affiche sans toucher à l'app. Ajouter ses champs à `LABELS` leur donne seulement un libellé lisible.

## Vérifié

Compilé hors Gradle (aapt, javac, dx, apksigner) et parcouru de bout en bout avec Robolectric contre `npm run demo` : appairage, démarrage, carte, fiche, System info, Ping, Shut down (confirmation), Launch an app, Shell grisé, Port scan, Screenshot, Logs, réglages ; en mode simple : roue plein écran (favoris, catégorie puis commande, pages « More » de l'anneau et de l'arc), fiche profil, Live HUD, carte du réseau local, alertes (une vraie alerte d'intrusion reçue du serveur de démo), armement de Shut down, System info, Screenshot, message saisi sous l'icône, application, échec de traceroute. **Pas encore testé sur un vrai téléphone**, ni avec Gradle et Android Studio.
