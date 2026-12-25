import CryptoKit
import Foundation
import LocalAuthentication

// La puce Secure Enclave fabrique les deux clés et ne les rend jamais : le trousseau ne garde
// qu'un bloc chiffré que seule cette puce sait rouvrir. Le simulateur n'a pas toujours de puce :
// il signe avec une clé ordinaire, pour les tests seulement.
#if targetEnvironment(simulator)
private typealias SigningKey = P256.Signing.PrivateKey
#else
private typealias SigningKey = SecureEnclave.P256.Signing.PrivateKey
#endif

/// La clé du déverrouillage. iOS ne la laisse signer qu'après Face ID ou le code de l'iPhone.
/// Le serveur garde la clé publique (server/docs/PROTOCOLE.md, « Déverrouillage »).
enum UnlockKey {

    private static let name = "unlock-key"

    /// La clé manque : code de l'iPhone retiré, ou app réinstallée sans elle.
    struct Missing: Error {}

    /// Sans code sur l'iPhone, iOS n'a rien à vérifier : ni clé, ni UNLOCK.
    /// iOS met parfois longtemps à répondre : jamais sur le fil qui dessine.
    static func phoneIsSecure() async -> Bool {
        await Task.detached(priority: .userInitiated) { LAContext().canEvaluatePolicy(.deviceOwnerAuthentication, error: nil) }.value
    }

    /// Faux si l'iPhone a perdu la clé ; une panne passagère ne fait pas oublier l'appairage.
    static var exists: Bool {
        do { return try Keychain.read(name) != nil } catch { return true }
    }

    /// Crée la clé (l'ancienne est remplacée). Rend la clé publique, SPKI en base64.
    static func create() throws -> String {
        #if targetEnvironment(simulator)
        let key = SigningKey()
        try Keychain.write(name, key.rawRepresentation)
        #else
        let key = try SigningKey(accessControl: access())
        // Retirer le code de l'iPhone efface la clé, comme sur Android
        try Keychain.write(name, key.dataRepresentation, accessible: kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly)
        #endif
        return key.publicKey.derRepresentation.base64EncodedString()
    }

    /// Demande Face ID ou le code. Le contexte rendu permet une signature sans redemander.
    static func confirmOwner(_ reason: String) async throws -> LAContext {
        let context = LAContext()
        #if targetEnvironment(simulator)
        do { try await context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason) }
        // -1000 : sur les Mac de GitHub, le simulateur n'arrive pas toujours à ouvrir la fenêtre de Face ID
        catch let error as NSError where error.code == -1000 {}
        #else
        try await context.evaluateAccessControl(access(), operation: .useKeySign, localizedReason: reason)
        #endif
        return context
    }

    /// Ce que la signature autorise. L'une ne sert pas pour l'autre.
    enum Action: String { case unlock = "nexus-unlock", lockOff = "nexus-lock-off" }

    /// Signe le défi du serveur pour ce PC.
    static func sign(_ action: Action = .unlock, deviceId: String, agentId: String, challenge: String, owner: LAContext) throws -> String {
        guard let data = try Keychain.read(name) else { throw Missing() }
        #if targetEnvironment(simulator)
        let key = try SigningKey(rawRepresentation: data)
        #else
        let key = try SigningKey(dataRepresentation: data, authenticationContext: owner)
        #endif
        let text = signedText(action, deviceId: deviceId, agentId: agentId, challenge: challenge)
        return try key.signature(for: Data(text.utf8)).derRepresentation.base64EncodedString()
    }

    static func signedText(_ action: Action = .unlock, deviceId: String, agentId: String, challenge: String) -> String {
        "\(action.rawValue):1:\(deviceId):\(agentId):\(challenge)"
    }

    static func delete() { Keychain.delete(name) }

    #if !targetEnvironment(simulator)
    private static func access() throws -> SecAccessControl {
        var error: Unmanaged<CFError>?
        guard let access = SecAccessControlCreateWithFlags(nil, kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly, [.privateKeyUsage, .userPresence], &error) else {
            throw error!.takeRetainedValue()
        }
        return access
    }
    #endif
}

/// La clé des commandes : chaque PC n'obéit qu'aux téléphones dont il a approuvé cette clé.
/// Elle signe sans Face ID, mais ne quitte pas l'iPhone.
enum CommandKey {

    private static let name = "command-key"
    static let context = "nexus-command:1:"
    /// Ni 0, ni O, ni 1, ni I : rien ne se confond en comparant deux écrans.
    private static let alphabet = Array("23456789ABCDEFGHJKLMNPQRSTUVWXYZ")

    /// Le corps de POST /commands : la commande, signée pour ce PC, à cette heure, une seule fois.
    static func body(agentId: String, cmdId: String, parameters: Json) throws -> Json {
        do {
            let key = try key()
            let payload: Json = ["agent_id": agentId, "cmd_id": cmdId, "at": Int(Date.now.timeIntervalSince1970 * 1000),
                                 "nonce": UUID().uuidString.lowercased(), "parameters": parameters]
            let text = String(decoding: try JSONSerialization.data(withJSONObject: payload), as: UTF8.self)
            let signature = try key.signature(for: Data((context + text).utf8))
            return ["payload": text, "signature": signature.derRepresentation.base64EncodedString(),
                    "key": key.publicKey.derRepresentation.base64EncodedString()]
        } catch {
            throw ApiError(code: "PHONE_KEY", message: "This phone could not sign the command: " + error.localizedDescription)
        }
    }

    /// La clé publique, SPKI en base64 : celle que le PC a approuvée.
    static func publicKey() throws -> String { try key().publicKey.derRepresentation.base64EncodedString() }

    /// Le code de ce téléphone, à comparer avec la fenêtre du PC : « K7QF 2M9X 4TDR 8WNC ».
    static func code() throws -> String { codeOf(try key().publicKey.derRepresentation) }

    /// Les 80 premiers bits du SHA-256 de la clé, 5 par caractère. Même calcul que l'agent (SignedCommands.CodeOf).
    static func codeOf(_ key: Data) -> String {
        let hash = Array(SHA256.hash(data: key))
        return (0..<16).map { i in
            let value = (0..<5).reduce(0) { value, j in
                let bit = i * 5 + j
                return value << 1 | Int(hash[bit / 8] >> (7 - bit % 8) & 1)
            }
            return (i > 0 && i % 4 == 0 ? " " : "") + String(alphabet[value])
        }.joined()
    }

    static func delete() { Keychain.delete(name) }

    /// La clé, créée seulement si elle n'existe pas : une autre clé demanderait une nouvelle approbation sur chaque PC.
    private static func key() throws -> SigningKey {
        if let data = try Keychain.read(name) {
            #if targetEnvironment(simulator)
            return try SigningKey(rawRepresentation: data)
            #else
            return try SigningKey(dataRepresentation: data)
            #endif
        }
        #if targetEnvironment(simulator)
        let key = SigningKey()
        try Keychain.write(name, key.rawRepresentation)
        #else
        let key = try SigningKey()
        try Keychain.write(name, key.dataRepresentation)
        #endif
        return key
    }
}
