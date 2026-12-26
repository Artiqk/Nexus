/** Vérification des paramètres d'une commande, avant tout envoi à un agent. */

/** @import { AgentInfo, CommandDefinition, ParameterDefinition } from '../types' */

const { NexusError } = require('../shared/errors')
const { FILE_BYTES_MAX, KB, MB } = require('../shared/limits')

// Pas de tiret en tête : « -n » serait lu comme une option par ping ou tracert sur le PC.
const HOST_PATTERN = /^[A-Za-z0-9:][A-Za-z0-9.:-]*$/
const BASE64_PATTERN = /^[A-Za-z0-9+/]*={0,2}$/
// Un chemin relatif : des noms séparés par « / » ou « \ », sans lecteur, sans « . » ni « .. »,
// sans les caractères que Windows refuse dans un nom.
const PATH_FORBIDDEN = /(^|[\\/])\.\.?($|[\\/])|^[\\/]|[:<>"|?*]/
// Une application du menu Démarrer (app_list), ou un programme par son seul nom : ni dossier, ni option.
const APP_PATTERN = /^(start:[0-9a-f]{16}|run:[A-Za-z0-9][A-Za-z0-9._+-]{0,58}\.exe)$/i
/** Les caractères de contrôle (retour à la ligne, nul…) sont sous l'espace. */
const FIRST_PRINTABLE = 0x20
/** @param {string} value */
const hasControl = (value) => [...value].some((char) => char.charCodeAt(0) < FIRST_PRINTABLE)

/** @param {string} message */
const invalid = (message) => new NexusError('INVALID_PARAMETER', message)

/** @param {string} type @param {string} label @param {number} max */
const tooLong = (type, label, max) => invalid(type === 'file' ? `“${label}” is larger than ${FILE_BYTES_MAX / MB} MB.` : `“${label}” exceeds ${max} characters.`)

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
  // Minuterie d'alimentation : de 5 à 180 minutes, par pas de 5 (le curseur de l'application)
  minutes(value, label) {
    if (!/^\d{1,3}$/.test(value) || Number(value) < 5 || Number(value) > 180 || Number(value) % 5 !== 0) {
      throw invalid(`“${label}” must be 5 to 180 minutes, in steps of 5.`)
    }
  },
  screens(value, label) {
    const numbers = value.split(',')
    if (!/^[1-9](,[1-9])*$/.test(value) || new Set(numbers).size !== numbers.length) {
      throw invalid(`“${label}” must list screen numbers, like 1,2.`)
    }
  },
  path(value, label) {
    if (PATH_FORBIDDEN.test(value) || hasControl(value)) throw invalid(`“${label}” must be a folder or file inside your user folder.`)
  },
  file(value, label) {
    if (!BASE64_PATTERN.test(value) || value.length % 4 !== 0) throw invalid(`“${label}” is not valid base64.`)
  },
  // Identifiant d'une sortie audio de Windows : {0.0.0.00000000}.{guid}
  audio_device(value, label) {
    if (!/^\{[0-9.]+\}\.\{[0-9a-fA-F-]{36}\}$/.test(value)) throw invalid(`“${label}” is not an audio output.`)
  },
  face(value, label) {
    if (value !== 'howler' && value !== 'smiler') throw invalid(`“${label}” must be howler or smiler.`)
  },
  jam(value, label) {
    if (!['blackout', 'bsod', 'update', 'off'].includes(value)) throw invalid(`“${label}” must be blackout, bsod, update or off.`)
  },
  shell(value, label) {
    if (value !== 'cmd' && value !== 'powershell') throw invalid(`“${label}” must be cmd or powershell.`)
  },
  url(value, label) {
    let parsed
    try {
      parsed = new URL(value)
    } catch {
      throw invalid(`“${label}” is not a valid link.`)
    }
    // Seulement des pages web : pas de file:, javascript:, ms-settings: ni d'autre programme lancé par un lien
    if ((parsed.protocol !== 'http:' && parsed.protocol !== 'https:') || hasControl(value) || /\s/.test(value)) {
      throw invalid(`“${label}” must be an http or https link.`)
    }
  },
  app(value, label, agent) {
    if (!APP_PATTERN.test(value) && !agent.apps.some((app) => app.id === value)) {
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
 * fichier y est remplacé par sa taille, et un texte privé (presse-papiers) par sa longueur.
 * Ils ne font que passer vers l'agent.
 *
 * @param {CommandDefinition} definition
 * @param {Record<string, string>} checked
 * @returns {Record<string, string>}
 */
function storedParameters(definition, checked) {
  const stored = { ...checked }
  for (const { name, type, private: secret } of definition.parameters) {
    if (!(name in stored)) continue
    if (type === 'file') stored[name] = describeSize(Math.floor(stored[name].length / 4) * 3 - (stored[name].match(/=*$/)?.[0].length ?? 0))
    else if (secret) stored[name] = `${stored[name].length} characters`
  }
  return stored
}

/** @param {number} bytes */
function describeSize(bytes) {
  if (bytes >= MB) return `${(bytes / MB).toFixed(1)} MB`
  if (bytes >= KB) return `${Math.round(bytes / KB)} KB`
  return `${bytes} B`
}

module.exports = { checkParameters, storedParameters }
