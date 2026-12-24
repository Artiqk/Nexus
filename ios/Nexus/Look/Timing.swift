import SwiftUI

/// Toutes les durées, en secondes, les mêmes que sur Android (widget/Timing.java).
enum Timing {
    // Échanges avec le serveur
    static let poll = 0.4
    static let pollRetry = 0.8
    /// Marge au-delà du délai de la commande avant d'abandonner son suivi.
    static let followGrace = 15.0
    static let agentsRefresh = 3.0
    static let agentRefresh = 4.0
    static let clockTick = 0.1

    // D'une page à l'autre
    static let menuPicked = 0.18
    static let pageOpen = 0.3
    static let pageBack = 0.2
    /// Départ et arrivée en douceur.
    static let inOut = UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.65, y: 0), endControlPoint: UnitPoint(x: 0.35, y: 1))
    /// Le volet du bas monte et redescend.
    static let slide = 0.16

    // Démarrage
    static let bootDonePause = 0.38
    static let bootNoPairingPause = 0.45
    static let type = 0.018
    static let cursorBlink = 0.6

    // UNLOCK
    static let hold = 0.5
    /// L'hexagone plein se montre avant la coche.
    static let fullHex = 0.15
    static let grantedCheck = 0.75
    /// La fenêtre d'approbation reste ouverte 2 minutes sur le PC.
    static let approval = 120.0

    // Composants
    static let railSwitch = 0.16
    static let loaderStep = 0.08
    static let glitch = 0.26
    static let idleGlitch = 2.5...7.5
}

/// Vrai si « Réduire les animations » est activé dans les réglages de l'iPhone.
@MainActor var calm: Bool { UIAccessibility.isReduceMotionEnabled }
