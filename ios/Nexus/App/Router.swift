import SwiftUI

enum Screen {
    case boot
    case pairing(notice: String?)
    case home
    case hack(Agent)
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
        let opening: Bool
        let start = Date.now
        var length: Double { opening ? Timing.pageOpen : Timing.pageBack }

        /// 0 : sur la case du centre ; 1 : l'écran est couvert.
        func at(_ date: Date) -> Double {
            let t = Timing.inOut.value(at: min(1, max(0, date.timeIntervalSince(start) / length)))
            return opening ? t : 1 - t
        }
    }

    private(set) var pages = [Page(screen: .boot)]
    private(set) var zoom: Zoom?
    var panel: Panel?
    private var ending: (() -> Void)?

    /// La seule page active : au retour, déjà celle du dessous.
    var front: Page.ID { zoom?.opening == false ? pages[pages.count - 2].id : pages[pages.count - 1].id }

    /// Ouvre une page par-dessus.
    func push(_ screen: Screen) {
        settle()
        pages.append(Page(screen: screen))
        play(opening: true) {}
    }

    /// Ouvre une page et oublie toutes les autres.
    func reset(to screen: Screen) {
        settle()
        panel = nil
        pages.append(Page(screen: screen))
        play(opening: true) { self.pages = [self.pages[self.pages.count - 1]] }
    }

    /// Retour : ferme le volet s'il est ouvert, sinon la page.
    func back() {
        if panel != nil {
            panel = nil
            return
        }
        guard zoom == nil, pages.count > 1 else { return }
        play(opening: false) { self.pages.removeLast() }
    }

    private func play(opening: Bool, then: @escaping () -> Void) {
        if calm { return then() }
        ending = then
        let run = Zoom(opening: opening)
        zoom = run
        Task {
            try? await Task.sleep(for: .seconds(run.length))
            if zoom?.start == run.start { settle() }
        }
    }

    /// Finit tout de suite le passage en cours.
    private func settle() {
        zoom = nil
        ending?()
        ending = nil
    }

    // MARK: - L'appairage perdu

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
