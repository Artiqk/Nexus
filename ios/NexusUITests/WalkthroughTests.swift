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
        app.textFields["code"].typeText(try pairingCode())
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
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.01, dy: 0.4)).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.6, dy: 0.4)))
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
        for _ in 0..<25 where !granted.exists && !pc.exists {
            // Le visage enregistré se présente devant le simulateur
            notify_post("com.apple.BiometricKit_Sim.pearl.match")
            _ = granted.waitForExistence(timeout: 1)
        }
        shoot("hack-\(name)-granted")
        // Seul un PC ouvert ramène à la carte ; la coche peut passer trop vite pour un Mac lent
        XCTAssertTrue(pc.waitForExistence(timeout: 10), "still locked")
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
