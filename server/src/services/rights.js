/**
 * Droits d'un téléphone, PC par PC et commande par commande, réglés dans le tableau de bord.
 * Un PC sans droit n'existe pas pour ce téléphone : même réponse qu'un PC inconnu.
 *
 * Le serveur est seul à les appliquer. Un serveur piraté pourrait donc les lever, mais seulement
 * sur un PC qui a déjà approuvé ce téléphone, et le téléphone signe toujours chaque commande.
 */

/** @import { AgentView, Alert } from '../types' */

const catalogue = require('../catalogue')
const { NexusError } = require('../shared/errors')

/** Ce qui se coche : une commande cachée suit celles de son champ « rights ». */
const GRANTABLE = catalogue.commands.filter((command) => command.rights.includes(command.cmd_id) && !command.planned).map((command) => command.cmd_id)

/**
 * @param {{
 *   table: import('../database').Database['rights'],
 *   devices: import('./devices').Devices,
 *   journal: import('./journal').Journal,
 *   changes: import('./changes').Changes,
 * }} deps
 */
function createRights({ table, devices, journal, changes }) {
  /** @param {string} deviceId @param {string} agentId @returns {string[] | 'all' | null} */
  const grantedTo = (deviceId, agentId) => (table.allPcs(deviceId) ? 'all' : table.find(deviceId, agentId))

  /** @param {string[] | 'all' | null} granted @param {unknown} cmdId */
  function covers(granted, cmdId) {
    if (granted === null || granted === 'all') return granted === 'all'
    const definition = catalogue.get(cmdId)
    // Sans droit propre (trust_phone) : permise dès que le téléphone a un accès à ce PC.
    return definition !== undefined && (definition.rights.length === 0 || definition.rights.some((right) => granted.includes(right)))
  }

  /** @param {unknown} id @param {'agent' | 'application'} type */
  function mustBe(id, type) {
    const device = devices.get(id)
    if (device?.type !== type) throw new NexusError('DEVICE_NOT_FOUND', 'This device does not exist.')
    return device
  }

  /** @param {string} deviceId @param {string} agentId */
  const sees = (deviceId, agentId) => grantedTo(deviceId, agentId) !== null
  /** @param {string} deviceId @param {string} agentId @param {unknown} cmdId */
  const allows = (deviceId, agentId, cmdId) => covers(grantedTo(deviceId, agentId), cmdId)

  /** @param {string} deviceId */
  function publish(deviceId) {
    changes.publish('rights', deviceId)
    changes.publish('device', deviceId)
  }

  return {
    sees,
    allows,

    /** Refuse un PC que ce téléphone ne voit pas, ou une commande qu'il n'a pas. @param {string} deviceId @param {unknown} agentId @param {...unknown} cmdIds */
    check(deviceId, agentId, ...cmdIds) {
      const agent = devices.get(agentId)
      if (agent?.type !== 'agent' || !sees(deviceId, agent.device_id)) throw new NexusError('AGENT_NOT_FOUND', 'This agent does not exist.')
      if (!cmdIds.every((cmdId) => allows(deviceId, agent.device_id, cmdId))) {
        throw new NexusError('COMMAND_NOT_ALLOWED', `This phone has no right to do this on ${agent.name}.`)
      }
    },

    /** Le PC tel que ce téléphone a le droit de le voir. @template {AgentView} V @param {string} deviceId @param {V} view @returns {V} */
    restrict(deviceId, view) {
      const granted = grantedTo(deviceId, view.device_id)
      return {
        ...view,
        commands: view.commands.filter((cmdId) => granted === 'all' || covers(granted, cmdId)),
        apps: covers(granted, 'launch_app') ? view.apps : [],
        update: covers(granted, 'agent_update') ? view.update : null,
      }
    },

    /** Un nouvel appareil ne regarde que les téléphones de « tous les PC ». @param {string} deviceId @param {Alert} alert */
    hears: (deviceId, alert) => (alert.kind === 'paired' ? table.allPcs(deviceId) : sees(deviceId, alert.agent_id)),

    /** Pour le tableau de bord. @param {string} deviceId */
    of: (deviceId) => ({ all_pcs: table.allPcs(deviceId), rights: table.listOf(deviceId) }),

    /** @param {unknown} deviceId @param {unknown} on */
    setAllPcs(deviceId, on) {
      const phone = mustBe(deviceId, 'application')
      if (typeof on !== 'boolean') throw new NexusError('INVALID_PARAMETER', '“on” must be true or false.')
      table.setAllPcs(phone.device_id, on)
      journal.warning(on ? `${phone.name} can now use every PC` : `${phone.name} can now use only chosen PCs`, phone.device_id)
      publish(phone.device_id)
    },

    /** @param {unknown} deviceId @param {unknown} agentId @param {unknown} commands « all », ou la liste des cmd_id accordés ; vide, aucun accès */
    set(deviceId, agentId, commands) {
      const phone = mustBe(deviceId, 'application')
      const agent = mustBe(agentId, 'agent')
      if (commands !== 'all' && !(Array.isArray(commands) && commands.every((id) => GRANTABLE.includes(id)))) {
        throw new NexusError('INVALID_PARAMETER', '“commands” must be "all" or a list of commands.')
      }
      const granted = commands === 'all' ? commands : [...new Set(commands)]
      table.set(phone.device_id, agent.device_id, granted)
      const what = granted === 'all' ? 'every command' : granted.length ? `${granted.length} of ${GRANTABLE.length} commands` : 'nothing'
      journal.info(`${phone.name} can now use ${what} on ${agent.name}`, phone.device_id)
      publish(phone.device_id)
    },
  }
}

/** @typedef {ReturnType<typeof createRights>} Rights */

module.exports = { createRights }
