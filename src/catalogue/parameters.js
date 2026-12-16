/** Vérification des paramètres d'une commande, avant tout envoi à un agent. */

/** @import { AgentInfo, CommandDefinition, ParameterDefinition } from '../types' */

const { NexusError } = require('../shared/errors')

// Pas de tiret en tête : « -n » serait lu comme une option par ping ou tracert sur le PC.
const HOST_PATTERN = /^[A-Za-z0-9:][A-Za-z0-9.:-]*$/

/** @param {string} message */
const invalid = (message) => new NexusError('INVALID_PARAMETER', message)

/**
 * Règles propres à chaque type de paramètre. Pour créer un type : une entrée ici,
 * et son nom dans ParameterDefinition (types.d.ts).
 *
 * @type {Record<ParameterDefinition['type'], (value: string, label: string, agent: AgentInfo) => void>}
 */
const RULES = {
  string() {},
  host(value, label) {
    if (!HOST_PATTERN.test(value)) throw invalid(`“${label}” is not a valid address.`)
  },
  app(value, label, agent) {
    if (!agent.apps.some((app) => app.id === value)) {
      throw invalid('This app is not configured on this agent.')
    }
  },
}

/**
 * Retourne les paramètres nettoyés. Tout paramètre absent de la définition est refusé.
 *
 * @param {CommandDefinition} definition
 * @param {unknown} input ce que le client a envoyé
 * @param {AgentInfo} agent
 * @param {string} [sender] adresse IP de l'appareil qui envoie la commande
 * @returns {Record<string, string>}
 */
function checkParameters(definition, input, agent, sender) {
  if (input === null || typeof input !== 'object' || Array.isArray(input)) {
    throw invalid('“parameters” must be an object.')
  }
  const values = /** @type {Record<string, unknown>} */ (input)

  const known = new Set(definition.parameters.map((parameter) => parameter.name))
  for (const name of Object.keys(values)) {
    if (!known.has(name)) throw invalid(`Unknown parameter: “${name}”.`)
  }

  /** @type {Record<string, string>} */
  const checked = {}
  for (const { name, type, label, required, max, fallback } of definition.parameters) {
    const raw = values[name] ?? ''
    if (typeof raw !== 'string') throw invalid(`“${label}” must be text.`)
    let value = raw.trim()
    if (!value && fallback === 'sender') {
      if (!sender) throw invalid(`“${label}” is required.`)
      value = sender
    }
    if (!value) {
      if (required) throw invalid(`“${label}” is required.`)
      continue
    }
    if (max && value.length > max) throw invalid(`“${label}” exceeds ${max} characters.`)
    RULES[type](value, label, agent)
    checked[name] = value
  }
  return checked
}

module.exports = { checkParameters }
