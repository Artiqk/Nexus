import SwiftUI

/// La carte des PC : en-tête, étiquette, la carte posée sur le pavage (le serveur au centre, un
/// PC par case voisine), et en bas le rail MAP | LOGS. Toucher un PC ouvre l'écran HACK,
/// toucher le serveur la fiche de cet iPhone.
struct HomeScreen: View {
    /// Le rail et sa marge du bas.
    private static let railHeight: CGFloat = 50

    @Environment(\.layout) private var layout
    @Environment(\.front) private var front
    @State private var agents = Session.shared.agents
    @State private var serverMs: Int?
    /// Serveur injoignable depuis.
    @State private var downSince: Date?
    @State private var tab = 0

    private var host: String { Session.shared.pairing?.host ?? "" }

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: layout.center).equatable()
            VStack(alignment: .leading, spacing: 0) {
                AgentLine(title: "Nexus", info: info, trouble: downSince != nil)
                Tag(name: tab == 0 ? "Agents" : "Logs", size: 34, wide: true).padding(.horizontal, 20)
                if tab == 0 {
                    AgentMap(agents: agents, reachable: downSince == nil, serverLine: downSince != nil ? "no answer" : serverMs.map { "\($0) ms" } ?? "running",
                             onAgent: { Router.shared.push(.hack($0)) }, onServer: showPhone)
                } else {
                    // shortcut: les logs arrivent à l'étape 5 du plan, avec les réglages
                    Text("  not in this version yet").font(Typeface.mono(Typeface.sp(13)).font).foregroundStyle(Palette.brume)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(EdgeInsets(top: 10, leading: 4, bottom: 10, trailing: 4))
                        .background(CoinShape().fill(Palette.noir))
                        .padding(12)
                    Spacer()
                }
                RailSwitch(caption: "View", labels: ["MAP", "LOGS"], choice: $tab)
                    .padding(.horizontal, 20)
                    .frame(height: Self.railHeight, alignment: .top)
            }
            .padding(.top, layout.insets.top)
            .padding(.bottom, layout.insets.bottom)
            if tab == 0, let downSince {
                // Au milieu du vide entre l'étiquette du serveur et le rail
                let from = layout.center.y + AgentMap.radius(layout.size.width) + 56
                let to = layout.size.height - layout.insets.bottom - Self.railHeight
                TimerBar(title: "RETRYING...", caption: "SERVER · \(host) · EVERY \(Int(Timing.agentsRefresh)) S", since: downSince)
                    .padding(.horizontal, 20)
                    .position(x: layout.center.x, y: (from + to) / 2)
            }
        }
        .task(id: front) {
            while front, !Task.isCancelled {
                await refresh()
                try? await Task.sleep(for: .seconds(Timing.agentsRefresh))
            }
        }
    }

    private var info: String {
        if downSince != nil { return "server unreachable · ?/\(agents.count)" }
        return "\(agents.filter(\.isOnline).count)/\(agents.count) on · \(Format.tagName(Session.shared.pairing?.name ?? "")) · \(host)"
    }

    private func refresh() async {
        guard let api = Session.shared.api else { return }
        let sent = ContinuousClock.now
        do {
            let list = Agent.list(try await api.get("/api/v1/agents"))
            serverMs = Int((ContinuousClock.now - sent) / .milliseconds(1))
            Session.shared.agents = list
            agents = list
            downSince = nil
        } catch let error as ApiError {
            if Router.shared.handleRevoked(error) { return }
            if downSince == nil { downSince = .now }
        } catch {}
    }

    // MARK: - La fiche de cet iPhone

    private func showPhone() {
        guard let pairing = Session.shared.pairing else { return }
        // shortcut: les options arrivent à l'étape 5 du plan ; en attendant, seul l'oubli de l'appairage
        open("provisoires/phone", "This phone") {
            VStack(alignment: .leading, spacing: 22) {
                Grid(alignment: .leadingFirstTextBaseline, horizontalSpacing: 18, verticalSpacing: 6) {
                    fact("Name", pairing.name)
                    fact("Device", pairing.deviceId)
                    fact("Server", pairing.server)
                    fact("Link", pairing.server.hasPrefix("https://") ? "Encrypted (https)" : "Unencrypted, local network")
                    fact("Token", "In the iPhone Keychain")
                }
                ActionButton(label: "Forget this pairing", kind: .danger, action: confirmForget)
            }
        }
    }

    private func confirmForget() {
        open("warning", "Forget pairing?") {
            choice("The server cancels this phone's access, then the phone deletes its token.",
                   "To use Nexus again on this phone, pair it with a new code.") {
                ForgetButton(label: "Forget", kind: .danger) { await revoke() }
                ActionButton(label: "Cancel", kind: .link) { Router.shared.back() }
            }
        }
    }

    /// Le serveur révoque le jeton d'abord ; le téléphone ne l'oublie qu'ensuite.
    private func revoke() async {
        guard let api = Session.shared.api else { return }
        do {
            _ = try await api.delete("/api/v1/me")
            forgetHere()
        } catch let error as ApiError {
            if error.isUnauthorized { return forgetHere() } // déjà révoqué
            let unreachable = error.code == ApiError.network
            open("warning", unreachable ? "Server unreachable" : "Access not cancelled") {
                choice("This phone's access is not cancelled yet." + (unreachable ? "" : " " + error.message),
                       "You can forget the pairing anyway. The token then stays valid until you click Revoke on this phone in the dashboard.") {
                    ForgetButton(label: "Retry", kind: .primary) { await revoke() }
                    ActionButton(label: "Forget anyway", kind: .link, action: forgetHere)
                }
            }
        } catch {}
    }

    private func forgetHere() {
        Session.shared.forget()
        Router.shared.reset(to: .pairing(notice: nil))
    }

    private func open(_ icon: String, _ title: String, @ViewBuilder _ content: () -> some View) {
        Router.shared.panel = Panel(icon: icon, title: title, content: AnyView(content()))
    }

    private func fact(_ key: String, _ value: String) -> some View {
        GridRow {
            Text(key).font(Typeface.text(Typeface.sp(15)).font).foregroundStyle(Palette.brume)
            Text(verbatim: value).font(Typeface.mono(Typeface.sp(14)).font).foregroundStyle(Palette.craie)
        }
    }

    private func choice(_ lead: String, _ note: String, @ViewBuilder _ buttons: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(lead).font(Typeface.text(Typeface.sp(16)).font).foregroundStyle(Palette.craie)
            Text(note).font(Typeface.text(Typeface.sp(15)).font).foregroundStyle(Palette.brume).padding(.top, 6)
            HStack(spacing: 20) { buttons() }.padding(.top, 20)
        }
    }
}

/// Un bouton qui ne part qu'une fois, le temps de la réponse du serveur.
private struct ForgetButton: View {
    let label: String
    let kind: ActionButton.Kind
    let action: () async -> Void
    @State private var busy = false

    var body: some View {
        ActionButton(label: label, kind: kind) {
            busy = true
            Task {
                await action()
                busy = false
            }
        }
        .disabled(busy)
    }
}
