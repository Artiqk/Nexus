/**
 * Connexions WebSocket des agents. Ce module gère le transport : qui est connecté,
 * est-il vivant, envoyer, recevoir. Il ignore le sens des commandes.
 *
 * Événements émis :
 *   'online'  (deviceId)            l'agent s'est présenté
 *   'offline' (deviceId)            sa connexion est perdue
 *   'latency' (deviceId)            nouvelle mesure
 *   'message' (deviceId, message)   tout ce que l'agent envoie après son « hello »
 */

/** @import { AgentMessage, Connection, Device, LinkStatus } from '../types' */

const { EventEmitter } = require('node:events')
const { WebSocketServer, WebSocket } = require('ws')
const { upgradeAddress } = require('../shared/address')
const { PROTOCOL_VERSION } = require('../shared/constants')
const { readHello } = require('./hello')
const { AGENT_MESSAGE_BYTES_MAX } = require('../shared/limits')

const PATH = '/ws/agent'
const LATENCY_SAMPLES = 40

/** Codes de fermeture. La plage 4000-4999 est réservée aux applications. */
const CLOSE = { SHUTDOWN: 1001, REPLACED: 4000, REVOKED: 4001, NO_HELLO: 4002, BAD_VERSION: 4003 }

/**
 * @param {import('ws').RawData} data
 * @param {boolean} isBinary
 * @returns {AgentMessage | null}
 */
function parse(data, isBinary) {
  if (isBinary) return null
  try {
    const message = JSON.parse(data.toString())
    return typeof message?.type === 'string' ? message : null
  } catch {
    return null
  }
}

/**
 * @param {{
 *   devices: import('../services/devices').Devices,
 *   journal: import('../services/journal').Journal,
 *   heartbeatInterval: number,
 *   helloTimeout: number,
 * }} deps
 */
function createHub({ devices, journal, heartbeatInterval, helloTimeout }) {
  const hub = new EventEmitter()
  const wss = new WebSocketServer({ noServer: true, maxPayload: AGENT_MESSAGE_BYTES_MAX })
  /** @type {Map<string, Connection>} */
  const connections = new Map()

  /**
   * Le serveur HTTP reçoit d'abord une requête « Upgrade ». C'est le bon moment pour
   * refuser : après, le WebSocket est déjà ouvert.
   * @param {import('node:http').Server} server
   */
  function attach(server) {
    server.on('upgrade', (req, socket, head) => {
      socket.on('error', () => {})
      /** @param {string} status */
      const refuse = (status) => socket.end(`HTTP/1.1 ${status}\r\nConnection: close\r\nContent-Length: 0\r\n\r\n`)

      if (req.url?.split('?')[0] !== PATH) return refuse('404 Not Found')
      let device
      try {
        device = devices.authenticate(req.headers.authorization, upgradeAddress(req))
      } catch {
        return refuse('429 Too Many Requests') // trop de jetons refusés depuis cette adresse
      }
      if (!device) return refuse('401 Unauthorized')
      if (device.type !== 'agent') return refuse('403 Forbidden')
      wss.handleUpgrade(req, socket, head, (ws) => accept(device, ws))
    })
  }

  /** @param {Device} device @param {WebSocket} ws */
  function accept({ device_id: id, name }, ws) {
    const previous = connections.get(id)
    if (previous) {
      drop(id)
      previous.ws.close(CLOSE.REPLACED, 'replaced')
    }

    /** @type {Connection} */
    const connection = { ws, name, ready: false, since: Date.now(), alive: true, latency: null, history: [] }
    connections.set(id, connection)
    const helloTimer = setTimeout(() => ws.close(CLOSE.NO_HELLO, 'hello expected'), helloTimeout)

    // Une connexion remplacée reçoit encore ses événements. On les ignore en vérifiant
    // qu'elle est toujours la connexion courante : sinon son « close » déconnecterait
    // la nouvelle.
    const isCurrent = () => connections.get(id) === connection

    ws.on('message', (data, isBinary) => {
      if (!isCurrent()) return
      const message = parse(data, isBinary)
      if (!message) return journal.warning(`${name} sent an unreadable message`, id)

      if (message.type === 'hello') {
        if (message.protocol_version !== PROTOCOL_VERSION) return ws.close(CLOSE.BAD_VERSION, 'unsupported protocol_version')
        clearTimeout(helloTimer)
        greet(id, connection, message)
      } else if (connection.ready) {
        hub.emit('message', id, message)
      }
    })

    ws.on('pong', (data) => { if (isCurrent()) measure(id, connection, Number(data.toString())) })
    ws.on('error', () => {}) // toujours suivi de « close »
    ws.on('close', () => {
      clearTimeout(helloTimer)
      if (isCurrent()) drop(id)
    })
  }

  /** @param {string} id @param {Connection} connection @param {AgentMessage} message */
  function greet(id, connection, message) {
    const first = !connection.ready
    connection.ready = true
    devices.setInfo(id, readHello(message))
    devices.touch(id)
    if (!first) return
    journal.info(`${connection.name} is online`, id)
    hub.emit('online', id)
    ping(connection)
  }

  /** Le ping contient son heure d'envoi, et le pong la renvoie telle quelle. @param {Connection} connection */
  function ping(connection) {
    if (connection.ws.readyState === WebSocket.OPEN) connection.ws.ping(String(performance.now()))
  }

  /** @param {string} id @param {Connection} connection @param {number} sentAt */
  function measure(id, connection, sentAt) {
    connection.alive = true
    if (!Number.isFinite(sentAt)) return
    connection.latency = Math.max(0, Math.round(performance.now() - sentAt))
    connection.history.push(connection.latency)
    if (connection.history.length > LATENCY_SAMPLES) connection.history.shift()
    hub.emit('latency', id)
  }

  /** Oublie la connexion et prévient le reste du serveur, une seule fois. @param {string} id */
  function drop(id) {
    const connection = connections.get(id)
    if (!connection) return
    connections.delete(id)
    if (!connection.ready) return
    devices.touch(id)
    journal.warning(`${devices.get(id)?.name ?? connection.name} is offline`, id)
    hub.emit('offline', id)
  }

  // Un câble débranché ne ferme pas le WebSocket : sans ce battement de cœur, l'agent
  // resterait « en ligne » pendant de longues minutes.
  const heartbeat = setInterval(() => {
    for (const connection of connections.values()) {
      if (!connection.alive) {
        connection.ws.terminate()
        continue
      }
      connection.alive = false
      ping(connection)
    }
  }, heartbeatInterval)

  return {
    attach,

    /**
     * @template {'online' | 'offline' | 'latency' | 'message'} E
     * @param {E} event
     * @param {E extends 'message' ? (deviceId: string, message: AgentMessage) => void : (deviceId: string) => void} listener
     */
    on: (event, listener) => { hub.on(event, listener) },

    /** Retourne false si l'agent n'est pas joignable. @param {string} id @param {object} message */
    send(id, message) {
      const connection = connections.get(id)
      if (!connection?.ready || connection.ws.readyState !== WebSocket.OPEN) return false
      connection.ws.send(JSON.stringify({ protocol_version: PROTOCOL_VERSION, ...message }))
      return true
    },

    /** Coupe un agent révoqué. @param {string} id */
    disconnect(id) {
      const ws = connections.get(id)?.ws
      drop(id)
      ws?.close(CLOSE.REVOKED, 'revoked')
    },

    /** @param {string} id @returns {LinkStatus} */
    status(id) {
      const connection = connections.get(id)
      if (!connection?.ready) return { online: false, latency_ms: null, latency_history: [], connected_since: null }
      return {
        online: true,
        latency_ms: connection.latency,
        latency_history: connection.history,
        connected_since: connection.since,
      }
    },

    close() {
      clearInterval(heartbeat)
      for (const { ws } of connections.values()) ws.close(CLOSE.SHUTDOWN, 'server shutdown')
      connections.clear()
      wss.close()
    },
  }
}

/** @typedef {ReturnType<typeof createHub>} Hub */

module.exports = { createHub }
