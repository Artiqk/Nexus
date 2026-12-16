/** Vérification des paramètres d'une commande, avant tout envoi à un agent. */

/** @import { AgentInfo, CommandDefinition, ParameterDefinition } from '../types' */

const { NexusError } = require('../shared/errors')

// Pas de tiret en tête : « -n » serait lu comme une option par ping ou tracert sur le PC.
const HOST_PATTERN = /^[A-Za-z0-9:][A-Za-z0-9.:-]*$/
const BASE64_PATTERN = /^[A-Za-z0-9+/]*={0,2}$/

/** @param {string} message */
const invalid = (message) => new NexusError('INVALID_PARAMETER', message)

/** @param {string} type @param {string} label @param {number} max */
const tooLong = (type, label, max) => invalid(type === 'file' ? `“${label}” is larger than 25 MB.` : `“${label}” exceeds ${max} characters.`)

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
  percent(value, label) {
    if (!/^\d{1,3}$/.test(value) || Number(value) > 100) throw invalid(`“${label}” must be a whole number from 0 to 100.`)
  },
  screens(value, label) {
    const numbers = value.split(',')
    if (!/^[1-9](,[1-9])*$/.test(value) || new Set(numbers).size !== numbers.length) {
      throw invalid(`“${label}” must list screen numbers, like 1,2.`)
    }
  },
  file(value, label) {
    if (!BASE64_PATTERN.test(value) || value.length % 4 !== 0) throw invalid(`“${label}” is not valid base64.`)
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
    if (max && value.length > max) throw tooLong(type, label, max)
    RULES[type](value, label, agent)
    checked[name] = value
  }
  return checked
}

/**
 * Les paramètres tels qu'ils sont gardés (base, historique, logs) : le contenu d'un
 * fichier y est remplacé par sa taille, il ne fait que passer vers l'agent.
 *
 * @param {CommandDefinition} definition
 * @param {Record<string, string>} checked
 * @returns {Record<string, string>}
 */
function storedParameters(definition, checked) {
  const stored = { ...checked }
  for (const { name, type } of definition.parameters) {
    if (type === 'file' && name in stored) stored[name] = describeSize(Math.floor(stored[name].length / 4) * 3 - (stored[name].match(/=*$/)?.[0].length ?? 0))
  }
  return stored
}

/** @param {number} bytes */
function describeSize(bytes) {
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
  if (bytes >= 1024) return `${Math.round(bytes / 1024)} KB`
  return `${bytes} B`
}

module.exports = { checkParameters, storedParameters }
