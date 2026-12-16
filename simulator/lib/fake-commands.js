/**
 * Réponses simulées de chaque commande. Rien n'est exécuté sur la machine : « Éteindre »
 * ou « Verrouiller » répondent seulement que c'est fait.
 */
const { fakeScreen } = require('./fake-screen')

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const between = (min, max) => min + Math.random() * (max - min)
const simulated = async () => { await wait(between(80, 400)); return { simulated: true } }

/** Un échec annoncé par l'agent, avec un code lisible par les clients. */
class CommandError extends Error {
  constructor(code, message) { super(message); this.code = code }
}

/**
 * Une fonction par cmd_id. Elle reçoit les paramètres et retourne le résultat.
 * Les commandes absentes d'ici (shell, live_feed) sont celles que cet agent refuse.
 *
 * @param {{ hostname: string, os: string, ip: string }} agent
 */
function createFakeCommands(agent) {
  let volume = 50
  return {
    shutdown: simulated,
    restart: simulated,
    sleep: simulated,
    lock: simulated,
    media_previous: simulated,
    media_play_pause: simulated,
    media_next: simulated,
    mute: async () => ({ ...(await simulated()), muted: true }),
    volume_up: async () => ({ ...(await simulated()), volume: (volume = Math.min(100, volume + 5)) }),
    volume_down: async () => ({ ...(await simulated()), volume: (volume = Math.max(0, volume - 5)) }),
    message_box: async ({ text }) => ({ ...(await simulated()), text }),
    launch_app: async ({ app_id }) => ({ ...(await simulated()), app_id }),

    async ping({ host }) {
      if (!host) return { reply: 'pong' }
      await wait(between(300, 900))
      return { simulated: true, host, sent: 4, received: 4, average_ms: Math.round(between(8, 40)) }
    },
    async traceroute({ host }) {
      if (host.startsWith('10.')) { await wait(between(2000, 4000)); throw new CommandError('HOST_UNREACHABLE', `${host} is not responding.`) }
      const hops = ['192.168.1.1', '10.12.0.1', '193.252.98.14', '81.253.184.82', host]
      await wait(between(1500, 3000))
      return { simulated: true, hops: hops.map((address, i) => ({ hop: i + 1, address, ms: Math.round((i + 1) * between(2, 6)) })) }
    },
    async port_scan() {
      await wait(between(300, 900))
      return {
        simulated: true,
        open: [
          { port: 135, protocol: 'tcp', process: 'svchost.exe' },
          { port: 445, protocol: 'tcp', process: 'System' },
          { port: 5353, protocol: 'udp', process: 'chrome.exe' },
        ],
      }
    },
    async screenshot() {
      await wait(between(400, 900))
      return { simulated: true, mime: 'image/png', data: fakeScreen() }
    },
    async network_info() {
      await wait(between(80, 200))
      return { simulated: true, interface: 'Ethernet', ipv4: agent.ip, gateway: '192.168.1.1', dns: '192.168.1.1' }
    },
    async system_info() {
      await wait(between(80, 250))
      return { simulated: true, hostname: agent.hostname, os: agent.os, cpu: 'Simulated processor, 8 cores', memory_gb: 16, memory_used_percent: Math.round(between(30, 70)) }
    },
    async session_info() {
      await wait(between(80, 200))
      return { simulated: true, user: 'user', locked: false, idle_seconds: Math.round(between(0, 600)) }
    },
  }
}

module.exports = { createFakeCommands }
