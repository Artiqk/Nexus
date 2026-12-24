import Foundation

/// Envoie une commande et attend sa fin (protocole : POST puis lecture toutes les 400 ms).
enum Runner {

    /// onPhase : « waiting », « running », ou la liaison perdue.
    @MainActor
    static func run(agentId: String, cmdId: String, parameters: Json = [:], onPhase: (String) -> Void = { _ in }) async throws -> Command {
        // Gardé pour toute la commande : l'appairage peut être oublié entre deux lectures
        guard let api = Session.shared.api else { throw CancellationError() }
        let timeout = Session.shared.catalogue?.command(cmdId)?.timeout ?? Catalogue.Command.defaultTimeout
        let sent = Command(try await api.command(agentId: agentId, cmdId: cmdId, parameters: parameters))
        let deadline = Date.now + Double(timeout) / 1000 + Timing.followGrace
        while true {
            var pause = Timing.poll
            do {
                let command = try await api.command(sent.requestId)
                if command.isFinished { return command }
                if Date.now > deadline { throw ApiError(code: "NO_ANSWER", message: "No final answer yet. See Logs later.") }
                onPhase(command.status)
            } catch let error as ApiError {
                if error.isUnauthorized || error.isLocked || Date.now > deadline { throw error }
                pause = Timing.pollRetry
                onPhase("connection lost, retrying")
            }
            try await Task.sleep(for: .seconds(pause))
        }
    }
}
