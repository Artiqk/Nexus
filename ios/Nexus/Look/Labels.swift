import SwiftUI

/// Une étiquette « \\NAME » : noir sur blanc, en police pixel.
struct Tag: View {
    let name: String
    var size: CGFloat = 17
    /// Sur toute la largeur (l'étiquette d'un écran), ou de la largeur de son mot (une section).
    var wide = false

    var body: some View {
        Text("\\\\" + Format.tagName(name))
            .modifier(TagStyle(size: size, wide: wide))
            .accessibilityLabel(name)
            .accessibilityAddTraits(.isHeader)
    }
}

/// Noir sur blanc, en police pixel. Se brouille quand glitch change.
struct TagStyle: ViewModifier {
    let size: CGFloat
    var wide = false
    var glitch: AnyHashable = 0

    func body(content: Content) -> some View {
        // Les titres d'écran commencent à 22
        let small = size <= 20
        content
            .font(Typeface.pixel(Typeface.sp(size)).font)
            .foregroundStyle(Palette.noir)
            .lineLimit(1)
            .modifier(Glitch(trigger: glitch, atStart: false))
            .padding(.leading, 6)
            // Un texte long s'arrête avant le coin coupé
            .padding(.trailing, small ? 7 : 12)
            .padding(.vertical, 2)
            .frame(maxWidth: wide ? .infinity : nil, alignment: .leading)
            .modifier(Slab(small: small))
    }
}

/// Le fond d'une étiquette, comme « LINE CUT. » du chat : deux barres grises à gauche, puis un bloc
/// blanc au coin du bas à droite coupé. En petit pour une section ou le nom sous un hexagone.
struct Slab: ViewModifier {
    /// La largeur des petites barres et de leurs espaces.
    static let smallBars: CGFloat = 8
    let small: Bool

    func body(content: Content) -> some View {
        content
            .background { CutCorner(cut: small ? 5 : 10).fill(Palette.craie) }
            .padding(.leading, small ? Self.smallBars : 17)
            .background(alignment: .leading) {
                HStack(spacing: small ? 2 : 5) {
                    Rectangle().frame(width: small ? 1 : 2)
                    Rectangle().frame(width: small ? 3 : 5)
                }
                .foregroundStyle(Palette.trait)
            }
    }
}

/// Un rectangle au coin du bas à droite coupé.
struct CutCorner: Shape {
    let cut: CGFloat

    func path(in rect: CGRect) -> Path {
        Path {
            $0.addLines([
                CGPoint(x: rect.minX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.maxY - cut),
                CGPoint(x: rect.maxX - cut, y: rect.maxY), CGPoint(x: rect.minX, y: rect.maxY),
            ])
            $0.closeSubpath()
        }
    }
}

/// L'étiquette d'une page : « \\POWER\LOCK », la catégorie en gris. Du menu à la page, le nom
/// s'écrit lettre à lettre ; p va de 0 (menu) à 1 (page posée).
struct PathTag: View, Animatable {
    let category: String
    let name: String
    var p: Double
    var size: CGFloat = 34
    var glitch = 0

    var animatableData: Double {
        get { p }
        set { p = newValue }
    }

    var body: some View {
        let tail = "\\" + name
        // Le nom est écrit un peu avant l'arrivée, et la catégorie passe au gris une fois commencé
        let typed = String(tail.prefix(Int((Double(tail.count) * min(1, p * 1.4)).rounded())))
        let head = Text(verbatim: "\\\\" + Format.tagName(category)).foregroundStyle(p > 0.3 ? Palette.categorieSurBlanc : Palette.noir)
        Text("\(head)\(Text(verbatim: typed))")
            .modifier(TagStyle(size: size, wide: true, glitch: glitch))
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(name)
            .accessibilityAddTraits(.isHeader)
    }
}

/// La ligne au-dessus de l'étiquette d'un écran : une puce carrée, un nom, et à droite son état.
struct AgentLine: View {
    let title: String
    var info = ""
    /// Hors ligne, ou serveur injoignable : la puce et l'état passent au rouge.
    var trouble = false
    /// Une ligne ouverte (SEC_CHAT) : l'état en cyan.
    var live = false
    @Environment(\.layout) private var layout

    var body: some View {
        let small = Typeface.mono(Typeface.sp(11))
        HStack(spacing: 0) {
            Rectangle().fill(trouble ? Palette.alerte : Palette.craie).frame(width: 7, height: 7).padding(.trailing, 7)
            Text(title.uppercased())
                .font(Typeface.mono(Typeface.sp(12)).font)
                .kerning(12 * 0.16)
                .foregroundStyle(Palette.craie)
                .frame(maxWidth: .infinity, alignment: .leading)
            // Le nom garde toujours le début de la ligne
            Text(info)
                .font(small.font)
                .foregroundStyle(trouble ? Palette.alerteTexte : live ? Palette.cyan : Palette.brume)
                .frame(width: min(small.width(info) + 1, layout.size.width * 0.62), alignment: .trailing)
                .padding(.leading, 12)
        }
        .lineLimit(1)
        .padding(EdgeInsets(top: 26, leading: 20, bottom: 5, trailing: 20))
    }
}

/// Les lignes à puces de l'écran HACK, en capitales espacées : les deux premières en blanc, la suite en gris.
struct BulletInfo: View {
    let lines: [String]

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(lines.enumerated()), id: \.offset) { i, line in
                HStack(spacing: 10) {
                    Rectangle().frame(width: 4, height: 4)
                    Text(line.uppercased()).font(Typeface.mono(11).font).kerning(11 * 0.2).lineLimit(1).minimumScaleFactor(0.75)
                    Spacer(minLength: 0)
                }
                .foregroundStyle(i < 2 ? Palette.craie : Palette.brume)
                .frame(height: 18)
            }
        }
    }
}

/// Une icône de 16 × 16, agrandie par un nombre entier de pixels et sans lissage.
struct PixelIcon: View {
    let name: String
    let size: CGFloat
    /// Posée sur du blanc : le blanc devient noir, le rouge reste rouge.
    var onLight = false
    /// D'une seule couleur, à la place des siennes.
    var tint: Color?
    @Environment(\.displayScale) private var scale

    private static let aliases = ["provisoires/port_scan": "spying", "audio_down": "audio_low", "audio_up": "audio_high",
                                  "provisoires/phone": "phone", "provisoires/server": "server"]

    var body: some View {
        let side = max(1, (size * scale / 16).rounded()) * 16 / scale
        let image = Image(uiImage: Self.image(name)).resizable().interpolation(.none).frame(width: side, height: side)
        Group {
            if let tint {
                Image(uiImage: Self.image(name)).renderingMode(.template).resizable().interpolation(.none).foregroundStyle(tint).frame(width: side, height: side)
            } else if onLight { image.colorInvert().hueRotation(.degrees(180)) } else { image }
        }
        .accessibilityHidden(true)
    }

    static func image(_ name: String) -> UIImage {
        let key = (aliases[name] ?? name).replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "-", with: "_")
        return UIImage(named: "px_" + key) ?? UIImage(named: "px_info_circled")!
    }

    /// Les creux d'une icône pleine (SHELL, SEC_CHAT), en noir : la croix de l'hexagone ne passe pas à travers.
    static func holes(_ name: String) -> UIImage? { UIImage(named: "px_\(name)_holes") }
}

/// Bouton principal (blanc), action dangereuse (rouge) ou lien souligné.
struct ActionButton: View {
    enum Kind { case primary, danger, link }

    let label: String
    var kind = Kind.primary
    /// Sur toute la largeur donnée.
    var wide = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(label)
                .font(Typeface.bold(Typeface.sp(16)).font)
                .underline(kind == .link)
                .foregroundStyle(kind == .link ? Palette.craie : Palette.noir)
                .frame(maxWidth: wide ? .infinity : nil)
                .padding(.horizontal, kind == .link ? 4 : 22)
                .padding(.vertical, kind == .link ? 10 : 11)
        }
        .buttonStyle(Pressed(kind: kind))
    }

    private struct Pressed: ButtonStyle {
        let kind: Kind

        func makeBody(configuration: Configuration) -> some View {
            configuration.label.background(CoinShape().fill(color(configuration.isPressed))).contentShape(Rectangle())
        }

        private func color(_ pressed: Bool) -> Color {
            switch kind {
            case .primary: pressed ? Palette.craieEnfoncee : Palette.craie
            case .danger: pressed ? Palette.alerteEnfoncee : Palette.alerte
            case .link: pressed ? Palette.acier : .clear
            }
        }
    }
}
