import SwiftUI

/// SMAP (ui/PortsActivity.java sur Android) : le nombre de ports ouverts dans l'hexagone principal, et
/// dessous une bande par port. Ceux qu'on attaque souvent sont en tête, en rouge.
struct PortsScreen: View {

    struct Port: Identifiable {
        let id: Int
        let number: Int
        let proto: String
        let program: String

        var isExposed: Bool { Port.exposed.contains(number) }
        /// En un mot, à droite de la bande.
        var short: String { Port.names[number]?.short ?? "" }
        var known: String { Port.names[number]?.long ?? "not a common port" }

        /// Ceux qu'on attaque souvent : à ne pas laisser ouverts sans raison.
        static let exposed: Set = [21, 23, 135, 139, 445, 3389, 5900]
        /// Les noms usuels des ports courants sous Windows.
        static let names: [Int: (short: String, long: String)] = [
            21: ("FTP", "FTP"), 22: ("SSH", "SSH"), 23: ("TELNET", "Telnet"), 53: ("DNS", "DNS"), 80: ("HTTP", "Web (HTTP)"),
            135: ("RPC", "Windows RPC"), 137: ("NETBIOS", "NetBIOS names"), 138: ("NETBIOS", "NetBIOS datagrams"), 139: ("NETBIOS", "NetBIOS sessions"),
            443: ("HTTPS", "Web (HTTPS)"), 445: ("SMB", "File sharing (SMB)"), 1900: ("SSDP", "Device discovery (SSDP)"), 3389: ("RDP", "Remote Desktop"),
            5353: ("MDNS", "Local names (mDNS)"), 5357: ("WSD", "Network discovery (WSD)"), 5900: ("VNC", "Screen sharing (VNC)"),
            7680: ("UPDATE", "Windows Update sharing"), 8080: ("HTTP", "Web (alternate)"),
        ]

        /// Les exposés d'abord ; chaque groupe garde l'ordre des numéros.
        static func list(_ json: Json) -> [Port] {
            let ports = json.list("open").enumerated().map { i, port in
                Port(id: i, number: port.int("port") ?? 0, proto: (port.text("protocol") ?? "").uppercased(), program: port.text("process").flatMap { $0.isEmpty ? nil : $0 } ?? "unknown")
            }
            return ports.filter(\.isExposed) + ports.filter { !$0.isExposed }
        }
    }

    let agent: Agent
    let took: Int
    let ports: [Port]
    @State private var chosen: Int?
    @Environment(\.layout) private var layout

    /// Le rayon et la moitié du trait.
    private static let reach = Hex.tile + Hex.mainLine / 2

    init(agent: Agent, command: Command) {
        self.agent = agent
        took = command.took
        ports = Port.list(command.object ?? [:])
    }

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: layout.center).equatable()
            VStack(spacing: 0) {
                PageHead(agent: agent, cmdId: CommandIds.portScan, info: Format.duration(took))
                ResultBody(reach: Self.reach) { grid, _ in
                    VerdictHex(count: ports.count, risky: ports.count(where: \.isExposed), scale: grid.fit).position(x: grid.x, y: grid.above(Self.reach * grid.fit))
                } block: { _ in
                    ResultList {
                        if ports.isEmpty { ResultNote(text: "> no open port") }
                        ForEach(Array(ports.enumerated()), id: \.element.id) { i, port in
                            // Un peu d'air entre les deux groupes
                            strip(port).padding(.top, i > 0 && !port.isExposed && ports[i - 1].isExposed ? 6 : 0)
                        }
                    }
                }
            }
            .padding(.top, layout.insets.top)
            .padding(.bottom, layout.insets.bottom)
            .frame(width: layout.size.width, height: layout.size.height)
        }
    }

    private func strip(_ port: Port) -> some View {
        var facts = [Fact(key: "PROTOCOL", value: port.proto), Fact(key: "KNOWN AS", value: port.known)]
        if port.isExposed { facts.append(Fact(key: "NOTE", value: "commonly attacked · keep it closed if unused", alert: true)) }
        return ResultStrip(text: port.program, side: port.short, sideColor: port.isExposed ? Palette.alerteTexte : Palette.brume, isChosen: chosen == port.id, facts: facts,
                           edge: port.isExposed ? Palette.alerte : Palette.craie) { chosen = chosen == port.id ? nil : port.id } key: {
            Text(verbatim: "\(port.number)")
                .font(Typeface.pixel(Typeface.sp(24)).font)
                .foregroundStyle(port.isExposed ? Palette.craie : Palette.noir)
                .frame(width: 72)
                .frame(maxHeight: .infinity)
                .background(port.isExposed ? Palette.alerte : Palette.craie)
        }
    }
}

/// Le résultat en un chiffre, dans l'hexagone principal : « 14 / PORTS OPEN ». La part rouge du bord est
/// celle des ports souvent attaqués.
private struct VerdictHex: View {
    let count: Int
    let risky: Int
    let scale: CGFloat

    var body: some View {
        let word = count == 1 ? "PORT OPEN" : "PORTS OPEN", note = risky == 0 ? "" : "\(risky) often attacked"
        Canvas { context, size in
            let c = CGPoint(x: size.width / 2, y: size.height / 2), r = Hex.tile * scale
            let hex = Hex.outline(c, r)
            context.fill(hex, with: .color(Palette.noir))
            // La croix du fond, en sourdine : le chiffre passe devant
            context.stroke(Hex.cross(c, r), with: .color(Palette.acier), lineWidth: Hex.mainLine)
            context.stroke(hex, with: .color(Palette.trait), lineWidth: Hex.mainLine)
            if risky > 0 {
                let part = risky == count ? hex : hex.trimmedPath(from: 0, to: Double(risky) / Double(count))
                context.stroke(part, with: .color(Palette.alerte), lineWidth: Hex.mainLine)
            }
            func write(_ text: String, _ font: Font, _ color: Color, baseline: CGFloat) {
                let line = context.resolve(Text(text).font(font).foregroundStyle(color))
                let box = line.measure(in: size)
                context.draw(line, in: CGRect(x: c.x - box.width / 2, y: c.y + baseline * scale - line.firstBaseline(in: box), width: box.width, height: box.height))
            }
            write("\(count)", Typeface.pixel(120 * scale).font, Palette.craie, baseline: 22)
            write(word, Typeface.pixel(24 * scale).font, Palette.craie, baseline: 48)
            write(note, Typeface.mono(11).font, Palette.alerteTexte, baseline: 66)
        }
        .frame(width: 2 * (Hex.tile + Hex.mainLine) * scale, height: 2 * (Hex.tile + Hex.mainLine) * scale)
        .accessibilityElement()
        .accessibilityLabel("\(count) \(word)" + (note.isEmpty ? "" : ", " + note))
    }
}
