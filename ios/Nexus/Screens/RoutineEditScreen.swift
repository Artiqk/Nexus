import SwiftUI

/// L'éditeur d'une routine : son nom, ses étapes, deux options, et le losange SAVE. Toucher une étape
/// la choisit : UP, DOWN et REMOVE paraissent. DELETE rend le losange rouge, à tenir 0,5 s. Rien ne
/// part avant SAVE : quitter avec des changements prévient d'abord (ui/RoutineEditActivity.java).
struct RoutineEditScreen: View {
    let agent: Agent
    /// La routine telle qu'elle est sur le serveur.
    let kept: Routine
    let onDone: (Routine?) -> Void

    private static let side: CGFloat = 20
    /// Le nom montré tant que la routine n'en a pas.
    private static let unnamed = "NEW"

    @State private var routine: Routine
    /// Ce qu'on a prévenu qui serait perdu.
    @State private var warned: String?
    /// L'étape choisie.
    @State private var chosen: Int?
    @State private var deleting = false
    @State private var busy = false
    @State private var line = (text: "", alert: false)
    @State private var holdStart: Date?
    @State private var stopSound: (() -> Void)?
    @FocusState private var typing: Bool
    @Environment(\.layout) private var layout

    init(agent: Agent, routine: Routine, onDone: @escaping (Routine?) -> Void) {
        self.agent = agent
        kept = routine
        self.onDone = onDone
        _routine = State(initialValue: routine)
    }

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: CGPoint(x: layout.center.x, y: SaveZone.top(layout) - Hex.tile)).equatable()
            VStack(spacing: 0) {
                AgentLine(title: agent.name, info: Format.status(agent), trouble: !agent.isOnline)
                HStack(spacing: 12) {
                    PathTag(category: "Routines", name: kept.name.isEmpty ? Self.unnamed : Format.tagName(kept.name), p: 1, size: 26)
                    CloseHex {
                        Sfx.send()
                        Router.shared.back()
                    }
                }
                .padding(.horizontal, Self.side)
                HStack(spacing: 6) {
                    ToolTag(name: "ADD STEP", icon: "plus_circled") { addStep() }
                        .opacity(routine.steps.count < Routine.stepsMax ? 1 : 0)
                        .disabled(routine.steps.count >= Routine.stepsMax)
                    if kept.id > 0 { ToolTag(name: "DELETE", icon: "trash", color: Palette.alerteSurBlanc) { armDelete() } } else { Color.clear.frame(height: 1) }
                    Color.clear.frame(height: 1)
                }
                .padding(EdgeInsets(top: 8, leading: Self.side, bottom: 8, trailing: Self.side))
                form
                if let chosen {
                    HStack(spacing: 6) {
                        ToolTag(name: "↑ UP") { move(chosen, -1) }
                        ToolTag(name: "↓ DOWN") { move(chosen, 1) }
                        ToolTag(name: "REMOVE", icon: "trash") { remove(chosen) }
                    }
                    .padding(EdgeInsets(top: 8, leading: Self.side, bottom: 0, trailing: Self.side))
                }
                ActionZone(line: line.text, alert: line.alert, holdStart: holdStart, holding: "hold to delete · " + kept.name, hint: hint) {
                    if deleting {
                        HoldDiamond(label: "DELETE", busy: busy || holdStart != nil, onStart: { startHold() }, onEnd: { endHold() }).accessibilityLabel("Hold to delete")
                    } else {
                        DiamondButton(label: "SAVE", busy: busy) { save() }.accessibilityLabel("Save")
                    }
                }
            }
            .padding(.top, layout.insets.top)
            .padding(.bottom, layout.insets.bottom)
            .frame(width: layout.size.width, height: layout.size.height)
        }
        .onAppear { Router.shared.onBack { stays() } }
        .onDisappear { stopSound?() }
    }

    // MARK: - Le nom, les étapes, les options

    private var form: some View {
        ScrollViewReader { scroll in
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    Tag(name: "NAME")
                    TextField("", text: $routine.name, prompt: Text(verbatim: "Movie, Leaving, Night…").foregroundStyle(Palette.brume))
                        .focused($typing)
                        .submitLabel(.done)
                        .onChange(of: routine.name) { if routine.name.count > Routine.nameMax { routine.name = String(routine.name.prefix(Routine.nameMax)) } }
                        .modifier(FilesScreen.FieldLook(focused: typing))
                        .accessibilityIdentifier("routine name")
                    Tag(name: "STEPS").padding(.top, 14)
                    ForEach(Array(routine.steps.enumerated()), id: \.element.id) { i, step in
                        Button {
                            guard !busy else { return }
                            Sfx.send()
                            choose(chosen == i ? nil : i)
                        } label: { StepRow(number: i + 1, step: step, height: 36, onLight: chosen == i) }
                        .buttonStyle(Still())
                        .accessibilityAddTraits(chosen == i ? .isSelected : [])
                    }
                    Tag(name: "OPTIONS").padding(.top, 14)
                    Group {
                        HexCheck(label: "STOP AT THE FIRST FAILURE", isOn: routine.stopOnFailure) { routine.stopOnFailure.toggle() }
                        HexCheck(label: "WAIT 2 S BETWEEN STEPS", isOn: routine.waitBetween) { routine.waitBetween.toggle() }
                    }
                    // La marge de la case à cocher, rattrapée pour l'aligner sur les étiquettes
                    .padding(.leading, -12)
                }
                .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 12, trailing: Self.side))
            }
            .scrollBounceBehavior(.basedOnSize)
            .scrollDismissesKeyboard(.interactively)
            // UP, DOWN et REMOVE prennent de la place : l'étape choisie reste en vue
            .onChange(of: chosen) { if let chosen { scroll.scrollTo(routine.steps[chosen].id) } }
        }
        .frame(maxHeight: .infinity)
    }

    private var hint: String {
        if holdStart != nil { return "slide off or let go to cancel" }
        if deleting { return "hold to delete this routine" }
        if let chosen, routine.steps.indices.contains(chosen) { return "step \(chosen + 1) · " + StepRow.label(routine.steps[chosen]).lowercased() }
        return routine.steps.isEmpty ? "add at least one step" : "tap a step to move or remove it"
    }

    /// Une autre étape choisie, ou aucune : le losange redevient SAVE.
    private func choose(_ step: Int?) {
        chosen = step
        deleting = false
        line = ("", false)
    }

    private func move(_ from: Int, _ by: Int) {
        let to = from + by
        guard !busy, routine.steps.indices.contains(to) else { return }
        Sfx.send()
        routine.steps.swapAt(from, to)
        choose(to)
    }

    private func remove(_ step: Int) {
        guard !busy else { return }
        Sfx.send()
        choose(nil)
        routine.steps.remove(at: step)
    }

    private func addStep() {
        guard !busy else { return }
        Sfx.send()
        typing = false
        let name = routine.name.trimmingCharacters(in: .whitespaces)
        Router.shared.push(.routineStep(agent, title: name.isEmpty ? Self.unnamed : name, onAdd: { step in
            routine.steps.append(step)
            choose(nil)
        }))
    }

    // MARK: - Quitter, enregistrer

    /// Des changements non enregistrés : on prévient, et quitter une seconde fois les abandonne.
    private func stays() -> Bool {
        if busy { return true }
        let now = routine.fingerprint
        guard now != kept.fingerprint, now != warned else { return false }
        warned = now
        typing = false
        line = ("> not saved · close again to drop the changes", true)
        return true
    }

    private func save() {
        guard !busy, let api = Session.shared.api else { return }
        routine.name = routine.name.trimmingCharacters(in: .whitespaces)
        if routine.name.isEmpty { return Router.shared.notify("Give the routine a name.") }
        if routine.steps.isEmpty { return Router.shared.notify("Add at least one step.") }
        busy = true
        typing = false
        Sfx.send()
        let sent = routine
        Task {
            do {
                let json = sent.id > 0 ? try await api.put(Routine.path + "/\(sent.id)", sent.json) : try await api.post(Routine.path, sent.json)
                let saved = Routine(json)
                Sfx.success()
                // Ce qui a été envoyé, pas ce que le serveur dit avoir gardé
                Prefs.keepRoutine(saved.id, sent)
                onDone(saved)
                Router.shared.close()
            } catch { refused(error) }
        }
    }

    private func refused(_ error: Error) {
        busy = false
        guard let error = error as? ApiError, !Router.shared.handleRevoked(error) else { return }
        Sfx.failure()
        Router.shared.notify(error.message)
    }

    // MARK: - Supprimer

    /// Le losange devient DELETE, rouge et tenu ; toucher encore l'étiquette rend SAVE.
    private func armDelete() {
        guard !busy else { return }
        Sfx.send()
        typing = false
        let arm = !deleting
        choose(nil)
        deleting = arm
    }

    private func startHold() {
        guard !busy, holdStart == nil else { return }
        let start = Date.now
        holdStart = start
        line = ("", false)
        Haptics.tap()
        stopSound = Sfx.hold()
        Task {
            try? await Task.sleep(for: .seconds(Timing.hold))
            guard holdStart == start else { return }
            // Le son va au bout : seul un maintien rompu le coupe
            stopSound = nil
            holdStart = nil
            Haptics.granted()
            await delete()
        }
    }

    private func endHold() {
        guard holdStart != nil else { return }
        holdStart = nil
        stopSound?()
        stopSound = nil
        choose(nil)
        line = ("> delete cancelled", false)
    }

    private func delete() async {
        guard let api = Session.shared.api else { return }
        busy = true
        do {
            _ = try await api.delete(Routine.path + "/\(kept.id)")
            Sfx.success()
            onDone(nil)
            // L'éditeur d'une routine enregistrée s'ouvre toujours depuis sa page
            Router.shared.closeTwo()
        } catch {
            choose(nil)
            refused(error)
        }
    }
}
