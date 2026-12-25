import SwiftUI

/// LAUNCH : les applications du PC, filtrées par ce qu'on tape. Un toucher en lance une ; un nom de
/// programme (« calc.exe ») se lance aussi, même absent de la liste.
@MainActor @Observable
final class LaunchModel {

    struct App: Identifiable, Equatable {
        /// Ce qu'un programme tapé porte devant son nom, dans l'app_id.
        private static let typed = "run:"

        let id: String
        let name: String

        var isProgram: Bool { id.hasPrefix(Self.typed) }

        /// Le programme que ce texte nomme, « .exe » ajouté s'il manque ; nil si ce n'est pas un nom seul.
        static func program(_ text: String) -> App? {
            let name = text.lowercased().hasSuffix(".exe") ? text : text + ".exe"
            guard name.range(of: #"^[A-Za-z0-9][A-Za-z0-9._+-]{0,58}\.[eE][xX][eE]$"#, options: .regularExpression) != nil else { return nil }
            return App(id: typed + name, name: name)
        }
    }

    enum Outcome { case sent, started, missing, failed }

    let agent: Agent
    /// nil : pas encore lues.
    private(set) var apps: [App]?
    private(set) var recent: [App]
    private(set) var note: (text: String, alert: Bool) = ("", false)
    private(set) var loadingSince: Date?
    /// La dernière lancée, et ce qu'elle est devenue.
    private(set) var last: (id: String, outcome: Outcome)?
    var query = ""

    init(_ agent: Agent) {
        self.agent = agent
        recent = Prefs.recentApps(agent.id)
    }

    private var typed: String { query.trimmingCharacters(in: .whitespacesAndNewlines) }
    var isFiltered: Bool { !typed.isEmpty }
    var matches: [App] { Self.matches(typed, apps ?? []) }
    var program: App? { App.program(typed) }
    /// Ce que la touche du clavier lance : le programme si « .exe » est tapé, sinon la première application.
    var first: App? { typed.lowercased().hasSuffix(".exe") ? program : matches.first ?? program }

    var info: String {
        guard let apps else { return "" }
        return isFiltered ? "\(matches.count) of \(apps.count)" : Format.plural(apps.count, "app")
    }

    /// Celles dont le nom contient ces lettres ; celles qui commencent par elles d'abord.
    nonisolated static func matches(_ text: String, _ apps: [App]) -> [App] {
        let found = apps.filter { range(text, $0.name) != nil }
        func leads(_ app: App) -> Bool { range(text, app.name)?.lowerBound == app.name.startIndex }
        return found.filter(leads) + found.filter { !leads($0) }
    }

    nonisolated static func range(_ text: String, _ name: String) -> Range<String.Index>? { name.range(of: text, options: [.caseInsensitive, .diacriticInsensitive]) }

    func load() async {
        guard apps == nil, loadingSince == nil else { return }
        note = ("", false)
        loadingSince = .now
        defer { loadingSince = nil }
        do {
            let json = try await Runner.result(agent, CommandIds.appList, [:]).json
            let read = json.list("apps").compactMap { app in app.text("id").map { App(id: $0, name: app.text("name") ?? $0) } }
            apps = read
            // Une application désinstallée quitte les récentes
            recent = recent.filter { $0.isProgram || read.contains($0) }
            if read.isEmpty { note = ("> no app found on this PC", false) }
        } catch let refusal as Runner.Refusal {
            Sfx.failure()
            note = ("> cannot list the apps\n> " + refusal.why, true)
        } catch {}
    }

    func launch(_ app: App) {
        if last?.outcome == .sent { return }
        Haptics.tap()
        Sfx.send()
        last = (app.id, .sent)
        Task {
            let key = Session.shared.catalogue?.command(CommandIds.launchApp)?.parameter(.app)?.name ?? "app_id"
            do {
                _ = try await Runner.result(agent, CommandIds.launchApp, [key: app.id])
                last = (app.id, .started)
                remember(app)
            } catch let refusal as Runner.Refusal {
                Sfx.failure()
                last = (app.id, refusal.code == "UNKNOWN_PROGRAM" ? .missing : .failed)
                if refusal.code != "UNKNOWN_PROGRAM" { Router.shared.notify(refusal.why) }
            } catch { last = nil }
        }
    }

    private func remember(_ app: App) {
        recent = Array(([app] + recent.filter { $0.id != app.id }).prefix(3))
        Prefs.setRecentApps(agent.id, recent)
    }
}

struct LaunchScreen: View {
    /// ADD STEP : l'application touchée devient l'étape, sans se lancer.
    var onPick: ((LaunchModel.App) -> Void)?

    private static let side: CGFloat = 20

    @State private var model: LaunchModel
    @State private var keyboard: CGFloat = 0
    @FocusState private var typing: Bool
    @Environment(\.layout) private var layout

    init(agent: Agent, onPick: ((LaunchModel.App) -> Void)? = nil) {
        self.onPick = onPick
        _model = State(initialValue: LaunchModel(agent))
    }

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: layout.center).equatable()
            VStack(spacing: 0) {
                PageHead(agent: model.agent, cmdId: CommandIds.launchApp, info: model.info)
                field
                if let since = model.loadingSince {
                    LoadBar(cmdId: CommandIds.appList, target: model.agent.name, since: since).padding(EdgeInsets(top: 24, leading: Self.side, bottom: 0, trailing: Self.side))
                }
                list
            }
            .padding(.top, layout.insets.top)
            .padding(.bottom, keyboard)
            .frame(width: layout.size.width, height: layout.size.height)
        }
        .readsKeyboard($keyboard)
        .plainTyping()
        .task { await model.load() }
    }

    private var field: some View {
        TextField("", text: $model.query, prompt: Text(verbatim: "app, or program.exe").foregroundStyle(Palette.brume))
            .focused($typing)
            .submitLabel(.go)
            .onChange(of: model.query) { if model.query.count > 60 { model.query = String(model.query.prefix(60)) } }
            .onSubmit {
                if let app = model.first { choose(app) }
                // Le clavier reste, pour en lancer une autre ou corriger
                typing = onPick == nil
            }
            .modifier(FilesScreen.FieldLook(focused: typing))
            .accessibilityLabel("App or program")
            .accessibilityIdentifier("app")
            .padding(.horizontal, Self.side)
    }

    private var list: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                if model.isFiltered {
                    section("MATCHES", model.matches)
                    section("PROGRAM", model.program.map { [$0] } ?? [])
                    if let first = model.first { Text(verbatim: "tap one, or enter for " + first.name).modifier(Note()).frame(maxWidth: .infinity) }
                } else {
                    section("RECENT", model.recent)
                    section("ALL APPS", model.apps ?? [])
                }
                if !model.note.text.isEmpty { Text(verbatim: model.note.text).modifier(Note(alert: model.note.alert)) }
            }
            .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 16 + (keyboard > 0 ? 0 : layout.insets.bottom), trailing: Self.side))
        }
        .scrollDismissesKeyboard(.interactively)
        .frame(maxHeight: .infinity)
    }

    @ViewBuilder
    private func section(_ title: String, _ apps: [LaunchModel.App]) -> some View {
        if !apps.isEmpty {
            HStack(spacing: 10) {
                Text(title).font(Typeface.mono(Typeface.sp(11)).font).kerning(2).foregroundStyle(Palette.brume)
                Rule()
            }
            .padding(.top, 14)
            .padding(.bottom, 4)
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
            // Une récente est aussi dans ALL APPS : deux lignes, deux identités
            ForEach(apps.map { (key: title + $0.id, app: $0) }, id: \.key) { row in
                Button { choose(row.app) } label: {
                    AppRow(app: row.app, found: title == "MATCHES" ? model.query.trimmingCharacters(in: .whitespacesAndNewlines) : "", runs: title == "PROGRAM",
                           outcome: model.last?.id == row.app.id ? model.last?.outcome : nil)
                }
                .buttonStyle(Still())
            }
        }
    }

    private func choose(_ app: LaunchModel.App) {
        if let onPick { onPick(app) } else { model.launch(app) }
    }

    private struct Note: ViewModifier {
        var alert = false

        func body(content: Content) -> some View {
            content.font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(alert ? Palette.alerteTexte : Palette.brume).padding(.top, 16)
        }
    }
}

/// Une application : blanche le temps que le PC réponde, puis ce qu'il a répondu à droite.
private struct AppRow: View {
    let app: LaunchModel.App
    /// Les lettres tapées, marquées dans le nom.
    let found: String
    /// La ligne PROGRAM : « Run calc.exe ».
    let runs: Bool
    let outcome: LaunchModel.Outcome?

    private var name: AttributedString {
        var text = AttributedString(app.name)
        if outcome != .sent, let range = LaunchModel.range(found, app.name), let marked = Range<AttributedString.Index>(range, in: text) {
            text[marked].backgroundColor = Palette.craie
            text[marked].foregroundColor = Palette.noir
        }
        return runs && outcome != .missing ? AttributedString("Run ") + text : text
    }

    var body: some View {
        let sent = outcome == .sent
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                if app.isProgram { PixelIcon(name: "cmd", size: 16, tint: sent ? Palette.noir : Palette.craie) }
                Text(name).foregroundStyle(sent ? Palette.noir : outcome == .missing ? Palette.alerteTexte : Palette.craie).frame(maxWidth: .infinity, alignment: .leading)
                Group {
                    switch outcome {
                    case .sent: Text("starting...").foregroundStyle(Palette.encreDouce)
                    case .started: Text("✓ started").foregroundStyle(Palette.cyan)
                    case .missing: Text("not on this PC").foregroundStyle(Palette.alerteTexte)
                    case .failed: Text("✗ failed").foregroundStyle(Palette.alerteTexte)
                    case nil: EmptyView()
                    }
                }
                .font(Typeface.mono(Typeface.sp(12)).font)
                .layoutPriority(1)
            }
            .font(Typeface.mono(Typeface.sp(14)).font)
            .lineLimit(1)
            .padding(.horizontal, 8)
            .frame(minHeight: 40)
            .background(sent ? Palette.craie : .clear)
            .contentShape(Rectangle())
            Rule()
        }
        .accessibilityElement(children: .combine)
    }
}
