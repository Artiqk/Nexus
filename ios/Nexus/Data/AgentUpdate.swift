import Foundation

/// La fin d'UPDATE : le PC a répondu « done », puis l'agent redémarre. On attend son retour pour dire
/// laquelle des deux versions tourne.
enum AgentUpdate {
    static let failed = "UPDATE_ROLLED_BACK"

    enum Outcome { case waiting, updated, rolledBack }

    /// shortcut: une version qui se connecte puis plante dans ses 30 s d'essai compte comme installée ;
    /// l'ancienne revient et UPDATE se montre à nouveau. À revoir si le serveur dit un jour qu'un essai est en cours.
    static func outcome(_ before: Agent, _ now: Agent?) -> Outcome {
        guard let now, now.isOnline, now.connectedSince != before.connectedSince else { return .waiting }
        return now.version == before.version ? .rolledBack : .updated
    }

    @MainActor
    static func follow(_ before: Agent) async throws {
        var patience = Patience(Timing.updateTrial)
        while true {
            let late = patience.isOver()
            do {
                guard let api = Session.shared.api else { throw CancellationError() }
                let list = Agent.list(try await api.get("/api/v1/agents"))
                switch outcome(before, list.first { $0.id == before.id }) {
                case .updated: return
                case .rolledBack: throw ApiError(code: failed, message: (before.version ?? "the old version") + " is back")
                case .waiting: break
                }
            } catch let error as ApiError where error.code != failed && !error.isUnauthorized {
                // Serveur injoignable un moment : la mise à jour continue sans nous
            }
            if late { throw ApiError(code: "NO_ANSWER", message: "The agent has not come back yet.") }
            try await Task.sleep(for: .seconds(Timing.updatePoll))
        }
    }
}
