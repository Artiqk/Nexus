import SwiftUI

/// Le pavage d'hexagones derrière chaque écran : une case centrée en origin, des facettes
/// grises ou hachurées tirées au sort, toujours les mêmes, et des lignes de balayage.
struct HexBackdrop: View, Equatable {
    let origin: CGPoint

    nonisolated static func == (a: Self, b: Self) -> Bool { a.origin == b.origin }

    @Environment(\.displayScale) private var scale
    @Environment(\.layout) private var layout

    var body: some View {
        Image(uiImage: Self.image(origin, layout.size, scale)).accessibilityHidden(true)
    }

    /// Les derniers pavages : peint une fois, le même sert à toutes les pages.
    private static let kept: NSCache<NSString, UIImage> = {
        let kept = NSCache<NSString, UIImage>()
        kept.countLimit = 3
        return kept
    }()

    @discardableResult
    static func image(_ origin: CGPoint, _ size: CGSize, _ scale: CGFloat) -> UIImage {
        let key = "\(origin) \(size) \(scale)" as NSString
        if let image = kept.object(forKey: key) { return image }
        let format = UIGraphicsImageRendererFormat()
        format.scale = scale
        format.opaque = true
        format.preferredRange = .standard
        let image = UIGraphicsImageRenderer(size: size, format: format).image { paint($0.cgContext, origin, size, scale) }
        kept.setObject(image, forKey: key)
        return image
    }

    private static func paint(_ context: CGContext, _ origin: CGPoint, _ size: CGSize, _ scale: CGFloat) {
        func fill(_ path: Path, _ color: Color) {
            context.setFillColor(UIColor(color).cgColor)
            context.addPath(path.cgPath)
            context.fillPath()
        }
        fill(Path(CGRect(origin: .zero, size: size)), Palette.noir)
        var dim = Path(), light = Path(), hatched = Path(), lines = Path()
        forEachCell(origin: origin, size: size) { row, col, c in
            for k in 0..<6 {
                let v = roll(row, col, k)
                if v >= 91 { hatched.addPath(Hex.slice(c, Hex.tile, k)) }
                else if v >= 80 { light.addPath(Hex.slice(c, Hex.tile, k)) }
                else if v >= 55 { dim.addPath(Hex.slice(c, Hex.tile, k)) }
            }
            lines.addPath(Hex.outline(c, Hex.tile))
            lines.addPath(Hex.diagonals(c, Hex.tile))
        }
        fill(dim, .white.opacity(5 / 255))
        fill(light, .white.opacity(10 / 255))
        if !hatched.isEmpty {
            // Hachures : des traits fins tous les 4 points, inclinés comme les côtés des cases
            context.saveGState()
            context.addPath(hatched.cgPath)
            context.clip()
            fill(hatched, Color(hex: 0x050606))
            context.rotate(by: .pi / 6)
            let reach = hypot(size.width, size.height)
            fill(Path { path in
                for x in stride(from: -reach, to: reach, by: 4) { path.addRect(CGRect(x: x, y: -reach, width: 4 / 3, height: 2 * reach)) }
            }, Color(hex: 0x16181B))
            context.restoreGState()
        }
        fill(scanlines(size, scale), .white.opacity(7 / 255))
        context.setStrokeColor(UIColor(Palette.pavage).cgColor)
        context.setLineWidth(Hex.line)
        context.addPath(lines.cgPath)
        context.strokePath()
    }

    static func forEachCell(origin: CGPoint, size: CGSize, _ body: (Int, Int, CGPoint) -> Void) {
        let w = Hex.tile * Hex.halfWidth * 2
        let dy = Hex.tile * 1.5
        for row in Int(floor(-origin.y / dy)) - 1 ... Int(ceil((size.height - origin.y) / dy)) + 1 {
            for col in Int(floor(-origin.x / w)) - 1 ... Int(ceil((size.width - origin.x) / w)) + 1 {
                body(row, col, CGPoint(x: origin.x + CGFloat(col) * w + (row & 1 != 0 ? w / 2 : 0), y: origin.y + CGFloat(row) * dy))
            }
        }
    }

    /// Tirage fixe d'une part de case (0 à 99), le même que sur Android, dépassements compris.
    nonisolated static func roll(_ row: Int, _ col: Int, _ k: Int) -> Int {
        var h = Int32(row) &* 73_856_093 ^ Int32(col) &* 19_349_663 ^ Int32(k + 1) &* 83_492_791
        h ^= Int32(bitPattern: UInt32(bitPattern: h) >> 13)
        h = h &* 0x5bd1_e995
        h ^= Int32(bitPattern: UInt32(bitPattern: h) >> 15)
        return Int(h & 0x7fff_ffff) % 100
    }
}

/// Une ligne d'un pixel tous les 3 points.
func scanlines(_ size: CGSize, _ scale: CGFloat) -> Path {
    Path { path in
        for y in stride(from: 0, to: size.height, by: 3) { path.addRect(CGRect(x: 0, y: y, width: size.width, height: 1 / scale)) }
    }
}

/// Lignes de balayage très discrètes, posées par-dessus tout l'écran.
struct Scanlines: View {
    @Environment(\.displayScale) private var scale

    var body: some View {
        Canvas { context, size in context.fill(scanlines(size, scale), with: .color(Palette.balayage)) }
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}

/// La case principale, en trait épais, posée sur le pavage par son centre.
struct MainHex: View {
    enum Mark { case none, done, down }

    /// Part remplie, de 0 à 1 : en rouge pour lancer une commande en maintenant.
    var fill = 0.0
    var fillColor = Palette.alerte
    var mark = Mark.none
    /// Une commande vient de partir : un triangle pâle tourne derrière l'icône.
    var ghost: Int?
    /// La part cyan du bord : le temps qui reste, ou un état en cours.
    var drain = 0.0
    var drainColor = Palette.cyan

    private static let side = 2 * (Hex.tile + Hex.mainLine)

    var body: some View {
        Canvas { context, size in
            let c = CGPoint(x: size.width / 2, y: size.height / 2)
            let r = Hex.tile
            let hex = Hex.outline(c, r)
            let thick = StrokeStyle(lineWidth: Hex.markLine, lineCap: .square, lineJoin: .miter)
            switch mark {
            case .done:
                context.fill(hex, with: .color(Palette.cyan))
                context.stroke(Hex.check(c, r), with: .color(Palette.noir), style: thick)
            case .down, .none:
                context.fill(hex, with: .color(Palette.noir))
                context.stroke(Hex.diagonals(c, r), with: .color(Palette.pavage), lineWidth: Hex.line)
                // Chaque triangle paraît au début de son tour : le dernier se voit avant la fin
                for k in 0..<Int(ceil(fill * 6)) { context.fill(Hex.slice(c, r, k), with: .color(fillColor)) }
                if let ghost { context.fill(Hex.slice(c, r, ghost), with: .color(.white.opacity(34 / 255))) }
                context.stroke(hex, with: .color(Palette.trait), lineWidth: Hex.mainLine)
                if mark == .none { context.stroke(Hex.cross(c, r), with: .color(Palette.trait), lineWidth: Hex.mainLine) }
                if drain > 0 {
                    // Une part entière garde son angle du haut
                    let left = drain >= 1 ? hex : hex.trimmedPath(from: 0, to: drain)
                    context.stroke(left, with: .color(drainColor), style: StrokeStyle(lineWidth: Hex.mainLine, lineCap: .square))
                }
            }
        }
        .frame(width: Self.side, height: Self.side)
        .accessibilityHidden(true)
    }
}

/// Le PC ne répond pas : l'éclair rouge dans la case vide. La toucher redemande au serveur.
struct OfflineHex: View {
    /// La demande est partie : le triangle pâle tourne.
    var checking = false
    var glitch = 0
    /// Change quand le PC ne répond toujours pas : l'éclair clignote une fois.
    var misses = 0

    var body: some View {
        ZStack {
            if checking {
                TimelineView(HexLoader.steps) { time in MainHex(mark: .down, ghost: HexLoader.step(time.date)) }
            } else {
                MainHex(mark: .down)
            }
            BigIcon(name: "power", tint: Palette.alerte, glitch: glitch)
                .keyframeAnimator(initialValue: 1.0, trigger: misses) { icon, ink in
                    icon.opacity(ink)
                } keyframes: { _ in
                    KeyframeTrack {
                        MoveKeyframe(0.0)
                        LinearKeyframe(0.0, duration: Timing.failureBlink)
                        MoveKeyframe(1.0)
                        // Une étape qui dure, pour finir visible : terminée par un simple saut, l'icône pouvait rester à 0
                        LinearKeyframe(1.0, duration: 0.01)
                    }
                }
        }
    }
}

/// Le chargeur : un triangle blanc qui tourne dans la case principale.
struct HexLoader: View {
    /// Le même pas partout : le triangle pâle de l'envoi continue sans saut dans le chargeur.
    static func step(_ date: Date) -> Int { count(date) % 6 }
    /// Les pas faits. La vue se redessine pile au changement : la marge évite un pas de retard.
    static func count(_ date: Date) -> Int { calm ? 0 : Int(date.timeIntervalSinceReferenceDate / Timing.loaderStep + 0.01) }
    static var steps: PeriodicTimelineSchedule { .periodic(from: .distantPast, by: calm ? 3600 : Timing.loaderStep) }

    var body: some View {
        TimelineView(Self.steps) { time in
            let step = Self.step(time.date)
            Canvas { context, size in
                let c = CGPoint(x: size.width / 2, y: size.height / 2)
                context.fill(Hex.slice(c, Hex.tile, step), with: .color(Palette.craie))
                context.stroke(Hex.outline(c, Hex.tile), with: .color(Palette.trait), lineWidth: Hex.mainLine)
                context.stroke(Hex.cross(c, Hex.tile), with: .color(Palette.trait), lineWidth: Hex.mainLine)
            }
        }
        .frame(width: 2 * (Hex.tile + Hex.mainLine), height: 2 * (Hex.tile + Hex.mainLine))
        .accessibilityLabel("Waiting")
    }
}
