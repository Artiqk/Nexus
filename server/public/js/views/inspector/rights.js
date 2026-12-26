/** Les droits d'un téléphone : les PC qu'il voit, et ce qu'il peut faire sur chacun. */
import { request } from '../../core/api.js'
import { h, icon } from '../../core/dom.js'
import { state, agents, changed, closeSheet, openSheet } from '../../core/state.js'
import { toast } from '../../components/toast.js'

/** Ce qui se coche. Les commandes cachées suivent celle qu'elles servent. */
const grantable = () => state.catalogue.commands.filter((command) => command.rights.includes(command.cmd_id) && !command.planned)
/** « OPEN_URL » → « Open url » : assez court pour trois colonnes. */
const nameOf = ({ tag }) => tag[0] + tag.slice(1).toLowerCase().replaceAll('_', ' ')

let queue = Promise.resolve() // l'un après l'autre : le dernier clic gagne toujours

/** Montre le changement tout de suite, puis l'enregistre. Refusé : l'ancien réglage revient. */
function save(phone, change, route, body) {
  const before = { all_pcs: phone.all_pcs, rights: phone.rights }
  Object.assign(phone, change)
  changed()
  queue = queue.then(() => request('PUT', `/devices/${phone.device_id}${route}`, body)).catch((error) => {
    Object.assign(state.devices.get(phone.device_id) ?? {}, before)
    toast(error.message, true)
    changed()
  })
}

const setAllPcs = (phone, on) => save(phone, { all_pcs: on }, '/all-pcs', { on })
const setRights = (phone, agent, commands) => save(phone, { rights: { ...phone.rights, [agent.device_id]: commands } },
  `/rights/${agent.device_id}`, { commands })

const rail = (label, options) => h('div', { class: 'rail', role: 'group', 'aria-label': label },
  options.map(([text, on, onclick]) => h('button', { 'aria-pressed': String(on), onclick }, text)))

function pcRow(phone, agent) {
  const granted = phone.rights[agent.device_id] ?? []
  const what = granted === 'all' ? 'All commands' : granted.length ? `${granted.length} of ${grantable().length} commands` : 'No access'
  const open = state.sheet?.kind === 'rights' && state.sheet.agent === agent.device_id
  return h('li', { 'data-key': agent.device_id, class: open ? 'open' : null },
    icon(granted.length ? 'computer' : 'computer_off'),
    h('span', {}, agent.name, h('small', {}, what)),
    h('button', {
      'aria-label': `Change rights on ${agent.name}`,
      onclick: () => openSheet({ kind: 'rights', agent: agent.device_id, choosing: granted !== 'all' && granted.length > 0 }),
    }, 'Change'))
}

export function rightsView(phone) {
  const pcs = agents()
  return [
    h('h2', {}, 'Rights'),
    rail('PCs', [
      ['All PCs', phone.all_pcs, () => { closeSheet(); setAllPcs(phone, true) }],
      ['Chosen PCs', !phone.all_pcs, () => setAllPcs(phone, false)],
    ]),
    h('p', { class: 'why' }, phone.all_pcs ? 'Every PC and every command, new PCs included. For your own phones only.'
      : 'This phone does not see the other PCs, not even their names.'),
    phone.all_pcs ? null : pcs.length ? h('ul', { class: 'pcs' }, pcs.map((agent) => pcRow(phone, agent))) : h('p', {}, 'No agents registered.'),
  ]
}

/** Cocher une page prend celle qui la contient ; décocher celle-ci retire ce qu'elle contient. */
function toggle(granted, { cmd_id, inside }) {
  if (!granted.includes(cmd_id)) return [...new Set([...granted, cmd_id, ...(inside ? [inside] : [])])]
  const removed = grantable().filter((other) => other.cmd_id === cmd_id || other.inside === cmd_id).map((other) => other.cmd_id)
  return granted.filter((id) => !removed.includes(id))
}

function category(phone, agent, granted, { id, label }) {
  const list = grantable().filter((command) => command.category === id)
  const ids = list.map((command) => command.cmd_id)
  const full = ids.every((cmdId) => granted.includes(cmdId))
  const flip = () => setRights(phone, agent, list.filter((command) => granted.includes(command.cmd_id) === full).reduce(toggle, granted))
  const known = agent.commands.length > 0 // jamais connecté : on ne sait pas encore ce qu'il accepte
  return h('section', { 'data-key': id, class: 'rights' },
    h('header', {}, h('h4', {}, label), h('button', { 'aria-label': `${full ? 'No' : 'All'} ${label} commands`, onclick: flip }, full ? 'none' : 'all')),
    h('div', {}, list.map((command) => h('button', {
      'data-key': command.cmd_id,
      role: 'checkbox',
      'aria-checked': String(granted.includes(command.cmd_id)),
      class: known && !agent.commands.includes(command.cmd_id) ? 'off' : null,
      title: command.label,
      onclick: () => setRights(phone, agent, toggle(granted, command)),
    }, h('i', {}), nameOf(command), command.sensitive && h('b', {}, '!')))))
}

export function rightsSheet(phone, sheet) {
  const agent = state.devices.get(sheet.agent)
  if (!agent || phone.all_pcs) return null
  const granted = phone.rights[agent.device_id] ?? []
  const all = granted === 'all'
  const choosing = !all && (sheet.choosing || granted.length > 0)
  const mode = (next, commands) => () => {
    sheet.choosing = next
    if (commands) setRights(phone, agent, commands)
    else changed()
  }
  return h('section', { class: 'sheet', 'data-key': `rights-${agent.device_id}` },
    h('header', {}, icon('computer'), h('h3', {}, `${phone.name} on ${agent.name}`),
      h('button', { class: 'close', 'aria-label': 'Close', onclick: closeSheet }, icon('cross_circled'))),
    rail('Rights', [
      ['No access', !all && !choosing, mode(false, [])],
      ['Chosen', choosing, mode(true, all ? grantable().map((command) => command.cmd_id) : null)],
      ['All', all, mode(false, 'all')],
    ]),
    choosing ? [
      state.catalogue.categories.map((item) => category(phone, agent, granted, item)),
      granted.length ? null : h('p', {}, 'Tick a command to let this phone see the PC.'),
      h('p', { class: 'note' }, h('b', {}, '!'), ' reads private things or runs programs. Struck out: this PC does not accept it.'),
    ] : h('p', {}, all ? 'Every command this PC accepts, including future ones.' : 'This phone does not see this PC.'))
}
