import SwiftUI

/// L'envoi d'une commande : une vague de carrés part de la case principale, en forme d'hexagone.
/// Le front pâlit en s'étendant, la traînée s'efface.
struct SendWave: View {
    let origin: CGPoint
    let start: Date?

    private static let square: CGFloat = 16
    /// La portée, en rayons de case : assez pour sortir de l'écran.
    private static let reach = Hex.tile * 6

    /// Vrai le temps de la vague : rien ne se redessine ensuite.
    @State private var running = false

    var body: some View {
        TimelineView(.animation(paused: !running)) { time in
            Canvas { context, size in
                guard running, let start else { return }
                draw(context, size, time.date.timeIntervalSince(start))
            }
        }
        .task(id: start) {
            guard start != nil else { return running = false }
            running = true
            try? await Task.sleep(for: .seconds(Timing.wave + Timing.waveTrail))
            if !Task.isCancelled { running = false }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    private func draw(_ context: GraphicsContext, _ size: CGSize, _ age: Double) {
        let r = Hex.tile, side = Self.square, gap = side / 5
        let front = r + (Self.reach - r) * min(1, age / Timing.wave)
        let nx = Int(max(origin.x, size.width - origin.x) / side) + 1, ny = Int(max(origin.y, size.height - origin.y) / side) + 1
        // Regroupés par opacité, sur 16 niveaux : un seul tracé par niveau
        var levels = Array(repeating: Path(), count: 17)
        for j in -ny...ny {
            for i in -nx...nx {
                let ax = abs(CGFloat(i)) * side, ay = abs(CGFloat(j)) * side
                // Le « rayon » hexagonal du carré : la case de ce rayon passe par lui
                let h = max(ax / Hex.halfWidth, ay + ax * Hex.slope)
                guard h > r, h <= front else { continue }
                let near = 1 - (h - r) / (Self.reach - r)
                var alpha = 0.0
                if age < Timing.wave, h > front - side * 2.5 {
                    alpha = near
                } else if ((i &* 73_856_093) ^ (j &* 19_349_663)) & 1023 < 358 {
                    let since = age - (1 - near) * Timing.wave
                    alpha = 0.45 * near * max(0, 1 - since / Timing.waveTrail)
                }
                guard alpha > 0 else { continue }
                levels[Int((alpha * 16).rounded(.up))].addRect(CGRect(x: origin.x + CGFloat(i) * side - (side - gap) / 2, y: origin.y + CGFloat(j) * side - (side - gap) / 2, width: side - gap, height: side - gap))
            }
        }
        for (level, path) in levels.enumerated() where !path.isEmpty { context.fill(path, with: .color(Palette.craie.opacity(Double(level) / 16))) }
    }
}
