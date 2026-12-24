import SwiftUI

/// L'animation d'ouverture, de HACK au menu : quatre lignes de connexion se tapent sur le noir, puis
/// un hexagone cyan s'ouvre au centre et dévoile le menu (IRIS), ou une onde part du centre (WAVE).
/// Un toucher passe directement au menu.
struct IntroOverlay: View {
    let name: String
    /// Le menu commence à paraître.
    let onReveal: () -> Void
    let onDone: () -> Void

    /// nil tant que le menu se construit dessous.
    @State private var start: Date?
    @State private var revealed = false

    /// Une ligne commence toutes les 110 ms et se tape en 70 ms.
    private static let line = 0.11
    private static let type = 0.07
    /// Les lignes, plus un temps sur « > ready ».
    private static let log = 0.48
    private static let iris = 0.34
    private static let wave = 0.66
    /// L'hexagone qui part du centre avec l'onde.
    private static let pulse = 0.1

    private let isWave = Prefs.openingStyle == 2
    private var length: Double { isWave ? Self.wave : Self.iris }

    var body: some View {
        TimelineView(.animation) { time in
            Canvas { context, size in
                let t = start.map { max(0, time.date.timeIntervalSince($0)) } ?? 0
                if t < Self.log { return drawLog(context, size, t) }
                let p = min(1, (t - Self.log) / length)
                if isWave { return drawWave(context, size, p, t - Self.log) }
                let c = CGPoint(x: size.width / 2, y: size.height / 2)
                // Un hexagone couvre l'écran quand son apothème dépasse la demi-diagonale
                let cover = hypot(c.x, c.y) / Hex.halfWidth
                let hole = Hex.outline(c, 30 + (cover - 30) * p * p * p)
                context.drawLayer { layer in
                    layer.clip(to: hole, options: .inverse)
                    drawLog(layer, size, Self.log)
                }
                context.stroke(hole, with: .color(Palette.cyan.opacity(0.3)), lineWidth: 16)
                context.stroke(hole, with: .color(Palette.cyan), lineWidth: 3)
            }
        }
        .contentShape(Rectangle())
        .onTapGesture { finish() }
        .accessibilityLabel("Opening animation, tap to skip")
        .task {
            start = .now
            Haptics.tick()
            guard (try? await Task.sleep(for: .seconds(Self.log))) != nil else { return }
            reveal()
            guard (try? await Task.sleep(for: .seconds(length))) != nil else { return }
            finish()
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
            drawLog(layer, size, Self.log)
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

    /// Les lignes l'une après l'autre ; un curseur clignote après la dernière lettre.
    private func drawLog(_ context: GraphicsContext, _ size: CGSize, _ t: Double) {
        context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(Palette.noir))
        let lines = ["> handshake " + name.lowercased(), "> session key ...... ok", "> commands mounted", "> ready"]
        let mono = Typeface.mono(Typeface.sp(12))
        var end = CGPoint(x: 24, y: 0)
        for (i, line) in lines.enumerated() {
            let since = t - Double(i) * Self.line
            guard since >= 0 else { break }
            let typed = String(line.prefix(Int(since * Double(line.count) / Self.type)))
            let y = size.height * 0.42 + CGFloat(i) * 22
            context.draw(Text(verbatim: typed).font(mono.font).foregroundStyle(i == lines.count - 1 ? Palette.cyan : Palette.brume), at: CGPoint(x: 24, y: y), anchor: .bottomLeading)
            end = CGPoint(x: 24 + mono.width(typed), y: y)
        }
        if Int(t / 0.08) % 2 == 0 { context.fill(Path(CGRect(x: end.x + 1, y: end.y - 14, width: 7, height: 13)), with: .color(Palette.craie)) }
    }
}
