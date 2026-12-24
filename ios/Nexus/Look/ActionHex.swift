import SwiftUI

/// L'hexagone d'actions de FILES, grand comme une case du fond : OPEN en haut, TRANSFER en bas
/// (deux losanges), RENAME à gauche, DELETE à droite (deux triangles). Une partie qui ne peut pas
/// servir est grise. Il grandit depuis son centre, et se remplit de rouge, un triangle après l'autre
/// depuis la corbeille, pendant le maintien de DELETE.
struct ActionHex: View, Animatable {

    enum Part: CaseIterable {
        case open, delete, transfer, rename

        var label: String {
            switch self {
            case .open: "Open"
            case .delete: "Delete"
            case .transfer: "Transfer to the phone"
            case .rename: "Rename"
            }
        }

        /// L'icône et sa taille. Les flèches n'occupent que la moitié de leur grille : un cran plus grandes.
        fileprivate var icon: (name: String, size: CGFloat) {
            switch self {
            case .open: ("page", 48)
            case .delete: ("trash", 48)
            case .transfer: ("transfer", 64)
            case .rename: ("rename", 48)
            }
        }

        /// La place de l'icône autour du centre, en part du rayon.
        fileprivate var place: CGPoint {
            switch self {
            case .open: CGPoint(x: 0, y: -0.5)
            case .delete: CGPoint(x: 0.577, y: 0)
            case .transfer: CGPoint(x: 0, y: 0.5)
            case .rename: CGPoint(x: -0.577, y: 0)
            }
        }

        fileprivate var corners: [Int] {
            switch self {
            case .open: [5, 0, 1]
            case .delete: [1, 2]
            case .transfer: [2, 3, 4]
            case .rename: [4, 5]
            }
        }
    }

    let usable: Set<Part>
    /// Le nombre de fichiers cochés, écrit sur TRANSFER et DELETE ; 0 : rien.
    let count: Int
    /// La partie dont l'action tourne : elle n'est plus que tracée.
    var busy: Part?
    /// Le début du maintien de DELETE.
    var holdStart: Date?
    /// L'ouverture, de 0 à 1.
    var open: Double
    let onTap: (Part) -> Void
    let onHold: () -> Void
    /// Le doigt est parti ou a glissé hors de la corbeille.
    let onRelease: () -> Void

    @State private var down = false
    @State private var pressed: Part?
    @GestureState private var touching = false
    @Environment(\.displayScale) private var scale

    private static let gap: CGFloat = 4
    private static let size = CGSize(width: 2 * Hex.tile * Hex.halfWidth + Hex.mainLine, height: 2 * Hex.tile + Hex.mainLine)

    var animatableData: Double {
        get { open }
        set { open = newValue }
    }

    /// Les icônes et les faits paraissent sur la fin de l'ouverture.
    nonisolated static func reveal(_ open: Double) -> Double { max(0, (open - 0.6) / 0.4) }

    var body: some View {
        TimelineView(.animation(paused: holdStart == nil)) { time in
            Canvas { context, size in
                let c = CGPoint(x: size.width / 2, y: size.height / 2)
                if let holdStart { drawHold(context, c, min(1, max(0, time.date.timeIntervalSince(holdStart) / Timing.hold))) } else { drawParts(context, c) }
            }
        }
        .frame(width: Self.size.width, height: Self.size.height)
        .contentShape(HexShape())
        .gesture(
            DragGesture(minimumDistance: 0)
                .updating($touching) { _, on, _ in on = true }
                .onChanged { drag in
                    if !down {
                        down = true
                        pressed = part(at: drag.startLocation)
                        if pressed == .delete, usable.contains(.delete) { onHold() }
                    } else if pressed != nil, part(at: drag.location) != pressed {
                        // Sortir de la partie vaut annulation, y revenir ne reprend pas
                        release()
                    }
                }
                .onEnded { _ in
                    let done = pressed
                    release()
                    down = false
                    if let done, done != .delete || !usable.contains(.delete) { onTap(done) }
                }
        )
        .onChange(of: touching) {
            guard !touching, down else { return }
            release()
            down = false
        }
        .allowsHitTesting(open == 1)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("File actions")
        // DELETE reste à maintenir au doigt
        .accessibilityActions {
            ForEach(Part.allCases.filter { $0 != .delete && usable.contains($0) }, id: \.self) { part in Button(part.label) { onTap(part) } }
        }
        .accessibilityHidden(open < 1)
    }

    private func release() {
        let was = pressed
        pressed = nil
        if was == .delete { onRelease() }
    }

    /// Les deux diagonales à ±30° séparent les quatre parties.
    private func part(at point: CGPoint) -> Part? {
        let dx = point.x - Self.size.width / 2, dy = point.y - Self.size.height / 2
        if abs(dx) > Hex.tile * Hex.halfWidth || abs(dy) > Hex.tile - abs(dx) * Hex.slope { return nil }
        if abs(dy) < abs(dx) * Hex.slope { return dx > 0 ? .delete : .rename }
        return dy < 0 ? .open : .transfer
    }

    // MARK: - Le dessin

    private func drawHold(_ context: GraphicsContext, _ c: CGPoint, _ p: Double) {
        let hex = Hex.outline(c, Hex.tile)
        context.fill(hex, with: .color(Palette.noir))
        // Le premier triangle dès l'appui, le dernier avant la fin : tous se voient
        for k in 0..<min(6, 1 + Int(p * 6)) {
            let slice = Hex.slice(c, Hex.tile, 1 + k)
            context.fill(slice, with: .color(Palette.alerte))
            context.stroke(slice, with: .color(Palette.noir), lineWidth: Self.gap)
        }
        context.stroke(hex, with: .color(Palette.trait), lineWidth: Hex.mainLine)
        drawIcon(context, .delete, c, Palette.craie)
    }

    private func drawParts(_ context: GraphicsContext, _ c: CGPoint) {
        guard open > 0 else { return }
        let r = Hex.tile * open
        context.fill(Hex.outline(c, r), with: .color(Palette.noir))
        for part in Part.allCases {
            let shape = Path { path in
                path.addLines([c] + part.corners.map { Hex.vertex(c, r, $0) })
                path.closeSubpath()
            }
            let on = busy == nil && usable.contains(part)
            context.fill(shape, with: .color(part == busy ? Palette.noir : !on ? Palette.acier : part == .delete ? Palette.alerte : Palette.craie))
            if part == busy {
                context.drawLayer { layer in
                    layer.clip(to: shape)
                    layer.stroke(shape, with: .color(Palette.craie), lineWidth: Self.gap + 4)
                }
            }
            context.stroke(shape, with: .color(Palette.noir), lineWidth: Self.gap)
            drawIcon(context, part, c, part == busy ? Palette.craie : !on ? Palette.categorie : part == .delete ? Palette.craie : Palette.noir)
        }
    }

    /// L'icône au centre de sa partie, agrandie d'un multiple entier, puis le nombre de fichiers.
    private func drawIcon(_ context: GraphicsContext, _ part: Part, _ c: CGPoint, _ color: Color) {
        var context = context
        context.opacity = Self.reveal(open)
        var icon = context.resolve(Image(uiImage: PixelIcon.image(part.icon.name)).renderingMode(.template).interpolation(.none))
        icon.shading = .color(color)
        let side = max(1, (part.icon.size * scale / 16).rounded()) * 16 / scale
        func snap(_ value: CGFloat) -> CGFloat { (value * scale).rounded() / scale }
        context.draw(icon, in: CGRect(x: snap(c.x + part.place.x * Hex.tile - side / 2), y: snap(c.y + part.place.y * Hex.tile - side / 2), width: side, height: side))
        guard count > 0 else { return }
        let text = Text(verbatim: "\(count)").font(Typeface.pixel(25).font).foregroundStyle(color)
        if part == .transfer { context.draw(text, at: CGPoint(x: c.x + 38, y: c.y + Hex.tile / 2), anchor: .leading) }
        // Posé sur sa ligne de base : le bas du texte est sous elle de la descente de la police
        if part == .delete { context.draw(text, at: CGPoint(x: c.x + 107, y: c.y - 29 - Typeface.pixel(25).uiFont.descender), anchor: .bottomTrailing) }
    }
}
