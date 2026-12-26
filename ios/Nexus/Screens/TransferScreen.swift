import SwiftUI

/// Les fichiers choisis dans FILES arrivent l'un après l'autre dans le dossier Nexus de l'app Fichiers.
@MainActor @Observable
final class TransferModel {

    enum State { case waiting, running, saved, failed }

    struct Item {
        let file: RemoteFile
        var state = State.waiting
        /// La part arrivée, de 0 à 1.
        var part = 0.0
        /// « file not found »
        var reason = ""
    }

    let agent: Agent
    private let folder: String
    private let onSaved: () -> Void
    private(set) var items: [Item]
    private(set) var running = false
    private(set) var startedAt = Date.now
    private(set) var endedAt: Date?
    /// Le fichier que la liste garde en vue.
    private(set) var shown = 0
    private var work: Task<Void, Never>?
    /// Le temps qu'iOS laisse pour demander le fichier suivant quand on a quitté l'app. Les octets,
    /// eux, arrivent sans elle (Arrivals).
    private var extra = UIBackgroundTaskIdentifier.invalid

    init(_ agent: Agent, _ folder: String, _ files: [RemoteFile], _ onSaved: @escaping () -> Void) {
        self.agent = agent
        self.folder = folder
        self.onSaved = onSaved
        items = files.map { Item(file: $0) }
    }

    var total: Int { RemoteFile.total(items.map(\.file)) }
    /// Ce qui n'est pas encore arrivé.
    var left: Int { items.filter { $0.state != .saved }.count }

    var caption: String { "\(running ? shown + 1 : items.count)/\(items.count) · " + Format.bytes(total) }

    /// L'avancement de l'ensemble, en octets.
    var progress: Double {
        if left == 0 { return 1 }
        let got = items.reduce(0.0) { sum, item in
            sum + Double(max(0, item.file.size)) * (item.state == .running ? item.part : item.state == .waiting ? 0 : 1)
        }
        return total > 0 ? got / Double(total) : 0
    }

    /// Lance les fichiers qui manquent.
    func start() {
        guard !running, left > 0 else { return }
        running = true
        Sfx.send()
        for i in items.indices where items[i].state == .failed { items[i].state = .waiting }
        startedAt = .now
        endedAt = nil
        work = Task { await transfer() }
    }

    func close() { work?.cancel() }

    private func transfer() async {
        // Écran allumé : app à l'écran, les fichiers s'enchaînent sans attendre iOS
        UIApplication.shared.isIdleTimerDisabled = true
        defer {
            UIApplication.shared.isIdleTimerDisabled = false
            endExtra()
        }
        for i in items.indices where items[i].state == .waiting {
            shown = i
            items[i].part = 0
            items[i].state = .running
            do {
                try await receive(i)
                items[i].state = .saved
            } catch let refusal as Runner.Refusal {
                // Le code suffit, la ligne porte déjà le nom
                items[i].reason = refusal.code.lowercased().replacingOccurrences(of: "_", with: " ")
                items[i].state = .failed
            } catch { return }
        }
        running = false
        endedAt = .now
        if items.contains(where: { $0.state == .saved }) { onSaved() }
        if left == 0 { return Sfx.success() }
        Sfx.failure()
        shown = items.firstIndex { $0.state == .failed } ?? 0
    }

    private func beginExtra() {
        endExtra()
        extra = UIApplication.shared.beginBackgroundTask(withName: "transfer") { [weak self] in self?.endExtra() }
    }

    private func endExtra() {
        guard extra != .invalid else { return }
        UIApplication.shared.endBackgroundTask(extra)
        extra = .invalid
    }

    private func receive(_ i: Int) async throws {
        let file = items[i].file
        guard Downloads.hasRoom(file.size) else { throw Runner.Refusal(code: "NO_SPACE", why: "Not enough space on this iPhone.") }
        beginExtra()
        let (requestId, json) = try await Runner.result(agent, CommandIds.fileGet, PcPath.parameter(CommandIds.fileGet, PcPath.join(folder, file.name)))
        do {
            try await Runner.save(agent, requestId, as: json.text("name") ?? file.name) { [weak self] got, all in
                let whole = all > 0 ? all : file.size
                if whole > 0 { self?.items[i].part = min(1, Double(got) / Double(whole)) }
                self?.endExtra()
            }
        } catch let error as CocoaError {
            throw Runner.Refusal(code: "CANNOT_SAVE", why: error.localizedDescription)
        }
    }
}

/// TRANSFER : une page de commande, déjà lancée quand elle s'ouvre (ui/TransferActivity.java sur Android).
/// La vague, le chargeur dans la case du centre, et en haut l'icône et DOWNLOADING... sur des barres
/// obliques. Sous l'hexagone, la barre-minuteur pour l'ensemble, puis la liste, qui suit le fichier qui
/// arrive. À la fin, la coche cyan, et la page reste ouverte ; un toucher ne sert qu'à retenter les
/// fichiers manqués.
struct TransferScreen: View {
    @State private var model: TransferModel
    @State private var waveStart: Date?
    /// Sous le doigt, l'écran s'inverse.
    @State private var pressed = false
    @State private var position = ScrollPosition(edge: .top)
    /// La liste suit le fichier en cours, jusqu'à ce qu'on la fasse défiler soi-même.
    @State private var following = true
    @State private var started = false
    @GestureState private var touching = false
    @Environment(\.layout) private var layout

    private static let side: CGFloat = 20

    init(agent: Agent, folder: String, files: [RemoteFile], onSaved: @escaping () -> Void) {
        _model = State(initialValue: TransferModel(agent, folder, files, onSaved))
    }

    private var canRetry: Bool { !model.running && model.left > 0 }

    var body: some View {
        let c = layout.center
        ZStack(alignment: .topLeading) {
            HexBackdrop(origin: c).equatable()
            hex.position(c)
            SendWave(origin: c, start: waveStart, inverted: pressed).allowsHitTesting(false)
            VStack(spacing: 0) {
                AgentLine(title: model.agent.name)
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 12) {
                        PathTag(category: "FILES", name: "TRANSFER", p: 1, size: 22)
                        CloseHex()
                    }
                    if model.running { Downloading().padding(.top, 16) } else {
                        Text("▪ " + (Format.plural(model.items.count, "file") + " · " + Format.bytes(model.total)).uppercased()).foregroundStyle(Palette.craie).padding(.top, 10)
                        Text("▪ TO PHONE · " + Downloads.place.uppercased()).foregroundStyle(Palette.brume)
                    }
                }
                .font(Typeface.mono(Typeface.sp(12)).font)
                .lineLimit(1)
                .padding(.horizontal, Self.side)
            }
            .padding(.top, layout.insets.top)
            foot.padding(.top, c.y + Hex.tile + 26)
            // Tout l'écran passe en négatif sous le doigt
            if pressed { Rectangle().fill(Palette.craie).blendMode(.difference).allowsHitTesting(false).transition(.identity) }
        }
        .frame(width: layout.size.width, height: layout.size.height)
        .onAppear {
            guard !started else { return }
            started = true
            start()
        }
        .onClose { model.close() }
        .onChange(of: touching) { if !touching { pressed = false } }
    }

    private func start() {
        following = true
        model.start()
        if Prefs.waveStyle > 0, !calm { waveStart = .now }
    }

    // MARK: - La case du centre

    private var hex: some View {
        ZStack {
            if model.running { HexLoader() } else {
                MainHex(mark: model.left == 0 ? .done : .none)
                if model.left > 0 { BigIcon(name: "transfer", tint: pressed ? Palette.craie : nil) }
            }
        }
        .contentShape(HexShape())
        .gesture(
            DragGesture(minimumDistance: 0)
                .updating($touching) { _, on, _ in on = true }
                .onChanged { drag in pressed = canRetry && !calm && Self.inside(drag.location) }
                .onEnded { drag in
                    pressed = false
                    if canRetry, Self.inside(drag.location) { start() }
                }
        )
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(model.running ? "Downloading" : model.left == 0 ? "All files saved" : "Tap to download the missing files")
        .accessibilityAddTraits(canRetry ? .isButton : [])
        .accessibilityAction { if canRetry { start() } }
    }

    private static func inside(_ point: CGPoint) -> Bool {
        let half = Hex.tile + Hex.mainLine, dx = abs(point.x - half), dy = abs(point.y - half)
        return dx <= Hex.tile * Hex.halfWidth && dy <= Hex.tile - dx * Hex.slope
    }

    // MARK: - Sous la pointe

    private var foot: some View {
        VStack(spacing: 8) {
            if canRetry {
                VStack(spacing: 6) {
                    Text(verbatim: "\\\\FAILED · \(model.left)").font(Typeface.pixel(Typeface.sp(22)).font).foregroundStyle(pressed ? Palette.alerteTexteInverse : Palette.alerteTexte)
                    Text("tap to try again").font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.craie)
                }
            } else {
                TimerBar(caption: model.caption, since: model.startedAt, progress: model.progress, until: model.endedAt).padding(.horizontal, Self.side)
            }
            list
        }
    }

    private var list: some View {
        ScrollView {
            LazyVStack(spacing: 0) {
                ForEach(model.items.indices, id: \.self) { i in TransferRow(item: model.items[i], inverted: pressed) }
            }
            .padding(.horizontal, Self.side)
            .padding(.bottom, layout.insets.bottom)
        }
        .scrollPosition($position)
        .onScrollPhaseChange { _, phase in if phase == .interacting { following = false } }
        .onChange(of: model.shown) { follow() }
        .onChange(of: model.running) {
            if canRetry { following = true }
            follow()
        }
    }

    /// Le fichier en cours reste en vue, avec celui d'avant au-dessus.
    private func follow() {
        guard following else { return }
        withAnimation(calm ? nil : .easeOut(duration: 0.25)) { position.scrollTo(y: CGFloat(max(0, model.shown - 1)) * TransferRow.height) }
    }
}

/// La marque, l'étiquette de type, le nom, et la taille, le % ou la raison de l'échec. Le fichier en
/// cours est sur fond blanc, son avancement en cyan au bas de la ligne.
private struct TransferRow: View {
    static let height = ceil(Typeface.mono(Typeface.sp(13)).uiFont.lineHeight) + 21

    let item: TransferModel.Item
    /// Sous le doigt : ces couleurs repassent par une différence.
    let inverted: Bool

    var body: some View {
        let now = item.state == .running, alert: Color? = item.state == .failed ? inverted ? Palette.alerteTexteInverse : Palette.alerteTexte : nil
        HStack(spacing: 0) {
            Text(item.state == .saved ? "✓" : item.state == .failed ? "✗" : now ? "↓" : "")
                .font(Typeface.mono(Typeface.sp(16)).font)
                .foregroundStyle(alert ?? (now ? Palette.noir : inverted ? Palette.craie : Palette.cyan))
                .frame(width: 26, alignment: .leading)
            TypeTag(name: item.file.name, color: alert ?? (now ? Palette.noir : Palette.brume), edge: alert ?? (now ? Palette.noir : Palette.trait))
            Text(verbatim: item.file.name)
                .font(Typeface.mono(Typeface.sp(13)).font)
                .foregroundStyle(alert ?? (now ? Palette.noir : item.state == .waiting ? Palette.categorie : Palette.craie))
                .truncationMode(.middle)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(verbatim: item.state == .failed ? item.reason : now ? "\(Int((item.part * 100).rounded())) %" : Format.bytes(item.file.size))
                .font(Typeface.mono(Typeface.sp(11)).font)
                .foregroundStyle(alert ?? (now ? Palette.noir : Palette.brume))
                .frame(maxWidth: 170, alignment: .trailing)
                .fixedSize(horizontal: true, vertical: false)
                .padding(.leading, 10)
        }
        .lineLimit(1)
        .padding(.horizontal, 6)
        .frame(height: Self.height - 1)
        .background(alignment: .bottomLeading) {
            if now {
                GeometryReader { box in
                    ZStack(alignment: .bottomLeading) {
                        Palette.craie
                        Palette.cyan.frame(width: box.size.width * item.part, height: 4)
                    }
                }
            }
        }
        .padding(.bottom, 1)
        .overlay(alignment: .bottom) { Rectangle().fill(Palette.acier).frame(height: 1) }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(item.file.name)
        .accessibilityValue(item.state == .failed ? "failed, " + item.reason : "\(item.state)")
    }
}

/// Pendant le transfert, à la place des puces : l'icône et DOWNLOADING... sur un bloc de barres
/// obliques. La flèche du bas fait un pas de 3 pixels à droite, et revient, en même temps que le
/// triangle du chargeur : un pas pour deux des siens.
private struct Downloading: View {
    private static let pixel: CGFloat = 2
    /// Une barre tous les 6 pixels, de 2 pixels d'épaisseur.
    private static let period = 6
    private static let bar = 2

    @Environment(\.displayScale) private var scale

    var body: some View {
        HStack(spacing: 10) {
            TimelineView(HexLoader.steps) { time in
                arrows(HexLoader.count(time.date) / 2 % 2 == 1)
            }
            Text("DOWNLOADING...").font(Typeface.pixel(48).font).foregroundStyle(Palette.craie).minimumScaleFactor(20 / 48)
                // Plus haut que le bloc : sans quoi il rétrécirait pour y tenir
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.leading, 1)
        .frame(height: 42)
        .background { slashes }
        .accessibilityHidden(true)
    }

    private func arrows(_ step: Bool) -> some View {
        Canvas { context, size in
            let icon = context.resolve(Image(uiImage: PixelIcon.image("transfer")).interpolation(.none))
            let dot = max(1, (64 * scale / 16).rounded()) / scale
            let top = ((size.height - 16 * dot) / 2 * scale).rounded() / scale
            // La flèche du bas : à partir de la ligne 9 de la grille de 16. Elle part 2 pixels plus à
            // gauche que dans l'icône : le bout ne dépasse pas la grille, le mot est juste après
            for (from, to, x) in [(0, 9, CGFloat(0)), (9, 16, step ? dot : -2 * dot)] {
                context.drawLayer { half in
                    half.clip(to: Path(CGRect(x: 0, y: top + CGFloat(from) * dot, width: size.width, height: CGFloat(to - from) * dot)))
                    half.draw(icon, in: CGRect(x: x, y: top, width: 16 * dot, height: 16 * dot))
                }
            }
        }
        .frame(width: 64, height: 64)
    }

    private var slashes: some View {
        Canvas { context, size in
            var path = Path()
            for row in 0...Int(size.height / Self.pixel) {
                for start in stride(from: (Self.period - 1 - row % Self.period) - Self.period, to: Int(size.width / Self.pixel) + 1, by: Self.period) {
                    path.addRect(CGRect(x: CGFloat(start) * Self.pixel, y: CGFloat(row) * Self.pixel, width: CGFloat(Self.bar) * Self.pixel, height: Self.pixel))
                }
            }
            context.fill(path, with: .color(Palette.obliquesFond))
        }
        .clipped()
    }
}
