# Architecture

Où se trouve chaque chose, pourquoi, et où intervenir pour faire évoluer le projet.

## Vue d'ensemble

```mermaid
flowchart LR
  app[Application Android] -- "HTTPS, port 3000" --> api
  agent[Agent Windows] -- "WebSocket, port 3000" --> hub
  web[Navigateur] -- "local, port 3001" --> admin
  subgraph Nexus Server
    api[http/api] --> services
    admin[http/admin] --> services
    hub[websocket] --> services
    services --> database[(database)]
  end
```

Un seul processus Node, deux ports : l'API publique (3000) et le tableau de bord, accessible uniquement depuis la machine (3001).

## Les dossiers

| Dossier | Responsabilité | Peut utiliser |
|---|---|---|
| `src/shared/` | Erreurs et constantes communes | rien |
| `src/catalogue/` | Liste fermée des commandes, vérification des paramètres | `shared` |
| `src/database/` | Lecture et écriture SQLite. Seul endroit avec du SQL | rien |
| `src/services/` | Les règles : appairage, vie d'une commande, révocation | `catalogue`, `shared` |
| `src/websocket/` | Connexions des agents : qui est là, envoyer, recevoir | `shared` |
| `src/http/` | Traduit HTTP en appels aux services, et l'inverse | `catalogue`, `shared` |
| `public/` | Tableau de bord, sans étape de compilation | |
| `simulator/` | Agent et application simulés, démo | |
| `tests/` | `tests/unit/` pour une pièce seule, `tests/integration/` pour le serveur entier | |
| `docs/` | Cette documentation | |

Trois fichiers à la racine de `src/` relient le tout :

- `src/server.js` : point d'entrée, démarrage et arrêt.
- `src/nexus.js` : crée chaque module et lui donne ce dont il a besoin.
- `src/config.js` : réglages.

Et `src/types.d.ts` décrit la forme de toutes les données : c'est le bon endroit pour comprendre ce qu'est un `Device` ou une `Command`.

### Pourquoi un service n'importe pas la base

Un service reçoit ses dépendances en paramètre :

```js
const devices = createDevices({ table: database.devices, journal, changes })
```

On voit d'un coup d'œil de quoi chaque module a besoin, et un test peut lui fournir une base en mémoire. `src/nexus.js` est le seul fichier à connaître tout le monde.

Ces règles sont vérifiées par `tests/unit/architecture.test.js` : un import interdit fait échouer la CI.

### Le tableau de bord

| Dossier | Responsabilité |
|---|---|
| `public/js/core/` | État, flux temps réel, appels à l'API, mise à jour du DOM |
| `public/js/components/` | Morceaux partagés entre plusieurs vues |
| `public/js/views/` | Une vue par zone de l'écran |
| `public/css/` | Une feuille par zone. Couleurs et polices dans `public/css/tokens.css` |

`core/stream.js` met à jour `core/state.js`, qui demande à toutes les vues de se redessiner. Les vues ne se parlent pas directement.

## Le trajet d'un ping

```mermaid
sequenceDiagram
  participant A as Application
  participant H as http/api/routes/commands.js
  participant S as services/commands.js
  participant W as websocket/hub.js
  participant G as Agent
  A->>H: POST /commands
  H->>S: create()
  S->>S: vérifie, enregistre (waiting)
  S->>W: send()
  W->>G: command + request_id
  S-->>A: 202 + request_id
  G->>W: running
  W->>S: receive()
  G->>W: result + request_id
  W->>S: receive() puis finish() (done)
  A->>H: GET /commands/:request_id
  H-->>A: résultat
```

À chaque étape, le service publie le changement dans `src/services/changes.js`. Le tableau de bord y est abonné par `src/http/admin/routes/stream.js`, ce qui explique qu'il bouge en direct sans que `commands.js` sache qu'il existe.

## Où intervenir

**Ajouter une commande**

1. Une entrée dans `src/catalogue/definitions.js`, et son icône dans `public/icons/`. Cachée : dire dans `rights` quelles commandes visibles elle sert.
2. Une ligne dans le tableau de [PROTOCOLE.md](PROTOCOLE.md).
3. Son exécution dans l'agent. Pour le simulateur : `simulator/lib/fake-commands.js`.

Le tableau de bord et l'API la proposent alors automatiquement.

**Ajouter une route** : un fichier dans `src/http/api/routes/`, branché dans `src/http/api/index.js`. Sa position par rapport à `authenticate` et `requireApplication` décide de qui y a accès.

**Ajouter un code d'erreur** : lever `new NexusError('MON_CODE', 'message')`, puis ajouter son statut HTTP dans `src/http/middleware/errors.js` et dans [PROTOCOLE.md](PROTOCOLE.md).

**Changer la base** : un nouveau fichier numéroté dans `src/database/migrations/`. Il s'applique seul au prochain démarrage. Ne jamais modifier une migration déjà utilisée.

**Ajouter une zone au tableau de bord** : un fichier dans `public/js/views/`, une feuille dans `public/css/`, un élément dans `public/index.html`, et un appel dans `public/js/main.js`.

## Conventions

- Code en anglais, commentaires et textes affichés en français.
- Un commentaire explique **pourquoi**, pas ce que la ligne fait déjà comprendre.
- Les fonctions partagées décrivent leurs paramètres en JSDoc. Côté serveur, `npm run typecheck` vérifie que c'est exact.
- Au-delà de 300 lignes utiles, un fichier se découpe : ESLint le signale.

## Vérifications

`npm run check` lance en local tout ce que lance la CI :

| Commande | Vérifie |
|---|---|
| `npm run lint` | Erreurs courantes, variables inutiles, fichiers trop longs |
| `npm run typecheck` | Concordance entre le code du serveur et ses types documentés |
| `npm test` | Comportement, organisation des dossiers, documentation à jour |

La CI (`../.github/workflows/ci.yml`, à la racine du dépôt) se déclenche à chaque push et chaque pull request. Les tests y tournent sous Linux et sous Windows, avec Node 22 et 24.

## Décisions

| Choix | Raison | Ce que ça coûte |
|---|---|---|
| Jeton par appareil au lieu de mTLS | Même service rendu pour la V1, beaucoup moins de pièces à maintenir | Un jeton volé suffit à se faire passer pour l'appareil, sauf pour commander un PC : il faut aussi HACK |
| HACK vérifié par le serveur (`src/services/unlocks.js`) | Un verrou dans l'application seule ne protège pas d'un jeton volé | Un téléphone appairé avant la 0.22.0 doit l'être à nouveau |
| Verrou HACK coupé par téléphone et par PC, gardé en base | Un PC peu sensible s'ouvre d'un toucher | Pour ce PC, le jeton du téléphone suffit à nouveau |
| Droits d'un téléphone appliqués par le serveur seul (`src/services/rights.js`) | Réglés d'un clic, sans rien changer aux agents ni aux applications | Un serveur piraté peut les lever, sur un PC qui a déjà approuvé ce téléphone |
| `POST` répond `202`, résultat lu ensuite | Commandes longues, réponses tardives et déconnexions suivent le même chemin | L'application doit interroger le serveur |
| SQLite intégré à Node | Rien à installer ni à compiler | Node 22.13 minimum |
| Tableau de bord sans framework ni compilation | Ce qui est dans `public/` est ce que le navigateur exécute | Un peu de code maison dans `public/js/core/dom.js` |
| Types en commentaires, vérifiés par TypeScript | Une documentation qui ne peut pas mentir, sans changer de langage | Trois outils de développement en plus |
