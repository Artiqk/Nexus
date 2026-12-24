import SwiftUI

/// La page d'une routine : le téléphone joue ses étapes l'une après l'autre, chacune attend la fin de
/// la précédente (ui/RoutineActivity.java sur Android).
@MainActor @Observable
final class RoutineModel {

    enum Mark { case waiting, running, done, failed, skipped }
    /// Ce que porte la case du centre.
    enum Center { case icon, blank, loader, done }

    let agent: Agent
    private(set) var routine: Routine
    private(set) var marks: [Mark] = []
    private(set) var running = false
    private(set) var step = 0
    private(set) var startedAt = Date.now
    private(set) var center = Center.icon
    /// Pas la version que ce téléphone a enregistrée ou lancée : elle se tient, et la lancer l'accepte.
    private(set) var changed = false
    /// Le mot d'état est en rouge, et l'icône aussi après un échec.
    private(set) var failed = false
    private(set) var status = ""
    private(set) var hint = ""
    private(set) var inverted = false
    private(set) var holdStart: Date?
    private(set) var waveStart: Date?
    private(set) var tagGlitch = 0
    private(set) var iconGlitch = 0

    private var invertedAt = Date.distantPast
    /// Posé pour un toucher, pas pour un maintien, qui a pu lancer la routine avant de se lever.
    private var tapping = false
    private var stopSound: (() -> Void)?
    private var run: Task<Void, Never>?
    /// Change à chaque course : ce qui devait encore paraître pour la précédente ne vient plus.
    private var turn = 0

    init(_ agent: Agent, _ routine: Routine) {
        self.agent = agent
        self.routine = routine
        show(routine)
    }

    var held: Bool { changed || routine.isHeld }
    /// Le triangle pâle derrière l'icône, avant que le chargeur ne prenne la place.
    var ghost: Bool { running && center == .icon }
    private var verb: String { held ? "hold to run" : "tap to run" }
    private var count: String { Format.plural(routine.steps.count, "step").uppercased() }

    /// Les étapes telles qu'affichées. Changée ailleurs, la note a pu changer aussi : on montre la vraie
    /// valeur (sauf une sortie audio, un identifiant illisible).
    var steps: [Routine.Step] {
        !changed ? routine.steps : routine.steps.map { $0.cmdId == CommandIds.audioOutputSet ? $0 : Routine.Step(cmdId: $0.cmdId, parameters: $0.parameters) }
    }

    /// Le nom, les étapes au repos, et la consigne.
    func show(_ fresh: Routine) {
        turn += 1
        routine = fresh
        tagGlitch += 1
        changed = !Prefs.knowsRoutine(fresh)
        marks = fresh.steps.map { _ in .waiting }
        center = .icon
        if changed { rest("\\\\CHANGED OUTSIDE THIS PHONE", "check the steps · " + verb, true) }
        else { rest("\\\\READY · " + count, verb, false) }
    }

    private func rest(_ line: String, _ next: String, _ alert: Bool) {
        status = line
        hint = next
        failed = alert
    }

    /// Quitter la page arrête la suite ; une étape déjà partie va jusqu'au bout sur le PC.
    func close() {
        turn += 1
        run?.cancel()
        running = false
        endHold()
    }

    // MARK: - Toucher

    /// Le doigt se pose sur l'hexagone.
    func press() {
        guard !running else { return }
        if held { return startHold() }
        tapping = true
        guard !calm else { return }
        inverted = true
        invertedAt = .now
    }

    /// Le doigt se lève sur l'hexagone (tapped), ou en sort.
    func release(tapped: Bool) {
        let since = invertedAt
        if inverted {
            Task {
                // Un toucher très court se voit quand même
                try? await Task.sleep(for: .seconds(max(0, Timing.inverted - Date.now.timeIntervalSince(since))))
                if invertedAt == since { inverted = false }
            }
        }
        if holdStart != nil {
            Sfx.send()
            endHold()
        } else if tapped, tapping {
            Haptics.tap()
            start()
        }
        tapping = false
    }

    func startHold() {
        guard !running, holdStart == nil else { return }
        let start = Date.now
        holdStart = start
        stopSound = Sfx.hold()
        Task {
            try? await Task.sleep(for: .seconds(Timing.hold))
            guard holdStart == start else { return }
            // Le son va au bout : seul un maintien rompu le coupe
            stopSound = nil
            holdStart = nil
            Haptics.granted()
            self.start()
        }
    }

    private func endHold() {
        holdStart = nil
        stopSound?()
        stopSound = nil
    }

    // MARK: - La course

    func start() {
        guard !running, !routine.steps.isEmpty else { return }
        turn += 1
        let mine = turn
        Sfx.send()
        Prefs.keepRoutine(routine.id, routine)
        changed = false
        failed = false
        running = true
        marks = routine.steps.map { _ in .waiting }
        step = 0
        startedAt = .now
        center = .icon
        if Prefs.commandWave, !calm { waveStart = .now }
        later(Timing.loaderAfter, mine) { if self.running { self.center = .loader } }
        run = Task { await play() }
    }

    private func play() async {
        for i in routine.steps.indices {
            step = i
            marks[i] = .running
            let ok = await send(routine.steps[i])
            guard !Task.isCancelled, running else { return }
            marks[i] = ok ? .done : .failed
            if !ok, routine.stopOnFailure {
                for next in marks.indices.dropFirst(i + 1) { marks[next] = .skipped }
                return finish(stopped: true)
            }
            step = i + 1
            if routine.waitBetween, step < routine.steps.count {
                try? await Task.sleep(for: .seconds(Timing.waitBetween))
                guard !Task.isCancelled else { return }
            }
        }
        finish(stopped: false)
    }

    /// Une étape, jusqu'à sa fin. Faux si elle a échoué, avec la raison en bas de l'écran.
    private func send(_ step: Routine.Step) async -> Bool {
        do {
            guard Session.shared.catalogue?.command(step.cmdId) != nil else { throw ApiError(code: "UNKNOWN_COMMAND", message: "unknown command") }
            let command = try await Runner.run(agentId: agent.id, cmdId: step.cmdId, parameters: step.parameters)
            if command.isFailed, let why = command.errorMessage, !why.isEmpty { Router.shared.notify(why) }
            return !command.isFailed
        } catch let error as ApiError {
            if !Task.isCancelled, !Router.shared.handle(error, agent) { Router.shared.notify(error.message) }
        } catch {}
        return false
    }

    /// « step 2 / 4 · 30 % »
    var legend: String {
        let total = routine.steps.count
        let what = step < total ? routine.steps[step].note.isEmpty ? Session.shared.catalogue?.command(routine.steps[step].cmdId)?.tag ?? routine.steps[step].cmdId : routine.steps[step].note : ""
        return "step \(min(step + 1, total)) / \(total)" + (what.isEmpty ? "" : " · " + what)
    }

    var progress: Double { Double(step) / Double(max(1, routine.steps.count)) }

    private func finish(stopped: Bool) {
        turn += 1
        let mine = turn
        running = false
        let missed = marks.filter { $0 == .failed }.count
        guard missed > 0 else {
            Sfx.success()
            rest("\\\\DONE · " + count, verb + " again", false)
            center = .done
            return later(Timing.doneFlash, mine) { self.center = .icon }
        }
        Sfx.failure()
        rest(stopped ? "\\\\STOPPED AT STEP \(step + 1)" : "\\\\DONE · \(missed) FAILED", verb + " again", true)
        center = .icon
        iconGlitch += 1
        blink(4, Timing.failureBlinkFirst, mine)
    }

    /// L'icône rouge clignote deux fois, puis reste rouge jusqu'à la prochaine course.
    private func blink(_ left: Int, _ delay: Double, _ mine: Int) {
        guard left > 0 else { return }
        later(delay, mine) {
            self.center = self.center == .icon ? .blank : .icon
            self.blink(left - 1, Timing.failureBlink, mine)
        }
    }

    private func later(_ delay: Double, _ mine: Int, _ action: @escaping @MainActor () -> Void) {
        Task {
            try? await Task.sleep(for: .seconds(delay))
            if mine == turn { action() }
        }
    }
}

/// Ses étapes en haut, la case principale au centre, le losange EDIT dessous. Toucher la case lance la
/// routine ; si une étape se tient, on la maintient 0,5 s (glisser dehors annule).
struct RoutineScreen: View {
    @State private var model: RoutineModel
    @State private var pressed = false
    @GestureState private var touching = false
    @Environment(\.layout) private var layout

    private static let side: CGFloat = 20

    init(agent: Agent, routine: Routine) { _model = State(initialValue: RoutineModel(agent, routine)) }

    var body: some View {
        let c = layout.center
        ZStack(alignment: .topLeading) {
            HexBackdrop(origin: c).equatable()
            hex.position(c)
            VStack(spacing: 0) {
                AgentLine(title: model.agent.name, info: Format.status(model.agent), trouble: !model.agent.isOnline)
                PathTag(category: "Routines", name: Format.tagName(model.routine.name), p: 1, size: 26, glitch: model.tagGlitch).padding(.horizontal, Self.side)
                list.padding(EdgeInsets(top: 6, leading: Self.side, bottom: 12, trailing: Self.side))
            }
            .padding(.top, layout.insets.top)
            .frame(height: c.y - Hex.tile)
            if model.running { bar(c) } else { under.padding(.top, c.y + Hex.tile) }
            SendWave(origin: c, start: model.waveStart)
            // Tout l'écran passe en négatif sous le doigt
            if model.inverted { Rectangle().fill(Palette.craie).blendMode(.difference).allowsHitTesting(false).transition(.identity) }
        }
        .frame(width: layout.size.width, height: layout.size.height)
        .onDisappear { model.close() }
        .onChange(of: touching) { if !touching { end(tapped: false) } }
    }

    // MARK: - Les étapes

    private var list: some View {
        ScrollViewReader { scroll in
            ScrollView {
                VStack(spacing: 0) {
                    ForEach(Array(model.steps.enumerated()), id: \.offset) { i, step in
                        StepRow(number: i + 1, step: step, height: 26, mark: mark(i)).id(i)
                    }
                }
            }
            .scrollBounceBehavior(.basedOnSize)
            // La liste suit l'étape en cours
            .onChange(of: model.step) { withAnimation(calm ? nil : .easeOut(duration: 0.25)) { scroll.scrollTo(model.step, anchor: .center) } }
        }
        .frame(maxHeight: .infinity, alignment: .top)
    }

    /// La colonne de droite : la valeur au repos ; pendant et après la course, où en est l'étape.
    private func mark(_ i: Int) -> StepRow.Mark? {
        guard model.marks.indices.contains(i) else { return nil }
        let red = model.inverted ? Palette.alerteTexteInverse : Palette.alerteTexte
        switch model.marks[i] {
        case .running: return .init(text: "running", color: Palette.brume)
        case .done: return .init(text: "✓", color: model.inverted ? Palette.craie : Palette.cyan)
        case .failed: return .init(text: "✗ failed", color: red)
        case .skipped: return .init(text: "skipped", color: Palette.trait, dim: true)
        case .waiting: return model.running ? .init(text: "waiting", color: Palette.trait, dim: true) : nil
        }
    }

    // MARK: - La case du centre

    private var hex: some View {
        ZStack {
            TimelineView(.animation(paused: model.holdStart == nil && !model.ghost)) { time in
                MainHex(fill: model.holdStart.map { min(1, max(0, time.date.timeIntervalSince($0) / Timing.hold)) } ?? 0, fillColor: Palette.alerte,
                        mark: model.center == .done ? .done : .none, ghost: model.ghost ? HexLoader.step(time.date) : nil)
            }
            if model.center == .loader { HexLoader() }
            if model.center == .icon {
                BigIcon(name: "routine", tint: model.inverted ? Palette.craie : model.failed && !model.changed ? Palette.alerte : nil, glitch: model.iconGlitch)
            }
        }
        .contentShape(Rectangle())
        .gesture(
            DragGesture(minimumDistance: 0)
                .updating($touching) { _, on, _ in on = true }
                .onChanged { drag in
                    let inside = Self.inside(drag.location)
                    if drag.translation == .zero, !pressed, inside, !model.running {
                        pressed = true
                        model.press()
                    } else if !inside { end(tapped: false) }
                }
                .onEnded { end(tapped: Self.inside($0.location)) }
        )
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Run the routine")
        .accessibilityValue(model.running ? model.legend : model.status.replacingOccurrences(of: "\\", with: ""))
        .accessibilityAddTraits(.isButton)
        // Lecteur d'écran : une routine tenue passe quand même par le maintien
        .accessibilityAction { if model.held { model.startHold() } else { model.start() } }
    }

    private func end(tapped: Bool) {
        guard pressed else { return }
        pressed = false
        model.release(tapped: tapped)
    }

    private static func inside(_ point: CGPoint) -> Bool {
        let half = Hex.tile + Hex.mainLine, dx = abs(point.x - half), dy = abs(point.y - half)
        return dx <= Hex.tile * Hex.halfWidth && dy <= Hex.tile - dx * Hex.slope
    }

    // MARK: - Sous la pointe

    private var under: some View {
        VStack(spacing: 0) {
            DiamondButton(label: "EDIT") {
                Sfx.send()
                Router.shared.push(.routineEdit(model.agent, model.routine, onDone: { fresh in if let fresh { model.show(fresh) } }))
            }
            .accessibilityLabel("Edit the routine")
            TimelineView(.animation(paused: model.holdStart == nil)) { time in
                let red = model.inverted ? Palette.alerteTexteInverse : Palette.alerteTexte
                let part = model.holdStart.map { Int((min(1, max(0, time.date.timeIntervalSince($0) / Timing.hold)) * 100).rounded()) }
                VStack(spacing: 6) {
                    Text(verbatim: part.map { "> running \(model.routine.name.lowercased()) · \($0) %" } ?? model.status)
                        .font(Typeface.pixel(Typeface.sp(22)).font)
                        .foregroundStyle(part != nil || model.failed ? red : model.inverted ? Palette.craie : Palette.categorie)
                        .minimumScaleFactor(0.6)
                    Text(part == nil ? model.hint : "release to cancel")
                        .font(Typeface.mono(Typeface.sp(12)).font)
                        .foregroundStyle(part == nil ? Palette.craie : red)
                }
                .lineLimit(1)
            }
            .padding(EdgeInsets(top: 14, leading: Self.side, bottom: 0, trailing: Self.side))
        }
        .frame(width: layout.size.width)
    }

    /// Après 1 s : la barre, au milieu de la place qui reste.
    @ViewBuilder
    private func bar(_ c: CGPoint) -> some View {
        if model.center == .loader {
            TimerBar(title: "RUNNING...", caption: model.legend, since: model.startedAt, progress: model.progress)
                .padding(.horizontal, Self.side)
                .frame(width: layout.size.width)
                .position(x: c.x, y: (c.y + Hex.tile + layout.size.height - layout.insets.bottom) / 2)
                .allowsHitTesting(false)
        }
    }
}
