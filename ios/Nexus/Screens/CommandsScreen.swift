import SwiftUI

/// Le menu d'un PC et la page de chaque commande (ui/SimpleActivity.java sur Android). La case
/// touchée dans le menu voyage jusqu'à la case principale de la page ; au retour, elle regagne sa
/// place. Les deux partagent le même pavage.
struct CommandsScreen: View {
    nonisolated static let space = NamedCoordinateSpace.named("commands")

    /// Le trajet en cours d'une case, entre le menu et la page.
    struct Trip {
        let cell: HexMenu.Cell
        let opening: Bool
    }

    @State private var model: CommandModel
    @State private var tab = 0
    @State private var trip: Trip?
    /// 0 : le menu ; 1 : la page posée.
    @State private var p: Double
    /// La case touchée, blanche un instant.
    @State private var picked: Int?
    @State private var places = HexMenu.Places()
    /// Le centre de la case principale : celui de l'écran, si la page en a la place.
    @State private var center: CGPoint?
    /// L'ouverture : le noir et ses lignes, puis le menu qui paraît (0 à 1).
    @State private var covered: Bool
    @State private var shown: Double
    @State private var decipher: Date?

    @Environment(\.layout) private var layout
    @Environment(\.front) private var front

    init(agent: Agent, intro: Bool = false) {
        self.init(model: CommandModel(agent), intro: intro && !calm && Prefs.openingStyle != 0)
    }

    /// Un état donné, pour les captures des tests.
    init(model: CommandModel, intro: Bool = false) {
        _model = State(initialValue: model)
        _p = State(initialValue: model.menuOpen ? 0 : 1)
        _covered = State(initialValue: intro)
        _shown = State(initialValue: intro ? 0 : 1)
    }

    private var pageShown: Bool { !model.menuOpen || trip != nil }

    var body: some View {
        ZStack(alignment: .topLeading) {
            HexBackdrop(origin: pageShown ? center ?? layout.center : layout.center).equatable()
            if pageShown {
                CommandPage(model: model, p: p, landed: trip == nil) { center = $0 }
                    // Au-dessus du menu, qui reste en vie dessous et garderait les touchers
                    .zIndex(1)
            }
            HexMenu(model: model, tab: $tab, places: places, p: p, traveling: trip != nil, picked: picked, shown: shown, decipher: decipher, onPick: pick)
                .opacity(model.menuOpen ? 1 : 0)
                .allowsHitTesting(model.menuOpen && trip == nil)
                .accessibilityHidden(!model.menuOpen)
                .zIndex(model.menuOpen && trip == nil ? 2 : 0)
            if let trip {
                HexTravel(cell: trip.cell, target: center ?? layout.center, filled: trip.opening, p: p).zIndex(3)
            }
            if covered {
                IntroOverlay(name: model.agent.name, onReveal: reveal) { covered = false }.zIndex(4)
            }
        }
        .frame(width: layout.size.width, height: layout.size.height)
        .coordinateSpace(Self.space)
        .task(id: front) { if front { await model.live() } }
        .onAppear {
            model.start()
            Router.shared.onBack(back)
        }
        .onDisappear { model.close() }
        .onChange(of: model.menuOpen) {
            // Le PC a changé d'état tout seul : pas de trajet
            if trip == nil { p = model.menuOpen ? 0 : 1 }
        }
    }

    private func reveal() {
        decipher = .now
        Haptics.tick()
        withAnimation(.easeOut(duration: Timing.intro)) { shown = 1 } completion: { decipher = nil }
    }

    // MARK: - Du menu à la page, et retour

    private func pick(_ index: Int) {
        guard trip == nil, picked == nil else { return }
        Sfx.send()
        Haptics.tap()
        picked = index
        center = nil
        model.open(index)
        Task {
            // La case remplie se voit un instant, puis elle rejoint la page
            if !calm { try? await Task.sleep(for: .seconds(Timing.menuFlash)) }
            guard !calm, let cell = places.cell(model, index, tab, layout) else { return land() }
            travel(Trip(cell: cell, opening: true))
        }
    }

    private func back() -> Bool {
        if trip != nil || picked != nil { return true }
        guard model.backToMenu() else { return false }
        let index = model.index
        tab = model.tab(of: index)
        guard !calm, let cell = places.cell(model, index, tab, layout) else {
            p = 0
            return true
        }
        travel(Trip(cell: cell, opening: false))
        return true
    }

    private func travel(_ next: Trip) {
        trip = next
        Task {
            // L'état de départ se dessine et la page se mesure avant que la case ne parte
            try? await Task.sleep(for: .milliseconds(20))
            withAnimation(Timing.inOut(next.opening ? Timing.menuGrow : Timing.menuBack)) {
                p = next.opening ? 1 : 0
            } completion: {
                if next.opening { land() } else { trip = nil }
            }
        }
    }

    private func land() {
        p = 1
        trip = nil
        picked = nil
        model.menuOpen = false
    }
}

/// Suit le trajet d'une case : l'opacité et le décalage d'une vue selon p.
struct Along: ViewModifier, Animatable {
    var p: Double
    var opacity: (Double) -> Double = { _ in 1 }
    var drop: (Double) -> CGFloat = { _ in 0 }

    var animatableData: Double {
        get { p }
        set { p = newValue }
    }

    func body(content: Content) -> some View { content.opacity(opacity(p)).offset(y: drop(p)) }
}

/// La case du menu qui voyage : de sa place dans la grille à la case principale, et retour.
private struct HexTravel: View, Animatable {
    let cell: HexMenu.Cell
    let target: CGPoint
    /// La case part blanche : elle vient d'être touchée.
    let filled: Bool
    var p: Double
    @Environment(\.displayScale) private var scale

    var animatableData: Double {
        get { p }
        set { p = newValue }
    }

    var body: some View {
        Canvas { context, _ in
            func mix(_ a: CGFloat, _ b: CGFloat) -> CGFloat { a + (b - a) * p }
            let c = CGPoint(x: mix(cell.center.x, target.x), y: mix(cell.center.y, target.y))
            let r = mix(cell.radius, Hex.tile)
            let hex = Hex.outline(c, r)
            context.fill(hex, with: .color(Palette.noir))
            // Le blanc s'efface un peu avant l'arrivée
            if filled { context.fill(hex, with: .color(Palette.craie.opacity(max(0, 1 - 1.6 * p)))) }
            context.stroke(Hex.diagonals(c, r), with: .color(Palette.pavage.opacity(p)), lineWidth: Hex.line)
            context.stroke(Hex.cross(c, r), with: .color(Palette.trait.opacity(p)), lineWidth: Hex.mainLine)
            context.stroke(hex, with: .color(cell.accent ? Palette.cyan : Palette.trait), lineWidth: mix(Hex.line, Hex.mainLine))
            // Des multiples entiers seulement : l'icône reste nette pendant tout le trajet
            let from = max(1, (cell.icon * scale / 16).rounded()), to = (BigIcon.size * scale / 16).rounded(.down)
            let side = mix(from, to).rounded() * 16 / scale
            let box = CGRect(x: ((c.x - side / 2) * scale).rounded() / scale, y: ((c.y - side / 2) * scale).rounded() / scale, width: side, height: side)
            context.drawLayer { layer in
                if filled, p < 0.45 {
                    layer.addFilter(.hueRotation(.degrees(180)))
                    layer.addFilter(.colorInvert())
                }
                layer.draw(Image(uiImage: PixelIcon.image(cell.name)).interpolation(.none), in: box)
            }
        }
        .accessibilityHidden(true)
    }
}
