import SwiftUI

/// L'animation d'ouverture, de HACK au menu : quatre lignes de connexion se tapent sur le noir, puis
/// un hexagone cyan s'ouvre au centre et dévoile le menu. Un toucher passe directement au menu.
/// shortcut: l'onde (WAVE) joue l'iris ; elle arrive avec son réglage, à l'étape 5 du plan.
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

    var body: some View {
        TimelineView(.animation) { time in
            Canvas { context, size in
                let t = start.map { max(0, time.date.timeIntervalSince($0)) } ?? 0
                if t < Self.log { return drawLog(context, size, t) }
                let p = min(1, (t - Self.log) / Self.iris)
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
            guard (try? await Task.sleep(for: .seconds(Self.iris))) != nil else { return }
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
