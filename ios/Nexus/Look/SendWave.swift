import SwiftUI

/// L'envoi d'une commande : le bord de la case principale s'allume, puis la lumière en part et court
/// sur les lignes du pavage, derrière les textes. Vite d'abord, puis elle ralentit et pâlit.
/// À poser au-dessus de la case principale, dont le trait épais cacherait le départ.
struct SendWave: UIViewRepresentable {
    let origin: CGPoint
    let start: Date?
    /// L'écran est en négatif : la vague attend, son départ s'y perdrait.
    var inverted = false

    func makeUIView(context: Context) -> Wave { Wave() }

    func updateUIView(_ view: Wave, context: Context) { view.play(origin, start, inverted) }

    /// Core Animation la joue : l'app ne redessine rien, et il n'en reste rien ensuite.
    final class Wave: UIView {
        /// La portée du front, et la longueur de sa traînée.
        private static let reach: CGFloat = 600
        private static let tail: CGFloat = 150
        private static let line: CGFloat = 2.5

        private var origin = CGPoint.zero
        private var start: Date?
        private var waiting = false
        private var inverted = false
        private var wave: CALayer?

        override init(frame: CGRect) {
            super.init(frame: frame)
            isUserInteractionEnabled = false
        }

        @available(*, unavailable)
        required init?(coder: NSCoder) { fatalError() }

        func play(_ origin: CGPoint, _ start: Date?, _ inverted: Bool) {
            self.origin = origin
            self.inverted = inverted
            if waiting { setNeedsLayout() }
            guard start != self.start else { return }
            self.start = start
            // Une page rouverte garde sa date : une vague finie ne repart pas
            waiting = start.map { Date.now.timeIntervalSince($0) < Timing.wave } ?? false
            setNeedsLayout()
        }

        override func layoutSubviews() {
            super.layoutSubviews()
            guard waiting, !inverted, !bounds.isEmpty else { return }
            waiting = false
            wave?.removeFromSuperlayer()
            let next = CALayer()
            next.frame = bounds
            wave = next
            CATransaction.begin()
            CATransaction.setDisableActions(true)
            CATransaction.setCompletionBlock { next.removeFromSuperlayer() }
            layer.addSublayer(next)
            fill(next, triangles: Prefs.waveStyle == 2)
            CATransaction.commit()
        }

        private func fill(_ wave: CALayer, triangles: Bool) {
            let r = Hex.tile
            // Les traits, par sixième d'écran ; les triangles, par distance à la case principale
            var lines = Array(repeating: Path(), count: 6), faces: [Int: Path] = [:]
            HexBackdrop.forEachCell(origin: origin, size: bounds.size) { _, _, c in
                for k in 0..<6 {
                    let a = Hex.vertex(c, r, k), b = Hex.vertex(c, r, k + 1)
                    for (from, to) in [(c, a), (a, b)] {
                        let middle = CGPoint(x: (from.x + to.x) / 2 - origin.x, y: (from.y + to.y) / 2 - origin.y)
                        // Ni les diagonales de la case principale, ni rien d'autre en elle
                        if Self.radius(middle) > r - 1 { lines[Self.sector(middle)].addLines([from, to]) }
                    }
                    let h = Self.radius(CGPoint(x: (a.x + b.x + c.x) / 3 - origin.x, y: (a.y + b.y + c.y) / 3 - origin.y))
                    if triangles, h > r { faces[Int((h / r * 3).rounded()), default: Path()].addPath(Hex.slice(c, r, k)) }
                }
            }
            for (third, path) in faces {
                let h = CGFloat(third) * r / 3
                let face = shape(path, in: wave)
                face.fillColor = UIColor(Palette.craie).cgColor
                face.opacity = 0
                animate(face, "opacity") { t in
                    let d = Self.front(t) - h + 30
                    guard d > 0, d < 190 else { return CGFloat(0) }
                    return 0.2 * sin(.pi * d / 190) * Self.near(h) * Self.end(t)
                }
            }
            let edge = shape(Hex.outline(origin, r), in: wave)
            edge.fillColor = nil
            edge.strokeColor = UIColor(Palette.craie).cgColor
            edge.lineWidth = Hex.mainLine
            edge.opacity = 0
            animate(edge, "opacity") { t in CGFloat(max(0, min(1, (Timing.waveEdge - t) / Timing.waveEdgeFade))) }
            for (k, path) in lines.enumerated() where !path.isEmpty {
                let edges = shape(path, in: wave)
                edges.fillColor = nil
                edges.strokeColor = UIColor(Palette.craie).cgColor
                edges.lineWidth = Self.line
                edges.opacity = 0
                animate(edges, "opacity") { t in Self.near(Self.front(t)) * Self.end(t) }
                // Dans un sixième, le front est un trait droit : une bande en dégradé qui s'éloigne suffit
                let angle = CGFloat(60 * k + 30) * .pi / 180, band = CAGradientLayer(), stops = 15
                band.bounds = CGRect(x: 0, y: 0, width: 2 * Self.reach, height: Self.tail * Hex.halfWidth)
                band.colors = (0...stops).map { UIColor(white: 0, alpha: $0 == stops ? 0 : exp(-Self.tail * CGFloat($0) / CGFloat(stops) / 45)).cgColor }
                band.setAffineTransform(CGAffineTransform(rotationAngle: angle))
                band.position = CGPoint(x: -4000, y: -4000)
                edges.mask = band
                animate(band, "position") { [origin] t in
                    let d = (Self.front(t) - Self.tail / 2) * Hex.halfWidth
                    return NSValue(cgPoint: CGPoint(x: origin.x + d * sin(angle), y: origin.y - d * cos(angle)))
                }
            }
        }

        private func shape(_ path: Path, in wave: CALayer) -> CAShapeLayer {
            let shape = CAShapeLayer()
            shape.frame = bounds
            shape.contentsScale = traitCollection.displayScale
            shape.path = path.cgPath
            wave.addSublayer(shape)
            return shape
        }

        private func animate(_ layer: CALayer, _ key: String, _ value: (Double) -> Any) {
            let steps = Int(Timing.wave * 60), move = CAKeyframeAnimation(keyPath: key)
            move.values = (0...steps).map { value(Timing.wave * Double($0) / Double(steps)) }
            move.duration = Timing.wave
            layer.add(move, forKey: key)
        }

        /// Le « rayon » hexagonal d'un point : la case de ce rayon, posée au centre, passe par lui.
        private static func radius(_ p: CGPoint) -> CGFloat { max(abs(p.x) / Hex.halfWidth, abs(p.y) + abs(p.x) * Hex.slope) }

        /// Le sixième où tombe un point, 0 en haut à droite. Un trait sur la limite va toujours du même côté.
        private static func sector(_ p: CGPoint) -> Int {
            let turn = atan2(p.x, -p.y) / (.pi / 3) + 0.001
            return Int(floor(turn < 0 ? turn + 6 : turn)) % 6
        }

        private static func front(_ t: Double) -> CGFloat {
            let left = 1 - CGFloat(min(1, max(0, t - Timing.waveHold) / Timing.waveTravel))
            return reach - (reach - Hex.tile) * pow(left, 2.2)
        }
        private static func near(_ h: CGFloat) -> CGFloat { max(0, 1 - 0.7 * (h - Hex.tile) / (reach - Hex.tile)) }
        private static func end(_ t: Double) -> CGFloat { CGFloat(min(1, (Timing.wave - t) / Timing.waveFade)) }
    }
}
