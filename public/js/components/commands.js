/** Envoi et suivi d'une commande, partagés entre le panneau et les logs. */
import { request } from '../core/api.js'
import { state, on, openSheet, changed } from '../core/state.js'
import { toast } from './toast.js'

const STATUS = {
  waiting: { label: 'Waiting', icon: 'timer' },
  running: { label: 'Running', icon: 'process' },
  done: { label: 'Succeeded', icon: 'check_circled' },
  failed: { label: 'Failed', icon: 'cross_circled' },
}
export const statusOf = (command) => STATUS[command.status]

const isShown = (id) => state.sheet?.kind === 'command' && state.sheet.id === id

/** Le flux ne contient pas les résultats, parfois lourds : on les demande pour la commande affichée. */
async function loadDetail(id) {
  try {
    const detail = await request('GET', `/commands/${id}`)
    if (isShown(id)) state.sheet.detail = detail
  } catch (error) {
    toast(error.message, true)
  }
  changed()
}

/** Affiche une commande dans le volet du panneau. */
export function openCommand(id) {
  openSheet({ kind: 'command', id, detail: null })
  return loadDetail(id)
}

export async function sendCommand(agentId, cmdId, parameters) {
  try {
    const created = await request('POST', '/commands', { agent_id: agentId, cmd_id: cmdId, parameters })
    await openCommand(created.request_id)
  } catch (error) {
    toast(error.message, true)
  }
}

on('command', (command) => { if (isShown(command.request_id)) loadDetail(command.request_id) })
