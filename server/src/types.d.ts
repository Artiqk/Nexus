/**
 * Vocabulaire du projet : la forme des données qui circulent entre les modules.
 *
 * Ce fichier ne contient aucun code. Il sert de documentation de référence, et
 * « npm run typecheck » vérifie que le code JavaScript le respecte.
 */

import type { WebSocket } from 'ws'

// --- Appareils ---------------------------------------------------------------

export type DeviceType = 'agent' | 'application'

/** Une application lançable, déclarée par l'agent. Le chemin réel reste sur le PC. */
export interface AgentApp {
  id: string
  name: string
}

/** Ce que l'agent dit de lui-même dans son message « hello ». */
export interface AgentInfo {
  hostname: string | null
  os: string | null
  agent_version: string | null
  /** Les cmd_id que ce PC accepte d'exécuter. */
  commands: string[]
  apps: AgentApp[]
  /** Il sait arrêter une commande en cours (« abort »). */
  can_abort: boolean
  /** SHELL sait aussi passer par Windows PowerShell (paramètre « shell »). */
  can_powershell: boolean
}

export interface Device {
  device_id: string
  type: DeviceType
  name: string
  /** null pour une application, ou pour un agent jamais connecté. */
  info: AgentInfo | null
  created_at: number
  last_seen: number | null
  revoked_at: number | null
}

/** État du lien WebSocket d'un agent. */
export interface LinkStatus {
  online: boolean
  latency_ms: number | null
  latency_history: number[]
  connected_since: number | null
}

/** Un agent tel qu'il est montré à l'extérieur : ni jeton, ni WebSocket. */
export interface AgentView extends AgentInfo {
  device_id: string
  name: string
  /** « busy » = au moins une commande en cours. C'est une information, pas un verrou. */
  status: 'offline' | 'online' | 'busy'
  active_commands: number
  latency_ms: number | null
  connected_since: number | null
  last_seen: number | null
  /** La version plus récente que l'agent peut installer (agent_update), ou null. */
  update: string | null
}

// --- Commandes ---------------------------------------------------------------

export interface ParameterDefinition {
  name: string
  /**
   * file : contenu en base64, jamais gardé (seule sa taille l'est). percent : entier de 0 à 100.
   * screens : numéros d'écrans séparés par des virgules (« 1,2 »), de 1 à 9, sans doublon.
   * path : un chemin relatif au dossier de l'utilisateur sur le PC (« Downloads/NEXUS »), sans « .. ».
   * url : un lien http ou https, sans espace.
   * face : le visage du screamer, « howler » ou « smiler ».
   * shell : l'interpréteur de SHELL, « cmd » ou « powershell ».
   * jam : ce que montre le jammer, « blackout », « bsod » ou « update » ; « off » l'arrête.
   */
  type: 'string' | 'host' | 'app' | 'percent' | 'file' | 'screens' | 'path' | 'url' | 'minutes' | 'audio_device' | 'face' | 'jam' | 'shell'
  label: string
  required: boolean
  max?: number
  placeholder?: string
  hint?: string
  /** Vide : remplacé par l'adresse de l'appareil qui envoie la commande ('sender'). */
  fallback?: 'sender'
  /** Contenu personnel (presse-papiers, shell) : seule sa longueur est gardée dans l'historique. */
  private?: boolean
}

export interface CommandDefinition {
  cmd_id: string
  category: string
  label: string
  /** Nom court en majuscules pour l'étiquette de l'application (« DISCOVER »). */
  tag: string
  icon: string
  /** Délai maximal en millisecondes, compté dès la création. */
  timeout: number
  parameters: ParameterDefinition[]
  /** L'interface demande une confirmation avant l'envoi. */
  confirm: boolean
  /** Le résultat reste en mémoire et n'est jamais écrit sur le disque. */
  volatile: boolean
  /** Affichée, mais pas encore utilisable. */
  planned: boolean
  /** Utilisable, mais jamais montrée comme une commande dans les menus. */
  hidden: boolean
  /**
   * Le champ « data » (base64) du résultat est servi à part, en octets, sur
   * GET /api/v1/commands/:id/file. Le résultat lu en JSON ne le contient plus.
   * Avec « stream » à la place de « data », le fichier est resté sur le PC, qui l'envoie à la demande.
   */
  download: boolean
  /** Peut servir d'étape de routine : rien à lire au retour (pas de page de résultat). */
  routine: boolean
  /**
   * Les droits dont un seul suffit pour l'envoyer (services/rights.js) : elle-même par défaut, ou la
   * commande visible qu'elle sert. Vide : permise à tout téléphone qui a un accès au PC.
   */
  rights: string[]
  /** L'application la montre dans la page de cette autre commande : l'une ne va pas sans l'autre. */
  inside?: string
  /** Lit des choses privées ou lance des programmes : signalée dans les droits du tableau de bord. */
  sensitive: boolean
}

export interface Category {
  id: string
  label: string
  icon: string
}

export type CommandStatus = 'waiting' | 'running' | 'done' | 'failed'

export interface CommandError {
  code: string
  message: string
}

export interface Command {
  request_id: string
  cmd_id: string
  parameters: Record<string, string>
  agent_id: string
  /** device_id de l'application, ou « ADMIN » pour une commande du tableau de bord d'avant 1.1.0. */
  issued_by: string
  status: CommandStatus
  error: CommandError | null
  created_at: number
  started_at: number | null
  finished_at: number | null
  expires_at: number
}

/** Une commande avec son résultat, parfois volumineux : fournie seulement sur demande. */
/** La fin de ce qu'une commande en cours a écrit, telle que l'agent l'envoie au fur et à mesure. */
export interface LiveOutput {
  stdout: string
  stderr: string
}

export interface CommandDetail extends Command {
  result: unknown
  /** Vrai si le résultat était temporaire et a déjà été effacé. */
  result_expired: boolean
  /** Seulement pendant qu'elle tourne (SHELL), jamais écrit sur le disque ; sinon null. */
  output: LiveOutput | null
}

/** Ce que le téléphone a signé, transmis tel quel à l'agent, qui seul le vérifie. */
export interface SignedCommand {
  /** Le JSON exact qui a été signé : agent_id, cmd_id, parameters, at, nonce. */
  payload: string
  /** ECDSA P-256 avec SHA-256, DER en base64. */
  signature: string
  /** La clé publique du téléphone, SPKI en base64. */
  key: string
}

export type Outcome =
  | { status: 'done'; result: unknown }
  | { status: 'failed'; error: CommandError }

// --- Appairage et journal ----------------------------------------------------

export interface PairingCode {
  code: string
  type: DeviceType
  name: string
  created_at: number
  expires_at: number
}

export type EventLevel = 'info' | 'warning' | 'error'

export interface JournalEvent {
  id: number
  at: number
  level: EventLevel
  message: string
  device_id: string | null
}

// --- Alertes pour le téléphone ----------------------------------------------

export type AlertKind = 'online' | 'offline' | 'session' | 'paired'

/** Ce qui s'est passé dans une session Windows, tel que l'agent le signale. */
export type SessionEventName = 'logon' | 'logoff' | 'lock' | 'unlock' | 'remote_connect' | 'remote_disconnect'

export interface SessionDetail {
  event: SessionEventName
  /** Nom d'utilisateur Windows, s'il est connu. */
  user: string | null
  session_id: number | null
}

export interface RoutineStep {
  cmd_id: string
  parameters: Record<string, string>
  /** Ce que le téléphone affiche à côté de l'étape (« Speakers »), facultatif. */
  note?: string
}

export interface Routine {
  id: number
  agent_id: string
  name: string
  steps: RoutineStep[]
  /** S'arrêter dès qu'une étape échoue. */
  stop_on_failure: boolean
  /** Attendre 2 s entre deux étapes. */
  wait_between: boolean
  created_at: number
  updated_at: number
}

export interface RoutineView extends Routine {
  /** Une étape au moins demande une confirmation : toute la routine est tenue. */
  held: boolean
}

export interface Alert {
  id: number
  at: number
  kind: AlertKind
  agent_id: string
  /** Rempli pour « session » et « paired » (agent_id est alors l'appareil appairé, téléphone ou PC). */
  detail: SessionDetail | { type: DeviceType } | null
}

/** Une alerte telle que l'application la reçoit. */
export interface AlertView extends Alert {
  agent_name: string
}

// --- Changements diffusés en direct ------------------------------------------

/** Ce que les services publient, et la donnée qui accompagne chaque type. */
export interface ChangeMap {
  /** device_id d'un appareil créé ou modifié */
  device: string
  /** device_id d'un appareil révoqué */
  revoked: string
  /** device_id d'un téléphone dont les droits ont changé */
  rights: string
  /** device_id d'un appareil qui vient d'être appairé */
  paired: string
  command: Command
  event: JournalEvent
  codes: PairingCode[]
}

// --- WebSocket ---------------------------------------------------------------

export interface Connection {
  ws: WebSocket
  name: string
  /** Vrai une fois le « hello » reçu. */
  ready: boolean
  since: number
  /** Remis à faux à chaque ping, à vrai à chaque pong. */
  alive: boolean
  latency: number | null
  history: number[]
}

/** Un message reçu d'un agent. Rien n'est sûr à part « type » : tout le reste est à vérifier. */
export interface AgentMessage {
  type: string
  [field: string]: unknown
}

// --- Configuration -----------------------------------------------------------

/** Toutes les durées sont en millisecondes. */
export interface Config {
  host: string
  port: number
  adminPort: number
  dbPath: string
  publicUrl: string | null
  /** NexusAgent.exe autonome, servi par le tableau de bord avec l'adresse du serveur. */
  agentExe: string
  /** Dossier des sauvegardes quotidiennes ; null : « backups » à côté de la base. */
  backupDir: string | null
  /** Nombre de sauvegardes gardées ; 0 n'en fait aucune. */
  backupKeep: number
  pairingTtl: number
  heartbeatInterval: number
  helloTimeout: number
  unlockIdle: number
  /** Port UDP de la détection sur le réseau local (services/discovery.js). */
  discoveryPort: number
  retention: number
  volatileTtl: number
  /** Octets de résultats gardés en mémoire, au total. */
  volatileBytesMax: number
  /** Un gros fichier : le temps laissé au PC pour commencer, puis sans un octet de plus. */
  transferArrivalMax: number
  transferStallMax: number
  /** Un PC revenu avant ce délai ne déclenche ni alerte hors ligne ni alerte en ligne. */
  offlineGrace: number
}
