import SwiftUI

/// Le menu en hexagones : une page par catégorie, puis ROUTINES. On change de page en
/// glissant de côté ou avec les onglets du bas (ui/SimpleMenu.java, widget/HexMenuView.java).
struct HexMenu: View {

    private static let top: CGFloat = 10
    private static let gridTop: CGFloat = 8
    /// La touche de tri et son écart, au bout du titre.
    static let sortRoom = SortHex.size + 8
    /// Une case tenue aussi près du bord de la page la fait défiler.
    private static let sortEdge: CGFloat = 44
    private static let noise = Array("#%&@$*/<>01X")

    /// Une case telle qu'elle est à l'écran : d'où part le trajet, et où il revient.
    struct Cell {
        let center: CGPoint
        let radius: CGFloat
        let name: String
        let icon: CGFloat
        let accent: Bool
    }

    /// Où sont les choses, sans redessiner quand elles bougent.
    @MainActor
    @Observable
    final class Places {
        /// La disposition choisie dans les réglages, la même tant que ce PC reste ouvert.
        @ObservationIgnored let style = Prefs.menuLayout
        /// CORE : de combien d'arrêts chaque page a tourné.
        var turns: [Int: Double] = [:]
        /// Le bas du titre.
        @ObservationIgnored var title: CGFloat = 0
        /// Le défilement de chaque page.
        @ObservationIgnored var scrolls: [Int: CGFloat] = [:]

        /// Le haut des cases d'une page : sous le titre, et sous le bandeau de MEDIA.
        fileprivate func top(_ model: CommandModel, _ tab: Int) -> CGFloat {
            title + HexMenu.top + (model.isMedia(tab) ? 10 + NowPlaying.height(model.track) : 0)
        }

        /// Le haut des cases, là où le défilement le met.
        fileprivate func start(_ model: CommandModel, _ tab: Int, _ layout: ScreenLayout) -> CGFloat {
            let first = top(model, tab) + HexMenu.gridTop
            return first + grid(layout).shift(first, layout.center.y) - (scrolls[tab] ?? 0)
        }

        fileprivate func grid(_ layout: ScreenLayout) -> MenuGrid { MenuGrid(layout.size.width, style) }

        /// Le rang de la place la plus proche d'un point, même au-delà de la dernière case.
        fileprivate func slot(_ model: CommandModel, _ tab: Int, _ layout: ScreenLayout, _ point: CGPoint) -> Int {
            grid(layout).slot(CGPoint(x: point.x, y: point.y - start(model, tab, layout)), of: model.positions(tab).count)
        }

        /// Vrai si le doigt est sur la case de ce rang.
        fileprivate func holds(_ model: CommandModel, _ tab: Int, _ layout: ScreenLayout, _ at: Int, _ point: CGPoint) -> Bool {
            grid(layout).holds(at, of: model.positions(tab).count, CGPoint(x: point.x, y: point.y - start(model, tab, layout)))
        }

        func cell(_ model: CommandModel, _ index: Int, _ tab: Int, _ layout: ScreenLayout) -> Cell? {
            let positions = model.positions(tab)
            guard title > 0, let at = positions.firstIndex(of: index) else { return nil }
            let grid = self.grid(layout), count = positions.count
            let center = at < grid.turning(count) ? grid.turned(Double(at) + (turns[tab] ?? 0), of: count) : grid.center(at, of: count)
            return Cell(center: CGPoint(x: center.x, y: start(model, tab, layout) + center.y), radius: grid.radius, name: model.cards[index].def.icon, icon: grid.icon, accent: model.accent(index, .now) != nil)
        }
    }

    /// La case tenue pendant le tri : elle suit le doigt, par-dessus tout.
    private struct Lifted {
        let id: String
        var finger: CGPoint
        /// Du doigt au centre de la case.
        let grip: CGSize
        var center: CGPoint { CGPoint(x: finger.x + grip.width, y: finger.y + grip.height) }
    }

    /// L'anneau de CORE lâché : d'où il part, où il s'arrête.
    private struct Spin {
        let from: Double
        let to: Double
        let start: Date
        let length: Double

        var now: Double { from + (to - from) * Timing.outCurve.value(at: min(1, Date.now.timeIntervalSince(start) / length)) }
    }

    let model: CommandModel
    @Binding var tab: Int
    let places: Places
    /// 0 : le menu ; 1 : la page d'une commande.
    let p: Double
    let traveling: Bool
    let picked: Int?
    /// L'ouverture : les cases et les onglets arrivent, le titre se déchiffre.
    let shown: Double
    let decipher: Date?
    let onPick: (Int) -> Void
    /// Lance la case sur place.
    let onShoot: (Int) -> Void

    @State private var title: CGFloat = 0
    /// Un onglet touché : sa page arrive de ce côté.
    @State private var jump = 0
    @State private var jumps = 0
    @State private var sorting = false
    @State private var lifted: Lifted?
    /// L'onglet sous la case tenue, et de quel côté elle fait défiler la page.
    @State private var hovered: Int?
    @State private var push = 0
    @State private var opening: Task<Void, Never>?
    /// CORE : l'élan en cours, et ses vibrations.
    @State private var spin: Spin?
    @State private var ticks: Task<Void, Never>?
    /// Les pages plus longues que l'écran.
    @State private var long: Set<Int> = []
    @Environment(\.layout) private var layout

    private var grid: MenuGrid { places.grid(layout) }

    /// De combien descendre la première ligne (son centre est en natural) pour qu'elle tombe sur
    /// une rangée du pavage. 0 si la rangée suivante est trop loin : la grille garde sa place.
    nonisolated static func rowShift(_ natural: CGFloat, _ center: CGFloat, _ r: CGFloat) -> CGFloat {
        let step = 1.5 * r
        let shift = center + ((natural - 0.12 * r - center) / step).rounded(.up) * step - natural
        return shift > 0.6 * r ? 0 : shift
    }

    var body: some View {
        let bar = TabBar.height + TabBar.under(layout.insets.bottom)
        VStack(spacing: 0) {
            AgentLine(title: model.agent.name, info: sorting ? "drag to move" : model.info, trouble: !sorting && model.trouble).modifier(Trail(p: p, part: .menu, moving: traveling))
            heading
                .padding(.trailing, sortable ? Self.sortRoom : 0)
                .overlay(alignment: .trailing) {
                    if sortable { SortHex(isOn: sorting) { sort(!sorting) } }
                }
                .padding(.horizontal, 20)
                // La page de la commande dessine l'étiquette pendant le trajet
                .opacity(traveling ? 0 : 1)
                .onGeometryChange(for: CGFloat.self) { $0.frame(in: CommandsScreen.space).maxY } action: {
                    title = $0
                    places.title = $0
                }
            if model.isMedia(tab) {
                NowPlaying(track: model.track).padding(EdgeInsets(top: 10, leading: 20, bottom: 0, trailing: 20)).modifier(Trail(p: p, part: .menu, moving: traveling))
            }
            pager
                .contentShape(Rectangle())
                .gesture(SortPress(isOn: sorting, delay: long.contains(tab) ? Timing.sortHold : 0, onChange: drag))
                .padding(.top, Self.top).modifier(Trail(p: p, part: .menu, moving: traveling)).opacity(shown)
            // Sous la page, pas dedans : le tri y prend tous les touchers
            if sorting { ToolTag(name: "RESET ALL", icon: "reboot", wide: false, action: reset).padding(.vertical, 8) }
            TabBar(items: items, selected: tab, width: layout.size.width, inset: layout.insets.bottom, hovered: hovered) { show($0) }
                .modifier(Trail(p: p, part: .menu, moving: traveling, drop: bar))
                .offset(y: bar * (1 - shown))
        }
        .padding(.top, layout.insets.top)
        .overlay(alignment: .topLeading) { liftedCell }
        .onChange(of: tab, initial: true) {
            model.showTab(tab)
            if !sortable { sort(false) }
        }
        .onChange(of: model.menuOpen) {
            model.showTab(tab)
            if !model.menuOpen { sort(false) }
        }
    }

    /// « \\POWER » ; à l'ouverture, ses lettres se posent de gauche à droite.
    private var heading: some View {
        let name = Array("\\\\" + Format.tagName(model.tabs[tab].label))
        return TimelineView(.animation(minimumInterval: 1 / 30, paused: decipher == nil)) { time in
            let settled = decipher.map { Int((Double(name.count) * min(1, time.date.timeIntervalSince($0) / Timing.intro)).rounded()) } ?? name.count
            let text = String(name.enumerated().map { $0.offset < settled || $0.element == "\\" ? $0.element : Self.noise.randomElement()! })
            Text(verbatim: text).modifier(TagStyle(size: 34, wide: true, glitch: tab))
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(model.tabs[tab].label)
        .accessibilityAddTraits(.isHeader)
    }

    // MARK: - Les pages

    private func show(_ next: Int) {
        guard next != tab else { return }
        jump = next > tab ? 1 : -1
        jumps += 1
        tab = next
    }

    private var pager: some View {
        let width = layout.size.width
        let from = calm ? 0 : CGFloat(jump) * width * 0.35
        let swiped = Binding<Int?>(get: { tab }, set: { next in
            guard let next, next != tab else { return }
            Haptics.tick()
            tab = next
        })
        return ScrollView(.horizontal) {
            HStack(spacing: 0) {
                ForEach(model.tabs.indices, id: \.self) { i in
                    content(i).frame(width: width)
                }
            }
            .scrollTargetLayout()
        }
        .scrollTargetBehavior(.paging)
        .scrollPosition(id: swiped)
        .scrollDisabled(sorting)
        .scrollIndicators(.hidden)
        .keyframeAnimator(initialValue: CGFloat.zero, trigger: jumps) { view, x in
            view.offset(x: x)
        } keyframes: { _ in
            KeyframeTrack {
                MoveKeyframe(from)
                CubicKeyframe(CGFloat.zero, duration: Timing.menuJump)
            }
        }
    }

    @ViewBuilder
    private func content(_ i: Int) -> some View {
        switch model.tabs[i].kind {
        case .commands: scroll(i) { commands(i) }
        case .routines: scroll(i) { routines(i) }
        }
    }

    private func scroll(_ i: Int, @ViewBuilder _ cells: () -> some View) -> some View {
        // Le bandeau de MEDIA change la place des cases, pas les autres pages
        let first = title + Self.top + (model.isMedia(i) ? 10 + NowPlaying.height(model.track) : 0) + Self.gridTop
        return ScrollView {
            cells()
                .frame(maxWidth: .infinity)
                .padding(.top, Self.gridTop + (title == 0 ? 0 : grid.shift(first, layout.center.y)))
                .padding(.bottom, 12)
        }
        .scrollBounceBehavior(.basedOnSize)
        .onScrollGeometryChange(for: CGFloat.self) { $0.contentOffset.y } action: {
            places.scrolls[i] = $1
            if i == tab { settle() }
        }
        .onScrollGeometryChange(for: Bool.self) { $0.contentSize.height > $0.containerSize.height + 1 } action: { if $1 { long.insert(i) } else { long.remove(i) } }
        .modifier(Pushed(by: i == tab ? push : 0))
    }

    @ViewBuilder
    private func commands(_ i: Int) -> some View {
        let positions = model.positions(i)
        if positions.isEmpty {
            Text("nothing here on this PC").font(Typeface.mono(13).font).foregroundStyle(Palette.brume).padding(.top, 48)
        } else {
            rows(i, positions, id: { model.cards[$0].id }) { index, links in
                let card = model.cards[index], instant = model.isInstant(card)
                TimelineView(.periodic(from: .now, by: model.hasAccents ? 0.5 : 3600)) { time in
                    MenuCell(face: .init(name: card.tag, spoken: card.label, icon: card.def.icon, grid: grid, links: sorting ? [] : links, note: note(card, index, time.date),
                             accent: sorting ? nil : model.accent(index, time.date), failed: model.outcome(card), instant: instant, shot: model.shots[card.id], filled: picked == index && !traveling,
                             away: traveling && (picked ?? model.index) == index, opens: "\(index)", sort: !sorting ? nil : lifted?.id == card.id ? .hole : .rest), onHold: instant ? { onPick(index) } : nil) { if instant { onShoot(index) } else { onPick(index) } }
                        .equatable()
                }
                // Pendant le tri, le doigt déplace les cases ; VoiceOver a ses actions
                .allowsHitTesting(!sorting)
                .accessibilityActions { if sorting { moves(card, i) } }
            }
            // STRIPS le dit sur chaque ligne
            if !sorting, grid.layout != .strips, positions.contains(where: { model.isInstant(model.cards[$0]) }) {
                Text("bright edge: runs at once\nhold: opens its page")
                    .font(Typeface.mono(Typeface.sp(12)).font)
                    .foregroundStyle(Palette.brume)
                    .multilineTextAlignment(.center)
                    .padding(.top, 8)
            }
        }
    }

    /// Les routines s'ouvrent dans leur page ; NEW ouvre l'éditeur.
    private func routines(_ i: Int) -> some View {
        rows(i, Array(0...model.routines.count), id: { "\($0)" }) { at, links in
            let routine = at < model.routines.count ? model.routines[at] : nil
            MenuCell(face: .init(name: Format.tagName(routine?.name ?? "New"), spoken: routine?.name ?? "New routine", icon: routine == nil ? "plus_circled" : "routine",
                     grid: grid, links: links, note: routine.map { $0.steps.count == 1 ? "1 step" : "\($0.steps.count) steps" } ?? "make a routine", held: routine?.isHeld == true, opens: routine.map { "\($0.id) \($0.fingerprint)" } ?? "")) {
                Haptics.tap()
                Router.shared.push(routine.map { .routine(model.agent, $0) } ?? .routineEdit(model.agent, Routine(agentId: model.agent.id), onDone: { _ in }))
            }
        }
    }

    /// Les cases. Une case déplacée glisse jusqu'à sa nouvelle place.
    private func rows(_ i: Int, _ positions: [Int], id: (Int) -> String, @ViewBuilder _ cell: @escaping (Int, Set<HorizontalEdge>) -> some View) -> some View {
        let grid = self.grid, count = positions.count
        let slots = positions.enumerated().map { Slot(id: id($1), at: $0, position: $1) }
        let shift = places.turns[i] ?? 0
        return ZStack(alignment: .topLeading) {
            if grid.layout == .core { MenuCore(icon: model.tabs[i].icon, grid: grid, count: count) }
            ForEach(slots) { slot in
                let origin = grid.origin(slot.at, of: count)
                cell(slot.position, grid.layout == .grid ? links(slot.at, count) : [])
                    .modifier(Seat(grid: grid, count: count, at: slot.at, u: Double(slot.at) + shift))
                    .animation(sorting && !calm ? .easeOut(duration: Timing.sortMove) : nil, value: origin)
            }
        }
        .frame(width: grid.width, height: grid.height(count), alignment: .topLeading)
        .contentShape(Rectangle())
        .gesture(RingDrag(isOn: grid.layout == .core && !sorting && count > 1, holds: { grid.onRing(CGPoint(x: $0.x, y: $0.y - places.start(model, i, layout)), of: count) }) { state, point, move, speed in
            turn(i, grid.turn(point, move, of: count), speed: state == .ended ? grid.turn(point, speed, of: count) : 0, state, Double(grid.turning(count)))
        })
    }

    /// CORE : l'anneau suit le doigt ; lâché, il court sur son élan et s'arrête sur une place.
    private func turn(_ i: Int, _ step: Double, speed: Double, _ state: UIGestureRecognizer.State, _ count: Double) {
        if state == .began {
            // Rattrapé en pleine course : il repart d'où on le voit
            ticks?.cancel()
            if let spin { places.turns[i] = spin.now }
            spin = nil
        }
        let old = places.turns[i] ?? 0, now = old + step
        if now.rounded() != old.rounded() { Haptics.tick() }
        places.turns[i] = now
        guard state != .began, state != .changed else { return }
        // La course d'une seconde de cette courbe : la vitesse de départ est celle du doigt
        let run = max(-count, min(count, speed * Timing.ringSpin / 3))
        let to = (now + run).rounded()
        if calm || to == now { return places.turns[i] = to }
        let next = Spin(from: now, to: to, start: .now, length: abs(run) > 0.5 ? Timing.ringSpin : Timing.ringSettle)
        spin = next
        withAnimation(Timing.out(next.length)) { places.turns[i] = to }
        ticks = Task {
            let way: Double = to > now ? 1 : -1
            var place = now.rounded()
            while place != to {
                // La vibration tombe à mi-chemin entre deux arrêts, comme sous le doigt
                let at = Timing.outCurve.inverse.value(at: (place + way / 2 - now) / (to - now)) * next.length
                guard (try? await Task.sleep(for: .seconds(max(0, at - Date.now.timeIntervalSince(next.start))))) != nil else { return }
                Haptics.tick()
                place += way
            }
        }
    }

    /// Les côtés où un trait rejoint la case voisine.
    private func links(_ at: Int, _ count: Int) -> Set<HorizontalEdge> {
        let column = at % MenuGrid.columns
        let left: Set<HorizontalEdge> = column > 0 ? [.leading] : []
        return column < MenuGrid.columns - 1 && at < count - 1 ? left.union([.trailing]) : left
    }

    /// STRIPS : ce que fait la commande, ou où elle en est.
    private func note(_ card: Card, _ index: Int, _ now: Date) -> String {
        guard grid.layout == .strips else { return "" }
        if !sorting, let accent = model.accent(index, now) {
            if accent.hasPrefix("ON_") { return "on · \(accent.dropFirst(3))" }
            if accent.hasSuffix("_NEW") { return "\(accent.dropLast(4)) new" }
            return (model.timer?.action == card.def.id ? "in " : "running · ") + accent
        }
        return model.isInstant(card) ? "runs at once" : MenuNotes.all[card.def.id] ?? ""
    }

    private struct Slot: Identifiable {
        let id: String
        let at: Int
        /// Le rang de sa carte, ou de sa routine.
        let position: Int
    }

    // MARK: - Le tri

    private var sortable: Bool { model.tabs[tab].kind == .commands }

    private func sort(_ on: Bool) {
        drop()
        // Le tri part de la première place, en haut
        if on {
            ticks?.cancel()
            spin = nil
            places.turns = [:]
        }
        sorting = on
    }

    private func reset() {
        drop()
        model.resetOrder()
    }

    private func drag(_ state: UIGestureRecognizer.State, _ finger: CGPoint) {
        switch state {
        case .began:
            let cells = model.positions(tab), at = places.slot(model, tab, layout, finger)
            guard sorting, cells.indices.contains(at), places.holds(model, tab, layout, at, finger), let cell = places.cell(model, cells[at], tab, layout) else { return }
            Haptics.tap()
            lifted = Lifted(id: model.cards[cells[at]].id, finger: finger, grip: CGSize(width: cell.center.x - finger.x, height: cell.center.y - finger.y))
        case .changed:
            guard lifted != nil else { return }
            lifted?.finger = finger
            let page = title + Self.top, bar = layout.size.height - TabBar.height - TabBar.under(layout.insets.bottom)
            hover(finger.y > bar ? Int(finger.x / layout.size.width * CGFloat(model.tabs.count)) : nil)
            push = finger.y > bar ? 0 : finger.y > bar - 2 * Self.sortEdge ? 1 : finger.y < page + Self.sortEdge ? -1 : 0
            settle()
        default:
            if lifted != nil { Haptics.tap() }
            drop()
        }
    }

    private func drop() {
        lifted = nil
        push = 0
        hover(nil)
    }

    /// La place sous la case tenue devient la sienne.
    private func settle() {
        guard let lifted, lifted.finger.y <= layout.size.height - TabBar.height - TabBar.under(layout.insets.bottom) else { return }
        let cells = model.positions(tab)
        guard let now = cells.firstIndex(where: { model.cards[$0].id == lifted.id }) else { return }
        let next = min(cells.count - 1, places.slot(model, tab, layout, lifted.center))
        guard next != now else { return }
        Haptics.tick()
        model.place(lifted.id, tab, next)
    }

    /// Tenue sur un onglet de commandes, la case y passe : la page s'ouvre sous le doigt.
    private func hover(_ next: Int?) {
        let next = next.flatMap { model.tabs.indices.contains($0) && model.tabs[$0].kind == .commands && $0 != tab ? $0 : nil }
        guard next != hovered else { return }
        opening?.cancel()
        hovered = next
        guard let next else { return }
        opening = Task {
            guard (try? await Task.sleep(for: .seconds(Timing.sortTab))) != nil, let lifted else { return }
            Haptics.tap()
            model.place(lifted.id, next, .max)
            show(next)
            hovered = nil
        }
    }

    @ViewBuilder
    private var liftedCell: some View {
        if let lifted, let card = model.cards.first(where: { $0.id == lifted.id }) {
            let grid = self.grid, strip = grid.layout == .strips
            let small = lifted.finger.y > layout.size.height - TabBar.height - TabBar.under(layout.insets.bottom)
            MenuCell(face: .init(name: card.tag, spoken: card.label, icon: card.def.icon, grid: grid, links: [], note: MenuNotes.all[card.def.id] ?? "", filled: true, sort: .lifted)) {}
                .scaleEffect(small ? 0.8 : strip ? 1.03 : 1.12, anchor: UnitPoint(x: strip ? grid.radius / grid.column : 0.5, y: grid.radius / grid.row))
                .animation(calm ? nil : .easeOut(duration: Timing.sortMove), value: small)
                .opacity(0.95)
                .offset(x: lifted.center.x - (strip ? grid.radius : grid.column / 2), y: lifted.center.y - grid.radius)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
        }
    }

    /// Le tri sans glisser, pour VoiceOver.
    @ViewBuilder
    private func moves(_ card: Card, _ i: Int) -> some View {
        let cells = model.positions(i)
        if let at = cells.firstIndex(where: { model.cards[$0].id == card.id }) {
            if at > 0 { Button("Move earlier") { model.place(card.id, i, at - 1) } }
            if at < cells.count - 1 { Button("Move later") { model.place(card.id, i, at + 1) } }
        }
        ForEach(model.tabs.indices.filter { $0 != i && model.tabs[$0].kind == .commands }, id: \.self) { other in
            Button("Move to " + model.tabs[other].label) { model.place(card.id, other, .max) }
        }
    }

    // MARK: - Les onglets

    private var items: [TabBar.Item] {
        model.tabs.indices.map { i in
            let positions = model.positions(i), ends = positions.compactMap { model.outcome(model.cards[$0]) }
            return TabBar.Item(id: i, label: Format.tagName(model.tabs[i].label), icon: model.tabs[i].icon, failed: ends.isEmpty ? nil : ends.contains(true),
                               waiting: positions.contains { model.cards[$0].def.id == CommandIds.agentUpdate })
        }
    }
}

/// Le doigt posé sur une case pendant le tri. Un geste d'UIKit : le même du début à la fin, même quand
/// la page change dessous, et il laisse une longue page défiler si le doigt glisse tout de suite.
private struct SortPress: UIGestureRecognizerRepresentable {
    let isOn: Bool
    let delay: Double
    let onChange: (UIGestureRecognizer.State, CGPoint) -> Void

    func makeUIGestureRecognizer(context: Context) -> UILongPressGestureRecognizer {
        let press = UILongPressGestureRecognizer()
        press.minimumPressDuration = delay
        press.isEnabled = isOn
        return press
    }

    func updateUIGestureRecognizer(_ press: UILongPressGestureRecognizer, context: Context) {
        if press.minimumPressDuration != delay { press.minimumPressDuration = delay }
        if press.isEnabled != isOn { press.isEnabled = isOn }
    }

    func handleUIGestureRecognizerAction(_ press: UILongPressGestureRecognizer, context: Context) {
        onChange(press.state, context.converter.location(in: CommandsScreen.space))
    }
}

/// La place d'une case. Dans CORE, u la mène le long de l'anneau, d'un arrêt à l'autre.
private struct Seat: ViewModifier, Animatable {
    let grid: MenuGrid
    let count: Int
    let at: Int
    var u: Double

    var animatableData: Double {
        get { u }
        set { u = newValue }
    }

    func body(content: Content) -> some View {
        let origin = grid.origin(at, of: count)
        if at < grid.turning(count) {
            let center = grid.turned(u, of: count)
            return content.offset(x: center.x - grid.column / 2, y: center.y - grid.radius)
        }
        return content.offset(x: origin.x, y: origin.y)
    }
}

/// Le doigt qui tourne l'anneau de CORE. Un geste d'UIKit : il passe avant les onglets et le défilement
/// s'il part de l'anneau, et les laisse faire ailleurs.
private struct RingDrag: UIGestureRecognizerRepresentable {
    /// Le retour part du bord gauche de l'écran.
    private static let edge: CGFloat = 24

    let isOn: Bool
    /// Vrai si le geste part de l'anneau, en ce point de l'écran.
    let holds: (CGPoint) -> Bool
    /// Où est le doigt dans la page, de combien il vient d'avancer, et sa vitesse.
    let onChange: (UIGestureRecognizer.State, CGPoint, CGPoint, CGPoint) -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = UIPanGestureRecognizer()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        update(pan, context)
        return pan
    }

    func updateUIGestureRecognizer(_ pan: UIPanGestureRecognizer, context: Context) { update(pan, context) }

    private func update(_ pan: UIPanGestureRecognizer, _ context: Context) {
        if pan.isEnabled != isOn { pan.isEnabled = isOn }
        context.coordinator.holds = holds
    }

    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let point = context.converter.localLocation, move = pan.translation(in: pan.view), speed = pan.velocity(in: pan.view)
        pan.setTranslation(.zero, in: pan.view)
        guard pan.state != .possible, pan.state != .failed else { return }
        onChange(pan.state, point, move, speed)
    }

    @MainActor
    final class Coordinator: NSObject, UIGestureRecognizerDelegate {
        var holds: (CGPoint) -> Bool = { _ in false }

        func gestureRecognizerShouldBegin(_ gesture: UIGestureRecognizer) -> Bool {
            guard let pan = gesture as? UIPanGestureRecognizer else { return false }
            let now = pan.location(in: nil), moved = pan.translation(in: nil)
            let start = CGPoint(x: now.x - moved.x, y: now.y - moved.y)
            return start.x > RingDrag.edge && holds(start)
        }

        func gestureRecognizer(_ gesture: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool { other.view is UIScrollView }
    }
}

/// Fait défiler une page tant qu'une case est tenue près de son bord : by vaut -1, 0 ou 1.
private struct Pushed: ViewModifier {
    let by: Int
    @State private var position = ScrollPosition()
    @State private var reach = Reach()

    @MainActor
    private final class Reach {
        var y: CGFloat = 0
        var end: CGFloat = 0
    }

    func body(content: Content) -> some View {
        content
            .scrollPosition($position)
            .onScrollGeometryChange(for: [CGFloat].self) { [$0.contentOffset.y, $0.contentSize.height - $0.containerSize.height] } action: {
                reach.y = $1[0]
                reach.end = max(0, $1[1])
            }
            .task(id: by) {
                while by != 0, !Task.isCancelled {
                    let next = min(reach.end, max(0, reach.y + CGFloat(by) * 6))
                    if next != reach.y { position.scrollTo(y: next) }
                    try? await Task.sleep(for: .milliseconds(16))
                }
            }
    }
}

/// Une case du menu : l'hexagone et son icône, des traits courts vers ses voisines, le nom dessous.
private struct MenuCell: View, Equatable {
    /// Tout ce qui se voit. Le PC est relu toutes les 4 s : seules les cases qui changent se redessinent.
    struct Face: Equatable {
        let name: String
        let spoken: String
        let icon: String
        let grid: MenuGrid
        let links: Set<HorizontalEdge>
        /// STRIPS : la ligne sous le nom.
        let note: String
        /// Un état en cours : le bord cyan, et le temps à la place du nom.
        var accent: String?
        /// Une fin pas encore vue : vrai si elle a échoué.
        var failed: Bool?
        var held = false
        /// Part d'un toucher : le bord clair, et où en est le lancement.
        var instant = false
        var shot: CommandModel.Shot?
        var filled = false
        /// En voyage : la place reste vide.
        var away = false
        /// Ce que l'action ouvre : == ne peut pas comparer l'action elle-même.
        var opens = ""
        var sort: Sort?
    }

    /// Pendant le tri : rest, à déplacer ; hole, la place de la case tenue ; lifted, sous le doigt.
    enum Sort { case rest, hole, lifted }

    let face: Face
    /// Tenue 0,5 s.
    var onHold: (() -> Void)?
    let action: () -> Void
    @State private var holding: Task<Void, Never>?
    @State private var held = false

    nonisolated static func == (a: Self, b: Self) -> Bool { a.face == b.face }

    var body: some View {
        Button {
            // Le doigt qui a ouvert la page se lève : ce n'est pas un toucher
            if !held { action() }
        } label: {
            Group {
                if face.grid.layout == .strips { strip } else { hexagon }
            }
            .frame(width: face.grid.column, height: face.grid.row, alignment: .topLeading)
            .contentShape(Rectangle())
        }
        .buttonStyle(Watched(onChange: touch))
        // La page s'est ouverte ou refermée : le prochain toucher compte
        .onChange(of: face.away) { if !face.away { held = false } }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(face.spoken)
        .accessibilityValue(face.failed.map { $0 ? "failed" : "done" } ?? face.accent ?? (face.held ? "hold" : ""))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction(.default, action)
    }

    private var hexagon: some View {
        let r = face.grid.radius, half = r * Hex.halfWidth
        let type = Typeface.pixel(15)
        let text = "\\\\" + (face.accent ?? face.name)
        let width = max(2 * half, min(type.width(text) + 10 + Slab.smallBars, face.grid.column - 6))
        let white = face.filled || face.shot == .sent, done = face.shot == .done
        return ZStack(alignment: .topLeading) {
            Canvas { context, size in
                // Le trait du bord sort de la case d'un point
                let c = CGPoint(x: size.width / 2, y: size.height / 2)
                let hex = Hex.outline(c, r)
                // CORE : les traits de la grande case passent dessous
                if face.grid.layout == .core { context.fill(hex, with: .color(Palette.noir)) }
                if white || done { context.fill(hex, with: .color(done ? Palette.cyan : Palette.craie)) }
                if done { context.stroke(Hex.check(c, r), with: .color(Palette.noir), style: StrokeStyle(lineWidth: r * Hex.markLine / Hex.tile, lineCap: .square, lineJoin: .miter)) }
                if face.sort == .hole {
                    context.stroke(hex, with: .color(Palette.cyan), style: StrokeStyle(lineWidth: Hex.line, dash: [5, 6]))
                } else if face.sort != nil {
                    context.stroke(hex, with: .color(face.sort == .lifted ? Palette.cyan : Palette.brume), lineWidth: face.sort == .lifted ? 3 : Hex.line)
                } else if !face.away {
                    let edge = done || face.accent != nil && !white ? Palette.cyan : face.instant ? Palette.brume : face.grid.layout == .core ? Palette.trait : Palette.acier
                    context.stroke(hex, with: .color(edge), lineWidth: face.instant ? 3 : Hex.line)
                }
                var lines = Path()
                if face.links.contains(.trailing) { lines.addLines([CGPoint(x: c.x + half + 3, y: c.y), CGPoint(x: size.width - 3, y: c.y)]) }
                if face.links.contains(.leading) { lines.addLines([CGPoint(x: 3, y: c.y), CGPoint(x: c.x - half - 3, y: c.y)]) }
                context.stroke(lines, with: .color(Palette.acier), lineWidth: Hex.line)
            }
            .frame(width: face.grid.column, height: 2 * r + 4)
            .offset(y: -2)
            if !face.away, face.sort != .hole {
                PixelIcon(name: face.icon, size: face.grid.icon, onLight: white).opacity(done ? 0 : 1).position(x: face.grid.column / 2, y: r)
                badge.offset(x: half)
            }
            Text(verbatim: text)
                .font(type.font)
                .foregroundStyle(Palette.noir)
                .lineLimit(1)
                .padding(.leading, 4)
                .padding(.trailing, 6)
                .frame(width: width - Slab.smallBars, height: 19, alignment: .leading)
                .modifier(Slab(small: true))
                .offset(x: face.grid.column / 2 - half, y: 2 * r + 8)
                .opacity(face.sort == .hole ? 0 : 1)
        }
    }

    /// STRIPS : l'icône en noir sur un carré, le nom en grand, sa note dessous.
    private var strip: some View {
        let white = face.filled || face.shot == .sent, done = face.shot == .done, live = face.accent != nil
        let shape = CutCorner(cut: 12)
        let edge = done || live || face.sort == .lifted ? Palette.cyan : face.instant || face.sort == .rest ? Palette.brume : Palette.trait
        return HStack(spacing: 0) {
            ZStack {
                if !face.away {
                    (done || live ? Palette.cyan : Palette.craie)
                    if done {
                        Canvas { context, size in
                            context.stroke(Hex.check(CGPoint(x: size.width / 2, y: size.height / 2), face.grid.radius), with: .color(Palette.noir), style: StrokeStyle(lineWidth: 6, lineCap: .square, lineJoin: .miter))
                        }
                    } else { PixelIcon(name: face.icon, size: face.grid.icon, onLight: true) }
                }
            }
            .frame(width: MenuGrid.square)
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: face.name).font(Typeface.pixel(28).font).foregroundStyle(white ? Palette.noir : Palette.craie)
                if !face.note.isEmpty {
                    Text(verbatim: face.note).font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(white ? Palette.categorieSurBlanc : live ? Palette.cyan : Palette.brume)
                }
            }
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .padding(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 14))
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .frame(height: MenuGrid.square)
        .background(white ? Palette.craie : Palette.noir)
        .clipShape(shape)
        .overlay { shape.stroke(edge, lineWidth: face.instant || face.sort == .lifted ? Hex.line : 1) }
        .overlay(alignment: .topTrailing) { badge.padding(EdgeInsets(top: 16, leading: 0, bottom: 0, trailing: 8)) }
        .opacity(face.sort == .hole ? 0 : 1)
        .overlay { if face.sort == .hole { shape.stroke(Palette.cyan, style: StrokeStyle(lineWidth: Hex.line, dash: [5, 6])) } }
    }

    /// Le maintien se compte sur l'appui du bouton : un défilement le coupe, sans geste de plus.
    private func touch(_ down: Bool) {
        holding?.cancel()
        guard down, let onHold else { return }
        held = false
        holding = Task {
            guard (try? await Task.sleep(for: .seconds(Timing.hold))) != nil else { return }
            held = true
            onHold()
        }
    }

    private struct Watched: ButtonStyle {
        let onChange: (Bool) -> Void

        func makeBody(configuration: Configuration) -> some View {
            configuration.label.onChange(of: configuration.isPressed) { onChange(configuration.isPressed) }
        }
    }

    /// Posée sur la pointe du haut, à droite.
    @ViewBuilder
    private var badge: some View {
        if let failed = face.failed { label(failed ? "FAILED" : "DONE", 13, failed ? Palette.alerte : Palette.cyan, failed ? Palette.craie : Palette.noir) }
        else if face.held { label("HOLD", 10, Palette.craie, Palette.noir) }
    }

    private func label(_ text: String, _ size: CGFloat, _ color: Color, _ ink: Color) -> some View {
        Text(text)
            .font(Typeface.pixel(size).font)
            .foregroundStyle(ink)
            .padding(.horizontal, 2)
            .frame(height: size + 4)
            .background(color)
            .offset(y: -(size + 4) / 2)
            .frame(width: face.grid.column / 2, alignment: .trailing)
    }
}

/// CORE : la grande case du milieu, l'icône de la catégorie, et les traits vers les cases du dessous.
private struct MenuCore: View {
    let icon: String
    let grid: MenuGrid
    let count: Int

    var body: some View {
        let c = grid.core
        ZStack(alignment: .topLeading) {
            Canvas { context, _ in
                let hex = Hex.outline(c, Hex.tile)
                context.fill(hex, with: .color(Palette.noir))
                context.stroke(Hex.diagonals(c, Hex.tile), with: .color(Palette.pavage), lineWidth: Hex.line)
                var lines = hex
                // Le chemin de l'anneau, puis celles qui restent dessous
                let turning = grid.turning(count)
                if turning > 6 { lines.addLines((0...turning).map { grid.turned(Double($0), of: count) }) }
                for at in turning..<count {
                    let to = grid.center(at, of: count)
                    lines.addLines([CGPoint(x: to.x, y: to.y - Hex.tile), to])
                }
                context.stroke(lines, with: .color(Palette.trait), lineWidth: 3)
            }
            PixelIcon(name: icon, size: 88, tint: Palette.categorieSurBlanc).position(x: c.x, y: c.y + 8)
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
