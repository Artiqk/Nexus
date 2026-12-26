import SwiftUI

@main
struct NexusApp: App {
    init() {
        Sfx.prepare()
        Arrivals.shared.open()
    }

    var body: some Scene {
        WindowGroup { RootView() }
            // Les fichiers de TRANSFER sont arrivés, app quittée
            .backgroundTask(.urlSession(Arrivals.id)) { await Arrivals.shared.settle() }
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
    /// La page où l'on est, pour onBack et onClose.
    @Entry var page = UUID()
}

extension View {
    /// La page traite elle-même le retour : vrai si elle s'en est chargée (une commande revient au menu).
    func onBack(_ action: @escaping () -> Bool) -> some View { modifier(PageHooks(back: action)) }
    /// La page est fermée pour de bon. onDisappear ne le dit pas : iOS peut aussi l'appeler pour une
    /// page seulement recouverte, dans son propre contrôleur, et le travail en cours s'arrêtait.
    func onClose(_ action: @escaping () -> Void) -> some View { modifier(PageHooks(close: action)) }
}

private struct PageHooks: ViewModifier {
    var back: (() -> Bool)?
    var close: (() -> Void)?
    @Environment(\.page) private var page

    func body(content: Content) -> some View {
        content.onAppear { Router.shared.hook(page, back: back, close: close) }
    }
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
                    HexReveal(run: last ? router.zoom.map { run($0, layout) } : nil) {
                        PageView(id: page.id, screen: page.screen)
                            .equatable()
                            .frame(width: layout.size.width, height: layout.size.height)
                            .environment(\.front, front && phase != .background)
                            .environment(\.layout, layout)
                            .environment(\.page, page.id)
                    }
                    // La page du dessous ne se dessine que pendant le passage
                    .opacity(last || router.zoom != nil ? 1 : 0)
                    .allowsHitTesting(front)
                    .accessibilityHidden(!front)
                    .zIndex(depth(page.id))
                }
                // Juste au-dessus de sa page : une page ouverte ensuite grandit par-dessus
                PanelHost(panel: router.panel)
                    .opacity(router.panel == nil || router.panelPage == router.pages.last?.id || router.zoom != nil ? 1 : 0)
                    .allowsHitTesting(router.panelPage == router.front)
                    .accessibilityHidden(router.panelPage != router.front)
                    .zIndex(router.panelPage.map { depth($0) + 0.5 } ?? Double(router.pages.count))
                Group {
                    PictureHost(picture: router.picture)
                    ToastHost(toast: router.toast)
                    Scanlines()
                    // Sur la carte, rien où revenir : le bord sert aussi à changer de page
                    if router.pages.count > 1 || router.panel != nil || router.picture != nil { EdgeBack(bottom: layout.insets.bottom) }
                    if router.zoom?.wave != nil {
                        Color.clear
                            .contentShape(Rectangle())
                            .onTapGesture { router.settle() }
                            .accessibilityLabel("Opening animation, tap to skip")
                    }
                }
                .zIndex(1000)
            }
            .environment(\.layout, layout)
            .frame(width: layout.size.width, height: layout.size.height)
            .ignoresSafeArea()
        }
        // Le clavier recouvre la page sans la pousser : le pavage ne bouge pas
        .ignoresSafeArea(.keyboard)
        .preferredColorScheme(.dark)
    }

    /// Le passage d'une page à l'autre : la page de devant paraît dans un hexagone qui grandit
    /// depuis la case du centre jusqu'à couvrir l'écran ; au retour, il y rétrécit.
    private func run(_ zoom: Router.Zoom, _ layout: ScreenLayout) -> HexRun {
        let cover = (hypot(layout.center.x, layout.center.y) + HexRun.glow) / Hex.halfWidth
        return HexRun(id: zoom.id, center: layout.center, from: zoom.opening ? Hex.tile : cover, to: zoom.opening ? cover : Hex.tile,
                      length: zoom.length, curve: Timing.inOutLayer, fades: true, wave: zoom.wave) { router.ended(zoom.id) }
    }

    private func depth(_ id: Router.Page.ID) -> Double { Double(router.pages.firstIndex { $0.id == id } ?? 0) }
}

/// Glisser depuis le bord gauche : retour. La bande est au-dessus des pages, pour que le geste ne
/// change pas en même temps d'onglet ou de commande ; elle laisse les onglets du bas.
private struct EdgeBack: View {
    let bottom: CGFloat

    var body: some View {
        Color.clear
            .frame(width: 24)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 10, coordinateSpace: .global).onEnded { drag in
                if drag.translation.width > 60, drag.translation.width > abs(drag.translation.height) { Router.shared.back() }
            })
            .padding(.bottom, TabBar.height + TabBar.under(bottom))
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityHidden(true)
    }
}

/// Un message qui monte du bas, le temps de le lire.
private struct ToastHost: View {
    let toast: Router.Toast?
    @Environment(\.layout) private var layout

    var body: some View {
        ZStack(alignment: .bottom) {
            Color.clear
            if let toast {
                Text(toast.text)
                    .font(Typeface.text(Typeface.sp(15)).font)
                    .foregroundStyle(Palette.noir)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 10)
                    .background(CoinShape().fill(Palette.craie))
                    .padding(EdgeInsets(top: 0, leading: 20, bottom: 24 + layout.insets.bottom, trailing: 20))
                    .transition(.offset(y: 24).combined(with: .opacity))
            }
        }
        .allowsHitTesting(false)
        .animation(calm ? nil : .easeOut(duration: Timing.toastSlide), value: toast)
    }
}

/// Construite une seule fois : sinon chaque passage recréait le modèle de toutes les pages ouvertes.
private struct PageView: View, Equatable {
    let id: UUID
    let screen: Screen

    nonisolated static func == (a: Self, b: Self) -> Bool { a.id == b.id }

    var body: some View {
        switch screen {
        case .boot: BootScreen()
        case .pairing(let notice): PairingScreen(notice: notice)
        case .home: HomeScreen()
        case .hack(let agent, let expired): HackScreen(agent: agent, expired: expired)
        case .commands(let agent, let intro): CommandsScreen(agent: agent, intro: intro)
        case .files(let agent, let listed): FilesScreen(agent: agent, listed: listed)
        case .transfer(let agent, let folder, let files, let onSaved): TransferScreen(agent: agent, folder: folder, files: files, onSaved: onSaved)
        case .shot(let agent, let command): ShotScreen(agent: agent, command: command)
        case .shell(let agent): ShellScreen(agent: agent)
        case .eavesdrop(let agent): EavesdropScreen(agent: agent)
        case .cipher(let agent): CipherScreen(agent: agent)
        case .launch(let agent, let onPick): LaunchScreen(agent: agent, onPick: onPick)
        case .profiler(let agent, let command): ProfilerScreen(agent: agent, command: command)
        case .devices(let agent, let command): DevicesScreen(agent: agent, command: command)
        case .ports(let agent, let command): PortsScreen(agent: agent, command: command)
        case .route(let agent, let command): RouteScreen(agent: agent, command: command)
        case .holdSettings: HoldSettingsScreen()
        case .lockSettings: LockSettingsScreen()
        case .routine(let agent, let routine): RoutineScreen(agent: agent, routine: routine)
        case .routineEdit(let agent, let routine, let onDone): RoutineEditScreen(agent: agent, routine: routine, onDone: onDone)
        case .routineStep(let agent, let title, let onAdd): RoutineStepScreen(agent: agent, title: title, onAdd: onAdd)
        }
    }
}
