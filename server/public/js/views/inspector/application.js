/** Une application : sa dernière activité, ses droits et les commandes qu'elle a envoyées. */
import { h, icon } from '../../core/dom.js'
import { ago, clock } from '../../core/format.js'
import { state, definitionOf, nameOf } from '../../core/state.js'
import { openCommand, statusOf } from '../../components/commands.js'
import { fact, manage } from './parts.js'
import { rightsView } from './rights.js'

const SHOWN = 8

function row(command) {
  const definition = definitionOf(command.cmd_id)
  return h('li', { 'data-key': command.request_id },
    h('button', { onclick: () => openCommand(command.request_id) },
      icon(definition?.icon ?? 'cmd'),
      h('span', {}, definition?.label ?? command.cmd_id, h('small', {}, nameOf(command.agent_id))),
      icon(statusOf(command).icon, 1)))
}

export function applicationView(app) {
  const sent = state.commands.filter((command) => command.issued_by === app.device_id)
  return [
    h('h1', {}, app.name),
    h('p', { class: 'status' }, app.last_seen ? `Last request ${ago(app.last_seen)}` : 'No requests yet'),
    h('dl', { class: 'facts' }, fact('ID', app.device_id), fact('Added', clock(app.created_at))),
    rightsView(app),
    h('h2', {}, 'Recent commands'),
    sent.length ? h('ul', { class: 'recent' }, sent.slice(0, SHOWN).map(row)) : h('p', {}, 'It hasn’t sent anything yet.'),
    manage(),
  ]
}
