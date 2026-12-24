/// Une routine d'un PC, gardée sur le serveur. Sa page et son éditeur arrivent à l'étape 5 du
/// plan ; le menu n'a besoin que de son nom et de ses commandes.
struct Routine: Identifiable {
    static let path = "/api/v1/routines"

    let id: Int
    let name: String
    let commands: [String]

    init(_ json: Json) {
        id = json.int("id") ?? 0
        name = json.text("name") ?? ""
        commands = json.list("steps").compactMap { $0.text("cmd_id") }
    }

    /// Vraie si une étape se lance en maintenant.
    @MainActor var isHeld: Bool { commands.contains { Session.shared.catalogue?.command($0)?.isHeld == true } }
}
