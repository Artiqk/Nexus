import SwiftUI

/// Toutes les durées, en secondes, les mêmes que sur Android (widget/Timing.java).
enum Timing {
    // Échanges avec le serveur
    static let poll = 0.4
    static let pollRetry = 0.8
    /// Marge au-delà du délai de la commande avant d'abandonner son suivi.
    static let followGrace = 15.0
    /// UPDATE : le retour de l'agent. L'essai d'une version qui ne se connecte pas dure 5 à 6 min.
    static let updatePoll = 2.0
    /// En millisecondes, comme le délai d'une commande.
    static let updateTrial = 420_000
    static let agentsRefresh = 3.0
    static let agentRefresh = 4.0
    static let logsRefresh = 5.0
    static let clockTick = 0.1
    static let nowPlaying = 3.0
    /// Après une commande média, le temps que le PC change de morceau.
    static let nowPlayingAfter = 0.4
    /// JAMMER : le PC a pu l'arrêter seul.
    static let stateRefresh = 5.0
    /// SCREENSHOT : le nombre d'écrans n'est pas relu plus souvent.
    static let screenCountFresh = 60.0

    // La page d'une commande
    /// Sans réponse après ce délai, le chargeur prend la place de l'icône.
    static let loaderAfter = 1.0
    static let doneFlash = 0.4
    /// La case cyan, puis l'état du PC (minuterie, JAMMER).
    static let stateAfter = 0.9
    static let autoDetails = 0.35
    static let afterResultRefresh = 0.3
    static let commandSwap = 0.14
    static let failureBlinkFirst = 0.12
    static let failureBlink = 0.11
    static let notice = 1.5
    /// PC hors ligne, case touchée : au moins ce temps avant la réponse, pour voir la vérification.
    static let offlineCheck = 0.5
    /// Au moins ce temps en négatif : un toucher très court se voit quand même.
    static let inverted = 0.12
    /// La vague d'envoi : sa durée, celle de son trajet, et le fondu qui la termine.
    static let wave = 0.82
    /// Le bord de la case principale s'allume, la lumière en part, puis il s'éteint.
    static let waveHold = 0.08
    static let waveEdge = 0.4
    static let waveEdgeFade = 0.25
    static let waveTravel = 0.65
    static let waveFade = 0.35

    // Le menu
    /// La case touchée se montre blanche, puis part vers la case principale.
    static let menuFlash = 0.06
    static let menuGrow = 0.18
    static let menuBack = 0.16
    /// Un onglet touché : sa page arrive de côté.
    static let menuJump = 0.12
    /// Une case rangée : les autres font place.
    static let sortMove = 0.16
    /// Tenue sur un onglet, avant qu'il ne s'ouvre.
    static let sortTab = 0.5
    /// Sur une page qui défile, le doigt reste posé un instant avant de prendre une case.
    static let sortHold = 0.15
    /// CORE lâché : l'anneau rejoint l'arrêt le plus proche, ou court sur son élan.
    static let ringSettle = 0.18
    static let ringSpin = 0.75
    static let intro = 0.25
    /// Les ouvertures WAVE et TRIANGLES.
    static let openingWave = 0.75
    static let openingTriangles = 1.1

    // D'une page à l'autre
    static let menuPicked = 0.18
    static let pageOpen = 0.3
    static let pageBack = 0.2
    /// Un rail touché : les deux pages glissent.
    static let pageSlide = 0.24
    /// Départ et arrivée en douceur.
    static let inOut = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.65, y: 0), endControlPoint: UnitPoint(x: 0.35, y: 1))
    static let inOutLayer = CAMediaTimingFunction(controlPoints: 0.65, 0, 0.35, 1)
    static func inOut(_ duration: Double) -> Animation { .timingCurve(0.65, 0, 0.35, 1, duration: duration) }
    /// Le volet du bas monte et redescend.
    static let slide = 0.16
    static let toast = 3.2
    static let toastSlide = 0.14

    // PROCESSES
    /// La liste se relit toute seule.
    static let programs = 3.0
    /// Une ligne rejoint son nouveau rang.
    static let rowMove = 0.22

    // PROFILER, EAVESDROP
    /// Une mesure par seconde, et jamais moins de 0,2 s entre deux.
    static let liveStats = 1.0
    static let liveStatsMin = 0.2
    /// La jauge et son nombre rejoignent la nouvelle mesure.
    static let meter = 0.3
    static let eavesdropPoll = 0.45
    static let eavesdropFlash = 0.16

    // SEC_CHAT
    /// Un message du PC arrive en bruit, puis se déchiffre.
    static let cipherDecode = 0.5
    static let cipherRetry = 1.0
    /// Sans réponse, la ligne est coupée : le PC fait de même.
    static let cipherLost = 120.0

    // DISCOVER
    /// La liste se replie et la carte s'étale.
    static let listFold = 0.22
    static let mapPacket = 1.8

    // Routines
    /// WAIT 2 S BETWEEN STEPS.
    static let waitBetween = 2.0

    // FILES, TRANSFER et les images
    /// D'un dossier à l'autre.
    static let folder = 0.16
    static let actionsOpen = 0.22
    static let actionsClose = 0.16
    static let pictureOpen = 0.18
    static let pictureBack = 0.16
    /// Arrivée en douceur.
    static let outCurve = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.215, y: 0.61), endControlPoint: UnitPoint(x: 0.355, y: 1))
    static func out(_ duration: Double) -> Animation { .timingCurve(0.215, 0.61, 0.355, 1, duration: duration) }

    // Démarrage
    static let bootDonePause = 0.38
    static let bootNoPairingPause = 0.45
    static let type = 0.018
    static let cursorBlink = 0.6

    // UNLOCK
    static let hold = 0.5
    /// La coche de l'appairage.
    static let grantedCheck = 0.75
    /// La fenêtre d'approbation reste ouverte 2 minutes sur le PC.
    static let approval = 120.0

    // Composants
    static let railSwitch = 0.16
    static let loaderStep = 0.08
    /// Un passage du segment de la barre-minuteur : trois tours de l'hexagone.
    static let sweep = loaderStep * 18
    static let checkStep = 0.03
    static let glitch = 0.26
    static let iconGlitch = 0.22
    static let idleGlitch = 2.5...7.5
}

/// Vrai si « Réduire les animations » est activé dans les réglages de l'iPhone.
@MainActor var calm: Bool { UIAccessibility.isReduceMotionEnabled }
