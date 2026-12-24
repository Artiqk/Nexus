import SwiftUI

/// PROFILER › \\LOGS : les 7 derniers jours du PC, d'une seule commande event_log.
@MainActor @Observable
final class EventLogModel {

    struct Event: Identifiable {
        let id: Int
        let at: Date
        let kind: String
        let title: String
        /// Ce que Windows en dit, dans l'ordre du PC.
        let details: [Fact]
    }

    struct Day: Identifiable {
        let id: String
        var events: [Event]
    }

    /// Un nom, et les types d'événements qu'il garde (vide : tous).
    static let filters: [(name: String, kinds: Set<String>)] = [
        ("ALL", []), ("BOOT", ["boot", "shutdown"]), ("SLEEP", ["sleep"]), ("CRASH", ["crash"]), ("UPDATE", ["update"]),
    ]

    let agent: Agent
    private(set) var filter = 0
    /// L'événement ouvert.
    private(set) var open: Int?
    private(set) var note: (text: String, alert: Bool) = ("", false)
    /// Les quatre faits du haut ; nil tant que rien n'est lu.
    private(set) var summary: (upSince: Date?, crashes: Int, pending: Bool)?
    private var events: [Event] = []
    private var asked = false

    init(_ agent: Agent) { self.agent = agent }

    func load() {
        guard !asked else { return }
        asked = true
        guard agent.commands.contains(CommandIds.eventLog) else { return note = ("> this PC does not share its event log (update its agent)", true) }
        note = ("> reading the last 7 days of " + agent.name, false)
        Task {
            do {
                let command = try await Runner.answer(agent, CommandIds.eventLog)
                Sfx.success()
                show(command)
            } catch let refusal as Runner.Refusal {
                Sfx.failure()
                note = ("> event log failed\n> " + refusal.why, true)
                // Un échec se relit à la prochaine ouverture de la page
                asked = false
            } catch {}
        }
    }

    func show(_ command: Command) {
        let json = command.object ?? [:]
        events = json.list("events").enumerated().map { i, event in
            let details = event.object("details") ?? [:]
            return Event(id: i, at: Self.date(event.double("at")) ?? .distantPast, kind: event.text("kind") ?? "", title: event.text("title") ?? "",
                         details: command.keys(details).map { Fact(key: $0, value: details[$0].map { "\($0)" } ?? "") })
        }
        summary = (Self.date(json.double("up_since")), json.int("crashes_7d") ?? 0, json.bool("pending_restart") ?? false)
        note = ("", false)
    }

    private static func date(_ ms: Double?) -> Date? { ms.flatMap { $0 > 0 ? Date(timeIntervalSince1970: $0 / 1000) : nil } }

    func choose(filter value: Int) {
        guard value != filter else { return }
        Sfx.send()
        filter = value
        open = nil
    }

    func toggle(_ event: Event) {
        Sfx.send()
        open = open == event.id ? nil : event.id
    }

    /// La chronologie filtrée, groupée par jour.
    var days: [Day] {
        let kinds = Self.filters[filter].kinds
        var days: [Day] = []
        for event in events where kinds.isEmpty || kinds.contains(event.kind) {
            let name = Self.day(event.at)
            if days.last?.id == name { days[days.count - 1].events.append(event) } else { days.append(Day(id: name, events: [event])) }
        }
        return days
    }

    static func day(_ date: Date) -> String {
        if Calendar.current.isDateInToday(date) { return "TODAY" }
        return Calendar.current.isDateInYesterday(date) ? "YESTERDAY" : Format.day(date).uppercased()
    }

    /// Un plantage : combien de fois ce même titre revient sur la semaine.
    func repeats(_ event: Event) -> String? {
        let count = events.count { $0.title == event.title }
        return event.kind == "crash" && count > 1 ? "happened \(count) times this week" : nil
    }
}

struct EventLogView: View {
    let model: EventLogModel

    private static let mono = Typeface.mono(Typeface.sp(13)).font
    private static let small = Typeface.mono(Typeface.sp(12)).font

    var body: some View {
        let days = model.days
        VStack(alignment: .leading, spacing: 0) {
            if let summary = model.summary {
                HStack(spacing: 6) {
                    fact("UP SINCE", summary.upSince.map(Self.upSince) ?? "--", Palette.craie)
                    fact("UPTIME", summary.upSince.map { Format.span(max(0, Int(-$0.timeIntervalSinceNow))) } ?? "--", Palette.craie)
                    fact("CRASHES 7D", "\(summary.crashes)", summary.crashes > 0 ? Palette.alerteTexte : Palette.craie)
                    fact("PENDING", summary.pending ? "restart" : "none", summary.pending ? Palette.cyan : Palette.brume)
                }
            }
            HStack(spacing: 6) { ForEach(EventLogModel.filters.indices, id: \.self) { filter($0) } }.padding(.top, 14)
            let note = model.note.text.isEmpty && days.isEmpty ? "> nothing of this kind in the last 7 days" : model.note.text
            if !note.isEmpty { Text(verbatim: note).font(Self.small).foregroundStyle(model.note.alert ? Palette.alerteTexte : Palette.brume).padding(.top, 16) }
            ForEach(days) { day in
                Text(day.id).font(Typeface.mono(Typeface.sp(11)).font).foregroundStyle(Palette.encreDouce).padding(.top, 16)
                ForEach(day.events) { event in
                    row(event)
                    if model.open == event.id { details(event) }
                }
            }
        }
    }

    private func fact(_ key: String, _ value: String, _ color: Color) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(key).font(Typeface.mono(9).font).foregroundStyle(Palette.brume)
            Text(value).font(Typeface.bold(Typeface.sp(13)).font).foregroundStyle(color)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.7)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(6)
        .overlay { Rectangle().strokeBorder(Palette.trait, lineWidth: 1) }
        .accessibilityElement(children: .combine)
    }

    /// « 09:12 » aujourd'hui, « Mon 09:12 » cette semaine, sinon « 12 Dec ».
    private static func upSince(_ date: Date) -> String {
        if Calendar.current.isDateInToday(date) { return Format.hour(date) }
        return -date.timeIntervalSinceNow < 7 * 86_400 ? Format.weekday(date) : Format.day(date)
    }

    private func filter(_ i: Int) -> some View {
        let on = i == model.filter
        return Button { model.choose(filter: i) } label: {
            Text(EventLogModel.filters[i].name)
                .font(Typeface.pixel(Typeface.sp(11)).font)
                .foregroundStyle(on ? Palette.noir : Palette.craie)
                .lineLimit(1)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 6)
                .background(on ? Palette.craie : .clear)
                .overlay { Rectangle().strokeBorder(Palette.craie, lineWidth: 1) }
                .contentShape(Rectangle().inset(by: -7))
        }
        .buttonStyle(Still())
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private func row(_ event: EventLogModel.Event) -> some View {
        let on = model.open == event.id
        return Button { model.toggle(event) } label: {
            HStack(spacing: 0) {
                Text(Format.hour(event.at)).foregroundStyle(on ? Palette.noir : Palette.craie).frame(width: 52, alignment: .leading)
                Text(event.kind.uppercased()).font(Typeface.pixel(Typeface.sp(12)).font).foregroundStyle(on ? Palette.noir : Self.color(event.kind)).frame(width: 84, alignment: .leading)
                Text(verbatim: event.title).foregroundStyle(on ? Palette.noir : Palette.craie).frame(maxWidth: .infinity, alignment: .leading)
            }
            .font(Self.mono)
            .lineLimit(1)
            .padding(EdgeInsets(top: 7, leading: on ? 7 : 0, bottom: 7, trailing: 7))
            .background(on ? Palette.craie : .clear)
            .contentShape(Rectangle())
        }
        .buttonStyle(Still())
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    /// Ce que Windows en dit : les champs nommés par l'agent, un par ligne.
    private func details(_ event: EventLogModel.Event) -> some View {
        let repeats = model.repeats(event)
        return VStack(alignment: .leading, spacing: 0) {
            ForEach(event.details, id: \.key) { fact in
                HStack(alignment: .top, spacing: 0) {
                    Text(verbatim: fact.key).foregroundStyle(Palette.brume).frame(width: 72, alignment: .leading)
                    Text(verbatim: fact.value).foregroundStyle(Palette.craie).frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            if let repeats { Text(repeats).foregroundStyle(Palette.alerteTexte) }
            if event.details.isEmpty, repeats == nil { Text("no more detail from Windows").foregroundStyle(Palette.brume) }
        }
        .font(Self.small)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(10)
        .overlay { Rectangle().strokeBorder(Palette.craie, lineWidth: 1) }
    }

    private static func color(_ kind: String) -> Color {
        switch kind {
        case "boot": Palette.cyan
        case "crash": Palette.alerteTexte
        case "update": Palette.craie
        default: Palette.brume
        }
    }
}
