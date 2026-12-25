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

    /// « 42 s », « 3 min », « 2 h 05 min », « 1 d 4 h ».
    static func span(_ s: Int) -> String {
        if s < 60 { return "\(s) s" }
        if s < 3600 { return "\(s / 60) min" }
        if s < 86_400 { return String(format: "%d h %02d min", s / 3600, s / 60 % 60) }
        return "\(s / 86_400) d \(s % 86_400 / 3600) h"
    }

    /// « 3 min ago ». L'horloge du téléphone peut différer un peu de celle du serveur.
    static func ago(_ at: Int, now: Date = .now) -> String {
        let s = max(0, Int(now.timeIntervalSince1970) - at / 1000)
        return s < 5 ? "just now" : span(s) + " ago"
    }

    /// « 143 ms », « 1.5 s ».
    static func duration(_ ms: Int) -> String { ms < 1000 ? "\(ms) ms" : tenths(Double(ms) / 1000) }

    static func tenths(_ seconds: Double) -> String { String(format: "%.1f s", seconds) }

    /// « 05:33:12 » aujourd'hui, « 14/12 05:33 » avant.
    static func time(_ at: Int) -> String {
        let date = Date(timeIntervalSince1970: Double(at) / 1000)
        return formatted(date, Calendar.current.isDateInToday(date) ? "HH:mm:ss" : "dd/MM HH:mm")
    }

    /// « 812 B », « 14 KB », « 3.0 MB » ; « ? » si inconnue.
    static func bytes(_ n: Int) -> String {
        if n < 0 { return "?" }
        if n >= Limits.gb { return String(format: "%.1f GB", Double(n) / Double(Limits.gb)) }
        if n >= Limits.mb { return String(format: "%.1f MB", Double(n) / Double(Limits.mb)) }
        return n >= Limits.kb ? "\(kilo(n)) KB" : "\(n) B"
    }

    /// « 1.9 / 3.0 MB », dans l'unité du total.
    static func progress(_ done: Int, _ total: Int) -> String {
        if total >= Limits.mb { return String(format: "%.1f / %.1f MB", Double(done) / Double(Limits.mb), Double(total) / Double(Limits.mb)) }
        return total >= Limits.kb ? "\(kilo(done)) / \(kilo(total)) KB" : "\(done) / \(max(0, total)) B"
    }

    private static func kilo(_ n: Int) -> Int { Int((Double(n) / Double(Limits.kb)).rounded()) }

    /// « 12 Dec 2026 · 18:42 » ; « ? » si inconnue.
    static func date(_ at: Int) -> String { at <= 0 ? "?" : formatted(Date(timeIntervalSince1970: Double(at) / 1000), "dd MMM yyyy · HH:mm") }

    /// « 21:52 ».
    static func hour(_ date: Date) -> String { formatted(date, "HH:mm") }

    /// « 12 Dec ».
    static func day(_ date: Date) -> String { formatted(date, "d MMM") }

    /// « Mon 09:12 ».
    static func weekday(_ date: Date) -> String { formatted(date, "EEE HH:mm") }

    /// Un par format : en créer un coûte cher, et chaque ligne des journaux en demande.
    private static let formatters = NSCache<NSString, DateFormatter>()

    private static func formatted(_ date: Date, _ format: String) -> String {
        if let known = formatters.object(forKey: format as NSString) { return known.string(from: date) }
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        // Gardé : il suit un changement de fuseau
        formatter.timeZone = .autoupdatingCurrent
        formatter.dateFormat = format
        formatters.setObject(formatter, forKey: format as NSString)
        return formatter.string(from: date)
    }

    /// « 2:14 », ou « 1:05:00 » au-delà d'une heure.
    static func elapsed(_ seconds: Double) -> String {
        let s = Int(max(0, seconds))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
    }

    /// « 29:41 », ou « 1:05:00 » au-delà d'une heure : ce qui reste, arrondi vers le haut.
    static func countdown(_ seconds: Double) -> String {
        let s = Int(max(0, seconds).rounded(.up))
        return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: "%02d:%02d", s / 60, s % 60)
    }

    /// « 1 screen », « 3 screens ».
    static func plural(_ n: Int, _ one: String) -> String { "\(n) \(one)\(n == 1 ? "" : "s")" }

    /// « Realtek(R) Audio » devient « Realtek », « NVIDIA High Definition Audio » « HDMI ».
    static func adapter(_ name: String) -> String {
        let low = name.lowercased()
        if ["nvidia", "hdmi", "display"].contains(where: { low.contains($0) }) { return "HDMI" }
        if low.contains("usb") { return "USB Audio" }
        if low.contains("bluetooth") { return "Bluetooth" }
        let first = name.replacingOccurrences(of: "(R)", with: "").replacingOccurrences(of: "(TM)", with: "").split(separator: " ").first ?? ""
        return String(first.prefix(14))
    }
}
