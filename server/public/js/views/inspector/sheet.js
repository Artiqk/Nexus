/** Volet en bas du panneau : formulaire d'une commande, suivi, renommage ou révocation. */
import { request } from '../../core/api.js'
import { h, icon } from '../../core/dom.js'
import { clock, duration, now } from '../../core/format.js'
import { state, closeSheet, definitionOf, isActive, nameOf } from '../../core/state.js'
import { sendCommand, statusOf } from '../../components/commands.js'
import { toast } from '../../components/toast.js'
import { resultView } from './result.js'

const head = (iconName, title) => h('header', {}, icon(iconName), h('h3', {}, title),
  h('button', { class: 'close', 'aria-label': 'Close', onclick: closeSheet }, icon('cross_circled')))

const cancel = () => h('button', { type: 'button', onclick: closeSheet }, 'Cancel')

// --- Suivi d'une commande ---
function outcome(command, detail) {
  if (command.status === 'failed') return h('p', { class: 'problem' }, command.error.message)
  if (command.status !== 'done' || !detail) return null
  if (detail.result_expired) return h('p', {}, 'The screenshot is no longer available: it is deleted after 5 minutes and never saved.')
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

// --- Paramètres ou confirmation ---
function field(agent, parameter) {
  const id = `p-${parameter.name}`
  const common = { id, name: parameter.name, required: parameter.required, autocomplete: 'off', 'data-focus': true }
  const input = parameter.type === 'app'
    ? h('select', common, agent.apps.map((app) => h('option', { value: app.id }, app.name)))
    : parameter.type === 'face'
      ? h('select', common, ['howler', 'smiler'].map((face) => h('option', { value: face }, face)))
    : parameter.type === 'percent'
      ? h('input', { ...common, type: 'number', min: 0, max: 100, step: 5, value: 50 })
      : h('input', { ...common, maxlength: parameter.max, placeholder: parameter.placeholder, spellcheck: 'false', ...(parameter.type === 'screens' ? { pattern: '[1-9](,[1-9])*' } : {}) })
  return h('div', { class: 'field' }, h('label', { for: id }, parameter.label), input, parameter.hint ? h('small', {}, parameter.hint) : null)
}

function formSheet(agent, { cmdId }) {
  const { icon: iconName, label, parameters } = definitionOf(cmdId)
  const submit = (event) => {
    event.preventDefault()
    sendCommand(agent.device_id, cmdId, Object.fromEntries(new FormData(event.target)))
  }
  return h('section', { class: 'sheet', 'data-key': `form-${agent.device_id}-${cmdId}` },
    head(iconName, label),
    parameters.length ? null : h('p', {}, `Confirm to send this command to ${agent.name}.`),
    h('form', { onsubmit: submit },
      parameters.map((parameter) => field(agent, parameter)),
      h('div', { class: 'actions' }, h('button', { class: 'primary', type: 'submit' }, parameters.length ? 'Send' : label), cancel())))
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
  return { form: formSheet, rename: renameSheet, revoke: revokeSheet }[sheet.kind](device, sheet)
}
