/**
 * Carte du réseau : les applications à gauche, le serveur au centre, les agents à droite.
 *
 * Les appareils sont de vrais boutons. Les liens et les paquets sont dessinés sur un canvas
 * de basse définition, agrandi ensuite, pour partager la grille de pixels des icônes.
 * Chaque paquet correspond à une vraie commande, dans le sens réel de son trajet.
 */
import { h, icon, patch } from '../core/dom.js'
import { now, latencyText } from '../core/format.js'
import { state, select, agents, applications, changed, on } from '../core/state.js'

const PX = 3          // un « pixel » de la carte = 3 pixels écran, comme les icônes ×3
const ROW = 116 // hauteur d'un appareil, en pixels écran
const SPEED = 0.24    // cases parcourues par milliseconde
const TAIL = 14

const root = document.getElementById('map')
const canvas = root.querySelector('canvas')
const layer = root.querySelector('.nodes')
const ctx = canvas.getContext('2d')
const calm = matchMedia('(prefers-reduced-motion: reduce)')

let points = new Map()  // id → { x, y } en cases
let routes = new Map()  // id d'appareil → liste de cases, de l'appareil vers le serveur
let packets = []        // { route, reverse, start, red, target }
let pulses = []         // { x, y, start, red }
const arrivals = new Map() // request_id → heure d'arrivée du trajet aller
let frame = null

// Trajet en angles à 45°, case par case, comme le tracé de l'icône « traceroute ».
function trace(from, to) {
  const cells = []
  const sx = Math.sign(to.x - from.x)
  const sy = Math.sign(to.y - from.y)
  const dy = Math.abs(to.y - from.y)
  const dx = Math.abs(to.x - from.x)
  const lead = Math.max(0, Math.round((dx - dy) * 0.45))
  let { x, y } = from
  for (let i = 0; i < lead; i++) cells.push([x += sx, y])
  while (y !== to.y) {
    if (x !== to.x) x += sx
    cells.push([x, y += sy])
  }
  while (x !== to.x) cells.push([x += sx, y])
  return cells
}

/** Place chaque appareil et recalcule les trajets. */
function layout() {
  const width = root.clientWidth
  const left = applications()
  const right = agents()
  const rows = Math.max(left.length, right.length, 3)
  const height = rows * ROW + 36
  root.style.height = `${height}px`

  const columns = Math.ceil(width / PX)
  const lines = Math.ceil(height / PX)
  if (canvas.width !== columns || canvas.height !== lines) {
    canvas.width = columns
    canvas.height = lines
    canvas.style.width = `${columns * PX}px`
    canvas.style.height = `${lines * PX}px`
  }

  const margin = Math.round(Math.max(62, Math.min(width * 0.16, 190)) / PX)
  const middle = { x: Math.round(columns / 2), y: Math.round(lines / 2) - 6 }
  points = new Map([['SERVER', middle]])
  routes = new Map()
  const place = (list, x, side) => list.forEach((device, i) => {
    const y = Math.round(middle.y + (i - (list.length - 1) / 2) * (ROW / PX))
    points.set(device.device_id, { x, y })
    routes.set(device.device_id, trace({ x: x + side * 12, y }, { x: middle.x - side * 13, y: middle.y }))
  })
  place(left, margin, 1)
  place(right, columns - margin, -1)
}

function node(id, iconName, title, detail, alert) {
  const { x, y } = points.get(id)
  return h('button', {
    class: `node${state.selected === id ? ' selected' : ''}${alert ? ' alert' : ''}`,
    'data-key': id,
    'aria-pressed': String(state.selected === id),
    style: { left: `${x * PX}px`, top: `${y * PX - 32}px` },
    onclick: () => select(id),
  }, icon(iconName, 3), h('strong', {}, title), h('span', {}, detail))
}

function agentDetail(agent) {
  if (agent.status === 'offline') return 'Offline'
  if (agent.active_commands) return `${agent.active_commands} running`
  return agent.latency_ms === null ? 'Online' : `${latencyText(agent.latency_ms)} ms`
}

export function renderMap() {
  if (!state.ready) return
  layout()
  patch(layer, [
    node('SERVER', 'provisoires/server', 'Server', state.connected ? 'Running' : 'Unreachable', !state.connected),
    ...applications().map((app) => node(app.device_id, 'provisoires/phone', app.name, now() - app.last_seen < 60_000 ? 'Active' : 'Idle')),
    ...agents().map((agent) => node(agent.device_id, agent.status === 'offline' ? 'computer_red' : 'computer', agent.name, agentDetail(agent), agent.status === 'offline')),
    state.devices.size ? null : h('p', { class: 'map-empty', 'data-key': 'empty' },
      'No devices yet. Add your first agent: it will show up here as soon as it connects.'),
  ])
  schedule()
}

function drawRoutes() {
  for (const [id, cells] of routes) {
    const device = state.devices.get(id)
    const offline = !state.connected || device?.status === 'offline'
    ctx.fillStyle = device?.active_commands ? '#8d979e' : '#3c4349'
    cells.forEach(([x, y], i) => { if (!offline || i % 5 === 0) ctx.fillRect(x, y, 1, 1) })
  }
}

/** Dessine un paquet et sa traînée. Retourne false une fois le trajet terminé. */
function drawPacket(packet, time) {
  const cells = routes.get(packet.route)
  if (!cells) return false
  const head = (time - packet.start) * SPEED
  if (head < 0) return true
  if (head - TAIL > cells.length) return false

  if (head >= cells.length && !packet.arrived) {
    packet.arrived = true
    const at = points.get(packet.target)
    if (at) pulses.push({ ...at, start: time, red: packet.red })
  }
  ctx.fillStyle = packet.red ? '#ff0000' : '#ffffff'
  for (let i = 0; i < TAIL; i++) {
    const index = Math.floor(head) - i
    if (index < 0 || index >= cells.length) continue
    const [x, y] = cells[packet.reverse ? cells.length - 1 - index : index]
    ctx.globalAlpha = 1 - i / TAIL
    if (i < 3) ctx.fillRect(x - 1, y - 1, 3, 3)
    else ctx.fillRect(x, y, 1, 1)
  }
  return true
}

/** Dessine l'onde d'arrivée d'un paquet. Retourne false quand elle s'est éteinte. */
function drawPulse(pulse, time) {
  const age = (time - pulse.start) / 420
  if (age > 1) return false
  const size = 11 + Math.floor(age * 6)
  ctx.globalAlpha = 1 - age
  ctx.strokeStyle = pulse.red ? '#ff0000' : '#ffffff'
  ctx.strokeRect(pulse.x - size + 0.5, pulse.y - size + 0.5, size * 2 - 1, size * 2 - 1)
  return true
}

function draw(time) {
  frame = null
  ctx.globalAlpha = 1
  ctx.clearRect(0, 0, canvas.width, canvas.height)
  drawRoutes()
  packets = packets.filter((packet) => drawPacket(packet, time))
  pulses = pulses.filter((pulse) => drawPulse(pulse, time))
  // La boucle s'arrête d'elle-même quand plus rien ne bouge.
  if (packets.length || pulses.length) schedule()
}

const schedule = () => { frame ??= requestAnimationFrame(draw) }
const travel = (id) => (routes.get(id)?.length ?? 0) / SPEED

function fly(route, reverse, start, red, target) {
  packets.push({ route, reverse, start, red, target, arrived: false })
  schedule()
}

on('command', (command, previous) => {
  if (calm.matches || document.hidden) return
  const { request_id: id, issued_by: from, agent_id: agent } = command
  const viaApp = routes.has(from)
  const time = performance.now()

  if (!previous) {
    if (viaApp) fly(from, false, time, false, 'SERVER')
    const relay = time + (viaApp ? travel(from) : 0)
    fly(agent, true, relay, false, agent)
    arrivals.set(id, relay + travel(agent))
  }
  if (command.finished_at && !previous?.finished_at) {
    // Une réponse très rapide attend que l'aller soit visible à l'écran.
    const start = Math.max(time, arrivals.get(id) ?? 0)
    arrivals.delete(id)
    const red = command.status === 'failed'
    // Délai dépassé ou agent parti : rien n'est revenu de l'agent, c'est le serveur qui conclut.
    const silent = ['TIMEOUT', 'AGENT_DISCONNECTED', 'SEND_FAILED'].includes(command.error?.code)
    if (!silent) fly(agent, false, start, red, 'SERVER')
    if (viaApp) fly(from, true, start + (silent ? 0 : travel(agent)), red, from)
  }
})

new ResizeObserver(changed).observe(root)
