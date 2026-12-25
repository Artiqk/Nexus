import SwiftUI

/// Démarrage : vérifie le jeton, charge le catalogue et les PC, en affichant chaque étape
/// dans un terminal. Rien n'est simulé : chaque ligne est une vraie réponse.
struct BootScreen: View {
    private enum Offer { case none, retry, pair }

    @Environment(\.layout) private var layout
    @Environment(\.displayScale) private var scale
    @State private var terminal = TerminalText()
    @State private var offer = Offer.none
    /// Chaque essai relance la liaison ; le premier tape aussi l'en-tête.
    @State private var attempt = 0

    private var router: Router { .shared }
    private var session: Session { .shared }

    var body: some View {
        ZStack {
            Palette.noir
            VStack(alignment: .leading, spacing: 0) {
                GlitchText(text: Typeface.brand, size: 88)
                Text("remote control uplink // mobile").font(Typeface.mono(Typeface.sp(13)).font).foregroundStyle(Palette.brume)
                    .padding(EdgeInsets(top: 2, leading: 0, bottom: 24, trailing: 0))
                Terminal(text: terminal)
                HStack(spacing: 20) {
                    if offer == .retry { ActionButton(label: "Retry") { attempt += 1 } }
                    if offer != .none { ActionButton(label: "Pair again", kind: offer == .retry ? .link : .primary) { router.reset(to: .pairing(notice: nil)) } }
                }
                .padding(.top, 20)
            }
            .padding(24)
        }
        // Le pavage des pages suivantes se peint pendant que rien ne bouge
        .onAppear { HexBackdrop.image(layout.center, layout.size, scale) }
        .task(id: attempt) {
            offer = .none
            do { try await start() }
            catch let error as ApiError { await fail(error) }
            catch {}
        }
    }

    private func start() async throws {
        if attempt == 0 {
            let version = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
            try await terminal.type("\(Typeface.brand) MOBILE \(version)", Palette.craie)
        }
        let paired: Bool
        do { paired = try session.open() }
        catch { throw ApiError(code: "PHONE_STORAGE", message: "This phone could not read its pairing: " + error.localizedDescription) }
        guard paired, let server = session.pairing?.server, let api = session.api else {
            try await terminal.type("> no pairing found on this phone", Palette.brume)
            try await Task.sleep(for: .seconds(Timing.bootNoPairingPause))
            return router.reset(to: .pairing(notice: nil))
        }
        if !UnlockKey.exists { return router.pairAgain() }

        // Chaque demande part pendant que la ligne d'avant s'écrit
        async let me = api.get("/api/v1/me")
        try await terminal.type("> uplink " + server, Palette.brume)
        let identity = try await me
        async let listed = api.get("/api/v1/catalogue")
        try await terminal.type("> identity ..... \(identity.text("name") ?? "") [\(identity.text("device_id") ?? "")]", Palette.craie)
        let catalogue = Catalogue(try await listed)
        session.catalogue = catalogue
        Prefs.adoptPrank(catalogue)
        async let found = api.get("/api/v1/agents")
        try await terminal.type("> catalogue .... \(catalogue.commands.count) commands", Palette.craie)
        let agents = Agent.list(try await found)
        session.agents = agents
        try await terminal.type("> agents ....... \(agents.filter(\.isOnline).count)/\(agents.count) online", Palette.craie)
        try await terminal.type("> link established", Palette.craie)
        try await Task.sleep(for: .seconds(Timing.bootDonePause))
        router.reset(to: .home)
    }

    private func fail(_ error: ApiError) async {
        if router.handleRevoked(error) { return }
        if error.code == ApiError.exposed {
            // Réessayer donnerait la même réponse : il ne reste que l'appairage
            try? await terminal.type("! refused: http:// outside your local network. The token was not sent. Give the server https://, then pair again.", Palette.alerteTexte)
            offer = .pair
        } else {
            try? await terminal.type("! \(error.code): \(error.message)", Palette.alerteTexte)
            offer = .retry
        }
    }
}
