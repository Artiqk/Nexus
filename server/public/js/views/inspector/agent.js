/** Un agent : son état et sa latence. Seul un téléphone approuvé sur le PC lui envoie des commandes. */
import { h } from '../../core/dom.js'
import { ago, latencyText, now, span } from '../../core/format.js'
import { fact, manage } from './parts.js'

function latency(agent) {
  const samples = agent.latency_history
  const top = Math.max(20, ...samples) // sous 20 ms, l'échelle ne grossit pas des écarts sans importance
  return h('div', { class: 'latency' },
    h('div', { class: 'reading' }, h('strong', {}, agent.latency_ms === null ? '…' : latencyText(agent.latency_ms)), ' ms latency'),
    h('div', { class: 'spark', role: 'img', 'aria-label': `Recent latency, maximum ${Math.max(0, ...samples)} milliseconds` },
      samples.map((value) => h('i', { title: `${value} ms`, style: { height: `${Math.max(6, (value / top) * 100)}%` } }))))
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
    h('p', { class: 'source' }, 'Commands come only from a phone approved on this PC.'),
    manage(),
  ]
}
