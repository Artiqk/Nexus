import SwiftUI
import XCTest
@testable import Nexus

/// Des captures d'états que le réseau simulé ne montre pas, ou pas assez longtemps. Rien n'est
/// comparé : les images sont jointes au rapport, à regarder à côté de celles d'Android.
@MainActor
final class StateScreenshots: XCTestCase {

    private let desktop = Agent(["device_id": "pc", "name": "Desktop PC", "status": "online", "latency_ms": 12, "agent_version": "1.2.1"])

    func testUnlockStates() async throws {
        try await shoot("hack-filling", HackScreen(model: .filling(desktop, 0.6)), after: 0)
        try await shoot("hack-face-id", HackScreen(model: .faceId(desktop)))
        try await shoot("hack-slow", HackScreen(model: .filling(desktop, 3)))
        try await shoot("hack-waiting", HackScreen(model: .waiting(desktop, code: "K7QF 2M9X 4TDR 8WNC")))
        try await shoot("hack-approved", HackScreen(model: .approvedNow(desktop)))
        let off = Agent(["device_id": "pc", "name": "Laptop", "status": "offline", "last_seen": Int(Date.now.timeIntervalSince1970 - 3600) * 1000, "agent_version": "1.2.1"])
        try await shoot("hack-offline", HackScreen(agent: off))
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

    private func shoot(_ name: String, _ view: some View, after delay: Double = 0.3) async throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first as? UIWindowScene)
        let window = UIWindow(windowScene: scene)
        let insets = scene.windows.first?.safeAreaInsets ?? .zero
        let layout = ScreenLayout(size: scene.screen.bounds.size, insets: EdgeInsets(top: insets.top, leading: 0, bottom: insets.bottom, trailing: 0))
        window.rootViewController = UIHostingController(rootView: ZStack { view; Scanlines() }.environment(\.layout, layout).ignoresSafeArea())
        window.makeKeyAndVisible()
        try await Task.sleep(for: .seconds(0.05 + delay))
        let image = UIGraphicsImageRenderer(bounds: window.bounds).image { _ in window.drawHierarchy(in: window.bounds, afterScreenUpdates: true) }
        window.isHidden = true
        let shot = XCTAttachment(image: image)
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }
}
