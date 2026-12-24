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
    struct Grid {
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
        let fade: (Double) -> Double = { 1 - min(1, $0 * 2.2) }
        VStack(spacing: 0) {
            AgentLine(title: model.agent.name, info: model.info, trouble: model.trouble).modifier(Along(p: p, opacity: fade))
            heading
                .padding(.horizontal, 20)
                // La page de la commande dessine l'étiquette pendant le trajet
                .opacity(traveling ? 0 : 1)
                .onGeometryChange(for: CGFloat.self) { $0.frame(in: CommandsScreen.space).maxY } action: {
                    title = $0
                    places.title = $0
                }
            if model.isMedia(tab) {
                NowPlaying(track: model.track).padding(EdgeInsets(top: 10, leading: 20, bottom: 0, trailing: 20)).modifier(Along(p: p, opacity: fade))
            }
            pager.padding(.top, Self.top).modifier(Along(p: p, opacity: fade)).opacity(shown)
            TabBar(items: items, selected: tab, width: layout.size.width) { show($0) }
                .modifier(Along(p: p, drop: { TabBar.height * min(1, $0 * 2.2) }))
                .offset(y: TabBar.height * (1 - shown))
        }
        .padding(.top, layout.insets.top)
        .padding(.bottom, layout.insets.bottom)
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
        Sfx.send()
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
                let card = model.cards[index]
                TimelineView(.periodic(from: .now, by: model.hasAccents ? 0.5 : 3600)) { time in
                    MenuCell(name: card.tag, spoken: card.label, icon: card.def.icon, grid: Grid(layout.size.width), links: links,
                             accent: model.accent(index, time.date), failed: model.outcome(card), filled: picked == index && !traveling,
                             away: traveling && (picked ?? model.index) == index) { onPick(index) }
                }
            }
        }
    }

    /// Les routines s'ouvrent dans leur page ; NEW ouvre l'éditeur.
    private var routines: some View {
        rows(Array(0...model.routines.count)) { at, links in
            let routine = at < model.routines.count ? model.routines[at] : nil
            MenuCell(name: Format.tagName(routine?.name ?? "New"), spoken: routine?.name ?? "New routine", icon: routine == nil ? "plus_circled" : "routine",
                     grid: Grid(layout.size.width), links: links, held: routine?.isHeld == true) {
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
private struct MenuCell: View {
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
    var filled = false
    /// En voyage : la place reste vide.
    var away = false
    let action: () -> Void

    var body: some View {
        let r = grid.radius, half = r * Hex.halfWidth
        let type = Typeface.pixel(15)
        let text = "\\\\" + (accent ?? name)
        let width = max(2 * half, min(type.width(text) + 8, grid.column - 6))
        Button(action: action) {
            ZStack(alignment: .topLeading) {
                Canvas { context, size in
                    // Le trait du bord sort de la case d'un point
                    let c = CGPoint(x: size.width / 2, y: size.height / 2)
                    let hex = Hex.outline(c, r)
                    if filled { context.fill(hex, with: .color(Palette.craie)) }
                    if !away { context.stroke(hex, with: .color(accent != nil && !filled ? Palette.cyan : Palette.acier), lineWidth: Hex.line) }
                    var lines = Path()
                    if links.contains(.trailing) { lines.addLines([CGPoint(x: c.x + half + 3, y: c.y), CGPoint(x: size.width - 3, y: c.y)]) }
                    if links.contains(.leading) { lines.addLines([CGPoint(x: 3, y: c.y), CGPoint(x: c.x - half - 3, y: c.y)]) }
                    context.stroke(lines, with: .color(Palette.acier), lineWidth: Hex.line)
                }
                .frame(width: grid.column, height: 2 * r + 4)
                .offset(y: -2)
                if !away {
                    PixelIcon(name: icon, size: grid.icon, onLight: filled).position(x: grid.column / 2, y: r)
                    badge.offset(x: half)
                }
                Text(verbatim: text)
                    .font(type.font)
                    .foregroundStyle(Palette.noir)
                    .lineLimit(1)
                    .padding(.horizontal, 4)
                    .frame(width: width, height: 19, alignment: .leading)
                    .background(Palette.craie)
                    .offset(x: grid.column / 2 - half, y: 2 * r + 8)
            }
            .frame(width: grid.column, height: grid.row, alignment: .topLeading)
            .contentShape(Rectangle())
        }
        .buttonStyle(Still())
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spoken)
        .accessibilityValue(failed.map { $0 ? "failed" : "done" } ?? accent ?? (held ? "hold" : ""))
        .accessibilityAddTraits(.isButton)
        .accessibilityAction(.default, action)
    }

    /// Posée sur la pointe du haut, à droite.
    @ViewBuilder
    private var badge: some View {
        if let failed { label(failed ? "FAILED" : "DONE", 13, failed ? Palette.alerte : Palette.cyan, failed ? Palette.craie : Palette.noir) }
        else if held { label("HOLD", 10, Palette.craie, Palette.noir) }
    }

    private func label(_ text: String, _ size: CGFloat, _ color: Color, _ ink: Color) -> some View {
        Text(text)
            .font(Typeface.pixel(size).font)
            .foregroundStyle(ink)
            .padding(.horizontal, 2)
            .frame(height: size + 4)
            .background(color)
            .offset(y: -(size + 4) / 2)
            .frame(width: grid.column / 2, alignment: .trailing)
    }
}
