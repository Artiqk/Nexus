import SwiftUI

/// Le menu et les pages des commandes d'un PC : ce qu'on y voit, ce qu'on envoie et ce qui revient
/// (ui/SimpleActivity.java et ui/CommandStage.java sur Android).
///
/// Une commande passe par trois états : au repos, en cours, puis son résultat. On la lance en
/// touchant l'icône, ou en la maintenant 0,5 s pour une commande sensible. Quitter sa page ne
/// l'arrête pas (Runs). L'état du PC (minuterie, JAMMER, ce qui joue) est relu à part.
@MainActor @Observable
final class CommandModel {

    enum Phase { case idle, running, result }

    struct Line: Equatable {
        let text: String
        let color: Color
    }

    /// La poignée du bas : elle ouvre le résultat, ou le dernier lancement.
    struct Handle: Equatable {
        let title: String
        let failed: Bool
    }

    /// Ce qu'une page montre en plus de sa carte ; repart de zéro à chaque nouvel état.
    struct Stage {
        enum Center { case icon, blank, loader, done, down }

        var center = Center.icon
        var red = false
        var ghost = false
        /// Le lancement que la barre-minuteur suit, une fois la réponse en retard.
        var waiting: Runs.Entry?
        var lines: [Line] = []
        /// Un message passager, à la place du reste.
        var notice: String?
        var handle: Handle?
    }

    struct Timer: Equatable {
        /// « shutdown », « restart » ou « sleep ».
        let action: String
        let due: Date
        let total: Double
    }

    struct Output: Identifiable, Equatable {
        let id: String
        let name: String
        let adapter: String
        let kind: String
        let isCurrent: Bool
    }

    /// Ce qui couvre les écrans du PC, et jusqu'à quand (nil : jusqu'à l'arrêt).
    struct Jam {
        let mode: JamMode
        let since: Date
        let due: Date?
        let screens: Int

        /// nil si rien n'est affiché.
        init?(_ json: Json, now: Date = .now) {
            guard json.bool("up") == true, let mode = json.text("mode").flatMap({ JamMode(rawValue: $0) }) else { return nil }
            self.mode = mode
            since = now - Double(json.int("elapsed_s") ?? 0)
            due = json.int("remaining_s").map { now + Double($0) }
            screens = json.int("screens") ?? 0
        }

        /// Le même, à la lecture près.
        func isClose(to other: Jam) -> Bool {
            mode == other.mode && screens == other.screens && (due == nil) == (other.due == nil) && abs(since.timeIntervalSince(other.since)) <= 2
        }
    }

    static let minutes = 5...180
    private static let clipboardEmpty = "your clipboard is empty"

    // MARK: - L'état

    private(set) var agent: Agent
    /// Hors ligne, case touchée : la demande est partie. Puis le nombre de fois où le PC n'était toujours pas là.
    private(set) var checking = false
    private(set) var misses = 0
    private(set) var cards: [Card] = []
    private(set) var index = 0
    private(set) var phase = Phase.idle
    private(set) var stage = Stage()
    /// Le menu couvre la page.
    var menuOpen = true
    private var unreachable = false
    private(set) var routines: [Routine] = []

    /// Sous le doigt, l'écran s'inverse.
    private(set) var inverted = false
    private var invertedAt = Date.distantPast
    /// HOLD TO RUN et ABORT : début du maintien.
    private(set) var holdStart: Date?
    private(set) var abortStart: Date?
    /// Changent quand l'icône, l'étiquette ou la carte doivent s'animer.
    private(set) var iconGlitch = 0
    private(set) var labelGlitch = 0
    private(set) var slides = 0
    private(set) var slideStep = 0
    private(set) var waveStart: Date?
    /// La page demande le clavier.
    private(set) var focusRequest = 0
    var typing = false

    /// Ce qui a été tapé pour chaque carte, gardé quand on change de carte.
    private var drafts: [String: String] = [:]
    private(set) var level = 50
    /// Le niveau du PC, et vrai si on a déjà choisi le sien.
    private(set) var currentLevel: Int?
    private var levelPicked = false
    private(set) var timerOn: Set<String> = []
    private(set) var timerMinutes = 30
    private var reversed: Set<String> = []
    private var smiler = Prefs.smiler
    private var jamMode = Prefs.jamMode
    private var shellConsole = Prefs.shellConsole
    private(set) var screenCount = 0
    private(set) var screens = ""

    /// Les sorties audio ; gardées d'une page à l'autre, pour que rien ne saute à l'arrivée.
    private(set) var outputs: [Output]?
    private var outputChoice: String?
    private(set) var track: Track?
    private(set) var timer: Timer?
    /// Ce qui couvre les écrans du PC.
    private(set) var jam: Jam?

    /// Le lancement que cette page montre ; les autres continuent dans Runs.
    private(set) var current: Runs.Entry?
    /// La case du menu rejoint encore la page : le lancement se montre à l'arrivée.
    private var arriving = false
    private var lastCommand: Command?
    private var lastRuns: [String: Command] = [:]
    private var lastRunAsked: Set<String> = []
    private var holdSent = false
    private var stopSound: (() -> Void)?
    /// Changent à chaque nouvel état : un minuteur d'un ancien état ne fait plus rien.
    private var generation = 0
    private var stageGeneration = 0
    private var reads = Reads()
    private var closed = false
    /// Le PC a changé pendant un envoi ou un résultat : les cartes attendent d'être refaites.
    private var stale = false
    /// La ligne rouge réclame une saisie.
    private var missing = false

    init(_ agent: Agent) {
        self.agent = agent
        cards = Card.build(Session.shared.catalogue, agent, Prefs.cardOrder)
        // Rien à choisir : la page dit pourquoi
        menuOpen = canBrowse
    }

    /// La page paraît. À part : SwiftUI recrée la vue, donc un modèle de trop, à chaque passage.
    func start() {
        guard Runs.shared.screen !== self else { return }
        Runs.shared.screen = self
        if !menuOpen { show() }
    }

    var card: Card? { cards.indices.contains(index) ? cards[index] : nil }
    var canBrowse: Bool { agent.isOnline && !cards.isEmpty }

    // MARK: - Ce que la page montre

    var info: String { unreachable ? "server unreachable" : Format.status(agent) }
    var trouble: Bool { unreachable || !agent.isOnline }
    var counter: String { String(format: " · %02d/%02d", index + 1, cards.count) }
    var toPhone: Bool { card.map { $0.toPhone != nil && reversed.contains($0.id) } ?? false }
    var hasTimer: Bool { card.map { timerOn.contains($0.id) } ?? false }

    /// La minuterie du PC est celle de cette carte : l'hexagone devient son horloge.
    var countdown: Timer? { phase == .idle && agent.isOnline && timer?.action == card?.def.id ? timer : nil }
    private var isJammer: Bool { card?.def.id == CommandIds.jammer }
    /// Le JAMMER de cette page couvre les écrans du PC.
    private var jamShown: Bool { jam != nil && agent.isOnline && isJammer }
    var jamLive: Bool { jamShown && phase != .result }
    var onMedia: Bool { card.map { CommandIds.media.contains($0.def.id) } ?? false }
    /// La commande en cours qu'ABORT peut arrêter : dès que son chargeur est là, si l'agent sait le faire.
    private var abortable: Runs.Entry? {
        guard phase == .running, agent.canAbort, let entry = stage.waiting, entry.requestId != nil, !entry.aborting else { return nil }
        return entry
    }
    /// ABORT sous l'hexagone : pour une minuterie, ou pour la commande en cours.
    var showsAbort: Bool { countdown != nil || abortable != nil }
    private var isUpdate: Bool { card?.def.id == CommandIds.agentUpdate }
    /// UPDATE tourne sur cette page : le PC part puis revient, son titre reste.
    var updating: Bool { isUpdate && phase == .running }
    /// « 1.5.0 TO 1.6.0 », depuis la version d'avant même si la nouvelle est déjà là.
    var updateSpan: String { "\((current?.before ?? agent).version ?? "?") TO \(card?.preset.text("version") ?? "?")" }
    var isShell: Bool { card?.def.id == CommandIds.shell }
    /// SHELL en mode CONSOLE : l'icône ouvre la console au lieu d'envoyer.
    var console: Bool { isShell && shellConsole }
    /// RUN choisit aussi son interpréteur ; en CONSOLE, le choix est dans la console.
    var choosesShell: Bool { isShell && !shellConsole && agent.canPowerShell }
    /// L'icône ouvre une page (la console, la liste de LAUNCH) : rien ne change sur le PC, un simple toucher suffit.
    private var opensPage: Bool { console || card?.opensApps == true || card?.isCipher == true }
    /// SEC_CHAT : une ligne est ouverte avec ce PC.
    var lineOpen: Bool { card?.isCipher == true && agent.isOnline && CipherSession.of(agent).isOpen }

    /// Rien à régler hors ligne, ni pendant qu'un état du PC est affiché.
    var hasSettings: Bool { agent.isOnline && countdown == nil && !jamLive }

    /// Les modes de la page, dans l'ordre du rail ; vide si elle n'en a pas.
    var modes: [String] {
        guard let card else { return [] }
        if isJammer { return JamMode.allCases.map(\.label) }
        if isShell { return ["RUN", "CONSOLE"] }
        if card.def.parameter(.face) != nil { return ["HOWLER", "SMILER"] }
        return card.toPhone != nil ? ["PHONE > PC", "PC > PHONE"] : []
    }

    var mode: Int {
        if isJammer { return JamMode.allCases.firstIndex(of: jamMode) ?? 0 }
        if isShell { return shellConsole ? 1 : 0 }
        return (card?.def.parameter(.face) != nil ? smiler : toPhone) ? 1 : 0
    }

    /// L'icône de la page : celle du mode, sinon celle du catalogue.
    var icon: String {
        if isJammer { return (jam?.mode ?? jamMode).icon }
        if isShell, !shellConsole { return "prompt" }
        return card?.def.icon ?? "warning"
    }

    /// La sortie que l'icône choisira : celle touchée, sinon la suivante après l'actuelle.
    var nextOutput: Output? {
        guard let outputs, outputs.count > 1 else { return nil }
        if let picked = outputs.first(where: { $0.id == outputChoice && !$0.isCurrent }) { return picked }
        let at = outputs.firstIndex(where: \.isCurrent) ?? 0
        return (1...outputs.count).map { outputs[(at + $0) % outputs.count] }.first { !$0.isCurrent }
    }

    var draft: String { card.flatMap { drafts[$0.id] } ?? "" }

    func setDraft(_ text: String) {
        guard let card, let input = card.input else { return }
        drafts[card.id] = String(text.prefix(input.max > 0 ? input.max : 2000))
        // « type … first » n'est plus vrai
        if missing, !text.isEmpty { hint() }
    }

    // MARK: - Une carte, au repos

    private func reset() {
        stageGeneration += 1
        stage = Stage()
        missing = false
        invert(false)
        endHold()
        endAbort()
    }

    private func say(_ text: String, _ color: Color = Palette.brume) {
        stage.lines = text.split(separator: "\n").map { Line(text: String($0), color: color) }
    }

    /// Affiche la carte courante, au repos.
    private func show(glitch: Bool = false) {
        generation += 1
        leaveRun()
        phase = .idle
        lastCommand = nil
        reset()
        guard agent.isOnline else {
            stage.center = .down
            return say("tap to check again")
        }
        guard let card else {
            iconGlitch += 1
            return say("this PC accepts none of\nthe catalogue commands")
        }
        hint()
        // Son dernier lancement dit « done » même si l'ancienne version est revenue
        if !isUpdate, !card.isCipher { showLastRun(card) }
        if glitch {
            iconGlitch += 1
            labelGlitch += 1
        }
        switch card.input?.kind {
        case .percent: readLevel(card)
        case .audioDevice: readOutputs(card)
        case .screens: readScreens()
        default: break
        }
    }

    /// Ce qu'il faut faire, sous l'icône.
    private func hint() {
        missing = false
        guard let card else { return }
        if isUpdate {
            stage.lines = [Line(text: "\\\\" + updateSpan, color: Palette.craie), Line(text: card.def.isHeld ? "hold to update" : "tap to update", color: Palette.brume)]
            return
        }
        let input = card.input
        var color = Palette.brume
        var what = "tap the icon to run"
        if isJammer {
            what = jamMode.what + "\n" + (hasTimer ? "for \(timerMinutes) min · " : "") + "tap the icon to jam"
        } else if console {
            what = "tap the icon to open the console\nfolder kept · history"
        } else if card.isCipher {
            what = "tap to open the line\na chat window opens on the PC"
        } else if card.opensApps {
            what = "tap the icon to choose an app"
        } else if toPhone {
            what = "tap the icon to copy the PC clipboard"
        } else if card.sendsClipboard {
            // Lire le presse-papiers ferait demander l'autorisation à iOS à chaque passage : on
            // regarde seulement s'il contient du texte
            what = UIPasteboard.general.hasStrings ? "tap the icon to paste it on the PC" : Self.clipboardEmpty
        } else if card.def.id == CommandIds.fileList {
            what = "tap the icon to browse the PC"
        } else if let input {
            let label = input.label.lowercased()
            switch input.kind {
            case .percent: what = "drag to choose, then tap the icon"
            case .minutes:
                if hasTimer {
                    what = "\(card.def.label.lowercased()) in \(timerMinutes) min · tap the icon"
                    if let timer, timer.action != card.def.id {
                        what = "replaces the \(timer.action) set for \(Format.hour(timer.due))\n" + what
                        color = Palette.alerteTexte
                    }
                }
            case .audioDevice: what = outputHint
            case .screens: break
            default:
                what = input.required || input.hint.isEmpty ? "\(label)\(input.required ? "" : " (optional)"), then tap the icon"
                    : "\(input.hint.lowercased().replacingOccurrences(of: ".", with: ""))\nor type \(label), then tap the icon"
            }
        }
        if isJammer, card.def.isHeld { what = what.replacingOccurrences(of: "tap the icon", with: "hold " + Format.tenths(Timing.hold)) }
        if card.def.isHeld, !opensPage { what = what.replacingOccurrences(of: "tap the icon", with: "hold the icon") }
        say(what, color)
    }

    private var outputHint: String {
        guard let outputs else { return "> reading the outputs" }
        if outputs.isEmpty { return "no audio output found" }
        if outputs.count == 1 { return "only one output on this PC" }
        return nextOutput.map { "tap the icon to switch to \($0.name)\nor tap another output" } ?? "tap an output to choose it"
    }

    /// Un message passager en rouge, puis la page d'avant revient.
    private func notice(_ text: String) {
        stage.notice = text
        iconGlitch += 1
        laterOnStage(Timing.notice) { self.stage.notice = nil }
    }

    /// Fait quelque chose plus tard, si la page montre encore le même état.
    private func later(_ seconds: Double, _ action: @escaping () -> Void) {
        let mine = generation
        Task {
            try? await Task.sleep(for: .seconds(seconds))
            if mine == generation, !closed { action() }
        }
    }

    private func laterOnStage(_ seconds: Double, _ action: @escaping () -> Void) {
        let mine = stageGeneration
        Task {
            try? await Task.sleep(for: .seconds(seconds))
            if mine == stageGeneration, !closed { action() }
        }
    }

    // MARK: - Les réglages d'une page

    /// Glisser de côté : d'abord les modes de la page, puis la commande d'à côté.
    func swipe(_ step: Int) {
        guard phase != .running, hasSettings, modes.indices.contains(mode + step) else { return move(step) }
        Haptics.tick()
        setMode(mode + step)
        slideStep = step
        slides += 1
    }

    func move(_ step: Int) {
        guard phase != .running, cards.count > 1 else { return }
        Haptics.tick()
        index = (index + step + cards.count) % cards.count
        show(glitch: true)
        slideStep = step
        slides += 1
        arrive(tapped: false)
    }

    func setLevel(_ value: Int) {
        level = value
        levelPicked = true
    }

    func setMinutes(_ value: Int) {
        timerMinutes = value
        hint()
    }

    func toggleTimer() {
        guard let card else { return }
        timerOn.formSymmetricDifference([card.id])
        hint()
    }

    func setMode(_ value: Int) {
        guard let card, phase != .running, modes.indices.contains(value) else { return }
        let second = value == 1
        if isJammer {
            jamMode = JamMode.allCases[value]
            Prefs.jamMode = jamMode
        } else if isShell {
            shellConsole = second
            Prefs.shellConsole = second
        } else if card.def.parameter(.face) != nil {
            smiler = second
            Prefs.smiler = second
        } else if second {
            reversed.insert(card.id)
        } else {
            reversed.remove(card.id)
        }
        show()
    }

    func setPowerShell(_ on: Bool) {
        guard phase != .running else { return }
        ShellChoice.shared.set(on)
        show()
    }

    /// Toucher une sortie la choisit ; c'est l'icône qui bascule.
    func choose(_ output: Output) {
        guard phase != .running else { return }
        if output.isCurrent { return notice("already the output") }
        outputChoice = output.id
        if phase == .result { show() } else { hint() }
    }

    func setScreens(_ value: String) {
        screens = value
        Prefs.setScreens(agent.id, value)
    }

    func needOneScreen() { if phase != .running { notice("at least one screen") } }

    /// PASTE : iOS peut demander d'autoriser la lecture.
    func pasteDraft() {
        guard let text = UIPasteboard.general.string?.trimmingCharacters(in: .whitespacesAndNewlines), !text.isEmpty else { return }
        setDraft(text)
    }

    /// Le presse-papiers a pu changer pendant qu'on était ailleurs.
    func clipboardMayHaveChanged() { if phase == .idle, card?.sendsClipboard == true, !toPhone { hint() } }

    // MARK: - Les gestes

    /// Une fois à jour, UPDATE reste affichée mais n'a plus rien à envoyer.
    var canPress: Bool { phase != .running && card != nil && agent.isOnline && countdown == nil && (!isUpdate || agent.update != nil) }

    /// Le doigt se pose sur l'icône, ou la quitte.
    func press(_ down: Bool) {
        invert(down && !calm)
        if down {
            holdSent = false
            if let card, card.def.isHeld, !opensPage, !jamShown, canPress { startHold(card) }
        } else if holdStart != nil {
            // Lâché trop tôt, ou sorti de l'hexagone : rien ne part
            endHold()
            if let card { say("hold \(Format.tenths(Timing.hold)) to \(isJammer ? "jam" : card.label.lowercased())", Palette.alerteTexte) }
        }
    }

    private func invert(_ on: Bool) {
        if on {
            inverted = true
            invertedAt = .now
            return
        }
        guard inverted else { return }
        let since = invertedAt
        Task {
            try? await Task.sleep(for: .seconds(max(0, Timing.inverted - Date.now.timeIntervalSince(since))))
            // Un nouvel appui a pu commencer entre-temps
            if invertedAt == since { inverted = false }
        }
    }

    private func startHold(_ card: Card) {
        let start = Date.now
        holdStart = start
        stopSound = Sfx.hold()
        say("> hold to " + (isJammer ? "jam" : card.label.lowercased()), Palette.alerteTexte)
        Task {
            try? await Task.sleep(for: .seconds(Timing.hold))
            guard holdStart == start, !closed else { return }
            // Le son va au bout : seul un maintien rompu le coupe
            stopSound = nil
            holdStart = nil
            holdSent = true
            invert(false)
            Haptics.granted()
            tap(held: true)
        }
    }

    private func endHold() {
        holdStart = nil
        stopSound?()
        stopSound = nil
    }

    /// Le doigt se lève sur l'icône. Déjà partie à la fin du maintien : rien de plus.
    func release() {
        if holdSent { holdSent = false } else { tap() }
    }

    func tap(held: Bool = false) {
        if !agent.isOnline, phase != .running { return check() }
        guard agent.isOnline, let card, !menuOpen, !isUpdate || agent.update != nil else { return iconGlitch += 1 }
        if phase == .running || countdown != nil { return }
        if jamShown { return stopJam() }
        if console {
            return Router.shared.push(.shell(agent))
        }
        if card.opensApps { return Router.shared.push(.launch(agent)) }
        if card.isCipher {
            // Ici, pas quand la page paraît : iOS peut le redire en la fermant, et la ligne coupée se rouvrait
            CipherSession.of(agent).start()
            return Router.shared.push(.cipher(agent))
        }
        if card.def.isHeld, !held { return iconGlitch += 1 }
        if toPhone, let id = card.toPhone, let def = Session.shared.catalogue?.command(id) { return send(card, def, [:]) }

        var parameters = card.preset
        // HOWLER ne s'envoie pas : c'est le visage par défaut, et un ancien agent refuse « face »
        if let face = card.def.parameter(.face), smiler { parameters[face.name] = "smiler" }
        if isShell, ShellChoice.shared.applies(to: agent) { parameters["shell"] = "powershell" }
        if let mode = card.def.parameter(.jam) { parameters[mode.name] = jamMode.rawValue }
        if let input = card.input {
            switch input.kind {
            case .percent: parameters[input.name] = String(level)
            case .minutes: if hasTimer { parameters[input.name] = String(timerMinutes) }
            case .screens: if screenCount > 1, !screens.isEmpty { parameters[input.name] = screens }
            case .audioDevice:
                guard let output = nextOutput else { return notice(outputs == nil ? "still reading the outputs" : "no other output to switch to") }
                parameters[input.name] = output.id
            default:
                let text = card.sendsClipboard ? UIPasteboard.general.string ?? "" : draft.trimmingCharacters(in: .whitespacesAndNewlines)
                if card.sendsClipboard, text.isEmpty { return notice(Self.clipboardEmpty) }
                if card.sendsClipboard, input.max > 0, text.count > input.max { return notice("too long: \(input.max) characters at most") }
                if text.isEmpty, input.required {
                    say("type \(input.label.lowercased()) first", Palette.alerteTexte)
                    missing = true
                    iconGlitch += 1
                    focusRequest += 1
                    return
                }
                if !text.isEmpty { parameters[input.name] = text }
            }
        }
        send(card, card.def, parameters)
    }

    // MARK: - Envoi

    private func send(_ card: Card, _ def: Catalogue.Command, _ parameters: Json) {
        // Le son à l'envoi ; un résultat réussi est muet, la case cyan suffit
        Sfx.send()
        leaveRun()
        phase = .running
        generation += 1
        lastCommand = nil
        let entry = Runs.Entry(agent: agent, card: card, def: def, parameters: parameters)
        current = entry
        showSending(entry, after: Timing.loaderAfter)
        if Prefs.waveStyle > 0, !calm { waveStart = .now }
        Runs.shared.start(entry)
    }

    /// Parti : un triangle pâle tourne derrière l'icône. Sans réponse après 1 s, le chargeur prend
    /// sa place, avec le temps écoulé.
    private func showSending(_ entry: Runs.Entry, after delay: Double) {
        reset()
        stage.ghost = true
        say("> sending")
        later(delay) {
            guard self.phase == .running, entry === self.current else { return }
            self.stage.ghost = false
            self.stage.center = self.isUpdate ? .icon : .loader
            self.stage.waiting = entry
        }
    }

    /// La page montre autre chose : la commande continue, son résultat attendra dans le menu.
    private func leaveRun() {
        current = nil
        arriving = false
    }

    /// La page d'une carte s'ouvre. Une commande qui tourne encore y reprend son chargeur ; une
    /// commande finie s'y montre si on a touché sa case. En glissant d'une page à l'autre, LAST RUN
    /// suffit : rien ne s'ouvre tout seul.
    private func arrive(tapped: Bool) {
        guard let card, agent.isOnline, let entry = Runs.shared.get(agent.id, card.id), !entry.over || tapped else { return }
        current = entry
        arriving = true
        phase = .running
        later(tapped && !calm ? Timing.menuFlash + Timing.menuGrow + 0.03 : 0) {
            guard entry === self.current else { return }
            self.arriving = false
            if entry.over { return self.deliver(entry) }
            self.showSending(entry, after: max(0, Timing.loaderAfter + entry.started.timeIntervalSinceNow))
        }
    }

    /// Une commande de ce PC a fini (Runs). Vrai si l'écran le montre déjà.
    func ended(_ entry: Runs.Entry) -> Bool {
        if entry === current {
            if !arriving { deliver(entry) }
            return true
        }
        if let command = entry.command {
            lastRuns[entry.key] = command
            if !command.isFailed { read(command) }
        }
        return menuOpen && cards.contains { $0.id == entry.key && $0.category.id == menuCategory }
    }

    /// La catégorie que le menu montre.
    @ObservationIgnored var menuCategory: String?

    private func deliver(_ entry: Runs.Entry) {
        Runs.shared.remove(entry)
        current = nil
        if let command = entry.command, !command.isFailed { return succeeded(command) }
        phase = .result
        lastCommand = entry.command
        if let error = entry.error, Router.shared.handle(error, agent) { return }
        if let command = entry.command, command.isAborted { return aborted(command, held: entry.def.isHeld) }
        Sfx.failure()
        reset()
        if entry.error?.code == AgentUpdate.failed {
            stage.lines = [Line(text: "\\\\UPDATE FAILED", color: Palette.alerteTexte),
                           Line(text: (entry.before.version ?? "the old version") + " is back · " + (entry.def.isHeld ? "hold" : "tap") + " to retry", color: Palette.brume)]
            refresh()
            return
        }
        stage.red = true
        if let command = entry.command {
            remember(command)
            stage.handle = Handle(title: "FAILED · DETAILS", failed: true)
            autoOpen(command)
        } else if let error = entry.error {
            // Refusée par le serveur, ou réseau coupé : pas de détails, le code et le message à la place
            say(error.code + "\n" + error.message, Palette.alerteTexte)
        }
        iconGlitch += 1
        blink(4, after: Timing.failureBlinkFirst)
        // Le PC est peut-être parti : l'éclair n'attend pas la prochaine lecture
        later(Timing.afterResultRefresh) { self.refresh() }
    }

    /// Arrêtée exprès : ni rouge ni son d'échec.
    private func aborted(_ command: Command, held: Bool) {
        remember(command)
        reset()
        iconGlitch += 1
        stage.lines = [Line(text: "\\\\ABORTED · " + Format.duration(command.took), color: Palette.craie),
                       Line(text: (held ? "hold" : "tap") + " the icon to run it again", color: Palette.brume)]
    }

    /// L'icône rouge clignote deux fois.
    private func blink(_ left: Int, after delay: Double) {
        guard left > 0 else { return }
        laterOnStage(delay) {
            self.stage.center = self.stage.center == .icon ? .blank : .icon
            self.blink(left - 1, after: Timing.failureBlink)
        }
    }

    private func succeeded(_ command: Command) {
        phase = .result
        lastCommand = command
        remember(command)
        reset()
        let result = command.object
        if let volume = result?.int("volume") { currentLevel = volume }
        if command.cmdId == CommandIds.clipboardGet, let text = result?.text("text") {
            UIPasteboard.general.string = text
            say("> copied to your phone · " + Format.plural(text.count, "char"), Palette.craie)
        }
        stage.handle = Handle(title: "DETAILS", failed: false)
        labelGlitch += 1
        // La case cyan et la coche, puis l'icône revient
        stage.center = .done
        laterOnStage(Timing.doneFlash) { self.stage.center = .icon }

        if isUpdate {
            stage.handle = nil
            stage.lines = [Line(text: "\\\\UPDATED · " + (card?.preset.text("version") ?? ""), color: Palette.cyan), Line(text: "the agent is back", color: Palette.brume)]
            refresh()
            return
        }
        read(command)
        if command.cmdId == CommandIds.jammer || result?.object("timer") != nil {
            // Après la case cyan, la page montre le nouvel état du PC
            later(Timing.stateAfter) { if self.phase == .result { self.show() } }
        }
        if command.cmdId == CommandIds.audioOutputSet, let card {
            outputChoice = nil
            later(Timing.stateAfter) { self.readOutputs(card) }
        }
        if CommandIds.media.contains(command.cmdId) { later(Timing.nowPlayingAfter) { self.readTrack() } }
        if ResultPages.has(command.cmdId), Prefs.openPage { ResultPages.open(command, agent) } else { autoOpen(command) }
        later(Timing.afterResultRefresh) { self.refresh() }
    }

    /// Le nouvel état du PC, dit par la commande elle-même.
    private func read(_ command: Command) {
        guard let result = command.object else { return }
        if command.cmdId == CommandIds.jammer {
            reads.outdate(CommandIds.jammerStatus)
            setJam(result, fromPc: false)
        }
        if CommandIds.power.contains(command.cmdId) {
            reads.outdate(CommandIds.timerStatus)
            setTimer(result.object("timer"))
        }
    }

    private func remember(_ command: Command) {
        if let card { lastRuns[card.id] = command }
    }

    // MARK: - Le volet

    /// Le résultat affiché, ou le dernier lancement.
    func details() {
        guard let card, let command = lastCommand ?? lastRuns[card.id] else { return }
        CommandPanel.show(command, agent)
    }

    /// Le réglage « Open the panel by itself » : le résultat complet s'ouvre tout seul, un instant après la fin.
    private func autoOpen(_ command: Command) {
        guard Prefs.autoPanel else { return }
        later(Timing.autoDetails) { CommandPanel.show(command, self.agent) }
    }

    /// LAST RUN : le dernier lancement de la carte, gardé par le serveur (sauf les applications, qui
    /// partagent une même commande).
    private func showLastRun(_ card: Card) {
        if let known = lastRuns[card.id] { return lastRun(card, known) }
        guard card.id == card.def.id, lastRunAsked.insert(card.id).inserted, let api = Session.shared.api else { return }
        let mine = generation
        Task {
            do {
                let found = try await api.commands("?agent_id=\(agent.id)&cmd_id=\(card.def.id)&limit=1").first
                guard let found, found.isFinished, lastRuns[card.id] == nil else { return }
                lastRuns[card.id] = found
                if mine == generation, phase == .idle { lastRun(card, found) }
            } catch let error as ApiError {
                lastRunAsked.remove(card.id)
                _ = Router.shared.handleRevoked(error)
            }
        }
    }

    private func lastRun(_ card: Card, _ command: Command) {
        stage.handle = Handle(title: "LAST RUN" + (command.isAborted ? " · ABORTED" : command.isFailed ? " · FAILED" : ""), failed: command.isFailed && !command.isAborted)
        // La dernière saisie revient dans le champ ; ce qu'on a déjà tapé gagne
        if drafts[card.id] == nil, !typing, let value = card.lastTyped(command.parameters) {
            drafts[card.id] = value
        }
    }

    // MARK: - Le menu

    /// Ce qu'une case du menu lancée sur place montre : blanche en attendant, puis la coche.
    enum Shot { case sent, done }
    private(set) var shots: [String: Shot] = [:]

    /// MEDIA : la case part d'un toucher, sans ouvrir sa page. Pas si la commande se tient.
    func isInstant(_ card: Card) -> Bool { CommandIds.instant.contains(card.def.id) && !card.def.isHeld }

    /// Lance une case sur place. Chaque toucher compte, même avant la réponse du précédent.
    func shoot(_ card: Card) {
        Sfx.send()
        shots[card.id] = .sent
        Task {
            do {
                let command = try await Runner.run(agentId: agent.id, cmdId: card.def.id, parameters: card.preset)
                lastRuns[card.id] = command
                if command.isFailed { return missed(card, command.errorCode) }
                shots[card.id] = .done
                try await Task.sleep(for: .seconds(Timing.doneFlash))
                shots[card.id] = nil
                if !closed { readTrack() }
            } catch let error as ApiError {
                shots[card.id] = nil
                if closed || Router.shared.handle(error, agent) { return }
                missed(card, error.code)
            } catch { shots[card.id] = nil }
        }
    }

    private func missed(_ card: Card, _ code: String?) {
        shots[card.id] = nil
        Sfx.failure()
        Router.shared.notify([card.tag + " failed", code].compactMap { $0 }.joined(separator: " · "))
    }

    /// Une case du menu touchée.
    func open(_ position: Int) {
        index = position
        show()
        arrive(tapped: true)
    }

    /// Retour au menu. Faux s'il n'y a rien à choisir.
    func backToMenu() -> Bool {
        guard !menuOpen, canBrowse else { return false }
        // Une commande tourne encore : sa page revient au repos, elle continue dans le menu
        if current != nil { show() }
        menuOpen = true
        return true
    }

    /// L'état en cours d'une case, en cyan à la place de son nom.
    func accent(_ position: Int, _ now: Date) -> String? {
        let card = cards[position]
        if let timer, timer.action == card.def.id { return Format.countdown(timer.due.timeIntervalSince(now)) }
        if let jam, card.def.id == CommandIds.jammer { return jam.due.map { Format.countdown($0.timeIntervalSince(now)) } ?? "ON_" + Format.elapsed(now.timeIntervalSince(jam.since)) }
        if card.isCipher, CipherSession.of(agent).isOpen {
            let line = CipherSession.of(agent)
            return line.unread > 0 ? "\(line.unread)_NEW" : Format.elapsed(now.timeIntervalSince(line.opened))
        }
        guard let run = Runs.shared.get(agent.id, card.id), !run.over, run !== current else { return nil }
        return Format.elapsed(now.timeIntervalSince(run.started))
    }

    var hasAccents: Bool { timer != nil || jam != nil || CipherSession.of(agent).isOpen || Runs.shared.of(agent.id).contains { !$0.over } }

    /// Une commande finie attend dans sa case : vrai si elle a échoué.
    func outcome(_ card: Card) -> Bool? {
        guard let run = Runs.shared.get(agent.id, card.id), run.over, run !== current else { return nil }
        return run.isFailed
    }

    // MARK: - Le PC, relu tant que la page est devant

    func live() async {
        refresh()
        readState()
        loadRoutines()
        while !Task.isCancelled {
            tick()
            try? await Task.sleep(for: .seconds(0.5))
        }
    }

    private func tick() {
        if reads.isDue("agents", every: Timing.agentRefresh) { refresh() }
        if let timer, timer.due <= .now {
            self.timer = nil
            if phase == .idle, card?.def.id == timer.action { show() }
        }
        if let due = jam?.due, due <= .now {
            jam = nil
            jamStopped()
        }
        if jam != nil, reads.isDue(CommandIds.jammerStatus, every: Timing.stateRefresh) { readJam() }
        if trackShown, reads.isDue(CommandIds.nowPlaying, every: Timing.nowPlaying) { readTrack() }
    }

    func close() {
        closed = true
        endHold()
        endAbort()
        leaveRun()
        if Runs.shared.screen === self { Runs.shared.screen = nil }
    }

    /// Hors ligne, case touchée : on redemande au serveur tout de suite.
    private func check() {
        guard !checking else { return }
        // Le PC est tombé pendant un résultat affiché
        if phase != .idle { show() }
        checking = true
        iconGlitch += 1
        Haptics.tap()
        say("> checking", Palette.craie)
        let start = Date.now, asked = refresh()
        Task {
            _ = try? await asked?.value
            try? await Task.sleep(for: .seconds(max(0, Timing.offlineCheck + start.timeIntervalSinceNow)))
            checking = false
            guard !closed, !agent.isOnline else { return }
            misses += 1
            say("still offline\ntap to check again", Palette.alerteTexte)
            Sfx.failure()
        }
    }

    @discardableResult
    private func refresh() -> Task<Void, Error>? {
        guard let api = Session.shared.api else { return nil }
        let ticket = reads.begin("agents")
        return Task {
            defer { reads.end("agents", ticket) }
            do {
                let list = Agent.list(try await api.get("/api/v1/agents"))
                guard !closed, reads.isLatest("agents", ticket) else { return }
                Session.shared.agents = list
                guard let fresh = list.first(where: { $0.id == agent.id }) else {
                    // Révoqué depuis le tableau de bord : retour à la carte
                    Router.shared.notify(agent.name + " was revoked.")
                    return Router.shared.home()
                }
                unreachable = false
                update(fresh)
            } catch let error as ApiError {
                if !closed, reads.isLatest("agents", ticket), !Router.shared.handleRevoked(error) { unreachable = true }
            }
        }
    }

    func update(_ fresh: Agent) {
        if fresh.isOnline != agent.isOnline || fresh.commands != agent.commands || fresh.apps != agent.apps || fresh.update != agent.update { stale = true }
        agent = fresh
        // On ne touche pas à la page pendant un envoi ou un résultat affiché, sauf si le PC est parti après ce résultat
        guard stale, phase == .idle || menuOpen || phase == .result && !fresh.isOnline else { return }
        stale = false
        let open = card?.id
        cards = Card.build(Session.shared.catalogue, fresh, Prefs.cardOrder)
        index = cards.firstIndex { $0.id == open } ?? 0
        show(glitch: true)
        // Rien à choisir : la page dit pourquoi. Commande disparue : au menu, pas sur une autre
        if !canBrowse { menuOpen = false } else if card?.id != open { menuOpen = true }
    }

    private func loadRoutines() {
        guard let api = Session.shared.api else { return }
        Task { if let list = try? await api.get(Routine.path + "?agent_id=" + agent.id) { routines = list.list("routines").map(Routine.init) } }
    }

    private func readState() {
        readTimer()
        readJam()
    }

    /// Une lecture discrète : le résultat, ou nil si le PC ne sait pas ou ne répond pas.
    private func ask(_ cmdId: String) async -> Json? {
        guard agent.isOnline, agent.commands.contains(cmdId) else { return nil }
        guard let command = try? await Runner.run(agentId: agent.id, cmdId: cmdId), !command.isFailed, !closed else { return nil }
        return command.object
    }

    /// Une lecture discrète d'un état qui change : seule la réponse à la plus récente est gardée.
    private func watch(_ cmdId: String, _ then: @escaping @MainActor (Json) -> Void) {
        guard agent.isOnline, agent.commands.contains(cmdId) else { return }
        let ticket = reads.begin(cmdId)
        Task {
            defer { reads.end(cmdId, ticket) }
            if let result = await ask(cmdId), reads.isLatest(cmdId, ticket) { then(result) }
        }
    }

    // MARK: - Volume, sorties, écrans

    private func readLevel(_ card: Card) {
        currentLevel = nil
        Task {
            guard let now = await ask(CommandIds.volumeGet)?.int("volume"), self.card?.id == card.id else { return }
            currentLevel = now
            // Sans choix précédent, le curseur part du niveau actuel
            if !levelPicked, phase == .idle { level = Int((Double(now) / 5).rounded()) * 5 }
        }
    }

    private func readOutputs(_ card: Card) {
        guard agent.commands.contains(CommandIds.audioOutputs) else { return }
        Task {
            let list = await ask(CommandIds.audioOutputs)?.list("outputs")
            guard self.card?.id == card.id, phase != .running else { return }
            guard let list else { return notice("cannot read the outputs") }
            outputs = list.map {
                Output(id: $0.text("id") ?? "", name: $0.text("name") ?? "Output", adapter: $0.text("adapter") ?? "", kind: $0.text("kind") ?? "", isCurrent: $0.bool("default") ?? false)
            }
            if phase == .idle { hint() }
        }
    }

    private func readScreens() {
        screenCount = Prefs.screenCount(agent.id)
        screens = Prefs.screens(agent.id)
        guard screenCount == 0 || reads.isDue(CommandIds.screenList, every: Timing.screenCountFresh) else { return }
        watch(CommandIds.screenList) { [self] json in
            screenCount = json.list("screens").count
            Prefs.setScreenCount(agent.id, screenCount)
        }
    }

    // MARK: - Ce qui joue

    private var trackShown: Bool { menuOpen ? menuCategory == "media" : onMedia }

    func readTrack() {
        guard trackShown else { return }
        watch(CommandIds.nowPlaying) { self.track = Track($0) }
    }

    // MARK: - Minuterie d'alimentation

    private func readTimer() {
        watch(CommandIds.timerStatus) { [self] result in
            let before = timer?.action
            setTimer(result)
            if before != timer?.action, phase == .idle, !menuOpen, let card, CommandIds.power.contains(card.def.id) { show() }
        }
    }

    /// Une description { action, remaining_s, total_s } du PC, ou nil : plus de minuterie.
    private func setTimer(_ json: Json?) {
        guard let json, let action = json.text("action"), let left = json.int("remaining_s"), left > 0 else { return timer = nil }
        timer = Timer(action: action, due: .now + Double(left), total: Double(max(left, json.int("total_s") ?? left)))
    }

    /// ABORT : le losange tenu 0,5 s ; lâché ou quitté avant, rien ne part.
    func startAbort() {
        guard showsAbort, abortStart == nil else { return }
        let start = Date.now, entry = abortable
        abortStart = start
        stopSound = Sfx.hold()
        Task {
            try? await Task.sleep(for: .seconds(Timing.hold))
            guard abortStart == start, !closed else { return }
            stopSound = nil
            if let entry { await abort(entry) } else { await abort() }
        }
    }

    func endAbort() {
        guard abortStart != nil else { return }
        abortStart = nil
        stopSound?()
        stopSound = nil
    }

    /// La commande en cours. La page attend ce que dit le PC : arrêtée, ou finie avant.
    private func abort(_ entry: Runs.Entry) async {
        abortStart = nil
        Haptics.granted()
        do { try await Runs.shared.abort(entry) } catch let error as ApiError {
            if entry === current, !closed { refused(error) }
        } catch {}
    }

    private func abort() async {
        defer { abortStart = nil }
        do {
            let command = try await Runner.run(agentId: agent.id, cmdId: CommandIds.timerAbort)
            if command.isFailed, command.errorCode != "NO_TIMER" { return refused(command) }
            Sfx.granted()
            reads.outdate(CommandIds.timerStatus)
            timer = nil
            show()
            notice("timer aborted")
        } catch let error as ApiError {
            refused(error)
        } catch {}
    }

    private func refused(_ command: Command) {
        Sfx.failure()
        notice([command.errorCode, command.errorMessage].compactMap { $0 }.joined(separator: " · "))
    }

    private func refused(_ error: ApiError) {
        if Router.shared.handle(error, agent) { return }
        Sfx.failure()
        notice(error.isUnreachable ? "server unreachable" : error.code)
    }

    // MARK: - JAMMER

    private func readJam() {
        watch(CommandIds.jammerStatus) { self.setJam($0, fromPc: true) }
    }

    /// Une description { up, mode, elapsed_s, remaining_s, screens } du PC ; fromPc : lue, pas après un envoi d'ici.
    private func setJam(_ json: Json, fromPc: Bool) {
        let was = jam
        jam = Jam(json)
        // Relue toutes les 5 s : l'horloge ne saute pas pour une fraction de seconde
        if let was, let now = jam, was.isClose(to: now) { jam = was }
        guard jam == nil, was != nil, fromPc else { return }
        jamStopped()
    }

    /// Arrêté sans ce téléphone : la durée est passée, le PC a perdu le serveur, ou un autre téléphone l'a fait.
    private func jamStopped() {
        guard phase == .idle, !menuOpen, isJammer else { return }
        show()
        stage.lines = [Line(text: "\\\\STOPPED · " + Format.hour(.now), color: Palette.craie), Line(text: "hold the icon to run it again", color: Palette.brume)]
    }

    private func stopJam() {
        Sfx.send()
        phase = .running
        generation += 1
        Task {
            defer { if phase == .running { phase = .idle } }
            do {
                let command = try await Runner.run(agentId: agent.id, cmdId: CommandIds.jammer, parameters: ["mode": "off"])
                if command.isFailed { return refused(command) }
                reads.outdate(CommandIds.jammerStatus)
                jam = nil
                show()
            } catch let error as ApiError {
                refused(error)
            } catch {}
        }
    }

    /// Sous l'hexagone, en cyan : le mode affiché sur le PC, et le temps passé ou restant.
    func jamLines(_ now: Date) -> [Line] {
        guard let jam else { return [] }
        let time = jam.due.map { Format.countdown($0.timeIntervalSince(now)) + " LEFT" } ?? Format.elapsed(now.timeIntervalSince(jam.since))
        return [Line(text: "\\\\" + jam.mode.label + " · " + time, color: Palette.cyan), Line(text: "tap to stop", color: Palette.brume)]
    }

    /// Sous l'hexagone, en cyan : la ligne de SEC_CHAT, restée ouverte.
    func cipherLines(_ now: Date) -> [Line] {
        let line = CipherSession.of(agent)
        return [Line(text: "\\\\LINE OPEN · " + Format.elapsed(max(0, now.timeIntervalSince(line.opened))), color: Palette.cyan),
                Line(text: line.unread > 0 ? "tap to read " + Format.plural(line.unread, "new message") : "tap to go back to the chat", color: Palette.brume)]
    }
}

/// Les commandes qui montrent leur résultat dans leur propre page. Ajouter ici le cmd_id et sa page
/// suffit pour que le résultat l'ouvre.
@MainActor
enum ResultPages {
    /// La page d'un résultat, ou nil si la commande n'en a pas.
    private static let pages: [String: (Command, Agent) -> Screen] = [
        CommandIds.fileList: { .files($1, $0) },
        CommandIds.screenshot: { .shot($1, $0) },
        CommandIds.eavesdrop: { .eavesdrop($1) },
        CommandIds.profile: { .profiler($1, $0) },
        CommandIds.networkDevices: { .devices($1, $0) },
        CommandIds.portScan: { .ports($1, $0) },
        CommandIds.traceroute: { .route($1, $0) },
    ]

    static func has(_ cmdId: String) -> Bool { pages[cmdId] != nil }

    static func open(_ command: Command, _ agent: Agent) {
        if let page = pages[command.cmdId] { Router.shared.push(page(command, agent)) }
    }
}

// MARK: - Les onglets du menu

extension CommandModel {
    struct Tab {
        enum Kind { case commands, routines }

        let kind: Kind
        /// L'identifiant de la catégorie, ou le nom de l'onglet.
        let id: String
        let label: String
        let icon: String
    }

    /// Dessinées pour la barre de l'iPhone : Android ne les a pas, le catalogue garde donc les siennes.
    private static let tabIcons = ["network": "tab_network", "media": "tab_media"]

    /// Les catégories du catalogue, même vides sur ce PC, puis ROUTINES.
    var tabs: [Tab] {
        (Session.shared.catalogue?.categories ?? []).map { Tab(kind: .commands, id: $0.id, label: $0.label, icon: Self.tabIcons[$0.id] ?? $0.icon) }
            + [Tab(kind: .routines, id: "routines", label: "Routines", icon: "routine")]
    }

    /// Le rang des cartes d'un onglet.
    func positions(_ tab: Int) -> [Int] {
        let tab = tabs[tab]
        return tab.kind == .commands ? cards.indices.filter { cards[$0].category.id == tab.id } : []
    }

    func tab(of index: Int) -> Int { tabs.firstIndex { $0.kind == .commands && $0.id == cards[index].category.id } ?? 0 }
    func isMedia(_ tab: Int) -> Bool { tabs[tab].kind == .commands && tabs[tab].id == "media" }

    // Ranger les cases

    /// Range une case dans un onglet, au rang at parmi ses autres cases.
    func place(_ id: String, _ tab: Int, _ at: Int) {
        reorder(Prefs.cardOrder.moving(id, to: tabs[tab].id, at: at, in: cards))
    }

    /// L'ordre du catalogue.
    func resetOrder() { reorder([:]) }

    private func reorder(_ order: CardOrder) {
        Prefs.cardOrder = order
        let open = card?.id
        cards = Card.build(Session.shared.catalogue, agent, order)
        index = cards.firstIndex { $0.id == open } ?? 0
    }

    /// Un onglet paraît ; celui de MEDIA relit tout de suite ce qui joue.
    func showTab(_ tab: Int) {
        menuCategory = tabs[tab].kind == .commands ? tabs[tab].id : nil
        if menuOpen, isMedia(tab) { readTrack() }
    }
}

#if DEBUG
extension CommandModel {
    /// Un résultat affiché, sans passer par le serveur.
    static func finished(_ agent: Agent) -> CommandModel {
        let model = CommandModel(agent)
        model.menuOpen = false
        model.phase = .result
        return model
    }
}
#endif
