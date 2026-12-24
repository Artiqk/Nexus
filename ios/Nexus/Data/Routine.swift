import Foundation

/// Une suite de commandes d'un PC. Le serveur la garde (GET /api/v1/routines), le téléphone la joue
/// étape par étape (data/Routine.java sur Android).
struct Routine: Identifiable {
    static let path = "/api/v1/routines"
    static let nameMax = 24
    static let stepsMax = 12

    /// Une étape : la commande, ses paramètres, et le texte montré à côté (« Speakers »).
    struct Step: Identifiable {
        static let noteMax = 40

        /// Pour l'écran seulement : une étape déplacée reste la même.
        let id = UUID()
        let cmdId: String
        let parameters: [String: String]
        let note: String

        init(cmdId: String, parameters: [String: String] = [:], note: String = "") {
            self.cmdId = cmdId
            self.parameters = parameters
            self.note = String(note.prefix(Self.noteMax))
        }

        init(_ json: Json) {
            self.init(cmdId: json.text("cmd_id") ?? "", parameters: (json.object("parameters") ?? [:]).mapValues { "\($0)" }, note: json.text("note") ?? "")
        }

        var json: Json {
            var json: Json = ["cmd_id": cmdId, "parameters": parameters]
            if !note.isEmpty { json["note"] = note }
            return json
        }

        /// Le texte à droite de l'étape : sa note, sinon la valeur de son paramètre.
        var value: String { note.isEmpty ? parameters.values.first ?? "" : note }
    }

    /// 0 : pas encore enregistrée.
    let id: Int
    let agentId: String
    var name = ""
    var steps: [Step] = []
    var stopOnFailure = true
    var waitBetween = false

    init(agentId: String) {
        id = 0
        self.agentId = agentId
    }

    init(_ json: Json) {
        id = json.int("id") ?? 0
        agentId = json.text("agent_id") ?? ""
        name = json.text("name") ?? ""
        steps = json.list("steps").map(Step.init)
        stopOnFailure = json.bool("stop_on_failure") ?? true
        waitBetween = json.bool("wait_between") ?? false
    }

    /// Ce qu'on envoie au serveur pour la créer ou la remplacer.
    var json: Json {
        var json: Json = ["agent_id": agentId, "name": name, "steps": steps.map(\.json), "stop_on_failure": stopOnFailure, "wait_between": waitBetween]
        if id > 0 { json["id"] = id }
        return json
    }

    /// Ce que la routine fait, pour voir si elle a changé ailleurs. Les paramètres y sont rangés et
    /// nettoyés comme le serveur les garde ; les notes n'y sont pas, elles ne font rien.
    var fingerprint: String {
        var all: [Any] = [agentId, name.trimmingCharacters(in: .whitespacesAndNewlines), stopOnFailure, waitBetween]
        for step in steps {
            all.append(step.cmdId)
            all.append(step.parameters.mapValues { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.value.isEmpty })
        }
        let data = try? JSONSerialization.data(withJSONObject: all, options: .sortedKeys)
        return data.map { String(decoding: $0, as: UTF8.self) } ?? ""
    }

    /// Vraie si une étape se lance en maintenant.
    @MainActor var isHeld: Bool { steps.contains { Session.shared.catalogue?.command($0.cmdId)?.isHeld == true } }
}
