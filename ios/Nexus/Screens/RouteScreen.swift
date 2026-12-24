import SwiftUI

/// Les relais jusqu'à un hôte, et ce qu'on en dit.
struct HopTable {
    struct Hop: Identifiable {
        let id: Int
        let number: Int
        /// nil : il n'a pas répondu.
        let address: String?
        let ms: Int
    }

    let hops: [Hop]
    let slowest: Int
    /// Le plus gros saut d'un relais au suivant.
    let jump: Int?

    init(_ json: Json) {
        hops = json.list("hops").enumerated().map { i, hop in
            Hop(id: i, number: hop.int("hop") ?? i + 1, address: hop.text("address").flatMap { $0.isEmpty ? nil : $0 }, ms: hop.int("ms") ?? 0)
        }
        var slowest = 0, biggest = 0, previous = 0, jump: Int?
        for hop in hops where hop.address != nil {
            slowest = max(slowest, hop.ms)
            if hop.ms - previous > biggest {
                biggest = hop.ms - previous
                jump = hop.id
            }
            previous = hop.ms
        }
        self.slowest = slowest
        self.jump = hops.count > 1 ? jump : nil
    }
}

/// TRACEROUTE (ui/TraceActivity.java sur Android) : un relais par ligne avec son temps et une barre. Le
/// plus gros saut est en rouge ; un relais qui ne répond pas affiche « * ».
struct RouteScreen: View {
    let agent: Agent
    let host: String
    let reached: Bool
    let table: HopTable
    @State private var chosen: Int?
    @Environment(\.layout) private var layout

    private static let side: CGFloat = 20

    init(agent: Agent, command: Command) {
        self.agent = agent
        let json = command.object ?? [:]
        host = json.text("host") ?? command.parameters.text("host") ?? ""
        reached = json.bool("reached") ?? true
        table = HopTable(json)
    }

    private var info: String {
        let last = table.hops.last.flatMap { $0.address == nil ? nil : "\($0.ms) ms" }
        return [Format.plural(table.hops.count, "hop"), last, host].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
    }

    var body: some View {
        VStack(spacing: 0) {
            PageHead(agent: agent, cmdId: CommandIds.traceroute, info: info)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    cells("HOP", "ADDRESS", "MS", 11, [Palette.brume, Palette.brume, Palette.brume])
                    Rule()
                    ForEach(table.hops) { row($0) }
                    if !reached {
                        Text(verbatim: "> \(host) did not answer at the end").font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.alerteTexte).padding(.top, 12)
                    }
                }
                .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 16, trailing: Self.side))
            }
            if let hop = table.hops.first(where: { $0.id == chosen }) {
                FactsBlock(facts: [Fact(key: "HOP", value: "\(hop.number)"), Fact(key: "ADDRESS", value: hop.address ?? "did not answer")]
                    + (hop.address == nil ? [] : [Fact(key: "TIME", value: "\(hop.ms) ms")]))
                    .padding(EdgeInsets(top: 8, leading: Self.side, bottom: 16, trailing: Self.side))
            }
        }
        .padding(.top, layout.insets.top)
        .padding(.bottom, layout.insets.bottom)
        .frame(width: layout.size.width, height: layout.size.height)
        .background(Palette.noir)
    }

    private func row(_ hop: HopTable.Hop) -> some View {
        let on = chosen == hop.id, red = table.jump == hop.id, ok = hop.address != nil
        let inks = on ? [Palette.noir, Palette.noir, Palette.noir] : [Palette.brume, ok ? Palette.craie : Palette.brume, red ? Palette.alerteTexte : ok ? Palette.craie : Palette.brume]
        return Button {
            Sfx.send()
            chosen = on ? nil : hop.id
        } label: {
            VStack(alignment: .leading, spacing: 0) {
                cells("\(hop.number)", hop.address ?? "*", ok ? "\(hop.ms)" : "—", 13, inks).background(on ? Palette.craie : .clear)
                if ok, table.slowest > 0 {
                    // Le temps, à l'échelle du relais le plus lent
                    let full = layout.size.width - 2 * Self.side - 8
                    Rectangle().fill(red ? Palette.alerte : Palette.craie)
                        .frame(width: full * CGFloat(hop.ms) / CGFloat(table.slowest), height: 3)
                        .padding(EdgeInsets(top: 0, leading: 8, bottom: 4, trailing: 0))
                }
                Rule()
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(Still())
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private func cells(_ number: String, _ address: String, _ ms: String, _ size: CGFloat, _ inks: [Color]) -> some View {
        HStack(spacing: 0) {
            Text(number).foregroundStyle(inks[0]).frame(width: 46, alignment: .leading)
            Text(verbatim: address).foregroundStyle(inks[1]).frame(maxWidth: .infinity, alignment: .leading)
            Text(ms).foregroundStyle(inks[2]).frame(width: 60, alignment: .leading)
        }
        .font(Typeface.mono(Typeface.sp(size)).font)
        .lineLimit(1)
        .padding(.horizontal, 8)
        .padding(.vertical, 9)
    }
}
