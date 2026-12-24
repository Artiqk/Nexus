import XCTest
import notify

/// Le parcours entier face au réseau simulé du serveur (npm run demo) : appairage, carte, Face ID,
/// approbation par le PC, oubli de l'appairage. Chaque écran est capturé.
final class WalkthroughTests: XCTestCase {

    private let app = XCUIApplication()

    override func setUp() { continueAfterFailure = false }

    func testDiag() throws { // TEMP
        app.launch()
        let server = app.textFields["server"]
        XCTAssertTrue(server.waitForExistence(timeout: 20))
        sleep(1)
        server.tap()
        server.typeText("127.0.0.1:3000\n")
        let code = try pairingCode().filter { $0 != "-" }
        app.textFields["code"].typeText(String(code.prefix(4)))
        sleep(1)
        app.textFields["code"].typeText(String(code.dropFirst(4)) + "\n")
        let pc = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'DESKTOP_PC'")).firstMatch
        XCTAssertTrue(pc.waitForExistence(timeout: 20))
        sleep(1)
        try unlock(pc, "first")
        var log = "", since = Date.now
        func say(_ text: String) { log += String(format: "[%.1f] ", Date.now.timeIntervalSince(since)) + text + " | "; since = .now }
        let overlay = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Opening animation'")).firstMatch
        say("overlay \(overlay.exists)")
        for i in 1...4 {
            let cell = app.buttons["Lock"]
            say("cell \(cell.exists) hittable \(cell.exists && cell.isHittable) \(cell.exists ? "\(cell.frame)" : "")")
            if cell.exists { cell.tap() }
            say("tapped")
            shoot("diag-\(i)")
            let open = app.buttons["Run Lock"].waitForExistence(timeout: 12)
            say("open \(open) overlay \(overlay.exists)")
            shoot("diag-\(i)-after")
            if open { break }
        }
        say(app.debugDescription)
        XCTFail(log)
    }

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
        files()
        screenshot()
        processes()

        tab("NETWORK")
        open("Port scan")
        tapHex("Port scan")
        usleep(1_600_000)
        shoot("portscan-waiting")
        finished("port scan", within: 25)
        sleep(1)
        shoot("portscan")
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

    /// Un dossier, un texte, deux fichiers transférés, une recherche, une image, RENAME et DELETE.
    private func files() {
        open("Files")
        tapHex("Files")
        waitFor("Documents")
        shoot("files-root")
        app.buttons["Documents"].tap()
        waitFor("notes.txt")
        app.buttons["notes.txt"].tap()
        sleep(1)
        shoot("files-chosen")
        action(0.5, 0.25).tap()
        see("READ ONLY")
        shoot("files-text")
        back()
        app.buttons["notes.txt"].tap()
        app.buttons["Tick notes.txt"].tap()
        app.buttons["Tick budget.csv"].tap()
        sleep(1)
        shoot("files-ticked")
        action(0.5, 0.75).tap()
        usleep(700_000)
        shoot("transfer-running")
        XCTAssertTrue(anything("All files saved").waitForExistence(timeout: 30), "the transfer did not finish")
        sleep(1)
        shoot("transfer-done")
        back()
        sleep(1)

        // La photo est dans Pictures : la recherche part du dossier de l'utilisateur
        back()
        waitFor("Pictures")
        sleep(1)
        app.buttons["Search"].tap()
        app.textFields["search"].typeText("cat\n")
        waitFor("cat.jpg")
        shoot("files-search")
        app.buttons["cat.jpg"].tap()
        waitFor("Tick cat.jpg")
        sleep(1)
        shoot("files-found")
        action(0.5, 0.25).tap()
        see("cat.jpg, pinch")
        shoot("files-image")
        back()
        sleep(1)
        action(0.2, 0.5).tap()
        XCTAssertTrue(app.textFields["new name"].waitForExistence(timeout: 5))
        sleep(1)
        shoot("files-rename")
        app.textFields["new name"].typeText("dog\n")
        waitFor("dog.jpg")
        sleep(1)
        action(0.8, 0.5).press(forDuration: 1)
        XCTAssertTrue(app.buttons["dog.jpg"].waitForNonExistence(timeout: 10), "holding did not delete the file")
        sleep(1)
        shoot("files-deleted")
        // Fin de la recherche, puis retour à la commande
        back()
        waitFor("Documents")
        sleep(1)
        back()
        XCTAssertTrue(app.buttons["Run Files"].waitForExistence(timeout: 5))
        sleep(1)
        closePage()
    }

    private func screenshot() {
        open("Screenshot")
        shoot("screenshot")
        tapHex("Screenshot")
        let picture = app.buttons["Screenshot, tap to open it"]
        XCTAssertTrue(picture.waitForExistence(timeout: 10))
        sleep(1)
        shoot("shot")
        picture.tap()
        see("Screenshot, pinch")
        shoot("shot-open")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.6, dy: 0.5)).doubleTap()
        sleep(1)
        shoot("shot-zoomed")
        back()
        sleep(1)
        app.buttons["Save"].tap()
        // La première fois, iOS demande d'autoriser l'ajout aux photos
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.buttons.element(boundBy: 1)
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        XCTAssertTrue(app.staticTexts["saved · Photos"].waitForExistence(timeout: 10), "the screenshot was not saved")
        shoot("shot-saved")
        back()
        sleep(1)
        closePage()
    }

    private func processes() {
        open("Processes")
        tapHex("Processes")
        let program = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'chrome.exe'")).firstMatch
        expect(program, "chrome.exe")
        shoot("processes")
        program.tap()
        sleep(1)
        shoot("processes-chosen")
        app.buttons["Kill chrome.exe"].coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).press(forDuration: 1)
        see("closed · ")
        shoot("processes-killed")
        back()
        sleep(1)
        closePage()
    }

    /// Une partie de l'hexagone d'actions de FILES.
    private func action(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate { anything("File actions").coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)) }

    private func anything(_ label: String) -> XCUIElement { app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch }

    private func waitFor(_ button: String) { expect(app.buttons[button], button) }

    /// Une page plein écran, d'après une partie de ce qu'elle dit.
    private func see(_ part: String) {
        expect(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", part)).firstMatch, part)
        sleep(1)
    }

    private func expect(_ element: XCUIElement, _ name: String) {
        if element.waitForExistence(timeout: 15) { return }
        shoot("missing " + name)
        // Une commande refusée : son Panel dit pourquoi
        let failed = app.buttons.matching(NSPredicate(format: "label CONTAINS 'FAILED'")).firstMatch
        if failed.exists {
            press(failed)
            sleep(1)
            shoot("missing " + name + " why")
        }
        XCTFail(name + " did not show")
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
