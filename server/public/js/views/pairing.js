/** Ajout d'un appareil : un formulaire, puis le code à recopier, puis la confirmation. */
import { request } from '../core/api.js'
import { h, icon, patch } from '../core/dom.js'
import { now } from '../core/format.js'
import { state, select, changed } from '../core/state.js'
import { toast } from '../components/toast.js'

const dialog = document.getElementById('pairing')
let pending = null // code affiché, ou null tant que le formulaire est à l'écran
let known = new Set() // appareils présents avant la création du code
let type = 'agent'

export function openPairing() {
  pending = null
  type = 'agent'
  patch(dialog, [])
  renderPairing(true)
  dialog.showModal()
}

const choice = (value, iconName, title, text) => h('label', { class: 'choice' },
  h('input', { type: 'radio', name: 'type', value, checked: type === value, onchange: () => { type = value } }),
  icon(iconName, 3), h('span', {}, h('strong', {}, title), text))

async function create(event) {
  event.preventDefault()
  const form = new FormData(event.target)
  try {
    known = new Set(state.devices.keys())
    pending = await request('POST', '/pairing-codes', { type: form.get('type'), name: form.get('name') })
    changed()
  } catch (error) { toast(error.message, true) }
}

export function renderPairing(force = false) {
  if (!dialog.open && !force) return
  const close = h('button', { class: 'close', type: 'button', 'aria-label': 'Close', onclick: () => dialog.close() }, icon('cross_circled'))

  if (!pending) {
    return patch(dialog, [h('form', { 'data-key': 'form', onsubmit: create },
      h('header', {}, h('h2', { id: 'pairing-title' }, 'Add a device'), close),
      h('div', { class: 'choices' },
        choice('agent', 'computer', 'Agent', 'A PC to control'),
        choice('application', 'phone', 'Application', 'A phone that sends commands')),
      h('div', { class: 'field' }, h('label', { for: 'device-name' }, 'Name'),
        h('input', { id: 'device-name', name: 'name', required: true, maxlength: 40, placeholder: 'Desktop PC', autocomplete: 'off', autofocus: true })),
      h('button', { class: 'primary wide', type: 'submit' }, 'Create code'))])
  }

  const joined = [...state.devices.values()].find((device) => !known.has(device.device_id) && device.name === pending.name)
  const waiting = state.codes.some((item) => item.code === pending.code)
  const left = Math.max(0, Math.ceil((pending.expires_at - now()) / 1000))
  const script = pending.type === 'agent' ? 'agent' : 'app'

  patch(dialog, [h('div', { 'data-key': 'code' },
    h('header', {}, h('h2', { id: 'pairing-title' }, joined ? `${joined.name} joined Nexus` : `Code for ${pending.name}`), close),
    joined ? [
      h('p', { class: 'joined' }, icon('check_circled', 3), 'The code was exchanged for a token. The device will now connect on its own.'),
      joined.type === 'application' && !joined.all_pcs && h('p', {}, 'This phone sees no PC yet. Choose its rights on its page.'),
      h('button', { class: 'primary wide', onclick: () => { dialog.close(); select(joined.device_id) } }, joined.type === 'application' ? 'Choose its rights' : 'View device'),
    ] : waiting ? [
      h('p', { class: 'code' }, pending.code),
      h('p', {}, `Enter this code on the device. It expires in ${Math.floor(left / 60)} min ${String(left % 60).padStart(2, '0')} s.`),
      // L'agent téléchargé d'ici connaît déjà le serveur et ce code : un double-clic l'installe.
      pending.type === 'agent' && h('a', { class: 'button wide', href: `/api/agent/download?code=${pending.code}`, download: 'NexusAgent.exe' }, 'Download the agent with this code'),
      // Un faux serveur sur le Wi-Fi pourrait répondre à la détection et voler le code.
      pending.type === 'application' && h('p', {}, 'The phone must show this server address: ', h('strong', {}, state.server.addresses.join(' or ')), '. If it shows another one, do not pair.'),
      h('p', { class: 'hint' }, 'To try it with the simulator, in another terminal:', h('code', {}, `npm run ${script} ${pending.code}`)),
    ] : [
      h('p', {}, 'This code is no longer valid.'),
      h('button', { class: 'primary wide', onclick: () => { pending = null; changed() } }, 'Create another code'),
    ])])
}
