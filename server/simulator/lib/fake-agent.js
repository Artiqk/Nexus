/**
 * Faux agent Windows. Il parle le vrai protocole (docs/PROTOCOLE.md), mais ne touche
 * jamais à la machine. Il sert aussi de modèle pour écrire l'agent C#.
 */
const http = require('node:http')
const https = require('node:https')
const { pipeline, Readable } = require('node:stream')
const { WebSocket } = require('ws')
const { createFakeCommands } = require('./fake-commands')
const { createFakeCipher } = require('./fake-cipher')
const { contentOf } = require('./fake-files')
const { isSigned } = require('./phone-key')

/** Une commande signée il y a plus longtemps est refusée, comme par le vrai agent. */
const SIGNED_FOR_MS = 5 * 60_000

/**
 * Démarre l'agent et le garde connecté.
 *
 * @param {{ url: string, token: string, hostname?: string, os?: string, ip?: string, version?: string, onLog?: (line: string) => void }} options
 * @returns {{ stop: () => void, drop: (outage?: number) => void, session: (event: string, user?: string) => void }}
 *   avec une version « x.y.z », l'agent sait se mettre à jour ;
 *   drop simule une coupure réseau, session un événement de session Windows
 */
function startFakeAgent({ url, token, hostname = 'PC-SIMULE', os = 'Windows 11 (simulated)', ip = '192.168.1.24', version = 'simulateur 0.1', onLog = () => {} }) {
  const commands = createFakeCommands({ hostname, os, ip })
  if (version !== 'simulateur 0.1') {
    commands.agent_update = async (parameters) => {
      await new Promise((resolve) => setTimeout(resolve, 3000))
      // Répond d'abord, puis revient avec la nouvelle version, comme le vrai agent (Updater.cs).
      setTimeout(() => { version = parameters.version; retry = 3000; socket.terminate() }, 500)
      return { simulated: true, version: parameters.version }
    }
  }
  const cipher = createFakeCipher()
  /** Les clés des téléphones approuvés, et les signatures déjà vues. */
  const phones = new Set()
  const seen = new Set()

  /** La commande signée, ou l'erreur à répondre. L'agent C# (SignedCommands.cs) fait de même. */
  function open({ payload, signature, key, sender }) {
    const refuse = (code, message) => { throw Object.assign(new Error(message), { code }) }
    if (!isSigned({ payload, signature, key })) refuse('BAD_SIGNATURE', 'This command is not signed by a phone.')
    const { cmd_id, parameters, at, nonce } = JSON.parse(payload)
    if (Math.abs(Date.now() - at) > SIGNED_FOR_MS) refuse('EXPIRED', 'This command was signed too long ago.')
    if (seen.has(nonce)) refuse('REPLAYED', 'This command was already received.')
    seen.add(nonce)
    if (cmd_id === 'trust_phone') {
      if (parameters.name) phones.add(key) // le vrai agent demande sur le PC
      return { cmd_id, run: () => ({ approved: phones.has(key) }), parameters }
    }
    if (!phones.has(key)) refuse('PHONE_NOT_APPROVED', 'This phone is not approved on this PC.')
    // L'agent garde sa propre liste : même un serveur compromis ne peut pas la contourner.
    if (!Object.hasOwn(commands, cmd_id) && !Object.hasOwn(cipher, cmd_id)) refuse('NOT_ALLOWED', 'Command refused by the agent.')
    if (Object.hasOwn(cipher, cmd_id)) return { cmd_id, run: (values) => cipher[cmd_id](values, key, JSON.parse(payload).agent_id), parameters }
    if (cmd_id === 'traceroute' && !parameters.host) parameters.host = sender
    return { cmd_id, run: commands[cmd_id], parameters }
  }
  /** Les fichiers décrits par file_get, que le serveur peut venir chercher. */
  const offers = new Map()
  /** Les commandes en cours : request_id → de quoi les arrêter. */
  const running = new Map()
  /** Envoie un fichier depuis offset, sur une connexion à part (FileUploads.cs). */
  function upload({ request_id, transfer_id, offset }) {
    const file = offers.get(request_id)
    if (!file) return
    const target = new URL(`/api/v1/uploads/${transfer_id}`, url)
    const request = (target.protocol === 'https:' ? https : http).request(target, {
      method: 'PUT', headers: { authorization: `Bearer ${token}`, 'content-type': 'application/octet-stream', 'content-length': file.size - offset },
    }, (response) => response.resume())
    pipeline(Readable.from(contentOf(file, offset)), request, (error) => onLog(error ? `Stopped sending ${file.name}` : `Sent ${file.name}`))
  }
  let socket
  let stopped = false
  let retry = 1000
  let timer

  function connect() {
    // Le jeton voyage dans l'en-tête, jamais dans l'URL : les URL finissent dans les logs.
    socket = new WebSocket(`${url.replace(/^http/, 'ws')}/ws/agent`, { headers: { authorization: `Bearer ${token}` } })
    const send = (message) => { if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify(message)) }

    socket.on('open', () => {
      retry = 1000
      send({
        type: 'hello', protocol_version: 1, agent_version: version, hostname, os, can_abort: true,
        commands: ['trust_phone', ...Object.keys(commands), ...Object.keys(cipher)],
        apps: [{ id: 'firefox', name: 'Firefox' }, { id: 'vscode', name: 'VS Code' }, { id: 'spotify', name: 'Spotify' }],
      })
      onLog('Connected to the server')
    })

    socket.on('message', async (data) => {
      const message = JSON.parse(data)
      if (message.type === 'upload') return upload(message)
      if (message.type === 'abort') return running.get(message.request_id)?.()
      if (message.type !== 'command') return
      const { request_id } = message
      let cmd_id = 'command'
      try {
        const command = open(message)
        const { run, parameters } = command
        cmd_id = command.cmd_id
        onLog(`Received  ${cmd_id} ${Object.keys(parameters).length ? JSON.stringify(parameters) : ''}`)
        send({ type: 'running', request_id })
        const aborted = new Promise((_, reject) => {
          running.set(request_id, () => reject(Object.assign(new Error('Stopped from the phone.'), { code: 'ABORTED' })))
        })
        const result = await Promise.race([run(parameters), aborted])
        if (result?.stream) offers.set(request_id, result)
        send({ type: 'result', request_id, status: 'done', result })
        onLog(`Fini  ${cmd_id}`)
      } catch (error) {
        send({ type: 'result', request_id, status: 'failed', error: { code: error.code ?? 'AGENT_ERROR', message: error.message } })
        onLog(`Failed ${cmd_id}: ${error.message}`)
      } finally {
        running.delete(request_id)
      }
    })

    socket.on('unexpected-response', (req, res) => {
      if (res.statusCode === 401) {
        stopped = true
        onLog('Token rejected: this device was revoked or no longer exists in the database.')
      }
      req.destroy()
      if (!stopped) schedule()
    })
    socket.on('error', () => {}) // « close » suit
    socket.on('close', (code) => {
      if (code === 4001) { stopped = true; onLog('Device revoked, stopping.') }
      if (code === 4000) { stopped = true; onLog('Replaced by another connection from the same agent, stopping.') }
      if (!stopped) schedule()
    })
  }

  // Attente doublée à chaque échec, jusqu'à 30 s, pour ne pas harceler un serveur en panne.
  function schedule() {
    clearTimeout(timer)
    onLog(`Disconnected, retrying in ${retry / 1000} s`)
    timer = setTimeout(connect, retry)
    retry = Math.min(retry * 2, 30_000)
  }

  connect()
  return {
    stop() { stopped = true; clearTimeout(timer); socket.close() },
    drop(outage = 12_000) { retry = outage; socket.terminate() },
    session(event, user = 'user') {
      if (socket.readyState === WebSocket.OPEN) socket.send(JSON.stringify({ type: 'session_event', event, user, session_id: 1 }))
    },
  }
}

module.exports = { startFakeAgent }
