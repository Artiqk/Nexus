/** Point d'accès au catalogue des commandes. */

/** @import { CommandDefinition } from '../types' */

const definitions = require('./definitions')
const { checkParameters, storedParameters } = require('./parameters')

const { SECOND } = require('../shared/limits')

const DEFAULTS = { timeout: 10 * SECOND, parameters: [], confirm: false, volatile: false, planned: false, hidden: false, download: false }

/** @type {CommandDefinition[]} */
const commands = definitions.commands.map((command) => ({ ...DEFAULTS, ...command }))
const byId = new Map(commands.map((command) => [command.cmd_id, command]))

/**
 * @param {unknown} cmdId
 * @returns {CommandDefinition | undefined}
 */
const get = (cmdId) => byId.get(/** @type {string} */ (cmdId))

module.exports = { categories: definitions.categories, commands, get, checkParameters, storedParameters }
