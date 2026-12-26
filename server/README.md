# Nexus Server

Serveur central de Nexus : API REST pour l'application, WebSocket pour les agents, et tableau de bord d'administration.

Il faut **Node.js 22.13 ou plus récent** (`node -v` pour vérifier).

## Voir le tableau de bord tout de suite

```
npm install
npm run demo
```

Ouvre http://127.0.0.1:3001. Trois PC et deux téléphones simulés s'échangent de vraies commandes. La démo utilise une base temporaire, effacée à l'arrêt.

## L'utiliser pour de vrai

Arrête la démo (Ctrl+C), puis :

1. `npm start`, et ouvre http://127.0.0.1:3001.
2. Clique sur **Ajouter un appareil**, choisis « Agent », donne-lui un nom. Un code s'affiche.
3. Dans un autre terminal : `npm run agent TON-CODE`. L'agent simulé apparaît sur la carte.
4. Choisis le PC sur la carte. Les commandes viennent d'un téléphone : `npm run app` en simule un.

Même chose côté application, dans un troisième terminal. Une fois le code échangé, clique sur le téléphone sur la carte et donne-lui des droits : il ne voit aucun PC avant.

```
npm run app TON-CODE                       échange le code contre un jeton
npm run app                                liste les agents
npm run app AGENT-001 ping                 envoie une commande, attend le résultat
npm run app AGENT-001 traceroute host=exemple.fr
```

### Le vrai agent Windows

Dépose `NexusAgent.exe` (l'exécutable autonome) dans `agent/` (voir `agent/README.md`). Le tableau de bord le propose alors au téléchargement : bouton **Download the Windows agent** sur la fiche du serveur, ou **Download the agent with this code** dans la fenêtre d'un code agent. Le fichier téléchargé contient déjà l'adresse du serveur (et le code) : sur le PC, un double-clic l'installe.

Le simulateur ne touche jamais à ta machine : « Éteindre » ou « Verrouiller » répondent seulement que c'est fait.

## Développer

| Commande | Effet |
|---|---|
| `npm run dev` | Redémarre le serveur à chaque modification de `src/` |
| `npm run check` | Lance tout ce que vérifie la CI : lint, types, tests |

## Documentation

- [Architecture](docs/ARCHITECTURE.md) : où se trouve chaque chose, et où intervenir.
- [Protocole](docs/PROTOCOLE.md) : ce que l'agent C# et l'application Android doivent respecter.
- [Déploiement](docs/DEPLOIEMENT.md) : mise en ligne sur le VPS.

## Choix de sécurité

- **Jetons.** 256 bits d'aléa par appareil. Le serveur ne garde que leur empreinte SHA-256.
- **HACK.** Un jeton d'application ne commande rien seul : le téléphone signe un défi avec une clé que débloque l'empreinte ou le code. Cinq minutes sans s'en servir, et le PC se reverrouille.
- **Commandes signées.** Le téléphone signe chaque commande et l'agent la vérifie, avec les seuls téléphones approuvés sur le PC. Un serveur compromis ne peut ni créer, ni changer, ni rejouer une commande. Il voit encore passer les paramètres et les résultats.
- **Droits.** Chaque téléphone ne voit que les PC choisis pour lui, et n'y lance que les commandes cochées. Le serveur est seul à l'appliquer.
- **Double liste.** Le serveur refuse toute commande absente du catalogue, et chaque agent annonce celles qu'il accepte.
- **`shell` est désactivé par défaut.** Il figure au catalogue, mais le simulateur ne l'annonce pas. Dans l'agent C#, il devra s'activer dans un fichier local au PC, jamais à distance.
- **Captures d'écran.** Gardées 5 minutes en mémoire, jamais écrites sur le disque.
- **Tableau de bord.** Sans mot de passe, donc jamais exposé : il n'écoute que sur `127.0.0.1`.

## Ce qui n'est pas fait

- `live_feed` (écran en direct) : il faut un flux vidéo, pas une réponse unique. La commande est visible mais désactivée.

## Icônes et polices

Les icônes de `public/icons/` sont celles du projet. Celles de `public/icons/provisoires/` comblent ce qui manquait à la série : serveur, téléphone, média (4), applications, scan de ports. Pour les remplacer, garde le même nom de fichier.

Polices, toutes sous licence OFL (textes joints dans `public/fonts/`) : Jersey 10 pour les titres, Sofia Sans Semi Condensed pour le texte, JetBrainsMono Nerd Font pour les logs.
