/** Le serveur : son état et les codes d'appairage en attente. */
import { request } from '../../core/api.js'
import { h } from '../../core/dom.js'
import { now, span } from '../../core/format.js'
import { state, agents, applications } from '../../core/state.js'
import { toast } from '../../components/toast.js'
import { openPairing } from '../pairing.js'
import { fact } from './parts.js'

const cancel = (code) => request('DELETE', `/pairing-codes/${code}`).catch((error) => toast(error.message, true))

const codeRow = ({ code, name, type, expires_at }) => h('li', { 'data-key': code },
  h('strong', {}, code),
  h('span', {}, name, h('small', {}, `${type === 'agent' ? 'Agent' : 'Application'}, expires in ${span(expires_at - now())}`)),
  h('button', { onclick: () => cancel(code) }, 'Cancel'))

export function serverView() {
  const { server } = state
  const online = agents().filter((agent) => agent.status !== 'offline').length
  return [
    h('h1', {}, 'Server'),
    h('p', { class: state.connected ? 'status' : 'status alert' }, state.connected ? `Running for ${span(now() - server.started_at)}` : 'Connection lost'),
    h('dl', { class: 'facts' },
      fact('Agents', `${online} of ${agents().length} online`),
      fact('Applications', String(applications().length)),
      fact('API address', server.public_url),
      fact('Version', `Nexus ${server.version}, Node ${server.node}`)),
    h('h2', {}, 'Pending codes'),
    state.codes.length
      ? h('ul', { class: 'codes' }, state.codes.map(codeRow))
      : h('p', {}, 'None. A code can be used only once and expires after 10 minutes.'),
    h('button', { class: 'primary wide', onclick: openPairing }, 'Add a device'),
    h('a', { class: 'button wide', href: '/api/agent/download', download: 'NexusAgent.exe' }, 'Download the Windows agent'),
  ]
}
