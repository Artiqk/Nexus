/**
 * Logs en direct, présentés comme un terminal : la ligne la plus récente est en bas, et
 * l'affichage suit. Remonter dans l'historique met le défilement en pause, sans rien perdre.
 *
 * Trois onglets : toutes les commandes, les échecs seuls, et le journal du serveur.
 */
import { h, icon, patch } from '../core/dom.js'
import { duration, now, plural, stamp } from '../core/format.js'
import { state, definitionOf, isActive, nameOf, select } from '../core/state.js'
import { openCommand } from '../components/commands.js'

const root = document.getElementById('terminal')
const calm = matchMedia('(prefers-reduced-motion: reduce)')
const narrow = matchMedia('(max-width: 1099px)')

const SPINNER = '⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏'
const LEVEL = {
  info: { word: 'info', icon: 'info_circled' },
  warning: { word: 'warn', icon: 'warning' },
  error: { word: 'error', icon: 'cross_circled' },
}
const EMPTY = {
  commands: 'No commands yet. Pick an agent on the map, then a command in the panel.',
  failures: 'No failures.',
  journal: 'Nothing to report.',
}

let tab = 'commands'
let expanded = false
/** Identifiants affichés au moment de la pause, ou null quand on suit le direct. */
let paused = null

// --- Contenu ---
const keyOf = (item) => item.request_id ?? `e${item.id}`

/** Les lignes d'un onglet, de la plus ancienne à la plus récente. */
function entries(name) {
  if (name === 'journal') return state.events.toReversed()
  const commands = state.commands.toReversed()
  return name === 'failures' ? commands.filter((item) => item.status === 'failed') : commands
}

function date(at) {
  const [day, time] = stamp(at)
  return h('time', {}, h('span', { class: 'day' }, `${day} `), time)
}

function openLine(command) {
  if (String(window.getSelection())) return // on est en train de copier du texte
  if (state.devices.has(command.agent_id)) select(command.agent_id)
  openCommand(command.request_id)
  if (narrow.matches) document.getElementById('inspector').scrollIntoView({ block: 'end' })
}

function commandLine(command) {
  const { cmd_id: cmdId, parameters, status, error } = command
  const frame = calm.matches ? '…' : SPINNER[Math.floor(now() / 100) % SPINNER.length]
  return h('div', { class: `line ${status}`, 'data-key': keyOf(command), onclick: () => openLine(command) },
    date(command.created_at),
    h('span', { class: 'level' }, isActive(command) ? `${frame} ` : null, h('span', { class: 'word' }, status)),
    icon(definitionOf(cmdId)?.icon ?? 'cmd', 1),
    h('span', { class: 'text' },
      h('button', { title: 'View details' }, cmdId),
      Object.entries(parameters).map(([name, value]) => [' ', h('span', { class: 'parameter' }, `${name}=`), value])),
    h('span', { class: 'path' }, `${nameOf(command.issued_by)} → ${nameOf(command.agent_id)}`),
    h('span', { class: 'took' }, duration((command.finished_at ?? now()) - command.created_at)),
    error ? h('span', { class: 'problem' }, `└─ ${error.code}: ${error.message}`) : null)
}

const eventLine = (event) => h('div', { class: `line event ${event.level}`, 'data-key': keyOf(event) },
  date(event.at),
  h('span', { class: 'level' }, LEVEL[event.level].word),
  icon(LEVEL[event.level].icon, 1),
  h('span', { class: 'text' }, event.message),
  h('span', { class: 'path' }, event.device_id ?? 'server'))

// --- Suivi du direct ---
const follow = () => {
  paused = null
  renderTerminal()
}

function onScroll({ target }) {
  const atBottom = target.scrollHeight - target.scrollTop - target.clientHeight < 12
  if (atBottom && paused) follow()
  else if (!atBottom && !paused) {
    paused = new Set(entries(tab).map(keyOf))
    renderTerminal()
  }
}

function prompt(missed) {
  if (!state.connected) return h('p', { class: 'prompt alert' }, 'stream interrupted, retrying')
  if (!paused) return h('p', { class: 'prompt' }, h('i', { class: 'cursor' }), 'live')
  return h('p', { class: 'prompt' }, h('button', { onclick: follow },
    missed ? `paused, ${plural(missed, 'new line')}. Back to live` : 'paused. Back to live'))
}

/** Copier des logs donne une ligne de texte par ligne affichée, et non une par colonne. */
function onCopy(event) {
  const selection = window.getSelection()
  const lines = [...root.querySelectorAll('.line')].filter((line) => selection.containsNode(line, true))
  if (lines.length < 2) return // une portion de ligne : la copie normale convient
  const text = lines.map((line) => [...line.children].map((cell) => cell.textContent).filter(Boolean).join('  '))
  event.clipboardData.setData('text/plain', text.join('\n'))
  event.preventDefault()
}

// --- Assemblage ---
function tabButton(name, label) {
  const failures = name === 'failures' ? entries('failures').length : 0
  const open = () => {
    tab = name
    follow()
  }
  return h('button', { role: 'tab', 'aria-selected': String(tab === name), onclick: open }, label, failures ? h('b', {}, String(failures)) : null)
}

function toggleSize() {
  expanded = !expanded
  document.body.classList.toggle('logs-expanded', expanded)
  follow()
}

export function renderTerminal() {
  if (!state.ready) return
  const all = entries(tab)
  const shown = paused ? all.filter((item) => paused.has(keyOf(item))) : all
  const draw = tab === 'journal' ? eventLine : commandLine

  patch(root, [
    h('div', { class: 'tabs' },
      h('div', { role: 'tablist', 'aria-label': 'Logs' }, tabButton('commands', 'Commands'), tabButton('failures', 'Failures'), tabButton('journal', 'Events')),
      h('button', { class: 'resize', 'aria-pressed': String(expanded), onclick: toggleSize }, expanded ? 'Collapse' : 'Expand')),
    h('div', { class: 'screen' },
      h('div', { class: 'lines', 'data-key': tab, tabindex: 0, role: 'log', 'aria-live': 'off' },
        shown.length ? shown.map(draw) : h('p', { class: 'empty', 'data-key': 'empty' }, EMPTY[tab])),
      prompt(all.length - shown.length)),
  ])

  const lines = root.querySelector('.lines')
  lines.onscroll = onScroll
  if (!paused) lines.scrollTop = lines.scrollHeight
}

root.addEventListener('copy', onCopy)

// Redimensionner la fenêtre ne doit pas faire perdre la dernière ligne de vue.
new ResizeObserver(() => { if (!paused) renderTerminal() }).observe(root)
