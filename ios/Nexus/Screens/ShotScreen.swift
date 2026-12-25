import SwiftUI

/// Une capture d'écran, telle que screenshot la donne.
struct Shot: Sendable {
    let data: Data
    let image: UIImage
    let screens: String

    /// nil : ce résultat ne porte pas d'image, ou elle est illisible. Lue hors du fil qui dessine.
    @MainActor
    static func read(_ json: Json) async -> Shot? {
        guard ["image/png", "image/jpeg"].contains(json.text("mime")), let text = json.text("data") else { return nil }
        let screens = json.text("screens") ?? ""
        return await Task.detached(priority: .userInitiated) { () -> Shot? in
            guard let data = Data(base64Encoded: text, options: .ignoreUnknownCharacters), let image = UIImage(data: data) else { return nil }
            return Shot(data: data, image: image.preparingForDisplay() ?? image, screens: screens)
        }.value
    }

    var info: String { Picture.shotInfo(screens, image) }
}

/// La capture sur sa page ou dans le volet : la toucher ou la pincer l'ouvre en plein écran.
struct ShotThumbnail: View {
    let shot: Shot
    /// Sa place dans l'écran : l'image grandit à partir de là.
    @State private var place = CGRect.zero

    var body: some View {
        Image(uiImage: shot.image).resizable().scaledToFit()
            .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { place = $0 }
            .opacity(Router.shared.pictureOpen ? 0 : 1)
            .contentShape(Rectangle())
            .onTapGesture { open() }
            .simultaneousGesture(MagnifyGesture().onChanged { _ in open() })
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("Screenshot, tap to open it")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { open() }
    }

    private func open() {
        guard !Router.shared.pictureOpen else { return }
        Router.shared.picture = Picture(image: shot.image, title: "Screenshot", info: shot.info, data: shot.data, from: place)
    }
}

/// SCREENSHOT : l'image dans son viseur, ce qu'elle montre, et le losange SAVE (ui/ShotActivity.java
/// sur Android). Toucher l'image ou la pincer l'ouvre en plein écran.
struct ShotScreen: View {
    let agent: Agent
    let command: Command

    @State private var shot: Shot?
    @State private var unreadable = false
    @State private var at = Date.now
    @State private var saved = false
    /// La hauteur des lignes sous l'image.
    @State private var lines: CGFloat = 0
    @Environment(\.layout) private var layout

    private static let side: CGFloat = 20
    private static let imageTop: CGFloat = 24

    var body: some View {
        let def = Session.shared.catalogue?.command(command.cmdId)
        let category = Session.shared.catalogue?.categories.first { $0.id == def?.category }?.label ?? ""
        let diamond = SaveZone.top(layout)
        ZStack(alignment: .top) {
            // La pointe basse d'une case touche le haut du losange
            HexBackdrop(origin: CGPoint(x: layout.center.x, y: diamond - Hex.tile)).equatable()
            VStack(spacing: 0) {
                AgentLine(title: agent.name, info: shot.map { $0.screens.isEmpty ? "all screens" : "screens " + $0.screens } ?? "")
                PathTag(category: category, name: def?.tag ?? "SCREENSHOT", p: 1, size: 30)
                    .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 8, trailing: Self.side))
                GeometryReader { room in
                    ScrollView {
                        if let shot { content(shot, room.size.height) } else if unreadable {
                            Text("> the picture could not be read").foregroundStyle(Palette.alerteTexte).padding(.top, 12)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                    .scrollBounceBehavior(.basedOnSize)
                    .font(Typeface.mono(Typeface.sp(12)).font)
                    .padding(.horizontal, Self.side)
                }
            }
            .padding(.top, layout.insets.top)
            .frame(height: diamond)
            if let shot { SaveZone(data: shot.data, saved: $saved).padding(.top, diamond) }
        }
        .frame(width: layout.size.width, height: layout.size.height, alignment: .top)
        // L'image se lit une fois, pas à chaque dessin
        .task {
            guard shot == nil else { return }
            if let json = command.object { shot = await Shot.read(json) }
            unreadable = shot == nil
        }
    }

    /// L'image à mi-chemin entre l'étiquette et le losange, avec ses lignes dessous. Trop haute pour la
    /// place, elle ne descend que de la place qui reste, et la page défile.
    private func content(_ shot: Shot, _ room: CGFloat) -> some View {
        let width = layout.size.width - 2 * Self.side
        // Pleine largeur, sans dépasser la moitié de l'écran
        let height = min(width * shot.image.size.height / shot.image.size.width, layout.size.height / 2)
        let shift = max(0, min((room - 8) / 2 - height / 2 - Self.imageTop, room - Self.imageTop - height - lines))
        return VStack(alignment: .leading, spacing: 0) {
            ShotThumbnail(shot: shot)
                .frame(width: width, height: height)
                .overlay { Viewfinder().stroke(Palette.craie, lineWidth: 2).allowsHitTesting(false) }
                .padding(.top, Self.imageTop + shift)
            VStack(alignment: .leading, spacing: 0) {
                Text("▪ " + shot.info).foregroundStyle(Palette.craie).padding(.top, 18)
                Text("▪ " + Format.time(Int(at.timeIntervalSince1970 * 1000)) + " · " + Format.bytes(shot.data.count)).foregroundStyle(Palette.brume)
                Text("tap the picture to open it").foregroundStyle(Palette.brume).frame(maxWidth: .infinity).padding(.top, 14)
            }
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { lines = $0 }
        }
    }

    /// Les quatre coins du viseur.
    private struct Viewfinder: Shape {
        func path(in rect: CGRect) -> Path {
            let box = rect.insetBy(dx: 1, dy: 1), arm: CGFloat = 16
            return Path { path in
                for (x, dx) in [(box.minX, arm), (box.maxX, -arm)] {
                    for (y, dy) in [(box.minY, arm), (box.maxY, -arm)] {
                        path.addLines([CGPoint(x: x + dx, y: y), CGPoint(x: x, y: y), CGPoint(x: x, y: y + dy)])
                    }
                }
            }
        }
    }
}
