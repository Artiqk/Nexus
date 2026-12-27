import SwiftUI

/// Les actions de FILES, quatre petits hexagones en ligne : OPEN, RENAME, TRANSFER, et DELETE en rouge.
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

    /// La largeur de l'écran.
    let width: CGFloat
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

    static let radius: CGFloat = 40
    /// D'un centre au suivant ; moins sur un écran étroit.
    private static let step: CGFloat = 92
    private var size: CGSize { CGSize(width: min(4 * Self.step, width), height: 2 * Self.radius + Hex.line) }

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
                for (i, part) in Part.allCases.enumerated() {
                    draw(context, part, CGPoint(x: size.width * (CGFloat(i) + 0.5) / 4, y: size.height / 2), hold)
                }
            }
        }
        .frame(width: size.width, height: size.height)
        .contentShape(Rectangle())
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

    /// Chaque action a son quart de la ligne.
    private func part(at point: CGPoint) -> Part? {
        guard CGRect(origin: .zero, size: size).contains(point) else { return nil }
        return Part.allCases[min(3, Int(point.x / size.width * 4))]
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
