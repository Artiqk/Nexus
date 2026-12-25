import AVFoundation
import CoreHaptics
import UIKit

/// Les sons de l'app, les mêmes que sur Android. Le bouton silencieux de l'iPhone les coupe.
@MainActor
enum Sfx {
    /// Lancer un son ou le moteur de vibrations peut bloquer un moment : jamais sur le fil qui dessine.
    /// players et le moteur ne servent que sur cette file.
    nonisolated static let queue = DispatchQueue(label: "sfx", qos: .userInteractive)
    nonisolated(unsafe) private static var players: [String: AVAudioPlayer] = [:]

    /// Charge tout au démarrage : le premier toucher n'attend rien.
    static func prepare() {
        queue.async {
            try? AVAudioSession.sharedInstance().setCategory(.ambient)
            for name in ["sfx_select", "sfx_confirm", "sfx_failure", "sfx_granted", "sfx_hack_hold"] {
                guard let url = Bundle.main.url(forResource: name, withExtension: "wav"), let player = try? AVAudioPlayer(contentsOf: url) else { continue }
                player.prepareToPlay()
                players[name] = player
            }
        }
        Haptics.prepare()
    }

    /// Commande envoyée : les deux rafales du lancement. Un simple choix à l'écran reste muet.
    static func send() { play("sfx_select") }

    /// Résultat reçu.
    static func success() { play("sfx_confirm") }

    static func failure() {
        play("sfx_failure")
        Haptics.failure()
    }

    static func granted() {
        play("sfx_granted")
        Haptics.granted()
    }

    /// Une commande maintenue : une montée de 0,5 s, coupée si le doigt se lève.
    static func hold() -> () -> Void {
        play("sfx_hack_hold")
        let stopBuzz = Haptics.rise()
        return {
            queue.async { players["sfx_hack_hold"]?.stop() }
            stopBuzz()
        }
    }

    private static func play(_ name: String) {
        guard Prefs.sounds else { return }
        queue.async {
            players[name]?.currentTime = 0
            players[name]?.play()
        }
    }
}

/// Les vibrations qui accompagnent les sons. Coupées avec eux, sauf celle du toucher.
@MainActor
enum Haptics {
    nonisolated(unsafe) private static let engine: CHHapticEngine? = {
        guard CHHapticEngine.capabilitiesForHardware().supportsHaptics, let engine = try? CHHapticEngine() else { return nil }
        // Sinon le moteur coupe les sons de l'app
        engine.playsHapticsOnly = true
        engine.isAutoShutdownEnabled = true
        return engine
    }()
    /// La montée en cours, pour la couper.
    nonisolated(unsafe) private static var rising: CHHapticPatternPlayer?

    // Gardés d'un toucher à l'autre : en créer un à chaque fois retardait l'image suivante
    private static let selection = UISelectionFeedbackGenerator()
    private static let light = UIImpactFeedbackGenerator(style: .light)
    private static let heavy = UIImpactFeedbackGenerator(style: .heavy)

    static func prepare() {
        Sfx.queue.async { _ = engine }
        light.prepare()
    }

    static func tick() { if Prefs.sounds { selection.selectionChanged() } }

    static func tap() { light.impactOccurred() }

    static func granted() { if Prefs.sounds { heavy.impactOccurred() } }

    /// Deux coups de 30 ms séparés de 70 ms.
    static func failure() {
        guard Prefs.sounds else { return }
        Sfx.queue.async { play([buzz(at: 0, for: 0.03), buzz(at: 0.1, for: 0.03)]) }
    }

    /// La vibration monte en 0,5 s, du léger au plein ; l'action rendue la coupe.
    static func rise() -> () -> Void {
        guard Prefs.sounds else { return {} }
        Sfx.queue.async {
            let curve = CHHapticParameterCurve(parameterID: .hapticIntensityControl, controlPoints: [
                .init(relativeTime: 0, value: 20 / 255), .init(relativeTime: Timing.hold, value: 1),
            ], relativeTime: 0)
            rising = play([buzz(at: 0, for: Timing.hold)], [curve])
        }
        return { Sfx.queue.async { try? rising?.stop(atTime: CHHapticTimeImmediate) } }
    }

    nonisolated private static func buzz(at start: TimeInterval, for duration: TimeInterval) -> CHHapticEvent {
        CHHapticEvent(eventType: .hapticContinuous, parameters: [.init(parameterID: .hapticIntensity, value: 1), .init(parameterID: .hapticSharpness, value: 0.5)],
                      relativeTime: start, duration: duration)
    }

    @discardableResult
    nonisolated private static func play(_ events: [CHHapticEvent], _ curves: [CHHapticParameterCurve] = []) -> CHHapticPatternPlayer? {
        guard let engine, let pattern = try? CHHapticPattern(events: events, parameterCurves: curves) else { return nil }
        try? engine.start()
        let player = try? engine.makePlayer(with: pattern)
        try? player?.start(atTime: CHHapticTimeImmediate)
        return player
    }
}
