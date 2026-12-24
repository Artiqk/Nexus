import SwiftUI

@main
struct NexusApp: App {
    var body: some Scene {
        WindowGroup { RootView() }
    }
}

/// L'écran entier et la place des barres d'iOS, que chaque page lit pour se ranger autour du centre.
struct ScreenLayout: Equatable {
    var size = CGSize(width: 390, height: 844)
    var insets = EdgeInsets()
    var center: CGPoint { CGPoint(x: size.width / 2, y: size.height / 2) }
}

extension EnvironmentValues {
    @Entry var layout = ScreenLayout()
    /// Vrai pour la page de devant, tant que l'app est à l'écran : seule elle interroge le serveur.
    @Entry var front = false
}

struct RootView: View {
    @State private var router = Router.shared
    @Environment(\.scenePhase) private var phase

    var body: some View {
        GeometryReader { geo in
            let insets = geo.safeAreaInsets
            let layout = ScreenLayout(size: CGSize(width: geo.size.width + insets.leading + insets.trailing, height: geo.size.height + insets.top + insets.bottom), insets: insets)
            ZStack {
                Color.black
                ForEach(router.pages) { page in
                    let last = page.id == router.pages.last?.id
                    let front = page.id == router.front
                    PageView(screen: page.screen)
                        .modifier(HexZoom(run: last ? router.zoom : nil, layout: layout))
                        .environment(\.front, front && phase != .background)
                        // La page du dessous ne se dessine que pendant le passage
                        .opacity(last || router.zoom != nil ? 1 : 0)
                        .allowsHitTesting(front)
                        .accessibilityHidden(!front)
                }
                PanelHost(panel: router.panel)
                Scanlines()
            }
            .environment(\.layout, layout)
            .frame(width: layout.size.width, height: layout.size.height)
            .ignoresSafeArea()
        }
        // Le clavier recouvre la page sans la pousser : le pavage ne bouge pas
        .ignoresSafeArea(.keyboard)
        .simultaneousGesture(DragGesture(minimumDistance: 20, coordinateSpace: .global).onEnded { drag in
            // Glisser depuis le bord gauche : retour
            if drag.startLocation.x < 24, drag.translation.width > 60, drag.translation.width > abs(drag.translation.height) { router.back() }
        })
        .preferredColorScheme(.dark)
    }
}

private struct PageView: View {
    let screen: Screen

    var body: some View {
        switch screen {
        case .boot: BootScreen()
        case .pairing(let notice): PairingScreen(notice: notice)
        case .home: HomeScreen()
        case .hack(let agent): HackScreen(agent: agent)
        }
    }
}

/// Le passage d'une page à l'autre : la page de devant paraît dans un hexagone qui grandit
/// depuis la case du centre jusqu'à couvrir l'écran ; au retour, il y rétrécit.
private struct HexZoom: ViewModifier {
    let run: Router.Zoom?
    let layout: ScreenLayout

    private static let glow: CGFloat = 16
    /// Près de la case du centre, les deux pages se fondent sur cette part du trajet.
    private static let fade = 0.15

    func body(content: Content) -> some View {
        TimelineView(.animation(paused: run == nil)) { time in
            let at = run?.at(time.date) ?? 1
            let cover = (hypot(layout.center.x, layout.center.y) + Self.glow) / Hex.halfWidth
            let hex = Hex.outline(layout.center, Hex.tile + (cover - Hex.tile) * at)
            content
                .clipShape(run == nil ? AnyShape(Rectangle()) : AnyShape(Fixed(shape: hex)))
                .opacity(min(1, at / Self.fade))
                .overlay {
                    if run != nil {
                        hex.stroke(Palette.cyan.opacity(0.3), lineWidth: Self.glow)
                        hex.stroke(Palette.cyan, lineWidth: Hex.mainLine)
                    }
                }
        }
    }

    private struct Fixed: Shape {
        let shape: Path
        func path(in rect: CGRect) -> Path { shape }
    }
}
