import CryptoKit
import Foundation

/// La discussion SEC_CHAT avec un PC. Elle vit tant que l'app tourne, même si on a quitté sa page : la
/// ligne reste ouverte jusqu'à ce qu'un des deux la coupe. Les messages ne sont qu'en mémoire.
@MainActor @Observable
final class CipherSession {

    struct Message: Identifiable {
        let id = UUID()
        let text: String
        let mine: Bool
        let at = Date.now
        /// Le PC l'a reçu.
        var arrived = true
    }

    enum State: Equatable {
        case idle, opening, open, cut
        case failed(String)
        /// Le PC n'a plus la clé retenue ; la nouvelle attend d'être acceptée.
        case keyChanged(String)
    }

    private static var sessions: [String: CipherSession] = [:]

    static func of(_ agent: Agent) -> CipherSession {
        if let known = sessions[agent.id] { return known }
        let new = CipherSession(agent)
        sessions[agent.id] = new
        return new
    }

    /// Appairage oublié : plus rien ne reste.
    static func clear() {
        sessions.values.forEach { $0.end() }
        sessions = [:]
    }

    private(set) var state = State.idle
    private(set) var messages: [Message] = []
    private(set) var opened = Date.now
    /// La ligne coupée : combien de temps elle a duré, et combien de messages.
    private(set) var lasted = 0.0
    private(set) var count = 0
    /// Arrivés pendant que la page n'était pas à l'écran.
    private(set) var unread = 0
    @ObservationIgnored var visible = false { didSet { if visible, unread > 0 { unread = 0 } } }

    @ObservationIgnored private let agent: Agent
    @ObservationIgnored private var line: CipherLine?
    @ObservationIgnored private var listening: Task<Void, Never>?
    /// Les messages chiffrés que le PC n'a pas encore reçus, dans l'ordre.
    @ObservationIgnored private var outgoing: [(id: UUID, n: Int, sealed: String)] = []
    @ObservationIgnored private var sending = false
    /// L'ouverture en cours. Une réponse d'une autre, abandonnée, ne compte plus.
    @ObservationIgnored private var attempt = UUID()

    private init(_ agent: Agent) { self.agent = agent }

    var isOpen: Bool { state == .open }

    /// Le nom sur les messages : « Antoine's iPhone » donne Antoine.
    static func firstName(_ phone: String) -> String {
        let name = phone.prefix { $0 != "'" && $0 != "’" }
        return name.isEmpty ? phone : String(name)
    }

    /// Ouvre une ligne, sauf si une l'est déjà ou si une nouvelle clé attend d'être acceptée.
    func start() {
        switch state {
        case .idle, .cut, .failed: open()
        case .opening, .open, .keyChanged: break
        }
    }

    /// La nouvelle clé du PC est la bonne : elle remplace l'ancienne, et la ligne s'ouvre.
    func trust() {
        guard case .keyChanged(let key) = state else { return }
        do { try PcKeys.keep(agent.id, key) } catch { return state = .failed(error.localizedDescription) }
        open()
    }

    /// Page quittée avant la réponse du PC : la ligne ne doit pas s'ouvrir toute seule après.
    func abandon() {
        guard state == .opening else { return }
        attempt = UUID()
        state = .idle
    }

    private func open() {
        let attempt = UUID()
        self.attempt = attempt
        state = .opening
        messages = []
        listening = Task {
            do {
                let mine = P256.KeyAgreement.PrivateKey()
                let phoneKey = try CommandKey.publicKey()
                let answer = try await run(CommandIds.cipher, ["offer": CipherLine.offer(mine)])
                let line = try CipherLine(mine: mine, agentId: agent.id, phoneKey: phoneKey, answer: answer)
                guard self.attempt == attempt else { return hangUp(line) }
                let known = try PcKeys.known(agent.id)
                if let known, known != line.pcKey {
                    state = .keyChanged(line.pcKey)
                    hangUp(line)
                    return
                }
                if known == nil { try PcKeys.keep(agent.id, line.pcKey) }
                self.line = line
                opened = .now
                state = .open
                await listen()
            } catch _ where self.attempt != attempt {
                return
            } catch is CancellationError {
                if state == .opening { state = .idle }
            } catch let error as Runner.Refusal {
                state = .failed(error.why)
            } catch let error as ApiError {
                state = .failed(error.message)
                _ = Router.shared.handle(error, agent)
            } catch is CipherLine.Broken {
                state = .failed("the PC did not prove who it is")
            } catch {
                state = .failed(error.localizedDescription)
            }
        }
    }

    /// Attend ce que le PC écrit. Une coupure du réseau se rattrape : le PC garde ce qu'on n'a pas reçu.
    private func listen() async {
        var last = Date.now
        while !Task.isCancelled, let line {
            do {
                let answer = try await run(CommandIds.cipherWait, ["chat": line.chat, "after": String(line.received)])
                guard !Task.isCancelled, isOpen else { return }
                last = .now
                for message in answer.list("messages") {
                    guard let n = message.int("n"), let sealed = message.text("sealed") else { throw CipherLine.Broken() }
                    if let text = try self.line?.open(n, sealed) { receive(text) }
                }
                if answer.bool("closed") == true { return cut() }
            } catch is CancellationError {
                return
            } catch {
                guard !Task.isCancelled, isOpen else { return }
                if isOver(error) || Date.now.timeIntervalSince(last) > Timing.cipherLost { return close() }
                try? await Task.sleep(for: .seconds(Timing.cipherRetry))
            }
        }
    }

    /// Vrai si recommencer ne sert à rien : la ligne n'existe plus, ou un message ne se déchiffre pas.
    private func isOver(_ error: Error) -> Bool {
        if let error = error as? Runner.Refusal { return error.code == "CHAT_CLOSED" }
        guard let error = error as? ApiError else { return true }
        if error.isLocked || error.isUnauthorized {
            if visible { _ = Router.shared.handle(error, agent) }
            return true
        }
        return false
    }

    private func receive(_ text: String) {
        messages.append(Message(text: text, mine: false))
        if visible { return Haptics.tick() }
        unread += 1
        Haptics.granted()
    }

    func send(_ text: String) {
        guard isOpen, let next = try? line?.seal(text) else { return }
        let message = Message(text: text, mine: true, arrived: false)
        messages.append(message)
        outgoing.append((message.id, next.n, next.sealed))
        if !sending { Task { await flush() } }
    }

    /// Un message à la fois, dans l'ordre. Renvoyé tel quel après une coupure : le PC ne le montre qu'une fois.
    private func flush() async {
        guard !sending else { return }
        sending = true
        defer { sending = false }
        while let next = outgoing.first, let line, isOpen {
            do {
                _ = try await run(CommandIds.cipherSend, ["chat": line.chat, "n": String(next.n), "sealed": next.sealed])
                guard outgoing.first?.id == next.id else { continue }
                outgoing.removeFirst()
                if let at = messages.firstIndex(where: { $0.id == next.id }) { messages[at].arrived = true }
            } catch is CancellationError {
                return
            } catch {
                guard isOpen, self.line?.chat == line.chat else { continue }
                if isOver(error) { return cut() }
                try? await Task.sleep(for: .seconds(Timing.cipherRetry))
            }
        }
    }

    /// Coupe la ligne, des deux côtés.
    func close() {
        guard isOpen, let line else { return }
        cut()
        hangUp(line)
    }

    /// Dit au PC de fermer. S'il ne l'apprend pas, il coupe seul après 2 minutes.
    private func hangUp(_ line: CipherLine) { Task { _ = try? await run(CommandIds.cipherClose, ["chat": line.chat]) } }

    private func cut() {
        guard isOpen else { return }
        lasted = Date.now.timeIntervalSince(opened)
        count = messages.count
        end()
        state = .cut
    }

    /// Les clés et les messages disparaissent.
    private func end() {
        listening?.cancel()
        line = nil
        outgoing = []
        messages = []
        unread = 0
        state = .idle
    }

    private func run(_ cmdId: String, _ parameters: Json) async throws -> Json {
        let command = try await Runner.run(agentId: agent.id, cmdId: cmdId, parameters: parameters)
        if !command.isFailed, let result = command.object { return result }
        let code = command.errorCode ?? "NO_ANSWER"
        throw Runner.Refusal(code: code, why: [code, command.errorMessage].compactMap { $0 }.joined(separator: " · "))
    }
}
