import SwiftUI

/// Le bouton de fermeture : un petit hexagone rouge plein, à la croix noire fine.
struct CloseHex: View {
    static let size: CGFloat = 30

    /// Par défaut, quitte la page.
    var action: () -> Void = {
        Sfx.send()
        Router.shared.close()
    }

    var body: some View {
        Button(action: action) {
            Canvas { context, size in
                let c = CGPoint(x: size.width / 2, y: size.height / 2), r = size.height / 2
                context.fill(Hex.outline(c, r), with: .color(Palette.alerte))
                context.stroke(Hex.cross(c, r), with: .color(Palette.noir), lineWidth: 1.5)
            }
            .frame(width: Self.size, height: Self.size)
            .contentShape(Rectangle().inset(by: -7))
        }
        .buttonStyle(Still())
        .accessibilityLabel("Close")
    }
}

/// La case d'un fichier : cochée, pleine et blanche (noire sur une ligne blanche) ; sinon un contour gris.
struct HexBox: View {
    static let size: CGFloat = 16

    let isOn: Bool
    var onLight = false

    var body: some View {
        Canvas { context, size in
            let c = CGPoint(x: size.width / 2, y: size.height / 2), line: CGFloat = 1.5, r = (size.height - line) / 2
            let full = onLight ? Palette.noir : Palette.craie, cross = onLight ? Palette.craie : Palette.noir
            if isOn { context.fill(Hex.outline(c, r), with: .color(full)) }
            context.stroke(Hex.outline(c, r), with: .color(isOn ? full : Palette.trait), lineWidth: line)
            // La croix : la moitié du rayon
            context.stroke(Hex.cross(c, r * 0.5 / Hex.crossRatio), with: .color(isOn ? cross : Palette.trait), lineWidth: line)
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
