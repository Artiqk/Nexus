import Foundation

/// Un envoi précis d'une commande, identifié par son request_id.
struct Command {
    let requestId: String
    /// « waiting », « running », « done » ou « failed ».
    let status: String
    let errorCode: String?
    let result: Any?

    init(_ json: Json) {
        requestId = json.text("request_id") ?? ""
        status = json.text("status") ?? "waiting"
        errorCode = json.object("error")?.text("code")
        result = json["result"]
    }

    var isFailed: Bool { status == "failed" }
    var isFinished: Bool { isFailed || status == "done" }
}

/// Envoie une commande et attend sa fin (protocole : POST puis lecture toutes les 400 ms).
enum Runner {

    @MainActor
    static func run(agentId: String, cmdId: String, parameters: Json = [:]) async throws -> Command {
        // Gardé pour toute la commande : l'appairage peut être oublié entre deux lectures
        guard let api = Session.shared.api else { throw CancellationError() }
        let timeout = Session.shared.catalogue?.command(cmdId)?.timeout ?? Catalogue.Command.defaultTimeout
        let deadline = Date.now + Double(timeout) / 1000 + Timing.followGrace
        let sent = Command(try await api.command(agentId: agentId, cmdId: cmdId, parameters: parameters))
        while true {
            var pause = Timing.poll
            do {
                let command = Command(try await api.get("/api/v1/commands/" + sent.requestId))
                if command.isFinished { return command }
                if Date.now > deadline { throw ApiError(code: "NO_ANSWER", message: "No final answer yet.") }
            } catch let error as ApiError {
                if error.isUnauthorized || error.isLocked || Date.now > deadline { throw error }
                pause = Timing.pollRetry
            }
            try await Task.sleep(for: .seconds(pause))
        }
    }
}
