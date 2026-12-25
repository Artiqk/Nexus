import LocalAuthentication
import SwiftUI

/// L'écran HACK, entre la carte et les commandes. Le PC est verrouillé : le serveur refuse toute
/// commande tant que le propriétaire de l'iPhone n'a pas donné Face ID ou son code.
///
/// On touche UNLOCK, iOS demande Face ID, et la clé de la puce signe le défi du serveur pendant
/// que l'hexagone se remplit de blanc. Plein, il se montre un instant, puis vient la coche cyan.
struct HackScreen: View {
    @State private var model: HackModel
    @Environment(\.layout) private var layout
    @Environment(\.front) private var front

    /// L'en-tête, l'étiquette et les lignes à puces ; puis, sous le losange, les deux lignes d'état.
    private static let roomAbove: CGFloat = 170
    private static let roomBelow: CGFloat = 72

    init(agent: Agent, expired: Bool = false) { _model = State(initialValue: HackModel(agent, expired: expired)) }

    /// Un état donné, pour les captures des tests.
    init(model: HackModel) { _model = State(initialValue: model) }

    /// Le centre de l'écran ; sur un petit écran, décalé pour laisser leur place aux lignes et au losange.
    private var center: CGPoint {
        let margin = Hex.tile + Hex.mainLine
        let low = layout.insets.top + Self.roomAbove + margin
        let high = layout.size.height - layout.insets.bottom - DiamondButton.height - Self.roomBelow - margin
        return CGPoint(x: layout.center.x, y: low <= high ? max(low, min(high, layout.center.y)) : layout.center.y)
    }

    var body: some View {
        let c = center
        let below = c.y + Hex.tile
        ZStack(alignment: .top) {
            HexBackdrop(origin: c).equatable()
            TimelineView(.animation(paused: model.fillStart == nil)) { time in
                let late = model.isLate(time.date), fill = late ? 0 : model.fill(time.date)
                ZStack(alignment: .top) {
                    MainHex(fill: fill, mark: model.mark).position(c)
                    if late { HexLoader().position(c) }
                    status(fill, late).padding(.top, below + (model.showsButton ? DiamondButton.height : 0) + 14)
                }
            }
            if model.asking != nil { HexLoader().position(c) }
            VStack(spacing: 0) {
                AgentLine(title: model.agent.name, info: model.info, trouble: !model.up)
                Tag(name: "Target", size: 30, wide: true).padding(.horizontal, 20).padding(.bottom, 8)
                Group {
                    if let code = model.phoneCode { phoneCode(code) } else { BulletInfo(lines: model.facts) }
                }
                .padding(.horizontal, 20)
                .frame(maxHeight: .infinity)
            }
            .padding(.top, layout.insets.top)
            .frame(height: c.y - Hex.tile)
            if model.showsButton {
                DiamondButton(label: "UNLOCK", busy: model.busy, edge: true) { model.press() }
                    .accessibilityLabel("Unlock " + model.agent.name)
                    .padding(.top, below)
            }
        }
        .task(id: front) {
            // La carte vient de lire l'état du PC : rien ne se redessine pendant l'ouverture de la page
            if !calm { try? await Task.sleep(for: .seconds(Timing.pageOpen)) }
            while front, !Task.isCancelled {
                await model.refresh()
                try? await Task.sleep(for: .seconds(Timing.agentRefresh))
            }
        }
        .onBack { model.back() }
        .onClose { model.stop() }
    }

    private func status(_ fill: Double, _ late: Bool) -> some View {
        TimelineView(.periodic(from: .now, by: model.asking == nil ? 3600 : Timing.clockTick)) { time in
            let line = model.line(fill, late, time.date)
            VStack(spacing: 6) {
                Text(line.status).font(Typeface.pixel(Typeface.sp(22)).font).foregroundStyle(line.color).lineLimit(1).minimumScaleFactor(0.6)
                Text(line.hint).font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.craie).multilineTextAlignment(.center)
            }
        }
        .padding(.horizontal, 20)
    }

    private func phoneCode(_ code: String) -> some View {
        VStack(spacing: 8) {
            Text("CODE OF THIS PHONE").font(Typeface.mono(Typeface.sp(11)).font).kerning(11 * 0.2).foregroundStyle(Palette.brume)
            // La police pixel, comme sur le PC, à la taille qui tient sur une ligne
            Text(code).font(Typeface.pixel(36).font).foregroundStyle(Palette.craie).lineLimit(1).minimumScaleFactor(0.5).frame(height: 44)
        }
    }
}

/// Le déverrouillage d'un PC, étape par étape.
@MainActor @Observable
final class HackModel {

    private static let trustPhone = "trust_phone"

    private(set) var agent: Agent
    /// UNLOCK touché : Face ID, puis le serveur, puis le PC. L'écran ne se redessine plus seul.
    private(set) var busy = false
    /// Début du remplissage de l'hexagone.
    private(set) var fillStart: Date?
    /// Le code à comparer avec la fenêtre du PC, et quand cette fenêtre se ferme.
    private(set) var phoneCode: String?
    private(set) var asking: Date?
    private var granted: String?
    /// Le serveur ne répond plus : on ne sait rien du PC.
    private var unreachable = false
    private var secure = true
    /// Ce que disent les deux lignes d'état au repos.
    private var restStatus = "LOCKED"
    private var restHint = "tap to unlock"
    private var denied = false
    private var stopSound: (() -> Void)?
    private var work: Task<Void, Never>?

    /// La session a expiré sous une page ouverte : UNLOCK y ramène.
    private let expired: Bool

    init(_ agent: Agent, expired: Bool = false) {
        self.agent = agent
        self.expired = expired
        if expired { restStatus = "SESSION EXPIRED" }
    }

    // MARK: - Ce que l'écran montre

    var up: Bool { busy || agent.isOnline && !unreachable }
    var info: String { unreachable && !busy ? "server unreachable" : Format.status(agent) }
    var mark: MainHex.Mark { granted != nil ? .done : up ? .none : .down }
    /// Verrou coupé : rien à demander à l'iPhone.
    private var able: Bool { !agent.lock || secure }
    var showsButton: Bool { up && able }

    var facts: [String] {
        if granted != nil { return [] }
        let lock = !agent.lock ? "lock off · no Face ID" : secure ? "locked · Face ID or passcode" : "no passcode on this iPhone"
        return [agent.version.flatMap { $0.isEmpty ? nil : "agent " + $0 }, lock].compactMap { $0 }
    }

    func fill(_ now: Date) -> Double { fillStart.map { min(1, max(0, now.timeIntervalSince($0) / Timing.hold)) } ?? 0 }

    /// L'hexagone est plein depuis un moment et le PC n'a pas répondu : le chargeur prend sa place.
    func isLate(_ now: Date) -> Bool { granted == nil && fillStart.map { now.timeIntervalSince($0) > Timing.loaderAfter } ?? false }

    func line(_ fill: Double, _ late: Bool, _ now: Date) -> (status: String, hint: String, color: Color) {
        if let granted { return ("\\\\" + granted, "", Palette.cyan) }
        if let asking {
            let left = Int(max(0, asking.timeIntervalSince(now)))
            return ("\\\\WAITING FOR THE PC", String(format: "same code on the PC? approve it there · %d:%02d", left / 60, left % 60), Palette.craie)
        }
        if late { return ("> WAITING FOR " + agent.name.uppercased(), "", Palette.craie) }
        if fillStart != nil { return ("> BREACHING · \(Int((fill * 100).rounded())) %", "", Palette.craie) }
        // iOS montre sa fenêtre par-dessus
        if busy && agent.lock { return ("\\\\FACE ID", "", Palette.craie) }
        if !busy && unreachable { return ("\\\\UNREACHABLE", "retrying", Palette.alerteTexte) }
        if !up { return ("\\\\OFFLINE", "UNLOCK shows when it is back", Palette.alerteTexte) }
        if !able { return ("\\\\LOCKED", "set a passcode in iPhone settings", Palette.alerteTexte) }
        return ("\\\\" + (agent.lock || denied ? restStatus : "SECURITY DISABLED"), busy ? "" : restHint, denied ? Palette.alerteTexte : Palette.categorie)
    }

    func refresh() async {
        secure = await UnlockKey.phoneIsSecure()
        guard let api = Session.shared.api else { return }
        do {
            let list = Agent.list(try await api.get("/api/v1/agents"))
            Session.shared.agents = list
            // Le PC touché change de verrou ou d'état : pas pendant un déverrouillage en cours
            if !busy, let now = list.first(where: { $0.id == agent.id }) { agent = now }
            unreachable = false
        } catch let error as ApiError {
            if Router.shared.handleRevoked(error) { return }
            if error.isUnreachable { unreachable = true }
        } catch {}
    }

    // MARK: - UNLOCK

    func press() {
        guard !busy else { return }
        busy = true
        work = Task {
            do { try await unlock() }
            catch let error as ApiError { refused(error) }
            catch is UnlockKey.Missing { Router.shared.pairAgain() }
            catch let error as LAError where [.userCancel, .appCancel, .systemCancel].contains(error.code) { rest() }
            // Page fermée : personne à prévenir. Sinon Face ID refusé, ou une clé qui n'a pas répondu
            catch { if !Task.isCancelled { deny("tap to try again") } }
        }
    }

    /// Face ID annulé : ce n'est pas un refus, l'écran revient comme avant.
    private func rest() {
        busy = false
        denied = false
        restStatus = expired ? "SESSION EXPIRED" : "LOCKED"
        restHint = "tap to unlock"
    }

    /// La page se ferme : rien ne continue derrière.
    func stop() {
        work?.cancel()
        stopFill()
        stopAsking()
    }

    private func unlock() async throws {
        guard let api = Session.shared.api, let deviceId = Session.shared.pairing?.deviceId else { return }
        var body: Json = ["agent_id": agent.id]
        if agent.lock {
            let owner = try await UnlockKey.confirmOwner("Unlock " + agent.name)
            startFill()
            let challenge = try await api.post("/api/v1/unlock/challenge", body).text("challenge") ?? ""
            body["signature"] = try UnlockKey.sign(deviceId: deviceId, agentId: agent.id, challenge: challenge, owner: owner)
        } else {
            startFill()
        }
        let start = Date.now
        let idle = try await api.post("/api/v1/unlock", body).int("idle_ms")
        try await trust()
        // Le PC a dit oui
        if granted != nil, let idle { Session.shared.opened(agent.id, at: start, idle: Double(idle) / 1000) }
    }

    /// Le serveur a ouvert le PC, mais le PC n'obéit qu'aux téléphones approuvés sur place.
    private func trust() async throws {
        guard Session.shared.catalogue?.command(Self.trustPhone) != nil else { return deny("update the server first") }
        let command = try await Runner.run(agentId: agent.id, cmdId: Self.trustPhone)
        if command.isFailed { return deny("the PC did not answer · tap to try again") }
        guard approved(command) else { return try await askPc() }
        // L'hexagone plein se montre un instant, sinon son dernier triangle ne se voit pas
        let full = (fillStart ?? .now) + Timing.hold + Timing.fullHex
        try await Task.sleep(for: .seconds(max(0, full.timeIntervalSinceNow)))
        try await grant("ACCESS GRANTED")
    }

    private func approved(_ command: Command) -> Bool { (command.result as? Json)?.bool("approved") == true }

    /// Premier déverrouillage de ce PC : le code s'affiche ici et dans la fenêtre du PC, où on l'approuve.
    private func askPc() async throws {
        let code = try? CommandKey.code()
        guard let code else { return deny("this phone's key does not answer · tap to try again") }
        stopFill()
        phoneCode = code
        asking = .now + Timing.approval
        UIApplication.shared.isIdleTimerDisabled = true
        defer { stopAsking() }
        let command = try await Runner.run(agentId: agent.id, cmdId: Self.trustPhone, parameters: ["name": Session.shared.pairing?.name ?? ""])
        stopAsking()
        if !command.isFailed && approved(command) { return try await grant("PHONE APPROVED") }
        switch command.errorCode {
        case "PHONE_REFUSED": deny("tap to ask again", status: "REFUSED ON THE PC")
        case "APPROVAL_TIMEOUT": deny("tap to ask again", status: "NO ANSWER ON THE PC")
        case "APPROVAL_BUSY": deny("answer the window on the PC, then tap")
        case "APPROVAL_BLOCKED": deny("too many requests · wait 10 minutes")
        default: deny("tap to try again")
        }
    }

    private func stopAsking() {
        phoneCode = nil
        asking = nil
        UIApplication.shared.isIdleTimerDisabled = false
    }

    private func startFill() {
        fillStart = .now
        stopSound = Sfx.hold()
    }

    private func stopFill() {
        fillStart = nil
        stopSound?()
        stopSound = nil
    }

    private func refused(_ error: ApiError) {
        if Router.shared.handleRevoked(error) { return }
        if error.isUnreachable { unreachable = true }
        switch error.code {
        case "PAIR_AGAIN": Router.shared.pairAgain()
        case "TOO_MANY_ATTEMPTS": deny("too many attempts · wait a minute")
        case "AGENT_OUTDATED": deny("update the agent on the PC first")
        case "NOT_FOUND": deny("update the server first")
        default: deny("tap to try again")
        }
    }

    private func deny(_ hint: String, status: String = "ACCESS DENIED") {
        stopFill()
        busy = false
        denied = true
        restStatus = status
        restHint = hint
        Sfx.failure()
    }

    /// Le serveur et le PC ont dit oui : la coche, puis le menu.
    private func grant(_ status: String) async throws {
        // La montée est finie ; la couper ici arrêterait le coup d'ACCESS GRANTED
        fillStart = nil
        stopSound = nil
        granted = status
        Sfx.granted()
        try await Task.sleep(for: .seconds(Timing.grantedCheck))
        if expired { Router.shared.close() } else { Router.shared.replace(with: .commands(agent, intro: true)) }
    }

    /// Retour sans déverrouiller : la page d'avant reviendrait aussitôt ici, donc on rentre à la carte.
    func back() -> Bool {
        if expired { Router.shared.home() }
        return expired
    }
}

#if DEBUG
extension HackModel {
    /// Des états que le réseau simulé ne montre pas assez longtemps pour une capture.
    static func waiting(_ agent: Agent, code: String) -> HackModel {
        let model = HackModel(agent)
        model.busy = true
        model.phoneCode = code
        model.asking = .now + Timing.approval
        return model
    }

    static func approvedNow(_ agent: Agent) -> HackModel {
        let model = HackModel(agent)
        model.busy = true
        model.granted = "PHONE APPROVED"
        return model
    }

    static func filling(_ agent: Agent, _ part: Double) -> HackModel {
        let model = HackModel(agent)
        model.busy = true
        model.fillStart = .now - Timing.hold * part
        return model
    }

    static func faceId(_ agent: Agent) -> HackModel {
        let model = HackModel(agent)
        model.busy = true
        return model
    }
}
#endif
