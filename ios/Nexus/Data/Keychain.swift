import Foundation
import Security

/// Le trousseau d'iOS : le jeton et les clés n'en sortent que sur cet iPhone, déverrouillé.
enum Keychain {

    struct Failure: LocalizedError {
        let status: OSStatus
        var errorDescription: String? { SecCopyErrorMessageString(status, nil) as String? ?? "Keychain error \(status)." }
    }

    private static func query(_ name: String) -> [CFString: Any] {
        [kSecClass: kSecClassGenericPassword, kSecAttrService: "nexus", kSecAttrAccount: name]
    }

    /// nil si l'élément n'existe pas ; une panne passagère lève une erreur, pour ne rien effacer à tort.
    static func read(_ name: String) throws -> Data? {
        var found: CFTypeRef?
        let status = SecItemCopyMatching(query(name).merging([kSecReturnData: true]) { $1 } as CFDictionary, &found)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess else { throw Failure(status: status) }
        return found as? Data
    }

    static func write(_ name: String, _ data: Data, accessible: CFString = kSecAttrAccessibleWhenUnlockedThisDeviceOnly) throws {
        delete(name)
        let status = SecItemAdd(query(name).merging([kSecValueData: data, kSecAttrAccessible: accessible]) { $1 } as CFDictionary, nil)
        guard status == errSecSuccess else { throw Failure(status: status) }
    }

    static func delete(_ name: String) { SecItemDelete(query(name) as CFDictionary) }
}
