import SwiftUI

/// La carte des PC, posée sur le pavage : le serveur sur la case du centre de l'écran, chaque PC
/// sur une case voisine. Les trajets suivent les lignes du pavage et des paquets y passent (gris
/// au repos, cyan quand une commande tourne). Serveur injoignable : le serveur seul, en rouge.
struct AgentMap: View {
    let agents: [Agent]
    let reachable: Bool
    let serverLine: String
    let onAgent: (Agent) -> Void
    let onServer: () -> Void

    @Environment(\.layout) private var layout
    @Environment(\.front) private var front
    /// La case touchée reste blanche un instant avant d'ouvrir sa page.
    @State private var picked: String?

    private static let labelRoom: CGFloat = 56
    /// Un paquet va du serveur au PC en 2,4 s ; deux fois plus vite quand une commande tourne.
    private static let packet = 2.4
    private static let server = "server"

    /// Le rayon des hexagones de la carte, le même que celui des cases du menu.
    static func radius(_ width: CGFloat) -> CGFloat {
        let column = min(width / 3, Hex.tile * Hex.halfWidth)
        return min((column - 22) / 3.0.squareRoot(), 54)
    }

    var body: some View {
        let r = Self.radius(layout.size.width)
        GeometryReader { geo in
            // Tout se compte depuis le centre de l'écran, comme le pavage
            let c = CGPoint(x: layout.center.x, y: layout.center.y - geo.frame(in: .global).minY)
            let rows = (agents.count + 1) / 2
            // Au-delà de quatre PC, la carte descend et défile
            let bottom = agents.count > 4 ? c.y + CGFloat(2 * rows - 3) * 1.5 * Hex.tile + r + Self.labelRoom : 0
            ScrollView {
                ZStack {
                    if reachable {
                        routes(c, r)
                        ForEach(Array(agents.enumerated()), id: \.element.id) { i, agent in node(agent, Self.slot(c, i), r) }
                    }
                    HexNode(icon: reachable ? "server" : "server_red", name: "SERVER", state: serverLine, r: r,
                            edge: reachable ? Palette.trait : Palette.alerte, ink: reachable ? Palette.brume : Palette.alerteTexte,
                            picked: picked == Self.server) { pick(Self.server, onServer) }
                        .accessibilityIdentifier("server-node")
                        .position(c)
                    if reachable && agents.isEmpty {
                        Text("no PC yet · pair an agent from the dashboard").font(Typeface.mono(12).font).foregroundStyle(Palette.brume)
                            .position(x: c.x, y: c.y + r + Self.labelRoom + 10)
                    }
                }
                .frame(width: geo.size.width, height: max(geo.size.height, bottom))
            }
            .scrollBounceBehavior(.basedOnSize)
            .scrollIndicators(.hidden)
        }
        .onChange(of: front) { if front { picked = nil } }
    }

    private func node(_ agent: Agent, _ p: CGPoint, _ r: CGFloat) -> some View {
        let busy = Self.busy(agent), update = !busy && agent.update != nil
        let state = busy ? "\(agent.activeCommands) running"
            : update ? "update " + (agent.update ?? "")
            : agent.isOnline ? agent.latencyMs.map(Format.latency) ?? "online"
            : "seen " + Format.agoRounded(agent.lastSeen)
        return HexNode(icon: agent.isOnline ? "computer" : "computer_off", name: Format.tagName(agent.name), state: state, r: r,
                       edge: busy ? Palette.cyan : update ? Palette.craie : agent.isOnline ? Palette.trait : Palette.obliques,
                       ink: busy ? Palette.cyan : update ? Palette.craie : agent.isOnline ? Palette.brume : Palette.alerteTexte,
                       ghost: !agent.isOnline, badge: agent.update != nil, picked: picked == agent.id) { pick(agent.id) { onAgent(agent) } }
            .accessibilityHint("Opens the unlock screen")
            .position(p)
    }

    private func pick(_ id: String, _ open: @escaping () -> Void) {
        guard picked == nil else { return }
        picked = id
        Haptics.tap()
        Task {
            if !calm { try? await Task.sleep(for: .seconds(Timing.menuPicked)) }
            // Le volet laisse la carte visible : la case se relâche
            if id == Self.server { picked = nil }
            open()
        }
    }

    /// Les quatre voisines du centre (haut gauche, haut droite, bas gauche, bas droite), puis des rangs plus bas.
    static func slot(_ c: CGPoint, _ i: Int) -> CGPoint {
        let row = i < 2 ? -1 : 2 * (i / 2) - 1
        return CGPoint(x: c.x + (i % 2 == 0 ? -1 : 1) * Hex.tile * Hex.halfWidth, y: c.y + CGFloat(row) * 1.5 * Hex.tile)
    }

    /// Du serveur au PC sur les lignes du pavage, sans passer sur les étiquettes.
    /// shortcut: au-delà de quatre PC, la descente traverse les PC du dessus ; à revoir avec Android.
    private static func route(_ c: CGPoint, _ p: CGPoint) -> [CGPoint] {
        [c, p.y < c.y ? CGPoint(x: c.x, y: c.y - Hex.tile) : CGPoint(x: p.x, y: c.y + Hex.tile / 2), p]
    }

    private func routes(_ c: CGPoint, _ r: CGFloat) -> some View {
        ZStack {
            Canvas { context, _ in
                for (i, agent) in agents.enumerated() {
                    context.stroke(Path { $0.addLines(Self.route(c, Self.slot(c, i))) },
                                   with: .color(Self.busy(agent) ? Palette.cyan : agent.isOnline ? Palette.trait : Palette.acier),
                                   style: StrokeStyle(lineWidth: 2, dash: [2, 6]))
                }
            }
            if !calm {
                Packets(routes: agents.enumerated().flatMap { i, agent -> [Packets.Route] in
                    let busy = Self.busy(agent), period = busy ? Self.packet / 2 : Self.packet
                    return (0..<(!agent.isOnline ? 0 : busy ? 2 : 1)).map { k in
                        Packets.Route(points: Self.between(Self.route(c, Self.slot(c, i)), r), color: busy ? Palette.cyan : Palette.brume,
                                      period: period, ahead: Double(k) * period / 2 + Double(i) * period / 3)
                    }
                })
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    private static func busy(_ agent: Agent) -> Bool { agent.isOnline && agent.activeCommands > 0 }

    /// Le trajet entre les bords des deux hexagones.
    private static func between(_ points: [CGPoint], _ r: CGFloat) -> [CGPoint] {
        func toward(_ a: CGPoint, _ b: CGPoint) -> CGPoint {
            let part = r / hypot(b.x - a.x, b.y - a.y)
            return CGPoint(x: a.x + (b.x - a.x) * part, y: a.y + (b.y - a.y) * part)
        }
        return [toward(points[0], points[1]), points[1], toward(points[2], points[1])]
    }
}

/// Un hexagone de la carte, son icône, son étiquette aussi large que lui et sa ligne d'état.
private struct HexNode: View {
    let icon: String
    let name: String
    let state: String
    let r: CGFloat
    let edge: Color
    let ink: Color
    var ghost = false
    /// Une version de l'agent attend : l'icône d'UPDATE, noire sur un carré blanc.
    var badge = false
    let picked: Bool
    let action: () -> Void

    private static var tag: Typeface { Typeface.pixel(13) }

    var body: some View {
        let width = 2 * r * Hex.halfWidth
        let label = "\\\\" + name
        Button(action: action) { Color.clear.contentShape(HexShape()) }
            .buttonStyle(Node(icon: icon, r: r, edge: edge, ghost: ghost, picked: picked))
            .frame(width: width, height: 2 * r)
            .overlay {
                if badge {
                    PixelIcon(name: "update", size: 16, tint: Palette.noir).frame(width: 24, height: 24).background(Palette.craie)
                        .position(x: width - 7, y: r / 2 - 7).allowsHitTesting(false)
                }
            }
            .overlay(alignment: .topLeading) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(label).font(Self.tag.font).foregroundStyle(Palette.noir).lineLimit(1)
                        .padding(.leading, 4)
                        .padding(.trailing, 6)
                        .padding(.vertical, 2)
                        .frame(width: max(width, min(Self.tag.width(label) + 10 + Slab.smallBars, width + 16)) - Slab.smallBars, alignment: .leading)
                        .modifier(Slab(small: true))
                    Text(state).font(Typeface.mono(12).font).foregroundStyle(ink).fixedSize().frame(width: width)
                }
                .offset(y: 2 * r + 8)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("\(name), \(state)")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction(.default, action)
    }

    private struct Node: ButtonStyle {
        let icon: String
        let r: CGFloat
        let edge: Color
        let ghost: Bool
        let picked: Bool

        func makeBody(configuration: Configuration) -> some View {
            let on = picked || configuration.isPressed
            ZStack {
                HexShape().fill(on ? Palette.craie : Palette.noir)
                HexShape().stroke(on ? Palette.craie : edge, style: StrokeStyle(lineWidth: Hex.line, dash: ghost ? [5, 5] : []))
                PixelIcon(name: icon, size: min(48, r * 0.9), onLight: on).opacity(ghost ? 90 / 255 : 1)
                configuration.label
            }
        }
    }
}
