/**
 * Configuration : variables d'environnement, ou fichier .env s'il existe.
 * Les réglages possibles sont décrits dans .env.example.
 */
const fs = require('node:fs')
const path = require('node:path')
const { VOLATILE_BYTES_MAX } = require('./shared/limits')

const root = path.join(__dirname, '..')
const envFile = path.join(root, '.env')
if (fs.existsSync(envFile)) process.loadEnvFile(envFile)

const SECOND = 1000
const MINUTE = 60 * SECOND
const DAY = 24 * 60 * MINUTE

/** @type {import('./types').Config} */
const config = {
  host: process.env.HOST ?? '127.0.0.1',
  port: Number(process.env.PORT ?? 3000),
  adminPort: Number(process.env.ADMIN_PORT ?? 3001),
  dbPath: path.resolve(root, process.env.DB_PATH ?? './data/nexus.db'),
  publicUrl: process.env.PUBLIC_URL ?? null, // null : l'adresse locale
  agentExe: path.resolve(root, process.env.AGENT_EXE ?? './agent/NexusAgent.exe'), // agent Windows à télécharger
  backupDir: process.env.BACKUP_DIR ? path.resolve(root, process.env.BACKUP_DIR) : null, // null : « backups » à côté de la base
  backupKeep: Number(process.env.BACKUP_KEEP ?? 7), // sauvegardes quotidiennes gardées ; 0 les arrête

  pairingTtl: 10 * MINUTE, // durée de vie d'un code d'appairage
  heartbeatInterval: 10 * SECOND, // fréquence des pings envoyés aux agents
  helloTimeout: 5 * SECOND, // délai laissé à l'agent pour se présenter
  unlockIdle: 5 * MINUTE, // sans commande pendant ce temps, un PC se reverrouille pour le téléphone
  discoveryPort: 3000, // UDP, connu d'avance par l'application : ne suit pas PORT
  retention: 30 * DAY, // conservation de l'historique
  volatileTtl: 5 * MINUTE, // durée de vie en mémoire des captures, des fichiers et du shell
  volatileBytesMax: VOLATILE_BYTES_MAX, // place totale de ces résultats en mémoire
  transferArrivalMax: 45 * SECOND, // un gros fichier : le temps laissé au PC pour commencer à l'envoyer
  transferStallMax: 60 * SECOND, // puis sans un octet de plus
  offlineGrace: 20 * SECOND, // une coupure plus courte ne prévient pas le téléphone
}

module.exports = config
