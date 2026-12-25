import SwiftUI

/// Le bouton de fermeture : un petit hexagone noir au contour gris, à la croix blanche. Blanc sous le doigt.
struct CloseHex: View {
    static let size: CGFloat = 30

    /// Par défaut, quitte la page.
    var action: () -> Void = {
        Router.shared.close()
    }

    var body: some View {
        Button("Close", action: action)
            .buttonStyle(Press { _, down in
                Canvas { context, size in
                    let c = CGPoint(x: size.width / 2, y: size.height / 2), r = size.height / 2 - 1
                    context.fill(Hex.outline(c, r), with: .color(down ? Palette.craie : Palette.noir))
                    context.stroke(Hex.outline(c, r), with: .color(down ? Palette.craie : Palette.brume), lineWidth: 2)
                    context.stroke(Hex.cross(c, r), with: .color(down ? Palette.noir : Palette.craie), lineWidth: 2)
                }
                .frame(width: Self.size, height: Self.size)
                .contentShape(Rectangle().inset(by: -7))
            })
            .accessibilityLabel("Close")
    }
}

/// Au bout du titre du menu : ranger les commandes ; blanc avec une coche tant qu'on range.
struct SortHex: View {
    static let size: CGFloat = 42

    let isOn: Bool
    let action: () -> Void

    var body: some View {
        Button(isOn ? "Done sorting" : "Sort commands", action: action)
            .buttonStyle(Press { _, down in
                let white = isOn || down
                Canvas { context, size in
                    let c = CGPoint(x: size.width / 2, y: size.height / 2), r = size.height / 2 - 1
                    context.fill(Hex.outline(c, r), with: .color(white ? Palette.craie : Palette.noir))
                    context.stroke(Hex.outline(c, r), with: .color(Palette.craie), lineWidth: 2)
                    if isOn { context.stroke(Hex.check(c, r), with: .color(Palette.noir), lineWidth: 4) }
                }
                .overlay { if !isOn { PixelIcon(name: "sort", size: 18, onLight: white) } }
                .frame(width: Self.size, height: Self.size)
                .contentShape(Rectangle().inset(by: -4))
            })
            .accessibilityLabel(isOn ? "Done sorting" : "Sort commands")
    }
}

/// La case d'un fichier : cochée, pleine et blanche (noire sur une ligne blanche) avec une coche ;
/// sinon un contour gris, vide.
struct HexBox: View {
    static let size: CGFloat = 18

    let isOn: Bool
    var onLight = false

    var body: some View {
        Canvas { context, size in
            let c = CGPoint(x: size.width / 2, y: size.height / 2), line: CGFloat = 1.5, r = (size.height - line) / 2
            let full = onLight ? Palette.noir : Palette.craie
            if isOn { context.fill(Hex.outline(c, r), with: .color(full)) }
            context.stroke(Hex.outline(c, r), with: .color(isOn ? full : Palette.brume), lineWidth: line)
            if isOn { context.stroke(Hex.check(c, r * 1.4), with: .color(onLight ? Palette.craie : Palette.noir), lineWidth: 2) }
        }
        .frame(width: Self.size, height: Self.size)
    }
}

/// « PDF », « JPG » dans un fin cadre ; « ? » sans extension.
struct TypeTag: View {
    /// La place qu'elle prend dans une ligne.
    static let slot: CGFloat = 34

    let name: String
    var color = Palette.brume
    var edge = Palette.trait

    var body: some View {
        Text(verbatim: RemoteFile.shortType(name))
            .font(Typeface.mono(9).font)
            .foregroundStyle(color)
            .lineLimit(1)
            .padding(.horizontal, 4)
            .overlay { Rectangle().strokeBorder(edge, lineWidth: 1) }
            .frame(width: Self.slot, alignment: .leading)
    }
}
