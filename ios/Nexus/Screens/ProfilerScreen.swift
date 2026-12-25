import SwiftUI

/// Le direct du PROFILER : processeur, mémoire, réseau et température, une mesure live_stats par
/// seconde, l'une après l'autre et seulement tant que la page est devant.
@MainActor @Observable
final class ProfilerModel {
    let agent: Agent
    /// Le nombre de cœurs, lu dans le profil, pour le détail de la jauge CPU.
    private let cores: Int
    private(set) var cpu = LiveMeter.Series("CPU")
    private(set) var ram = LiveMeter.Series("RAM")
    private(set) var net = LiveMeter.Series("NET")
    private(set) var temp = LiveMeter.Series("TEMP")
    private(set) var beat = 0
    private(set) var note: (text: String, alert: Bool) = ("> connecting", false)

    init(_ agent: Agent, _ profile: Json) {
        self.agent = agent
        cores = profile.object("system")?.int("cores") ?? 0
    }

    func live() async {
        // Agent trop ancien : pas de mesures en direct, le profil reste
        guard agent.commands.contains(CommandIds.liveStats) else { return note = ("> live stats are not shared by this PC (update its agent)", true) }
        while !Task.isCancelled {
            let at = Date.now
            do {
                show(try await Runner.result(agent, CommandIds.liveStats, [:]).json)
                note = ("> sampled in \(Int(-at.timeIntervalSinceNow * 1000)) ms", false)
                beat += 1
            } catch let refusal as Runner.Refusal {
                note = ("> " + refusal.why, true)
            } catch { return }
            try? await Task.sleep(for: .seconds(max(Timing.liveStatsMin, Timing.liveStats + at.timeIntervalSinceNow)))
        }
    }

    private func show(_ json: Json) {
        let cores = json.int("cores") ?? cores
        let load = json.double("cpu_percent")
        cpu.set(.init(level: load.map { $0 / 100 }, value: load.map { "\(Int($0.rounded()))%" } ?? "--", detail: cores > 0 ? "\(cores) cores" : "load"))

        if let used = json.double("ram_used_mb"), let total = json.double("ram_total_mb"), used >= 0, total > 0 {
            ram.set(.init(level: used / total, value: "\(Int((used * 100 / total).rounded()))%", detail: String(format: "%.1f / %.0f GB", used / 1024, total / 1024)))
        } else { ram.set(.init(detail: "memory")) }

        let rx = json.double("net_rx_kbps") ?? 0, tx = json.double("net_tx_kbps") ?? 0
        // Échelle logarithmique, pleine à 100 Mbit/s : quelques kbit/s restent visibles
        net.set(.init(level: min(1, log10(1 + rx + tx) / log10(1 + 100_000)), value: Self.rate(rx + tx), detail: String(format: "↓%.1f ↑%.1f", rx / 1000, tx / 1000)))

        // De 20 °C (vide) à 100 °C (pleine)
        if let c = json.double("cpu_temp_c") {
            temp.set(.init(level: max(0, min(1, (c - 20) / 80)), value: "\(Int(c.rounded()))°C", detail: "hottest zone"))
        } else { temp.set(.init(value: "N/A", detail: "not reported")) }
    }

    static func rate(_ kbps: Double) -> String { String(format: kbps >= 1000 ? "%.1f Mb/s" : "%.0f kb/s", kbps >= 1000 ? kbps / 1000 : kbps) }
}

/// PROFILER (ui/ProfileActivity.java sur Android) : \\LIVE, les jauges puis tout le profil du PC en trois
/// blocs ; \\PROCESSES, les programmes ouverts ; \\LOGS, la chronologie des 7 derniers jours.
struct ProfilerScreen: View {
    private enum Page: String { case live, processes, logs }

    private let sections: [Profile.Section]
    @State private var model: ProfilerModel
    @State private var log: EventLogModel
    @State private var processes: ProcessesModel
    @State private var page = Page.live
    @State private var position = RailPosition()
    @Environment(\.layout) private var layout
    @Environment(\.front) private var front

    private static let side: CGFloat = 20

    init(agent: Agent, command: Command) {
        let profile = command.object ?? [:]
        sections = Profile.sections(agent, profile)
        _model = State(initialValue: ProfilerModel(agent, profile))
        _log = State(initialValue: EventLogModel(agent))
        _processes = State(initialValue: ProcessesModel(agent))
    }

    private var pages: [Page] { model.agent.commands.contains(CommandIds.processList) ? [.live, .processes, .logs] : [.live, .logs] }

    private var choice: Binding<Int> { Binding(get: { pages.firstIndex(of: page) ?? 0 }, set: { page = pages[$0] }) }

    private var info: String? {
        switch page {
        case .live: nil
        case .processes: processes.running.map { "\($0) running" }
        case .logs: "last 7 days"
        }
    }

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: layout.center).equatable()
            VStack(spacing: 0) {
                PageHead(agent: model.agent, cmdId: CommandIds.profile, info: info)
                RailSwitch(caption: "Page", labels: pages.map { "\\\\" + $0.rawValue.uppercased() },
                           choice: choice, width: layout.size.width - 2 * Self.side, showsCaption: false, follows: position)
                RailPager(count: pages.count, choice: choice, position: position, locked: processes.holdStart != nil) { i in
                    switch pages[i] {
                    case .live: column { live }
                    case .processes: ProcessesPage(model: processes)
                    case .logs: column { EventLogView(model: log) }
                    }
                }
            }
            .padding(.top, layout.insets.top)
            .frame(width: layout.size.width, height: layout.size.height)
        }
        // Une seule page interroge le PC à la fois
        .task(id: front ? page : nil) {
            guard front else { return }
            if page == .processes { await processes.live() } else { await model.live() }
        }
        .onClose { processes.close() }
        // \\LOGS se lit à sa première ouverture
        .onChange(of: page) {
            processes.close()
            if page == .logs { log.load() }
        }
    }

    private func column(@ViewBuilder _ content: () -> some View) -> some View {
        ScrollView {
            content()
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(EdgeInsets(top: 4, leading: Self.side, bottom: 32 + layout.insets.bottom, trailing: Self.side))
        }
    }

    private var live: some View {
        VStack(alignment: .leading, spacing: 0) {
            BlockTag(name: "Live") {
                BeatDot(size: 8, dim: 0.2, duration: Timing.cursorBlink, beat: model.beat).padding(.leading, 14).padding(.trailing, 8)
                Text("1 s").font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.alerteTexte)
            }
            Group {
                LiveMeter(state: model.cpu)
                LiveMeter(state: model.ram)
                LiveMeter(state: model.net)
                LiveMeter(state: model.temp)
            }
            .padding(.top, 8)
            .padding(.bottom, 6)
            Text(verbatim: model.note.text)
                .font(Typeface.mono(Typeface.sp(12)).font)
                .foregroundStyle(model.note.alert ? Palette.alerteTexte : Palette.brume)
                .padding(.top, 4)
            ForEach(sections, id: \.title) { section in
                BlockTag(name: section.title) {}
                Facts(facts: section.facts)
            }
        }
    }
}

/// La fiche du PC, en trois blocs, avec un niveau de menace pour rire (ui/Profiler.java sur Android).
enum Profile {
    struct Section {
        let title: String
        let facts: [Fact]
    }

    static func sections(_ agent: Agent, _ profile: Json) -> [Section] {
        let system = profile.object("system") ?? [:], session = profile.object("session") ?? [:], network = profile.object("network") ?? [:]

        let used = system.int("memory_used_percent")
        var ram = system.double("memory_gb").map { ($0 == $0.rounded() ? String(Int($0)) : String(format: "%.1f", $0)) + " GB" } ?? "unknown"
        if let used { ram += " · \(used) % used" }
        var about = [
            Fact(key: "HOST", value: text(system, "hostname")),
            Fact(key: "OS", value: text(system, "os")),
            Fact(key: "CPU", value: text(system, "cpu")),
        ]
        if let cores = system.int("cores") { about.append(Fact(key: "CORES", value: "\(cores)")) }
        about.append(Fact(key: "RAM", value: ram, alert: (used ?? 0) >= 90))
        about.append(Fact(key: "AGENT", value: agent.version.flatMap { $0.isEmpty ? nil : $0 } ?? "unknown"))

        let idle = session.int("idle_seconds"), uptime = session.int("uptime_seconds")
        let threat = agent.isOnline ? threat(cores: system.int("cores") ?? 0, idle: idle ?? -1, uptime: uptime ?? -1, memory: used ?? -1) : "DORMANT · offline"

        var card = text(network, "interface")
        if let speed = network.int("speed_mbps") { card += " · \(speed) Mbit/s" }

        return [
            Section(title: "SYSTEM", facts: about),
            Section(title: "SESSION", facts: [
                Fact(key: "USER", value: text(session, "user") + (session.text("domain").map { " @ " + $0 } ?? "")),
                Fact(key: "STATE", value: session.bool("locked").map { $0 ? "locked" : "unlocked" } ?? "unknown"),
                Fact(key: "IDLE", value: idle.map { $0 < 60 ? "active now" : Format.span($0) } ?? "unknown"),
                Fact(key: "UPTIME", value: uptime.map(Format.span) ?? "unknown"),
                Fact(key: "THREAT LEVEL", value: threat, alert: threat.hasPrefix("HIGH") || threat.hasPrefix("CRITICAL")),
            ]),
            Section(title: "NETWORK", facts: [
                Fact(key: "IP", value: text(network, "ipv4")),
                Fact(key: "MAC", value: text(network, "mac")),
                Fact(key: "GATEWAY", value: text(network, "gateway")),
                Fact(key: "DNS", value: text(network, "dns")),
                Fact(key: "CARD", value: card),
            ]),
        ]
    }

    /// Pour rire : déduit d'indices sans importance.
    static func threat(cores: Int, idle: Int, uptime: Int, memory: Int) -> String {
        let day = 86_400
        if uptime > 14 * day { return "CRITICAL · never reboots (\(uptime / day) days)" }
        if memory >= 85 { return "HIGH · hoards RAM like a dragon" }
        if uptime > 3 * day { return "ELEVATED · \(uptime / day) days without a reboot" }
        if idle > 3600 { return "LOW · nobody home" }
        if cores >= 16 { return "MODERATE · suspiciously powerful" }
        return "MINIMAL · behaves itself"
    }

    private static func text(_ json: Json, _ key: String) -> String { json.text(key).flatMap { $0.isEmpty ? nil : $0 } ?? "unknown" }
}
