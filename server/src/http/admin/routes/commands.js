const { Router } = require('express')

/** L'administrateur voit toutes les commandes, mais n'en envoie aucune : seul un téléphone peut les signer. @param {{ commands: import('../../../services/commands').Commands }} deps */
function adminCommandRoutes({ commands }) {
  const router = Router()

  router.get('/:id', (req, res) => {
    res.json(commands.get(req.params.id))
  })

  return router
}

module.exports = { adminCommandRoutes }
