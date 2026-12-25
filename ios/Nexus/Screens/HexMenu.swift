import SwiftUI

/// Le menu en hexagones : une page par catégorie, puis ROUTINES et LOGS. On change de page en
/// glissant de côté ou avec les onglets du bas (ui/SimpleMenu.java, widget/HexMenuView.java).
struct HexMenu: View {

    private static let columns = 3
    private static let side: CGFloat = 8
    private static let top: CGFloat = 10
    private static let gridTop: CGFloat = 8
    private static let noise = Array("#%&@$*/<>01X")

    /// Une case telle qu'elle est à l'écran : d'où part le trajet, et où il revient.
    struct Cell {
        let center: CGPoint
        let radius: CGFloat
        let name: String
        let icon: CGFloat
        let accent: Bool
    }

    /// Les mesures de la grille, pour un écran de cette largeur.
    struct Grid: Equatable {
        let column: CGFloat
        let radius: CGFloat
        let left: CGFloat
        var row: CGFloat { 2 * radius + 44 }
        var icon: CGFloat { min(48, radius * 0.9) }

        /// Une demi-case du pavage par colonne quand l'écran le permet : les colonnes de gauche et
        /// de droite tombent alors au centre des grandes cases.
        init(_ width: CGFloat) {
            let inner = width - 2 * HexMenu.side
            column = min(inner / CGFloat(HexMenu.columns), Hex.tile * Hex.halfWidth)
            radius = min((column - 22) / 3.0.squareRoot(), 54)
            left = (width - CGFloat(HexMenu.columns) * column) / 2
        }
    }

    /// Où sont les choses, sans redessiner quand elles bougent.
    @MainActor
    final class Places {
        /// Le bas du titre.
        var title: CGFloat = 0
        /// Le défilement de chaque page.
        var scrolls: [Int: CGFloat] = [:]

        /// Le haut des cases d'une page : sous le titre, et sous le bandeau de MEDIA.
        fileprivate func top(_ model: CommandModel, _ tab: Int) -> CGFloat {
            title + HexMenu.top + (model.isMedia(tab) ? 10 + NowPlaying.height(model.track) : 0)
        }

        func cell(_ model: CommandModel, _ index: Int, _ tab: Int, _ layout: ScreenLayout) -> Cell? {
            guard title > 0, let at = model.positions(tab).firstIndex(of: index) else { return nil }
            let grid = Grid(layout.size.width)
            let first = top(model, tab) + HexMenu.gridTop + grid.radius
            let y = first + HexMenu.rowShift(first, layout.center.y, Hex.tile) + CGFloat(at / HexMenu.columns) * grid.row - (scrolls[tab] ?? 0)
            let x = grid.left + (CGFloat(at % HexMenu.columns) + 0.5) * grid.column
            return Cell(center: CGPoint(x: x, y: y), radius: grid.radius, name: model.cards[index].def.icon, icon: grid.icon, accent: model.accent(index, .now) != nil)
        }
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
    @Environment(\.layout) private var layout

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
            AgentLine(title: model.agent.name, info: model.info, trouble: model.trouble).modifier(Trail(p: p, part: .menu, moving: traveling))
            heading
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
            pager.padding(.top, Self.top).modifier(Trail(p: p, part: .menu, moving: traveling)).opacity(shown)
            TabBar(items: items, selected: tab, width: layout.size.width, inset: layout.insets.bottom) { show($0) }
                .modifier(Trail(p: p, part: .menu, moving: traveling, drop: bar))
                .offset(y: bar * (1 - shown))
        }
        .padding(.top, layout.insets.top)
        .onChange(of: tab, initial: true) { model.showTab(tab) }
        .onChange(of: model.menuOpen) { model.showTab(tab) }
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
        case .routines: scroll(i) { routines }
        case .logs: RecentLogs(agent: model.agent, visible: tab == i && model.menuOpen)
        }
    }

    private func scroll(_ i: Int, @ViewBuilder _ cells: () -> some View) -> some View {
        // Le bandeau de MEDIA change la place des cases, pas les autres pages
        let first = title + Self.top + (model.isMedia(i) ? 10 + NowPlaying.height(model.track) : 0) + Self.gridTop + Grid(layout.size.width).radius
        return ScrollView {
            cells()
                .frame(maxWidth: .infinity)
                .padding(.top, Self.gridTop + (title == 0 ? 0 : Self.rowShift(first, layout.center.y, Hex.tile)))
                .padding(.bottom, 12)
        }
        .scrollBounceBehavior(.basedOnSize)
        .onScrollGeometryChange(for: CGFloat.self) { $0.contentOffset.y } action: { places.scrolls[i] = $1 }
    }

    @ViewBuilder
    private func commands(_ i: Int) -> some View {
        let positions = model.positions(i)
        if positions.isEmpty {
            Text("nothing here on this PC").font(Typeface.mono(13).font).foregroundStyle(Palette.brume).padding(.top, 48)
        } else {
            rows(positions) { index, links in
                let card = model.cards[index], instant = model.isInstant(card)
                TimelineView(.periodic(from: .now, by: model.hasAccents ? 0.5 : 3600)) { time in
                    MenuCell(face: .init(name: card.tag, spoken: card.label, icon: card.def.icon, grid: Grid(layout.size.width), links: links,
                             accent: model.accent(index, time.date), failed: model.outcome(card), instant: instant, shot: model.shots[card.id], filled: picked == index && !traveling,
                             away: traveling && (picked ?? model.index) == index, opens: "\(index)"), onHold: instant ? { onPick(index) } : nil) { if instant { onShoot(index) } else { onPick(index) } }
                        .equatable()
                }
            }
            if positions.contains(where: { model.isInstant(model.cards[$0]) }) {
                Text("bright edge: runs at once\nhold: opens its page")
                    .font(Typeface.mono(Typeface.sp(12)).font)
                    .foregroundStyle(Palette.brume)
                    .multilineTextAlignment(.center)
                    .padding(.top, 8)
            }
        }
    }

    /// Les routines s'ouvrent dans leur page ; NEW ouvre l'éditeur.
    private var routines: some View {
        rows(Array(0...model.routines.count)) { at, links in
            let routine = at < model.routines.count ? model.routines[at] : nil
            MenuCell(face: .init(name: Format.tagName(routine?.name ?? "New"), spoken: routine?.name ?? "New routine", icon: routine == nil ? "plus_circled" : "routine",
                     grid: Grid(layout.size.width), links: links, held: routine?.isHeld == true, opens: routine.map { "\($0.id) \($0.fingerprint)" } ?? "")) {
                Haptics.tap()
                Router.shared.push(routine.map { .routine(model.agent, $0) } ?? .routineEdit(model.agent, Routine(agentId: model.agent.id), onDone: { _ in }))
            }
        }
    }

    private func rows(_ positions: [Int], @ViewBuilder _ cell: @escaping (Int, Set<HorizontalEdge>) -> some View) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(stride(from: 0, to: positions.count, by: Self.columns)), id: \.self) { start in
                HStack(spacing: 0) {
                    ForEach(start..<min(start + Self.columns, positions.count), id: \.self) { at in
                        let left: Set<HorizontalEdge> = at > start ? [.leading] : []
                        cell(positions[at], at < min(start + Self.columns, positions.count) - 1 ? left.union([.trailing]) : left)
                    }
                }
            }
        }
        .frame(width: Grid(layout.size.width).column * CGFloat(Self.columns), alignment: .leading)
    }

    // MARK: - Les onglets

    private var items: [TabBar.Item] {
        model.tabs.indices.map { i in
            let ends = model.positions(i).compactMap { model.outcome(model.cards[$0]) }
            return TabBar.Item(id: i, label: Format.tagName(model.tabs[i].label), icon: model.tabs[i].icon, failed: ends.isEmpty ? nil : ends.contains(true))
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
        let grid: HexMenu.Grid
        let links: Set<HorizontalEdge>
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
    }

    let face: Face
    /// Tenue 0,5 s.
    var onHold: (() -> Void)?
    let action: () -> Void
    @State private var holding: Task<Void, Never>?
    @State private var held = false

    nonisolated static func == (a: Self, b: Self) -> Bool { a.face == b.face }

    var body: some View {
        let r = face.grid.radius, half = r * Hex.halfWidth
        let type = Typeface.pixel(15)
        let text = "\\\\" + (face.accent ?? face.name)
        let width = max(2 * half, min(type.width(text) + 8, face.grid.column - 6))
        let white = face.filled || face.shot == .sent, done = face.shot == .done
        Button {
            // Le doigt qui a ouvert la page se lève : ce n'est pas un toucher
            if !held { action() }
        } label: {
            ZStack(alignment: .topLeading) {
                Canvas { context, size in
                    // Le trait du bord sort de la case d'un point
                    let c = CGPoint(x: size.width / 2, y: size.height / 2)
                    let hex = Hex.outline(c, r)
                    if white || done { context.fill(hex, with: .color(done ? Palette.cyan : Palette.craie)) }
                    if done { context.stroke(Hex.check(c, r), with: .color(Palette.noir), style: StrokeStyle(lineWidth: r * Hex.markLine / Hex.tile, lineCap: .square, lineJoin: .miter)) }
                    if !face.away {
                        let edge = done || face.accent != nil && !white ? Palette.cyan : face.instant ? Palette.brume : Palette.acier
                        context.stroke(hex, with: .color(edge), lineWidth: face.instant ? 3 : Hex.line)
                    }
                    var lines = Path()
                    if face.links.contains(.trailing) { lines.addLines([CGPoint(x: c.x + half + 3, y: c.y), CGPoint(x: size.width - 3, y: c.y)]) }
                    if face.links.contains(.leading) { lines.addLines([CGPoint(x: 3, y: c.y), CGPoint(x: c.x - half - 3, y: c.y)]) }
                    context.stroke(lines, with: .color(Palette.acier), lineWidth: Hex.line)
                }
                .frame(width: face.grid.column, height: 2 * r + 4)
                .offset(y: -2)
                if !face.away {
                    PixelIcon(name: face.icon, size: face.grid.icon, onLight: white).opacity(done ? 0 : 1).position(x: face.grid.column / 2, y: r)
                    badge.offset(x: half)
                }
                Text(verbatim: text)
                    .font(type.font)
                    .foregroundStyle(Palette.noir)
                    .lineLimit(1)
                    .padding(.horizontal, 4)
                    .frame(width: width, height: 19, alignment: .leading)
                    .background(Palette.craie)
                    .offset(x: face.grid.column / 2 - half, y: 2 * r + 8)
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
