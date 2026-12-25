import Foundation

/// Les lectures répétées de l'état du PC. Une seule à la fois : sur un serveur lent, elles ne
/// s'empilent pas. Et une réponse partie avant un changement plus récent ne compte plus.
struct Reads {
    private var asked: [String: (at: Date, ticket: Int)] = [:]
    private var open: Set<String> = []
    private var last = 0

    /// Rien en route, et la dernière lecture est assez ancienne.
    func isDue(_ what: String, every: Double, now: Date = .now) -> Bool {
        !open.contains(what) && asked[what].map { now.timeIntervalSince($0.at) >= every } ?? true
    }

    /// Une lecture part ; son numéro sert à isLatest et à end.
    mutating func begin(_ what: String, now: Date = .now) -> Int {
        last += 1
        asked[what] = (now, last)
        open.insert(what)
        return last
    }

    func isLatest(_ what: String, _ ticket: Int) -> Bool { asked[what]?.ticket == ticket }

    mutating func end(_ what: String, _ ticket: Int) { if isLatest(what, ticket) { open.remove(what) } }

    /// L'état vient de changer d'ici : la réponse encore en route est déjà vieille.
    mutating func outdate(_ what: String) {
        let ticket = begin(what)
        end(what, ticket)
    }
}
