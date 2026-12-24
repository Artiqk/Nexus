import Foundation

/// Un objet JSON, tel que le serveur l'envoie. Une valeur absente ou d'un autre type vaut nil.
typealias Json = [String: Any]

extension [String: Any] {
    func text(_ key: String) -> String? { self[key] as? String }
    func int(_ key: String) -> Int? { (self[key] as? NSNumber)?.intValue }
    func bool(_ key: String) -> Bool? { self[key] as? Bool }
    func object(_ key: String) -> Json? { self[key] as? Json }
    func list(_ key: String) -> [Json] { self[key] as? [Json] ?? [] }
}
