# Déploiement sur le VPS

> Cette procédure n'a pas encore été testée sur un vrai VPS.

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
