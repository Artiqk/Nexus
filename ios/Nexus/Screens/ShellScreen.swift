import SwiftUI

/// La session SHELL d'un PC : son dossier et ses commandes. Elle vit tant que l'app tourne, et une
/// commande finit même si on a quitté la console.
@MainActor @Observable
final class ShellSession {

    /// Une commande passée et sa réponse.
    struct Entry: Identifiable {
        let id = UUID()
        let command: String
        /// Le dossier où elle a été lancée.
        let cwd: String
        var out = ""
        var err = ""
        /// nil : pas de code (échec avant le PC, ou en cours).
        var exit: Int?
        var seconds = 0.0
        var aborted = false

        var isPending: Bool { exit == nil && err.isEmpty && !aborted }
    }

    private static var sessions: [String: ShellSession] = [:]

    static func of(_ agent: Agent) -> ShellSession {
        if let known = sessions[agent.id] { return known }
        let new = ShellSession()
        sessions[agent.id] = new
        return new
    }

    /// Appairage oublié : plus rien de ce qui a été tapé ne reste.
    static func clear() { sessions = [:] }

    /// Au départ, un dossier qui n'existe pas : l'agent prend celui de l'utilisateur.
    private(set) var cwd = "~"
    private(set) var entries: [Entry] = []
    private(set) var running = false
    /// La commande en cours, une fois acceptée et passé 1 s : ce que le bouton rouge arrête.
    private(set) var stoppable: String?

    /// Comme Ctrl+C. La commande finit ensuite d'elle-même, arrêtée ou non.
    func stop(on agent: Agent) {
        guard let id = stoppable, let api = Session.shared.api else { return }
        stoppable = nil
        Task {
            do { try await api.abort(id) } catch let error as ApiError {
                if !Router.shared.handle(error, agent) { Router.shared.notify(error.message) }
                if running { stoppable = id }
            } catch {}
        }
    }

    func run(_ command: String, on agent: Agent) {
        guard !command.isEmpty, !running else { return }
        running = true
        let entry = Entry(command: command, cwd: cwd)
        entries.append(entry)
        Task {
            var answer = entry
            do {
                let done = try await Runner.run(agentId: agent.id, cmdId: CommandIds.shell, parameters: ["command": command, "cwd": cwd], onSent: { id in
                    guard agent.canAbort else { return }
                    Task {
                        try? await Task.sleep(for: .seconds(Timing.loaderAfter))
                        if running, entries.last?.id == entry.id { stoppable = id }
                    }
                })
                if done.isAborted {
                    answer.aborted = true
                    answer.seconds = Double(done.took) / 1000
                } else if !done.isFailed, let result = done.object {
                    answer.out = Self.cut(result.text("stdout") ?? "")
                    answer.err = Self.cut(result.text("stderr") ?? "")
                    answer.exit = result.int("exit_code") ?? 0
                    answer.seconds = Double(done.took) / 1000
                    if let next = result.text("cwd"), !next.isEmpty { cwd = next }
                } else {
                    answer.err = [done.errorCode ?? "NO_ANSWER", done.errorMessage].compactMap { $0 }.joined(separator: " · ")
                }
            } catch let error as ApiError {
                _ = Router.shared.handle(error, agent)
                answer.err = error.message
            } catch { answer.err = "no answer" }
            if let at = entries.firstIndex(where: { $0.id == entry.id }) { entries[at] = answer }
            running = false
            stoppable = nil
        }
    }

    /// Les premières lignes, puis « … N more lines » : le texte entier reste dans LOGS, 5 minutes.
    nonisolated static func cut(_ text: String, to most: Int = 200) -> String {
        var lines = text.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "").split(separator: "\n", omittingEmptySubsequences: false)
        while lines.last?.isEmpty == true { lines.removeLast() }
        let shown = lines.prefix(most).joined(separator: "\n")
        return lines.count > most ? shown + "\n… \(lines.count - most) more lines" : shown
    }
}

/// SHELL en mode CONSOLE : l'historique de la session, puis l'invite à la suite, comme dans cmd.exe
/// (ui/ConsoleActivity.java sur Android). Un carré cyan ou rouge donne le code de sortie. Les puces
/// remplissent l'invite, l'hexagone l'envoie.
struct ShellScreen: View {
    let agent: Agent

    private static let chips = ["ipconfig", "tasklist", "systeminfo", "dir"]
    private static let last = "↑ last"
    private static let side: CGFloat = 20
    private static let pad: CGFloat = 14
    private static let foot: CGFloat = 48
    private static let most = 2000

    @State private var line = ""
    @State private var keyboard: CGFloat = 0
    @State private var position = ScrollPosition(edge: .bottom)
    @FocusState private var focused: Bool
    @Environment(\.layout) private var layout

    private var session: ShellSession { .of(agent) }
    private var command: String { line.trimmingCharacters(in: .whitespacesAndNewlines) }
    private var stops: Bool { session.stoppable != nil }
    private var ready: Bool { !session.running && !command.isEmpty }

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: layout.center).equatable()
            VStack(alignment: .leading, spacing: 0) {
                PageHead(agent: agent, cmdId: CommandIds.shell, info: "", closes: true)
                Text(verbatim: "cmd.exe · \(agent.name) · folder kept")
                    .font(Typeface.mono(Typeface.sp(11)).font)
                    .foregroundStyle(Palette.brume)
                    .lineLimit(1)
                    .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 6, trailing: Self.side))
                terminal
                foot
            }
            .padding(.top, layout.insets.top)
            .frame(width: layout.size.width, height: layout.size.height)
        }
        .readsKeyboard($keyboard)
        .plainTyping()
        .onChange(of: keyboard) { toEnd() }
        .onChange(of: session.entries.count) { toEnd() }
        .onChange(of: session.running) { toEnd() }
    }

    private func toEnd() { position.scrollTo(edge: .bottom) }

    private var terminal: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                ForEach(session.entries) { EntryView(entry: $0) }
                prompt
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(Self.pad)
        }
        .scrollPosition($position)
        .defaultScrollAnchor(.bottom, for: .initialOffset)
        .defaultScrollAnchor(.bottom, for: .sizeChanges)
        .frame(maxHeight: .infinity)
        .background(Veil())
        .contentShape(Rectangle())
        // Un toucher dans le terminal : on écrit au bout de la ligne
        .onTapGesture { if !session.running { focused = true } }
        .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 12, trailing: Self.side))
    }

    /// Pendant qu'une commande tourne, la ligne se cache mais reste là : le clavier ne se ferme pas.
    private var prompt: some View {
        let type = Typeface.mono(Typeface.sp(12))
        let head = session.cwd + "> "
        return HStack(spacing: 0) {
            Text(verbatim: head).foregroundStyle(Palette.cyan).lineLimit(1).truncationMode(.head)
                .frame(width: min(type.width(head) + 1, layout.size.width / 2), alignment: .leading)
            TextField("", text: $line)
                .foregroundStyle(Palette.craie)
                .tint(Palette.craie)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .submitLabel(.go)
                .focused($focused)
                .onChange(of: line) { if line.count > Self.most { line = String(line.prefix(Self.most)) } }
                .onSubmit {
                    send()
                    focused = true
                }
                .accessibilityLabel("Command line")
                .accessibilityIdentifier("shell")
        }
        .font(type.font)
        .opacity(session.running ? 0 : 1)
    }

    private var foot: some View {
        HStack(spacing: 0) {
            ScrollView(.horizontal) {
                HStack(spacing: 6) {
                    ForEach(Self.chips + [Self.last], id: \.self) { name in
                        Button { fill(name == Self.last ? session.entries.last?.command ?? "" : name) } label: {
                            Text(verbatim: name)
                                .font(Typeface.mono(Typeface.sp(12)).font)
                                .foregroundStyle(Palette.craieEnfoncee)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .overlay { Rectangle().strokeBorder(Palette.encreDouce, lineWidth: 1) }
                                .contentShape(Rectangle().inset(by: -8))
                        }
                        .buttonStyle(Still())
                    }
                }
                .padding(.horizontal, Self.pad)
                .frame(height: Self.foot)
            }
            .scrollIndicators(.hidden)
            // Blanc : prêt à envoyer. Rouge : arrêter la commande. Contour gris : ligne vide, ou une commande tourne
            Button { if stops { session.stop(on: agent) } else { send() } } label: {
                ZStack {
                    if stops {
                        HexShape().fill(Palette.alerte)
                        Rectangle().fill(Palette.craie).frame(width: 12, height: 12)
                    } else {
                        if ready { HexShape().fill(Palette.craie) }
                        HexShape().stroke(ready ? Palette.craie : Palette.trait, lineWidth: 1.5)
                        PixelIcon(name: "play", size: 16, tint: ready ? Palette.noir : Palette.trait)
                    }
                }
                .frame(width: 34, height: 34)
                .frame(width: Self.foot, height: Self.foot)
                .contentShape(Rectangle())
            }
            .buttonStyle(Still())
            .disabled(!ready && !stops)
            .accessibilityLabel(stops ? "Stop the command" : "Send")
        }
        .padding(.bottom, keyboard > 0 ? keyboard : layout.insets.bottom)
        .background(Palette.graphite)
    }

    private func fill(_ text: String) {
        line = text
        focused = true
        toEnd()
    }

    private func send() {
        guard ready else { return }
        session.run(command, on: agent)
        line = ""
    }
}

/// Une commande : la ligne tapée, la sortie (grise), les erreurs (rouges), le code de sortie.
private struct EntryView: View {
    let entry: ShellSession.Entry

    var body: some View {
        let small = Typeface.mono(Typeface.sp(11)).font
        let ok = entry.exit == 0
        VStack(alignment: .leading, spacing: 0) {
            Text("\(Text(verbatim: entry.cwd + ">").foregroundStyle(Palette.cyan)) \(Text(verbatim: entry.command).foregroundStyle(Palette.craie))").font(Typeface.mono(Typeface.sp(12)).font)
            if entry.isPending { Text("running…").foregroundStyle(Palette.brume) }
            if !entry.out.isEmpty { Text(verbatim: entry.out).foregroundStyle(Palette.brume) }
            if !entry.err.isEmpty { Text(verbatim: entry.err).foregroundStyle(Palette.alerteTexte) }
            if !entry.isPending {
                HStack(spacing: 6) {
                    Rectangle().fill(entry.aborted ? Palette.brume : ok ? Palette.cyan : Palette.alerte).frame(width: 10, height: 10)
                    Text(entry.aborted ? "aborted · " + Format.tenths(entry.seconds) : entry.exit.map { "exit \($0) · " + Format.tenths(entry.seconds) } ?? "failed")
                        .foregroundStyle(entry.aborted ? Palette.brume : ok ? Palette.cyan : Palette.alerteTexte)
                }
                .padding(.top, 4)
            }
        }
        .font(small)
        .accessibilityElement(children: .combine)
    }
}
