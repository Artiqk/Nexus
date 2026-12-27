import SwiftUI

/// FILES : le chemin, la liste d'un dossier, et en bas les trois hexagones d'actions du fichier choisi
/// (ui/FilesActivity.java et ui/FileZone.java sur Android), sur les croisements du fond. Les faits du
/// fichier tiennent de part et d'autre du premier ; la barre-minuteur ou un échec, sous lui.
struct FilesScreen: View {
    let listed: Command
    @State private var model: FilesModel
    /// L'ouverture des hexagones, de 0 à 1.
    @State private var at = 0.0
    @State private var position = ScrollPosition(edge: .top)
    /// Le haut de la liste, dans l'écran.
    @State private var listTop: CGFloat = 0
    @State private var query = ""
    @State private var newName = ""
    @State private var nameSelection: TextSelection?
    @State private var keyboard: CGFloat = 0
    /// Une lecture dure depuis plus d'une seconde.
    @State private var late = false
    @FocusState private var focus: Field?
    @Environment(\.layout) private var layout

    private enum Field { case search, name }

    private static let side: CGFloat = 20
    /// La ligne d'aide, sans hexagones.
    private static let closed: CGFloat = 40

    init(agent: Agent, listed: Command) {
        self.listed = listed
        _model = State(initialValue: FilesModel(agent))
    }

    /// Le croisement du premier hexagone : le plus bas qui laisse les deux autres au-dessus de la barre de gestes.
    private var middle: CGFloat {
        let room = layout.size.height - max(layout.insets.bottom, 16) - ActionHex.radius - ActionHex.drop - layout.center.y
        return layout.center.y + (room / Hex.tile).rounded(.down) * Hex.tile
    }

    /// Le bas de la liste.
    private var infoTop: CGFloat { middle - ActionHex.radius - 4 }

    var body: some View {
        let closedFoot = Self.closed + max(keyboard, layout.insets.bottom)
        ZStack(alignment: .topLeading) {
            HexBackdrop(origin: layout.center).equatable()
            VStack(spacing: 0) {
                AgentLine(title: model.agent.name)
                header
                FileList(model: model, position: $position)
                    .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).minY } action: { listTop = $0 }
                if let load = model.load, late {
                    TimerBar(title: load.word, caption: load.legend, since: load.since).padding(EdgeInsets(top: 10, leading: Self.side, bottom: 0, trailing: Self.side))
                }
                if model.renaming != nil { renameBlock }
                Text(model.help)
                    .font(Typeface.mono(Typeface.sp(12)).font)
                    .foregroundStyle(Palette.brume)
                    .frame(maxWidth: .infinity)
                    .frame(height: Self.closed)
                    .modifier(Along(p: at, opacity: { max(0, 1 - 3 * $0) }))
                    .frame(height: closedFoot + (layout.size.height - infoTop - closedFoot) * at, alignment: .top)
            }
            .padding(.top, layout.insets.top)
            .frame(width: layout.size.width, height: layout.size.height)
            facts
            ActionHex(usable: model.usable, count: model.ticked.count, busy: model.work?.part, holdStart: model.isDeleting ? .distantPast : model.holdStart, open: at,
                      onTap: { model.act($0) }, onHold: { model.holdDelete() }, onRelease: { model.releaseDelete() })
                .position(x: layout.center.x, y: middle + ActionHex.drop / 2)
            if let text = model.text { TextPage(file: text) { model.text = nil } }
        }
        .frame(width: layout.size.width, height: layout.size.height)
        .contentShape(Rectangle())
        .onTapGesture { model.unselect() }
        .onAppear { model.start(listed) }
        .onBack { model.back() }
        .onClose { model.close() }
        .onChange(of: model.place) { move() }
        .onChange(of: model.searching) {
            focus = model.searching ? .search : nil
            if !model.searching { query = "" }
        }
        .onChange(of: model.renaming?.name) { if model.renaming == nil { focus = nil } }
        .task(id: model.load?.since) {
            late = false
            guard model.load != nil, (try? await Task.sleep(for: .seconds(Timing.loaderAfter))) != nil else { return }
            late = true
        }
        .onReceive(NotificationCenter.default.publisher(for: UIResponder.keyboardWillChangeFrameNotification)) { note in
            guard let frame = note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? CGRect else { return }
            withAnimation(calm ? nil : .easeOut(duration: 0.25)) { keyboard = max(0, layout.size.height - frame.minY) }
        }
    }

    // MARK: - Les hexagones et la liste

    /// Les hexagones s'ouvrent ou se ferment, et la liste met la ligne choisie au milieu. Une case cochée de
    /// plus reste seulement en vue, avec une ligne de chaque côté : la suivante ne fuit pas le doigt.
    private func move() {
        let place = model.place, opening = model.isOpen && at == 0
        withAnimation(calm ? nil : Timing.out(model.isOpen ? Timing.actionsOpen : Timing.actionsClose)) { at = model.isOpen ? 1 : 0 }
        var y = place.y ?? model.offset
        if model.isOpen, let row = place.row, let index = model.items.firstIndex(where: { if case .entry(let file, _) = $0 { file.name == row && file.kind != .folder } else { false } }) {
            let rows = FileRows(model.items)
            let top = FileList.top + rows.tops[index], tall = rows.tops[index + 1] - rows.tops[index], room = infoTop - listTop
            y = opening || row == model.current ? top + (tall - room) / 2 : min(max(y, top + 2 * tall - room), top - tall)
            y = max(0, min(y, FileList.top + rows.height + FileList.bottom - room))
        } else if place.y == nil { return }
        if place.y == nil, !calm { withAnimation(Timing.out(Timing.actionsOpen)) { position.scrollTo(y: y) } } else { position.scrollTo(y: y) }
    }

    private var facts: some View {
        let facts = model.facts
        // Entre les hexagones de RENAME et de DELETE
        let pocket = 2 * (Hex.tile - ActionHex.radius) * Hex.halfWidth - 16
        return ZStack(alignment: .top) {
            if let work = model.work {
                TimerBar(caption: work.legend, since: work.since, progress: work.progress).frame(width: pocket).padding(.top, middle + ActionHex.radius + 8)
            } else if facts.failed {
                Text(verbatim: facts.kind).foregroundStyle(Palette.alerteTexte).multilineTextAlignment(.center).lineLimit(4)
                    .frame(width: pocket).padding(.top, middle + ActionHex.radius + 8)
            } else {
                HStack(spacing: 2 * ActionHex.radius * Hex.halfWidth + 16) {
                    VStack(alignment: .leading, spacing: 0) {
                        Text(verbatim: facts.kind).foregroundStyle(Palette.craie)
                        Text(verbatim: facts.detail)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    VStack(alignment: .trailing, spacing: 0) {
                        Text(verbatim: facts.size).foregroundStyle(Palette.craie)
                        Text(verbatim: facts.hint)
                    }
                    .frame(maxWidth: .infinity, alignment: .trailing)
                }
                .foregroundStyle(Palette.brume)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .padding(.horizontal, Self.side)
                .padding(.top, infoTop + 8)
            }
        }
        .font(Typeface.mono(Typeface.sp(11)).font)
        .frame(width: layout.size.width)
        .modifier(Along(p: at, opacity: ActionHex.reveal))
        .allowsHitTesting(false)
        .accessibilityHidden(at < 1)
    }

    // MARK: - En-tête

    private var header: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                FolderTag(crumbs: model.crumbs, passage: model.passage) { model.open($0) }
                CloseHex()
            }
            HStack(spacing: 6) {
                if model.canSearch { ToolTag(name: "SEARCH", icon: "search") { model.openSearch(); focus = .search } }
                ToolTag(name: "REFRESH", icon: "reboot") { model.refresh() }
            }
            .padding(.top, 8)
            if model.searching {
                TextField("", text: $query, prompt: Text(verbatim: "name contains…").foregroundStyle(Palette.brume))
                    .focused($focus, equals: .search)
                    .submitLabel(.search)
                    .onChange(of: query) { if query.count > 100 { query = String(query.prefix(100)) } }
                    .onSubmit { model.search(query) }
                    .modifier(FieldLook(focused: focus == .search))
                    .accessibilityIdentifier("search")
                    .padding(.top, 6)
            }
        }
        .padding(.horizontal, Self.side)
    }

    // MARK: - RENAME

    private var renameBlock: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("RENAME").font(Typeface.mono(Typeface.sp(11)).font).foregroundStyle(Palette.brume)
            TextField("", text: $newName, selection: $nameSelection)
                .focused($focus, equals: .name)
                .submitLabel(.done)
                .onChange(of: newName) { if newName.count > 200 { newName = String(newName.prefix(200)) } }
                .onSubmit { model.rename(to: newName) }
                .modifier(FieldLook(focused: focus == .name))
                .accessibilityIdentifier("new name")
            HStack(spacing: 6) {
                ActionButton(label: "Cancel", kind: .link, wide: true) { model.cancelRename() }
                ActionButton(label: "Rename", wide: true) { model.rename(to: newName) }
            }
        }
        .padding(EdgeInsets(top: 10, leading: Self.side, bottom: 0, trailing: Self.side))
        .task {
            newName = model.renaming?.name ?? ""
            focus = .name
            // Le nom sans l'extension est choisi : on tape tout de suite le nouveau nom
            try? await Task.sleep(for: .milliseconds(100))
            let end = newName.lastIndex(of: ".").flatMap { $0 > newName.startIndex ? $0 : nil } ?? newName.endIndex
            nameSelection = TextSelection(range: newName.startIndex..<end)
        }
    }

    struct FieldLook: ViewModifier {
        let focused: Bool

        func body(content: Content) -> some View {
            content
                .font(Typeface.mono(Typeface.sp(17)).font)
                .foregroundStyle(Palette.craie)
                .tint(Palette.craie)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(Palette.acier)
                .overlay(alignment: .bottom) { Rectangle().fill(focused ? Palette.craie : Palette.brume).frame(height: 2) }
        }
    }
}

/// La part faite d'un passage d'un dossier à l'autre, de 0 à 1.
private func part(_ passage: FilesModel.Passage?, _ now: Date) -> Double {
    guard let passage else { return 1 }
    return UnitCurve.bezier(startControlPoint: UnitPoint(x: 0.215, y: 0.61), endControlPoint: UnitPoint(x: 0.355, y: 1))
        .value(at: min(1, max(0, now.timeIntervalSince(passage.start) / Timing.folder)))
}

/// « ~\Documents\Photos » : les dossiers parents, gris et soulignés, s'ouvrent d'un toucher. D'un
/// dossier à l'autre, le dernier nom s'écrit, ou s'efface en remontant.
private struct FolderTag: View {
    let crumbs: [PcPath.Crumb]
    let passage: FilesModel.Passage?
    let onOpen: (String) -> Void

    var body: some View {
        TimelineView(.animation(paused: passage == nil)) { time in
            let q = part(passage, time.date), up = passage?.up == true && q < 1
            let shown = up ? passage?.crumbs ?? crumbs : crumbs
            HStack(spacing: 0) {
                ForEach(Array(shown.enumerated()), id: \.offset) { i, crumb in
                    if let target = crumb.target {
                        if i > 0 { Text(verbatim: PcPath.separator) }
                        Button { onOpen(target) } label: {
                            Text(verbatim: crumb.label).underline().foregroundStyle(Palette.categorieSurBlanc).contentShape(Rectangle().inset(by: -8))
                        }
                        .buttonStyle(Still())
                        .accessibilityLabel(target.isEmpty ? "User folder" : crumb.label)
                    } else {
                        let tail = i > 0 ? PcPath.separator + crumb.label : crumb.label
                        Text(verbatim: i > 0 ? String(tail.prefix(Int((Double(tail.count) * (up ? 1 - q : q)).rounded()))) : tail)
                            .truncationMode(.middle)
                            .accessibilityLabel(crumb.label)
                            .accessibilityAddTraits(.isHeader)
                    }
                }
            }
            .modifier(TagStyle(size: 22, wide: true))
        }
    }
}

/// Les hauteurs des lignes, connues d'avance : la liste défile au point près et ne dessine que ce qui se voit.
struct FileRows {
    /// Le haut de chaque ligne, puis celui de la fin.
    let tops: [CGFloat]
    var height: CGFloat { tops[tops.count - 1] }

    init(_ items: [FilesModel.Item]) {
        func line(_ size: CGFloat) -> CGFloat { ceil(Typeface.mono(Typeface.sp(size)).uiFont.lineHeight) }
        // Le trait du bas compris ; le chevron d'un dossier est plus haut que son nom
        let file = line(13) + 21, folder = line(16) + 21, legend = line(11) + 6
        var tops: [CGFloat] = [0]
        for item in items {
            let height: CGFloat = switch item {
            case .head: legend
            case .section(_, let first): legend + (first ? 6 : 12)
            case .up: folder
            case .entry(let entry, _): entry.kind == .folder ? folder : file
            }
            tops.append(tops[tops.count - 1] + height)
        }
        self.tops = tops
    }
}

/// La liste d'un dossier, ou les résultats d'une recherche, puis une ligne d'état.
private struct FileList: View {
    static let top: CGFloat = 4
    static let bottom: CGFloat = 16
    private static let side: CGFloat = 20
    private static let shift: CGFloat = 40
    /// On redessine quand le défilement change de cran, pas à chaque image.
    private static let step: CGFloat = 200

    let model: FilesModel
    @Binding var position: ScrollPosition
    @State private var notch = 0
    @Environment(\.layout) private var layout

    var body: some View {
        // Mesurées une fois, pas à chaque image du passage
        let items = model.items, sizes = FileRows(items), before = model.passage.map { FileRows($0.items) }
        TimelineView(.animation(paused: model.passage == nil)) { time in
            let q = part(model.passage, time.date), shift = model.passage?.up == true ? -Self.shift : Self.shift
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    rows(items, sizes, CGFloat(notch) * Self.step)
                    if !model.note.text.isEmpty {
                        Text(verbatim: model.note.text)
                            .font(Typeface.mono(Typeface.sp(12)).font)
                            .foregroundStyle(model.note.alert ? Palette.alerteTexte : Palette.brume)
                            .padding(.top, 12)
                    }
                }
                .padding(EdgeInsets(top: Self.top, leading: Self.side, bottom: Self.bottom, trailing: Self.side))
                .frame(maxWidth: .infinity, alignment: .leading)
                .offset(x: shift * (1 - q))
                .opacity(model.passage == nil ? 1 : max(0, min(1, (q - 0.3) * 1.5)))
            }
            .scrollPosition($position)
            .onScrollGeometryChange(for: CGFloat.self) { $0.contentOffset.y + $0.contentInsets.top } action: { _, y in
                model.offset = y
                let next = Int(max(0, y) / Self.step)
                if next != notch { notch = next }
            }
            .overlay(alignment: .topLeading) {
                if let passage = model.passage, let before {
                    rows(passage.items, before, passage.offset)
                        .padding(EdgeInsets(top: Self.top, leading: Self.side, bottom: 0, trailing: Self.side))
                        .offset(x: -shift * q, y: -passage.offset)
                        .opacity(max(0, 1 - 2 * q))
                        .frame(maxHeight: .infinity, alignment: .top)
                        .allowsHitTesting(false)
                        .accessibilityHidden(true)
                }
            }
            .clipped()
        }
        .frame(maxHeight: .infinity)
        .task(id: model.passage?.start) {
            guard model.passage != nil, (try? await Task.sleep(for: .seconds(Timing.folder))) != nil else { return }
            model.passed()
        }
    }

    /// Seulement les lignes autour de l'écran, chacune à sa place.
    private func rows(_ items: [FilesModel.Item], _ rows: FileRows, _ from: CGFloat) -> some View {
        let seen = items.indices.filter { rows.tops[$0 + 1] > from - Self.step && rows.tops[$0] < from + layout.size.height + Self.step }
        return ZStack(alignment: .topLeading) {
            Color.clear
            ForEach(seen, id: \.self) { i in
                row(items[i])
                    .frame(height: rows.tops[i + 1] - rows.tops[i])
                    .offset(y: rows.tops[i])
            }
        }
        .frame(height: rows.height, alignment: .top)
    }

    @ViewBuilder
    private func row(_ item: FilesModel.Item) -> some View {
        let legend = Typeface.mono(Typeface.sp(11)).font
        switch item {
        case .head(let text):
            Text(verbatim: text).font(legend).foregroundStyle(Palette.brume).lineLimit(1).minimumScaleFactor(0.7)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        case .section(let name, _):
            HStack(spacing: 10) {
                Text(name).font(legend).kerning(11 * 0.25).foregroundStyle(Palette.brume)
                Rectangle().fill(Palette.acier).frame(height: 1)
            }
            .padding(.bottom, 6)
            .frame(maxHeight: .infinity, alignment: .bottom)
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isHeader)
        case .up:
            Button { model.up() } label: { FileRow(name: "..", meta: "", isFolder: true) }.buttonStyle(Still()).accessibilityLabel("Parent folder")
        case .entry(let file, let found):
            entry(file, found)
        }
    }

    private func entry(_ file: RemoteFile, _ found: Bool) -> some View {
        let isFolder = file.kind == .folder
        let on = !found && model.ticked.contains(file.name), white = !found && !isFolder && model.current == file.name
        let meta = found ? PcPath.shown(PcPath.parent(file.path))
            : isFolder ? (file.items < 0 ? "" : Format.plural(file.items, "item"))
            : Format.bytes(file.size) + (file.isTooBig ? " · too big" : "")
        return Button { model.tap(file, found: found) } label: {
            FileRow(name: file.name, meta: meta, isFolder: isFolder, found: found, isTicked: on, isWhite: white,
                    isDoomed: !found && !isFolder && model.doomed.contains(file.name), isQuiet: file.isTooBig && !on)
        }
        .buttonStyle(Still())
        .accessibilityLabel(file.name)
        .accessibilityValue(meta)
        .accessibilityAddTraits(white ? .isSelected : [])
        .accessibilityActions { if white { Button("Unselect") { model.unselect() } } }
        .overlay(alignment: .leading) {
            if !isFolder, !found {
                // La case et l'étiquette de type, sur toute la hauteur de la ligne
                Button { model.tick(file) } label: { Color.clear.contentShape(Rectangle()) }
                    .buttonStyle(Still())
                    .frame(width: FileRow.tickZone)
                    .accessibilityLabel("Tick " + file.name)
                    .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
    }
}

/// Une ligne : la case (fichiers), l'icône de dossier ou l'étiquette de type, le nom, le détail à
/// droite, « > » pour entrer dans un dossier. Choisie, elle s'inverse ; cochée, son fond est gris ;
/// sur le point de partir à la Corbeille, elle est rouge.
private struct FileRow: View {
    static let tickZone = 6 + HexBox.size + 10 + TypeTag.slot

    let name: String
    let meta: String
    let isFolder: Bool
    var found = false
    var isTicked = false
    var isWhite = false
    var isDoomed = false
    /// Trop gros pour TRANSFER, et pas coché.
    var isQuiet = false

    var body: some View {
        let plain: Color? = isDoomed ? Palette.craie : isWhite ? Palette.noir : nil
        HStack(spacing: 0) {
            Group { if isFolder || found { Color.clear } else { HexBox(isOn: isTicked, onLight: isWhite && !isDoomed) } }
                .frame(width: HexBox.size, height: HexBox.size)
                .padding(.trailing, 10)
            if isFolder { PixelIcon(name: "files", size: 16).frame(width: TypeTag.slot, alignment: .leading) } else {
                TypeTag(name: name, color: plain ?? Palette.brume, edge: plain ?? Palette.trait)
            }
            Text(verbatim: name)
                .font(Typeface.mono(Typeface.sp(13)).font)
                .foregroundStyle(plain ?? (isQuiet ? Palette.trait : Palette.craie))
                .truncationMode(.middle)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(verbatim: meta)
                .font(Typeface.mono(Typeface.sp(11)).font)
                .foregroundStyle(plain ?? (isQuiet ? Palette.trait : Palette.brume))
                .truncationMode(.head)
                // Le détail passe avant le nom, sauf le long chemin d'un résultat
                .layoutPriority(found ? 0 : 1)
                .padding(.leading, 10)
            if isFolder { Text(verbatim: ">").font(Typeface.mono(Typeface.sp(16)).font).foregroundStyle(Palette.craie).padding(.leading, 10) }
        }
        .lineLimit(1)
        .padding(.horizontal, 6)
        .frame(maxHeight: .infinity)
        .background(isDoomed ? Palette.alerte : isWhite ? Palette.craie : isTicked ? Palette.graphite : .clear)
        .padding(.bottom, 1)
        .overlay(alignment: .bottom) { Rectangle().fill(Palette.acier).frame(height: 1) }
        .contentShape(Rectangle())
    }
}
