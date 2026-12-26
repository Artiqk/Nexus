/**
 * Cycle de vie d'une commande :
 *
 *   waiting ──► running ──► done
 *      │           │
 *      └───────────┴──────► failed   (erreur, délai dépassé, agent déconnecté)
 *
 * C'est le request_id qui relie la réponse de l'agent à la demande d'origine.
 */

/** @import { AgentMessage, Command, CommandDetail, LiveOutput, Outcome, SignedCommand } from '../types' */

const crypto = require('node:crypto')
const catalogue = require('../catalogue')
const { NexusError } = require('../shared/errors')
const { LIVE_CHARS_MAX } = require('../shared/limits')

const HOUR = 60 * 60 * 1000
/** Un agent qui ne l'annonce pas ne vérifie pas les signatures : il exécuterait n'importe quoi. */
const TRUST_PHONE = 'trust_phone'
/** L'échec d'une commande arrêtée par son téléphone : voulu, donc jamais une erreur du journal. */
const ABORTED = 'ABORTED'
/** Ce que l'application relit toute seule : absent de ses LOGS, où ces lignes cachaient les vraies commandes. */
const AUTOMATIC = new Set([
  TRUST_PHONE, 'timer_status', 'jammer_status', 'now_playing', 'audio_outputs', 'volume_get', 'screen_list', 'live_stats', 'event_log',
  'app_list', 'cipher_wait', 'cipher_send', 'cipher_close',
])
/** Renvoyées sans arrêt tant que leur page est ouverte : une seule ligne par visite. */
const LIVE = new Set(['process_list', 'eavesdrop'])

/** @param {string} code @param {string} message @returns {Outcome} */
const failure = (code, message) => ({ status: 'failed', error: { code, message } })

/** La fin d'un texte reçu d'un agent. @param {unknown} text */
const tail = (text) => (typeof text === 'string' ? text.slice(-LIVE_CHARS_MAX) : '')

/** Le contenu gardé en mémoire (bytes), ou resté sur le PC, qui l'enverra à la demande (services/transfers.js). */
/** @typedef {{ name: string, size: number, bytes: Buffer | null }} DownloadedFile */
/** @typedef {{ result: unknown, file: DownloadedFile | null, size: number, expires_at: number }} KeptResult */

/**
 * Sépare le contenu d'un fichier (« data », en base64) du reste du résultat : le JSON
 * reste léger, les octets sont servis à part. Avec « stream », il n'y a que la description :
 * le fichier est resté sur le PC.
 * @param {unknown} result
 * @returns {{ result: unknown, file: DownloadedFile | null }}
 */
function splitFile(result) {
  const fields = /** @type {Record<string, unknown> | null} */ (result && typeof result === 'object' ? result : null)
  if (fields?.stream === true && Number.isSafeInteger(fields.size) && Number(fields.size) >= 0) {
    const { stream, ...rest } = fields
    return { result: { ...rest, download: stream }, file: { name: String(rest.name ?? 'file'), size: Number(rest.size), bytes: null } }
  }
  if (typeof fields?.data !== 'string') return { result, file: null }
  const { data, ...rest } = fields
  const bytes = Buffer.from(/** @type {string} */ (data), 'base64')
  return { result: { ...rest, download: true }, file: { name: String(rest.name ?? 'file'), size: bytes.length, bytes } }
}

/**
 * Traduit le message « result » d'un agent. Ses champs ne sont pas sûrs : on les borne.
 * @param {AgentMessage} message
 * @returns {Outcome}
 */
function readOutcome(message) {
  if (message.status === 'done') return { status: 'done', result: message.result ?? null }
  const error = /** @type {{ code?: unknown, message?: unknown } | undefined} */ (message.error)
  return failure(
    String(error?.code ?? 'AGENT_ERROR').slice(0, 60),
    String(error?.message ?? 'The agent reported an error.').slice(0, 500),
  )
}

/**
 * @param {{
 *   table: import('../database').Database['commands'],
 *   devices: import('./devices').Devices,
 *   hub: import('../websocket/hub').Hub,
 *   journal: import('./journal').Journal,
 *   changes: import('./changes').Changes,
 *   volatileTtl: number,
 *   volatileBytesMax: number,
 * }} deps
 */
function createCommands({ table, devices, hub, journal, changes, volatileTtl, volatileBytesMax }) {
  /** @type {Map<string, KeptResult>} résultats jamais écrits en base */
  const volatileResults = new Map()
  let volatileBytes = 0
  /** @type {Map<string, LiveOutput>} ce que les commandes en cours ont déjà écrit, en mémoire seulement */
  const liveOutputs = new Map()

  /** @param {string} id */
  function forget(id) {
    volatileBytes -= volatileResults.get(id)?.size ?? 0
    volatileResults.delete(id)
  }

  /** Garde un résultat en mémoire, en retirant les plus anciens s'il n'y a plus la place. @param {string} id @param {ReturnType<typeof splitFile>} kept */
  function keep(id, kept) {
    const size = (kept.file?.bytes?.length ?? 0) + Buffer.byteLength(JSON.stringify(kept.result) ?? '')
    volatileResults.set(id, { ...kept, size, expires_at: Date.now() + volatileTtl })
    volatileBytes += size
    for (const oldest of volatileResults.keys()) {
      if (volatileBytes <= volatileBytesMax || oldest === id) break
      forget(oldest)
    }
  }

  /**
   * La commande, si elle existe et que le demandeur peut la lire.
   * Même erreur si elle appartient à un autre : on ne confirme pas qu'elle existe.
   * @param {string} id
   * @param {string} [issuedBy]
   */
  function readable(id, issuedBy) {
    const command = table.find(id)
    if (!command || (issuedBy && command.issued_by !== issuedBy)) {
      throw new NexusError('COMMAND_NOT_FOUND', 'This command does not exist.')
    }
    return command
  }

  /** @param {string} id */
  const mustFind = (id) => /** @type {Command} */ (table.find(id))

  /** @param {string} id */
  function publish(id) {
    const command = mustFind(id)
    changes.publish('command', command)
    changes.publish('device', command.agent_id) // son nombre de commandes en cours a pu changer
  }

  /**
   * Termine une commande. Retourne false si elle l'était déjà.
   * @param {Command} command
   * @param {Outcome} outcome
   */
  function finish(command, outcome) {
    const definition = catalogue.get(command.cmd_id)
    const volatile = outcome.status === 'done' && definition?.volatile === true

    const stored = volatile ? { status: /** @type {const} */ ('done'), result: null } : outcome
    if (!table.finish(command.request_id, stored, Date.now())) return false
    liveOutputs.delete(command.request_id)

    if (volatile) {
      keep(command.request_id, definition.download ? splitFile(outcome.result) : { result: outcome.result, file: null })
    }
    if (outcome.status === 'failed') {
      const what = definition?.label ?? command.cmd_id
      const where = devices.get(command.agent_id)?.name ?? command.agent_id
      if (outcome.error.code === ABORTED) journal.info(`${what} aborted on ${where}`, command.agent_id)
      else journal.error(`${what} failed on ${where}: ${outcome.error.message}`, command.agent_id)
    }
    publish(command.request_id)
    return true
  }

  /** @param {string} agentId @param {AgentMessage} message */
  function receive(agentId, message) {
    // L'affaire de services/alerts.js et de services/transfers.js
    if (message.type === 'session_event' || message.type === 'upload_failed') return
    const command = typeof message.request_id === 'string' ? table.find(message.request_id) : null
    // Un agent ne peut répondre qu'à ses propres commandes.
    if (!command || command.agent_id !== agentId) {
      return journal.warning('Reply received for an unknown command', agentId)
    }
    if (message.type === 'running') {
      if (table.start(command.request_id, Date.now())) publish(command.request_id)
    } else if (message.type === 'output') {
      // Arrivé après la fin (délai dépassé) : plus personne ne le lit.
      if (command.status === 'running') liveOutputs.set(command.request_id, { stdout: tail(message.stdout), stderr: tail(message.stderr) })
    } else if (message.type === 'result') {
      if (!finish(command, readOutcome(message))) journal.warning('Reply arrived too late, ignored', agentId)
    }
  }

  hub.on('message', receive)

  // L'agent parti, plus personne ne répondra : inutile d'attendre la fin du délai.
  hub.on('offline', (agentId) => {
    for (const command of table.listActiveOf(agentId)) {
      finish(command, failure('AGENT_DISCONNECTED', 'The agent disconnected.'))
    }
  })

  // Au démarrage, une commande encore active date d'avant l'arrêt du serveur.
  for (const command of table.listActive()) {
    finish(command, failure('SERVER_RESTARTED', 'The server restarted.'))
  }

  return {
    /**
     * Vérifie tout, enregistre la commande, puis transmet à l'agent ce que le téléphone a signé.
     * N'attend pas la réponse.
     *
     * @param {{ cmdId: unknown, agentId: unknown, parameters?: unknown, signed: SignedCommand, issuedBy: string, sender?: string }} request
     * @returns {Command}
     */
    create({ cmdId, agentId, parameters = {}, signed, issuedBy, sender }) {
      const definition = catalogue.get(cmdId)
      if (!definition) throw new NexusError('UNKNOWN_COMMAND', 'This command does not exist.')
      if (definition.planned) throw new NexusError('NOT_IMPLEMENTED', 'This command is not available yet.')

      const agent = devices.get(agentId)
      if (agent?.type !== 'agent') throw new NexusError('AGENT_NOT_FOUND', 'This agent does not exist.')
      if (!agent.info || !hub.status(agent.device_id).online) {
        throw new NexusError('AGENT_OFFLINE', `${agent.name} is offline.`)
      }
      if (!agent.info.commands.includes(TRUST_PHONE)) {
        throw new NexusError('AGENT_OUTDATED', `Update the agent on ${agent.name}: it does not check signed commands.`)
      }
      if (!agent.info.commands.includes(definition.cmd_id)) {
        throw new NexusError('COMMAND_NOT_ALLOWED', `${agent.name} does not accept this command.`)
      }

      const now = Date.now()
      const checked = catalogue.checkParameters(definition, parameters, agent.info, sender)
      const command = {
        request_id: crypto.randomUUID(),
        cmd_id: definition.cmd_id,
        // Gardés sans le contenu des fichiers : l'agent seul reçoit les paramètres complets, dans « payload ».
        parameters: catalogue.storedParameters(definition, checked),
        agent_id: agent.device_id,
        issued_by: issuedBy,
        created_at: now,
        expires_at: now + definition.timeout,
      }
      table.insert(command)
      publish(command.request_id)

      const { request_id } = command
      // Ni sender ni stream ne sont signés : l'un ne sert qu'à un traceroute sans hôte, l'autre dit
      // que ce serveur sait demander un fichier à part (« upload »)
      if (!hub.send(agent.device_id, { type: 'command', request_id, ...signed, sender, stream: true })) {
        finish(mustFind(request_id), failure('SEND_FAILED', 'The command could not be sent.'))
      }
      return mustFind(request_id)
    },

    /**
     * Demande à l'agent d'arrêter une commande en cours. C'est lui qui la termine : ABORTED s'il l'a
     * arrêtée, son vrai résultat si c'était trop tard. Déjà finie : rien à faire.
     *
     * @param {string} id
     * @param {string} issuedBy seul l'auteur de la commande peut l'arrêter
     * @returns {Command}
     */
    abort(id, issuedBy) {
      const command = readable(id, issuedBy)
      if (command.status === 'done' || command.status === 'failed') return command
      const agent = devices.get(command.agent_id)
      if (!agent?.info?.can_abort) throw new NexusError('AGENT_OUTDATED', `Update the agent on ${agent?.name ?? command.agent_id}: it cannot stop a command.`)
      if (!hub.send(command.agent_id, { type: 'abort', request_id: id })) throw new NexusError('AGENT_OFFLINE', `${agent.name} is offline.`)
      return command
    },

    /**
     * Une commande et son résultat.
     *
     * @param {string} id
     * @param {string} [issuedBy] si fourni, seul l'auteur de la commande peut la lire
     * @returns {CommandDetail}
     */
    get(id, issuedBy) {
      const command = readable(id, issuedBy)
      const kept = volatileResults.get(id)
      const volatile = catalogue.get(command.cmd_id)?.volatile === true
      return {
        ...command,
        result: kept ? kept.result : table.findResult(id),
        result_expired: command.status === 'done' && volatile && !kept,
        output: liveOutputs.get(id) ?? null,
      }
    },

    /**
     * Le fichier rendu par une commande « download ».
     *
     * @param {string} id
     * @param {string} [issuedBy]
     * @returns {DownloadedFile}
     */
    file(id, issuedBy) {
      readable(id, issuedBy)
      const file = volatileResults.get(id)?.file
      if (!file) throw new NexusError('FILE_NOT_AVAILABLE', 'This file is no longer available. Ask for it again.')
      return file
    },

    /** Un fichier qui part encore reste disponible, comme s'il venait d'être lu. @param {string} id */
    touch(id) {
      const kept = volatileResults.get(id)
      if (!kept) return
      volatileResults.delete(id) // remis en dernier : les plus anciens partent d'abord
      volatileResults.set(id, { ...kept, expires_at: Date.now() + volatileTtl })
    },

    list: (limit = 200) => table.list(limit),
    /**
     * Ce que l'application a demandé pour son utilisateur, sans ses relectures automatiques.
     *
     * @param {string} deviceId
     * @param {(agentId: string) => boolean} sees Les PC que cette application a le droit de voir.
     * @param {string} [agentId] Seulement vers ce PC.
     */
    listBy(deviceId, sees, agentId, limit = 50) {
      /** @type {Command[]} */
      const chosen = []
      for (const command of table.eachByIssuer(deviceId)) {
        if ((agentId !== undefined && command.agent_id !== agentId) || !sees(command.agent_id)) continue
        const last = chosen.at(-1)
        const repeated = LIVE.has(command.cmd_id) && last?.cmd_id === command.cmd_id && last.agent_id === command.agent_id
        if (!AUTOMATIC.has(command.cmd_id) && !repeated && chosen.push(command) === limit) break
      }
      return chosen
    },
    /**
     * Les derniers lancements d'une commande sur un PC par cet appareil, résultat compris
     * (comme GET /commands/:id) : l'application montre le dernier en LAST RUN.
     *
     * @param {string} deviceId
     * @param {string} agentId
     * @param {string} cmdId
     * @param {number} limit
     */
    lastRuns(deviceId, agentId, cmdId, limit) {
      return table.listByIssuerFor(deviceId, agentId, cmdId, limit).map((command) => this.get(command.request_id, deviceId))
    },
    /** @param {string} agentId */
    activeCount: (agentId) => table.listActiveOf(agentId).length,
    /** Commandes terminées depuis une heure, minute par minute. */
    activity: () => table.activity(Date.now() - HOUR),

    /** Fait échouer les commandes trop longues et oublie les résultats temporaires. */
    sweep() {
      const now = Date.now()
      for (const command of table.listExpired(now)) {
        finish(command, failure('TIMEOUT', 'The agent did not respond in time.'))
      }
      for (const [id, kept] of volatileResults) if (kept.expires_at < now) forget(id)
    },

    /** @param {number} date */
    purge: (date) => table.removeBefore(date),
  }
}

/** @typedef {ReturnType<typeof createCommands>} Commands */

module.exports = { createCommands }
