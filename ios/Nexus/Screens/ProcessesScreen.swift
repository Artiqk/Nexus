import SwiftUI

/// PROCESSES : les programmes ouverts sur le PC, regroupés par nom, triés par processeur ou par
/// mémoire (ui/ProcessesActivity.java sur Android). La liste se relit toute seule, sauf sur FREEZE.
@MainActor @Observable
final class ProcessesModel {

    enum Sort { case cpu, ram }

    struct Program: Identifiable, Equatable {
        let name: String
        let count: Int
        let cpu: Double
        let ram: Double
        let path: String
        /// Faux pour Windows et ses services : grisés, ils ne se choisissent pas.
        let killable: Bool
        var id: String { name }

        init(_ json: Json) {
            name = json.text("name") ?? ""
            count = max(1, json.int("count") ?? 1)
            cpu = json.double("cpu_percent") ?? 0
            ram = json.double("ram_mb") ?? 0
            path = json.text("path") ?? ""
            killable = json.bool("killable") ?? false
        }

        /// « chrome.exe ×14 », ou le nom seul pour une copie unique.
        var label: String { count > 1 ? "\(name) ×\(count)" : name }
        var memory: String { ram >= 1024 ? String(format: "%.1f GB", ram / 1024) : String(format: "%.0f MB", ram) }
    }

    static let holdHint = "hold " + Format.tenths(Timing.hold)

    let agent: Agent
    private var programs: [Program] = []
    /// Ce que le tableau montre, dans l'ordre choisi.
    private(set) var rows: [Program] = []
    /// Les lignes qui changent de rang, et de combien elles montent.
    private(set) var climbs: [String: Int] = [:]
    private(set) var running: Int?
    private(set) var sort = Sort.cpu
    /// Vrai : du plus gros au plus petit.
    private(set) var descending = true
    private(set) var userOnly = Prefs.userProgramsOnly
    private(set) var frozen = false
    /// La dernière relecture a échoué : la liste affichée n'est plus à jour.
    private(set) var stale = false
    /// Le programme choisi, par son nom.
    private(set) var selected: String?
    /// Une lecture demandée, pas la relecture en direct : la barre paraît après 1 s.
    private(set) var loadingSince: Date?
    private(set) var note: (text: String, alert: Bool) = ("", false)

    // KILL
    private(set) var holdStart: Date?
    private(set) var killing = false
    private(set) var barSince: Date?
    private(set) var status: (text: String, alert: Bool) = ("", false)
    private(set) var hint = ""

    private var listing = false
    private var started = false
    private var stopSound: (() -> Void)?
    private var moves = 0

    init(_ agent: Agent) { self.agent = agent }

    var chosen: Program? { selected.flatMap { name in rows.first { $0.name == name } } }
    var canKill: Bool { agent.commands.contains(CommandIds.processKill) }

    /// La page paraît, sur ce que la commande a déjà lu.
    func start(_ listed: Command) {
        guard !started else { return }
        started = true
        if let result = listed.object { show(result) }
    }

    func close() {
        holdStart = nil
        stopSound?()
    }

    // MARK: - La liste

    /// Relue tant que la page est devant, sans bruit, et jamais pendant un KILL.
    func live() async {
        while !Task.isCancelled {
            guard (try? await Task.sleep(for: .seconds(Timing.programs))) != nil else { return }
            if !frozen, !killing, holdStart == nil { await load(quiet: true) }
        }
    }

    private func load(quiet: Bool) async {
        if listing { return }
        listing = true
        if !quiet {
            note = ("", false)
            loadingSince = .now
        }
        defer {
            listing = false
            loadingSince = nil
        }
        do {
            let json = try await Runner.result(agent, CommandIds.processList, [:]).json
            stale = false
            // Un KILL tenu depuis : la liste ne bouge pas sous le doigt
            if quiet, killing || holdStart != nil { return }
            show(json)
        } catch let refusal as Runner.Refusal {
            stale = true
            if quiet { return }
            Sfx.failure()
            note = ("> cannot list the programs\n> " + refusal.why, true)
        } catch {}
    }

    private func show(_ json: Json) {
        programs = json.list("processes").map(Program.init)
        running = programs.reduce(0) { $0 + $1.count }
        note = (programs.isEmpty ? "> nothing is running" : "", false)
        arrange()
    }

    /// Le tableau, dans l'ordre choisi ; le programme choisi le reste s'il est encore là.
    private func arrange() {
        let before = Dictionary(rows.enumerated().map { ($0.element.name, $0.offset) }) { first, _ in first }
        rows = programs.filter { !userOnly || $0.killable }.sorted { a, b in
            let x = sort == .cpu ? a.cpu : a.ram, y = sort == .cpu ? b.cpu : b.ram
            return x == y ? a.name.lowercased() < b.name.lowercased() : descending ? x > y : x < y
        }
        if chosen?.killable != true { selected = nil }
        offer()
        guard !calm else { return }
        climbs = Dictionary(rows.enumerated().compactMap { at, row in before[row.name].flatMap { $0 == at ? nil : (row.name, $0 - at) } }) { first, _ in first }
        moves += 1
        let mine = moves
        Task {
            try? await Task.sleep(for: .seconds(Timing.rowMove))
            if mine == moves { climbs = [:] }
        }
    }

    /// Une autre colonne : du plus gros au plus petit ; la même : l'ordre s'inverse.
    func sort(by value: Sort) {
        if holdStart != nil { return }
        Sfx.send()
        descending = sort != value || !descending
        sort = value
        arrange()
    }

    func toggleUserOnly() {
        if killing || holdStart != nil { return }
        Sfx.send()
        userOnly.toggle()
        Prefs.userProgramsOnly = userOnly
        arrange()
    }

    /// FREEZE : les lignes restent en place pour qu'on les lise.
    func toggleFrozen() {
        Sfx.send()
        frozen.toggle()
        if !frozen { Task { await load(quiet: true) } }
    }

    func choose(_ program: Program) {
        if killing || holdStart != nil { return }
        Sfx.send()
        selected = selected == program.name ? nil : program.name
        offer()
    }

    /// Le losange pour le programme choisi.
    private func offer() {
        if killing || holdStart != nil { return }
        barSince = nil
        status = ("", false)
        hint = selected == nil ? "" : canKill ? Self.holdHint : "this PC cannot close programs yet · update its agent"
    }

    // MARK: - KILL : tenu 0,5 s

    func startHold() {
        guard let chosen, !killing, holdStart == nil else { return }
        let start = Date.now
        holdStart = start
        barSince = start
        status = ("", false)
        hint = "slide off or let go to cancel"
        Haptics.tap()
        stopSound = Sfx.hold()
        Task {
            try? await Task.sleep(for: .seconds(Timing.hold))
            guard holdStart == start else { return }
            // Le son va au bout : seul un maintien rompu le coupe
            stopSound = nil
            holdStart = nil
            Haptics.granted()
            await kill(chosen)
        }
    }

    func endHold() {
        guard holdStart != nil else { return }
        holdStart = nil
        stopSound?()
        stopSound = nil
        barSince = nil
        status = ("> kill cancelled", false)
        hint = Self.holdHint
    }

    private func kill(_ program: Program) async {
        killing = true
        hint = ""
        let key = Session.shared.catalogue?.command(CommandIds.processKill)?.parameters.first?.name ?? "name"
        do {
            let json = try await Runner.result(agent, CommandIds.processKill, [key: program.name]).json
            killing = false
            Sfx.success()
            let killed = json.int("killed") ?? 1, left = json.int("remaining") ?? 0
            Router.shared.notify("\(json.text("name") ?? program.name) closed · \(killed) \(killed == 1 ? "copy" : "copies")" + (left > 0 ? " · \(left) still running" : ""))
            selected = nil
            offer()
            await load(quiet: false)
        } catch let refusal as Runner.Refusal {
            killing = false
            Sfx.failure()
            barSince = nil
            status = ("> failed · " + refusal.why, true)
            hint = Self.holdHint
        } catch { killing = false }
    }
}

struct ProcessesScreen: View {
    let listed: Command
    @State private var model: ProcessesModel
    @Environment(\.layout) private var layout
    @Environment(\.front) private var front

    private static let side: CGFloat = 20

    init(agent: Agent, listed: Command) {
        self.listed = listed
        _model = State(initialValue: ProcessesModel(agent))
    }

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: layout.center).equatable()
            VStack(spacing: 0) {
                PageHead(agent: model.agent, cmdId: CommandIds.processList, info: model.running.map { "\($0) running" }, closes: true)
                Group {
                    filter
                    head
                }
                .padding(.horizontal, Self.side)
                list
                if let since = model.loadingSince { LoadBar(cmdId: CommandIds.processList, target: model.agent.name, since: since).padding(EdgeInsets(top: 8, leading: Self.side, bottom: 0, trailing: Self.side)) }
                if let program = model.chosen { facts(program) }
                KillZone(model: model)
            }
            .padding(.top, layout.insets.top)
            .padding(.bottom, layout.insets.bottom)
            .frame(width: layout.size.width, height: layout.size.height)
        }
        .onAppear { model.start(listed) }
        .onDisappear { model.close() }
        .task(id: front) { if front { await model.live() } }
    }

    /// USER PROGRAMS ONLY à gauche ; à droite FREEZE et le témoin LIVE.
    private var filter: some View {
        HStack(spacing: 10) {
            HexCheck(label: "USER PROGRAMS ONLY", isOn: model.userOnly) { model.toggleUserOnly() }
            Spacer(minLength: 0)
            Button { model.toggleFrozen() } label: {
                Text(verbatim: model.frozen ? "\\\\RESUME" : "\\\\FREEZE").modifier(TagStyle(size: 14)).contentShape(Rectangle().inset(by: -10))
            }
            .buttonStyle(Still())
            .accessibilityLabel(model.frozen ? "Resume live refresh" : "Freeze the list")
            Text(model.frozen ? "■ FROZEN" : model.stale ? "■ STALE" : "● LIVE")
                .font(Typeface.mono(Typeface.sp(11)).font)
                .foregroundStyle(model.frozen ? Palette.brume : model.stale ? Palette.alerteTexte : Palette.cyan)
        }
        .padding(.top, 4)
    }

    /// Le haut du tableau : NAME, puis CPU et RAM, qui trient d'un toucher.
    private var head: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Text("NAME").foregroundStyle(Palette.brume).frame(maxWidth: .infinity, alignment: .leading)
                column("CPU", .cpu)
                column("RAM", .ram)
            }
            .font(Typeface.mono(Typeface.sp(11)).font)
            .padding(8)
            Rule()
        }
    }

    private func column(_ name: String, _ sort: ProcessesModel.Sort) -> some View {
        let on = model.sort == sort
        return Button { model.sort(by: sort) } label: {
            Text(name + (on ? model.descending ? " ▼" : " ▲" : ""))
                .foregroundStyle(on ? Palette.craie : Palette.brume)
                .frame(width: ProgramRow.column, alignment: .leading)
                .contentShape(Rectangle().inset(by: -10))
        }
        .buttonStyle(Still())
        .accessibilityLabel("Sort by " + name)
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private var list: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(model.rows) { program in
                    let climb = model.climbs[program.name]
                    let on = model.selected == program.name
                    Button { model.choose(program) } label: { ProgramRow(program: program, isChosen: on, moves: climb != nil) }
                        .buttonStyle(Still())
                        .disabled(!program.killable)
                        .accessibilityAddTraits(on ? .isSelected : [])
                        // Celles qui montent passent par-dessus, la choisie au-dessus de toutes
                        .zIndex(climb == nil ? 0 : on ? .infinity : Double(max(0, climb ?? 0)))
                        .transition(.identity)
                }
                if !model.note.text.isEmpty {
                    Text(verbatim: model.note.text)
                        .font(Typeface.mono(Typeface.sp(12)).font)
                        .foregroundStyle(model.note.alert ? Palette.alerteTexte : Palette.brume)
                        .padding(.top, 12)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .animation(calm ? nil : Timing.inOut(Timing.rowMove), value: model.rows.map(\.name))
            .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 16, trailing: Self.side))
        }
        .frame(maxHeight: .infinity)
    }

    private func facts(_ program: ProcessesModel.Program) -> some View {
        FactsBlock(facts: [
            .init(key: "NAME", value: program.name),
            .init(key: "COPIES", value: "\(program.count)"),
            .init(key: "CPU", value: String(format: "%.1f %%", program.cpu)),
            .init(key: "RAM", value: program.memory),
            .init(key: "PATH", value: program.path.isEmpty ? "unknown" : program.path, isPath: true),
        ])
        .padding(EdgeInsets(top: 8, leading: Self.side, bottom: 0, trailing: Self.side))
    }
}

/// Une ligne : le nom et ses copies, le processeur, la mémoire. Choisie, elle s'inverse.
private struct ProgramRow: View {
    static let column: CGFloat = 70

    let program: ProcessesModel.Program
    let isChosen: Bool
    /// Un fond le temps du trajet : les textes qui se croisent restent lisibles.
    let moves: Bool

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                Text(verbatim: program.label).frame(maxWidth: .infinity, alignment: .leading)
                Text(String(format: "%.1f%%", program.cpu)).frame(width: Self.column, alignment: .leading)
                Text(program.memory).frame(width: Self.column, alignment: .leading)
            }
            .font(Typeface.mono(Typeface.sp(13)).font)
            .foregroundStyle(isChosen ? Palette.noir : program.killable ? Palette.craie : Palette.trait)
            .lineLimit(1)
            .padding(.horizontal, 8)
            .padding(.vertical, 9)
            .background(isChosen ? Palette.craie : moves ? Palette.noir : .clear)
            .contentShape(Rectangle())
            Rule()
        }
        .accessibilityElement(children: .combine)
    }
}

/// Une ligne d'état, la barre qui se remplit en rouge, KILL et sa légende. Tout garde sa place, même caché.
private struct KillZone: View {
    let model: ProcessesModel

    var body: some View {
        let small = Typeface.mono(Typeface.sp(12))
        let line = small.uiFont.lineHeight
        VStack(spacing: 0) {
            Text(verbatim: model.status.text)
                .foregroundStyle(model.status.alert ? Palette.alerteTexte : Palette.craie)
                .lineLimit(1)
                .truncationMode(.middle)
                .frame(maxWidth: .infinity, alignment: .leading)
                .frame(height: line)
            TimelineView(.animation(paused: model.holdStart == nil)) { time in
                TimerBar(caption: "hold to kill · " + (model.chosen?.label ?? ""), since: model.barSince ?? .now,
                         progress: model.holdStart.map { min(1, max(0, time.date.timeIntervalSince($0) / Timing.hold)) } ?? 1, color: Palette.alerte)
            }
            .opacity(model.barSince == nil ? 0 : 1)
            .padding(.top, 6)
            HoldDiamond(label: "KILL", busy: model.holdStart != nil || model.killing, onStart: { model.startHold() }, onEnd: { model.endHold() })
                .accessibilityLabel("Kill " + (model.chosen?.name ?? ""))
                .opacity(model.chosen != nil && model.canKill ? 1 : 0)
                .allowsHitTesting(model.chosen != nil && model.canKill)
                .padding(.top, 14)
            Text(model.hint)
                .foregroundStyle(Palette.brume)
                .multilineTextAlignment(.center)
                .frame(height: ceil(2 * line), alignment: .top)
                .padding(.top, 8)
        }
        .font(small.font)
        .padding(EdgeInsets(top: 0, leading: 20, bottom: 14, trailing: 20))
        .opacity(model.chosen == nil ? 0 : 1)
        .accessibilityHidden(model.chosen == nil)
    }
}
