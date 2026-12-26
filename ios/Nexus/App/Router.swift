import SwiftUI

enum Screen {
    case boot
    case pairing(notice: String?)
    case home
    /// expired : la session s'est refermée sous une page ouverte, qui revient après UNLOCK.
    case hack(Agent, expired: Bool = false)
    /// Le menu et les pages des commandes d'un PC. intro : l'animation d'ouverture.
    case commands(Agent, intro: Bool = false)
    /// FILES, sur le dossier que la commande vient de lire.
    case files(Agent, Command)
    /// TRANSFER, pour des fichiers d'un même dossier. onSaved : au moins un est arrivé.
    case transfer(Agent, folder: String, files: [RemoteFile], onSaved: () -> Void)
    case shot(Agent, Command)
    /// La console de SHELL.
    case shell(Agent)
    case eavesdrop(Agent)
    case cipher(Agent)
    /// Les applications du PC. onPick : le choix d'une étape de routine, rien ne se lance.
    case launch(Agent, onPick: ((LaunchModel.App) -> Void)? = nil)
    case profiler(Agent, Command)
    /// DISCOVER, SMAP et TRACEROUTE.
    case devices(Agent, Command)
    case ports(Agent, Command)
    case route(Agent, Command)
    /// Les réglages : HOLD TO RUN, et le verrou de chaque PC.
    case holdSettings
    case lockSettings
    case routine(Agent, Routine)
    /// onDone : la routine enregistrée, ou nil si elle vient d'être supprimée.
    case routineEdit(Agent, Routine, onDone: (Routine?) -> Void)
    /// Le choix d'une étape, pour la routine qui s'appelle title.
    case routineStep(Agent, title: String, onAdd: (Routine.Step) -> Void)
}

/// Le volet du bas : une icône, un titre, un contenu.
struct Panel: Identifiable {
    let id = UUID()
    let icon: String
    let title: String
    let content: AnyView
}

/// Les pages ouvertes, la dernière devant. Celles du dessous restent en vie et gardent leur état.
@MainActor @Observable
final class Router {

    static let shared = Router()

    struct Page: Identifiable {
        let id = UUID()
        let screen: Screen
    }

    /// Le passage en cours : la page de devant grandit depuis la case du centre, ou y retourne.
    struct Zoom {
        let id = UUID()
        let opening: Bool
        /// L'onde d'ouverture, à la place de l'hexagone.
        let wave: OpeningWave?
        var length: Double { wave != nil ? Timing.openingWave : opening ? Timing.pageOpen : Timing.pageBack }
    }

    private(set) var pages = [Page(screen: .boot)]
    private(set) var zoom: Zoom?
    /// Il reste ouvert derrière une page poussée par-dessus la sienne, et on l'y retrouve au retour.
    var panel: Panel? { didSet { panelPage = panel == nil ? nil : front } }
    private(set) var panelPage: Page.ID?
    /// L'image en plein écran, par-dessus tout ; retour la ferme.
    var picture: Picture?
    /// Vrai jusqu'à ce que l'image soit revenue à sa vignette.
    var pictureOpen = false
    private var ending: (() -> Void)?
    private var backs: [Page.ID: () -> Bool] = [:]
    private var closes: [Page.ID: () -> Void] = [:]

    /// Le message qui passe en bas de l'écran.
    struct Toast: Equatable {
        let id = UUID()
        let text: String
    }
    private(set) var toast: Toast?

    func notify(_ text: String) {
        let shown = Toast(text: text)
        toast = shown
        Task {
            try? await Task.sleep(for: .seconds(Timing.toast))
            if toast == shown { toast = nil }
        }
    }

    /// Ce qu'une page fait au retour et à sa fermeture (View.onBack, View.onClose).
    func hook(_ page: Page.ID, back: (() -> Bool)?, close: (() -> Void)?) {
        guard pages.contains(where: { $0.id == page }) else { return }
        if let back { backs[page] = back }
        if let close { closes[page] = close }
    }

    /// La seule page active : au retour, déjà celle du dessous.
    var front: Page.ID { zoom?.opening == false ? pages[pages.count - 2].id : pages[pages.count - 1].id }

    /// Ouvre une page par-dessus.
    func push(_ screen: Screen, wave: OpeningWave? = nil) {
        settle()
        pages.append(Page(screen: screen))
        play(opening: true, wave: wave) {}
    }

    /// Ouvre une page et oublie toutes les autres.
    func reset(to screen: Screen) {
        settle()
        panel = nil
        picture = nil
        pages.append(Page(screen: screen))
        play(opening: true) { self.keep([self.pages[self.pages.count - 1]]) }
    }

    /// Remplace la page de devant, par une onde ou sans passage : HACK laisse sa place au menu.
    func replace(with screen: Screen, wave: OpeningWave?) {
        settle()
        let old = pages[pages.count - 1].id, replaced = { self.keep(self.pages.filter { $0.id != old }) }
        pages.append(Page(screen: screen))
        if wave == nil { replaced() } else { play(opening: true, wave: wave, then: replaced) }
    }

    /// Retour à la carte, d'où que l'on soit.
    func home() {
        settle()
        guard pages.count > 2 else { return close() }
        keep([pages[0], pages[pages.count - 1]])
        close()
    }

    /// Ferme la page de devant et celle du dessous : une routine supprimée depuis son éditeur, une
    /// application choisie comme étape.
    func closeTwo() {
        settle()
        if pages.count > 2 { keep(Array(pages.dropLast(2)) + [pages[pages.count - 1]]) }
        close()
    }

    private func keep(_ kept: [Page]) {
        pages = kept
        backs = backs.filter { id, _ in kept.contains { $0.id == id } }
        let gone = closes.filter { id, _ in !kept.contains { $0.id == id } }
        gone.keys.forEach { closes[$0] = nil }
        gone.values.forEach { $0() }
        if let panelPage, !kept.contains(where: { $0.id == panelPage }) { panel = nil }
    }

    /// Retour : ferme l'image ou le volet s'il est ouvert, sinon la page.
    func back() {
        if picture != nil {
            picture = nil
            return
        }
        if panel != nil, panelPage == front {
            panel = nil
            return
        }
        guard zoom == nil else { return }
        if backs[pages[pages.count - 1].id]?() == true { return }
        close()
    }

    /// Ferme la page de devant, sans lui demander.
    func close(wave: OpeningWave? = nil) {
        guard zoom == nil, pages.count > 1 else { return }
        play(opening: false, wave: wave) { self.keep(Array(self.pages.dropLast())) }
    }

    private func play(opening: Bool, wave: OpeningWave? = nil, then: @escaping () -> Void) {
        if calm { return then() }
        if wave != nil { Haptics.tick() }
        ending = then
        let run = Zoom(opening: opening, wave: wave)
        zoom = run
        Task {
            // iOS dit quand le passage est fini ; s'il ne le disait pas, l'app ne doit pas rester bloquée
            try? await Task.sleep(for: .seconds(run.length + 1))
            ended(run.id)
        }
    }

    /// Le passage est arrivé au bout.
    func ended(_ id: UUID) { if zoom?.id == id { settle() } }

    /// Finit tout de suite le passage en cours.
    func settle() {
        zoom = nil
        ending?()
        ending = nil
    }

    // MARK: - L'appairage perdu

    /// Une réponse du serveur à une page d'un PC. Reverrouillé : l'écran HACK s'ouvre par-dessus,
    /// et la page dit quand même ce qui a échoué. Vrai si l'appairage est perdu, plus rien à montrer.
    func handle(_ error: ApiError, _ agent: Agent) -> Bool {
        if error.isLocked { Session.shared.locked(agent.id) }
        if error.isLocked, case .hack = pages[pages.count - 1].screen { return false }
        if error.isLocked {
            panel = nil
            picture = nil
            push(.hack(agent, expired: true))
        }
        return handleRevoked(error)
    }

    /// Le serveur ne reconnaît plus le jeton (appareil révoqué) : on l'oublie. Vrai si l'erreur a été traitée ainsi.
    func handleRevoked(_ error: ApiError) -> Bool {
        guard error.isUnauthorized else { return false }
        toPairing("The server no longer accepts this phone (revoked from the dashboard). Pair it again with a new code.")
        return true
    }

    /// La clé de déverrouillage manque ou ne vaut plus rien : le téléphone rend son accès, puis se réappaire.
    func pairAgain() {
        // Serveur injoignable : l'ancien accès reste dans le tableau de bord, à révoquer là-bas
        if let api = Session.shared.api { Task { try? await api.delete("/api/v1/me") } }
        toPairing("UNLOCK asks for Face ID or your passcode, with a key made at pairing. Pair this phone again with a new code.")
    }

    private func toPairing(_ notice: String) {
        Session.shared.forget()
        reset(to: .pairing(notice: notice))
    }
}
