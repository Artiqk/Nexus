import SwiftUI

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
        guard waiting, let run, view.window != nil else { return }
        waiting = false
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

    private func clear() {
        CATransaction.begin()
        CATransaction.setDisableActions(true)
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
        guard run.inverse else { return hex.cgPath }
        // Plus grand que tout écran : le trou y grandit
        return Path { path in
            path.addRect(CGRect(x: -4000, y: -4000, width: 8000, height: 8000))
            path.addPath(hex)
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
