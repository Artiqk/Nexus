# Agent Windows à télécharger

Sur le VPS, ces fichiers arrivent tout seuls à chaque nouvelle version (docs/DEPLOIEMENT.md, « Mises à jour automatiques »). À la main :

Déposer ici `NexusAgent.exe`, l'exécutable autonome de l'agent (environ 37 Mo, .NET inclus).
Le tableau de bord le propose alors au téléchargement (fiche du serveur, « Downloads »), avec
l'adresse publique du serveur (`PUBLIC_URL`) ajoutée à la fin du fichier : au premier lancement,
l'agent la connaît déjà. Depuis la fenêtre d'un code d'appairage agent, le code est ajouté aussi.

Pour le reconstruire, depuis les sources de l'agent :

```
cd src/NexusAgent
dotnet publish -c Release -r win-x64 --self-contained -p:PublishSingleFile=true -p:EnableCompressionInSingleFile=true -o publish
```

`Nexus.ipa`, l'app iPhone, se pose au même endroit : le tableau de bord la donne telle quelle.

Un autre emplacement se règle avec `AGENT_EXE` dans `.env`.

## Proposer la mise à jour sur le téléphone

Déposer aussi `NexusAgent.exe.json`, écrit par `NexusAgent.exe sign` (voir « Mettre à jour » dans le README de l'agent). Copier l'exécutable d'abord, puis ce fichier. Sans lui, le téléchargement marche toujours mais le téléphone ne propose rien. La clé de signature ne va jamais sur le serveur.
