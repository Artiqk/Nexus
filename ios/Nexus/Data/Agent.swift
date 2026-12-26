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
    /// La version plus récente qui attend sur le serveur, ou nil. Seulement en ligne : hors ligne, rien à faire.
    let update: String?
    /// Le début de la connexion en cours : il change quand l'agent redémarre.
    let connectedSince: Int?
    /// Ce que ce PC accepte d'exécuter.
    let commands: Set<String>
    let apps: [App]
    /// Il sait arrêter une commande en cours.
    let canAbort: Bool
    /// SHELL sait aussi passer par PowerShell.
    let canPowerShell: Bool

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
        update = isOnline ? json.text("update") : nil
        connectedSince = json.int("connected_since")
        commands = Set(json["commands"] as? [String] ?? [])
        apps = json.list("apps").compactMap { app in app.text("id").map { App(id: $0, name: app.text("name") ?? $0) } }
        canAbort = json.bool("can_abort") ?? false
        canPowerShell = json.bool("can_powershell") ?? false
    }

    static func list(_ body: Json) -> [Agent] { body.list("agents").map(Agent.init) }
}
