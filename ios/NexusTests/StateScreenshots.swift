import SwiftUI
import XCTest
@testable import Nexus

/// Des captures d'états que le réseau simulé ne montre pas, ou pas assez longtemps. Rien n'est
/// comparé : les images sont jointes au rapport, à regarder à côté de celles d'Android.
@MainActor
final class StateScreenshots: XCTestCase {

    private let desktop = Agent(["device_id": "pc", "name": "Desktop PC", "status": "online", "latency_ms": 12, "agent_version": "1.2.1"])

    func testUnlockStates() async throws {
        try await shoot("hack-sent", HackScreen(model: .sent(desktop, ago: 0)), after: 0)
        try await shoot("hack-face-id", HackScreen(model: .faceId(desktop)))
        try await shoot("hack-slow", HackScreen(model: .sent(desktop, ago: 3)))
        try await shoot("hack-waiting", HackScreen(model: .waiting(desktop, code: "K7QF 2M9X 4TDR 8WNC")))
        try await shoot("hack-approved", HackScreen(model: .approvedNow(desktop)))
        let off = Agent(["device_id": "pc", "name": "Laptop", "status": "offline", "last_seen": Int(Date.now.timeIntervalSince1970 - 3600) * 1000, "agent_version": "1.2.1"])
        try await shoot("hack-offline", HackScreen(agent: off))
        // Touchée, toujours hors ligne : l'éclair clignote et doit revenir
        let tapped = HackModel(off)
        Task {
            try await Task.sleep(for: .seconds(0.3))
            tapped.check()
        }
        try await shoot("hack-still-offline", HackScreen(model: tapped), after: 1.5)
    }

    /// Le doigt posé, puis levé aussitôt : l'écran est encore en négatif, et ne le reste pas.
    func testTapInverts() async throws {
        defer { Session.shared.catalogue = nil }
        Session.shared.catalogue = Catalogue(["categories": [["id": "power", "label": "Power", "icon": "power"]],
                                              "commands": [["cmd_id": "ping", "category": "power", "label": "Ping", "icon": "computer"]]])
        let model = CommandModel(Agent(["device_id": "pc", "name": "Desktop PC", "status": "online", "agent_version": "1.2.1", "commands": ["ping"]]))
        model.menuOpen = false
        try await shoot("command-rest", CommandsScreen(model: model))
        // La page qui paraît remet la carte au repos : le doigt se pose ensuite
        Task {
            try await Task.sleep(for: .seconds(0.3))
            model.press(true)
        }
        try await shoot("command-inverted", CommandsScreen(model: model), after: 0.8)
        model.press(true)
        model.press(false)
        XCTAssertTrue(model.inverted)
        try await Task.sleep(for: .seconds(1))
        XCTAssertFalse(model.inverted)
    }

    /// Une version de l'agent attend : la marque sur la carte, la case et l'onglet, puis la page.
    func testUpdateStates() async throws {
        defer { Session.shared.catalogue = nil }
        Session.shared.catalogue = Catalogue(["categories": [["id": "power", "label": "Power", "icon": "standby"]],
                                              "commands": [["cmd_id": "agent_update", "category": "power", "label": "Update", "icon": "update", "confirm": true, "hidden": true,
                                                            "parameters": [["name": "version", "type": "string"]]]]])
        let late = Agent(["device_id": "pc", "name": "Desktop PC", "status": "online", "latency_ms": 1, "agent_version": "1.5.0", "update": "1.6.0", "commands": ["agent_update"]])
        try await shoot("update-map", AgentMap(agents: [late, desktop], reachable: true, serverLine: "18 ms", onAgent: { _ in }, onServer: {}))
        let model = CommandModel(late)
        try await shoot("update-menu", CommandsScreen(model: model))
        model.menuOpen = false
        try await shoot("update-page", CommandsScreen(model: model))
    }

    /// La vague d'envoi, au départ puis plus loin, dans ses deux styles.
    func testSendWave() async throws {
        defer { UserDefaults.standard.removeObject(forKey: "wave_style") }
        let c = CGPoint(x: UIScreen.main.bounds.midX, y: UIScreen.main.bounds.midY)
        for (style, name) in [(1, "wave-lines"), (2, "wave-triangles")] {
            Prefs.waveStyle = style
            for moment in [0.05, 0.12, 0.28] {
                try await shoot("\(name)-\(Int(moment * 1000))", ZStack { HexBackdrop(origin: c); MainHex().position(c); SendWave(origin: c, start: .now) }, frozenAt: moment)
                // Depuis une petite case du menu, hors du pavage
                let cell = CGPoint(x: c.x, y: 299)
                try await shoot("\(name)-menu-\(Int(moment * 1000))", ZStack { HexBackdrop(origin: c); SendWave(origin: cell, start: .now, grid: c, radius: 52) }, frozenAt: moment)
            }
        }
    }

    /// L'ouverture en onde, dans ses deux styles : une page qui paraît, puis une page qui s'en va.
    func testOpeningWave() async throws {
        let size = UIScreen.main.bounds.size, c = CGPoint(x: size.width / 2, y: size.height / 2)
        for (wave, name) in [(OpeningWave.tiles, "opening-wave"), (.triangles, "opening-triangles")] {
            for (opening, moment) in [(true, 0.1), (true, 0.35), (true, 0.6), (false, 0.35)] {
                let run = HexRun(id: UUID(), center: c, from: opening ? 0 : 1, to: opening ? 1 : 0, length: wave.length, curve: Timing.inOutLayer, wave: wave) {}
                try await shoot("\(name)-\(opening ? "in" : "out")-\(Int(moment * 1000))", ZStack {
                    HexBackdrop(origin: c)
                    HexReveal(run: run) { Palette.alerte }
                }, frozenAt: moment)
            }
        }
    }

    /// Les six onglets, la page PROCESSES du PROFILER et le rail des logs.
    func testCategories() async throws {
        defer {
            Session.shared.catalogue = nil
            Session.shared.agents = []
        }
        let tabs = [["power", "standby"], ["network", "router"], ["intel", "spider"], ["media", "play"], ["prank", "prank"]].map { ["id": $0[0], "label": $0[0].capitalized, "icon": $0[1]] }
        let pranks = [["message_box", "Whisper", "popup"], ["open_url", "Open_url", "open_url"], ["screamer", "Screamer", "screamer"]]
        // PRANK en tête : le menu s'ouvre sur son premier onglet
        Session.shared.catalogue = Catalogue(["categories": [tabs[4]] + tabs[0..<4], "commands": pranks.map { ["cmd_id": $0[0], "category": "prank", "label": $0[1], "icon": $0[2]] }])
        try await shoot("menu-prank", CommandsScreen(model: CommandModel(Agent(["device_id": "pc", "name": "Desktop PC", "status": "online", "commands": pranks.map { $0[0] }]))))

        let model = ProcessesModel(Agent(["device_id": "pc", "name": "Desktop PC", "status": "online", "commands": ["process_list", "process_kill"]]))
        model.show(["processes": (0..<20).map { ["name": "program\($0).exe", "count": 2, "cpu_percent": Double(20 - $0), "ram_mb": 300, "path": "C:\\Apps\\program.exe", "killable": true] as Json }])
        try await shoot("processes-list", processes(model))
        model.choose(model.rows[7])
        try await shoot("processes-chosen", processes(model))
        model.startHold()
        try await shoot("processes-hold", processes(model), after: 0.1)
        model.endHold()

        Session.shared.agents = ["Desktop PC", "Laptop", "Living room", "Office", "Garage"].map { Agent(["device_id": $0, "name": $0, "status": "online"]) }
        try await shoot("logs-rail", AllLogs().padding(.vertical, 100))
    }

    /// Les dispositions CORE et STRIPS : une page courte, une longue, et MEDIA avec ses cases qui partent d'un toucher.
    func testMenuLayouts() async throws {
        defer {
            Session.shared.catalogue = nil
            UserDefaults.standard.removeObject(forKey: "menu_layout")
        }
        let pages: [(String, String, [[String]])] = [
            ("intel", "spider", [["profile", "Profiler", "profiler"], ["eavesdrop", "Eavesdrop", "microphone"], ["clipboard_set", "Clipboard", "clipboard"], ["file_list", "Files", "files"],
                                 ["shell", "Shell", "cmd"], ["screenshot", "Screenshot", "screenshot"], ["lock", "Lock", "lock"]]),
            ("prank", "prank", [["message_box", "Whisper", "popup"], ["open_url", "Open_url", "open_url"], ["screamer", "Screamer", "screamer"]]),
            ("media", "play", [["media_previous", "Previous", "media_previous"], ["media_play_pause", "Play_pause", "media_play_pause"], ["media_next", "Next", "media_next"],
                               ["mute", "Mute", "audio_mute"], ["volume_set", "Volume", "audio_high"], ["audio_output_set", "Output", "audio_output"]]),
        ]
        for (layout, name) in [(MenuLayout.core, "core"), (.strips, "strips")] {
            Prefs.menuLayout = layout
            for (id, icon, commands) in pages {
                Session.shared.catalogue = Catalogue(["categories": [["id": id, "label": id.capitalized, "icon": icon]],
                                                      "commands": commands.map { ["cmd_id": $0[0], "category": id, "label": $0[1], "icon": $0[2]] }])
                try await shoot("menu-\(name)-\(id)", CommandsScreen(model: CommandModel(Agent(["device_id": "pc", "name": "Desktop PC", "status": "online", "commands": commands.map { $0[0] }]))))
            }
        }
    }

    private func processes(_ model: ProcessesModel) -> some View { ProcessesPage(model: model).padding(.top, 170).background(Palette.noir) }

    func testServerUnreachable() async throws {
        defer {
            Session.shared.forget()
            // Sinon le parcours trouverait cette adresse dans le champ
            UserDefaults.standard.removePersistentDomain(forName: Bundle.main.bundleIdentifier!)
        }
        try Session.shared.start(Pairing(server: "http://127.0.0.1:1", token: "none", deviceId: "phone", name: "iPhone"))
        Session.shared.agents = [desktop]
        try await shoot("map-unreachable", HomeScreen().environment(\.front, true), after: 5)
    }

    private func shoot(_ name: String, _ view: some View, after delay: Double = 0.3, frozenAt moment: Double? = nil) async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first as? UIWindowScene)
        let window = UIWindow(windowScene: scene)
        let insets = scene.windows.first?.safeAreaInsets ?? .zero
        let layout = ScreenLayout(size: scene.screen.bounds.size, insets: EdgeInsets(top: insets.top, leading: 0, bottom: insets.bottom, trailing: 0))
        window.rootViewController = UIHostingController(rootView: ZStack { view; Scanlines() }.environment(\.layout, layout).ignoresSafeArea())
        // À l'arrêt, les animations partent mais n'avancent qu'avec timeOffset
        if moment != nil {
            window.layer.speed = 0
            window.layer.timeOffset = 1
        }
        window.makeKeyAndVisible()
        try await Task.sleep(for: .seconds(0.05 + delay))
        if let moment { window.layer.timeOffset += moment }
        let image = UIGraphicsImageRenderer(bounds: window.bounds).image { _ in window.drawHierarchy(in: window.bounds, afterScreenUpdates: true) }
        window.isHidden = true
        let shot = XCTAttachment(image: image)
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }
}
