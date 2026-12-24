import XCTest
import notify

/// Le parcours entier face au réseau simulé du serveur (npm run demo) : appairage, carte, Face ID,
/// approbation par le PC, oubli de l'appairage. Chaque écran est capturé.
final class WalkthroughTests: XCTestCase {

    private let app = XCUIApplication()

    override func setUp() { continueAfterFailure = false }

    func testPairUnlockForget() throws {
        app.launch()
        shoot("boot")
        let server = app.textFields["server"]
        XCTAssertTrue(server.waitForExistence(timeout: 20))
        sleep(1)
        shoot("pairing-empty")

        server.tap()
        server.typeText("nexus.example.com")
        shoot("pairing-refused")
        server.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 17))
        server.typeText("127.0.0.1:3000\n")
        // En deux fois : l'app ajoute le tiret après la quatrième lettre, et une frappe instantanée se perd pendant ce temps
        let code = try pairingCode().filter { $0 != "-" }
        app.textFields["code"].typeText(String(code.prefix(4)))
        sleep(1)
        app.textFields["code"].typeText(String(code.dropFirst(4)))
        shoot("pairing-keyboard")
        // Toucher le fond ferme le clavier
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
        sleep(1)
        shoot("pairing-ready")
        // Par la touche du clavier : la coche doit être au centre même quand il se ferme
        app.textFields["code"].tap()
        app.textFields["code"].typeText("\n")
        usleep(500_000)
        shoot("pairing-done")

        let pc = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'DESKTOP_PC'")).firstMatch
        XCTAssertTrue(pc.waitForExistence(timeout: 20))
        sleep(1)
        shoot("map")

        try unlock(pc, "first")
        commands()
        back()
        XCTAssertTrue(pc.waitForExistence(timeout: 5))
        sleep(1)
        // Déjà approuvé : ACCESS GRANTED sans repasser par le code
        try unlock(pc, "second")

        // L'appairage survit à un redémarrage de l'app
        app.terminate()
        app.launch()
        usleep(1_200_000)
        shoot("boot-paired")
        XCTAssertTrue(pc.waitForExistence(timeout: 20))

        // Retour par le bord gauche
        pc.tap()
        XCTAssertTrue(app.buttons["Unlock Desktop PC"].waitForExistence(timeout: 5))
        sleep(1)
        back()
        XCTAssertTrue(pc.waitForExistence(timeout: 5))
        sleep(1)

        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'SERVER'")).firstMatch.tap()
        XCTAssertTrue(app.buttons["Forget this pairing"].waitForExistence(timeout: 5))
        sleep(1)
        shoot("phone-panel")
        app.buttons["Forget this pairing"].tap()
        XCTAssertTrue(app.buttons["Forget"].waitForExistence(timeout: 5))
        sleep(1)
        shoot("forget-panel")
        app.buttons["Forget"].tap()
        XCTAssertTrue(server.waitForExistence(timeout: 10))
    }

    private func unlock(_ pc: XCUIElement, _ name: String) throws {
        pc.tap()
        let button = app.buttons["Unlock Desktop PC"]
        XCTAssertTrue(button.waitForExistence(timeout: 5))
        sleep(1)
        shoot("hack-" + name)
        button.tap()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        // La première fois, iOS demande d'autoriser Face ID
        let allow = springboard.alerts.buttons.element(boundBy: 1)
        if name == "first", allow.waitForExistence(timeout: 5) {
            shoot("face-id-permission")
            allow.tap()
        }
        let granted = app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", name == "first" ? "PHONE APPROVED" : "ACCESS GRANTED")).firstMatch
        let menu = app.buttons["Tab POWER"]
        for _ in 0..<25 where !granted.exists && !menu.exists {
            // Le visage enregistré se présente devant le simulateur
            notify_post("com.apple.BiometricKit_Sim.pearl.match")
            _ = granted.waitForExistence(timeout: 1)
        }
        shoot("hack-\(name)-granted")
        // Seul un PC ouvert mène au menu ; la coche peut passer trop vite pour un Mac lent
        XCTAssertTrue(menu.waitForExistence(timeout: 10), "still locked")
        sleep(2)
    }

    // MARK: - Le menu et les commandes

    private func commands() {
        shoot("menu-power")

        open("Lock")
        shoot("lock")
        tapHex("Lock")
        finished("lock", within: 10)
        sleep(1)
        shoot("lock-done")
        press(app.buttons["DETAILS"])
        XCTAssertTrue(app.staticTexts["Simulator response: nothing was run on a real PC."].waitForExistence(timeout: 5), "no result in the panel")
        sleep(1)
        shoot("lock-panel")
        back()
        sleep(1)
        // Glisser de côté : la commande suivante
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.72)).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.72)))
        XCTAssertTrue(app.buttons["Run Blackout"].waitForExistence(timeout: 5), "swipe did not change the command")
        sleep(1)
        tapHex("Blackout")
        sleep(4)
        shoot("blackout-off")
        tapHex("Blackout")
        sleep(3)
        shoot("blackout-on")
        closePage()

        // HOLD TO RUN, avec une minuterie : l'horloge, puis ABORT
        open("Shut down")
        app.buttons["TIMER"].tap()
        sleep(1)
        shoot("shutdown-timer")
        tapHex("Shut down")
        usleep(500_000)
        shoot("shutdown-not-held")
        hex("Shut down").press(forDuration: 1)
        let abort = app.buttons["Abort the power timer"]
        XCTAssertTrue(abort.waitForExistence(timeout: 10), "holding did not start the timer")
        sleep(1)
        shoot("shutdown-countdown")
        closePage()
        shoot("menu-countdown")
        open("Shut down")
        abort.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).press(forDuration: 1)
        XCTAssertTrue(abort.waitForNonExistence(timeout: 10), "abort did not stop the timer")
        shoot("shutdown-aborted")
        closePage()

        open("BSOD")
        hex("BSOD").press(forDuration: 1)
        sleep(4)
        shoot("bsod-live")
        tapHex("BSOD")
        sleep(2)
        closePage()

        tab("MEDIA")
        shoot("menu-media")
        open("Volume")
        shoot("volume")
        // Le curseur porte le nom du paramètre, et SwiftUI ne lui donne pas de type sûr
        app.descendants(matching: .any)["Level"].firstMatch.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.65)).tap()
        tapHex("Volume")
        finished("volume", within: 10)
        sleep(1)
        shoot("volume-done")
        closePage()
        open("Audio output")
        sleep(1)
        shoot("output")
        closePage()

        tab("INTEL")
        shoot("menu-intel")
        open("Whisper")
        shoot("whisper")
        // Rien de tapé : le clavier s'ouvre
        tapHex("Whisper")
        sleep(1)
        shoot("whisper-empty")
        app.textFields["parameter"].typeText("Follow the white rabbit")
        shoot("whisper-typing")
        app.textFields["parameter"].typeText("\n")
        finished("whisper", within: 10)
        sleep(1)
        shoot("whisper-done")
        closePage()
        open("Clipboard")
        shoot("clipboard")
        closePage()

        tab("NETWORK")
        open("Port scan")
        tapHex("Port scan")
        usleep(1_600_000)
        shoot("portscan-waiting")
        finished("port scan", within: 25)
        press(app.buttons["DETAILS"])
        sleep(1)
        shoot("portscan-panel")
        back()
        sleep(1)
        closePage()

        tab("ROUTINES")
        shoot("menu-routines")
        tab("LOGS")
        sleep(1)
        shoot("menu-logs")
        app.buttons.matching(NSPredicate(format: "label CONTAINS 'Whisper' AND label CONTAINS ':'")).firstMatch.tap()
        sleep(2)
        shoot("log-panel")
        back()
        sleep(1)
    }

    /// Une case du menu, jusqu'à la page posée.
    private func open(_ name: String) {
        let cell = app.buttons[name]
        XCTAssertTrue(cell.waitForExistence(timeout: 5), name + " is not in the menu")
        cell.tap()
        XCTAssertTrue(app.buttons["Run " + name].waitForExistence(timeout: 5), name + " did not open")
        sleep(1)
    }

    /// La réponse du PC est arrivée. Sinon, l'échec dit ce que l'écran montrait : le journal du run
    /// n'a rien d'autre.
    private func finished(_ name: String, within seconds: TimeInterval) {
        if app.buttons["DETAILS"].waitForExistence(timeout: seconds) { return }
        shoot(name + "-stuck")
        let seen = app.descendants(matching: .any).allElementsBoundByIndex.map { $0.label + (($0.value as? String).map { "=" + $0 } ?? "") }.filter { !$0.isEmpty }
        XCTFail(name + " did not finish; on screen: " + seen.joined(separator: " | "))
    }

    /// De la page d'une commande au menu.
    private func closePage() {
        back()
        XCTAssertTrue(app.buttons["Tab POWER"].waitForExistence(timeout: 5), "back did not reach the menu")
        sleep(1)
    }

    private func tab(_ name: String) {
        app.buttons["Tab " + name].tap()
        sleep(1)
    }

    /// Le geste est lu par la page entière, pas par l'icône : on touche son milieu.
    private func hex(_ name: String) -> XCUICoordinate { app.buttons["Run " + name].coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)) }
    private func tapHex(_ name: String) { hex(name).tap() }
    private func press(_ element: XCUIElement) { element.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap() }

    /// Retour par le bord gauche.
    private func back() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.4)).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.6, dy: 0.4)))
    }

    /// Un code « Application », comme le tableau de bord en crée.
    private func pairingCode() throws -> String {
        var request = URLRequest(url: URL(string: "http://127.0.0.1:3001/api/pairing-codes")!)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("1", forHTTPHeaderField: "x-nexus-admin")
        request.httpBody = Data(#"{"type":"application","name":"iPhone"}"#.utf8)
        var answer: Data?
        let done = expectation(description: "pairing code")
        URLSession.shared.dataTask(with: request) { data, _, _ in
            answer = data
            done.fulfill()
        }.resume()
        wait(for: [done], timeout: 10)
        let json = try JSONSerialization.jsonObject(with: XCTUnwrap(answer)) as? [String: Any]
        return try XCTUnwrap(json?["code"] as? String)
    }

    private func shoot(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }
}
