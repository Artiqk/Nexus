import SwiftUI

/// Appairage : l'adresse du serveur et un code « Application » créé dans le tableau de bord. Le
/// code s'échange une seule fois contre un jeton propre à cet iPhone, et le serveur reçoit la
/// clé publique qui servira à UNLOCK. Rien ne part vers un serveur avant PAIR.
struct PairingScreen: View {
    let notice: String?

    private static let help = "On the PC that runs the server: open the dashboard, Add a device, Application."
    /// Le hint sous le losange : 10 au-dessus, une ligne, 22 au-dessous.
    private static let hintHeight: CGFloat = 48

    private enum Field { case server, code }

    @Environment(\.layout) private var layout
    @Environment(\.front) private var front
    @FocusState private var focus: Field?
    @State private var server = Session.shared.lastServer
    @State private var code = ""
    @State private var problem: String?
    @State private var busy = false
    @State private var pairedAs: String?
    @State private var secure = UnlockKey.phoneIsSecure

    private var url: String { Api.normalizeServer(server) }
    private var refused: Bool { !url.isEmpty && Api.isExposed(url) }
    private var ready: Bool { secure && !url.isEmpty && !refused && PairingCode.isComplete(PairingCode.clean(code)) }

    var body: some View {
        // Le pavage est aligné pour que la pointe basse d'une case touche le haut du losange
        // Appairé : la case vient au centre de l'écran, comme sur la page HACK et au démarrage
        let top = pairedAs == nil ? layout.size.height - layout.insets.bottom - Self.hintHeight - DiamondButton.height : layout.center.y + Hex.tile
        let above = CGPoint(x: layout.center.x, y: top - Hex.tile)
        ZStack {
            HexBackdrop(origin: above).equatable()
            if pairedAs != nil { MainHex(mark: .done).position(above) }
            form
            VStack(spacing: 0) {
                DiamondButton(label: "PAIR", ready: ready || busy, busy: busy) { submit() }
                Text(hint)
                    .font(Typeface.mono(Typeface.sp(12)).font)
                    .foregroundStyle(secure ? Palette.brume : Palette.alerteTexte)
                    .lineLimit(1)
                    .truncationMode(.middle)
                    .minimumScaleFactor(0.8)
                    .padding(EdgeInsets(top: 10, leading: 20, bottom: 0, trailing: 20))
                    .frame(height: Self.hintHeight, alignment: .top)
            }
            .position(x: layout.center.x, y: top + (DiamondButton.height + Self.hintHeight) / 2)
            // Clavier ouvert : le losange disparaît sans bouger
            .opacity(focus == nil ? 1 : 0)
        }
        // Le code de l'iPhone a pu être posé dans les réglages entre-temps
        .onChange(of: front) { secure = UnlockKey.phoneIsSecure }
    }

    private var form: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                AgentLine(title: "Nexus", info: "this phone is not paired")
                Tag(name: "Pair this phone", size: 30, wide: true).padding(.horizontal, 20).padding(.bottom, 8)
                VStack(alignment: .leading, spacing: 0) {
                    if let notice { note(notice, Palette.alerteTexte).padding(.top, 8) }
                    Tag(name: "Server").padding(.top, 14).padding(.bottom, 8)
                    input("https://nexus.example.com", $server, .server, Typeface.mono(Typeface.sp(17)))
                        .keyboardType(.URL)
                        .textInputAutocapitalization(.never)
                        .submitLabel(.next)
                        .onSubmit { focus = .code }
                        .accessibilityLabel("Server address")
                        .accessibilityIdentifier("server")
                    if refused { note("Refused: http:// outside your local network. Anyone on the way could read the token. Use https://", Palette.alerteTexte).padding(.top, 8) }
                    Tag(name: "Code").padding(.top, 22)
                    input("K7QF-2M9X", $code, .code, Typeface.pixel(Typeface.sp(40)))
                        .multilineTextAlignment(.center)
                        .keyboardType(.asciiCapable)
                        .textInputAutocapitalization(.characters)
                        .submitLabel(.go)
                        .onSubmit { submit() }
                        .accessibilityLabel("Pairing code")
                        .accessibilityIdentifier("code")
                    note(problem ?? Self.help, problem == nil ? Palette.brume : Palette.alerteTexte).padding(.top, 8)
                }
                .padding(.horizontal, 20)
            }
            .disabled(busy)
        }
        .scrollBounceBehavior(.basedOnSize)
        .scrollIndicators(.hidden)
        .scrollDismissesKeyboard(.interactively)
        // Toucher à côté d'un champ ferme le clavier
        .onTapGesture { focus = nil }
        .padding(.top, layout.insets.top)
        .padding(.bottom, focus == nil ? layout.insets.bottom + Self.hintHeight + DiamondButton.height : 0)
        .opacity(pairedAs == nil ? 1 : 0)
        .onChange(of: server) { problem = nil }
        .onChange(of: code) { old, new in
            let text = PairingCode.format(PairingCode.clean(new), deleting: new.count < old.count)
            if text != new { code = text }
            if PairingCode.clean(old) != PairingCode.clean(new) { problem = nil }
        }
    }

    /// Un champ sans fond : le pavage passe derrière, un trait blanc dessous.
    private func input(_ placeholder: String, _ text: Binding<String>, _ field: Field, _ type: Typeface) -> some View {
        TextField("", text: text, prompt: Text(verbatim: placeholder).foregroundStyle(Palette.trait))
            .font(type.font)
            .foregroundStyle(Palette.craie)
            .tint(Palette.craie)
            .autocorrectionDisabled()
            .focused($focus, equals: field)
            .padding(.horizontal, 6)
            .padding(.vertical, 8)
            .overlay(alignment: .bottom) {
                Rectangle().fill(field == .code && problem != nil ? Palette.alerteTexte : Palette.craie).frame(height: 2)
            }
    }

    private func note(_ text: String, _ color: Color) -> some View {
        Text(verbatim: text).font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(color).fixedSize(horizontal: false, vertical: true)
    }

    private var target: String { url.hasPrefix("http://") ? String(url.dropFirst(7)) : url }

    private var hint: String {
        if let pairedAs { return "paired as " + pairedAs }
        if busy { return "pairing with " + target }
        // UNLOCK demande Face ID ou le code : sans code sur l'iPhone, pas de clé
        if !secure { return "set a passcode in iPhone settings first" }
        if url.isEmpty { return "enter the server address" }
        if refused { return "change the address" }
        if !ready { return "enter the code" }
        return problem == nil ? "tap to pair with " + target : "tap to try again"
    }

    private func submit() {
        guard ready, !busy else { return }
        focus = nil
        busy = true
        problem = nil
        Sfx.send()
        Task {
            do { try await pair() }
            catch let error as ApiError {
                switch error.code {
                case "INVALID_CODE": fail("Unknown, used or expired code. Create a new one in the dashboard.")
                case "TOO_MANY_ATTEMPTS": fail("Too many attempts. Wait a minute, then try again.")
                default: fail(error.message)
                }
            } catch { fail("This phone could not store its keys: " + error.localizedDescription) }
        }
    }

    private func pair() async throws {
        let server = url
        let answer = try await Api(server: server, token: nil).post("/api/v1/pairing", ["code": code, "unlock_key": UnlockKey.create()])
        let name = answer.text("name") ?? ""
        guard answer.text("type") == "application" else {
            // Le code était un code d'agent : le serveur a créé un faux PC. À révoquer.
            return fail("This was an agent code, so the server created a PC named “\(name)”. Revoke it in the dashboard, then create an Application code.")
        }
        guard let token = answer.text("token"), let id = answer.text("device_id") else { return fail("The server answered without a token.") }
        try Session.shared.start(Pairing(server: server, token: token, deviceId: id, name: name))
        pairedAs = name
        Sfx.success()
        try await Task.sleep(for: .seconds(Timing.grantedCheck))
        Router.shared.reset(to: .boot)
    }

    private func fail(_ why: String) {
        busy = false
        problem = why
        Sfx.failure()
    }
}
