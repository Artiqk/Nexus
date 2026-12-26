import Foundation

/// Les réglages de ce téléphone, sous les mêmes noms que sur Android (data/Prefs.java).
enum Prefs {
    private static var store: UserDefaults { .standard }

    private static func flag(_ key: String, _ standard: Bool) -> Bool { store.object(forKey: key) as? Bool ?? standard }

    static var sounds: Bool {
        get { flag("sounds", true) }
        set { store.set(newValue, forKey: "sounds") }
    }
    /// La vague à l'envoi : 0, aucune ; 1, les lignes ; 2, les lignes et les triangles.
    /// Qui l'avait coupée avant le choix (command_wave à false) la garde coupée.
    static var waveStyle: Int {
        get { store.object(forKey: "wave_style") as? Int ?? (flag("command_wave", true) ? 2 : 0) }
        set { store.set(newValue, forKey: "wave_style") }
    }
    /// L'animation de HACK au menu : 0, aucune ; 1, iris ; 2, onde ; 3, triangles.
    static var openingStyle: Int {
        get { store.object(forKey: "opening_style") as? Int ?? 1 }
        set { store.set(newValue, forKey: "opening_style") }
    }
    /// L'onde choisie, qui ouvre aussi un PC resté déverrouillé ; nil pour IRIS et OFF.
    static var openingWave: OpeningWave? { OpeningWave(rawValue: openingStyle) }
    /// La disposition du menu : celle d'avant le choix par défaut.
    static var menuLayout: MenuLayout {
        get { MenuLayout(rawValue: store.integer(forKey: "menu_layout")) ?? .grid }
        set { store.set(newValue.rawValue, forKey: "menu_layout") }
    }
    /// Le menu, rangé par la touche de tri.
    static var cardOrder: CardOrder {
        get { store.dictionary(forKey: "card_order") as? CardOrder ?? [:] }
        set { store.set(newValue, forKey: "card_order") }
    }
    /// Une seule fois, dès que le serveur a l'onglet PRANK : ensuite, le tri est de nouveau libre.
    static func adoptPrank(_ catalogue: Catalogue) {
        guard !flag("prank_adopted", false), catalogue.categories.contains(where: { $0.id == "prank" }) else { return }
        cardOrder = cardOrder.adoptingPrank()
        store.set(true, forKey: "prank_adopted")
    }
    static var titleFont: TitleFont {
        get { TitleFont(rawValue: store.integer(forKey: "title_font")) ?? .pixel }
        set { store.set(newValue.rawValue, forKey: "title_font") }
    }
    /// La graisse des titres, commune aux polices réglables : 100 à 900 par pas de 100.
    static var titleWeight: Int {
        get { store.object(forKey: "title_weight") as? Int ?? 600 }
        set { store.set(newValue, forKey: "title_weight") }
    }

    /// Le résultat complet s'ouvre tout seul dans le volet.
    static var autoPanel: Bool {
        get { flag("auto_panel", false) }
        set { store.set(newValue, forKey: "auto_panel") }
    }

    /// Par défaut, les commandes que le serveur marque « confirm » ; KILL l'est toujours.
    static func holdToRun(_ command: Catalogue.Command) -> Bool {
        command.id == CommandIds.processKill || flag("hold." + command.id, command.confirm)
    }

    static func setHoldToRun(_ command: Catalogue.Command, _ on: Bool) { store.set(on, forKey: "hold." + command.id) }

    /// Un résultat s'ouvre dans la page de sa commande (SCREEN), ou dans le volet (PANEL).
    static var openPage: Bool {
        get { flag("result_page", true) }
        set { store.set(newValue, forKey: "result_page") }
    }

    /// JAMMER : le dernier mode choisi, dans l'ordre de JamMode.
    static var jamMode: JamMode {
        get { store.string(forKey: "jammer.mode").flatMap { JamMode(rawValue: $0) } ?? .blackout }
        set { store.set(newValue.rawValue, forKey: "jammer.mode") }
    }

    /// SCREAMER : le rail MODE sur SMILER.
    static var smiler: Bool {
        get { flag("screamer.smiler", false) }
        set { store.set(newValue, forKey: "screamer.smiler") }
    }

    /// SHELL : le rail MODE sur CONSOLE.
    static var shellConsole: Bool {
        get { flag("shell.console", false) }
        set { store.set(newValue, forKey: "shell.console") }
    }

    /// SHELL : le rail SHELL sur POWERSHELL.
    static var powerShell: Bool {
        get { flag("shell.powershell", false) }
        set { store.set(newValue, forKey: "shell.powershell") }
    }

    /// PROCESSES : sans Windows ni ses services.
    static var userProgramsOnly: Bool {
        get { flag("processes.user_only", true) }
        set { store.set(newValue, forKey: "processes.user_only") }
    }

    /// Vrai si la routine est celle que ce téléphone a enregistrée ou lancée en dernier.
    static func knowsRoutine(_ routine: Routine) -> Bool { store.string(forKey: "routine.\(routine.id)") == routine.fingerprint }
    /// id : celui du serveur, que routine n'a pas encore si elle vient d'être créée.
    static func keepRoutine(_ id: Int, _ routine: Routine) { store.set(routine.fingerprint, forKey: "routine.\(id)") }

    /// LAUNCH : les dernières applications lancées sur ce PC, la plus récente d'abord.
    static func recentApps(_ agent: String) -> [LaunchModel.App] {
        (store.array(forKey: "recent_apps." + agent) as? [[String]] ?? []).filter { $0.count == 2 }.map { LaunchModel.App(id: $0[0], name: $0[1]) }
    }
    static func setRecentApps(_ agent: String, _ apps: [LaunchModel.App]) { store.set(apps.map { [$0.id, $0.name] }, forKey: "recent_apps." + agent) }

    /// SCREENSHOT : les écrans choisis sur ce PC (« 1,2 ») ; vide pour tous.
    static func screens(_ agent: String) -> String { store.string(forKey: "screens." + agent) ?? "" }
    static func setScreens(_ agent: String, _ value: String) { store.set(value, forKey: "screens." + agent) }

    /// Combien d'écrans a ce PC, d'après sa dernière réponse (0 : inconnu).
    static func screenCount(_ agent: String) -> Int { store.integer(forKey: "screen_count." + agent) }
    static func setScreenCount(_ agent: String, _ count: Int) { store.set(count, forKey: "screen_count." + agent) }
}
