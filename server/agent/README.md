# Agent Windows à télécharger

Déposer ici `NexusAgent.exe`, l'exécutable autonome de l'agent (environ 37 Mo, .NET inclus).
Le tableau de bord le propose alors au téléchargement (« Download the Windows agent »), avec
l'adresse publique du serveur (`PUBLIC_URL`) ajoutée à la fin du fichier : au premier lancement,
l'agent la connaît déjà. Depuis la fenêtre d'un code d'appairage agent, le code est ajouté aussi.

Pour le reconstruire, depuis les sources de l'agent :

```
cd src/NexusAgent
dotnet publish -c Release -r win-x64 --self-contained -p:PublishSingleFile=true -p:EnableCompressionInSingleFile=true -o publish
```

## Mise à jour automatique des PC

Déposer aussi `NexusAgent.exe.json`, écrit par `NexusAgent.exe sign` (voir « Mettre à jour » dans le README de l'agent). Copier l'exécutable d'abord, puis ce fichier. Sans lui, le téléchargement marche toujours mais les PC ne se mettent pas à jour. La clé de signature ne va jamais sur le serveur.

Un autre emplacement se règle avec `AGENT_EXE` dans `.env`.
