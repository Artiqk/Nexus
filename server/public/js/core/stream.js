/** Flux temps réel du serveur : remplit l'état, puis le tient à jour. */
import { syncClock } from './format.js'
import { state, agents, changed, emitCommand, select } from './state.js'

const HISTORY = 200 // lignes gardées en mémoire, comme côté serveur

function replaceAll(full) {
  syncClock(full.server.now)
  state.server = full.server
  state.catalogue = full.catalogue
  state.devices = new Map(full.devices.map((device) => [device.device_id, device]))
  state.codes = full.codes
  state.commands = full.commands
  state.events = full.events
  state.activity = new Map(full.activity.map(({ minute, done, failed }) => [Math.floor(minute), { done, failed }]))
  state.ready = state.connected = true

  if (state.selected !== 'SERVER' && !state.devices.has(state.selected)) {
    const first = agents().find((agent) => agent.status !== 'offline') ?? agents()[0]
    select(first?.device_id ?? 'SERVER')
  }
}

function updateCommand(next) {
  const index = state.commands.findIndex((item) => item.request_id === next.request_id)
  const previous = state.commands[index]
  if (previous) state.commands[index] = next
  else state.commands = [next, ...state.commands].slice(0, HISTORY)

  if (next.finished_at && !previous?.finished_at) {
    const minute = Math.floor(next.finished_at / 60_000)
    const bucket = state.activity.get(minute) ?? { done: 0, failed: 0 }
    bucket[next.status]++
    state.activity.set(minute, bucket)
  }
  emitCommand(next, previous)
}

export function connect() {
  const source = new EventSource('/api/stream')
  const listen = (type, handler) => source.addEventListener(type, (event) => {
    handler(JSON.parse(event.data))
    changed()
  })

  listen('state', replaceAll)
  listen('command', updateCommand)
  listen('device', (device) => state.devices.set(device.device_id, device))
  listen('revoked', (id) => {
    state.devices.delete(id)
    if (state.selected === id) select('SERVER')
  })
  listen('codes', (codes) => { state.codes = codes })
  listen('event', (event) => { state.events = [event, ...state.events].slice(0, HISTORY) })

  // Le navigateur se reconnecte seul et reçoit alors un état complet.
  source.onerror = () => {
    state.connected = false
    changed()
  }
}
