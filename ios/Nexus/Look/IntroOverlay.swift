import SwiftUI

/// L'animation d'ouverture, de HACK au menu : du noir, un hexagone cyan s'ouvre au centre et
/// dévoile le menu (IRIS), ou une onde part du centre (WAVE).
/// Un toucher passe directement au menu.
struct IntroOverlay: View {
    /// Le menu commence à paraître.
    let onReveal: () -> Void
    let onDone: () -> Void

    /// nil tant que le menu se construit dessous.
    @State private var start: Date?
    @State private var revealed = false
    @State private var iris: HexRun?
    @Environment(\.layout) private var layout

    private static let irisLength = 0.34
    private static let wave = 0.66
    /// L'hexagone qui part du centre avec l'onde.
    private static let pulse = 0.1

    private let isWave = Prefs.openingStyle == 2
    private var length: Double { isWave ? Self.wave : Self.irisLength }

    var body: some View {
        Group {
            if isWave {
                TimelineView(.animation) { time in
                    Canvas { context, size in
                        let t = start.map { max(0, time.date.timeIntervalSince($0)) } ?? 0
                        drawWave(context, size, min(1, t / length), t)
                    }
                }
                .modifier(Skip(finish: finish))
            } else {
                HexReveal(run: iris) { Palette.noir.modifier(Skip(finish: finish)) }
            }
        }
        .task {
            start = .now
            reveal()
            if !isWave { iris = opening }
            // IRIS finit quand iOS le dit ; cette attente ne sert qu'à ne jamais rester sur le noir
            guard (try? await Task.sleep(for: .seconds(isWave ? length : length + 1))) != nil else { return }
            finish()
        }
    }

    /// Un hexagone couvre l'écran quand son apothème dépasse la demi-diagonale. Il part doucement : p³.
    private var opening: HexRun {
        HexRun(id: UUID(), center: layout.center, from: 30, to: hypot(layout.center.x, layout.center.y) / Hex.halfWidth, length: length,
               curve: CAMediaTimingFunction(controlPoints: 1 / 3, 0, 2 / 3, 0), inverse: true, line: 3, onEnd: finish)
    }

    /// Un toucher, n'importe où, passe au menu.
    private struct Skip: ViewModifier {
        let finish: () -> Void

        func body(content: Content) -> some View {
            content
                .contentShape(Rectangle())
                .onTapGesture { finish() }
                .accessibilityLabel("Opening animation, tap to skip")
        }
    }

    private func reveal() {
        guard !revealed else { return }
        revealed = true
        onReveal()
    }

    private func finish() {
        reveal()
        onDone()
    }

    /// Le menu paraît dans le disque ; les cases du pavage que l'onde passe s'allument, puis pâlissent.
    private func drawWave(_ context: GraphicsContext, _ size: CGSize, _ p: Double, _ t: Double) {
        let c = CGPoint(x: size.width / 2, y: size.height / 2)
        let r = (hypot(c.x, c.y) + Hex.tile) * (1 - pow(1 - p, 3))
        context.drawLayer { layer in
            layer.clip(to: Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: 2 * r, height: 2 * r)), options: .inverse)
            layer.fill(Path(CGRect(origin: .zero, size: size)), with: .color(Palette.noir))
        }
        HexBackdrop.forEachCell(origin: c, size: size) { _, _, at in
            let behind = r - hypot(at.x - c.x, at.y - c.y)
            guard behind >= 0, behind <= Hex.tile else { return }
            let glow = 1 - behind / Hex.tile, cell = Hex.outline(at, Hex.tile)
            context.fill(cell, with: .color(Palette.cyan.opacity(26 / 255 * glow)))
            context.stroke(cell, with: .color(Palette.cyan.opacity(glow)), lineWidth: Hex.line)
        }
        if t < Self.pulse { context.stroke(Hex.outline(c, 20 + 120 * t / Self.pulse), with: .color(Palette.cyan.opacity(1 - t / Self.pulse)), lineWidth: 3) }
    }
}
