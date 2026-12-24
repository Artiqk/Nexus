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
    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.requestCachePolicy = .reloadIgnoringLocalCacheData
        config.httpShouldSetCookies = false
        return URLSession(configuration: config, delegate: NoRedirect(), delegateQueue: nil)
    }()

    private let server: String
    private let token: String?

    /// token : nil pour l'appairage, seule route ouverte sans jeton.
    init(server: String, token: String?) {
        self.server = server
        self.token = token
    }

    func get(_ path: String) async throws -> Json { try await request("GET", path, nil).json }
    func post(_ path: String, _ body: Json) async throws -> Json { try await request("POST", path, body).json }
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

    private func request(_ method: String, _ path: String, _ body: Json?) async throws -> (json: Json, data: Data) {
        if Self.isExposed(server) {
            throw ApiError(code: ApiError.exposed, message: "Refused: http:// outside your local network. Use https://.")
        }
        guard let url = URL(string: server + path) else { throw ApiError(code: ApiError.network, message: "Invalid server address.") }
        var request = URLRequest(url: url, timeoutInterval: Self.readTimeout)
        request.httpMethod = method
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        // Jamais le jeton dans l'URL : les URL finissent dans les logs.
        if let token { request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization") }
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
        guard let problem = json.object("error") else {
            throw ApiError(code: "HTTP_\(status)", message: "Unexpected answer: HTTP \(status).", status: status)
        }
        throw ApiError(code: problem.text("code") ?? "HTTP_\(status)", message: problem.text("message") ?? "HTTP \(status)", status: status)
    }

    /// Une redirection emporterait le jeton vers une autre adresse : elle n'est jamais suivie.
    private final class NoRedirect: NSObject, URLSessionTaskDelegate {
        func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
            completionHandler(nil)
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
