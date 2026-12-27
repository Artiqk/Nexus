# Déploiement sur le VPS

Node n'est jamais exposé directement : il reste sur `127.0.0.1`, et Caddy s'occupe du HTTPS.

## Réglages

Dans `.env` :

```
PUBLIC_URL=https://nexus.ton-domaine.fr
```

Garde `HOST=127.0.0.1`. Installe sans les outils de développement : `npm ci --omit=dev`.

## Caddy

Le fichier `Caddyfile`, qui couvre l'API et le WebSocket des agents :

```
nexus.ton-domaine.fr {
    reverse_proxy 127.0.0.1:3000
}
```

## Pare-feu

Ouvre seulement 80, 443 et SSH. Le port 3001 ne doit figurer ni dans Caddy ni dans le pare-feu : le tableau de bord n'a pas de mot de passe.

## Ouvrir le tableau de bord depuis chez toi

```
ssh -L 3001:127.0.0.1:3001 utilisateur@ton-vps
```

Puis http://127.0.0.1:3001, tant que la connexion SSH reste ouverte.

## Sauvegarde

Tout est dans le dossier `data/`. Arrête le serveur avant de le copier : SQLite y garde plusieurs fichiers qui vont ensemble.

Le serveur fait aussi lui-même une copie cohérente de la base une fois par jour (au démarrage, puis il vérifie chaque heure), dans `data/backups/nexus-AAAA-MM-JJ.db`, et garde les 7 dernières. `BACKUP_DIR` choisit un autre dossier (un disque à part, c'est mieux), `BACKUP_KEEP` le nombre gardé (0 les arrête). Pour revenir à une copie : arrête le serveur, remplace `data/nexus.db` par elle (et supprime `nexus.db-wal` et `nexus.db-shm`), relance.

## Mises à jour automatiques

Chaque fusion dans `testing` met à jour le VPS (`../.github/workflows/deploy.yml`) :

1. GitHub lance les tests du serveur et ceux de l'agent. Un échec arrête tout.
2. Si la version de l'agent dépasse celle du VPS, il compile et signe `NexusAgent.exe`.
3. Il se connecte en SSH à `deploy/nexus-deploy`, qui prend le commit sur GitHub, installe les dépendances et relance `nexus.service`.
4. Si `/health` ne répond pas en 30 s, l'ancien code revient et le déploiement échoue. La base ne revient pas en arrière : après une migration, reprendre une copie de `data/backups/`.
5. Le nouvel agent est déposé en dernier. Les PC attendent toujours UPDATE dans l'app.
6. Le même agent est publié sur GitHub, dans la release `agent`. Son lien ne change jamais : https://github.com/Artiqk/Nexus/releases/download/agent/NexusAgent.exe. Il ne contient ni adresse ni code.

L'app iPhone suit un autre chemin : « iOS app », lancé à la main sur `testing`, envoie `Nexus.ipa` au VPS, et seul le tableau de bord la donne.

`.env` et `data/` ne sont jamais touchés. Une modification faite à la main sur le VPS dans un fichier suivi par git peut bloquer le déploiement, sans être écrasée.

### Mise en place, une seule fois

Le script attend le dépôt dans `/opt/nexus` (à ton compte habituel, branche `testing`) et un service `nexus`, qui tourne sous le compte `nexus`. `git` et `npm` se lancent sans sudo ; il ne reste que pour le service et `nexus-deploy`.

1. Sur le VPS :
   ```
   git -C /opt/nexus pull
   sudo install -m 755 /opt/nexus/server/deploy/nexus-deploy /usr/local/sbin/
   sudo nexus-deploy setup
   ```
   Une modification de ce script demande de refaire la ligne `install` : un déploiement ne le remplace pas.
2. Sur GitHub, Settings > Environments : créer `production`, avec « Selected branches » limité à `testing`.
3. Y ajouter cinq secrets : `VPS`, `VPS_KNOWN_HOSTS` et `VPS_SSH_KEY`, affichés par `setup`, puis `UPDATE_KEY` (tout le contenu du `.pem`) et `UPDATE_KEY_PASSWORD`.
4. Actions > Deploy > Re-run all jobs, ou la prochaine fusion.

Le port SSH doit être ouvert à toutes les adresses : celles de GitHub changent.

### Passer le dépôt de root à son compte

Pour un `/opt/nexus` cloné avec sudo, une seule fois, depuis son compte habituel et dans cet ordre : l'ancien script ne sait pas déployer dans un dépôt qui n'est pas à root.

```
sudo install -m 755 /opt/nexus/server/deploy/nexus-deploy /usr/local/sbin/
grep -q as_owner /usr/local/sbin/nexus-deploy && sudo find /opt/nexus -path /opt/nexus/server/data -prune -o -exec chown -h "$USER:" {} +
sudo chown "$USER:nexus" /opt/nexus/server/.env
sudo chmod 640 /opt/nexus/server/.env
```

`data/` reste au compte `nexus`, seul à la lire. Le serveur n'a pas besoin de redémarrer.

### Ce que ça risque

La clé SSH ne donne pas de session : elle ne peut que déployer un commit déjà dans `testing` et déposer un agent, que les PC refusent s'il est mal signé, ou une app iPhone, que rien ne signe : une clé volée pourrait en déposer une fausse. Un compte GitHub volé peut en revanche modifier `testing`, donc prendre le serveur, et signer un agent. Garder la double authentification sur GitHub. En cas de doute, `sudo nexus-deploy setup` remplace la clé SSH, et `sudo userdel nexus-deploy` coupe tout.
