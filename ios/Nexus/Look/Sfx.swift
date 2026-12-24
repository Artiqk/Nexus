import AVFoundation
import CoreHaptics
import UIKit

/// Les sons de l'app, les mêmes que sur Android. Le bouton silencieux de l'iPhone les coupe.
@MainActor
enum Sfx {
    private static var players: [String: AVAudioPlayer] = [:]

    /// Commande envoyée : les deux rafales du lancement.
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

    /// UNLOCK qui se remplit : une montée de 0,5 s, coupée si le serveur refuse.
    static func hold() -> () -> Void {
        let sound = play("sfx_hack_hold")
        let stopBuzz = Haptics.rise()
        return {
            sound?.stop()
            stopBuzz()
        }
    }

    @discardableResult
    private static func play(_ name: String) -> AVAudioPlayer? {
        guard Prefs.sounds else { return nil }
        if players.isEmpty { try? AVAudioSession.sharedInstance().setCategory(.ambient) }
        if players[name] == nil, let url = Bundle.main.url(forResource: name, withExtension: "wav") {
            players[name] = try? AVAudioPlayer(contentsOf: url)
        }
        let player = players[name]
        player?.currentTime = 0
        player?.play()
        return player
    }
}

/// Les vibrations qui accompagnent les sons.
@MainActor
enum Haptics {
    private static let engine: CHHapticEngine? = {
        guard CHHapticEngine.capabilitiesForHardware().supportsHaptics, let engine = try? CHHapticEngine() else { return nil }
        // Sinon le moteur coupe les sons de l'app
        engine.playsHapticsOnly = true
        engine.isAutoShutdownEnabled = true
        return engine
    }()

    static func tick() { UISelectionFeedbackGenerator().selectionChanged() }

    static func tap() { UIImpactFeedbackGenerator(style: .light).impactOccurred() }

    static func granted() { UIImpactFeedbackGenerator(style: .heavy).impactOccurred() }

    /// Deux coups de 30 ms séparés de 70 ms.
    static func failure() { play([buzz(at: 0, for: 0.03), buzz(at: 0.1, for: 0.03)]) }

    /// La vibration monte en 0,5 s, du léger au plein ; l'action rendue la coupe.
    static func rise() -> () -> Void {
        let curve = CHHapticParameterCurve(parameterID: .hapticIntensityControl, controlPoints: [
            .init(relativeTime: 0, value: 20 / 255), .init(relativeTime: Timing.hold, value: 1),
        ], relativeTime: 0)
        let player = play([buzz(at: 0, for: Timing.hold)], [curve])
        return { try? player?.stop(atTime: CHHapticTimeImmediate) }
    }

    private static func buzz(at start: TimeInterval, for duration: TimeInterval) -> CHHapticEvent {
        CHHapticEvent(eventType: .hapticContinuous, parameters: [.init(parameterID: .hapticIntensity, value: 1), .init(parameterID: .hapticSharpness, value: 0.5)],
                      relativeTime: start, duration: duration)
    }

    @discardableResult
    private static func play(_ events: [CHHapticEvent], _ curves: [CHHapticParameterCurve] = []) -> CHHapticPatternPlayer? {
        guard let engine, let pattern = try? CHHapticPattern(events: events, parameterCurves: curves) else { return nil }
        try? engine.start()
        let player = try? engine.makePlayer(with: pattern)
        try? player?.start(atTime: CHHapticTimeImmediate)
        return player
    }
}
