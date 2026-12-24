import SwiftUI

/// L'onglet LOGS du menu : les dernières commandes de ce téléphone vers ce PC, dans un bloc cadré
/// qui défile. Un toucher en montre le détail.
struct RecentLogs: View {
    let agent: Agent
    let visible: Bool

    private static let shown = 20

    @State private var commands: [Command]?
    @State private var problem: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                if let commands {
                    if commands.isEmpty { note("  no command sent from this phone yet", Palette.brume) }
                    ForEach(commands, id: \.requestId) { command in
                        LogLine(command: command) { CommandPanel.show(command, agent) }
                    }
                } else if let problem {
                    note("> cannot read the logs\n> " + problem, Palette.alerteTexte)
                } else {
                    note("  loading…", Palette.brume)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(6)
        }
        .scrollBounceBehavior(.basedOnSize)
        .overlay { Rectangle().strokeBorder(Palette.acier, lineWidth: 1).allowsHitTesting(false) }
        .padding(EdgeInsets(top: 0, leading: 20, bottom: 16, trailing: 20))
        .task(id: visible) { if visible { await load() } }
    }

    private func note(_ text: String, _ color: Color) -> some View {
        Text(verbatim: text).font(Typeface.mono(Typeface.sp(13)).font).foregroundStyle(color)
    }

    private func load() async {
        do {
            guard let all = try await Session.shared.api?.commands() else { return }
            commands = Array(all.filter { $0.agentId == agent.id }.prefix(Self.shown))
        } catch let error as ApiError {
            if !Router.shared.handleRevoked(error) { problem = error.message }
        } catch {}
    }
}

/// Une ligne de log : heure, état, icône, commande, durée ; le code d'un échec en dessous.
struct LogLine: View {
    let command: Command
    let action: () -> Void

    var body: some View {
        let mono = Typeface.mono(Typeface.sp(12))
        let time = Format.time(command.createdAt)
        let catalogue = Session.shared.catalogue
        Button(action: action) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 8) {
                    Text(time).foregroundStyle(Palette.brume)
                    Text(word)
                        .bold()
                        .foregroundStyle(command.isFailed ? Palette.noir : command.isFinished ? Palette.brume : Palette.craie)
                        .padding(.horizontal, 3)
                        .background(command.isFailed ? Palette.alerte : .clear)
                    PixelIcon(name: catalogue?.icon(command.cmdId) ?? "info_circled", size: 16)
                    Text(catalogue?.label(command.cmdId) ?? command.cmdId)
                        .font(Typeface.text(Typeface.sp(15)).font)
                        .foregroundStyle(Palette.craie)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text(command.took > 0 ? Format.duration(command.took) : "…").foregroundStyle(Palette.brume)
                }
                if command.isFailed, let code = command.errorCode {
                    // Aligné sous le nom de la commande
                    Text(code).foregroundStyle(Palette.alerteTexte).padding(.leading, mono.width(time) + mono.width("WAIT") + 6 + 16 + 3 * 8)
                }
            }
            .font(mono.font)
            .lineLimit(1)
            .padding(.horizontal, 6)
            .padding(.vertical, 5)
            .contentShape(Rectangle())
        }
        .buttonStyle(Row())
    }

    /// Quatre lettres, pour garder les colonnes alignées.
    private var word: String {
        ["waiting": "WAIT", "running": "RUN ", "done": "DONE", "failed": "FAIL"][command.status] ?? command.status.uppercased()
    }

    private struct Row: ButtonStyle {
        func makeBody(configuration: Configuration) -> some View {
            configuration.label.background { if configuration.isPressed { CoinShape(step: 2).fill(Palette.graphite) } }
        }
    }
}
