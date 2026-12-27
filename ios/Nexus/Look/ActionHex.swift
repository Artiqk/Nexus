import SwiftUI

/// Les actions de FILES, trois petits hexagones sur les croisements du fond : TRANSFER en haut, RENAME à
/// gauche, DELETE en rouge à droite. OPEN n'en a pas : un second toucher sur le fichier l'ouvre.
/// Une action qui ne peut pas servir est sombre. Chacun grandit depuis son centre, et celui de DELETE
/// se remplit de rouge, un triangle après l'autre, pendant son maintien.
struct ActionHex: View, Animatable {

    enum Part: CaseIterable {
        case open, rename, transfer, delete

        var label: String {
            switch self {
            case .open: "Open"
            case .delete: "Delete"
            case .transfer: "Transfer to the phone"
            case .rename: "Rename"
            }
        }

        fileprivate var icon: String {
            switch self {
            case .open: "page"
            case .rename: "rename"
            case .transfer: "transfer"
            case .delete: "trash"
            }
        }
    }

    /// Les trois hexagones, et leur croisement autour du milieu du cadre.
    nonisolated private static let spots: [(part: Part, x: CGFloat, y: CGFloat)] = [
        (.transfer, 0, -drop / 2), (.rename, -Hex.tile * Hex.halfWidth, drop / 2), (.delete, Hex.tile * Hex.halfWidth, drop / 2),
    ]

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

    nonisolated static let radius: CGFloat = 40
    /// De TRANSFER aux deux autres : un demi-pas du pavage.
    nonisolated static let drop = Hex.tile / 2
    private static let size = CGSize(width: 2 * (Hex.tile + radius) * Hex.halfWidth + Hex.line, height: drop + 2 * radius + Hex.line)

    /// Le fond reste libre entre les hexagones : y toucher ne choisit plus de fichier.
    private struct Spots: Shape {
        func path(in rect: CGRect) -> Path {
            Path { path in for spot in ActionHex.spots { path.addPath(Hex.outline(CGPoint(x: rect.midX + spot.x, y: rect.midY + spot.y), ActionHex.radius)) } }
        }
    }

    var animatableData: Double {
        get { open }
        set { open = newValue }
    }

    /// Les icônes et les faits paraissent sur la fin de l'ouverture.
    nonisolated static func reveal(_ open: Double) -> Double { max(0, (open - 0.6) / 0.4) }

    var body: some View {
        TimelineView(.animation(paused: holdStart == nil)) { time in
            Canvas { context, size in
                let hold = holdStart.map { min(1, max(0, time.date.timeIntervalSince($0) / Timing.hold)) }
                for spot in Self.spots {
                    draw(context, spot.part, CGPoint(x: size.width / 2 + spot.x, y: size.height / 2 + spot.y), hold)
                }
            }
        }
        .frame(width: Self.size.width, height: Self.size.height)
        .contentShape(Spots())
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

    private func part(at point: CGPoint) -> Part? {
        Self.spots.first { hypot(point.x - Self.size.width / 2 - $0.x, point.y - Self.size.height / 2 - $0.y) <= Self.radius }?.part
    }

    // MARK: - Le dessin

    /// hold : la part faite du maintien de DELETE. L'action qui tourne reste claire, les autres s'éteignent.
    private func draw(_ context: GraphicsContext, _ part: Part, _ c: CGPoint, _ hold: Double?) {
        guard open > 0 else { return }
        let isDelete = part == .delete, hex = Hex.outline(c, Self.radius * open)
        let on = hold != nil ? isDelete : busy != nil ? part == busy : usable.contains(part)
        context.fill(hex, with: .color(Palette.noir))
        if isDelete, let hold {
            // Le premier triangle dès l'appui, le dernier avant la fin : tous se voient
            for k in 0..<min(6, 1 + Int(hold * 6)) {
                let slice = Hex.slice(c, Self.radius - 3, 1 + k)
                context.fill(slice, with: .color(Palette.alerte))
                context.stroke(slice, with: .color(Palette.noir), lineWidth: 2)
            }
        }
        context.stroke(hex, with: .color(!on ? Palette.trait : isDelete ? Palette.alerte : Palette.brume), lineWidth: Hex.line)
        drawIcon(context, part, c, !on ? Palette.trait : isDelete && hold == nil ? Palette.alerte : Palette.craie)
    }

    /// L'icône, agrandie d'un multiple entier, et le nombre de fichiers à sa droite.
    private func drawIcon(_ context: GraphicsContext, _ part: Part, _ c: CGPoint, _ color: Color) {
        var context = context
        context.opacity = Self.reveal(open)
        var icon = context.resolve(Image(uiImage: PixelIcon.image(part.icon)).renderingMode(.template).interpolation(.none))
        icon.shading = .color(color)
        let counted = count > 0 && (part == .transfer || part == .delete)
        let side = max(1, (32 * scale / 16).rounded()) * 16 / scale
        func snap(_ value: CGFloat) -> CGFloat { (value * scale).rounded() / scale }
        context.draw(icon, in: CGRect(x: snap(c.x - (counted ? 6 : 0) - side / 2), y: snap(c.y - side / 2), width: side, height: side))
        if counted { context.draw(Text(verbatim: "\(count)").font(Typeface.pixel(22).font).foregroundStyle(color), at: CGPoint(x: c.x + 20, y: c.y)) }
    }
}
