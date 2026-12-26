/** Volet en bas du panneau : suivi d'une commande, droits, renommage ou révocation. */
import { request } from '../../core/api.js'
import { h, icon } from '../../core/dom.js'
import { clock, duration, now } from '../../core/format.js'
import { state, closeSheet, definitionOf, isActive, nameOf } from '../../core/state.js'
import { statusOf } from '../../components/commands.js'
import { toast } from '../../components/toast.js'
import { resultView } from './result.js'
import { rightsSheet } from './rights.js'

const head = (iconName, title) => h('header', {}, icon(iconName), h('h3', {}, title),
  h('button', { class: 'close', 'aria-label': 'Close', onclick: closeSheet }, icon('cross_circled')))

const cancel = () => h('button', { type: 'button', onclick: closeSheet }, 'Cancel')

// --- Suivi d'une commande ---
function outcome(command, detail) {
  if (command.status === 'failed') return h('p', { class: 'problem' }, command.error.message)
  if (command.status !== 'done' || !detail) return null
  if (detail.result_expired) return h('p', {}, 'The result is no longer available: it is deleted after 5 minutes and never saved.')
  return resultView(detail.result)
}

function commandSheet({ id, detail }) {
  const command = detail ?? state.commands.find((item) => item.request_id === id)
  if (!command) return null
  const definition = definitionOf(command.cmd_id)
  const status = statusOf(command)
  const elapsed = duration((command.finished_at ?? now()) - command.created_at)
  return h('section', { class: `sheet ${command.status}`, 'data-key': id },
    head(definition?.icon ?? 'cmd', definition?.label ?? command.cmd_id),
    h('p', { class: 'outcome' }, icon(status.icon, 1), `${status.label}${isActive(command) ? ' for' : ' in'} ${elapsed}`),
    outcome(command, detail),
    h('p', { class: 'meta' },
      `${nameOf(command.agent_id)}, requested by ${nameOf(command.issued_by)} at ${clock(command.created_at)}`,
      h('code', {}, command.request_id)))
}

// --- Gestion de l'appareil ---
async function act(action, confirmation) {
  try {
    await action()
    closeSheet()
    toast(confirmation)
  } catch (error) {
    toast(error.message, true)
  }
}

function renameSheet(device) {
  const submit = (event) => {
    event.preventDefault()
    const name = event.target.elements.name.value
    act(() => request('PATCH', `/devices/${device.device_id}`, { name }), 'Name changed')
  }
  return h('section', { class: 'sheet', 'data-key': `rename-${device.device_id}` },
    head('clipboard', 'Rename'),
    h('form', { onsubmit: submit },
      h('div', { class: 'field' }, h('label', { for: 'rename' }, 'New name'),
        h('input', { id: 'rename', name: 'name', value: device.name, maxlength: 40, required: true, autocomplete: 'off', 'data-focus': true })),
      h('div', { class: 'actions' }, h('button', { class: 'primary', type: 'submit' }, 'Rename'), cancel())))
}

function revokeSheet(device) {
  const revoke = () => act(() => request('POST', `/devices/${device.device_id}/revoke`), `${device.name} has been revoked`)
  return h('section', { class: 'sheet', 'data-key': `revoke-${device.device_id}` },
    head('warning', `Revoke ${device.name}`),
    h('p', {}, 'Its token will stop working right away. Reconnecting it will need a new code.'),
    h('div', { class: 'actions' }, h('button', { class: 'danger', onclick: revoke }, 'Revoke'), cancel()))
}

export function sheetView(device) {
  const { sheet } = state
  if (!sheet) return null
  if (sheet.kind === 'command') return commandSheet(sheet)
  if (!device) return null
  if (sheet.kind === 'rights') return rightsSheet(device, sheet)
  return { rename: renameSheet, revoke: revokeSheet }[sheet.kind](device)
}
