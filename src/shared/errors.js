/**
 * Une erreur « attendue » : mauvaise saisie, agent hors ligne, jeton invalide…
 *
 * Elle porte un code stable, sur lequel les clients peuvent s'appuyer. Les services
 * ne connaissent pas HTTP : la correspondance entre code et statut HTTP se trouve
 * dans http/middleware/errors.js.
 */
class NexusError extends Error {
  /**
   * @param {string} code code stable, documenté dans docs/PROTOCOLE.md
   * @param {string} message texte destiné à l'utilisateur
   */
  constructor(code, message) {
    super(message)
    this.name = 'NexusError'
    this.code = code
  }
}

module.exports = { NexusError }
