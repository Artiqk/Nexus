/** Bandeau du haut : état général et ajout d'un appareil. */
import { h, icon, patch } from '../core/dom.js'
import { plural } from '../core/format.js'
import { state, agents } from '../core/state.js'
import { openPairing } from './pairing.js'

const root = document.getElementById('top')

function headline() {
  if (!state.ready) return 'Connecting to the server…'
  if (!state.connected) return 'Connection to the server lost, retrying…'
  const all = agents()
  if (!all.length) return 'No agents registered'
  const offline = all.filter((agent) => agent.status === 'offline').length
  return `${plural(all.length - offline, 'agent')} online${offline ? `, ${offline} offline` : ''}`
}

export function renderHeader() {
  const lost = state.ready && !state.connected
  patch(root, [
    h('p', { class: 'brand' }, '\\\\NEXUS'),
    h('p', { class: lost ? 'summary alert' : 'summary' }, headline()),
    h('button', { class: 'add', onclick: openPairing, disabled: !state.connected }, icon('plus_circled'), 'Add a device'),
  ])
  document.body.classList.toggle('lost', lost)
}
