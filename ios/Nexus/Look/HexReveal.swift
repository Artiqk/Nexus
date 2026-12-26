import SwiftUI

/// Une ouverture en onde, à la place de l'hexagone ; la valeur est celle du réglage.
enum OpeningWave: Int {
    /// Un disque s'ouvre dans le noir ; les cases qu'il passe s'allument, puis pâlissent.
    case tiles = 2
    /// Les triangles du pavage, du centre vers les bords : blancs, cyan, puis la nouvelle page.
    case triangles
}

/// Un hexagone qui s'ouvre ou se referme sur une page. Core Animation le joue hors du fil principal :
/// une page lourde à construire ne fait plus sauter d'images.
struct HexRun {
    let id: UUID
    let center: CGPoint
    /// Le rayon au départ et à l'arrivée.
    let from: CGFloat
    let to: CGFloat
    let length: Double
    let curve: CAMediaTimingFunction
    /// Vrai : la page paraît (ou disparaît) en fondu tant que l'hexagone est petit.
    var fades = false
    /// La page se voit hors de l'hexagone, qui y perce un trou.
    var inverse = false
    var line = Hex.mainLine
    /// L'onde joue à la place de l'hexagone.
    var wave: OpeningWave?
    let onEnd: () -> Void

    static let glow: CGFloat = 16
}

/// Une page dans son propre calque, découpée par l'hexagone le temps du passage.
struct HexReveal<Content: View>: UIViewControllerRepresentable {
    let run: HexRun?
    @ViewBuilder let content: Content

    func makeUIViewController(context: Context) -> HexRevealController<Content> { HexRevealController(content) }

    func updateUIViewController(_ controller: HexRevealController<Content>, context: Context) {
        controller.host.rootView = content
        controller.play(run)
    }
}

final class HexRevealController<Content: View>: UIViewController {
    let host: UIHostingController<Content>
    private let mask = CAShapeLayer()
    private let glow = CAShapeLayer()
    private let edge = CAShapeLayer()
    private var run: HexRun?
    private var waiting = false
    /// Les lumières de l'onde, le temps du passage.
    private var lights: CALayer?

    init(_ content: Content) {
        host = UIHostingController(rootView: content)
        super.init(nibName: nil, bundle: nil)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError() }

    override func viewDidLoad() {
        super.viewDidLoad()
        // La page se range elle-même autour des barres d'iOS et du clavier
        host.safeAreaRegions = []
        host.view.backgroundColor = .clear
        addChild(host)
        view.addSubview(host.view)
        host.didMove(toParent: self)
        for (layer, opacity) in [(glow, Float(0.3)), (edge, 1)] {
            layer.fillColor = nil
            layer.strokeColor = UIColor(Palette.cyan).cgColor
            layer.opacity = opacity
            layer.isHidden = true
            view.layer.addSublayer(layer)
        }
    }

    override func viewIsAppearing(_ animated: Bool) {
        super.viewIsAppearing(animated)
        start()
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        host.view.frame = view.bounds
        start()
    }

    func play(_ next: HexRun?) {
        guard next?.id != run?.id else { return }
        run = next
        waiting = next != nil
        if waiting { start() } else { clear() }
    }

    /// Part avec la première image de la page : son horloge ne commence qu'une fois la page dessinée.
    private func start() {
        // Sans taille, l'onde ne couvrirait que le coin de l'écran : la mise en page rappelle start
        guard waiting, let run, view.window != nil, !view.bounds.isEmpty else { return }
        waiting = false
        if let wave = run.wave { return light(run, wave) }
        let content = host.view.layer, from = path(run, run.from), to = path(run, run.to)
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        CATransaction.setCompletionBlock(run.onEnd)
        mask.fillRule = run.inverse ? .evenOdd : .nonZero
        content.mask = mask
        glow.lineWidth = HexRun.glow
        edge.lineWidth = run.line
        for layer in [mask, glow, edge] {
            layer.contentsScale = traitCollection.displayScale
            layer.isHidden = false
            layer.path = to
            let move = CABasicAnimation(keyPath: "path")
            move.fromValue = from
            move.toValue = to
            move.duration = run.length
            move.timingFunction = run.curve
            layer.add(move, forKey: "hex")
        }
        if run.fades {
            // Près de la case du centre, les deux pages se fondent sur 15 % du trajet
            let part = Timing.inOut.inverse.value(at: 0.15), opening = run.to > run.from
            content.opacity = opening ? 1 : 0
            let fade = CAKeyframeAnimation(keyPath: "opacity")
            fade.values = opening ? [0, 1, 1] : [1, 1, 0]
            fade.keyTimes = [0, NSNumber(value: opening ? part : 1 - part), 1]
            fade.duration = run.length
            content.add(fade, forKey: "fade")
        }
        CATransaction.commit()
    }

    // MARK: - L'onde

    private func light(_ run: HexRun, _ wave: OpeningWave) {
        let next = CALayer()
        next.frame = view.bounds
        lights = next
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        CATransaction.setCompletionBlock(run.onEnd)
        view.layer.addSublayer(next)
        switch wave {
        case .tiles: tiles(run, in: next)
        case .triangles: triangles(run, in: next)
        }
        CATransaction.commit()
    }

    private func tiles(_ run: HexRun, in lights: CALayer) {
        let c = run.center, reach = hypot(c.x, c.y) + Hex.tile
        // Une page qui s'en va disparaît d'un coup sous le noir
        host.view.layer.opacity = run.to > run.from ? 1 : 0
        let cover = shape(around(circle(c, reach)), in: lights), open = CABasicAnimation(keyPath: "path")
        cover.fillRule = .evenOdd
        cover.fillColor = UIColor(Palette.noir).cgColor
        open.fromValue = around(circle(c, 1))
        open.duration = run.length
        cover.add(open, forKey: "path")
        // Vitesse constante : ralentie à la fin, l'onde traversait l'écran trop vite pour être vue
        let life = run.length * Double(Hex.tile / reach)
        HexBackdrop.forEachCell(origin: c, size: view.bounds.size) { _, _, at in
            flash(Hex.outline(at, Hex.tile), at: run.length * Double(hypot(at.x - c.x, at.y - c.y) / reach), life, [(0, Palette.cyan.opacity(26 / 255)), (1, Palette.cyan.opacity(0))], run, lights)
        }
        // L'hexagone qui part du centre avec l'onde
        let pulse = flash(Hex.outline(c, 140), at: 0, 0.16, [], run, lights), grow = CABasicAnimation(keyPath: "path")
        pulse.lineWidth = 3
        grow.fromValue = Hex.outline(c, 20).cgPath
        grow.duration = 0.16
        pulse.add(grow, forKey: "path")
    }

    private func triangles(_ run: HexRun, in lights: CALayer) {
        let c = run.center, opening = run.to > run.from, life = 0.26, white = 0.05
        let far = SendWave.Wave.radius(c) + 20
        var parts: [(path: Path, at: Double)] = []
        HexBackdrop.forEachCell(origin: c, size: view.bounds.size) { row, col, at in
            for k in 0..<6 {
                let a = Hex.vertex(at, Hex.tile, k), b = Hex.vertex(at, Hex.tile, k + 1)
                let away = SendWave.Wave.radius(CGPoint(x: (a.x + b.x + at.x) / 3 - c.x, y: (a.y + b.y + at.y) / 3 - c.y))
                // Un peu de hasard, toujours le même, pour que le front ne soit pas une ligne nette
                let order = 0.88 * Double(min(1, away / far)) + 0.12 * Double(HexBackdrop.roll(row, col, k)) / 100
                parts.append((Hex.slice(at, Hex.tile, k), order * (run.length - life)))
            }
        }
        // La nouvelle page se voit dans les triangles passés : le masque en gagne à chaque image
        let steps = Int(run.length * 60), change = CAKeyframeAnimation(keyPath: "path")
        let shown = (0..<steps).map { step in
            // Jamais vide : avec un tracé vide au départ, le masque ne jouait pas et la page se voyait d'un coup
            var passed = Path(CGRect(x: -4000, y: -4000, width: 1, height: 1))
            for part in parts where part.at + white <= Double(step) / 60 { passed.addPath(part.path) }
            return opening ? passed.cgPath : around(passed)
        }
        change.values = shown
        change.calculationMode = .discrete
        change.duration = run.length
        mask.fillRule = opening ? .nonZero : .evenOdd
        mask.path = shown.last
        mask.add(change, forKey: "hex")
        host.view.layer.mask = mask
        let cyan = Palette.cyan
        for part in parts {
            flash(part.path, at: part.at, life, [(0, Palette.craie), (white / life, Palette.craie), (white / life, cyan.opacity(0.55)), (0.6, cyan.opacity(0.14)), (1, cyan.opacity(0))], run, lights)
        }
    }

    /// Une forme qui s'allume à un instant du passage, puis s'éteint : son contour, et son fond par étapes.
    @discardableResult
    private func flash(_ path: Path, at start: Double, _ life: Double, _ fills: [(time: Double, color: Color)], _ run: HexRun, _ lights: CALayer) -> CAShapeLayer {
        let face = shape(path.cgPath, in: lights), fill = CAKeyframeAnimation(keyPath: "fillColor"), line = CABasicAnimation(keyPath: "strokeColor")
        face.fillColor = nil
        face.lineWidth = Hex.line
        fill.values = fills.map { UIColor($0.color).cgColor }
        fill.keyTimes = fills.map { NSNumber(value: $0.time) }
        line.fromValue = UIColor(Palette.cyan).cgColor
        line.toValue = UIColor(Palette.cyan.opacity(0)).cgColor
        for part in [fill, line] as [CAAnimation] {
            part.beginTime = start
            part.duration = life
        }
        let both = CAAnimationGroup()
        both.animations = fills.isEmpty ? [line] : [fill, line]
        both.duration = run.length
        face.add(both, forKey: "flash")
        return face
    }

    private func shape(_ path: CGPath, in lights: CALayer) -> CAShapeLayer {
        let shape = CAShapeLayer()
        shape.frame = lights.bounds
        shape.contentsScale = traitCollection.displayScale
        shape.path = path
        lights.addSublayer(shape)
        return shape
    }

    private func circle(_ c: CGPoint, _ r: CGFloat) -> Path { Path(ellipseIn: CGRect(x: c.x - r, y: c.y - r, width: 2 * r, height: 2 * r)) }

    private func clear() {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        lights?.removeFromSuperlayer()
        lights = nil
        for layer in [mask, glow, edge] {
            layer.removeAllAnimations()
            layer.isHidden = layer !== mask
        }
        host.view.layer.removeAnimation(forKey: "fade")
        host.view.layer.opacity = 1
        host.view.layer.mask = nil
        CATransaction.commit()
    }

    private func path(_ run: HexRun, _ r: CGFloat) -> CGPath {
        let hex = Hex.outline(run.center, r)
        return run.inverse ? around(hex) : hex.cgPath
    }

    /// Tout sauf cette forme. Plus grand que tout écran : le trou y grandit.
    private func around(_ hole: Path) -> CGPath {
        Path { path in
            path.addRect(CGRect(x: -4000, y: -4000, width: 8000, height: 8000))
            path.addPath(hole)
        }.cgPath
    }
}

/// Des carrés qui suivent des trajets sans fin, à vitesse constante. Core Animation les fait
/// avancer : l'app n'a rien à redessiner.
struct Packets: UIViewRepresentable {
    struct Route: Equatable {
        let points: [CGPoint]
        let color: Color
        /// La durée du trajet, et l'avance sur les autres carrés.
        let period: Double
        var ahead = 0.0
    }

    let routes: [Route]
    @Environment(\.front) private var front

    func makeUIView(context: Context) -> Moving { Moving() }

    func updateUIView(_ view: Moving, context: Context) {
        view.show(routes)
        view.run(front)
    }

    final class Moving: UIView {
        private var routes: [Route] = []

        /// Sous une autre page, les carrés s'arrêtent ; au retour, ils reprennent là où l'horloge les met.
        func run(_ on: Bool) {
            guard on != (layer.speed == 1) else { return }
            layer.timeOffset = on ? 0 : layer.convertTime(CACurrentMediaTime(), from: nil)
            layer.speed = on ? 1 : 0
        }

        func show(_ next: [Route]) {
            guard next != routes else { return }
            routes = next
            layer.sublayers?.forEach { $0.removeFromSuperlayer() }
            for route in next {
                let square = CALayer()
                square.bounds = CGRect(x: 0, y: 0, width: 6, height: 6)
                square.backgroundColor = UIColor(route.color).cgColor
                let move = CAKeyframeAnimation(keyPath: "position")
                move.path = Path { $0.addLines(route.points) }.cgPath
                move.calculationMode = .paced
                move.duration = route.period
                move.repeatCount = .infinity
                // Réglé sur l'horloge : rien ne saute quand la carte est relue
                move.timeOffset = (CACurrentMediaTime() + route.ahead).truncatingRemainder(dividingBy: route.period)
                // Sinon iOS le retire quand l'app passe à l'arrière-plan
                move.isRemovedOnCompletion = false
                square.add(move, forKey: "move")
                layer.addSublayer(square)
            }
        }
    }
}
