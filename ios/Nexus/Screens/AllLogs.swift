import SwiftUI

/// L'onglet LOGS de la carte : les 50 dernières commandes de ce téléphone, vers tous les PC ou vers
/// celui choisi sur le rail, relues tant qu'on les regarde.
struct AllLogs: View {
    /// Les listes lues, par PC ; « » pour tous.
    @State private var lists: [String: [Command]] = [:]
    /// Le PC choisi ; « » pour tous.
    @State private var picked = ""
    @State private var problem: String?
    @Environment(\.front) private var front
    @Environment(\.layout) private var layout

    private var agents: [Agent] { Session.shared.agents }
    /// Un PC jamais lu montre déjà ses lignes de la liste commune.
    private var commands: [Command]? { lists[picked] ?? lists[""]?.filter { $0.agentId == picked } }

    var body: some View {
        VStack(spacing: 0) {
            if agents.count > 1 { rail }
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    VStack(alignment: .leading, spacing: 0) {
                        if let commands, !commands.isEmpty {
                            ForEach(commands, id: \.requestId) { command in
                                LogLine(command: command, showsAgent: picked.isEmpty) {
                                    CommandPanel.show(command, agents.first { $0.id == command.agentId } ?? Agent(["device_id": command.agentId]))
                                }
                            }
                        } else {
                            Text(verbatim: commands != nil ? "  no command sent from this phone yet" : problem.map { "> cannot read the logs\n> " + $0 } ?? "  loading…")
                                .font(Typeface.mono(Typeface.sp(13)).font)
                                .foregroundStyle(commands == nil && problem != nil ? Palette.alerteTexte : Palette.brume)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    Text("The last 50 commands sent from this phone\(picked.isEmpty ? "" : " to this PC"). Tap one to see its result.").font(Typeface.text(Typeface.sp(14)).font).foregroundStyle(Palette.brume).padding(.horizontal, 6)
                }
                .padding(EdgeInsets(top: 6, leading: 4, bottom: 12, trailing: 4))
            }
            // Chaque liste commence en haut
            .id(picked)
            .modifier(Framed())
        }
        .task(id: front ? picked : nil) {
            while front, !Task.isCancelled {
                await load(picked)
                try? await Task.sleep(for: .seconds(Timing.logsRefresh))
            }
        }
        .onChange(of: agents.map(\.id)) { if !agents.contains(where: { $0.id == picked }) { picked = "" } }
    }

    /// ALL, puis un choix par PC. Il défile de côté quand les noms ne tiennent plus.
    private var rail: some View {
        let labels = ["ALL"] + agents.map { Format.tagName($0.name) }
        let room = layout.size.width - 40, count = CGFloat(labels.count)
        let widest = labels.map { Typeface.pixel(Typeface.sp(18)).width($0) }.max() ?? 0
        let choice = Binding(get: { (agents.firstIndex { $0.id == picked } ?? -1) + 1 }, set: { picked = $0 == 0 ? "" : agents[$0 - 1].id })
        return ScrollView(.horizontal) {
            RailSwitch(caption: "PC", labels: labels, choice: choice, width: max(room, count * min(140, widest + 12)), showsCaption: false).padding(.horizontal, 20)
        }
        .scrollIndicators(.hidden)
        .scrollBounceBehavior(.basedOnSize, axes: .horizontal)
        .padding(.top, 6)
    }

    private func load(_ agent: String) async {
        do {
            guard let all = try await Session.shared.api?.commands(agent.isEmpty ? "" : "?agent_id=" + agent) else { return }
            // Un serveur d'avant 1.3.0 ignore le PC demandé
            lists[agent] = agent.isEmpty ? all : all.filter { $0.agentId == agent }
        } catch let error as ApiError {
            if !Router.shared.handleRevoked(error) { problem = error.message }
        } catch {}
    }
}

/// Une ligne de log : heure, état, icône, commande, durée ; le code d'un échec en dessous.
struct LogLine: View {
    let command: Command
    /// Sur la carte, où les logs de tous les PC se suivent : le PC visé, sous la commande.
    var showsAgent = false
    let action: () -> Void

    var body: some View {
        let mono = Typeface.mono(Typeface.sp(12))
        let time = Format.time(command.createdAt)
        let catalogue = Session.shared.catalogue
        // Arrêtée exprès : pas de rouge
        let failed = command.isFailed && !command.isAborted
        Button(action: action) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 8) {
                    Text(time).foregroundStyle(Palette.brume)
                    Text(word)
                        .bold()
                        .foregroundStyle(failed ? Palette.noir : command.isFinished ? Palette.brume : Palette.craie)
                        .padding(.horizontal, 3)
                        .background(failed ? Palette.alerte : .clear)
                    PixelIcon(name: catalogue?.icon(command.cmdId) ?? "info_circled", size: 16)
                    Text(catalogue?.label(command.cmdId) ?? command.cmdId)
                        .font(Typeface.text(Typeface.sp(15)).font)
                        .foregroundStyle(Palette.craie)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text(command.took > 0 ? Format.duration(command.took) : "…").foregroundStyle(Palette.brume)
                }
                if !detail.isEmpty {
                    // Aligné sous le nom de la commande
                    Text(verbatim: detail).foregroundStyle(failed ? Palette.alerteTexte : Palette.brume).padding(.leading, mono.width(time) + mono.width("WAIT") + 6 + 16 + 3 * 8)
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

    private var detail: String {
        let agent = showsAgent ? "@" + (Session.shared.agents.first { $0.id == command.agentId }?.name ?? command.agentId) : ""
        return [agent, command.isFailed ? command.errorCode ?? "" : ""].filter { !$0.isEmpty }.joined(separator: "  ")
    }

    /// Quatre lettres, pour garder les colonnes alignées.
    private var word: String {
        command.isAborted ? "STOP" : ["waiting": "WAIT", "running": "RUN ", "done": "DONE", "failed": "FAIL"][command.status] ?? command.status.uppercased()
    }

    private struct Row: ButtonStyle {
        func makeBody(configuration: Configuration) -> some View {
            configuration.label.background { if configuration.isPressed { CoinShape(step: 2).fill(Palette.graphite) } }
        }
    }
}
