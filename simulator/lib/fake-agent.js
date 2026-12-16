/**
 * Faux agent Windows. Il parle le vrai protocole (docs/PROTOCOLE.md), mais ne touche
 * jamais à la machine. Il sert aussi de modèle pour écrire l'agent C#.
 */
const { WebSocket } = require('ws')
const { createFakeCommands } = require('./fake-commands')

/**
 * Démarre l'agent et le garde connecté.
 *
 * @param {{ url: string, token: string, hostname?: string, os?: string, ip?: string, onLog?: (line: string) => void }} options
 * @returns {{ stop: () => void, drop: (outage?: number) => void, session: (event: string, user?: string) => void }}
 *   drop simule une coupure réseau, session un événement de session Windows
 */
function startFakeAgent({ url, token, hostname = 'PC-SIMULE', os = 'Windows 11 (simulated)', ip = '192.168.1.24', onLog = () => {} }) {
  const commands = createFakeCommands({ hostname, os, ip })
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
        type: 'hello', protocol_version: 1, agent_version: 'simulateur 0.1', hostname, os,
        commands: Object.keys(commands),
        apps: [{ id: 'firefox', name: 'Firefox' }, { id: 'vscode', name: 'VS Code' }, { id: 'spotify', name: 'Spotify' }],
      })
      onLog('Connected to the server')
    })

    socket.on('message', async (data) => {
      const message = JSON.parse(data)
      if (message.type !== 'command') return
      const { request_id, cmd_id, parameters } = message
      onLog(`Received  ${cmd_id} ${Object.keys(parameters).length ? JSON.stringify(parameters) : ''}`)

      // L'agent garde sa propre liste : même un serveur compromis ne peut pas la contourner.
      const run = Object.hasOwn(commands, cmd_id) ? commands[cmd_id] : null
      if (!run) return send({ type: 'result', request_id, status: 'failed', error: { code: 'NOT_ALLOWED', message: 'Command refused by the agent.' } })

      send({ type: 'running', request_id })
      try {
        send({ type: 'result', request_id, status: 'done', result: await run(parameters) })
        onLog(`Fini  ${cmd_id}`)
      } catch (error) {
        send({ type: 'result', request_id, status: 'failed', error: { code: error.code ?? 'AGENT_ERROR', message: error.message } })
        onLog(`Failed ${cmd_id}: ${error.message}`)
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
