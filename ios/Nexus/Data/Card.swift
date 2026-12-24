/// Une commande prête à envoyer. Chaque application déclarée par le PC devient sa propre carte
/// (launch_app avec son app_id déjà rempli).
struct Card: Identifiable {
    /// Identifie la carte : brouillons, AUTO PANEL, lancements.
    let id: String
    let def: Catalogue.Command
    let label: String
    /// Sans les barres : « NET_SCAN », ou le nom de l'application.
    let tag: String
    let category: Catalogue.Category
    let preset: Json
    /// CLIPBOARD, TRANSFER : la commande du sens inverse, du PC vers le téléphone.
    let toPhone: String?

    /// Leur page arrive à une étape suivante du plan, et sans elle il n'y a rien à montrer.
    /// shortcut: cachées du menu, à retirer d'ici quand leur page existe.
    private static let withoutPage: Set = [CommandIds.eavesdrop]

    /// Les commandes utilisables sur ce PC, dans l'ordre du catalogue.
    static func build(_ catalogue: Catalogue?, _ agent: Agent) -> [Card] {
        guard let catalogue else { return [] }
        return catalogue.categories.flatMap { category in
            catalogue.commands
                .filter { $0.category == category.id && !$0.hidden && !$0.planned && agent.commands.contains($0.id) && !withoutPage.contains($0.id) }
                .flatMap { def -> [Card] in
                    guard def.id == CommandIds.launchApp else {
                        return [Card(id: def.id, def: def, label: def.label, tag: def.tag, category: category, preset: [:], toPhone: reverse(def.id, agent))]
                    }
                    let name = def.parameter(.app)?.name ?? "app_id"
                    return agent.apps.map {
                        Card(id: "app:" + $0.id, def: def, label: $0.name, tag: Format.tagName($0.name), category: category, preset: [name: $0.id], toPhone: nil)
                    }
                }
        }
    }

    private static func reverse(_ cmdId: String, _ agent: Agent) -> String? {
        let other = [CommandIds.clipboardSet: CommandIds.clipboardGet, CommandIds.dropFile: CommandIds.fileList][cmdId]
        return other.flatMap { agent.commands.contains($0) ? $0 : nil }
    }

    /// Le paramètre à régler sur la page, ou nil. Un fichier et un dossier ne se tapent pas ; le
    /// visage de SCREAMER a son rail.
    var input: Catalogue.Parameter? {
        if def.parameter(.file) != nil { return nil }
        return def.parameters.first { preset[$0.name] == nil && $0.kind != .path && $0.kind != .face }
    }

    /// Le paramètre se tape au clavier.
    var isTyped: Bool {
        guard let input, !sendsClipboard else { return false }
        return ![.percent, .minutes, .audioDevice, .screens].contains(input.kind)
    }

    /// CLIPBOARD : le texte part du presse-papiers du téléphone, il ne se tape pas.
    var sendsClipboard: Bool { def.id == CommandIds.clipboardSet }
}
