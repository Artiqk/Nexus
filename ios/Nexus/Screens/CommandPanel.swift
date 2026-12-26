import SwiftUI

/// Le volet d'une commande : ce qui est parti, où elle en est, puis son résultat (ui/CommandSheet.java).
struct CommandPanel: View {
    private static let argument = 40

    let command: Command
    let agent: Agent
    @State private var terminal = TerminalText()
    /// La commande finie, avec son résultat.
    @State private var finished: Command?
    @State private var shot: Shot?
    @State private var problem: String?

    /// Ouvre le volet sur une commande déjà envoyée, et la suit si elle n'est pas finie.
    static func show(_ command: Command, _ agent: Agent) {
        let catalogue = Session.shared.catalogue
        let icon = catalogue?.icon(command.cmdId) ?? "info_circled"
        Router.shared.panel = Panel(icon: icon, title: catalogue?.label(command.cmdId) ?? command.cmdId, content: AnyView(CommandPanel(command: command, agent: agent).id(command.requestId)))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Terminal(text: terminal)
            if let problem { Text(problem).font(Typeface.text(Typeface.sp(15)).font).foregroundStyle(Palette.alerteTexte) }
            if let finished, !finished.isFailed { ResultView(command: finished, shot: shot) }
        }
        .task { await follow() }
    }

    private func say(_ status: String, _ color: Color = Palette.brume) {
        terminal.set([("> " + command.cmdId + Self.describe(command) + "  @" + agent.name, Palette.craie), (status, color)])
    }

    private func follow() async {
        if command.isFinished { summary(command) } else { say("  loading " + String(command.requestId.prefix(8)) + "…") }
        // Le résultat se construit une fois le volet monté : une longue liste retarderait l'animation
        if !calm { try? await Task.sleep(for: .seconds(Timing.slide + 0.02)) }
        // Une liste de commandes ne donne pas les résultats : on relit celle-ci
        if command.isFinished, command.isFailed || !command.order.isEmpty { return await end(command) }
        guard let api = Session.shared.api else { return }
        let timeout = Session.shared.catalogue?.command(command.cmdId)?.timeout ?? Catalogue.Command.defaultTimeout
        var patience = Patience(timeout)
        while !Task.isCancelled {
            var pause = Timing.poll
            let late = patience.isOver()
            do {
                let now = try await api.command(command.requestId)
                if now.isFinished { return await end(now) }
                if late {
                    problem = "The server has not concluded yet. Check Logs in a moment."
                    return say("  no final answer yet · " + now.status)
                }
                let elapsed = max(0, Date.now.timeIntervalSince1970 - Double(now.createdAt) / 1000)
                say("  \(now.requestId.prefix(8)) · \(now.status) · " + Format.tenths(elapsed))
            } catch let error as ApiError {
                if Router.shared.handleRevoked(error) { return }
                if late || error.isLocked || error.code == "COMMAND_NOT_FOUND" {
                    problem = error.message
                    return say("  lost · " + error.code, Palette.alerteTexte)
                }
                pause = Timing.pollRetry
                say("  connection lost, retrying… (" + error.code + ")")
            } catch { return }
            try? await Task.sleep(for: .seconds(pause))
        }
    }

    private func end(_ command: Command) async {
        summary(command)
        if let json = command.object { shot = await Shot.read(json) }
        problem = command.isFailed ? command.errorMessage : nil
        finished = command
    }

    /// « done · 143 ms · 21:52:10 · 2 h ago »
    private func summary(_ command: Command) {
        let at = command.finishedAt > 0 ? command.finishedAt : command.createdAt
        let facts = [command.isAborted ? "ABORTED" : command.isFailed ? "FAILED · " + (command.errorCode ?? "?") : "done", command.took > 0 ? Format.duration(command.took) : nil,
                     at > 0 ? Format.time(at) + " · " + Format.ago(at) : nil]
        say("  " + facts.compactMap { $0 }.joined(separator: " · "), command.isFailed && !command.isAborted ? Palette.alerteTexte : Palette.craie)
    }

    /// « --host 1.1.1.1 ». Un paramètre privé (le texte de CLIPBOARD) n'est montré que par sa longueur.
    static func describe(_ command: Command) -> String {
        let def = Session.shared.catalogue?.command(command.cmdId)
        return command.keys(command.parameters).map { key in
            var value = ResultView.scalar(command.parameters[key])
            if def?.parameters.first(where: { $0.name == key })?.secret == true { value = Format.plural(value.count, "character") }
            if value.count > argument { value = String(value.prefix(argument - 1)) + "…" }
            return " --\(key) " + (value.contains(" ") ? "\"\(value)\"" : value)
        }.joined()
    }
}

/// N'importe quel résultat : les images en image, les listes d'objets en tableau, le reste en
/// fiche. Une nouvelle commande s'affiche donc sans rien changer ici ; ajouter ses champs à labels
/// leur donne un nom lisible.
struct ResultView: View {
    let command: Command
    /// L'image du résultat, déjà lue.
    let shot: Shot?

    private static let labels = [
        "reply": "Reply", "host": "Host", "sent": "Sent", "received": "Received", "average_ms": "Average (ms)", "hops": "Hops", "hop": "#",
        "address": "Address", "ms": "ms", "open": "Open ports", "port": "Port", "protocol": "Protocol", "process": "Process", "service": "Service",
        "interface": "Interface", "ipv4": "IPv4", "gateway": "Gateway", "dns": "DNS", "hostname": "Hostname", "os": "System", "cpu": "Processor",
        "memory_gb": "Memory (GB)", "memory_used_percent": "Memory used (%)", "user": "User", "locked": "Locked", "idle_seconds": "Idle (s)",
        "muted": "Muted", "volume": "Volume", "text": "Message", "app_id": "Application", "screens": "Screens", "width": "Width (px)", "height": "Height (px)",
    ]

    static func label(_ key: String) -> String { labels[key] ?? key.replacingOccurrences(of: "_", with: " ") }

    static func scalar(_ value: Any?) -> String {
        guard let value, !(value is NSNull) else { return "none" }
        if let text = value as? String { return text }
        if let number = value as? NSNumber {
            // Un booléen JSON est aussi un NSNumber
            return CFGetTypeID(number) == CFBooleanGetTypeID() ? number.boolValue ? "yes" : "no" : number.stringValue
        }
        return (try? JSONSerialization.data(withJSONObject: value, options: .withoutEscapingSlashes)).map { String(decoding: $0, as: UTF8.self) } ?? "\(value)"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if command.resultExpired { text("This result was temporary (kept 5 minutes in the server's memory) and has been erased.", Palette.brume) }
            else if let json = command.object { object(json) }
            else if let result = command.result { mono(Self.scalar(result), 13) }
            else { text("Done, no data returned.", Palette.craie) }
        }
    }

    @ViewBuilder
    private func object(_ json: Json) -> some View {
        let keys = command.keys(json).filter { !["simulated", "mime", "data"].contains($0) }
        let lists = keys.filter { json[$0] is [Json] }
        let values = keys.filter { !lists.contains($0) }
        if let shot {
            ShotThumbnail(shot: shot).padding(.bottom, 12)
        }
        if !values.isEmpty {
            Grid(alignment: .topLeading, horizontalSpacing: 18, verticalSpacing: 4) {
                ForEach(values, id: \.self) { key in
                    GridRow {
                        text(Self.label(key), Palette.brume)
                        mono(Self.scalar(json[key]), 14)
                    }
                }
            }
            .padding(.vertical, 2)
        }
        ForEach(lists, id: \.self) { key in
            Text(Self.label(key)).font(Typeface.bold(Typeface.sp(16)).font).foregroundStyle(Palette.craie).padding(.top, 14).padding(.bottom, 4)
            table(json.list(key))
        }
        if json.bool("simulated") == true {
            Text("Simulator response: nothing was run on a real PC.").font(Typeface.text(Typeface.sp(14)).font).foregroundStyle(Palette.brume).padding(.top, 12)
        }
        if let shot {
            ActionButton(label: "Save", kind: .link) { Task { if await Downloads.toPhotos(shot.data) { Router.shared.notify("Saved in Photos.") } } }
                .padding(.top, 18)
        }
    }

    @ViewBuilder
    private func table(_ rows: [Json]) -> some View {
        if rows.isEmpty { text("None", Palette.brume) } else {
            let keys = command.keys(rows.reduce(into: Json()) { $0.merge($1) { first, _ in first } })
            ScrollView(.horizontal) {
                Grid(alignment: .topLeading, horizontalSpacing: 18, verticalSpacing: 4) {
                    GridRow {
                        ForEach(keys, id: \.self) { Text(Self.label($0)).font(Typeface.text(Typeface.sp(14)).font).foregroundStyle(Palette.brume) }
                    }
                    ForEach(rows.indices, id: \.self) { i in
                        GridRow {
                            ForEach(keys, id: \.self) { key in mono(Self.scalar(rows[i][key]), 13).fixedSize() }
                        }
                    }
                }
                .padding(.vertical, 2)
            }
            .scrollIndicators(.hidden)
        }
    }

    private func text(_ text: String, _ color: Color) -> some View {
        Text(text).font(Typeface.text(Typeface.sp(15)).font).foregroundStyle(color)
    }

    private func mono(_ text: String, _ size: CGFloat) -> some View {
        Text(verbatim: text).font(Typeface.mono(Typeface.sp(size)).font).foregroundStyle(Palette.craie).textSelection(.enabled)
    }
}
