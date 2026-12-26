import Foundation

/// Combien de temps suivre une commande : son délai, plus une marge. À demander avant chaque lecture :
/// c'est une lecture partie après la fin du délai qui fait renoncer, pas une ancienne revenue en retard.
struct Patience {
    /// Entre deux lectures, même sans réponse du serveur, il passe moins de temps. Au-delà, iOS avait
    /// suspendu l'app (téléphone verrouillé) : ce temps ne compte pas.
    private static let suspended = 20.0

    private var left: Double
    private var last: Date

    /// timeout : celui de la commande, en millisecondes.
    init(_ timeout: Int, now: Date = .now) {
        left = Double(timeout) / 1000 + Timing.followGrace
        last = now
    }

    mutating func isOver(now: Date = .now) -> Bool {
        let gap = now.timeIntervalSince(last)
        if gap < Self.suspended { left -= gap }
        last = now
        return left < 0
    }
}

/// Envoie une commande et attend sa fin (protocole : POST puis lecture toutes les 400 ms).
enum Runner {

    /// onPhase : « waiting », « running », ou la liaison perdue. onSent : son request_id, une fois acceptée.
    /// onOutput : ce qu'elle a déjà écrit (SHELL), à chaque lecture.
    @MainActor
    static func run(agentId: String, cmdId: String, parameters: Json = [:], onPhase: (String) -> Void = { _ in }, onSent: (String) -> Void = { _ in }, onOutput: (Json) -> Void = { _ in }) async throws -> Command {
        // Gardé pour toute la commande : l'appairage peut être oublié entre deux lectures
        guard let api = Session.shared.api else { throw CancellationError() }
        let timeout = Session.shared.catalogue?.command(cmdId)?.timeout ?? Catalogue.Command.defaultTimeout
        let start = Date.now
        let sent = Command(try await api.command(agentId: agentId, cmdId: cmdId, parameters: parameters))
        Session.shared.used(agentId, at: start)
        onSent(sent.requestId)
        var patience = Patience(timeout)
        while true {
            var pause = Timing.poll
            let late = patience.isOver()
            do {
                let command = try await api.command(sent.requestId)
                if command.isFinished { return command }
                if late { throw ApiError(code: "NO_ANSWER", message: "No final answer yet. See Logs later.") }
                onPhase(command.status)
                if let output = command.output { onOutput(output) }
            } catch let error as ApiError {
                if error.isUnauthorized || error.isLocked || late { throw error }
                pause = Timing.pollRetry
                onPhase("connection lost, retrying")
            }
            try await Task.sleep(for: .seconds(pause))
        }
    }

    /// Ce qu'une page dit quand un résultat manque : « FILE_NOT_FOUND · todo.txt does not exist. »
    struct Refusal: Error {
        let code: String
        let why: String
    }

    /// Le résultat d'une commande, ou un Refusal. CancellationError si la page n'a plus rien à dire :
    /// elle s'est fermée, ou l'appairage est perdu.
    @MainActor
    static func result(_ agent: Agent, _ cmdId: String, _ parameters: Json) async throws -> (requestId: String, json: Json) {
        let command = try await answer(agent, cmdId, parameters)
        return (command.requestId, command.object ?? [:])
    }

    /// La commande entière, pour ceux qui montrent les clés du résultat dans l'ordre du PC. Mêmes erreurs que result.
    @MainActor
    static func answer(_ agent: Agent, _ cmdId: String, _ parameters: Json = [:]) async throws -> Command {
        do {
            let command = try await run(agentId: agent.id, cmdId: cmdId, parameters: parameters)
            if !command.isFailed, command.object != nil { return command }
            let code = command.errorCode ?? "NO_ANSWER"
            throw Refusal(code: code, why: [code, command.errorMessage].compactMap { $0 }.joined(separator: " · "))
        } catch let error as ApiError { throw refusal(error, agent) }
    }

    /// Le fichier que la commande requestId a lu sur le PC. Mêmes erreurs que result.
    @MainActor
    static func file(_ agent: Agent, _ requestId: String, onProgress: @escaping @MainActor (Int, Int) -> Void) async throws -> URL {
        guard let api = Session.shared.api else { throw CancellationError() }
        do { return try await api.download(requestId, onProgress: onProgress) } catch let error as ApiError { throw refusal(error, agent) }
    }

    /// Le même, rangé dans le dossier Nexus de l'app Fichiers. Une CocoaError si l'iPhone n'a pas pu l'enregistrer.
    @MainActor
    static func save(_ agent: Agent, _ requestId: String, as name: String, onProgress: @escaping @MainActor (Int, Int) -> Void) async throws {
        guard let api = Session.shared.api else { throw CancellationError() }
        do { try await api.save(requestId, as: name, onProgress: onProgress) } catch let error as ApiError { throw refusal(error, agent) }
    }

    @MainActor
    private static func refusal(_ error: ApiError, _ agent: Agent) -> Error {
        Router.shared.handle(error, agent) ? CancellationError() : Refusal(code: error.code, why: error.message)
    }
}
