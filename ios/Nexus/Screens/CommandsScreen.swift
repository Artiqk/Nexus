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
        let scale: CGFloat
        let icon: CGImage?
        /// L'icône en noir, sur la case encore blanche.
        let iconOnWhite: CGImage?

        @MainActor
        init(_ cell: HexMenu.Cell, opening: Bool, scale: CGFloat) {
            self.cell = cell
            self.opening = opening
            self.scale = scale
            icon = PixelIcon.image(cell.name).cgImage
            // À sa taille d'origine : un point de l'icône, un pixel
            iconOnWhite = opening ? ImageRenderer(content: PixelIcon(name: cell.name, size: 16, onLight: true)).cgImage : nil
        }
    }

    @State private var model: CommandModel
    @State private var tab = 0
    @State private var trip: Trip?
    /// 0 : le menu ; 1 : la page. Rien entre les deux : chaque partie s'anime de l'un à l'autre.
    @State private var p: Double
    /// La case touchée, blanche un instant.
    @State private var picked: Int?
    @State private var places = HexMenu.Places()
    /// La dernière case de MEDIA lancée sur place : la vague en part.
    @State private var shot: (cell: HexMenu.Cell, start: Date)?
    /// Le centre de la case principale : celui de l'écran, si la page en a la place.
    @State private var center: CGPoint?
    /// L'ouverture IRIS : le noir, puis le menu qui paraît (0 à 1).
    @State private var covered: Bool
    @State private var shown: Double
    @State private var decipher: Date?

    @Environment(\.layout) private var layout
    @Environment(\.front) private var front
    @Environment(\.displayScale) private var scale

    init(agent: Agent, intro: Bool = false) {
        self.init(model: CommandModel(agent), intro: intro && !calm && Prefs.openingStyle == 1)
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
            SendWave(origin: shot?.cell.center ?? layout.center, start: shot?.start, grid: layout.center, radius: shot?.cell.radius ?? Hex.tile).allowsHitTesting(false)
            if pageShown {
                CommandPage(model: model, p: p, landed: trip == nil) { center = $0 }
                    // Au-dessus du menu, qui reste en vie dessous et garderait les touchers
                    .zIndex(1)
            }
            HexMenu(model: model, tab: $tab, places: places, p: p, traveling: trip != nil, picked: picked, shown: shown, decipher: decipher, onPick: pick, onShoot: shoot)
                .opacity(model.menuOpen ? 1 : 0)
                .allowsHitTesting(model.menuOpen && trip == nil)
                .accessibilityHidden(!model.menuOpen)
                .zIndex(model.menuOpen && trip == nil ? 2 : 0)
            if let trip {
                HexTravel(trip: trip, target: center ?? layout.center, gone: p == (trip.opening ? 1 : 0)) {
                    if trip.opening { land() } else { self.trip = nil }
                }
                .zIndex(3)
            }
            if covered {
                IntroOverlay(onReveal: reveal) { covered = false }.zIndex(4)
            }
        }
        .frame(width: layout.size.width, height: layout.size.height)
        .coordinateSpace(Self.space)
        .task(id: front) { if front { await model.live() } }
        .onAppear { model.start() }
        .onBack(back)
        .onClose { model.close() }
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

    /// Une case de MEDIA touchée part tout de suite ; tenue, elle ouvre sa page.
    private func shoot(_ index: Int) {
        guard model.menuOpen, trip == nil, picked == nil else { return }
        Haptics.tap()
        if Prefs.waveStyle > 0, !calm, let cell = places.cell(model, index, tab, layout) { shot = (cell, .now) }
        model.shoot(model.cards[index])
    }

    private func pick(_ index: Int) {
        guard trip == nil, picked == nil else { return }
        Haptics.tap()
        picked = index
        if model.cards[index].opensApps {
            // LAUNCH n'a pas d'étape entre le menu et sa liste
            Task {
                if !calm { try? await Task.sleep(for: .seconds(Timing.menuFlash)) }
                picked = nil
                Router.shared.push(.launch(model.agent))
            }
            return
        }
        center = nil
        model.open(index)
        Task {
            // La case remplie se voit un instant, puis elle rejoint la page
            if !calm { try? await Task.sleep(for: .seconds(Timing.menuFlash)) }
            guard !calm, let cell = places.cell(model, index, tab, layout) else { return land() }
            travel(Trip(cell, opening: true, scale: scale))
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
        travel(Trip(cell, opening: false, scale: scale))
        return true
    }

    private func travel(_ next: Trip) {
        trip = next
        Task {
            // L'état de départ se dessine et la page se mesure avant que la case ne parte
            try? await Task.sleep(for: .milliseconds(20))
            p = next.opening ? 1 : 0
        }
    }

    private func land() {
        p = 1
        trip = nil
        picked = nil
        model.menuOpen = false
    }
}

/// L'opacité et le décalage d'une vue selon p.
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

/// Ce que devient une partie du menu ou de la page pendant le trajet d'une case. p saute de 0 à 1 :
/// iOS joue le fondu tout seul, sans rien recalculer à chaque image.
struct Trail: ViewModifier {
    /// menu : s'efface avant la moitié du trajet ; page : paraît après ; whole : tout du long.
    enum Part { case whole, menu, page }

    let p: Double
    let part: Part
    let moving: Bool
    /// Au lieu de pâlir, descend d'autant : la barre du bas.
    var drop: CGFloat = 0

    private static func length(_ p: Double) -> Double { p == 1 ? Timing.menuGrow : Timing.menuBack }
    static func whole(_ p: Double) -> Animation { Timing.inOut(length(p)) }

    private var animation: Animation? {
        guard moving else { return nil }
        let half = Self.length(p) / 2
        switch part {
        case .whole: return Self.whole(p)
        case .menu: return p == 1 ? .easeIn(duration: half) : .easeOut(duration: half).delay(half)
        case .page: return p == 1 ? .easeOut(duration: half).delay(half) : .easeIn(duration: half)
        }
    }

    func body(content: Content) -> some View {
        content.animation(animation) { $0.opacity(drop > 0 ? 1 : part == .menu ? 1 - p : p).offset(y: drop * p) }
    }
}

/// La case du menu qui voyage : de sa place dans la grille à la case principale, et retour.
private struct HexTravel: UIViewRepresentable {
    let trip: CommandsScreen.Trip
    let target: CGPoint
    /// Faux : la case attend à son départ que la page se mesure.
    let gone: Bool
    let onEnd: () -> Void

    func makeUIView(context: Context) -> TravelView { TravelView(trip) }
    func updateUIView(_ view: TravelView, context: Context) { if gone { view.go(target, onEnd) } else { view.wait(target) } }
}

/// Les traits de la case, un calque chacun : Core Animation les mène d'un bout à l'autre du trajet.
private final class TravelView: UIView {
    private struct Pose {
        let center: CGPoint
        let radius: CGFloat
        let edge: CGFloat
        let icon: CGFloat
        /// Les traits du pavage et la croix ne se voient qu'une fois sur la page.
        let ink: Float
    }

    private let trip: CommandsScreen.Trip
    private let black = CAShapeLayer(), white = CAShapeLayer(), diagonals = CAShapeLayer(), cross = CAShapeLayer(), edge = CAShapeLayer()
    private let icon = CALayer()
    private var started = false

    private var shapes: [(CAShapeLayer, (CGPoint, CGFloat) -> Path)] {
        [(black, Hex.outline), (white, Hex.outline), (diagonals, Hex.diagonals), (cross, Hex.cross), (edge, Hex.outline)]
    }

    init(_ trip: CommandsScreen.Trip) {
        self.trip = trip
        super.init(frame: .zero)
        for (shape, _) in shapes {
            shape.fillColor = nil
            shape.contentsScale = trip.scale
            layer.addSublayer(shape)
        }
        black.fillColor = UIColor(Palette.noir).cgColor
        white.fillColor = UIColor(Palette.craie).cgColor
        white.isHidden = !trip.opening
        diagonals.strokeColor = UIColor(Palette.pavage).cgColor
        diagonals.lineWidth = Hex.line
        cross.strokeColor = UIColor(Palette.trait).cgColor
        cross.lineWidth = Hex.mainLine
        edge.strokeColor = UIColor(trip.cell.accent ? Palette.cyan : Palette.trait).cgColor
        // Des carrés nets, comme partout
        icon.magnificationFilter = .nearest
        icon.contents = trip.icon
        layer.addSublayer(icon)
        isAccessibilityElement = false
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError() }

    private func pose(_ onPage: Bool, _ target: CGPoint) -> Pose {
        func side(_ size: CGFloat, _ rule: FloatingPointRoundingRule) -> CGFloat { max(1, (size * trip.scale / 16).rounded(rule)) * 16 / trip.scale }
        return onPage ? Pose(center: target, radius: Hex.tile, edge: Hex.mainLine, icon: side(BigIcon.size, .down), ink: 1)
            : Pose(center: trip.cell.center, radius: trip.cell.radius, edge: Hex.line, icon: side(trip.cell.icon, .toNearestOrAwayFromZero), ink: 0)
    }

    private func set(_ pose: Pose) {
        for (shape, path) in shapes { shape.path = path(pose.center, pose.radius).cgPath }
        edge.lineWidth = pose.edge
        diagonals.opacity = pose.ink
        cross.opacity = pose.ink
        icon.position = pose.center
        icon.bounds = CGRect(x: 0, y: 0, width: pose.icon, height: pose.icon)
    }

    func wait(_ target: CGPoint) {
        guard !started else { return }
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        set(pose(!trip.opening, target))
        if trip.opening { icon.contents = trip.iconOnWhite ?? trip.icon }
        CATransaction.commit()
    }

    func go(_ target: CGPoint, _ onEnd: @escaping () -> Void) {
        guard !started else { return }
        started = true
        let from = pose(!trip.opening, target), to = pose(trip.opening, target)
        let length = trip.opening ? Timing.menuGrow : Timing.menuBack
        func move(_ layer: CALayer, _ key: String, _ a: Any, _ b: Any) {
            let move = CABasicAnimation(keyPath: key)
            move.fromValue = a
            move.toValue = b
            move.duration = length
            move.timingFunction = Timing.inOutLayer
            layer.add(move, forKey: key)
        }
        /// Le moment où la part donnée du trajet est faite.
        func when(_ part: Double) -> NSNumber { NSNumber(value: Timing.inOut.inverse.value(at: part)) }
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        CATransaction.setCompletionBlock(onEnd)
        set(to)
        for (shape, path) in shapes { move(shape, "path", path(from.center, from.radius).cgPath, path(to.center, to.radius).cgPath) }
        move(edge, "lineWidth", from.edge, to.edge)
        move(diagonals, "opacity", from.ink, to.ink)
        move(cross, "opacity", from.ink, to.ink)
        move(icon, "position", from.center, to.center)
        move(icon, "bounds.size", CGSize(width: from.icon, height: from.icon), CGSize(width: to.icon, height: to.icon))
        icon.contents = trip.icon
        if trip.opening {
            // Le blanc s'efface un peu avant l'arrivée ; l'icône change d'encre en route
            white.opacity = 0
            let fade = CAKeyframeAnimation(keyPath: "opacity")
            fade.values = [1, 0, 0]
            fade.keyTimes = [0, when(1 / 1.6), 1]
            fade.duration = length
            white.add(fade, forKey: "fade")
            if let light = trip.iconOnWhite, let icon = trip.icon {
                let ink = CAKeyframeAnimation(keyPath: "contents")
                ink.values = [light, icon]
                ink.keyTimes = [0, when(0.45), 1]
                ink.calculationMode = .discrete
                ink.duration = length
                self.icon.add(ink, forKey: "ink")
            }
        }
        CATransaction.commit()
    }
}
