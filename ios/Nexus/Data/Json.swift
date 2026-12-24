import Foundation

/// Un objet JSON, tel que le serveur l'envoie. Une valeur absente ou d'un autre type vaut nil.
typealias Json = [String: Any]

extension [String: Any] {
    func text(_ key: String) -> String? { self[key] as? String }
    func int(_ key: String) -> Int? { (self[key] as? NSNumber)?.intValue }
    func double(_ key: String) -> Double? { (self[key] as? NSNumber)?.doubleValue }
    func bool(_ key: String) -> Bool? { self[key] as? Bool }
    func object(_ key: String) -> Json? { self[key] as? Json }
    func list(_ key: String) -> [Json] { self[key] as? [Json] ?? [] }
}

/// Le rang de chaque clé dans le texte reçu. JSONSerialization mélange les clés ; les fiches et
/// les tableaux de résultats les montrent dans l'ordre du PC, comme sur Android.
func keyOrder(_ data: Data) -> [String: Int] {
    var order: [String: Int] = [:]
    let bytes = [UInt8](data)
    let quote = UInt8(ascii: "\""), backslash = UInt8(ascii: "\\"), colon = UInt8(ascii: ":")
    var at = 0
    while at < bytes.count {
        guard bytes[at] == quote else { at += 1; continue }
        let start = at + 1
        at = start
        while at < bytes.count, bytes[at] != quote { at += bytes[at] == backslash ? 2 : 1 }
        let end = min(at, bytes.count)
        at = end + 1
        // Entre guillemets et suivi de « : », c'est une clé ; sinon, une valeur
        while at < bytes.count, bytes[at] == 0x20 || bytes[at] == 0x0A || bytes[at] == 0x0D || bytes[at] == 0x09 { at += 1 }
        guard at < bytes.count, bytes[at] == colon else { continue }
        let key = String(decoding: bytes[start..<end], as: UTF8.self)
        if order[key] == nil { order[key] = order.count }
    }
    return order
}
