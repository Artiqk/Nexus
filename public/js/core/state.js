/**
 * État du tableau de bord. Les vues le lisent ; stream.js et les actions de l'utilisateur
 * le modifient, puis appellent changed() pour redessiner.
 */

export const state = {
  ready: false, // vrai dès le premier état reçu
  connected: false,
  server: null,
  catalogue: { categories: [], commands: [] },
  devices: new Map(), // device_id → appareil
  codes: [], // codes d'appairage en attente
  commands: [], // de la plus récente à la plus ancienne
  events: [], // journal, du plus récent au plus ancien
  activity: new Map(), // minute → { done, failed }

  selected: null, // device_id, ou 'SERVER'
  /**
   * Volet en bas du panneau, ou null s'il est fermé :
   *   { kind: 'form', cmdId }            paramètres ou confirmation d'une commande
   *   { kind: 'command', id, detail }    suivi d'une commande envoyée
   *   { kind: 'rename' } | { kind: 'revoke' }
   */
  sheet: null,
}

const listeners = { change: new Set(), command: new Set() }

/**
 * 'change' : quelque chose a changé, il faut redessiner.
 * 'command' (commande, version précédente) : une commande vient d'avancer.
 */
export const on = (event, listener) => listeners[event].add(listener)

export const emitCommand = (command, previous) => {
  for (const listener of listeners.command) listener(command, previous)
}

let queued = false
/** Demande un nouveau dessin. Plusieurs appels rapprochés n'en font qu'un. */
export function changed() {
  if (queued) return
  queued = true
  requestAnimationFrame(() => {
    queued = false
    for (const listener of listeners.change) listener()
  })
}

// --- Lecture ---
export const definitionOf = (cmdId) => state.catalogue.commands.find((item) => item.cmd_id === cmdId)
export const agents = () => [...state.devices.values()].filter((device) => device.type === 'agent')
export const applications = () => [...state.devices.values()].filter((device) => device.type === 'application')
export const isActive = (command) => command.status === 'waiting' || command.status === 'running'
export const nameOf = (id) => (id === 'ADMIN' ? 'Dashboard' : state.devices.get(id)?.name ?? id)

// --- Sélection ---
export function select(id) {
  state.selected = id
  state.sheet = null
  changed()
}

export function openSheet(sheet) {
  state.sheet = sheet
  changed()
}

export const closeSheet = () => openSheet(null)
