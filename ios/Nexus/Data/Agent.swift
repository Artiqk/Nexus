/// Un PC, tel que le serveur le décrit.
struct Agent: Identifiable, Equatable {
    let id: String
    let name: String
    let isOnline: Bool
    let activeCommands: Int
    /// nil si inconnue.
    let latencyMs: Int?
    /// En millisecondes, nil si inconnu.
    let lastSeen: Int?
    /// UNLOCK demande Face ID ou le code ; faux si le verrou de ce PC est coupé.
    var lock: Bool
    let version: String?
    /// Ce que ce PC accepte d'exécuter.
    let commands: Set<String>
    let apps: [App]

    struct App: Equatable {
        let id: String
        let name: String
    }

    init(_ json: Json) {
        id = json.text("device_id") ?? ""
        name = json.text("name") ?? id
        isOnline = (json.text("status") ?? "offline") != "offline"
        activeCommands = json.int("active_commands") ?? 0
        latencyMs = json.int("latency_ms")
        lastSeen = json.int("last_seen")
        lock = json.bool("lock") ?? true
        version = json.text("agent_version")
        commands = Set(json["commands"] as? [String] ?? [])
        apps = json.list("apps").compactMap { app in app.text("id").map { App(id: $0, name: app.text("name") ?? $0) } }
    }

    static func list(_ body: Json) -> [Agent] { body.list("agents").map(Agent.init) }
}
