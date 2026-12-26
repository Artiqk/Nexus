import Foundation

/// Une erreur du serveur (son code, son message), ou de la liaison avec lui.
struct ApiError: Error {
    static let network = "NETWORK"
    static let badResponse = "BAD_RESPONSE"
    static let exposed = "EXPOSED"

    let code: String
    let message: String
    var status = 0

    /// Le serveur ne reconnaît plus le jeton.
    var isUnauthorized: Bool { code == "UNAUTHORIZED" }
    /// Le PC s'est reverrouillé.
    var isLocked: Bool { code == "LOCKED" }
    /// Pas de réponse du serveur (réseau, mauvaise adresse, serveur arrêté).
    var isUnreachable: Bool { code == Self.network || code == Self.badResponse }
}

/// Client de l'API REST du serveur (server/docs/PROTOCOLE.md). Aucune bibliothèque : URLSession.
/// Un appel abandonné par son écran lève CancellationError, jamais une erreur à afficher.
final class Api: Sendable {

    private static let readTimeout: TimeInterval = 15
    /// Un fichier : le PC peut mettre du temps à en envoyer la suite.
    private static let fileTimeout: TimeInterval = 120
    private static let config: URLSessionConfiguration = {
        let config = URLSessionConfiguration.ephemeral
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.httpShouldSetCookies = false
        return config
    }()
    private static let session = URLSession(configuration: config, delegate: NoRedirect(), delegateQueue: nil)

    private let server: String
    private let token: String?

    /// token : nil pour l'appairage, seule route ouverte sans jeton.
    init(server: String, token: String?) {
        self.server = server
        self.token = token
    }

    func get(_ path: String) async throws -> Json { try await request("GET", path, nil).json }
    func post(_ path: String, _ body: Json) async throws -> Json { try await request("POST", path, body).json }
    func put(_ path: String, _ body: Json) async throws -> Json { try await request("PUT", path, body).json }
    func delete(_ path: String) async throws -> Json { try await request("DELETE", path, nil).json }

    /// Une commande et son résultat.
    func command(_ requestId: String) async throws -> Command {
        let answer = try await request("GET", "/api/v1/commands/" + requestId, nil)
        let command = Command(answer.json)
        return command.isFinished ? Command(answer.json, order: keyOrder(answer.data)) : command
    }

    /// Les dernières commandes de ce téléphone, sans leur résultat, la plus récente d'abord.
    func commands(_ query: String = "") async throws -> [Command] {
        try await get("/api/v1/commands" + query).list("commands").map { Command($0) }
    }

    /// Envoie une commande, signée par ce téléphone (CommandKey).
    func command(agentId: String, cmdId: String, parameters: Json) async throws -> Json {
        try await post("/api/v1/commands", CommandKey.body(agentId: agentId, cmdId: cmdId, parameters: parameters))
    }

    /// Demande au PC d'arrêter une commande. Elle finit ensuite d'elle-même : arrêtée, ou trop tard.
    func abort(_ requestId: String) async throws { _ = try await post("/api/v1/commands/\(requestId)/abort", [:]) }

    /// Les octets d'une image ouverte dans FILES, dans un fichier temporaire : à l'appelant de
    /// l'effacer. onProgress : reçus et total, -1 si le total n'est pas connu.
    func download(_ requestId: String, onProgress: @escaping @MainActor (Int, Int) -> Void) async throws -> URL {
        let receiver = Receiver(onProgress)
        let session = URLSession(configuration: Self.config, delegate: receiver, delegateQueue: nil)
        defer { session.finishTasksAndInvalidate() }
        let task = session.downloadTask(with: try authorized("GET", "/api/v1/commands/\(requestId)/file", Self.fileTimeout))
        let file: URL
        do {
            file = try await withTaskCancellationHandler { try await receiver.run(task) } onCancel: { task.cancel() }
        } catch {
            try Task.checkCancellation()
            throw ApiError(code: ApiError.network, message: "Server unreachable: " + error.localizedDescription)
        }
        let status = (task.response as? HTTPURLResponse)?.statusCode ?? 0
        if (200..<300).contains(status) { return file }
        defer { try? FileManager.default.removeItem(at: file) }
        throw problem((try? Data(contentsOf: file)).flatMap { try? JSONSerialization.jsonObject(with: $0) } as? Json, status)
    }

    /// Un fichier de TRANSFER, rangé sous ce nom dans le dossier Nexus. L'arrivée survit à l'app (Arrivals).
    /// Une CocoaError dit que l'iPhone n'a pas pu l'enregistrer.
    func save(_ requestId: String, as name: String, onProgress: @escaping @MainActor (Int, Int) -> Void) async throws {
        do {
            _ = try await Arrivals.shared.fetch(authorized("GET", "/api/v1/commands/\(requestId)/file", Self.fileTimeout), as: name, onProgress: onProgress)
        } catch let refused as Arrivals.Refused {
            throw problem((try? JSONSerialization.jsonObject(with: refused.body)) as? Json, refused.status)
        } catch let error as URLError {
            throw ApiError(code: ApiError.network, message: "Download cut: " + error.localizedDescription)
        }
    }

    /// Une requête vers le serveur, jeton compris ; jamais en clair hors du réseau local.
    private func authorized(_ method: String, _ path: String, _ timeout: TimeInterval) throws -> URLRequest {
        if Self.isExposed(server) {
            throw ApiError(code: ApiError.exposed, message: "Refused: http:// outside your local network. Use https://.")
        }
        guard let url = URL(string: server + path) else { throw ApiError(code: ApiError.network, message: "Invalid server address.") }
        var request = URLRequest(url: url, timeoutInterval: timeout)
        request.httpMethod = method
        // Jamais le jeton dans l'URL : les URL finissent dans les logs.
        if let token { request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
        return request
    }

    private func problem(_ json: Json?, _ status: Int) -> ApiError {
        guard let problem = json?.object("error") else {
            return ApiError(code: "HTTP_\(status)", message: "Unexpected answer: HTTP \(status).", status: status)
        }
        return ApiError(code: problem.text("code") ?? "HTTP_\(status)", message: problem.text("message") ?? "HTTP \(status)", status: status)
    }

    private func request(_ method: String, _ path: String, _ body: Json?) async throws -> (json: Json, data: Data) {
        var request = try authorized(method, path, Self.readTimeout)
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let body {
            request.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await Self.session.data(for: request)
        } catch {
            try Task.checkCancellation()
            throw ApiError(code: ApiError.network, message: "Server unreachable: " + error.localizedDescription)
        }
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard let json = data.isEmpty ? Json() : (try? JSONSerialization.jsonObject(with: data)) as? Json else {
            throw ApiError(code: ApiError.badResponse, message: "The server sent something that is not Nexus JSON (HTTP \(status)).", status: status)
        }
        if status < 300 { return (json, data) }
        throw problem(json, status)
    }

    /// Une redirection emporterait le jeton vers une autre adresse : elle n'est jamais suivie.
    private class NoRedirect: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
        func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
            completionHandler(nil)
        }
    }

    /// Un téléchargement et son avancement. Le système écrit le fichier au fur et à mesure et
    /// l'efface s'il est coupé ; complet, il faut le déplacer avant que l'appel ne se termine.
    private final class Receiver: NoRedirect, URLSessionDownloadDelegate, @unchecked Sendable {
        private static let every = 0.05

        private let onProgress: @MainActor (Int, Int) -> Void
        private let lock = NSLock()
        private var waiting: CheckedContinuation<URL, Error>?
        /// Annulé avant que run n'attende : la fin lui est gardée.
        private var ended: Result<URL, Error>?
        private var result: Result<URL, Error> = .failure(URLError(.badServerResponse))
        private var told = Date.distantPast

        init(_ onProgress: @escaping @MainActor (Int, Int) -> Void) { self.onProgress = onProgress }

        func run(_ task: URLSessionDownloadTask) async throws -> URL {
            try await withCheckedThrowingContinuation { finish in
                let ended = lock.withLock {
                    if self.ended == nil { waiting = finish }
                    return self.ended
                }
                if let ended { finish.resume(with: ended) } else { task.resume() }
            }
        }

        func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64,
                        totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
            guard told.timeIntervalSinceNow < -Self.every else { return }
            told = .now
            let onProgress = onProgress
            Task { @MainActor in onProgress(Int(totalBytesWritten), Int(totalBytesExpectedToWrite)) }
        }

        func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
            let file = URL.temporaryDirectory.appending(path: UUID().uuidString)
            result = Result {
                try FileManager.default.moveItem(at: location, to: file)
                return file
            }
        }

        func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
            let end = error.map { .failure($0) } ?? result
            let finish = lock.withLock {
                ended = end
                return waiting
            }
            finish?.resume(with: end)
        }
    }

    // MARK: - L'adresse du serveur

    /// « 192.168.1.20:3000/ » devient « http://192.168.1.20:3000 ».
    static func normalizeServer(_ input: String) -> String {
        var url = input.trimmingCharacters(in: .whitespacesAndNewlines)
        while url.hasSuffix("/") { url.removeLast() }
        return url.isEmpty || url.contains("://") ? url : "http://" + url
    }

    /// Vrai si l'adresse circulerait en clair hors du réseau local : le jeton serait lisible en
    /// chemin. Même règle qu'Android (Api.java) et que l'agent (ServerAddress.cs).
    static func isExposed(_ server: String) -> Bool {
        guard let url = URL(string: server), let scheme = url.scheme?.lowercased(), let host = url.host()?.lowercased(), !host.isEmpty else { return true }
        return scheme != "https" && !(scheme == "http" && isLocal(host))
    }

    private static func isLocal(_ host: String) -> Bool {
        if host.contains(":") {
            // Une adresse IPv6 : la boucle locale, fe80::/10 (lien), fec0::/10 (site) ou fc00::/7 (locale unique)
            var ip = in6_addr()
            guard inet_pton(AF_INET6, host, &ip) == 1 else { return false }
            let bytes = withUnsafeBytes(of: ip) { Array($0) }
            if bytes == Array(repeating: 0, count: 15) + [1] { return true }
            return bytes[0] == 0xFE && bytes[1] & 0x80 != 0 || bytes[0] & 0xFE == 0xFC
        }
        let n = "(0|[1-9][0-9]{0,2})"
        if host.range(of: "^(127\\.\(n)|10\\.\(n)|172\\.(1[6-9]|2[0-9]|3[01])|192\\.168)\\.\(n)\\.\(n)$", options: .regularExpression) != nil { return true }
        // Un nom sans point (« desktop ») ne se résout que sur le réseau local ; un nombre seul est une adresse IP
        if !host.contains(".") { return host.range(of: "^([0-9]+|0x[0-9a-f]*)$", options: .regularExpression) == nil }
        return [".local", ".lan", ".home.arpa"].contains { host.hasSuffix($0) }
    }
}
