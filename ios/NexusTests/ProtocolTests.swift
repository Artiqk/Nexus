import CryptoKit
import XCTest
@testable import Nexus

final class ProtocolTests: XCTestCase {

    /// Valeur calculée à part avec node:crypto, selon la règle de l'agent (SignedCommands.CodeOf).
    func testPhoneCodeMatchesTheAgent() {
        let key = Data(base64Encoded: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEaxfR8uEsQkf4vOblY6RA8ncDfYEt6zOg9KE5RdiYwpZP40Li/hp/m47n60p8D54WK84zV2sxXs7LtkBoN79R9Q==")!
        XCTAssertEqual(CommandKey.codeOf(key), "DMB7 7YSE X4BL AFRU")
    }

    /// Rouvrir un PC sans Face ID : seulement en ligne, dans le délai du serveur, et tant qu'il n'est pas reverrouillé.
    @MainActor
    func testReopenWithoutFaceId() {
        let session = Session.shared, pc = Agent(["device_id": "reopen", "status": "online"])
        session.used(pc.id, at: .now)
        XCTAssertFalse(session.isOpen(pc))
        session.opened(pc.id, at: .now - 301, idle: 300)
        XCTAssertFalse(session.isOpen(pc))
        session.used(pc.id, at: .now)
        XCTAssertTrue(session.isOpen(pc))
        XCTAssertFalse(session.isOpen(Agent(["device_id": "reopen", "status": "offline"])))
        session.locked(pc.id)
        XCTAssertFalse(session.isOpen(pc))
    }

    /// Le PC part pendant qu'un résultat est affiché : l'éclair paraît sans attendre un toucher.
    @MainActor
    func testOfflineShowsOverAResult() {
        func pc(_ status: String) -> Agent { Agent(["device_id": "pc", "name": "PC", "status": status]) }
        let model = CommandModel.finished(pc("online"))
        model.update(pc("online"))
        XCTAssertEqual(model.phase, .result)
        model.update(pc("offline"))
        XCTAssertEqual(model.stage.center, .down)
        XCTAssertEqual(model.phase, .idle)
        XCTAssertFalse(model.menuOpen)
    }

    func testUnlockText() {
        XCTAssertEqual(UnlockKey.signedText(deviceId: "phone", agentId: "pc", challenge: "abc"), "nexus-unlock:1:phone:pc:abc")
        XCTAssertEqual(UnlockKey.signedText(.lockOff, deviceId: "phone", agentId: "pc", challenge: "abc"), "nexus-lock-off:1:phone:pc:abc")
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

    /// Le même échange, calculé à part avec node:crypto : le PC s'ouvre à ces clés, et elles seules.
    private func cipherLine(_ changes: Json = [:], agentId: String = "pc-1") throws -> CipherLine {
        let mine = try P256.KeyAgreement.PrivateKey(rawRepresentation: Data(base64Encoded: "/Ylyo5nnfv2oltugyrtLYV1XYPbsjY3Rl8NP2k+3ouc=")!)
        let answer: Json = [
            "chat": "chat-1",
            "key": "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEoX/VvMBqBs8M5T7tFgWJ7+3la+4yffgr6grsi2fMUB8thACPLFP0am382e7L+0Si7SqXuLRtBBTPR8dtrlLplQ==",
            "ephemeral": "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE99IQlA5pHErQ/w1QqKxmnueAOdepquMzRpDA41mHmFQCvxF3MOekvG9vZXpui3VXwRItiWE6m1X++n4/7k+ajg==",
            "signature": "MEQCIDsvo4yEiPR++1j9SPDNYdDDmBSvHIlscs5M05tyzqPPAiAl/JsWbXWeYFc1GdACJQ3X8NUVNzlkRbgmYYjcthswIQ==",
        ]
        return try CipherLine(mine: mine, agentId: agentId,
                              phoneKey: "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE/5ARhBvAIE4NIebB2dA5+WcN4y0ipUrCwZHfvA+VTMJKdkP4i/sywccDin2dS8fMzYeGsJ3VxOWfk9K923qhsg==",
                              answer: answer.merging(changes) { $1 })
    }

    func testCipherMatchesTheAgent() throws {
        var line = try cipherLine()
        XCTAssertEqual(line.chat, "chat-1")
        let sent = try line.seal("Knock knock.")
        XCTAssertEqual(sent.n, 1)
        XCTAssertEqual(sent.sealed, "5fd5ar15hfF2jxCdk9oqDNGhNfjaAaTcunvIAQ==")
        XCTAssertEqual(try line.seal("Knock knock.").n, 2)

        let sealed = "bQrUpSoYqn30ppO78JthpglAiMCntkFJyaaHWe+PZpY="
        XCTAssertThrowsError(try line.open(2, sealed), "a message is missing")
        XCTAssertThrowsError(try line.open(0, sealed))
        XCTAssertThrowsError(try line.open(1, "A" + sealed.dropFirst()), "altered on the way")
        XCTAssertThrowsError(try line.open(1, sent.sealed), "our own message, sent back")
        XCTAssertEqual(try line.open(1, sealed), "Who is this?? é")
        XCTAssertNil(try line.open(1, sealed), "already received")
    }

    /// Le serveur ne peut pas se faire passer pour le PC : la signature couvre tout l'échange.
    func testCipherRefusesAnotherPc() throws {
        XCTAssertThrowsError(try cipherLine(agentId: "pc-2"))
        XCTAssertThrowsError(try cipherLine(["chat": "chat-2"]))
        XCTAssertThrowsError(try cipherLine(["ephemeral": CipherLine.offer(P256.KeyAgreement.PrivateKey())]))
        XCTAssertThrowsError(try cipherLine(["key": P256.Signing.PrivateKey().publicKey.derRepresentation.base64EncodedString()]))
        XCTAssertThrowsError(try cipherLine(["signature": "nonsense"]))
    }

    /// 2000 caractères comptés comme sur le PC, sans couper un emoji en deux.
    func testCipherLength() {
        XCTAssertEqual(CipherLine.cut(String(repeating: "a", count: 2001)).count, 2000)
        XCTAssertEqual(CipherLine.cut("a" + String(repeating: "😀", count: 1000)).utf16.count, 1999)
    }

    /// SEC_CHAT est cachée dans le catalogue, mais cette app a sa page : elle la montre, sans champ à remplir.
    func testCipherCard() {
        let catalogue = Catalogue(["categories": [["id": "network", "label": "Network"]], "commands": [
            ["cmd_id": "cipher", "category": "network", "label": "Secure chat", "tag": "SEC_CHAT", "hidden": true, "parameters": [["name": "offer", "type": "string", "required": true]]],
            ["cmd_id": "cipher_wait", "category": "network", "label": "Secure chat, waiting", "hidden": true],
        ]])
        let cards = Card.build(catalogue, Agent(["device_id": "pc", "commands": ["cipher", "cipher_wait"]]))
        XCTAssertEqual(cards.map(\.tag), ["SEC_CHAT"])
        XCTAssertNil(cards[0].input)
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

    /// Les résultats gardent l'ordre du PC, que JSONSerialization mélange.
    func testResultOrder() throws {
        let data = Data(#"{"result":{"zeta":"a \"b\": c","open": [{"port":80,"alpha":true}]},"cmd_id":"x"}"#.utf8)
        let order = keyOrder(data)
        XCTAssertNil(order["b"], "a quoted value is not a key")
        let command = Command(try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? Json), order: order)
        XCTAssertEqual(command.keys(try XCTUnwrap(command.object)), ["zeta", "open"])
        XCTAssertEqual(command.keys(command.object!.list("open")[0]), ["port", "alpha"])
        XCTAssertEqual(ResultView.scalar(command.object!.list("open")[0]["alpha"]), "yes")
        XCTAssertEqual(ResultView.scalar(command.object!.list("open")[0]["port"]), "80")
        XCTAssertEqual(ResultView.scalar(NSNull()), "none")
    }

    /// Une case par commande acceptée et visible, une par application ; le bon réglage pour chacune.
    @MainActor
    func testCards() {
        let catalogue = Catalogue(["categories": [["id": "intel", "label": "Intel"], ["id": "power", "label": "Power"]], "commands": [
            ["cmd_id": "sleep", "category": "power", "label": "Sleep", "confirm": true, "parameters": [["name": "delay", "type": "minutes"]]],
            ["cmd_id": "launch_app", "category": "intel", "label": "Launch an app", "parameters": [["name": "app_id", "type": "app", "required": true]]],
            ["cmd_id": "clipboard_set", "category": "intel", "label": "Clipboard", "parameters": [["name": "text", "type": "string", "private": true]]],
            ["cmd_id": "clipboard_get", "category": "intel", "label": "Read", "hidden": true],
            ["cmd_id": "lock", "category": "power", "label": "Lock"],
        ]])
        let agent = Agent(["device_id": "pc", "commands": ["sleep", "launch_app", "clipboard_set", "clipboard_get"], "apps": [["id": "code", "name": "VS Code"]]])
        let cards = Card.build(catalogue, agent)
        XCTAssertEqual(cards.map(\.id), ["app:code", "clipboard_set", "sleep"])
        XCTAssertEqual(cards[0].tag, "VS_CODE")
        XCTAssertEqual(cards[0].preset.text("app_id"), "code")
        XCTAssertNil(cards[0].input)
        XCTAssertEqual(cards[1].toPhone, "clipboard_get")
        XCTAssertTrue(cards[1].sendsClipboard)
        XCTAssertEqual(cards[2].input?.kind, .minutes)
        XCTAssertTrue(cards[2].def.isHeld)
    }

    /// La dernière saisie revient dans le champ, sauf d'un paramètre privé : le serveur n'en garde que la longueur.
    @MainActor
    func testLastTyped() {
        let catalogue = Catalogue(["categories": [["id": "intel", "label": "Intel"]], "commands": [
            ["cmd_id": "ping", "category": "intel", "label": "Ping", "parameters": [["name": "host", "type": "host"]]],
            ["cmd_id": "shell", "category": "intel", "label": "Shell command", "parameters": [["name": "command", "type": "string", "private": true]]],
        ]])
        let cards = Card.build(catalogue, Agent(["device_id": "pc", "commands": ["ping", "shell"]]))
        XCTAssertEqual(cards[0].lastTyped(["host": "1.1.1.1"]), "1.1.1.1")
        XCTAssertNil(cards[1].lastTyped(["command": "8 characters"]))
    }

    /// UPDATE : une case seulement si une version attend, avec cette version ; puis laquelle des deux est revenue.
    @MainActor
    func testUpdate() {
        let catalogue = Catalogue(["categories": [["id": "power", "label": "Power"]], "commands": [
            ["cmd_id": "agent_update", "category": "power", "label": "Update", "confirm": true, "hidden": true, "parameters": [["name": "version", "type": "string", "required": true]]],
        ]])
        func pc(_ version: String, _ since: Int, update: String? = nil, status: String = "online") -> Agent {
            var json: Json = ["device_id": "pc", "status": status, "agent_version": version, "connected_since": since, "commands": ["agent_update"]]
            json["update"] = update
            return Agent(json)
        }
        let before = pc("1.5.0", 1, update: "1.6.0")
        let cards = Card.build(catalogue, before)
        XCTAssertEqual(cards.first?.preset.text("version"), "1.6.0")
        XCTAssertNil(cards.first?.input)
        XCTAssertTrue(Card.build(catalogue, pc("1.6.0", 1)).isEmpty)
        XCTAssertTrue(Card.build(catalogue, pc("1.5.0", 1, update: "1.6.0", status: "offline")).isEmpty)

        XCTAssertEqual(AgentUpdate.outcome(before, before), .waiting)
        XCTAssertEqual(AgentUpdate.outcome(before, pc("1.5.0", 1, status: "offline")), .waiting)
        XCTAssertEqual(AgentUpdate.outcome(before, nil), .waiting)
        XCTAssertEqual(AgentUpdate.outcome(before, pc("1.6.0", 2)), .updated)
        XCTAssertEqual(AgentUpdate.outcome(before, pc("1.5.0", 2, update: "1.6.0")), .rolledBack)
    }

    /// LAUNCH : une seule case si le PC donne sa liste, le filtre, et ce qui passe pour un nom de programme.
    @MainActor
    func testLaunch() {
        let catalogue = Catalogue(["categories": [["id": "intel", "label": "Intel"]], "commands": [
            ["cmd_id": "app_list", "category": "intel", "hidden": true],
            ["cmd_id": "launch_app", "category": "intel", "tag": "LAUNCH", "parameters": [["name": "app_id", "type": "app", "required": true]]],
        ]])
        let cards = Card.build(catalogue, Agent(["device_id": "pc", "commands": ["app_list", "launch_app"], "apps": [["id": "code", "name": "VS Code"]]]))
        XCTAssertEqual(cards.map(\.id), ["launch_app"])
        XCTAssertTrue(cards[0].opensApps)
        XCTAssertNil(cards[0].input)

        let apps = ["OBS Studio", "Paint", "Steam", "Éditeur"].map { LaunchModel.App(id: $0, name: $0) }
        XCTAssertEqual(LaunchModel.matches("st", apps).map(\.name), ["Steam", "OBS Studio"])
        XCTAssertEqual(LaunchModel.matches("edit", apps).map(\.name), ["Éditeur"])
        XCTAssertEqual(LaunchModel.App.program("calc")?.id, "run:calc.exe")
        XCTAssertEqual(LaunchModel.App.program("Calc.EXE")?.id, "run:Calc.EXE")
        for text in ["", "calc.exe /x", "C:\\calc.exe", "../calc", "-calc"] { XCTAssertNil(LaunchModel.App.program(text), text) }
    }

    /// Le tri du menu : dans un onglet, vers un autre, et ce que ce PC n'a pas garde sa place.
    @MainActor
    func testCardOrder() {
        let catalogue = Catalogue(["categories": [["id": "power", "label": "Power"], ["id": "intel", "label": "Intel"], ["id": "media", "label": "Media"]], "commands":
            [["cmd_id": "sleep", "category": "power"], ["cmd_id": "lock", "category": "power"], ["cmd_id": "bsod", "category": "power"],
             ["cmd_id": "files", "category": "intel"], ["cmd_id": "shell", "category": "intel"]]])
        let desk = Agent(["device_id": "desk", "commands": ["sleep", "lock", "bsod", "files", "shell"]])
        let laptop = Agent(["device_id": "laptop", "commands": ["sleep", "lock", "files"]])
        func ids(_ agent: Agent, _ order: CardOrder) -> [String] { Card.build(catalogue, agent, order).map { $0.category.id + "/" + $0.id } }

        var order: CardOrder = [:]
        XCTAssertEqual(ids(desk, order), ["power/sleep", "power/lock", "power/bsod", "intel/files", "intel/shell"])
        order = order.moving("bsod", to: "power", at: 0, in: Card.build(catalogue, desk, order))
        XCTAssertEqual(ids(desk, order), ["power/bsod", "power/sleep", "power/lock", "intel/files", "intel/shell"])
        order = order.moving("bsod", to: "intel", at: 1, in: Card.build(catalogue, desk, order))
        XCTAssertEqual(ids(desk, order), ["power/sleep", "power/lock", "intel/files", "intel/bsod", "intel/shell"])
        // Un onglet vide prend une case, au rang qu'on veut
        XCTAssertEqual(ids(desk, order.moving("lock", to: "media", at: .max, in: Card.build(catalogue, desk, order))).last, "media/lock")
        // Rangé depuis l'autre PC, qui n'a ni bsod ni shell : ils gardent leur place
        order = order.moving("sleep", to: "intel", at: 1, in: Card.build(catalogue, laptop, order))
        XCTAssertEqual(ids(laptop, order), ["power/lock", "intel/files", "intel/sleep"])
        XCTAssertEqual(ids(desk, order), ["power/lock", "intel/files", "intel/sleep", "intel/bsod", "intel/shell"])
        // Une commande que l'ordre ne connaît pas finit son onglet ; une catégorie disparue ne cache rien
        XCTAssertEqual(ids(desk, ["power": ["lock"], "gone": ["files"]]), ["power/lock", "power/sleep", "power/bsod", "intel/files", "intel/shell"])
    }

    /// Glisser passe par les modes de la page, puis à la commande suivante.
    @MainActor
    func testModes() {
        let before = Prefs.jamMode
        defer {
            Prefs.jamMode = before
            Session.shared.catalogue = nil
        }
        Prefs.jamMode = .blackout
        let commands: [Json] = [["cmd_id": "jammer", "category": "power", "icon": "jammer", "parameters": [["name": "duration", "type": "minutes"], ["name": "mode", "type": "jam"]]],
                                ["cmd_id": "lock", "category": "power", "icon": "lock"]]
        Session.shared.catalogue = Catalogue(["categories": [["id": "power", "label": "Power"]], "commands": commands])
        let model = CommandModel(Agent(["device_id": "pc", "status": "online", "commands": ["jammer", "lock"]]))
        XCTAssertEqual(model.card?.input?.name, "duration", "the timer is the only field")
        XCTAssertEqual(model.modes, ["BLACKOUT", "BSOD", "UPDATE"])
        var seen = [model.icon]
        for _ in 0..<3 {
            model.swipe(1)
            seen.append(model.icon)
        }
        XCTAssertEqual(seen, ["jammer", "bsod", "fake_update", "lock"])
        XCTAssertEqual(model.modes, [])
        model.swipe(-1)
        XCTAssertEqual(model.icon, "fake_update", "the page keeps its mode")
    }

    /// Ce que le PC dit de JAMMER, avec et sans durée.
    @MainActor
    func testJam() throws {
        let now = Date.now
        XCTAssertNil(CommandModel.Jam(["up": false]))
        let free = try XCTUnwrap(CommandModel.Jam(["up": true, "mode": "bsod", "elapsed_s": 60, "screens": 2], now: now))
        XCTAssertEqual(free.since, now - 60)
        XCTAssertNil(free.due)
        let timed = try XCTUnwrap(CommandModel.Jam(["up": true, "mode": "bsod", "elapsed_s": 61, "remaining_s": 240, "screens": 2], now: now))
        XCTAssertEqual(timed.due, now + 240)
        XCTAssertFalse(free.isClose(to: timed), "a timer was set")
    }

    /// L'onglet PRANK prend ses commandes à un menu déjà trié, sauf celles rangées ailleurs.
    func testPrankOrder() {
        let order: CardOrder = ["power": ["lock", "bsod", "screamer", "sleep"], "intel": ["message_box", "files", "open_url"]]
        XCTAssertEqual(order.adoptingPrank(), ["power": ["lock", "sleep"], "intel": ["files"]])
        XCTAssertEqual((["intel": ["bsod"], "media": ["open_url", "mute"]] as CardOrder).adoptingPrank(), ["intel": ["bsod"], "media": ["open_url", "mute"]])
    }

    /// Dans chaque disposition, une case se retrouve depuis son centre, et deux cases ne se touchent pas.
    func testMenuGrid() {
        for layout in [MenuLayout.grid, .core, .strips] {
            let grid = MenuGrid(390, layout)
            for count in 1...14 {
                let centers = (0..<count).map { grid.center($0, of: count) }
                for (i, a) in centers.enumerated() {
                    XCTAssertEqual(grid.slot(a, of: count), i, "\(layout) \(i)/\(count)")
                    XCTAssertLessThanOrEqual(grid.origin(i, of: count).y + grid.row, grid.height(count))
                    for b in centers[..<i] { XCTAssertGreaterThan(hypot(a.x - b.x, a.y - b.y), 2 * grid.radius) }
                }
            }
        }
        let core = MenuGrid(390, .core)
        // L'icône du milieu n'est pas une case
        XCTAssertFalse(core.holds(0, of: 6, core.core))
        // L'anneau : un arrêt par case, le tour complet revient au départ, et le doigt le mène dans son sens
        for count in 1...8 {
            for at in 0..<count {
                let center = core.center(at, of: count)
                for u in [Double(at), Double(at + count), Double(at - count)] {
                    XCTAssertEqual(core.turned(u, of: count).x, center.x, accuracy: 0.01)
                    XCTAssertEqual(core.turned(u, of: count).y, center.y, accuracy: 0.01)
                }
            }
        }
        // De WHISPER à OPEN_URL, trois cases : le chemin passe par le sommet d'en haut à droite
        XCTAssertEqual(core.turned(0.5, of: 3).x, core.core.x + 112.58, accuracy: 0.01)
        XCTAssertGreaterThan(core.turn(CGPoint(x: core.core.x + 100, y: core.core.y), CGPoint(x: 0, y: 10), of: 6), 0)
        XCTAssertFalse(core.onRing(CGPoint(x: core.core.x, y: core.core.y + 240), of: 6))
        // La grande case tombe au centre de l'écran, même sous le lecteur de MEDIA ; sur un petit écran, elle garde sa place
        XCTAssertEqual(core.shift(153, 422), 92, accuracy: 0.01)
        XCTAssertEqual(core.shift(247, 422), -2, accuracy: 0.01)
        XCTAssertEqual(core.shift(200, 333), 0, accuracy: 0.01)
        XCTAssertEqual(MenuGrid(390, .strips).shift(153, 422), 0)
    }

    /// La première ligne du menu tombe sur une rangée du pavage, ou garde sa place si elle est trop loin.
    func testMenuRow() {
        XCTAssertEqual(HexMenu.rowShift(200, 422, 130), 27, accuracy: 0.01)
        XCTAssertEqual(HexMenu.rowShift(230, 422, 130), -3, accuracy: 0.01)
        XCTAssertEqual(HexMenu.rowShift(100, 422, 130), 0)
    }

    func testTimes() {
        XCTAssertEqual(Format.elapsed(134.9), "2:14")
        XCTAssertEqual(Format.elapsed(3900), "1:05:00")
        XCTAssertEqual(Format.countdown(1780.2), "29:41")
        XCTAssertEqual(Format.duration(143), "143 ms")
        XCTAssertEqual(Format.duration(1500), "1.5 s")
        XCTAssertEqual(Format.span(7500), "2 h 05 min")
        XCTAssertEqual(Format.adapter("Realtek(R) Audio"), "Realtek")
        XCTAssertEqual(Format.adapter("NVIDIA High Definition Audio"), "HDMI")
    }

    func testSizes() {
        XCTAssertEqual([-1, 812, 1536, 3_145_728, 1_610_612_736].map(Format.bytes), ["?", "812 B", "2 KB", "3.0 MB", "1.5 GB"])
        XCTAssertEqual(Format.progress(1_992_294, 3_145_728), "1.9 / 3.0 MB")
        XCTAssertEqual(Format.progress(512, 2048), "1 / 2 KB")
        XCTAssertEqual(Format.progress(3, -1), "3 / 0 B")
    }

    func testPaths() {
        XCTAssertEqual(["", "Documents", "a\\b", "a\\b\\c\\d"].map(PcPath.shown), ["~", "~\\Documents", "~\\a\\b", "~\\…\\c\\d"])
        XCTAssertEqual(PcPath.crumbs("a\\b\\c\\d").map(\.target), ["", "a\\b", "a\\b\\c", nil])
        XCTAssertEqual([PcPath.parent("a\\b\\c"), PcPath.parent("a"), PcPath.join("", "a"), PcPath.join("a", "b")], ["a\\b", "", "a", "a\\b"])
    }

    func testFileTypes() {
        func file(_ name: String, _ kind: String) -> RemoteFile { RemoteFile(["name": name, "kind": kind, "size": NSNull()]) }
        XCTAssertEqual([file("a.JPG", "image"), file("a.webp", "image"), file("Makefile", "text"), file("a.bin", "other"), file(".env", "other")].map(\.type),
                       ["JPEG image", "WEBP image", "Text", "BIN file", "File"])
        XCTAssertEqual(["a.jpeg", "a.torrent", "a", ".env", "a."].map(RemoteFile.shortType), ["JPEG", "TORR", "?", "?", "?"])
        XCTAssertEqual(file("a", "other").size, -1)
    }

    /// Le nom vient du PC : il ne doit ni sortir du dossier, ni écraser un fichier.
    func testSavedFiles() throws {
        XCTAssertEqual(["../../a.txt", "C:\\b\\c.txt", "..", "", "a\nb.txt", ".env", " x "].map(Downloads.safeName), ["a.txt", "c.txt", "file", "file", "ab.txt", "_.env", "x"])
        let folder = URL.temporaryDirectory.appending(path: UUID().uuidString)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: folder) }
        for (i, name) in ["100% é.tar.gz", "100% é.tar (1).gz", "100% é.tar (2).gz"].enumerated() {
            let received = URL.temporaryDirectory.appending(path: UUID().uuidString)
            try Data([UInt8(i)]).write(to: received)
            XCTAssertEqual(try Downloads.keep(received, as: "100% é.tar.gz", in: folder).lastPathComponent, name)
            XCTAssertEqual(try Data(contentsOf: folder.appending(path: name)), Data([UInt8(i)]))
        }
    }

    func testShellOutput() {
        XCTAssertEqual(ShellSession.cut("a\r\nb\r\n\r\n"), "a\nb")
        XCTAssertEqual(ShellSession.cut("1\n2\n3\n4", to: 2), "… 2 earlier lines\n3\n4")
        XCTAssertEqual(ShellSession.cut("10 %\r50 %\r100 %\r\r\ndone\r"), "100 %\ndone", "a progress bar keeps its last state")
        XCTAssertEqual(ShellSession.cut("\n"), "")
        XCTAssertEqual(ShellSession.prompt("C:\\", true), "PS C:\\>")
        let running = Command(["status": "running", "output": ["stdout": "one\r\n", "stderr": ""]])
        XCTAssertEqual(running.output?.text("stdout"), "one\r\n")
        XCTAssertNil(Command(["status": "running", "output": NSNull()]).output)
        XCTAssertTrue(Agent(["device_id": "pc", "can_powershell": true]).canPowerShell)
        XCTAssertFalse(Agent(["device_id": "pc"]).canPowerShell, "an agent from before PowerShell")
    }

    /// Le programme choisi reste choisi quand l'ordre change ; Windows ne se choisit pas.
    @MainActor
    func testPrograms() {
        let model = ProcessesModel(Agent([:]))
        func program(_ name: String, _ cpu: Double, _ ram: Double, _ killable: Bool) -> Json { ["name": name, "count": 2, "cpu_percent": cpu, "ram_mb": ram, "killable": killable] }
        model.show(["processes": [program("a", 1, 2048, true), program("b", 5, 10, true), program("System", 9, 1, false)]])
        XCTAssertEqual(model.running, 6)
        if model.userOnly { model.toggleUserOnly() }
        XCTAssertEqual(model.rows.map(\.name), ["System", "b", "a"])
        model.choose(model.rows[1])
        model.sort(by: .ram)
        XCTAssertEqual(model.rows.map(\.name), ["a", "b", "System"])
        XCTAssertEqual(model.chosen?.name, "b")
        XCTAssertEqual(model.rows[0].memory, "2.0 GB")
        model.toggleUserOnly()
        XCTAssertEqual(model.rows.map(\.name), ["a", "b"])
        // Quitter la page efface le choix
        model.close()
        XCTAssertNil(model.chosen)
    }

    @MainActor
    func testMeterCount() {
        XCTAssertEqual(LiveMeter.counted("10%", "20%", 0.5), "15%")
        XCTAssertEqual(LiveMeter.counted("1.0 Mb/s", "2.0 Mb/s", 0.5), "1.5 Mb/s")
        XCTAssertEqual(LiveMeter.counted("900 kb/s", "1.2 Mb/s", 0.5), "1.2 Mb/s")
        XCTAssertEqual(LiveMeter.counted("--", "20%", 0.5), "20%")
    }

    func testDeviceIcons() {
        XCTAssertEqual(Device.icon("android-tv"), "tv")
        XCTAssertEqual(Device.icon("iphone-de-marie"), "phone")
        XCTAssertEqual(Device.icon("raspberrypi"), "server")
        XCTAssertEqual(Device.icon("desktop-pc"), "computer")
    }

    /// Le plus gros saut, sans compter les relais muets.
    func testRoute() {
        let table = HopTable(["hops": [["hop": 1, "address": "a", "ms": 2], ["hop": 2, "address": NSNull()], ["hop": 3, "address": "c", "ms": 30], ["hop": 4, "address": "d", "ms": 31]]])
        XCTAssertEqual(table.jump, 2)
        XCTAssertEqual(table.slowest, 31)
        XCTAssertNil(table.hops[1].address)
    }

    /// L'empreinte ne change ni avec les notes, ni avec un aller-retour par le serveur ; elle change avec un paramètre.
    func testRoutineFingerprint() {
        var routine = Routine(agentId: "a")
        routine.name = " Movie "
        routine.steps = [.init(cmdId: "volume_set", parameters: ["volume": "30"], note: "30 %")]
        let known = routine.fingerprint
        routine.name = "Movie"
        XCTAssertEqual(routine.fingerprint, known)
        let back = Routine(["id": 4, "agent_id": "a", "name": "Movie", "steps": [["cmd_id": "volume_set", "parameters": ["volume": 30]]], "stop_on_failure": true, "wait_between": false])
        XCTAssertEqual(back.fingerprint, known)
        XCTAssertEqual(back.steps[0].value, "30")
        routine.steps = [.init(cmdId: "volume_set", parameters: ["volume": "100"], note: "30 %")]
        XCTAssertNotEqual(routine.fingerprint, known)
    }

    /// Chaque police des titres se trouve par son nom ; sinon l'app s'arrêterait au premier titre.
    func testTitleFonts() {
        for font in TitleFont.allCases {
            for weight in stride(from: 100, through: font.maxWeight, by: 100) {
                XCTAssertNotEqual(Typeface.title(font, weight, 20).uiFont.familyName, ".AppleSystemUIFont", "\(font) \(weight)")
            }
        }
        XCTAssertNotEqual(Typeface.title(.inter, 100, 40).width("NEXUS"), Typeface.title(.inter, 900, 40).width("NEXUS"))
    }

    @MainActor
    func testTextLines() {
        XCTAssertEqual(FilesModel.lines("a\r\nb\rc\n\td").map { String($0) }, ["a", "b", "c", "    d"])
    }

    /// Le délai d'une commande court tant que l'app tourne, pas pendant que le téléphone est verrouillé.
    func testPatience() {
        let start = Date(timeIntervalSince1970: 1_000_000)
        var patience = Patience(10_000, now: start)
        XCTAssertFalse(patience.isOver(now: start + 10))
        XCTAssertFalse(patience.isOver(now: start + 600), "the app was suspended")
        XCTAssertFalse(patience.isOver(now: start + 610))
        XCTAssertTrue(patience.isOver(now: start + 620))
    }

    /// Une lecture à la fois, et une réponse dépassée ne compte plus.
    func testReads() {
        let start = Date(timeIntervalSince1970: 1_000_000)
        var reads = Reads()
        XCTAssertTrue(reads.isDue("bsod", every: 5, now: start))
        let first = reads.begin("bsod", now: start)
        XCTAssertFalse(reads.isDue("bsod", every: 5, now: start + 60), "still waiting for the answer")
        let second = reads.begin("bsod", now: start + 60)
        reads.end("bsod", first)
        XCTAssertFalse(reads.isLatest("bsod", first))
        XCTAssertFalse(reads.isDue("bsod", every: 5, now: start + 90), "an old answer does not end the new read")
        reads.end("bsod", second)
        XCTAssertFalse(reads.isDue("bsod", every: 5, now: start + 64))
        XCTAssertTrue(reads.isDue("bsod", every: 5, now: start + 65))
        let third = reads.begin("bsod")
        reads.outdate("bsod")
        XCTAssertFalse(reads.isLatest("bsod", third), "the state changed from here")
        XCTAssertFalse(reads.isDue("bsod", every: 5))
        XCTAssertTrue(reads.isDue("bsod", every: 5, now: .now + 6))
    }

    func testDates() throws {
        let date = try XCTUnwrap(Calendar(identifier: .gregorian).date(from: DateComponents(year: 2026, month: 12, day: 5, hour: 9, minute: 7)))
        for _ in 0..<2 {
            XCTAssertEqual(Format.hour(date), "09:07")
            XCTAssertEqual(Format.day(date), "5 Dec")
            XCTAssertEqual(Format.weekday(date), "Sat 09:07")
        }
    }

    @MainActor
    func testScreenshot() async throws {
        let png = UIGraphicsImageRenderer(size: CGSize(width: 4, height: 2)).pngData { $0.fill(CGRect(x: 0, y: 0, width: 4, height: 2)) }
        let shot = await Shot.read(["mime": "image/png", "data": png.base64EncodedString(), "screens": "1"])
        XCTAssertEqual(try XCTUnwrap(shot).data, png)
        XCTAssertEqual(shot?.screens, "1")
        let broken = await Shot.read(["mime": "image/png", "data": "AAAA"])
        XCTAssertNil(broken)
    }

    func testAborted() {
        let stopped = Command(["status": "failed", "error": ["code": "ABORTED", "message": "Stopped from the phone."]])
        XCTAssertTrue(stopped.isAborted && stopped.isFinished)
        XCTAssertFalse(Command(["status": "failed", "error": ["code": "TIMEOUT"]]).isAborted)
        XCTAssertTrue(Agent(["device_id": "pc", "can_abort": true]).canAbort)
        XCTAssertFalse(Agent(["device_id": "pc"]).canAbort, "an agent from before ABORT")
    }

    @MainActor
    func testConsoleIsForgotten() {
        let pc = Agent(["device_id": "pc", "name": "Desktop PC"])
        let before = ShellSession.of(pc)
        XCTAssertTrue(ShellSession.of(pc) === before)
        ShellSession.clear()
        XCTAssertFalse(ShellSession.of(pc) === before)
        ShellSession.clear()
    }

    /// Le segment d'attente part de la gauche, finit à droite, et n'y revient jamais en arrière.
    func testSweep() {
        let steps = (0..<100).map { TimerBar.sweep(Double($0) / 100 * Timing.sweep) }
        XCTAssertEqual(steps[0].head, 0, accuracy: 0.001)
        XCTAssertEqual(steps[99].tail, 1, accuracy: 0.001)
        for (a, b) in zip(steps, steps.dropFirst()) { XCTAssertTrue(a.tail <= b.tail && a.head <= b.head && b.tail <= b.head) }
    }
}
