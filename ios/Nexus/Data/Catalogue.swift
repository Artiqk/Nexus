/// Les commandes que le serveur connaît. L'app n'en garde aucune liste à elle.
struct Catalogue {

    struct Command {
        /// Délai maximal en millisecondes, compté par le serveur dès la création.
        static let defaultTimeout = 10_000

        let id: String
        let timeout: Int

        init(_ json: Json) {
            id = json.text("cmd_id") ?? ""
            timeout = json.int("timeout") ?? Self.defaultTimeout
        }
    }

    /// Dans l'ordre du serveur.
    let commands: [Command]

    init(_ json: Json) { commands = json.list("commands").map(Command.init) }

    func command(_ id: String) -> Command? { commands.first { $0.id == id } }
}
