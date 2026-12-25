import AVFoundation
import SwiftUI

/// Le son du micro, joué au fur et à mesure qu'il arrive.
@MainActor
private final class Speaker {
    private let engine = AVAudioEngine()
    private let player = AVAudioPlayerNode()
    private var format: AVAudioFormat?

    /// pcm : 16 bits mono. Rebranché si le PC change de fréquence, relancé si iOS l'a coupé (un appel, un casque).
    func play(_ pcm: Data, rate: Double) {
        if format?.sampleRate != rate { connect(rate) }
        if !engine.isRunning {
            // Même avec le bouton silencieux : c'est ce son que l'on est venu écouter
            try? AVAudioSession.sharedInstance().setCategory(.playback)
            try? engine.start()
        }
        let samples = pcm.count / 2
        guard engine.isRunning, samples > 0, let format, let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(samples)),
              let out = buffer.floatChannelData?[0] else { return }
        buffer.frameLength = AVAudioFrameCount(samples)
        pcm.withUnsafeBytes { raw in
            for i in 0..<samples { out[i] = Float(Int16(littleEndian: raw.loadUnaligned(fromByteOffset: 2 * i, as: Int16.self))) / 32_768 }
        }
        player.scheduleBuffer(buffer, completionHandler: nil)
        if !player.isPlaying { player.play() }
    }

    private func connect(_ rate: Double) {
        engine.stop()
        if player.engine == nil { engine.attach(player) }
        format = AVAudioFormat(standardFormatWithSampleRate: rate, channels: 1)
        engine.connect(player, to: engine.mainMixerNode, format: format)
    }

    func stop() {
        guard format != nil else { return }
        format = nil
        player.stop()
        engine.stop()
        // Rendre la main peut bloquer un moment. La musique d'une autre app reprend, si elle le veut
        Sfx.queue.async {
            try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
            try? AVAudioSession.sharedInstance().setCategory(.ambient)
        }
    }
}

/// EAVESDROP : écoute en direct le micro du PC (ui/EavesdropActivity.java sur Android). La page interroge
/// la commande en continu ; chaque extrait est joué tout de suite et fait sauter les barres. Le PC, lui,
/// affiche son propre avis : rien n'est discret.
struct EavesdropScreen: View {
    let agent: Agent

    @State private var speaker = Speaker()
    /// De 0 à 1, une par barre.
    @State private var levels: [Double] = []
    @State private var beat = 0
    @State private var failure: String?
    @State private var since = Date.now
    @State private var stopping = false
    @Environment(\.layout) private var layout
    @Environment(\.front) private var front

    var body: some View {
        let c = layout.center
        ZStack(alignment: .top) {
            HexBackdrop(origin: c).equatable()
            PageHead(agent: agent, cmdId: CommandIds.eavesdrop).padding(.top, layout.insets.top)
            // Le bord cyan plein dit que l'écoute tourne
            MainHex(drain: 1, drainColor: stopping ? Palette.craie : Palette.cyan).position(c)
            Waveform(levels: levels, color: stopping ? Palette.craie : Palette.cyan).frame(width: 150, height: 75).position(c)
            HStack(spacing: 8) {
                BeatDot(size: 10, dim: 0.25, duration: Timing.eavesdropPoll, beat: beat)
                Text("LIVE").font(Typeface.pixel(Typeface.sp(16)).font).foregroundStyle(Palette.alerteTexte)
            }
            .position(x: c.x, y: c.y - Hex.tile - 40)
            Color.clear
                .frame(width: 2 * Hex.tile * Hex.halfWidth, height: 2 * Hex.tile)
                .contentShape(HexShape())
                .onTapGesture { stop() }
                .accessibilityElement()
                .accessibilityLabel("Tap to stop listening")
                .accessibilityAddTraits(.isButton)
                .accessibilityAction { stop() }
                .position(c)
            TimerBar(title: failure == nil ? "LISTENING" : "EAVESDROP", caption: failure.map { "> " + $0 } ?? "DEFAULT MIC · LOCAL", since: since, live: true)
                .padding(.horizontal, 20)
                .position(x: c.x, y: (c.y + Hex.tile + layout.size.height) / 2)
        }
        .task(id: front) { if front { await listen() } }
        .onClose { speaker.stop() }
    }

    /// Un extrait, puis le suivant peu après : le PC garde le micro ouvert tant qu'on l'interroge.
    private func listen() async {
        while !Task.isCancelled, !stopping {
            do {
                let json = try await Runner.result(agent, CommandIds.eavesdrop, [:]).json
                if stopping { return }
                if let pcm = json.text("pcm").flatMap({ Data(base64Encoded: $0, options: .ignoreUnknownCharacters) }), !pcm.isEmpty {
                    speaker.play(pcm, rate: Double(json.int("sample_rate") ?? 16_000))
                }
                levels = (json["levels"] as? [NSNumber] ?? []).map { min(1, max(0, $0.doubleValue / 100)) }
                beat += 1
                failure = nil
            } catch let refusal as Runner.Refusal {
                failure = refusal.why
            } catch { return }
            try? await Task.sleep(for: .seconds(Timing.eavesdropPoll))
        }
    }

    /// Les barres et le bord clignotent en blanc, puis la page se referme.
    private func stop() {
        guard !stopping else { return }
        stopping = true
        speaker.stop()
        Task {
            try? await Task.sleep(for: .seconds(Timing.eavesdropFlash))
            Router.shared.close()
        }
    }
}

/// Une rangée de barres symétriques autour de l'axe : chacune garde sa place et saute avec le son.
private struct Waveform: View {
    let levels: [Double]
    let color: Color

    var body: some View {
        Canvas { context, size in
            guard !levels.isEmpty else { return }
            let slot = size.width / CGFloat(levels.count), width = slot * 0.55
            for (i, level) in levels.enumerated() {
                let height = max(3, level * size.height)
                context.fill(Path(CGRect(x: slot * CGFloat(i) + (slot - width) / 2, y: (size.height - height) / 2, width: width, height: height)), with: .color(color))
            }
        }
        .allowsHitTesting(false)
        .accessibilityLabel("Live microphone level")
    }
}
