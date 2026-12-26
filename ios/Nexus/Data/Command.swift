import Foundation

/// Un envoi précis d'une commande, identifié par son request_id.
struct Command {
    let requestId: String
    let cmdId: String
    let agentId: String
    let parameters: Json
    /// « waiting », « running », « done » ou « failed ».
    let status: String
    let errorCode: String?
    let errorMessage: String?
    /// En millisecondes ; 0 si inconnu.
    let createdAt: Int
    let finishedAt: Int
    /// Seulement lu avec Api.command(_:) : les listes ne le donnent pas.
    let result: Any?
    /// Le résultat était temporaire (capture d'écran) et a déjà été effacé.
    let resultExpired: Bool
    /// La fin de ce que SHELL a déjà écrit, pendant qu'il tourne : { stdout, stderr }.
    let output: Json?
    /// Le rang des clés dans la réponse ; vide si la commande vient d'une liste.
    let order: [String: Int]

    init(_ json: Json, order: [String: Int] = [:]) {
        requestId = json.text("request_id") ?? ""
        cmdId = json.text("cmd_id") ?? ""
        agentId = json.text("agent_id") ?? ""
        parameters = json.object("parameters") ?? [:]
        status = json.text("status") ?? "waiting"
        errorCode = json.object("error")?.text("code")
        errorMessage = json.object("error")?.text("message")
        createdAt = json.int("created_at") ?? 0
        finishedAt = json.int("finished_at") ?? 0
        result = json["result"] is NSNull ? nil : json["result"]
        resultExpired = json.bool("result_expired") ?? false
        output = json.object("output")
        self.order = order
    }

    var isFailed: Bool { status == "failed" }
    /// Arrêtée par ABORT : un échec pour le serveur, pas pour celui qui l'a demandé.
    var isAborted: Bool { isFailed && errorCode == "ABORTED" }
    var isFinished: Bool { isFailed || status == "done" }
    /// Durée totale en millisecondes, ou 0 si la commande n'est pas finie.
    var took: Int { finishedAt > 0 && createdAt > 0 ? finishedAt - createdAt : 0 }
    var object: Json? { result as? Json }

    /// Les clés d'un objet du résultat, dans l'ordre du PC.
    func keys(_ json: Json) -> [String] {
        json.keys.sorted { (order[$0] ?? .max, $0) < (order[$1] ?? .max, $1) }
    }
}
