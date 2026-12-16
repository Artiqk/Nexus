/** Panneau de droite : l'élément choisi sur la carte, et le volet de la commande en cours. */
import { h, patch } from '../../core/dom.js'
import { state } from '../../core/state.js'
import { agentView } from './agent.js'
import { applicationView } from './application.js'
import { serverView } from './server.js'
import { sheetView } from './sheet.js'

const root = document.getElementById('inspector')
let lastSheet = null

export function renderInspector() {
  if (!state.ready) return
  const device = state.devices.get(state.selected)
  const content = !device ? serverView() : device.type === 'agent' ? agentView(device) : applicationView(device)
  patch(root, [h('div', { class: 'content', 'data-key': state.selected }, content), sheetView(device)])

  // Place le curseur dans un formulaire à son ouverture, et seulement à ce moment-là.
  if (state.sheet !== lastSheet) {
    lastSheet = state.sheet
    root.querySelector('.sheet [data-focus]')?.focus()
  }
}
