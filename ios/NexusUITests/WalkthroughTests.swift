import XCTest
import notify

/// Le parcours entier face au réseau simulé du serveur (npm run demo) : appairage, carte, Face ID,
/// approbation par le PC, oubli de l'appairage. Chaque écran est capturé.
final class WalkthroughTests: XCTestCase {

    private let app = XCUIApplication()

    override func setUp() {
        continueAfterFailure = false
        // L'app remplit le champ avec le dernier serveur appairé : l'adresse tapée viendrait après
        app.launchArguments = ["-last_server", ""]
    }

    /// Les pages ajoutées après la première version, en parcours séparés : relancer l'un ne refait pas
    /// les autres. Un écran manqué n'arrête pas un parcours : les suivants sont quand même capturés.
    func testTools() throws {
        _ = try enter()
        continueAfterFailure = true
        liveTools()
        network()
    }

    /// Le tri : dans un onglet, vers un autre, puis l'ordre du catalogue.
    func testSort() throws {
        _ = try enter()
        app.buttons["Sort commands"].tap()
        sleep(1)
        shoot("sort-start")
        let lock = app.buttons["Lock"], first = app.buttons["Shut down"]
        let corner = first.frame
        lock.press(forDuration: 0.3, thenDragTo: first)
        sleep(1)
        shoot("sort-moved")
        XCTAssertEqual(lock.frame.minX, corner.minX, accuracy: 2, "Lock did not take the first place")
        XCTAssertEqual(lock.frame.minY, corner.minY, accuracy: 2, "Lock did not take the first place")

        let hex = app.buttons["Lock"].coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.35))
        let intel = app.buttons["Tab INTEL"].coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        hex.press(forDuration: 0.3, thenDragTo: intel, withVelocity: .default, thenHoldForDuration: 1.5)
        sleep(1)
        shoot("sort-other-tab")
        app.buttons["Done sorting"].tap()
        sleep(1)
        shoot("sort-done")
        XCTAssertTrue(app.buttons["Tab INTEL"].isSelected, "holding on a tab did not open it")
        open("Lock")
        shoot("sort-page")
        closePage()

        app.buttons["Sort commands"].tap()
        app.buttons["Reset All"].tap()
        app.buttons["Done sorting"].tap()
        tab("POWER")
        XCTAssertTrue(app.buttons["Lock"].isHittable, "RESET ALL did not bring Lock back")
        shoot("sort-reset")
    }

    /// CORE et STRIPS, choisis dans les réglages : une page et son retour, puis le tri.
    func testMenuLayouts() throws {
        let pc = try enter()
        for (name, x) in [("core", 0.5), ("strips", 0.83)] {
            back()
            XCTAssertTrue(pc.waitForExistence(timeout: 20))
            sleep(1)
            rail("View", 0.5)
            sleep(2)
            rail("Menu layout", x)
            shoot("settings-" + name)
            rail("View", 0.17)
            sleep(2)
            // Ouvert il y a moins de 5 min : sans Face ID
            pc.tap()
            XCTAssertTrue(app.buttons["Tab POWER"].waitForExistence(timeout: 20))
            sleep(2)
            shoot("menu-" + name)
            open("Lock")
            closePage()
            for page in ["INTEL", "MEDIA", "ROUTINES"] {
                tab(page)
                shoot("menu-" + name + "-" + page)
            }
            if name == "core" {
                // L'anneau tourne d'une place : sans ouvrir la case sous le doigt, ni changer d'onglet
                tab("INTEL")
                let first = app.buttons["Profiler"], second = app.buttons["Clipboard"], seat = second.frame
                let middle = CGVector(dx: 0.5, dy: 0.4)
                first.coordinate(withNormalizedOffset: middle).press(forDuration: 0.05, thenDragTo: second.coordinate(withNormalizedOffset: middle), withVelocity: .slow, thenHoldForDuration: 0.5)
                sleep(1)
                shoot("menu-core-turned")
                XCTAssertTrue(app.buttons["Tab INTEL"].isSelected, "turning changed the tab")
                XCTAssertEqual(first.frame.midX, seat.midX, accuracy: 2, "the ring did not turn")
                XCTAssertEqual(first.frame.midY, seat.midY, accuracy: 2, "the ring did not turn")
                open("Profiler")
                closePage()
                shoot("menu-core-back")
            }
            tab("POWER")
            app.buttons["Sort commands"].tap()
            sleep(1)
            let lock = app.buttons["Lock"], first = app.buttons["Shut down"], corner = first.frame
            let from = lock.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.35)), to = first.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.35))
            from.press(forDuration: 0.3, thenDragTo: to)
            sleep(1)
            shoot("sort-" + name)
            XCTAssertEqual(lock.frame.minX, corner.minX, accuracy: 2, "Lock did not take the first place")
            XCTAssertEqual(lock.frame.minY, corner.minY, accuracy: 2, "Lock did not take the first place")
            app.buttons["Reset All"].tap()
            app.buttons["Done sorting"].tap()
        }
        back()
        XCTAssertTrue(pc.waitForExistence(timeout: 20))
        rail("View", 0.5)
        sleep(2)
        rail("Menu layout", 0.17)
    }

    /// SEC_CHAT : la croix coupe la ligne, puis ferme la page, et rien ne se rouvre.
    func testSecretChat() throws {
        _ = try enter()
        tab("NETWORK")
        open("Secure chat")
        tapHex("Secure chat")
        XCTAssertTrue(app.buttons["Cut the line"].waitForExistence(timeout: 30), "the chat did not open")
        app.textFields["cipher"].tap()
        app.textFields["cipher"].typeText("hello\n")
        sleep(3)
        shoot("chat")
        app.buttons["Cut the line"].tap()
        XCTAssertTrue(app.staticTexts["LINE CUT."].waitForExistence(timeout: 10), "the line was not cut")
        shoot("chat-cut")
        app.buttons["Close"].firstMatch.tap()
        XCTAssertFalse(app.buttons["Cut the line"].waitForExistence(timeout: 8), "the chat opened again")
        XCTAssertTrue(app.buttons["Run Secure chat"].isHittable, "the command page did not come back")
        shoot("chat-closed")
    }

    /// ABORT et KILL : le losange disparaît alors que le doigt est encore posé, et l'app continue.
    func testHolds() throws {
        _ = try enter()
        open("Shut down")
        app.buttons["TIMER"].tap()
        sleep(1)
        hex("Shut down").press(forDuration: 1)
        let abort = app.buttons["Abort the power timer"]
        XCTAssertTrue(abort.waitForExistence(timeout: 45), "holding did not start the timer")
        sleep(1)
        abort.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).press(forDuration: 3)
        XCTAssertTrue(app.buttons["Run Shut down"].waitForExistence(timeout: 20), "the page is gone after ABORT")
        XCTAssertFalse(abort.exists, "abort did not stop the timer")
        closePage()
        tab("INTEL")
        processes()
    }

    func testFiles() throws {
        _ = try enter()
        tab("INTEL")
        files()
        screenshot()
    }

    func testRoutinesAndSettings() throws {
        let pc = try enter()
        continueAfterFailure = true
        routines()
        back()
        XCTAssertTrue(pc.waitForExistence(timeout: 20))
        sleep(1)
        settings()
        // L'ouverture TRIANGLES, choisie dans les réglages ; l'app relancée redemande Face ID
        continueAfterFailure = false
        app.terminate()
        app.launch()
        XCTAssertTrue(pc.waitForExistence(timeout: 20))
        sleep(1)
        try unlock(pc, "second")
        shoot("menu-inter")
    }

    /// L'app garde l'appairage d'un parcours à l'autre : on l'oublie d'abord.
    private func unpaired(_ server: XCUIElement) throws {
        let node = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'SERVER'")).firstMatch
        for _ in 0..<40 where !server.exists && !node.exists { sleep(1) }
        if !server.exists {
            node.tap()
            XCTAssertTrue(app.buttons["Forget this pairing"].waitForExistence(timeout: 20), "the server panel did not open")
            sleep(1)
            app.buttons["Forget this pairing"].tap()
            XCTAssertTrue(app.buttons["Forget"].waitForExistence(timeout: 20))
            sleep(1)
            app.buttons["Forget"].tap()
        }
        XCTAssertTrue(server.waitForExistence(timeout: 45), "the pairing screen did not show")
    }

    /// Appaire l'app et ouvre le menu du PC de bureau.
    private func enter() throws -> XCUIElement {
        app.launch()
        let server = app.textFields["server"]
        try unpaired(server)
        sleep(1)
        server.tap()
        server.typeText("127.0.0.1:3000\n")
        let code = try pairingCode().filter { $0 != "-" }
        app.textFields["code"].typeText(String(code.prefix(4)))
        sleep(1)
        // Sur le Mac de GitHub, le clavier se ferme parfois entre les deux
        if !app.keyboards.firstMatch.exists { app.textFields["code"].tap() }
        app.textFields["code"].typeText(String(code.dropFirst(4)) + "\n")
        let pc = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'DESKTOP_PC'")).firstMatch
        XCTAssertTrue(pc.waitForExistence(timeout: 20))
        sleep(1)
        try unlock(pc, "first")
        return pc
    }

    /// LAUNCH : la liste, le filtre, une application lancée, un programme inconnu.
    func testLaunch() throws {
        _ = try enter()
        continueAfterFailure = true
        tab("INTEL")
        app.buttons["Launch an app"].tap()
        let started = app.buttons.matching(NSPredicate(format: "label CONTAINS 'started'")).firstMatch
        XCTAssertTrue(app.buttons["Audacity"].waitForExistence(timeout: 30), "the apps did not show")
        shoot("launch")
        let field = app.textFields["app"]
        field.tap()
        field.typeText("st")
        sleep(1)
        shoot("launch-filter")
        app.buttons["Steam"].tap()
        XCTAssertTrue(started.waitForExistence(timeout: 30), "Steam did not start")
        shoot("launch-started")
        field.typeText("\u{8}\u{8}clac.exe\n")
        XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label CONTAINS 'not on this PC'")).firstMatch.waitForExistence(timeout: 30), "clac.exe was not refused")
        shoot("launch-missing")
    }

    /// Sans SHELL ni EAVESDROP : le PC simulé ne les a pas.
    private func liveTools() {
        tab("INTEL")
        open("Profiler")
        tapHex("Profiler")
        sleep(6)
        shoot("profiler")
        app.swipeUp()
        sleep(1)
        shoot("profiler-down")
        app.swipeDown()
        rail("Page", 0.75)
        sleep(2)
        shoot("profiler-logs")
        back()
        sleep(1)
        closePage()
    }

    private func network() {
        tab("NETWORK")
        for (name, wait) in [("Network scan", 12), ("Port scan", 6), ("Traceroute", 12)] {
            open(name)
            tapHex(name)
            sleep(UInt32(wait))
            shoot(name)
            if name == "Network scan" {
                app.buttons["List of devices, tap to fold or open"].tap()
                sleep(1)
                shoot("Network scan folded")
            }
            back()
            sleep(1)
            closePage()
        }
    }

    /// Des pauses longues : sur le Mac de GitHub, une page met plusieurs secondes à s'ouvrir.
    private func routines() {
        tab("ROUTINES")
        app.buttons["New routine"].tap()
        sleep(4)
        shoot("routine-new")
        let name = app.textFields["routine name"]
        // Un toucher se perd si la page n'est pas encore ouverte
        for _ in 0..<3 where !app.keyboards.firstMatch.waitForExistence(timeout: 2) {
            name.tap()
            sleep(4)
        }
        name.typeText("Party\n")
        app.buttons["Add Step"].tap()
        sleep(4)
        shoot("routine-choices")
        choose("VOLUME")
        sleep(4)
        shoot("routine-level")
        press(app.buttons["Add"])
        sleep(4)
        app.buttons["Add Step"].tap()
        sleep(4)
        choose("OUTPUT")
        sleep(3)
        shoot("routine-output")
        app.buttons.matching(NSPredicate(format: "label CONTAINS[c] 'speakers'")).firstMatch.tap()
        press(app.buttons["Add"])
        sleep(4)
        app.buttons["Add Step"].tap()
        sleep(4)
        choose("LOCK")
        sleep(4)
        app.buttons.matching(NSPredicate(format: "label CONTAINS 'Volume'")).firstMatch.tap()
        sleep(4)
        shoot("routine-edit")
        press(app.buttons["Save"])
        sleep(4)
        shoot("menu-routine")
        // Créée hors de ce téléphone : elle se tient
        app.buttons["Movie"].tap()
        sleep(4)
        shoot("routine-changed")
        back()
        sleep(4)
        app.buttons["Party"].tap()
        sleep(4)
        shoot("routine")
        press(app.buttons["Run the routine"])
        usleep(300_000)
        shoot("routine-running")
        sleep(6)
        shoot("routine-done")
        press(app.buttons["Edit the routine"])
        sleep(4)
        app.buttons["Delete"].tap()
        sleep(4)
        shoot("routine-delete")
        app.buttons["Hold to delete"].coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).press(forDuration: 1)
        XCTAssertTrue(app.buttons["New routine"].waitForExistence(timeout: 45), "holding did not delete the routine")
        sleep(4)
        XCTAssertFalse(app.buttons["Party"].exists, "the routine is still in the menu")
    }

    /// Une commande d'ADD STEP : plus bas que l'écran, elle n'existe qu'une fois la liste descendue.
    private func choose(_ tag: String) {
        for _ in 0..<3 where !app.buttons[tag].exists { app.swipeUp() }
        app.buttons[tag].tap()
    }

    private func settings() {
        // Les pages de la carte, en glissant
        for (page, left) in [("SETTINGS", true), ("LOGS", true), ("SETTINGS", false), ("MAP", false)] {
            if left { app.swipeLeft() } else { app.swipeRight() }
            sleep(2)
            XCTAssertEqual(app.buttons["View"].firstMatch.value as? String, page, "the swipe did not change the page")
        }
        rail("View", 0.85)
        sleep(4)
        shoot("map-logs")
        app.buttons.matching(NSPredicate(format: "label CONTAINS ':'")).firstMatch.tap()
        sleep(2)
        shoot("log-panel")
        back()
        sleep(1)
        rail("PC", 0.35)
        sleep(2)
        shoot("map-logs-one-pc")
        rail("View", 0.5)
        sleep(1)
        shoot("settings")
        rail("Opening animation", 0.625)
        app.swipeUp()
        sleep(4)
        rail("Title font", 0.6)
        app.swipeUp()
        sleep(4)
        shoot("settings-inter")
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Hold to run'")).firstMatch.tap()
        sleep(4)
        shoot("settings-hold")
        back()
        sleep(4)
        // SETTINGS est resté ouvert derrière la page
        shoot("settings-back")
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Face ID lock'")).firstMatch.tap()
        sleep(4)
        shoot("settings-lock")
        back()
        sleep(4)
        rail("View", 0.17)
        sleep(4)
        shoot("map-inter")
    }

    private func rail(_ name: String, _ x: CGFloat) {
        app.buttons[name].firstMatch.coordinate(withNormalizedOffset: CGVector(dx: x, dy: 0.5)).tap()
        sleep(1)
    }

    func testPairUnlockForget() throws {
        app.launch()
        shoot("boot")
        let server = app.textFields["server"]
        try unpaired(server)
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
        XCTAssertTrue(pc.waitForExistence(timeout: 20))
        sleep(1)
        // Ouvert il y a moins de 5 min : le menu tout de suite, sans HACK
        pc.tap()
        XCTAssertTrue(app.buttons["Tab POWER"].waitForExistence(timeout: 20), "the open PC asked for Face ID again")
        XCTAssertFalse(app.buttons["Unlock Desktop PC"].exists)

        // L'appairage survit à un redémarrage de l'app
        app.terminate()
        app.launch()
        usleep(1_200_000)
        shoot("boot-paired")
        XCTAssertTrue(pc.waitForExistence(timeout: 20))

        // Retour par le bord gauche
        pc.tap()
        XCTAssertTrue(app.buttons["Unlock Desktop PC"].waitForExistence(timeout: 20))
        sleep(1)
        back()
        XCTAssertTrue(pc.waitForExistence(timeout: 20))
        sleep(1)

        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'SERVER'")).firstMatch.tap()
        XCTAssertTrue(app.buttons["Forget this pairing"].waitForExistence(timeout: 20))
        sleep(1)
        shoot("phone-panel")
        app.buttons["Forget this pairing"].tap()
        XCTAssertTrue(app.buttons["Forget"].waitForExistence(timeout: 20))
        sleep(1)
        shoot("forget-panel")
        app.buttons["Forget"].tap()
        XCTAssertTrue(server.waitForExistence(timeout: 45))
    }

    private func unlock(_ pc: XCUIElement, _ name: String) throws {
        pc.tap()
        let button = app.buttons["Unlock Desktop PC"]
        XCTAssertTrue(button.waitForExistence(timeout: 20))
        sleep(1)
        shoot("hack-" + name)
        button.tap()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        // La première fois, iOS demande d'autoriser Face ID
        let allow = springboard.alerts.buttons.element(boundBy: 1)
        if name == "first", allow.waitForExistence(timeout: 10) {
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
        XCTAssertTrue(menu.waitForExistence(timeout: 45), "still locked")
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
        XCTAssertTrue(app.staticTexts["Simulator response: nothing was run on a real PC."].waitForExistence(timeout: 20), "no result in the panel")
        sleep(1)
        shoot("lock-panel")
        back()
        sleep(1)
        // Glisser de côté : la commande suivante
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.72)).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.72)))
        XCTAssertTrue(app.buttons["Run Jammer"].waitForExistence(timeout: 20), "swipe did not change the command")
        // Sur une page à modes, glisser change d'abord le mode
        sleep(1)
        let mode = app.buttons["MODE"]
        XCTAssertEqual(mode.value as? String, "BLACKOUT")
        shoot("jammer-blackout")
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.8, dy: 0.72)).press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.2, dy: 0.72)))
        sleep(1)
        XCTAssertEqual(mode.value as? String, "BSOD", "swipe did not change the mode")
        hex("Jammer").press(forDuration: 1)
        sleep(4)
        shoot("jammer-live")
        XCTAssertFalse(mode.exists, "the modes stayed while the jammer was on")
        tapHex("Jammer")
        XCTAssertTrue(mode.waitForExistence(timeout: 20), "a tap did not stop the jammer")
        shoot("jammer-stopped")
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
        XCTAssertTrue(abort.waitForExistence(timeout: 45), "holding did not start the timer")
        sleep(1)
        shoot("shutdown-countdown")
        closePage()
        shoot("menu-countdown")
        open("Shut down")
        abort.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).press(forDuration: 1)
        XCTAssertTrue(abort.waitForNonExistence(timeout: 45), "abort did not stop the timer")
        shoot("shutdown-aborted")
        closePage()

        tab("MEDIA")
        shoot("menu-media")
        // Un toucher lance sur place ; tenue, la case ouvre sa page
        app.buttons["Next track"].tap()
        usleep(200_000)
        shoot("media-sent")
        sleep(3)
        XCTAssertFalse(app.buttons["Run Next track"].exists, "a tap opened the page of Next track")
        shoot("media-after")
        app.buttons["Next track"].press(forDuration: 1.2)
        XCTAssertTrue(app.buttons["Run Next track"].waitForExistence(timeout: 20), "holding did not open the page of Next track")
        sleep(1)
        shoot("media-next")
        closePage()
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

        tab("PRANK")
        shoot("menu-prank")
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

        tab("INTEL")
        shoot("menu-intel")
        open("Clipboard")
        shoot("clipboard")
        closePage()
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
        // Un second toucher ouvre le fichier, le fond ne le choisit plus
        app.buttons["notes.txt"].tap()
        see("READ ONLY")
        shoot("files-text")
        back()
        sleep(1)
        XCTAssertTrue(app.buttons["notes.txt"].isSelected)
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.6)).tap()
        sleep(1)
        XCTAssertFalse(app.buttons["notes.txt"].isSelected, "the background did not unselect the file")
        shoot("files-unselected")
        app.buttons["Tick notes.txt"].tap()
        app.buttons["Tick budget.csv"].tap()
        sleep(1)
        shoot("files-ticked")
        action(0.5, 0.28).tap()
        usleep(700_000)
        shoot("transfer-running")
        XCTAssertTrue(anything("All files saved").waitForExistence(timeout: 30), "the transfer did not finish")
        sleep(1)
        shoot("transfer-done")
        back()
        sleep(1)

        // La photo est dans Pictures : la recherche part du dossier de l'utilisateur
        back()
        // Sur un Mac lent, un geste se perd pendant le passage de la page d'avant
        if !app.buttons["Pictures"].waitForExistence(timeout: 15) { back() }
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
        app.buttons["cat.jpg"].tap()
        see("cat.jpg, pinch")
        shoot("files-image")
        back()
        sleep(1)
        action(0.12, 0.72).tap()
        XCTAssertTrue(app.textFields["new name"].waitForExistence(timeout: 20))
        sleep(1)
        shoot("files-rename")
        app.textFields["new name"].typeText("dog\n")
        waitFor("dog.jpg")
        sleep(1)
        action(0.88, 0.72).press(forDuration: 1)
        XCTAssertTrue(app.buttons["dog.jpg"].waitForNonExistence(timeout: 45), "holding did not delete the file")
        sleep(1)
        shoot("files-deleted")
        // Fin de la recherche, puis retour à la commande
        back()
        waitFor("Documents")
        sleep(1)
        back()
        XCTAssertTrue(app.buttons["Run Files"].waitForExistence(timeout: 20))
        sleep(1)
        closePage()
    }

    private func screenshot() {
        open("Screenshot")
        shoot("screenshot")
        tapHex("Screenshot")
        let picture = app.buttons["Screenshot, tap to open it"]
        XCTAssertTrue(picture.waitForExistence(timeout: 45))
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
        if allow.waitForExistence(timeout: 30) { allow.tap() }
        sleep(2)
        shoot("shot-saving")
        XCTAssertTrue(app.staticTexts["saved · Photos"].waitForExistence(timeout: 45), "the screenshot was not saved")
        shoot("shot-saved")
        back()
        sleep(1)
        closePage()
    }

    private func processes() {
        open("Profiler")
        tapHex("Profiler")
        sleep(3)
        rail("Page", 0.5)
        let program = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'chrome.exe'")).firstMatch
        expect(program, "chrome.exe")
        shoot("processes")
        program.tap()
        sleep(1)
        shoot("processes-chosen")
        app.buttons["Kill chrome.exe"].coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).press(forDuration: 2)
        see("closed · ")
        shoot("processes-killed")
        back()
        sleep(1)
        closePage()
    }

    /// Un hexagone d'actions de FILES : TRANSFER en haut, RENAME à gauche, DELETE à droite.
    private func action(_ x: CGFloat, _ y: CGFloat) -> XCUICoordinate { anything("File actions").coordinate(withNormalizedOffset: CGVector(dx: x, dy: y)) }

    private func anything(_ label: String) -> XCUIElement { app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch }

    private func waitFor(_ button: String) { expect(app.buttons[button], button) }

    /// Une page plein écran, d'après une partie de ce qu'elle dit.
    private func see(_ part: String) {
        expect(app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", part)).firstMatch, part)
        sleep(1)
    }

    private func expect(_ element: XCUIElement, _ name: String) {
        if element.waitForExistence(timeout: 45) { return }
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
        XCTAssertTrue(cell.waitForExistence(timeout: 20), name + " is not in the menu")
        cell.tap()
        XCTAssertTrue(app.buttons["Run " + name].waitForExistence(timeout: 20), name + " did not open")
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
        XCTAssertTrue(app.buttons["Tab POWER"].waitForExistence(timeout: 20), "back did not reach the menu")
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
        wait(for: [done], timeout: 60)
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
