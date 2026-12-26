/** Point d'accès au catalogue des commandes. */

/** @import { CommandDefinition } from '../types' */

const definitions = require('./definitions')
const { checkParameters, storedParameters } = require('./parameters')

const { SECOND } = require('../shared/limits')

const DEFAULTS = { timeout: 10 * SECOND, parameters: [], confirm: false, volatile: false, planned: false, hidden: false, download: false, routine: false, sensitive: false }

/**
 * L'étiquette courte affichée par l'application (« \\DISCOVER ») : le libellé en
 * majuscules, espaces remplacées par « _ », sauf si la définition en donne une.
 * @param {string} label
 */
const tagOf = (label) => label.toUpperCase().replace(/ /g, '_')

/** @type {CommandDefinition[]} */
const commands = definitions.commands.map((command) => ({ ...DEFAULTS, tag: tagOf(command.label), rights: [command.cmd_id], ...command }))
const byId = new Map(commands.map((command) => [command.cmd_id, command]))

/**
 * @param {unknown} cmdId
 * @returns {CommandDefinition | undefined}
 */
const get = (cmdId) => byId.get(/** @type {string} */ (cmdId))

module.exports = { categories: definitions.categories, commands, get, checkParameters, storedParameters }
