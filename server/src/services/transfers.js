/**
 * Les gros fichiers, du PC vers le téléphone (file_get). Rien n'est gardé ici : quand le
 * téléphone demande les octets, le serveur demande à l'agent de les envoyer, et relie les
 * deux bouts. Si le téléphone ralentit, le PC ralentit aussi : la mémoire utilisée ne dépend
 * pas de la taille du fichier.
 *
 *   téléphone ──GET /commands/:id/file──► deliver() ──« upload » (WebSocket)──► agent
 *   téléphone ◄──────────────── pipeline ◄── feed() ◄──PUT /uploads/:id──────── agent
 */

/** @import { Readable, Writable } from 'node:stream' */

const crypto = require('node:crypto')
const { Transform } = require('node:stream')
const { finished, pipeline } = require('node:stream/promises')
const { NexusError } = require('../shared/errors')

/** @typedef {{ requestId: string, deviceId: string, agentId: string, offset: number, size: number }} Delivery */
/** @typedef {Delivery & { give: (source: Readable) => void, refuse: (error: Error) => void }} Waiting */

const unavailable = (message = 'This file is no longer available. Ask for it again.') => new NexusError('FILE_NOT_AVAILABLE', message)

/** Laisse passer les octets, et coupe s'il n'en vient plus. @param {number} stallMax */
function meter(stallMax) {
  const timer = setTimeout(() => stream.destroy(new Error('stalled')), stallMax)
  const stream = new Transform({
    transform(chunk, encoding, next) {
      timer.refresh()
      next(null, chunk)
    },
    destroy(error, done) {
      clearTimeout(timer)
      done(error)
    },
  })
  return stream
}

/**
 * @param {{
 *   hub: import('../websocket/hub').Hub,
 *   arrivalMax: number,
 *   stallMax: number,
 * }} deps
 */
function createTransfers({ hub, arrivalMax, stallMax }) {
  /** @type {Map<string, Waiting>} transfer_id → le téléphone qui attend le PC */
  const waiting = new Map()
  /** @type {Map<string, { delivery: Delivery, stop: AbortController }>} request_id → l'envoi en cours, un seul à la fois */
  const running = new Map()

  /** @param {string} id @param {Waiting} job */
  const ask = (id, { agentId, requestId, offset }) => hub.send(agentId, { type: 'upload', request_id: requestId, transfer_id: id, offset })

  // Un PC qui vient de perdre sa connexion revient souvent en quelques secondes.
  hub.on('online', (agentId) => {
    for (const [id, job] of waiting) if (job.agentId === agentId) ask(id, job)
  })
  hub.on('message', (agentId, message) => {
    if (message.type !== 'upload_failed') return
    const job = waiting.get(String(message.transfer_id))
    if (job?.agentId === agentId) job.refuse(unavailable(String(message.message ?? 'The PC could not read this file.').slice(0, 500)))
  })

  /** Le flux du PC, dès qu'il arrive. @param {Delivery} delivery @param {AbortSignal} signal @returns {Promise<Readable>} */
  function arrival(delivery, signal) {
    const id = crypto.randomUUID()
    /** @type {NodeJS.Timeout} */
    let timer
    return new Promise((resolve, reject) => {
      const job = { ...delivery, give: resolve, refuse: reject }
      waiting.set(id, job)
      ask(id, job) // hors ligne : redemandé à son retour
      timer = setTimeout(() => reject(unavailable('The PC did not send this file in time.')), arrivalMax)
      signal.addEventListener('abort', () => reject(unavailable()), { once: true })
    }).finally(() => {
      waiting.delete(id)
      clearTimeout(timer)
    })
  }

  return {
    /**
     * Relie le PC au téléphone. begin est appelé quand le premier octet va partir : avant, une
     * erreur peut encore être répondue ; après, la coupure se voit à la taille reçue.
     *
     * @param {Delivery} delivery
     * @param {Writable} target
     * @param {() => void} begin
     */
    async deliver(delivery, target, begin) {
      const stop = new AbortController()
      // Un téléphone qui reprend : son ancienne connexion peut paraître vivante encore longtemps.
      running.get(delivery.requestId)?.stop.abort()
      running.set(delivery.requestId, { delivery, stop })
      const gone = () => stop.abort()
      target.once('close', gone)
      try {
        const source = await arrival(delivery, stop.signal)
        if (stop.signal.aborted) {
          source.destroy()
          throw unavailable()
        }
        begin()
        await pipeline(source, meter(stallMax), target, { signal: stop.signal })
      } finally {
        target.off('close', gone)
        if (running.get(delivery.requestId)?.stop === stop) running.delete(delivery.requestId)
      }
    },

    /**
     * Le PC envoie ce qu'on lui a demandé. Se termine quand tout est passé.
     * @param {string} id @param {string} agentId @param {number} length @param {Readable} source
     */
    async feed(id, agentId, length, source) {
      const job = waiting.get(id)
      if (job?.agentId !== agentId) throw unavailable()
      if (length !== job.size - job.offset) {
        const error = unavailable('The PC sent the wrong size for this file.')
        job.refuse(error)
        throw error
      }
      waiting.delete(id) // un seul envoi par demande
      const end = finished(source)
      job.give(source)
      await end
    },

    /** Coupe tout ce qui concerne un appareil révoqué. @param {string} deviceId */
    cut(deviceId) {
      for (const { delivery, stop } of [...running.values()]) {
        if (delivery.deviceId === deviceId || delivery.agentId === deviceId) stop.abort()
      }
    },

    close() {
      for (const { stop } of [...running.values()]) stop.abort()
    },
  }
}

/** @typedef {ReturnType<typeof createTransfers>} Transfers */

module.exports = { createTransfers }
