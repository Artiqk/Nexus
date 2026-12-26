/**
 * Routines : une suite de commandes d'un PC, enregistrée ici et jouée par le téléphone,
 * étape par étape, avec l'API des commandes. Le serveur ne lance rien lui-même.
 *
 * Seules les commandes marquées « routine » dans le catalogue peuvent servir d'étape :
 * celles qui n'ont rien à montrer au retour (pas de scan, de fichiers, de processus…).
 * Leurs paramètres sont vérifiés dès l'enregistrement, comme pour un envoi.
 */

/** @import { AgentInfo, Device, Routine, RoutineStep, RoutineView } from '../types' */

const catalogue = require('../catalogue')
const { NexusError } = require('../shared/errors')

const NAME_MAX = 24
const STEPS_MAX = 12
const ROUTINES_PER_AGENT = 30
/** Le texte montré à côté d'une étape (« Speakers », « 30 % »), choisi par le téléphone. */
const NOTE_MAX = 40

/** @type {AgentInfo} */
const NO_INFO = { hostname: null, os: null, agent_version: null, commands: [], apps: [], can_abort: false, can_powershell: false }

/** @param {string} message */
const invalid = (message) => new NexusError('INVALID_PARAMETER', message)

/**
 * @param {{
 *   table: import('../database').Database['routines'],
 *   devices: import('./devices').Devices,
 *   journal: import('./journal').Journal,
 * }} deps
 */
function createRoutines({ table, devices, journal }) {
  /** @param {unknown} id @returns {Device} */
  function agentOf(id) {
    const agent = typeof id === 'string' ? devices.get(id) : null
    if (agent?.type !== 'agent') throw new NexusError('AGENT_NOT_FOUND', 'This agent does not exist.')
    return agent
  }

  /** @param {unknown} id @returns {Routine} */
  function mustFind(id) {
    const routine = Number.isSafeInteger(Number(id)) ? table.find(Number(id)) : null
    if (!routine) throw new NexusError('ROUTINE_NOT_FOUND', 'This routine does not exist.')
    return routine
  }

  /**
   * Ce que le téléphone envoie, nettoyé. Rien n'y est sûr : on vérifie tout.
   * @param {any} input
   * @param {Device} agent
   */
  function check(input, agent) {
    const body = input && typeof input === 'object' ? input : {}
    const name = typeof body.name === 'string' ? body.name.trim() : ''
    if (name.length < 1 || name.length > NAME_MAX) {
      throw new NexusError('INVALID_NAME', `The name must be between 1 and ${NAME_MAX} characters.`)
    }
    if (!Array.isArray(body.steps) || body.steps.length < 1 || body.steps.length > STEPS_MAX) {
      throw invalid(`A routine has 1 to ${STEPS_MAX} steps.`)
    }
    const info = agent.info ?? NO_INFO
    /** @type {RoutineStep[]} */
    const steps = body.steps.map((/** @type {any} */ step, /** @type {number} */ index) => {
      const definition = catalogue.get(step?.cmd_id)
      if (!definition || definition.planned) throw new NexusError('UNKNOWN_COMMAND', `Step ${index + 1}: this command does not exist.`)
      if (!definition.routine) throw invalid(`Step ${index + 1}: ${definition.label} cannot be part of a routine.`)
      // Un agent jamais connecté n'a pas encore dit ce qu'il accepte : on vérifiera à l'envoi.
      if (agent.info && !agent.info.commands.includes(definition.cmd_id)) {
        throw new NexusError('COMMAND_NOT_ALLOWED', `Step ${index + 1}: ${agent.name} does not accept ${definition.label}.`)
      }
      const parameters = catalogue.checkParameters(definition, step.parameters ?? {}, info)
      const note = typeof step.note === 'string' ? [...step.note].map((char) => (char < ' ' ? ' ' : char)).join('').trim().slice(0, NOTE_MAX) : ''
      return note ? { cmd_id: definition.cmd_id, parameters, note } : { cmd_id: definition.cmd_id, parameters }
    })
    for (const option of ['stop_on_failure', 'wait_between']) {
      if (body[option] !== undefined && typeof body[option] !== 'boolean') throw invalid(`“${option}” must be true or false.`)
    }
    return { name, steps, stop_on_failure: body.stop_on_failure ?? true, wait_between: body.wait_between ?? false }
  }

  /** @param {Routine} routine @returns {RoutineView} */
  const view = (routine) => ({ ...routine, held: routine.steps.some((step) => catalogue.get(step.cmd_id)?.confirm === true) })

  return {
    /** @param {unknown} agentId @returns {RoutineView[]} */
    listOf: (agentId) => table.listOf(agentOf(agentId).device_id).map(view),

    /** @param {unknown} id */
    get: (id) => view(mustFind(id)),

    /** @param {unknown} agentId @param {unknown} input @returns {RoutineView} */
    create(agentId, input) {
      const agent = agentOf(agentId)
      const routine = check(input, agent)
      if (table.countOf(agent.device_id) >= ROUTINES_PER_AGENT) {
        throw new NexusError('TOO_MANY_ROUTINES', `${agent.name} already has ${ROUTINES_PER_AGENT} routines.`)
      }
      const id = table.insert({ agent_id: agent.device_id, ...routine }, Date.now())
      journal.info(`Routine “${routine.name}” created for ${agent.name}`, agent.device_id)
      return view(mustFind(id))
    },

    /** @param {unknown} id @param {unknown} input @returns {RoutineView} */
    update(id, input) {
      const current = mustFind(id)
      const routine = check(input, agentOf(current.agent_id))
      table.update(current.id, routine, Date.now())
      return view(mustFind(current.id))
    },

    /** @param {unknown} id */
    remove(id) {
      const routine = mustFind(id)
      table.remove(routine.id)
      journal.info(`Routine “${routine.name}” deleted`, routine.agent_id)
    },
  }
}

/** @typedef {ReturnType<typeof createRoutines>} Routines */

module.exports = { createRoutines, NAME_MAX, STEPS_MAX, ROUTINES_PER_AGENT }
