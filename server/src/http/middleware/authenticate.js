/** Contrôle d'accès de l'API publique. */

/** @import { Device } from '../../types' */

const { clientAddress } = require('../../shared/address')
const { NexusError } = require('../../shared/errors')

/**
 * Authentification : qui es-tu ? Place l'appareil dans res.locals.device.
 * @param {import('../../services/devices').Devices} devices
 * @returns {import('express').RequestHandler}
 */
function authenticate(devices) {
  return (req, res, next) => {
    const device = devices.authenticate(req.headers.authorization, clientAddress(req.ip) ?? 'unknown')
    if (!device) throw new NexusError('UNAUTHORIZED', 'Token missing, invalid or revoked.')
    devices.touch(device.device_id)
    res.locals.device = device
    next()
  }
}

/**
 * Autorisation : en as-tu le droit ? Refuse les agents sur les routes des applications.
 * @type {import('express').RequestHandler}
 */
const requireApplication = (req, res, next) => {
  if (currentDevice(res).type !== 'application') {
    throw new NexusError('FORBIDDEN', 'This route is for applications only.')
  }
  next()
}

/** L'appareil authentifié. @param {import('express').Response} res @returns {Device} */
const currentDevice = (res) => res.locals.device

module.exports = { authenticate, requireApplication, currentDevice }
