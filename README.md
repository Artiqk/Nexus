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

- **Roue** : maintenir le doigt 0,2 s n'importe où : la roue s'ouvre un peu au-dessus du pouce, et le doigt la pilote à distance, mouvement pour mouvement. Un grand aperçu en haut de l'écran (grosse icône, nom, catégorie) montre ce qui est visé, même caché sous le pouce ; chaque changement de case vibre. Les catégories se choisissent par la direction (comme des parts de tarte), sans zone morte. En sortant de l'anneau, la catégorie se verrouille et ses commandes se déplient en arc dans la même direction ; la case visée grossit et ressort de l'anneau. Cinq commandes au plus par arc : au-delà, une case « More » passe à la page suivante (rester dessus ou la relâcher). Relâcher sur une commande la choisit, revenir sur l'anneau change de catégorie, relâcher au centre referme. Le bouton roue en bas l'ouvre aussi, pour choisir en deux touchers.
- Glisser à gauche ou à droite passe à la commande voisine ; les flèches du haut (ou le nom) changent de PC.
- **Paramètres** : un champ apparaît sous le nom de la commande (message, hôte du ping ou du traceroute, commande shell). On tape, puis on touche l'icône. Ce qui est tapé est gardé pour chaque commande.
- Toucher l'icône envoie : l'écran s'inverse trois fois, l'icône bat pendant l'attente, un flash blanc marque la réussite, l'icône rouge clignote en cas d'échec. Toucher ailleurs ferme seulement le clavier.
- Le résultat tient en une ou deux lignes (`Summary`), la capture d'écran prend la place de l'icône. « Details » ouvre le résultat complet du mode avancé.
- Actions dangereuses (Shut down, Restart, Sleep, Shell) : un premier toucher les arme en rouge, un second dans les 3 secondes les envoie.
- Chaque application déclarée par l'agent devient sa propre commande (Firefox, Spotify…). Seules les commandes que ce PC accepte sont proposées.

**Advanced** : la carte du réseau, la fiche de chaque PC, toutes les commandes et les logs.

On passe de l'un à l'autre avec l'icône en forme d'œil (vers Simple) ou l'icône de logs (vers Advanced). Le choix est retenu.

## Icônes remplacées par l'application

`Pixels.ALIASES` remplace certaines icônes envoyées par le catalogue du serveur :

| Catalogue | Affichée |
|---|---|
| `provisoires/port_scan` | `spying` (l'œil) |
| `audio_down` / `audio_up` | `audio_low` / `audio_high` |
| `provisoires/phone` / `provisoires/server` | `phone` / `server`, redessinées |

À reporter un jour dans `src/catalogue/definitions.js` du serveur pour que le tableau de bord affiche les mêmes. L'icône de l'application est l'éclair.

## Écrans

| Écran | Rôle |
|---|---|
| `BootActivity` | Vérifie le jeton, charge le catalogue et les agents ; chaque ligne du terminal est une vraie réponse |
| `PairingActivity` | Adresse du serveur et code **Application** du tableau de bord |
| `SimpleActivity` | Affichage simple : une grande icône, toucher pour envoyer |
| `HomeActivity` | Onglet Network (carte) et Logs (50 dernières commandes de ce téléphone) ; roue dentée = réglages, oubli de l'appairage |
| `AgentActivity` | Fiche du PC, commandes par catégorie, commandes récentes |
| `CommandSheet` | Volet du bas : formulaire, confirmation, suivi en direct, résultat |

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

Compilé hors Gradle (aapt, javac, dx, apksigner) et parcouru de bout en bout avec Robolectric contre `npm run demo` : appairage, démarrage, carte, fiche, System info, Ping, Shut down (confirmation), Launch an app, Shell grisé, Port scan, Screenshot, Logs, réglages ; en mode simple : roue (aperçu, catégorie puis commande, pages « More »), armement de Shut down, System info, Screenshot, message saisi sous l'icône, application, échec de traceroute. **Pas encore testé sur un vrai téléphone**, ni avec Gradle et Android Studio.
