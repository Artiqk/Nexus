import CryptoKit
import Foundation

/// Le chiffrement d'une discussion SEC_CHAT, côté téléphone (server/docs/PROTOCOLE.md, « Discussion
/// chiffrée »). Les clés ne servent qu'à cette discussion et ne quittent pas la mémoire. Le serveur ne
/// peut ni lire, ni changer, ni rejouer un message : tout écart lève une erreur, et la ligne est coupée.
struct CipherLine {
    /// Un message : tant de caractères au plus, comptés comme sur le PC.
    static let most = 2000

    /// Une réponse incomplète, mal signée, ou un message qui n'est pas le suivant.
    struct Broken: Error {}

    let chat: String
    /// La clé d'identité du PC, SPKI en base64 : celle que ce téléphone retient.
    let pcKey: String
    private let phone: SymmetricKey
    private let pc: SymmetricKey
    private(set) var sent = 0
    private(set) var received = 0

    static func offer(_ mine: P256.KeyAgreement.PrivateKey) -> String { mine.publicKey.derRepresentation.base64EncodedString() }

    /// mine : la clé créée pour cette discussion ; answer : le résultat de « cipher ».
    init(mine: P256.KeyAgreement.PrivateKey, agentId: String, phoneKey: String, answer: Json) throws {
        guard let chat = answer.text("chat"), let pcKey = answer.text("key"), let ephemeral = answer.text("ephemeral"),
              let keyData = Data(base64Encoded: pcKey), let ephemeralData = Data(base64Encoded: ephemeral),
              let signature = answer.text("signature").flatMap({ Data(base64Encoded: $0) }) else { throw Broken() }
        let text = Data("nexus-cipher:1:\(agentId):\(phoneKey):\(Self.offer(mine)):\(pcKey):\(ephemeral):\(chat)".utf8)
        guard try P256.Signing.PublicKey(derRepresentation: keyData).isValidSignature(P256.Signing.ECDSASignature(derRepresentation: signature), for: text) else { throw Broken() }

        let secret = try mine.sharedSecretFromKeyAgreement(with: P256.KeyAgreement.PublicKey(derRepresentation: ephemeralData))
        let salt = Data(SHA256.hash(data: text))
        phone = secret.hkdfDerivedSymmetricKey(using: SHA256.self, salt: salt, sharedInfo: Data("phone".utf8), outputByteCount: 32)
        pc = secret.hkdfDerivedSymmetricKey(using: SHA256.self, salt: salt, sharedInfo: Data("pc".utf8), outputByteCount: 32)
        self.chat = chat
        self.pcKey = pcKey
    }

    /// Chiffre le message suivant du téléphone.
    mutating func seal(_ text: String) throws -> (n: Int, sealed: String) {
        let box = try AES.GCM.seal(Data(text.utf8), using: phone, nonce: Self.nonce(sent + 1))
        sent += 1
        return (sent, (box.ciphertext + box.tag).base64EncodedString())
    }

    /// Le message n du PC, ou nil s'il a déjà été reçu.
    mutating func open(_ n: Int, _ sealed: String) throws -> String? {
        if n > 0, n <= received { return nil }
        guard n == received + 1, let bytes = Data(base64Encoded: sealed), bytes.count >= 16 else { throw Broken() }
        let box = try AES.GCM.SealedBox(nonce: Self.nonce(n), ciphertext: bytes.dropLast(16), tag: bytes.suffix(16))
        let text = String(decoding: try AES.GCM.open(box, using: pc), as: UTF8.self)
        received = n
        return text
    }

    /// Ce qui tient dans un message.
    static func cut(_ text: String) -> String {
        var text = String(text.prefix(most))
        while text.utf16.count > most { text.removeLast() }
        return text
    }

    /// Le rang du message, sur 12 octets.
    private static func nonce(_ n: Int) throws -> AES.GCM.Nonce {
        try AES.GCM.Nonce(data: Data(count: 4) + withUnsafeBytes(of: UInt64(n).bigEndian) { Data($0) })
    }
}

/// La clé d'identité de chaque PC, retenue à la première discussion. Elle reste même si l'appairage est
/// oublié : sinon un serveur piraté n'aurait qu'à le faire refaire pour en donner une autre.
enum PcKeys {
    private static let item = "pc-keys"

    static func known(_ agentId: String) throws -> String? { try all()[agentId] }

    static func keep(_ agentId: String, _ key: String) throws {
        var keys = try all()
        keys[agentId] = key
        try Keychain.write(item, JSONEncoder().encode(keys))
    }

    private static func all() throws -> [String: String] {
        try Keychain.read(item).map { try JSONDecoder().decode([String: String].self, from: $0) } ?? [:]
    }
}
