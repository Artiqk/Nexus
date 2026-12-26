import SwiftUI

/// Les options de ce téléphone, sous le rail de la carte : à portée même quand tous les PC sont
/// éteints (ui/Options.java sur Android).
struct OptionsPanel: View {
    /// La marge dans le cadre de la page.
    static let side: CGFloat = 12
    /// Les styles de l'ouverture, dans l'ordre du rail : IRIS, WAVE, TRIANGLES, OFF.
    private static let openings = [1, 2, 3, 0]
    /// Ceux de la vague : LINES, TRIANGLES, OFF.
    private static let waves = [1, 2, 0]

    @State private var sounds = Prefs.sounds
    @State private var opening = openings.firstIndex(of: Prefs.openingStyle) ?? 0
    @State private var wave = waves.firstIndex(of: Prefs.waveStyle) ?? 0
    @State private var menu = Prefs.menuLayout.rawValue
    @State private var result = Prefs.openPage ? 0 : 1
    @State private var autoPanel = Prefs.autoPanel
    @State private var style = TitleStyle.shared
    /// La graisse sous le doigt, avant qu'il ne se lève.
    @State private var dragged: Int?
    @Environment(\.layout) private var layout

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            OptionToggle(name: "Sounds", description: "Cues on success, failure and hold", isOn: $sounds).onChange(of: sounds) { Prefs.sounds = sounds }
            OptionRow(name: "Show results in", description: "For every command with a result page") {
                RailSwitch(caption: "Show results in", labels: ["SCREEN", "PANEL"], choice: $result, width: 140, showsCaption: false)
            }
            .onChange(of: result) { Prefs.openPage = result == 0 }
            OptionToggle(name: "Open the panel by itself", description: "When a command ends", isOn: $autoPanel).onChange(of: autoPanel) { Prefs.autoPanel = autoPanel }
            OptionRow(name: "Menu layout", description: "How a PC shows its commands") {}
            RailSwitch(caption: "Menu layout", labels: ["GRID", "CORE", "STRIPS"], choice: $menu, width: whole, showsCaption: false)
                .onChange(of: menu) { Prefs.menuLayout = MenuLayout(rawValue: menu) ?? .grid }
            OptionRow(name: "Opening animation", description: "From UNLOCK to the menu") {}
            RailSwitch(caption: "Opening animation", labels: ["IRIS", "WAVE", "TRIANGLES", "OFF"], choice: $opening, width: whole, showsCaption: false)
                .onChange(of: opening) { Prefs.openingStyle = Self.openings[opening] }
            OptionRow(name: "Command wave", description: "Light on the hexagons") {}
            RailSwitch(caption: "Command wave", labels: ["LINES", "TRIANGLES", "OFF"], choice: $wave, width: whole, showsCaption: false)
                .onChange(of: wave) { Prefs.waveStyle = Self.waves[wave] }
            OptionRow(name: "Title font", description: "Titles, tags and buttons") {}
            RailSwitch(caption: "Title font", labels: ["PIXEL", "PLEX", "INTER", "ALBERT"], choice: Binding { style.font.rawValue } set: { style.font = TitleFont(rawValue: $0) ?? .pixel },
                       width: whole, showsCaption: false)
            if style.font != .pixel { weight }
            link("Hold to run", "Commands you hold 0.5 s", .holdSettings)
            link("Face ID lock", "PCs that ask for it at UNLOCK", .lockSettings)
        }
    }

    /// Un rail sur toute la largeur du cadre.
    private var whole: CGFloat { layout.size.width - 2 * (20 + Self.side) }

    /// Le nombre suit le doigt ; les titres changent quand il se lève.
    private var weight: some View {
        let most = style.font.maxWeight, shown = min(dragged ?? style.weight, most)
        return VStack(spacing: 0) {
            OptionRow(name: "Title weight", description: "How bold the titles are") {
                Text("\(shown)").font(Typeface.title(style.font, shown, Typeface.sp(28)).font).foregroundStyle(Palette.craie)
            }
            WeightBar(weight: shown, most: most, onDrag: { dragged = $0 }) {
                if let dragged { style.weight = dragged }
                dragged = nil
            }
            HStack {
                Text("100")
                Spacer()
                Text("\(most)")
            }
            .font(Typeface.mono(Typeface.sp(13)).font)
            .foregroundStyle(Palette.brume)
            .padding(.bottom, 8)
            .accessibilityHidden(true)
        }
    }

    private func link(_ name: String, _ description: String, _ screen: Screen) -> some View {
        Button {
            Router.shared.push(screen)
        } label: {
            OptionRow(name: name, description: description) { Text(">").font(Typeface.mono(Typeface.sp(16)).font).foregroundStyle(Palette.craie) }
                .contentShape(Rectangle())
        }
        .buttonStyle(Still())
    }
}

/// Une option : son nom et ce qu'elle fait à gauche, son réglage à droite.
private struct OptionRow<Control: View>: View {
    let name: String
    let description: String
    @ViewBuilder let control: Control

    var body: some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 0) {
                Text(verbatim: name).font(Typeface.bold(Typeface.sp(16)).font).foregroundStyle(Palette.craie)
                Text(description).font(Typeface.text(Typeface.sp(13)).font).foregroundStyle(Palette.brume)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            control
        }
        .padding(.vertical, 8)
    }
}

/// Une option et son rail OFF | ON.
private struct OptionToggle: View {
    let name: String
    let description: String
    @Binding var isOn: Bool

    var body: some View {
        OptionRow(name: name, description: description) {
            RailSwitch(caption: name, labels: ["OFF", "ON"], choice: Binding { isOn ? 1 : 0 } set: { isOn = $0 == 1 }, width: 88, showsCaption: false)
        }
    }
}

/// Un bloc par graisse de 100. On touche ou on glisse (widget/WeightBar.java).
private struct WeightBar: View {
    let weight: Int
    let most: Int
    let onDrag: (Int) -> Void
    let onPick: () -> Void
    @State private var width: CGFloat = 1

    var body: some View {
        HStack(spacing: 3) {
            ForEach(1...(most / 100), id: \.self) { i in Rectangle().fill(i * 100 <= weight ? Palette.craie : Palette.acier).frame(height: 20) }
        }
        .frame(height: 44)
        .contentShape(Rectangle())
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        .gesture(SideDrag(onChange: { drag(at($0)) }, onEnd: onPick))
        .onTapGesture {
            drag(at($0.x))
            onPick()
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Title weight")
        .accessibilityValue("\(weight)")
        .accessibilityAdjustableAction {
            drag(min(most, max(100, weight + ($0 == .increment ? 100 : -100))))
            onPick()
        }
    }

    private func at(_ x: CGFloat) -> Int { 100 * (1 + min(most / 100 - 1, max(0, Int(x * CGFloat(most / 100) / width)))) }

    private func drag(_ next: Int) {
        guard next != weight else { return }
        Haptics.tick()
        onDrag(next)
    }
}

/// Un doigt qui glisse de côté. Un geste d'UIKit : il passe avant les pages du rail, et un doigt qui part
/// vers le haut ou le bas fait défiler la page sans toucher la graisse.
private struct SideDrag: UIGestureRecognizerRepresentable {
    let onChange: (CGFloat) -> Void
    let onEnd: () -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = UIPanGestureRecognizer()
        pan.delegate = context.coordinator
        return pan
    }

    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        switch pan.state {
        case .began, .changed: onChange(context.converter.localLocation.x)
        case .ended, .cancelled: onEnd()
        default: break
        }
    }

    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        func gestureRecognizerShouldBegin(_ gesture: UIGestureRecognizer) -> Bool {
            guard let speed = (gesture as? UIPanGestureRecognizer)?.velocity(in: gesture.view) else { return false }
            return abs(speed.x) > abs(speed.y)
        }

        func gestureRecognizer(_ gesture: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool { other.view is UIScrollView }
    }
}

/// Une page de réglages : son étiquette, une note, et ses lignes qui défilent.
private struct SettingsPage<Content: View>: View {
    let name: String
    let note: String
    @ViewBuilder let content: Content
    @Environment(\.layout) private var layout

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: layout.center).equatable()
            VStack(spacing: 0) {
                PathTag(category: "Settings", name: Format.tagName(name), p: 1, size: 30).padding(EdgeInsets(top: 16, leading: 20, bottom: 8, trailing: 20))
                ScrollView {
                    VStack(alignment: .leading, spacing: 0) {
                        Text(note).font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.brume).padding(.bottom, 8)
                        content
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(EdgeInsets(top: 0, leading: 20, bottom: 24 + layout.insets.bottom, trailing: 20))
                }
            }
            .padding(.top, layout.insets.top)
            .frame(width: layout.size.width, height: layout.size.height)
        }
    }
}

/// HOLD TO RUN : les commandes qu'on maintient 0,5 s (ui/HoldSettingsActivity.java).
struct HoldSettingsScreen: View {
    /// Celles qui se tiennent, par leur identifiant.
    @State private var held = Set((Session.shared.catalogue?.commands ?? []).filter(\.isHeld).map(\.id))

    var body: some View {
        SettingsPage(name: "Hold to run", note: "checked = hold 0.5 s, the hexagon fills\nunchecked = a normal tap") {
            if let catalogue = Session.shared.catalogue {
                // LAUNCH ouvre une liste, où un toucher suffit : rien à tenir
                ForEach(catalogue.categories) { category in
                    let commands = catalogue.commands.filter { $0.category == category.id && !$0.hidden && !($0.id == CommandIds.launchApp && catalogue.command(CommandIds.appList) != nil) }
                    if !commands.isEmpty {
                        Tag(name: category.label).padding(.top, 16)
                        ForEach(commands, id: \.id) { row($0) }
                    }
                }
                // KILL est caché dans le menu (il vit dans PROCESSES) : on le montre quand même
                if let kill = catalogue.command(CommandIds.processKill), kill.hidden { row(kill) }
            } else {
                Text("open a PC once to load its commands").font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.alerteTexte)
            }
        }
    }

    private func row(_ command: Catalogue.Command) -> some View {
        let always = command.id == CommandIds.processKill
        return HStack(spacing: 2) {
            PixelIcon(name: command.icon, size: 20)
            HexCheck(label: command.label, isOn: held.contains(command.id), plain: true) {
                let on = !held.contains(command.id)
                if on { held.insert(command.id) } else { held.remove(command.id) }
                Prefs.setHoldToRun(command, on)
            }
            .disabled(always)
            Spacer(minLength: 0)
            if always { Text("always").font(Typeface.mono(Typeface.sp(11)).font).foregroundStyle(Palette.alerteTexte) }
        }
        .padding(.vertical, 6)
    }
}

/// FACE ID LOCK : les PC qui demandent Face ID à UNLOCK. Couper le verrou d'un PC demande Face ID,
/// et le serveur vérifie la signature ; le remettre ne demande rien (ui/LockSettingsActivity.java).
struct LockSettingsScreen: View {
    @State private var agents = Session.shared.agents
    /// Une bascule attend Face ID ou le serveur : une seule à la fois.
    @State private var busy = false

    var body: some View {
        SettingsPage(name: "Face ID lock", note: "on = UNLOCK asks for Face ID or your passcode\noff = a tap on UNLOCK is enough") {
            if agents.isEmpty { Text("no PC yet").font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.brume) }
            ForEach(agents) { agent in
                OptionToggle(name: agent.name, description: agent.lock ? "Asks at UNLOCK, and after 5 min idle" : "Never asks", isOn: Binding { agent.lock } set: { change(agent, $0) })
                    .disabled(busy)
            }
        }
    }

    /// Le rail bouge tout de suite, et revient si le serveur ou Face ID refuse.
    private func change(_ agent: Agent, _ on: Bool) {
        guard !busy, let api = Session.shared.api, let deviceId = Session.shared.pairing?.deviceId else { return }
        busy = true
        show(agent.id, on)
        Task {
            do {
                var body: Json = ["agent_id": agent.id, "on": on]
                if !on {
                    let owner = try await UnlockKey.confirmOwner("Turn off the lock of " + agent.name)
                    let challenge = try await api.post("/api/v1/unlock/challenge", ["agent_id": agent.id]).text("challenge") ?? ""
                    body["signature"] = try UnlockKey.sign(.lockOff, deviceId: deviceId, agentId: agent.id, challenge: challenge, owner: owner)
                }
                _ = try await api.put("/api/v1/unlock/lock", body)
                if on { Session.shared.locked(agent.id) }
                if let i = Session.shared.agents.firstIndex(where: { $0.id == agent.id }) { Session.shared.agents[i].lock = on }
            } catch {
                show(agent.id, !on)
                refused(error)
            }
            busy = false
        }
    }

    private func show(_ id: String, _ on: Bool) {
        if let i = agents.firstIndex(where: { $0.id == id }) { agents[i].lock = on }
    }

    private func refused(_ error: Error) {
        if error is UnlockKey.Missing { return Router.shared.pairAgain() }
        guard let error = error as? ApiError else { return Router.shared.notify("Not confirmed. The lock stays on.") }
        if Router.shared.handleRevoked(error) { return }
        if error.code == "PAIR_AGAIN" { return Router.shared.pairAgain() }
        Sfx.failure()
        Router.shared.notify(error.code == "NOT_FOUND" ? "Update the server first." : error.message)
    }
}
