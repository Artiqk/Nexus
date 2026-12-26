/// Une commande prête à envoyer. Avec un agent d'avant 1.4.0, chaque application déclarée par le PC
/// devient sa propre carte (launch_app avec son app_id déjà rempli).
struct Card: Identifiable {
    /// Identifie la carte : brouillons, lancements.
    let id: String
    let def: Catalogue.Command
    let label: String
    /// Sans les barres : « NET_SCAN », ou le nom de l'application.
    let tag: String
    /// Celle du catalogue, ou celle où on l'a rangée.
    var category: Catalogue.Category
    let preset: Json
    /// CLIPBOARD, TRANSFER : la commande du sens inverse, du PC vers le téléphone.
    let toPhone: String?

    /// Les commandes utilisables sur ce PC, dans l'ordre du catalogue puis dans celui choisi.
    static func build(_ catalogue: Catalogue?, _ agent: Agent, _ order: CardOrder = [:]) -> [Card] {
        guard let catalogue else { return [] }
        let cards = catalogue.categories.flatMap { category in
            catalogue.commands
                // PROCESSES est une page du PROFILER ; si les résultats s'ouvrent dans le volet, il garde sa case
                .filter { $0.category == category.id && (!$0.hidden || $0.id == CommandIds.cipher || $0.id == CommandIds.agentUpdate && agent.update != nil) && !$0.planned && ($0.id != CommandIds.processList || !Prefs.openPage) && agent.commands.contains($0.id) }
                .flatMap { def -> [Card] in
                    guard def.id == CommandIds.launchApp, !listsApps(catalogue, agent) else {
                        // UPDATE part avec la version montrée : le PC refuse s'il en trouve une autre
                        let preset: Json = def.id == CommandIds.agentUpdate ? ["version": agent.update ?? ""] : [:]
                        return [Card(id: def.id, def: def, label: def.label, tag: def.tag, category: category, preset: preset, toPhone: reverse(def.id, agent))]
                    }
                    let name = def.parameter(.app)?.name ?? "app_id"
                    return agent.apps.map {
                        Card(id: "app:" + $0.id, def: def, label: $0.name, tag: Format.tagName($0.name), category: category, preset: [name: $0.id], toPhone: nil)
                    }
                }
        }
        return order.sort(cards, catalogue.categories)
    }

    /// Le PC donne la liste de ses applications : une seule case, LAUNCH.
    static func listsApps(_ catalogue: Catalogue, _ agent: Agent) -> Bool { agent.commands.contains(CommandIds.appList) && catalogue.command(CommandIds.appList) != nil }

    /// SEC_CHAT, cachée dans le catalogue : les apps sans page pour elle ne la montrent pas.
    var isCipher: Bool { def.id == CommandIds.cipher }

    /// La case LAUNCH, qui ouvre la liste.
    var opensApps: Bool { def.id == CommandIds.launchApp && preset.isEmpty }

    private static func reverse(_ cmdId: String, _ agent: Agent) -> String? {
        let other = [CommandIds.clipboardSet: CommandIds.clipboardGet, CommandIds.dropFile: CommandIds.fileList][cmdId]
        return other.flatMap { agent.commands.contains($0) ? $0 : nil }
    }

    /// Le paramètre à régler sur la page, ou nil. Un fichier et un dossier ne se tapent pas ; le
    /// visage de SCREAMER et le mode de JAMMER ont leur rail, et une application sa liste.
    var input: Catalogue.Parameter? {
        if def.parameter(.file) != nil || isCipher { return nil }
        return def.parameters.first { preset[$0.name] == nil && $0.kind != .path && $0.kind != .face && $0.kind != .jam && $0.kind != .app }
    }

    /// Le paramètre se tape au clavier.
    var isTyped: Bool {
        guard let input, !sendsClipboard else { return false }
        return ![.percent, .minutes, .audioDevice, .screens].contains(input.kind)
    }

    /// Ce qui a été tapé au dernier lancement, ou nil. D'un paramètre privé (SHELL), le serveur ne garde
    /// que la longueur : « 8 characters » n'est pas une saisie.
    func lastTyped(_ parameters: Json) -> String? {
        guard isTyped, let input, !input.secret, let value = parameters.text(input.name), !value.isEmpty else { return nil }
        return value
    }

    /// CLIPBOARD : le texte part du presse-papiers du téléphone, il ne se tape pas.
    var sendsClipboard: Bool { def.id == CommandIds.clipboardSet }
}
