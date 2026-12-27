import SwiftUI

/// FILES : le dossier de l'utilisateur du PC, dossier par dossier (ui/FilesActivity.java sur Android).
///
/// Toucher le nom d'un fichier le choisit : il passe en blanc, et les hexagones d'actions s'ouvrent.
/// Un second toucher l'ouvre ; toucher le fond ne le choisit plus. Toucher sa case le coche. TRANSFER et
/// DELETE valent pour les fichiers cochés, sinon pour le blanc ; RENAME, pour le blanc, sinon pour le seul coché.
@MainActor @Observable
final class FilesModel {

    /// Ce que la liste montre, de haut en bas.
    enum Item: Equatable {
        /// La première ligne d'une recherche.
        case head(String)
        case section(String, first: Bool)
        case up
        case entry(RemoteFile, found: Bool)
    }

    /// Une lecture en cours : la barre paraît après 1 s.
    struct Load: Equatable {
        let word: String
        let legend: String
        let since = Date.now
    }

    /// Une action en cours, à la place des faits.
    struct Work {
        /// L'action, nil pour DELETE.
        let part: ActionHex.Part?
        var legend: String
        var progress: Double?
        let since = Date.now
    }

    /// Deux faits à gauche, deux à droite.
    struct Facts: Equatable {
        var kind = ""
        var detail = ""
        var size = ""
        var hint = ""
        /// Un échec : une seule ligne, rouge.
        var failed = false
    }

    /// Où amener la liste. y : là d'où elle part, nil si elle ne bouge pas ; row : la ligne à garder en vue.
    struct Place: Equatable {
        let id: Int
        let y: CGFloat?
        let row: String?
    }

    /// Le passage d'un dossier à l'autre : l'ancienne liste sort d'un côté, la nouvelle entre de l'autre.
    struct Passage {
        let items: [Item]
        let offset: CGFloat
        let crumbs: [PcPath.Crumb]
        /// On remonte.
        let up: Bool
        let start = Date.now
    }

    struct TextFile {
        let title: String
        let facts: String
        let lines: [[Character]]
    }

    /// Les dossiers proposés en raccourcis, en haut du dossier de l'utilisateur, dans cet ordre.
    private static let shortcuts = ["Desktop", "Documents", "Downloads", "Pictures", "Videos", "Music"]

    let agent: Agent
    /// Le dossier affiché.
    private(set) var path = ""
    private(set) var items: [Item] = []
    /// Les fichiers du dossier affiché, par nom ; vide pendant une recherche.
    private(set) var files: [String: RemoteFile] = [:]
    /// Le fichier touché, sur fond blanc.
    private(set) var current: String?
    /// Les fichiers cochés, dans l'ordre des touchers.
    private(set) var ticked: [String] = []
    /// Pendant le maintien de DELETE, puis l'effacement : les fichiers qui partent, en rouge.
    private(set) var doomed: Set<String> = []
    private(set) var load: Load?
    private(set) var work: Work?
    private(set) var facts = Facts()
    /// Une ligne sous la liste : dossier vide, erreur.
    private(set) var note: (text: String, alert: Bool) = ("", false)
    private(set) var place = Place(id: 0, y: nil, row: nil)
    private(set) var passage: Passage?
    private(set) var holdStart: Date?
    /// Les hexagones d'actions sont ouverts.
    private(set) var isOpen = false
    /// Le champ de recherche est là ; results : la liste montre ce qu'il a trouvé.
    private(set) var searching = false
    private(set) var results = false
    /// Le fichier dont on tape le nouveau nom.
    private(set) var renaming: RemoteFile?
    var text: TextFile?

    /// Où en est le défilement, tenu à jour par la page.
    @ObservationIgnored var offset: CGFloat = 0
    /// Où l'on en était dans chaque dossier : on y revient en remontant.
    private var scrolls: [String: CGFloat] = [:]
    private var listing = false
    /// Le dossier demandé pendant une lecture : lu juste après, à la place du résultat en cours.
    private var queued: String?
    /// Après une recherche ou un renommage : le fichier à choisir une fois le dossier lu.
    private var pendingSelect: String?
    private var stopSound: (() -> Void)?
    private var started = false
    private var tasks: [Task<Void, Never>] = []

    init(_ agent: Agent) { self.agent = agent }

    /// La page paraît, sur ce que la commande a déjà lu.
    func start(_ listed: Command) {
        guard !started else { return }
        started = true
        if let result = listed.object { show("", result) } else { list("") }
    }

    func close() {
        stopHold()
        tasks.forEach { $0.cancel() }
    }

    /// Le travail s'arrête avec la page.
    private func run(_ work: @escaping @MainActor () async throws -> Void) {
        tasks.append(Task { _ = try? await work() })
    }

    // MARK: - Dossiers

    var canSearch: Bool { agent.commands.contains(CommandIds.fileSearch) }
    private var acting: Bool { work != nil }

    /// Lit un dossier ; la liste actuelle reste jusqu'à la réponse.
    private func list(_ target: String) {
        if listing { return queued = target }
        if !results { scrolls[path] = offset }
        read(CommandIds.fileList, PcPath.parameter(CommandIds.fileList, target), PcPath.shown(target)) { answer in
            switch answer {
            case .success(let json): self.show(target, json)
            case .failure(let refusal): self.say("> cannot open \(PcPath.shown(target))\n> \(refusal.why)", alert: true)
            }
        }
    }

    /// Une lecture à la fois. Un dossier touché entre-temps passe avant ce résultat.
    private func read(_ cmdId: String, _ parameters: Json, _ target: String, then: @escaping (Result<Json, Runner.Refusal>) -> Void) {
        listing = true
        load = Load(word: Waiting.word(cmdId), legend: (Session.shared.catalogue?.command(cmdId)?.tag).map { $0 + " · " + target } ?? target)
        run {
            let answer: Result<Json, Runner.Refusal>
            do { answer = .success(try await Runner.result(self.agent, cmdId, parameters).json) } catch let refusal as Runner.Refusal { answer = .failure(refusal) }
            self.listing = false
            self.load = nil
            if let next = self.queued {
                self.queued = nil
                return self.list(next)
            }
            if case .failure = answer { Sfx.failure() }
            then(answer)
        }
    }

    private func show(_ folder: String, _ json: Json) {
        let moved = folder != path
        if moved, !calm { passage = Passage(items: items, offset: offset, crumbs: crumbs, up: path.hasPrefix(folder)) }
        path = folder
        stopHold()
        renaming = nil
        // Le choix ne survit pas à un changement de dossier
        if moved {
            ticked = []
            current = nil
        }
        searching = false
        results = false
        let all = json.list("entries").map(RemoteFile.init)
        items = folder.isEmpty ? Self.root(all) : [Item.up] + all.map { Item.entry($0, found: false) }
        files = Dictionary(all.filter { $0.kind != .folder }.map { ($0.name, $0) }) { first, _ in first }
        // Un fichier choisi qui n'est plus là (supprimé, renommé ailleurs) ne compte plus
        ticked.removeAll { files[$0] == nil }
        if let current, files[current] == nil { self.current = nil }
        say(all.isEmpty ? "> empty folder" : json.bool("truncated") == true ? "> only the first \(all.count) items are listed" : "")
        let found = pendingSelect.flatMap { files[$0]?.name }
        pendingSelect = nil
        if let found { current = found }
        offer(found, from: scrolls[folder] ?? 0)
    }

    /// Le dossier de l'utilisateur : les raccourcis d'abord, puis tout le reste.
    private static func root(_ all: [RemoteFile]) -> [Item] {
        let first = shortcuts.compactMap { name in all.first { $0.kind == .folder && $0.name.caseInsensitiveCompare(name) == .orderedSame } }
        let rest = all.filter { !first.contains($0) }
        var items: [Item] = []
        if !first.isEmpty { items += [Item.section("SHORTCUTS", first: true)] + first.map { Item.entry($0, found: false) } }
        if !first.isEmpty, !rest.isEmpty { items.append(.section("USER FOLDER", first: false)) }
        return items + rest.map { Item.entry($0, found: false) }
    }

    func passed() { passage = nil }

    private func say(_ text: String, alert: Bool = false) { note = (text, alert) }

    /// Le path tag ; pendant une recherche, un seul mot.
    var crumbs: [PcPath.Crumb] { results ? [PcPath.Crumb(label: "SEARCH", target: nil)] : PcPath.crumbs(path) }

    /// Un dossier parent touché dans le path tag.
    func open(_ target: String) {
        if acting { return }
        list(target)
    }

    func refresh() {
        if acting { return }
        if searching { closeSearch() } else { list(path) }
    }

    func up() { if !acting { list(PcPath.parent(path)) } }

    /// Ferme le texte, puis la recherche, puis remonte d'un dossier. Faux : la page se ferme.
    func back() -> Bool {
        if text != nil {
            text = nil
            return true
        }
        if acting { return false }
        if searching {
            closeSearch()
            return true
        }
        if path.isEmpty { return false }
        up()
        return true
    }

    // MARK: - Recherche

    func openSearch() {
        if acting { return }
        searching = true
        renaming = nil
        offer()
    }

    /// Le champ reste jusqu'à ce que le dossier soit relu.
    private func closeSearch() { list(path) }

    func search(_ text: String) {
        let query = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty, !listing else { return }
        say("")
        let from = path
        read(CommandIds.fileSearch, PcPath.parameter(CommandIds.fileSearch, from).merging(["query": query]) { $1 }, query) { answer in
            switch answer {
            case .success(let json): self.showResults(json, from)
            case .failure(let refusal): self.say("> search failed\n> " + refusal.why, alert: true)
            }
        }
    }

    private func showResults(_ json: Json, _ from: String) {
        if !results { scrolls[path] = offset }
        let found = json.list("results").map(RemoteFile.init)
        results = true
        files = [:]
        let head = Format.plural(found.count, "result") + (json.bool("truncated") == true ? "+" : "") + " · in \(PcPath.shown(from)) and below · "
            + Format.tenths(Double(json.int("elapsed_ms") ?? 0) / 1000)
        items = [Item.head(head.uppercased())] + found.map { Item.entry($0, found: true) }
        say(found.isEmpty ? "> nothing found" : "")
        offer(from: 0)
    }

    // MARK: - Fichiers choisis

    private var busy: Bool { acting || holdStart != nil || renaming != nil }

    /// Une ligne touchée : un dossier s'ouvre, un fichier passe en blanc (un second toucher l'ouvre),
    /// un résultat ouvre son dossier et s'y choisit.
    func tap(_ file: RemoteFile, found: Bool) {
        if found {
            if acting { return }
            if file.kind == .folder { return list(file.path) }
            pendingSelect = file.name
            return list(PcPath.parent(file.path))
        }
        if file.kind == .folder { return open(PcPath.join(path, file.name)) }
        if busy { return }
        Haptics.tap()
        if current == file.name { return act(.open) }
        current = file.name
        offer(current)
    }

    /// Le fond touché : plus de fichier en blanc. Les cases cochées restent.
    func unselect() {
        if busy || searching || text != nil || current == nil { return }
        Haptics.tap()
        current = nil
        offer()
    }

    /// La case touchée : le fichier entre dans le groupe, ou en sort.
    func tick(_ file: RemoteFile) {
        if busy { return }
        Haptics.tap()
        let on = !ticked.contains(file.name)
        if on { ticked.append(file.name) } else { ticked.removeAll { $0 == file.name } }
        offer(on ? file.name : nil)
    }

    /// Le fichier d'OPEN et de RENAME.
    private var single: RemoteFile? { current.flatMap { files[$0] } ?? (ticked.count == 1 ? files[ticked[0]] : nil) }

    /// Les fichiers de TRANSFER et DELETE.
    private var group: [RemoteFile] {
        let list = ticked.compactMap { files[$0] }
        return list.isEmpty ? current.flatMap { files[$0] }.map { [$0] } ?? [] : list
    }

    /// Les hexagones et les faits pour les fichiers choisis ; row, s'il y en a une, reste en vue.
    private func offer(_ row: String? = nil, from y: CGFloat? = nil) {
        place = Place(id: place.id + 1, y: y, row: row)
        isOpen = !searching && !group.isEmpty
        guard isOpen else { return }
        let single = single
        let hint = refusal(.transfer) ?? (single == nil ? nil : refusal(.open)) ?? refusal(.delete).map { _ in "" } ?? "hold bin to delete"
        if let single, ticked.isEmpty {
            facts = Facts(kind: single.type, detail: Format.date(single.modified), size: Format.bytes(single.size), hint: hint)
        } else {
            let count = "\(ticked.count) ticked", size = Format.bytes(RemoteFile.total(group))
            facts = if let single { Facts(kind: single.name, detail: single.type, size: count + " · " + size, hint: hint) } else {
                Facts(kind: count, detail: "tap one to open", size: size, hint: hint)
            }
        }
    }

    /// L'aide sous la liste, quand rien n'est choisi.
    var help: String { isOpen || files.isEmpty || searching || renaming != nil ? "" : "tap to select · tap again to open" }

    var usable: Set<ActionHex.Part> { Set(ActionHex.Part.allCases.filter { refusal($0) == nil }) }

    /// Pourquoi une action ne peut pas servir, ou nil si elle le peut.
    private func refusal(_ part: ActionHex.Part) -> String? {
        let needs = switch part {
        case .open: CommandIds.filePreview
        case .rename: CommandIds.fileRename
        case .delete: CommandIds.fileDelete
        case .transfer: CommandIds.fileGet
        }
        if !agent.commands.contains(needs) { return "update agent first" }
        switch part {
        case .delete: return nil
        case .transfer: return group.contains(where: \.isTooBig) ? "too big to transfer" : nil
        case .open, .rename:
            guard let single else { return "tap one file first" }
            // Sans type connu, l'agent regarde le contenu (texte ou image)
            return part == .open && single.kind == .image && single.size > Limits.imagePreview ? "too big to open" : nil
        }
    }

    func act(_ part: ActionHex.Part) {
        if acting || searching || group.isEmpty { return }
        if let refusal = refusal(part) {
            Sfx.failure()
            facts.hint = refusal
            return
        }
        switch part {
        case .open: if let single { preview(single) }
        case .rename:
            renaming = single
            isOpen = false
            // Le champ prend la place des hexagones
            place = Place(id: place.id + 1, y: nil, row: place.row)
        case .transfer:
            Router.shared.push(.transfer(agent, folder: path, files: group) { [weak self] in self?.transferred() })
        case .delete: break
        }
    }

    /// Des fichiers sont arrivés : plus rien n'est choisi.
    private func transferred() {
        ticked = []
        current = nil
        offer()
        list(path)
    }

    // MARK: - OPEN : regarder sans garder

    private func preview(_ file: RemoteFile) {
        start(.open, "opening · " + file.name)
        act(CommandIds.filePreview, PcPath.parameter(CommandIds.filePreview, PcPath.join(path, file.name))) { requestId, json in
            let name = json.text("name") ?? file.name, size = json.int("size") ?? -1
            if json.text("kind") == "text" {
                // Jusqu'à 1 Mo : hors du fil qui dessine
                let text = json.text("text") ?? ""
                let lines = await Task.detached(priority: .userInitiated) { Self.lines(text) }.value
                self.succeeded()
                self.text = TextFile(title: name, facts: [Format.bytes(size), Format.plural(lines.count, "line"), json.bool("truncated") == true ? "first \(Limits.textPreview / Limits.mb) MB" : nil, "read only"]
                    .compactMap { $0 }.joined(separator: " · ").uppercased(), lines: lines)
                return
            }
            let received = try await Runner.file(self.agent, requestId) { got, total in
                let all = total > 0 ? total : size
                self.work?.legend = "loading · " + Format.progress(got, all)
                self.work?.progress = all > 0 ? Double(got) / Double(all) : nil
            }
            defer { try? FileManager.default.removeItem(at: received) }
            guard let image = await Task.detached(operation: { Downloads.image(received) }).value else {
                throw Runner.Refusal(code: "BAD_IMAGE", why: "not a readable image")
            }
            self.succeeded()
            Router.shared.picture = Picture(image: image, title: name, info: size < 0 ? "" : Format.bytes(size))
        }
    }

    /// Les tabulations deviennent quatre espaces. En lettres : une ligne très longue se coupe sans la relire.
    nonisolated static func lines(_ text: String) -> [[Character]] {
        text.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n").replacingOccurrences(of: "\t", with: "    ")
            .split(separator: "\n", omittingEmptySubsequences: false).map(Array.init)
    }

    // MARK: - RENAME

    func cancelRename() {
        endRename()
    }

    /// Le champ du nouveau nom s'en va, les hexagones reviennent.
    private func endRename() {
        renaming = nil
        offer(single?.name)
    }

    func rename(to text: String) {
        let name = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let file = renaming, !acting, !name.isEmpty else { return }
        endRename()
        if name == file.name { return }
        start(.rename, "renaming · " + file.name)
        act(CommandIds.fileRename, PcPath.parameter(CommandIds.fileRename, PcPath.join(path, file.name)).merging(["name": name]) { $1 }) { _, json in
            self.succeeded()
            let renamed = json.text("name") ?? name
            self.pendingSelect = renamed
            // Renommé, un fichier coché le reste
            if let at = self.ticked.firstIndex(of: file.name) { self.ticked[at] = renamed }
            self.list(self.path)
        }
    }

    // MARK: - DELETE : tenu 0,5 s, vers la Corbeille

    func holdDelete() {
        let group = group
        if acting || searching || group.isEmpty { return }
        let start = Date.now
        holdStart = start
        stopSound = Sfx.hold()
        doomed = Set(group.map(\.name))
        facts = Facts(kind: "delete " + Format.plural(group.count, "file"), detail: group.map(\.name).joined(separator: ", "),
                      size: Format.bytes(RemoteFile.total(group)), hint: "let go to cancel")
        run {
            try await Task.sleep(for: .seconds(Timing.hold))
            guard self.holdStart == start else { return }
            // Le son va au bout : seul un maintien rompu le coupe
            self.stopSound = nil
            self.holdStart = nil
            Haptics.granted()
            try await self.deleteAll(group)
        }
    }

    func releaseDelete() {
        if holdStart == nil { return }
        stopHold()
        offer()
    }

    private func stopHold() {
        if holdStart == nil { return }
        holdStart = nil
        stopSound?()
        stopSound = nil
        doomed = []
    }

    /// Un fichier après l'autre ; un échec ne coupe pas la suite, le message le nomme.
    private func deleteAll(_ targets: [RemoteFile]) async throws {
        // Le dossier est fixé ici : un autre lu entre-temps changerait path en cours de route
        let folder = path
        var missed: [String] = []
        for (i, file) in targets.enumerated() {
            let legend = "deleting · \(i + 1)/\(targets.count) · \(file.name)", part = Double(i) / Double(targets.count)
            if work == nil { work = Work(part: nil, legend: legend, progress: part) } else {
                work?.legend = legend
                work?.progress = part
            }
            do {
                _ = try await Runner.result(agent, CommandIds.fileDelete, PcPath.parameter(CommandIds.fileDelete, PcPath.join(folder, file.name)))
            } catch is Runner.Refusal { missed.append(file.name) }
        }
        work = nil
        if missed.isEmpty { Sfx.success() } else { Sfx.failure() }
        let done = targets.count - missed.count
        let moved = (done == 1 && targets.count == 1 ? targets[0].name : Format.plural(done, "file")) + " moved to the Recycle Bin"
        Router.shared.notify(missed.isEmpty ? moved : moved + " · failed: " + missed.joined(separator: ", "))
        doomed = []
        let gone = Set(targets.map(\.name))
        ticked.removeAll { gone.contains($0) }
        if let current, gone.contains(current) { self.current = nil }
        offer()
        list(path)
    }

    // MARK: - L'action en cours

    /// L'hexagone de DELETE reste rouge pendant l'effacement.
    var isDeleting: Bool { work != nil && work?.part == nil }

    private func start(_ part: ActionHex.Part, _ legend: String) {
        Sfx.send()
        work = Work(part: part, legend: legend)
    }

    private func act(_ cmdId: String, _ parameters: Json, then: @escaping @MainActor (String, Json) async throws -> Void) {
        run {
            do {
                let (requestId, json) = try await Runner.result(self.agent, cmdId, parameters)
                try await then(requestId, json)
            } catch let refusal as Runner.Refusal {
                self.work = nil
                Sfx.failure()
                self.offer()
                self.facts = Facts(kind: "failed · " + refusal.why, failed: true)
            }
        }
    }

    private func succeeded() {
        work = nil
        Sfx.success()
        offer()
    }
}
