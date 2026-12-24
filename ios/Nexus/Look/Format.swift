import Foundation

/// Dates et nombres, dans la même forme que le tableau de bord.
enum Format {

    /// « 12 min ago », « 2 h ago », « 3 days ago » : une seule unité, arrondie vers le bas.
    static func agoRounded(_ at: Int?, now: Date = .now) -> String {
        guard let at, at > 0 else { return "never" }
        let s = max(0, Int(now.timeIntervalSince1970) - at / 1000)
        if s < 60 { return "just now" }
        if s < 3600 { return "\(s / 60) min ago" }
        if s < 86_400 { return "\(s / 3600) h ago" }
        let days = s / 86_400
        return "\(days) \(days == 1 ? "day" : "days") ago"
    }

    static func latency(_ ms: Int) -> String { ms < 1 ? "< 1 ms" : "\(ms) ms" }

    /// « online · 12 ms », ou « offline · seen 5 min ago ».
    static func status(_ agent: Agent) -> String {
        if !agent.isOnline { return "offline · seen " + agoRounded(agent.lastSeen) }
        return agent.latencyMs.map { "online · " + latency($0) } ?? "online"
    }

    /// « 00:01:12.4 » : heures, minutes, secondes et dixièmes.
    static func clock(_ seconds: TimeInterval) -> String {
        let tenths = Int(max(0, seconds) * 10)
        let s = tenths / 10
        return String(format: "%02d:%02d:%02d.%d", s / 3600, s / 60 % 60, s % 60, tenths % 10)
    }

    /// « Desktop PC » devient « DESKTOP_PC », comme les étiquettes des commandes.
    static func tagName(_ name: String) -> String {
        name.uppercased().split(whereSeparator: \.isWhitespace).joined(separator: "_")
    }
}
