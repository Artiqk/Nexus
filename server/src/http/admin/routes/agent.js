/**
 * Téléchargement de l'agent Windows depuis le tableau de bord.
 *
 * Le serveur sert l'exécutable autonome (NexusAgent.exe) déposé dans `agent/`, en lui
 * ajoutant à la fin l'adresse publique du serveur, et éventuellement un code d'appairage.
 * Au premier lancement, l'agent lit cette fin de fichier : il n'y a plus qu'à confirmer.
 * Ajouter des octets après un exécutable ne change rien à son fonctionnement.
 *
 * Format de la fin : JSON en UTF-8, puis sa longueur (4 octets, petit-boutiste), puis « NEXUSCFG ».
 * L'agent lit la même chose dans Embedded.cs.
 *
 * L'app iPhone (Nexus.ipa), posée à côté de l'agent, est servie telle quelle.
 */

const fs = require('node:fs/promises')
const path = require('node:path')
const { Router } = require('express')
const { NexusError } = require('../../../shared/errors')

const MAGIC = Buffer.from('NEXUSCFG', 'ascii')
const CODE = /^[0-9A-Z]{4}-?[0-9A-Z]{4}$/i

/**
 * @param {{ server: string, code?: string }} settings
 * @returns {Buffer}
 */
function trailer(settings) {
  const json = Buffer.from(JSON.stringify(settings), 'utf8')
  const length = Buffer.alloc(4)
  length.writeUInt32LE(json.length)
  return Buffer.concat([json, length, MAGIC])
}

/** @param {{ agentExe: string, publicUrl: () => string }} deps */
function agentRoutes({ agentExe, publicUrl }) {
  const router = Router()

  // GET : un simple lien suffit (le tableau de bord n'exige l'en-tête admin que pour les modifications).
  router.get('/download', async (req, res) => {
    const code = typeof req.query.code === 'string' ? req.query.code : undefined
    if (code !== undefined && !CODE.test(code)) throw new NexusError('INVALID_PARAMETER', 'Invalid pairing code.')

    let exe
    try {
      exe = await fs.readFile(agentExe)
    } catch {
      throw new NexusError('NOT_FOUND', `No agent to download: put NexusAgent.exe in ${agentExe}`)
    }
    const body = Buffer.concat([exe, trailer({ server: publicUrl(), ...(code && { code: code.toUpperCase() }) })])
    res.set({
      'Content-Type': 'application/vnd.microsoft.portable-executable',
      'Content-Disposition': 'attachment; filename="NexusAgent.exe"',
      'Cache-Control': 'no-store',
    })
    res.send(body)
  })

  router.get('/ios-app', (req, res, next) => {
    res.set('Cache-Control', 'no-store')
    res.download(path.join(path.dirname(agentExe), 'Nexus.ipa'), 'Nexus.ipa', { dotfiles: 'allow', cacheControl: false }, (error) => {
      if (error && !res.headersSent) next(new NexusError('NOT_FOUND', 'No iPhone app on this server yet.'))
    })
  })

  return router
}

module.exports = { agentRoutes, trailer }
