import SwiftUI

/// ADD STEP : les commandes qu'une routine sait jouer, par catégorie. Celles qui demandent une valeur
/// ouvrent sa page à la place des choix ; retour ramène aux choix, puis à l'éditeur
/// (ui/RoutineStepActivity.java sur Android).
struct RoutineStepScreen: View {
    let agent: Agent
    let title: String
    let onAdd: (Routine.Step) -> Void

    private static let side: CGFloat = 20
    private static let columns = 3

    /// Une case : une commande, avec son application déjà choisie s'il y a lieu.
    private struct Choice: Identifiable {
        let def: Catalogue.Command
        let label: String
        var app: String?
        var id: String { def.id + "." + (app ?? "") }
    }

    private struct Output: Identifiable {
        let id: String
        let name: String
    }

    /// La commande dont on demande la valeur, et le paramètre à remplir.
    @State private var asked: (def: Catalogue.Command, parameter: Catalogue.Parameter)?
    @State private var level = 30
    @State private var text = ""
    @State private var outputs: [Output] = []
    @State private var output: String?
    @State private var note = (text: "", alert: false)
    /// Où en était la liste des choix, pour y revenir.
    @State private var position = ScrollPosition(edge: .top)
    @FocusState private var typing: Bool
    @Environment(\.layout) private var layout

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: asked == nil ? layout.center : CGPoint(x: layout.center.x, y: SaveZone.top(layout) - Hex.tile)).equatable()
            VStack(spacing: 0) {
                AgentLine(title: agent.name, info: Format.status(agent), trouble: !agent.isOnline)
                PathTag(category: asked == nil ? title : "ADD_STEP", name: asked?.def.tag ?? "ADD_STEP", p: 1, size: 26).padding(.horizontal, Self.side)
                ZStack(alignment: .top) {
                    choices.opacity(asked == nil ? 1 : 0).allowsHitTesting(asked == nil).accessibilityHidden(asked != nil)
                    if let asked {
                        ScrollView { value(asked.parameter).padding(.horizontal, Self.side) }.scrollBounceBehavior(.basedOnSize)
                    }
                }
                .frame(maxHeight: .infinity)
                if let asked {
                    let ready = asked.parameter.kind != .audioDevice || output != nil
                    ActionZone(hint: ready ? "tap to add it to the routine" : "pick the output") {
                        if ready { DiamondButton(label: "ADD") { add(asked.def, asked.parameter) }.accessibilityLabel("Add") }
                    }
                }
            }
            .padding(.top, layout.insets.top)
            .padding(.bottom, layout.insets.bottom)
            .frame(width: layout.size.width, height: layout.size.height)
        }
        .onBack {
            guard asked != nil else { return false }
            typing = false
            asked = nil
            return true
        }
        .task(id: asked?.def.id) { if asked?.parameter.kind == .audioDevice { await readOutputs() } }
    }

    // MARK: - Les choix

    private var groups: [(category: Catalogue.Category, choices: [Choice])] {
        guard let catalogue = Session.shared.catalogue else { return [] }
        return catalogue.categories.compactMap { category in
            let choices = catalogue.commands
                .filter { $0.category == category.id && $0.routine && !$0.planned && agent.commands.contains($0.id) }
                .flatMap { def in def.id == CommandIds.launchApp && !Card.listsApps(catalogue, agent) ? agent.apps.map { Choice(def: def, label: $0.name, app: $0.id) } : [Choice(def: def, label: def.tag)] }
            return choices.isEmpty ? nil : (category, choices)
        }
    }

    private var choices: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                ForEach(groups, id: \.category.id) { group in
                    Tag(name: group.category.label).padding(.top, 16)
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 0, alignment: .top), count: Self.columns), spacing: 0) {
                        ForEach(group.choices) { choice in
                            Button {
                                pick(choice)
                            } label: { ChoiceCell(icon: choice.def.icon, label: choice.label) }
                            .buttonStyle(Still())
                            .accessibilityLabel(choice.label)
                        }
                    }
                }
                Text("only commands that need no result page\n(no scans, Files, Processes…)")
                    .font(Typeface.mono(Typeface.sp(12)).font)
                    .foregroundStyle(Palette.brume)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 32)
            }
            .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 24, trailing: Self.side))
        }
        .scrollPosition($position)
    }

    /// Rendue tout de suite, ou après sa valeur.
    private func pick(_ choice: Choice) {
        if let app = choice.app { return done(choice.def, [choice.def.parameter(.app)?.name ?? "app_id": app], choice.label) }
        // LAUNCH, sans application déjà choisie : sa liste s'ouvre par-dessus, et le choix ferme les deux pages
        if let input = choice.def.parameter(.app) {
            return Router.shared.push(.launch(agent, onPick: { app in done(choice.def, [input.name: app.id], app.name, close: { Router.shared.closeTwo() }) }))
        }
        // Les commandes d'alimentation partent tout de suite, sans minuterie, dans une routine
        guard let needed = choice.def.parameters.last(where: { $0.required }) else { return done(choice.def, [:], "") }
        level = 30
        text = ""
        outputs = []
        output = nil
        note = ("", false)
        asked = (choice.def, needed)
    }

    // MARK: - La valeur

    @ViewBuilder
    private func value(_ parameter: Catalogue.Parameter) -> some View {
        switch parameter.kind {
        case .percent:
            LevelSlider(name: parameter.label, unit: "%", range: 0...100, level: $level).padding(.top, 80)
        case .audioDevice:
            VStack(alignment: .leading, spacing: 0) {
                if !note.text.isEmpty { Text(verbatim: note.text).font(Typeface.mono(Typeface.sp(13)).font).foregroundStyle(note.alert ? Palette.alerteTexte : Palette.brume) }
                ForEach(outputs) { item in
                    let on = output == item.id
                    Button {
                        output = item.id
                    } label: {
                        Text(verbatim: item.name)
                            .font(Typeface.mono(Typeface.sp(15)).font)
                            .foregroundStyle(on ? Palette.noir : Palette.craie)
                            .padding(.horizontal, 6)
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                            .background(on ? Palette.craie : .clear)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(Still())
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.top, 18)
        default:
            VStack(alignment: .leading, spacing: 0) {
                Tag(name: parameter.label)
                TextField("", text: $text, prompt: Text(verbatim: parameter.placeholder.isEmpty ? parameter.label : parameter.placeholder).foregroundStyle(Palette.brume))
                    .focused($typing)
                    .submitLabel(.done)
                    .keyboardType(parameter.kind == .url ? .URL : .default)
                    .onChange(of: text) { if parameter.max > 0, text.count > parameter.max { text = String(text.prefix(parameter.max)) } }
                    .modifier(FilesScreen.FieldLook(focused: typing))
                    .accessibilityIdentifier("step value")
                if !parameter.hint.isEmpty {
                    Text(verbatim: parameter.hint).font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.brume).padding(.top, 6)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.top, 18)
        }
    }

    private func readOutputs() async {
        guard agent.commands.contains(CommandIds.audioOutputs) else { return note = ("this PC cannot list its outputs", false) }
        note = ("> reading the outputs of " + agent.name, false)
        do {
            let json = try await Runner.result(agent, CommandIds.audioOutputs, [:]).json
            note = ("", false)
            outputs = json.list("outputs").compactMap { item in item.text("id").map { Output(id: $0, name: item.text("name") ?? "?") } }
        } catch let refusal as Runner.Refusal {
            note = ("cannot read the outputs · " + refusal.why, true)
        } catch {}
    }

    private func add(_ def: Catalogue.Command, _ parameter: Catalogue.Parameter) {
        switch parameter.kind {
        case .percent: done(def, [parameter.name: "\(level)"], "\(level) %")
        case .audioDevice:
            guard let picked = outputs.first(where: { $0.id == output }) else { return }
            done(def, [parameter.name: picked.id], picked.name)
        default:
            let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
            if value.isEmpty { return Router.shared.notify(parameter.label + " is required.") }
            // Un texte privé (presse-papiers) n'est pas répété à côté de l'étape
            done(def, [parameter.name: value], parameter.secret ? "\(value.count) characters" : value)
        }
    }

    private func done(_ def: Catalogue.Command, _ parameters: [String: String], _ note: String, close: @MainActor () -> Void = { Router.shared.close() }) {
        typing = false
        Sfx.success()
        onAdd(Routine.Step(cmdId: def.id, parameters: parameters, note: note))
        close()
    }
}

/// L'hexagone d'une commande et son étiquette, comme dans le menu.
private struct ChoiceCell: View {
    let icon: String
    let label: String

    var body: some View {
        VStack(spacing: 6) {
            Canvas { context, size in
                let c = CGPoint(x: size.width / 2, y: size.height / 2)
                let hex = Hex.outline(c, min(size.width / (2 * Hex.halfWidth), size.height / 2) - Hex.line)
                context.fill(hex, with: .color(Palette.noir))
                context.stroke(hex, with: .color(Palette.trait), lineWidth: Hex.line)
            }
            .frame(height: 90)
            .overlay { PixelIcon(name: icon, size: 32) }
            Text(verbatim: "\\\\" + Format.tagName(label)).modifier(TagStyle(size: 15))
        }
        .padding(.vertical, 6)
        .contentShape(Rectangle())
    }
}
