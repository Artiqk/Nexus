import Foundation

/// Le code d'appairage : huit lettres ou chiffres, écrits « K7QF-2M9X ».
enum PairingCode {
    private static let length = 8
    private static let half = 4

    /// Les seuls caractères du code, en majuscules, sans le tiret ni rien d'autre.
    static func clean(_ typed: String) -> String {
        String(typed.uppercased().filter { $0.isASCII && ($0.isLetter || $0.isNumber) }.prefix(length))
    }

    /// Le tiret vient seul après la quatrième lettre ; deleting : il part avec elle, sans bloquer l'effacement.
    static func format(_ clean: String, deleting: Bool) -> String {
        if clean.count < half || (clean.count == half && deleting) { return clean }
        return clean.prefix(half) + "-" + clean.dropFirst(half)
    }

    static func isComplete(_ clean: String) -> Bool { clean.count == length }
}
