import CryptoKit
import XCTest
@testable import Nexus

final class ProtocolTests: XCTestCase {

    /// Valeur calculée à part avec node:crypto, selon la règle de l'agent (SignedCommands.CodeOf).
    func testPhoneCodeMatchesTheAgent() {
        let key = Data(base64Encoded: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEaxfR8uEsQkf4vOblY6RA8ncDfYEt6zOg9KE5RdiYwpZP40Li/hp/m47n60p8D54WK84zV2sxXs7LtkBoN79R9Q==")!
        XCTAssertEqual(CommandKey.codeOf(key), "DMB7 7YSE X4BL AFRU")
    }

    func testUnlockText() {
        XCTAssertEqual(UnlockKey.signedText(deviceId: "phone", agentId: "pc", challenge: "abc"), "nexus-unlock:1:phone:pc:abc")
    }

    /// Le corps d'une commande : signé sur le texte exact envoyé, avec la clé jointe.
    func testCommandIsSigned() throws {
        defer { CommandKey.delete() }
        let body = try CommandKey.body(agentId: "pc", cmdId: "trust_phone", parameters: ["name": "é \"/\""])
        let payload = try XCTUnwrap(body.text("payload"))
        let key = try P256.Signing.PublicKey(derRepresentation: XCTUnwrap(Data(base64Encoded: body.text("key")!)))
        let signature = try P256.Signing.ECDSASignature(derRepresentation: XCTUnwrap(Data(base64Encoded: body.text("signature")!)))
        XCTAssertTrue(key.isValidSignature(signature, for: Data(("nexus-command:1:" + payload).utf8)))
        XCTAssertEqual(try CommandKey.code(), CommandKey.codeOf(key.derRepresentation), "the key is kept")

        let sent = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(payload.utf8)) as? Json)
        XCTAssertEqual(sent.text("agent_id"), "pc")
        XCTAssertEqual(sent.text("cmd_id"), "trust_phone")
        XCTAssertEqual(sent.object("parameters")?.text("name"), "é \"/\"")
        XCTAssertLessThan(abs(Double(sent.int("at")!) / 1000 - Date.now.timeIntervalSince1970), 5)
        XCTAssertNotNil(sent.text("nonce"))
    }

    func testClearTextOnlyOnTheLocalNetwork() {
        for local in ["http://192.168.1.20:3000", "http://10.0.0.1", "http://172.31.2.3", "http://127.0.0.1:3000", "http://desktop:3000",
                      "http://nas.local", "http://nas.lan", "http://a.home.arpa", "http://[::1]:3000", "http://[fd00::1]", "http://[fe80::1]", "https://nexus.example.com"] {
            XCTAssertFalse(Api.isExposed(local), local)
        }
        for exposed in ["http://nexus.example.com", "http://10.example.com", "http://192.168.1.1.example.com", "http://172.32.0.1", "http://8.8.8.8",
                        "http://3232235777", "http://0xc0a80101", "http://192.168.1.1@example.com", "http://[2001:db8::1]", "ftp://desktop", "http://", "nonsense", ""] {
            XCTAssertTrue(Api.isExposed(exposed), exposed)
        }
        XCTAssertEqual(Api.normalizeServer(" 192.168.1.20:3000/ "), "http://192.168.1.20:3000")
    }

    func testPairingCode() {
        XCTAssertEqual(PairingCode.clean(" k7qf-2m9x "), "K7QF2M9X")
        XCTAssertEqual(PairingCode.format("K7QF", deleting: false), "K7QF-")
        XCTAssertEqual(PairingCode.format("K7QF", deleting: true), "K7QF")
        XCTAssertEqual(PairingCode.format("K7QF2M9X", deleting: false), "K7QF-2M9X")
    }

    /// Les mêmes facettes que sur Android : valeurs calculées avec les entiers de Java.
    func testBackdropDraw() {
        XCTAssertEqual([HexBackdrop.roll(0, 0, 0), HexBackdrop.roll(1, -1, 3), HexBackdrop.roll(-2, 3, 5), HexBackdrop.roll(4, 2, 1)], [24, 59, 49, 22])
    }

    /// Une police absente ferme l'app au premier texte.
    func testFonts() {
        for type in [Typeface.pixel(12), .text(12), .bold(12), .mono(12)] { XCTAssertEqual(type.uiFont.pointSize, 12) }
    }

    func testFormat() {
        let now = Date(timeIntervalSince1970: 1_000_000)
        XCTAssertEqual(Format.agoRounded(nil, now: now), "never")
        XCTAssertEqual(Format.agoRounded(999_990_000, now: now), "just now")
        XCTAssertEqual(Format.agoRounded(999_280_000, now: now), "12 min ago")
        XCTAssertEqual(Format.agoRounded(800_000_000, now: now), "2 days ago")
        XCTAssertEqual(Format.clock(72.45), "00:01:12.4")
        XCTAssertEqual(Format.tagName("Living  Room PC"), "LIVING_ROOM_PC")
    }
}
