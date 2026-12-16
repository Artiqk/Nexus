const { Router } = require('express')
const catalogue = require('../../../catalogue')

/** De quoi construire les menus de l'application sans rien écrire en dur. */
function catalogueRoutes() {
  const router = Router()

  router.get('/', (req, res) => {
    res.json({ categories: catalogue.categories, commands: catalogue.commands })
  })

  return router
}

module.exports = { catalogueRoutes }
