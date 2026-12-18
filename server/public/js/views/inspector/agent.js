/** Un agent : son état, sa latence, et les commandes qu'on peut lui envoyer. */
import { h, icon } from '../../core/dom.js'
import { ago, latencyText, now, span } from '../../core/format.js'
import { state, openSheet } from '../../core/state.js'
import { sendCommand } from '../../components/commands.js'
import { fact, manage } from './parts.js'

function latency(agent) {
  const samples = agent.latency_history
  const top = Math.max(20, ...samples) // sous 20 ms, l'échelle ne grossit pas des écarts sans importance
  return h('div', { class: 'latency' },
    h('div', { class: 'reading' }, h('strong', {}, agent.latency_ms === null ? '…' : latencyText(agent.latency_ms)), ' ms latency'),
    h('div', { class: 'spark', role: 'img', 'aria-label': `Recent latency, maximum ${Math.max(0, ...samples)} milliseconds` },
      samples.map((value) => h('i', { title: `${value} ms`, style: { height: `${Math.max(6, (value / top) * 100)}%` } }))))
}

/** Pourquoi une commande est grisée, ou null si elle est utilisable. */
function unavailable(agent, definition) {
  if (definition.planned) return 'Not available yet'
  if (definition.parameters.some((parameter) => parameter.type === 'file')) return 'Only from the phone'
  if (!state.connected) return 'The server is unreachable'
  if (agent.status === 'offline') return 'The agent is offline'
  if (!agent.commands.includes(definition.cmd_id)) return 'Not allowed by this agent'
  return null
}

function tile(agent, definition) {
  const reason = unavailable(agent, definition)
  const { cmd_id: cmdId } = definition
  const open = state.sheet?.kind === 'form' && state.sheet.cmdId === cmdId
  const needsForm = definition.confirm || definition.parameters.length > 0
  return h('button', {
    class: `tile${open ? ' on' : ''}`,
    'data-key': cmdId,
    disabled: Boolean(reason),
    title: reason,
    onclick: () => (needsForm ? openSheet({ kind: 'form', cmdId }) : sendCommand(agent.device_id, cmdId)),
  }, icon(definition.icon), h('span', {}, definition.label))
}

function group(agent, category) {
  const items = state.catalogue.commands.filter((item) => item.category === category.id && !item.hidden)
  if (items.length === 0) return null
  const columns = Math.min(items.length, 4) // au-delà de 4, les tuiles passent à la ligne
  return h('section', { class: `group w${columns}` },
    h('h2', {}, category.label),
    h('div', { style: { '--columns': String(columns) } }, items.map((item) => tile(agent, item))))
}

function status(agent) {
  if (agent.status !== 'offline') return `Online for ${span(now() - agent.connected_since)}`
  return agent.last_seen ? `Offline, last seen ${ago(agent.last_seen)}` : 'Never connected'
}

export function agentView(agent) {
  const online = agent.status !== 'offline'
  return [
    h('h1', {}, agent.name),
    h('p', { class: online || !agent.last_seen ? 'status' : 'status alert' }, status(agent)),
    online ? latency(agent) : null,
    h('dl', { class: 'facts' },
      fact('ID', agent.device_id), fact('Hostname', agent.hostname), fact('System', agent.os), fact('Agent', agent.agent_version)),
    h('div', { class: 'commands' }, state.catalogue.categories.map((category) => group(agent, category))),
    manage(),
  ]
}
