import Foundation

/// Ce qui est enregistré après un appairage réussi.
struct Pairing: Codable, Equatable {
    let server: String
    let token: String
    let deviceId: String
    let name: String

    /// L'adresse sans http:// ni port : « nexus.example.com ».
    var host: String { URL(string: server)?.host() ?? server }
}

/// Ce que l'application sait pendant qu'elle tourne : l'appairage, le catalogue et le
/// dernier état connu des PC. Tout est relu au démarrage (BootScreen).
@MainActor @Observable
final class Session {

    static let shared = Session()
    private static let item = "pairing"
    private static let lastServerKey = "last_server"

    private(set) var pairing: Pairing?
    private(set) var api: Api?
    var catalogue: Catalogue?
    var agents: [Agent] = []

    /// L'adresse du dernier appairage, même oublié : elle remplit le champ du suivant.
    var lastServer: String { UserDefaults.standard.string(forKey: Self.lastServerKey) ?? "" }

    /// Charge l'appairage enregistré. Faux si le téléphone n'est pas appairé.
    func open() throws -> Bool {
        if pairing == nil, let data = try Keychain.read(Self.item) { use(try JSONDecoder().decode(Pairing.self, from: data)) }
        return pairing != nil
    }

    func start(_ paired: Pairing) throws {
        try Keychain.write(Self.item, JSONEncoder().encode(paired))
        UserDefaults.standard.set(paired.server, forKey: Self.lastServerKey)
        catalogue = nil
        agents = []
        use(paired)
    }

    /// Oublie l'appairage sur ce téléphone seulement. Le jeton se révoque avec DELETE /api/v1/me.
    func forget() {
        Keychain.delete(Self.item)
        UnlockKey.delete()
        CommandKey.delete()
        Runs.shared.clear()
        pairing = nil
        api = nil
        catalogue = nil
        agents = []
    }

    private func use(_ value: Pairing) {
        pairing = value
        api = Api(server: value.server, token: value.token)
    }
}
