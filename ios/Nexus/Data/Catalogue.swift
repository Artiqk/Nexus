/// Le catalogue du serveur (GET /api/v1/catalogue). L'app n'en garde aucune liste à elle : une
/// commande ajoutée côté serveur apparaît donc toute seule dans le menu.
struct Catalogue {

    struct Category: Identifiable, Equatable {
        let id: String
        let label: String
        let icon: String

        init(_ json: Json) {
            id = json.text("id") ?? ""
            label = json.text("label") ?? id
            icon = json.text("icon") ?? ""
        }
    }

    struct Parameter {
        /// Comme ParameterDefinition côté serveur (types.d.ts).
        enum Kind: String {
            case text = "string", host, app, percent, minutes, audioDevice = "audio_device", file, screens, path, url, face, jam
        }

        let name: String
        let kind: Kind
        let label: String
        let required: Bool
        /// 0 si aucune limite.
        let max: Int
        let placeholder: String
        let hint: String
        /// Contenu personnel (presse-papiers) : le serveur n'en garde que la longueur.
        let secret: Bool

        init(_ json: Json) {
            name = json.text("name") ?? ""
            kind = Kind(rawValue: json.text("type") ?? "") ?? .text
            label = json.text("label") ?? name
            required = json.bool("required") ?? false
            max = json.int("max") ?? 0
            placeholder = json.text("placeholder") ?? ""
            hint = json.text("hint") ?? ""
            secret = json.bool("private") ?? false
        }
    }

    struct Command {
        /// Délai maximal en millisecondes, compté par le serveur dès la création.
        static let defaultTimeout = 10_000

        let id: String
        let category: String
        let label: String
        let icon: String
        let timeout: Int
        let parameters: [Parameter]
        /// Se lance en maintenant l'icône (HOLD TO RUN).
        let confirm: Bool
        /// Affichée, pas encore utilisable.
        let planned: Bool
        /// Utilisable, mais jamais montrée dans les menus (volume_get).
        let hidden: Bool
        /// Peut servir d'étape dans une routine : rien à montrer au retour.
        let routine: Bool
        /// Nom court en majuscules, sans les barres : « NET_SCAN ».
        let tag: String

        init(_ json: Json) {
            id = json.text("cmd_id") ?? ""
            category = json.text("category") ?? ""
            label = json.text("label") ?? id
            icon = json.text("icon") ?? ""
            timeout = json.int("timeout") ?? Self.defaultTimeout
            parameters = json.list("parameters").map(Parameter.init)
            confirm = json.bool("confirm") ?? false
            planned = json.bool("planned") ?? false
            hidden = json.bool("hidden") ?? false
            routine = json.bool("routine") ?? false
            tag = json.text("tag").flatMap { $0.isEmpty ? nil : $0 } ?? Format.tagName(label)
        }

        func parameter(_ kind: Parameter.Kind) -> Parameter? { parameters.first { $0.kind == kind } }

        /// Commande sensible : on maintient 0,5 s pour l'envoyer.
        var isHeld: Bool { Prefs.holdToRun(self) }
    }

    let categories: [Category]
    /// Dans l'ordre du serveur.
    let commands: [Command]

    init(_ json: Json) {
        categories = json.list("categories").map(Category.init)
        commands = json.list("commands").map(Command.init)
    }

    func command(_ id: String) -> Command? { commands.first { $0.id == id } }
    /// La catégorie où cette commande est rangée dans le menu.
    func category(_ id: String) -> Category? {
        let place = Prefs.cardOrder.first { $0.value.contains(id) }?.key
        return categories.first { $0.id == place } ?? categories.first { $0.id == command(id)?.category }
    }
    func label(_ id: String) -> String { command(id)?.label ?? id }
    func icon(_ id: String) -> String { command(id)?.icon ?? "info_circled" }
}
