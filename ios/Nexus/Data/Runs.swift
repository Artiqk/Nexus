import Foundation

/// Les commandes lancées depuis leur page et pas encore vues finies, tous PC confondus. Quitter
/// la page ne les arrête pas : le menu montre celles qui tournent (bord cyan) et celles qui ont
/// fini (DONE, FAILED) jusqu'à ce qu'on les ouvre.
@MainActor @Observable
final class Runs {

    static let shared = Runs()

    /// Un lancement : son suivi tant qu'il tourne, puis sa fin.
    @MainActor @Observable
    final class Entry {
        let agentId: String
        /// Le PC au départ : UPDATE compare avec celui qui revient.
        let before: Agent
        /// La carte (Card.id) et son étiquette.
        let key: String
        let name: String
        let def: Catalogue.Command
        let parameters: Json
        let started = Date.now
        fileprivate(set) var phase = "sending"
        fileprivate(set) var over = false
        fileprivate(set) var command: Command?
        /// L'erreur du serveur ou de la liaison, sans commande.
        fileprivate(set) var error: ApiError?
        @ObservationIgnored fileprivate var task: Task<Void, Never>?

        init(agent: Agent, card: Card, def: Catalogue.Command, parameters: Json) {
            agentId = agent.id
            before = agent
            key = card.id
            name = card.tag
            self.def = def
            self.parameters = parameters
        }

        var isFailed: Bool { command?.isFailed ?? true }

        /// BLACKOUT, BSOD, minuterie : la case du menu montre déjà l'état du PC, pas de DONE en plus.
        var isState: Bool {
            guard let command, !command.isFailed, let result = command.object else { return false }
            return command.cmdId == CommandIds.blackout || command.cmdId == CommandIds.bsod || result.object("timer") != nil
        }
    }

    private(set) var entries: [Entry] = []
    /// L'écran du PC ouvert en ce moment.
    @ObservationIgnored weak var screen: CommandModel?

    func get(_ agentId: String, _ key: String) -> Entry? { entries.first { $0.agentId == agentId && $0.key == key } }
    func of(_ agentId: String) -> [Entry] { entries.filter { $0.agentId == agentId } }
    func remove(_ entry: Entry) { entries.removeAll { $0 === entry } }

    /// Un nouveau lancement remplace le précédent de la même carte.
    func start(_ entry: Entry) {
        if let before = get(entry.agentId, entry.key) {
            before.task?.cancel()
            remove(before)
        }
        entries.append(entry)
        entry.task = Task {
            do {
                let command = try await Runner.run(agentId: entry.agentId, cmdId: entry.def.id, parameters: entry.parameters) { entry.phase = $0 }
                if command.cmdId == CommandIds.agentUpdate, !command.isFailed { try await AgentUpdate.follow(entry.before) }
                end(entry, command, nil)
            } catch let error as ApiError {
                end(entry, nil, error)
            } catch {}
        }
    }

    /// Appairage oublié : plus rien à suivre.
    func clear() {
        entries.forEach { $0.task?.cancel() }
        entries = []
    }

    private func end(_ entry: Entry, _ command: Command?, _ error: ApiError?) {
        guard !Task.isCancelled else { return }
        entry.command = command
        entry.error = error
        entry.over = true
        let seen = screen?.agent.id == entry.agentId && screen?.ended(entry) == true
        if entry.isState { remove(entry) }
        else if !seen { Router.shared.notify(entry.name + (entry.isFailed ? " failed" : " finished")) }
    }
}
