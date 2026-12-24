import Foundation

/// Les réglages de ce téléphone, sous les mêmes noms que sur Android (data/Prefs.java).
/// L'écran des réglages arrive à l'étape 5 du plan ; d'ici là, les valeurs par défaut servent.
enum Prefs {
    private static var store: UserDefaults { .standard }

    private static func flag(_ key: String, _ standard: Bool) -> Bool { store.object(forKey: key) as? Bool ?? standard }

    static var sounds: Bool { flag("sounds", true) }
    /// La vague de carrés à l'envoi.
    static var commandWave: Bool { flag("command_wave", true) }
    /// L'animation de HACK au menu : 0, aucune ; 1, iris ; 2, onde.
    static var openingStyle: Int { store.object(forKey: "opening_style") as? Int ?? 1 }

    /// AUTO PANEL : le résultat complet s'ouvre tout seul.
    static func autoDetails(_ card: String) -> Bool { flag("auto_details." + card, false) }
    static func setAutoDetails(_ card: String, _ on: Bool) { store.set(on, forKey: "auto_details." + card) }

    /// Par défaut, les commandes que le serveur marque « confirm » ; KILL l'est toujours.
    static func holdToRun(_ command: Catalogue.Command) -> Bool {
        command.id == CommandIds.processKill || flag("hold." + command.id, command.confirm)
    }

    /// RESULT IN : la page de la commande (SCREEN), ou le volet (PANEL).
    static func openPage(_ cmdId: String) -> Bool { flag("page." + cmdId, true) }
    static func setOpenPage(_ cmdId: String, _ on: Bool) { store.set(on, forKey: "page." + cmdId) }

    /// SCREAMER : le rail FACE sur SMILER.
    static var smiler: Bool {
        get { flag("screamer.smiler", false) }
        set { store.set(newValue, forKey: "screamer.smiler") }
    }

    /// SHELL : le rail MODE sur CONSOLE.
    static var shellConsole: Bool {
        get { flag("shell.console", false) }
        set { store.set(newValue, forKey: "shell.console") }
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

    /// SCREENSHOT : les écrans choisis sur ce PC (« 1,2 ») ; vide pour tous.
    static func screens(_ agent: String) -> String { store.string(forKey: "screens." + agent) ?? "" }
    static func setScreens(_ agent: String, _ value: String) { store.set(value, forKey: "screens." + agent) }

    /// Combien d'écrans a ce PC, d'après sa dernière réponse (0 : inconnu).
    static func screenCount(_ agent: String) -> Int { store.integer(forKey: "screen_count." + agent) }
    static func setScreenCount(_ agent: String, _ count: Int) { store.set(count, forKey: "screen_count." + agent) }
}
