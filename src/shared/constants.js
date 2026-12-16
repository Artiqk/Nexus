/** Version du protocole entre serveur et agents. À augmenter si un message change de sens. */
const PROTOCOL_VERSION = 1

/** Valeur de « issued_by » pour une commande envoyée depuis le tableau de bord. */
const ADMIN = 'ADMIN'

module.exports = { PROTOCOL_VERSION, ADMIN }
