import Foundation

/// L'ordre des commandes du menu, choisi sur cet iPhone : les cases rangées de chaque catégorie, par
/// son identifiant. Le même pour tous les PC ; une commande absente de ce PC y garde sa place.
typealias CardOrder = [String: [String]]

extension CardOrder {

    /// Les cases dans cet ordre. Celles qu'il ne connaît pas finissent leur catégorie d'origine.
    func sort(_ cards: [Card], _ categories: [Catalogue.Category]) -> [Card] {
        var places: [String: (category: String, at: Int)] = [:]
        for category in categories {
            for (at, id) in (self[category.id] ?? []).enumerated() { places[id] = (category.id, at) }
        }
        return categories.flatMap { category in
            let sorted = cards.filter { places[$0.id]?.category == category.id }.sorted { places[$0.id]!.at < places[$1.id]!.at }
            let others = cards.filter { places[$0.id] == nil && $0.category.id == category.id }
            return (sorted + others).map {
                var card = $0
                card.category = category
                return card
            }
        }
    }

    /// Un menu trié avant l'onglet PRANK a noté ses commandes dans leur ancien onglet : elles le
    /// quittent, sauf celles qu'on avait déjà rangées ailleurs.
    func adoptingPrank() -> CardOrder {
        let left = ["power": ["bsod", "screamer"], "intel": ["message_box", "open_url"]]
        return reduce(into: [:]) { order, tab in order[tab.key] = tab.value.filter { !(left[tab.key] ?? []).contains($0) } }
    }

    /// Range une case dans une catégorie, au rang at parmi celles qui s'y voient (cards, déjà triées).
    func moving(_ id: String, to category: String, at: Int, in cards: [Card]) -> CardOrder {
        var order = mapValues { $0.filter { $0 != id } }
        let seen = cards.filter { $0.category.id == category && $0.id != id }.map(\.id)
        var list = order[category] ?? []
        let missing = seen.filter { !list.contains($0) }
        list += missing
        if at < seen.count {
            list.insert(id, at: list.firstIndex(of: seen[Swift.max(0, at)]) ?? list.endIndex)
        } else {
            list.insert(id, at: seen.last.flatMap { list.firstIndex(of: $0) }.map { $0 + 1 } ?? list.endIndex)
        }
        order[category] = list
        return order
    }
}
