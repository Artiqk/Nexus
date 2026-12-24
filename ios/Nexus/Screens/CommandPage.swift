import SwiftUI

/// La page d'une commande : son icône dans la case du centre, ce qu'il y a à régler, une ligne
/// d'état et la poignée du résultat (ui/CommandStage.java et ui/StageTouch.java sur Android).
///
/// Le doigt posé dans l'hexagone inverse tout l'écran ; relâché dedans, la commande part. Glisser
/// de côté change de commande, vers le haut ouvre le résultat.
struct CommandPage: View {
    let model: CommandModel
    /// 0 : le menu ; 1 : la page. Entre les deux, la case du menu voyage encore.
    let p: Double
    let landed: Bool
    let onCenter: (CGPoint) -> Void

    private static let feedback: CGFloat = 96
    private static let bottomRow: CGFloat = 52
    private static let side: CGFloat = 20

    /// La place libre pour la case principale, entre l'en-tête et les réglages.
    @State private var room: CGRect?
    /// La poignée, pour savoir si on l'a touchée.
    @State private var handle = CGRect.zero
    @State private var keyboard: CGFloat = 0
    @State private var down = false
    @State private var pressed = false
    @GestureState private var touching = false
    @FocusState private var focused: Bool
    @Environment(\.layout) private var layout

    var body: some View {
        let c = center
        ZStack(alignment: .topLeading) {
            if landed { MainCase(model: model).position(c) }
            touch(c)
            column
            if model.countdown != nil, landed { AbortDiamond(model: model).position(x: c.x, y: c.y + Hex.tile + AbortDiamond.height / 2) }
            liveLines(c)
            SendWave(origin: c, start: model.waveStart)
            // Tout l'écran passe en négatif sous le doigt
            Rectangle().fill(model.inverted ? Palette.craie : .black).blendMode(.difference).opacity(model.inverted ? 1 : 0).allowsHitTesting(false)
        }
        .onChange(of: c, initial: true) { onCenter(c) }
        .onChange(of: focused) { model.typing = focused }
        .onChange(of: model.focusRequest) { focused = true }
        .onChange(of: model.index) { focused = false }
        .onChange(of: landed) { if !landed { focused = false } }
        .onChange(of: touching) { if !touching, down { cancelTouch() } }
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillChangeFrameNotification)) { note in
            guard let frame = note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect else { return }
            withAnimation(calm ? nil : .easeOut(duration: 0.25)) { keyboard = max(0, layout.size.height - frame.minY) }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in model.clipboardMayHaveChanged() }
    }

    /// La case du centre de l'écran quand la page en a la place, sinon le milieu de la place libre.
    private var center: CGPoint {
        guard let room else { return layout.center }
        let margin = Hex.tile + Hex.mainLine
        let low = room.minY + margin, high = room.maxY - margin
        return CGPoint(x: layout.center.x, y: low <= high ? min(high, max(low, layout.center.y)) : room.midY)
    }

    // MARK: - La page, de haut en bas

    private var column: some View {
        let rest: (Double) -> Double = { max(0, 2 * $0 - 1) }
        return VStack(spacing: 0) {
            Group {
                AgentLine(title: model.agent.name, info: model.info + (model.card == nil || !model.agent.isOnline ? "" : model.counter), trouble: model.trouble)
                    .modifier(Along(p: p, opacity: { $0 }))
                title.padding(.horizontal, Self.side)
            }
            .allowsHitTesting(false)
            Group {
                if settings, model.card?.def.parameter(.face) != nil {
                    RailSwitch(caption: "FACE", labels: ["HOWLER", "SMILER"], choice: Binding { model.smiler ? 1 : 0 } set: { model.setSmiler($0 == 1) })
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(EdgeInsets(top: 12, leading: Self.side, bottom: 0, trailing: Self.side))
                }
                if model.onMedia, model.agent.isOnline {
                    NowPlaying(track: model.track).padding(EdgeInsets(top: 10, leading: Self.side, bottom: 0, trailing: Self.side)).allowsHitTesting(false)
                }
            }
            .modifier(Along(p: p, opacity: rest))
            Color.clear
                .allowsHitTesting(false)
                .onGeometryChange(for: CGRect.self) { $0.frame(in: CommandsScreen.space) } action: { frame in
                    // Un curseur laisse la pointe de l'hexagone descendre entre ses deux textes
                    room = CGRect(x: frame.minX, y: frame.minY, width: frame.width, height: frame.height)
                }
            Group {
                if settings, let card = model.card { inputs(card) }
                feedback
                if keyboard == 0 { bottom }
            }
            .modifier(Along(p: p, opacity: rest))
        }
        .padding(.top, layout.insets.top)
        .padding(.bottom, keyboard > 0 ? keyboard : layout.insets.bottom)
        .frame(width: layout.size.width, height: layout.size.height)
    }

    /// Rien à régler hors ligne, ni pendant qu'un état du PC est affiché.
    private var settings: Bool { model.agent.isOnline && model.countdown == nil && !model.bsodLive }

    @ViewBuilder
    private var title: some View {
        if let card = model.card, model.agent.isOnline {
            PathTag(category: card.category.label, name: card.tag, p: p, glitch: model.labelGlitch)
        } else {
            Tag(name: model.agent.isOnline ? "No command" : "Offline", size: 34, wide: true)
        }
    }

    private var bottom: some View {
        HStack(spacing: 10) {
            if let card = model.card, model.agent.isOnline {
                if model.hasPage {
                    RailSwitch(caption: "RESULT IN", labels: ["SCREEN", "PANEL"], choice: Binding { model.openPage ? 0 : 1 } set: { model.setOpenPage($0 == 0) })
                }
                Spacer(minLength: 0)
                if !model.hasPage || !model.openPage {
                    HexCheck(label: model.hasPage ? "AUTO" : "AUTO PANEL", isOn: model.autoDetails) { model.toggleAutoDetails() }.id(card.id)
                }
            }
        }
        .padding(.leading, Self.side)
        .padding(.trailing, Self.side - 10)
        .padding(.bottom, 6)
        .frame(maxWidth: .infinity)
        .frame(height: Self.bottomRow)
    }

    // MARK: - Les réglages

    /// Le champ se cache pendant l'attente : la légende de la barre montre déjà ce qui est tapé.
    private var waiting: Bool { model.stage.waiting != nil }

    @ViewBuilder
    private func inputs(_ card: Card) -> some View {
        if card.toPhone != nil {
            RailSwitch(caption: "DIRECTION", labels: ["PHONE > PC", "PC > PHONE"], choice: Binding { model.toPhone ? 1 : 0 } set: { model.setToPhone($0 == 1) }, width: 220)
                .padding(.top, 12)
        }
        if let input = card.input, !model.toPhone, !card.sendsClipboard {
            switch input.kind {
            case .percent:
                LevelSlider(name: input.label, unit: "%", range: 0...100, level: Binding { model.level } set: { model.setLevel($0) }, current: model.currentLevel)
                    .padding(EdgeInsets(top: -LevelSlider.overlap, leading: Self.side, bottom: 0, trailing: Self.side))
            case .minutes: timer(card)
            case .audioDevice: outputs
            case .screens:
                if model.screenCount > 1 {
                    ScreenPicker(count: model.screenCount, selection: model.screens, onChange: { model.setScreens($0) }, onRefused: { model.needOneScreen() }).padding(.top, 12)
                }
            default: field(input)
            }
        }
    }

    private func timer(_ card: Card) -> some View {
        ZStack(alignment: .topTrailing) {
            LevelSlider(name: "Timer", unit: " MIN", range: CommandModel.minutes, size: 34, level: Binding { model.timerMinutes } set: { model.setMinutes($0) })
                .opacity(model.hasTimer ? 1 : 0)
                .allowsHitTesting(model.hasTimer)
                .accessibilityHidden(!model.hasTimer)
            HexCheck(label: "\\\\TIMER", isOn: model.hasTimer) { model.toggleTimer() }.id(card.id)
        }
        .padding(EdgeInsets(top: -LevelSlider.overlap, leading: Self.side, bottom: 0, trailing: Self.side - 10))
    }

    private func field(_ input: Catalogue.Parameter) -> some View {
        VStack(spacing: 8) {
            TextField("", text: Binding { model.draft } set: { model.setDraft($0) },
                      prompt: Text(verbatim: input.placeholder.isEmpty ? input.label : input.placeholder).foregroundStyle(Palette.brume))
                .font(Typeface.mono(Typeface.sp(19)).font)
                .foregroundStyle(Palette.craie)
                .tint(Palette.craie)
                .multilineTextAlignment(.center)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .keyboardType([.host, .url].contains(input.kind) ? .URL : .default)
                .submitLabel(.go)
                .focused($focused)
                .onSubmit { model.tap() }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(Palette.acier)
                .overlay(alignment: .bottom) { Rectangle().fill(focused ? Palette.craie : Palette.brume).frame(height: 2) }
                .accessibilityIdentifier("parameter")
            if input.kind == .url {
                Button { model.pasteDraft() } label: { Text(verbatim: "\\\\PASTE").modifier(TagStyle(size: 13)) }.buttonStyle(Still()).accessibilityLabel("Paste")
            }
        }
        .padding(EdgeInsets(top: 12, leading: Self.side, bottom: 0, trailing: Self.side))
        .opacity(waiting ? 0 : 1)
        .disabled(waiting)
    }

    /// Une ligne par sortie audio ; trois lignes vides le temps de lire le PC, pour que rien ne saute.
    private var outputs: some View {
        VStack(spacing: 6) {
            if let list = model.outputs {
                ForEach(list) { output in
                    let picked = output == model.nextOutput
                    Button { model.choose(output) } label: { OutputRow(output: output, picked: picked) }
                        .buttonStyle(Still())
                        .accessibilityLabel(output.name)
                        .accessibilityValue(output.isCurrent ? "current output" : picked ? "chosen, tap the icon to switch" : "")
                }
            } else {
                ForEach(0..<3, id: \.self) { _ in OutputRow(output: nil, picked: false) }
            }
        }
        .padding(EdgeInsets(top: 12, leading: Self.side, bottom: 6, trailing: Self.side))
    }

    // MARK: - L'état

    /// Une place fixe : la page ne saute pas d'un état à l'autre.
    private var feedback: some View {
        VStack(spacing: 0) {
            StatusLines(lines: lines).padding(.top, 8)
            if let handle = model.stage.handle, model.stage.notice == nil, model.countdown == nil, !model.bsodLive, bar == nil, keyboard == 0 {
                VStack(spacing: 0) {
                    Text("▲").font(Typeface.text(Typeface.sp(12)).font)
                    Text(handle.title).font(Typeface.pixel(Typeface.sp(16)).font)
                    Text("swipe up or tap").font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.brume)
                }
                .foregroundStyle(handle.failed ? model.inverted ? Palette.alerteTexteInverse : Palette.alerteTexte : Palette.craie)
                .padding(.horizontal, 16)
                .onGeometryChange(for: CGRect.self) { $0.frame(in: CommandsScreen.space) } action: { self.handle = $0 }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(handle.title)
                .accessibilityAddTraits(.isButton)
                .accessibilityAction { model.details() }
                .padding(.top, 8)
            }
        }
        .frame(maxWidth: .infinity)
        .frame(height: keyboard > 0 ? 44 : Self.feedback, alignment: .top)
        .allowsHitTesting(false)
    }

    /// Ce que dit la ligne d'état, sauf quand une barre ou une horloge la remplace.
    private var lines: [CommandModel.Line] {
        if let notice = model.stage.notice { return [.init(text: notice, color: Palette.alerteTexte)] }
        if model.countdown != nil || model.bsodLive || waiting { return [] }
        if model.onBlackout { return model.blackoutSince == nil ? model.blackoutLines(.now) : [] }
        if model.inverted { return model.stage.lines.map { .init(text: $0.text, color: Palette.craie) } }
        return model.stage.lines
    }

    private typealias Bar = (title: String, caption: String, since: Date, live: Bool)

    /// La barre-minuteur : une attente, une minuterie, ou un état en direct du PC.
    private var bar: Bar? {
        guard model.stage.notice == nil, model.abortStart == nil else { return nil }
        if let timer = model.countdown {
            return ("COUNTDOWN", timer.action + " at " + Format.hour(timer.due) + " · hold abort to cancel", timer.due - timer.total, true)
        }
        if model.bsodLive, let since = model.bsodSince {
            return ("ON SCREEN", "fake crash · " + (model.bsodScreens > 0 ? Format.plural(model.bsodScreens, "screen") + " · " : "") + "tap to close", since, true)
        }
        if model.onBlackout, let since = model.blackoutSince { return ("BLACKOUT", "screens off since " + Format.hour(since), since, true) }
        if let entry = model.stage.waiting { return (Waiting.word(entry.def.id), Waiting.legend(entry.def, entry.parameters, entry.phase), entry.started, false) }
        return nil
    }

    /// Sous la case principale : la barre, au milieu de la place qui reste, et ce qui change chaque
    /// seconde (les écrans éteints, l'avancement d'ABORT).
    @ViewBuilder
    private func liveLines(_ c: CGPoint) -> some View {
        let off = model.onBlackout && model.blackoutSince != nil && model.stage.notice == nil
        let above = c.y + Hex.tile + (model.countdown != nil ? AbortDiamond.height : 0)
        let below = layout.size.height - (keyboard > 0 ? keyboard : layout.insets.bottom + Self.bottomRow)
        Group {
            if off {
                TimelineView(.periodic(from: model.blackoutSince ?? .now, by: 1)) { time in StatusLines(lines: model.blackoutLines(time.date)) }
                    .frame(width: layout.size.width)
                    .padding(.top, above + 10)
            }
            if let start = model.abortStart {
                TimelineView(.animation) { time in
                    let part = min(1, max(0, time.date.timeIntervalSince(start) / Timing.hold))
                    StatusLines(lines: [.init(text: "> aborting · \(Int((part * 100).rounded())) %", color: Palette.alerteTexte)])
                }
                .frame(width: layout.size.width)
                .padding(.top, above + 10)
            }
            if let bar {
                TimerBar(title: bar.title, caption: bar.caption, since: bar.since, live: bar.live)
                    .padding(.horizontal, Self.side)
                    .frame(width: layout.size.width)
                    .position(x: layout.center.x, y: (above + (off ? 54 : 0) + below) / 2)
            }
        }
        .modifier(Along(p: p, opacity: { max(0, 2 * $0 - 1) }))
        .allowsHitTesting(false)
    }

    // MARK: - Les gestes

    private func inside(_ point: CGPoint, _ c: CGPoint) -> Bool {
        let dx = abs(point.x - c.x), dy = abs(point.y - c.y)
        return dx <= Hex.tile * Hex.halfWidth && dy <= Hex.tile - dx * Hex.slope
    }

    private func touch(_ c: CGPoint) -> some View {
        Color.clear
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0, coordinateSpace: CommandsScreen.space)
                    .updating($touching) { _, on, _ in on = true }
                    .onChanged { drag in
                        if !down {
                            down = true
                            pressed = inside(drag.startLocation, c) && model.canPress
                            if pressed { model.press(true) }
                        } else if pressed, !inside(drag.location, c) {
                            // Sorti de l'hexagone : l'inversion s'annule, et rien ne partira
                            pressed = false
                            model.press(false)
                        }
                    }
                    .onEnded { released($0, c) }
            )
            .accessibilityHidden(true)
    }

    private func released(_ drag: DragGesture.Value, _ c: CGPoint) {
        let dx = drag.translation.width, dy = drag.translation.height
        if hypot(dx, dy) < 10 {
            if inside(drag.location, c) { model.release() }
            else if model.stage.handle != nil, handle.insetBy(dx: -8, dy: -8).contains(drag.location) { model.details() }
            else { focused = false }
        } else if !swipe(dx, dy, fling: hypot(drag.velocity.width, drag.velocity.height) > 300), pressed {
            // Un doigt qui a bougé sans sortir de l'hexagone
            model.release()
        }
        cancelTouch()
    }

    private func cancelTouch() {
        down = false
        if pressed { model.press(false) }
        pressed = false
    }

    /// Glisser franchement de côté ou vers le haut. Vrai si le geste a été reconnu.
    private func swipe(_ dx: CGFloat, _ dy: CGFloat, fling: Bool) -> Bool {
        if abs(dx) > abs(dy) * 1.2, fling || abs(dx) >= 48 {
            model.move(dx < 0 ? 1 : -1)
            return true
        }
        if dy < 0, -dy > abs(dx) * 1.2, fling || -dy >= 48 {
            model.details()
            return true
        }
        return false
    }
}

/// La case principale et ce qu'elle porte : l'icône, le chargeur, la coche, ou l'horloge d'une minuterie.
private struct MainCase: View {
    let model: CommandModel

    var body: some View {
        let stage = model.stage
        let red = model.inverted ? Palette.alerteInversee : Palette.alerte
        ZStack {
            // Redessinée seulement pendant qu'elle bouge ; une horloge, chaque seconde
            TimelineView(.animation(minimumInterval: moving ? nil : 1, paused: !moving && model.countdown == nil)) { time in
                MainHex(fill: fill(time.date), fillColor: red, mark: stage.center == .done ? .done : stage.center == .down ? .down : .none,
                        ghost: stage.ghost ? HexLoader.step(time.date) : nil, drain: drain(time.date), drainColor: model.inverted ? Palette.cyanInverse : Palette.cyan)
            }
            if let timer = model.countdown { clock(timer) }
            else if stage.center == .loader { HexLoader() }
            else if stage.center == .icon {
                BigIcon(name: model.card?.def.icon ?? "warning", tint: model.inverted ? Palette.craie : stage.red ? Palette.alerte : nil, glitch: model.iconGlitch)
                    .keyframeAnimator(initialValue: CGFloat.zero, trigger: model.slides) { icon, x in
                        icon.offset(x: x)
                    } keyframes: { _ in
                        KeyframeTrack {
                            MoveKeyframe(calm ? CGFloat.zero : CGFloat(model.slideStep) * 36)
                            CubicKeyframe(CGFloat.zero, duration: Timing.commandSwap)
                        }
                    }
            }
        }
        .allowsHitTesting(false)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(model.card.map { "Run " + $0.label } ?? "No command")
        .accessibilityValue(stage.center == .done ? "done" : stage.center == .loader || stage.ghost ? "running" : stage.red ? "failed" : "")
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { model.tap(held: true) }
        .accessibilityAction(named: "Next command") { model.move(1) }
        .accessibilityAction(named: "Previous command") { model.move(-1) }
    }

    private var moving: Bool { model.holdStart != nil || model.abortStart != nil || model.stage.ghost }

    private func fill(_ now: Date) -> Double {
        (model.holdStart ?? model.abortStart).map { min(1, max(0, now.timeIntervalSince($0) / Timing.hold)) } ?? 0
    }

    /// Le bord cyan : ce qui reste d'une minuterie, ou un état en cours du PC.
    private func drain(_ now: Date) -> Double {
        if let timer = model.countdown { return max(0, timer.due.timeIntervalSince(now) / timer.total) }
        return model.bsodLive || model.onBlackout && model.blackoutSince != nil ? 1 : 0
    }

    private func clock(_ timer: CommandModel.Timer) -> some View {
        VStack(spacing: 0) {
            TimelineView(.periodic(from: timer.due - timer.total, by: 1)) { time in
                let left = Format.countdown(timer.due.timeIntervalSince(time.date))
                Text(left).font(Typeface.pixel(left.count > 5 ? 60 : 84).font).foregroundStyle(Palette.craie)
            }
            Text(verbatim: "\\\\" + (timer.action + " at " + Format.hour(timer.due)).uppercased()).font(Typeface.mono(14).font).foregroundStyle(Palette.cyan)
        }
        .lineLimit(1)
    }
}

/// ABORT : un losange rouge collé sous l'hexagone, à tenir 0,5 s. Tenu, il n'est plus que tracé.
private struct AbortDiamond: View {
    static let height = Hex.tile

    let model: CommandModel
    @GestureState private var touching = false

    var body: some View {
        let busy = model.abortStart != nil
        let size = CGSize(width: Hex.tile * Hex.halfWidth * 2, height: Self.height)
        ZStack {
            Diamond().fill(busy ? Palette.noir : Palette.alerte)
            if busy { Diamond().stroke(Palette.alerte, lineWidth: Hex.line).padding(1) }
            Text("ABORT").font(Typeface.pixel(50).font).foregroundStyle(busy ? Palette.alerteTexte : Palette.craie)
        }
        .frame(width: size.width, height: size.height)
        .contentShape(Diamond())
        .gesture(
            DragGesture(minimumDistance: 0)
                .updating($touching) { _, on, _ in on = true }
                .onChanged { drag in
                    if !Diamond().path(in: CGRect(origin: .zero, size: size)).contains(drag.location) { model.endAbort() }
                    else if drag.translation == .zero { model.startAbort() }
                }
        )
        .onChange(of: touching) { if !touching { model.endAbort() } }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Abort the power timer")
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { model.startAbort() }
    }
}

/// Deux lignes au plus, chacune dans sa couleur.
private struct StatusLines: View {
    let lines: [CommandModel.Line]

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(lines.enumerated()), id: \.offset) { _, line in
                Text(verbatim: line.text).foregroundStyle(line.color).lineLimit(lines.count > 1 ? 1 : 2).minimumScaleFactor(0.7)
            }
        }
        .font(Typeface.mono(Typeface.sp(15)).font)
        .multilineTextAlignment(.center)
        .padding(.horizontal, 20)
        .accessibilityElement(children: .combine)
    }
}

/// Une sortie audio : l'actuelle pleine, la choisie au bord cyan, une autre au bord gris, ou une ligne vide.
private struct OutputRow: View {
    let output: CommandModel.Output?
    let picked: Bool

    var body: some View {
        let on = output?.isCurrent == true
        let ink = on ? Palette.noir : picked ? Palette.cyan : Palette.craie
        HStack(spacing: 10) {
            PixelIcon(name: output?.kind == "headphones" ? "headphones" : output?.kind == "display" ? "screen" : "audio_high", size: 18, tint: on || picked ? ink : nil)
                .opacity(output == nil ? 0 : 1)
            Text(verbatim: output?.name ?? " ").font(Typeface.bold(Typeface.sp(16)).font).foregroundStyle(ink).frame(maxWidth: .infinity, alignment: .leading)
            if let adapter = output?.adapter, !adapter.isEmpty {
                Text(Format.adapter(adapter)).font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(on ? Palette.encreDouce : Palette.brume).fixedSize()
            }
        }
        .lineLimit(1)
        .padding(10)
        .background(on ? Palette.craie : Palette.noir)
        .overlay { Rectangle().strokeBorder(on ? Palette.craie : picked ? Palette.cyan : Palette.trait, lineWidth: picked ? 2 : 1) }
        .contentShape(Rectangle())
    }
}

/// Les mots de la barre-minuteur : ce qui se passe, et la légende.
enum Waiting {
    static func word(_ cmdId: String) -> String {
        switch cmdId {
        case "port_scan", "network_devices": "SCANNING..."
        case "traceroute": "TRACING..."
        case "ping": "PINGING..."
        case "drop_file", "file_get": "TRANSFERRING"
        case "screenshot", "screen_list": "CAPTURING..."
        case "profile", "live_stats", "event_log": "PROFILING..."
        case "process_list", "file_list": "LISTING..."
        case "file_search": "SEARCHING..."
        default: "RUNNING..."
        }
    }

    /// « SMAP · 192.168.1.24 · RUNNING » : l'étiquette, la première valeur saisie, l'étape.
    static func legend(_ def: Catalogue.Command, _ parameters: Json, _ phase: String) -> String {
        let value = def.parameters.compactMap { parameters.text($0.name)?.trimmingCharacters(in: .whitespacesAndNewlines) }.first { !$0.isEmpty }
        let target = value.map { $0.count > 28 ? String($0.prefix(27)) + "…" : $0 }
        return [def.tag, target, phase].compactMap { $0 }.joined(separator: " · ")
    }
}
