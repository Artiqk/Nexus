import Foundation

/// SETTINGS › Menu layout : trois colonnes, des cases autour de l'icône de la catégorie, ou une
/// ligne par commande. Dans l'ordre du rail.
enum MenuLayout: Int { case grid, core, strips }

/// Les mesures d'une page du menu et la place de ses cases, depuis le coin de la page.
struct MenuGrid: Equatable {
    static let columns = 3
    private static let side: CGFloat = 8
    /// STRIPS : la marge, le côté du carré de l'icône.
    static let stripSide: CGFloat = 20
    static let square: CGFloat = 68
    /// CORE : la demi-largeur d'une grande case, d'un sommet à l'autre.
    private static let half = Hex.tile * Hex.halfWidth
    /// CORE : les six sommets de la grande case depuis son centre, dans le sens des aiguilles d'une montre.
    private static let ring: [CGPoint] = [
        CGPoint(x: 0, y: -Hex.tile), CGPoint(x: half, y: -Hex.tile / 2), CGPoint(x: half, y: Hex.tile / 2),
        CGPoint(x: 0, y: Hex.tile), CGPoint(x: -half, y: Hex.tile / 2), CGPoint(x: -half, y: -Hex.tile / 2),
    ]
    /// CORE : les sommets pris quand il y a moins de six cases, pour qu'elles se répartissent.
    private static let few: [[Int]] = [[], [0], [5, 1], [0, 2, 4], [5, 1, 2, 4], [0, 1, 2, 4, 5]]

    /// CORE : au plus autant de cases tournent ; les autres restent dessous.
    private static let belt = 8

    let layout: MenuLayout
    /// Celle de l'écran.
    let width: CGFloat
    let column: CGFloat
    let radius: CGFloat
    let row: CGFloat
    var icon: CGFloat { layout == .strips ? 48 : min(48, radius * 0.9) }

    init(_ width: CGFloat, _ layout: MenuLayout) {
        self.layout = layout
        self.width = width
        switch layout {
        case .grid:
            // Une demi-case du pavage par colonne quand l'écran le permet : les colonnes de gauche et
            // de droite tombent alors au centre des grandes cases.
            column = min((width - 2 * Self.side) / CGFloat(Self.columns), Self.half)
            radius = min((column - 22) / 3.0.squareRoot(), 54)
            row = 2 * radius + 44
        case .core:
            column = Self.half
            radius = 47
            row = 2 * radius + 27
        case .strips:
            column = width - 2 * Self.stripSide
            radius = Self.square / 2
            row = Self.square + 8
        }
    }

    /// CORE : le centre de la grande case.
    var core: CGPoint { CGPoint(x: width / 2, y: Hex.tile + radius) }

    /// Le centre de l'hexagone, ou du carré, de la case numéro at.
    func center(_ at: Int, of count: Int) -> CGPoint {
        switch layout {
        case .grid:
            let left = (width - CGFloat(Self.columns) * column) / 2
            return CGPoint(x: left + (CGFloat(at % Self.columns) + 0.5) * column, y: radius + CGFloat(at / Self.columns) * row)
        case .core:
            if at < Self.belt { return turned(Double(at), of: count) }
            // Les suivantes descendent sur le pavage : au milieu, à gauche, à droite
            let more = at - Self.ring.count, place = more % 3
            let x: CGFloat = place == 0 ? -Self.half : place == 1 ? Self.half : 0
            let y: CGFloat = (place == 2 ? 2 : 1.5) + CGFloat(more / 3)
            return CGPoint(x: core.x + x, y: core.y + y * Hex.tile)
        case .strips: return CGPoint(x: Self.stripSide + radius, y: radius + CGFloat(at) * row)
        }
    }

    /// CORE : le chemin des cases qui tournent, et l'arrêt de chacune. La septième et la huitième
    /// l'allongent par le bas.
    private static func path(_ count: Int) -> (nodes: [CGPoint], stops: [Int]) {
        if count <= ring.count { return (ring, count < few.count ? few[count] : Array(0..<ring.count)) }
        let left = CGPoint(x: -half, y: 1.5 * Hex.tile), right = CGPoint(x: half, y: 1.5 * Hex.tile)
        var nodes = ring
        nodes.insert(left, at: 4)
        if count > 7 { nodes.insert(right, at: 3) }
        return (nodes, Array(0..<nodes.count))
    }

    /// CORE : la place u du chemin, même entre deux arrêts ; au bout, le chemin recommence.
    func turned(_ u: Double, of count: Int) -> CGPoint {
        let (nodes, stops) = Self.path(count)
        guard !stops.isEmpty else { return core }
        let turns = Double(stops.count), place = u - (u / turns).rounded(.down) * turns
        let i = min(stops.count - 1, Int(place)), next = stops[(i + 1) % stops.count]
        let along = Double(stops[i]) + Double(next > stops[i] ? next - stops[i] : next + nodes.count - stops[i]) * (place - Double(i))
        let node = Int(along), part = CGFloat(along - Double(node))
        let a = nodes[node % nodes.count], b = nodes[(node + 1) % nodes.count]
        return CGPoint(x: core.x + a.x + (b.x - a.x) * part, y: core.y + a.y + (b.y - a.y) * part)
    }

    /// CORE : combien de cases tournent.
    func turning(_ count: Int) -> Int { layout == .core ? min(count, Self.belt) : 0 }

    /// CORE : de combien d'arrêts l'anneau tourne quand le doigt, en point, avance de move. Près du
    /// centre, un petit geste ne l'emballe pas.
    func turn(_ point: CGPoint, _ move: CGPoint, of count: Int) -> Double {
        let x = point.x - core.x, y = point.y - core.y
        let reach = max(hypot(x, y), Hex.tile / 2)
        return Double((x * move.y - y * move.x) / (reach * reach)) / (2 * .pi) * Double(turning(count))
    }

    /// CORE : le doigt est sur l'anneau, ou sur une case accrochée dessous.
    func onRing(_ point: CGPoint, of count: Int) -> Bool {
        hypot(point.x - core.x, point.y - core.y) < Hex.tile + radius || (0..<turning(count)).contains { distance($0, count, point) < Hex.tile / 2 }
    }

    /// Le coin de la case.
    func origin(_ at: Int, of count: Int) -> CGPoint {
        let center = self.center(at, of: count)
        return CGPoint(x: layout == .strips ? Self.stripSide : center.x - column / 2, y: center.y - radius)
    }

    func height(_ count: Int) -> CGFloat {
        let last = (0..<count).map { origin($0, of: count).y + row }.max() ?? 0
        return layout == .core ? max(last, core.y + Hex.tile) : last
    }

    /// Le rang de la place la plus proche d'un point ; dans une grille, même au-delà de la dernière case.
    func slot(_ point: CGPoint, of count: Int) -> Int {
        let line = max(0, Int(((point.y - radius) / row).rounded()))
        switch layout {
        case .grid:
            let left = (width - CGFloat(Self.columns) * column) / 2
            return line * Self.columns + min(Self.columns - 1, max(0, Int((point.x - left) / column)))
        case .core: return (0..<count).min { distance($0, count, point) < distance($1, count, point) } ?? 0
        case .strips: return line
        }
    }

    /// Le doigt est sur la case : dans CORE, il peut aussi être sur l'icône du milieu.
    func holds(_ at: Int, of count: Int, _ point: CGPoint) -> Bool { layout != .core || distance(at, count, point) < Hex.tile / 2 }

    private func distance(_ at: Int, _ count: Int, _ point: CGPoint) -> CGFloat {
        let center = self.center(at, of: count)
        return hypot(center.x - point.x, center.y - point.y)
    }

    /// De combien descendre une page dont le haut est en top, pour qu'elle tombe sur le pavage.
    func shift(_ top: CGFloat, _ center: CGFloat) -> CGFloat {
        switch layout {
        case .grid: return HexMenu.rowShift(top + radius, center, Hex.tile)
        case .core:
            // Au centre de l'écran ; sinon un sommet plus bas, s'il n'est pas trop loin. À 8 points près, l'écart sous le titre suffit
            let natural = top + core.y
            let steps = max(0, ((natural - 8 - center) / Hex.tile).rounded(.up))
            let shift = center + steps * Hex.tile - natural
            return steps > 0 && shift > 0.6 * Hex.tile ? 0 : shift
        case .strips: return 0
        }
    }
}

/// STRIPS : ce que fait chaque commande, sous son nom. Une commande inconnue n'a que son nom.
enum MenuNotes {
    static let all = [
        "shutdown": "now or with a timer", "restart": "now or with a timer", "sleep": "now or with a timer",
        "lock": "back to the sign-in screen", "jammer": "cover every screen", "agent_update": "a new agent version",
        "network_devices": "who is on the network", "ping": "is a host there", "traceroute": "the way to a host",
        "port_scan": "open ports of the PC", "cipher": "talk to the person at the PC",
        "media_previous": "previous track", "media_play_pause": "play or pause", "media_next": "next track",
        "mute": "sound on or off", "volume_set": "set the level", "audio_output_set": "speakers or headset",
        "profile": "gauges, processes, logs", "process_list": "what runs on the PC", "eavesdrop": "the microphone, live",
        "clipboard_set": "read it or replace it", "file_list": "browse, get, send", "shell": "cmd or powershell",
        "screenshot": "one screen or all", "launch_app": "any app of the PC",
        "message_box": "a message on the screen", "open_url": "open a link on the PC", "screamer": "a face and a scream",
    ]
}
