import SwiftUI

/// Où poser un dessin sur les lignes du pavage sans que le fond bouge (widget/Grid.java) : le centre de
/// l'écran, ou le sommet juste au-dessus.
struct BodyGrid {
    let size: CGSize
    /// Le centre de l'écran, dans le corps de la page.
    let centerY: CGFloat

    var x: CGFloat { size.width / 2 }
    /// 1, ou moins sur un écran trop court : la carte étalée prend 230 points au-dessus du centre et 330 dessous.
    var fit: CGFloat { max(0.1, min(1, centerY / 230, (size.height - centerY) / 330)) }

    /// Une case au-dessus du centre ; plus bas, hors des lignes, si reach ne tient pas en haut de la page.
    func above(_ reach: CGFloat) -> CGFloat { max(reach, centerY - Hex.tile) }
}

/// Le corps de SMAP et de DISCOVER : un dessin posé sur le pavage, et dessous la liste, qui peut se
/// replier jusqu'à sa barre.
struct ResultBody<Drawing: View, Block: View>: View, Animatable {
    /// Ce que le dessin prend de chaque côté de son centre.
    let reach: CGFloat
    /// La hauteur du bloc replié.
    var folded: CGFloat = 0
    /// 0 : la liste est ouverte ; 1 : repliée.
    var fold = 0.0
    @ViewBuilder let drawing: (BodyGrid, Double) -> Drawing
    @ViewBuilder let block: (Double) -> Block
    @Environment(\.layout) private var layout

    var animatableData: Double {
        get { fold }
        set { fold = newValue }
    }

    var body: some View {
        GeometryReader { room in
            let grid = BodyGrid(size: room.size, centerY: layout.center.y - room.frame(in: .global).minY)
            let bottom = room.size.height - 12
            let reach = reach * grid.fit
            let open = grid.above(reach) + reach + 10
            let top = min(bottom, open + fold * (bottom - folded - open))
            ZStack(alignment: .topLeading) {
                drawing(grid, fold).frame(width: room.size.width, height: room.size.height)
                block(fold)
                    .frame(width: max(0, room.size.width - 40), height: max(0, bottom - top))
                    .offset(x: 20, y: top)
            }
        }
    }
}

/// La liste de SMAP et de DISCOVER, dans le cadre du SHELL.
struct ResultList<Rows: View>: View {
    @ViewBuilder let rows: Rows

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 6) { rows }.frame(maxWidth: .infinity, alignment: .leading).padding(12)
        }
        .background { Veil() }
        .clipped()
    }
}

/// « > network too big to scan whole », dans une liste.
struct ResultNote: View {
    let text: String
    var alert = false

    var body: some View { Text(verbatim: text).font(Typeface.mono(Typeface.sp(11)).font).foregroundStyle(alert ? Palette.alerteTexte : Palette.brume) }
}

/// Une bande : une étiquette pleine, un texte, et à droite une mention. Choisie, sa fiche s'ouvre dessous.
struct ResultStrip<Key: View>: View {
    let text: String
    let side: String
    var sideSize: CGFloat = 11
    var sideColor = Palette.brume
    let isChosen: Bool
    let facts: [Fact]
    /// Le trait de la fiche.
    var edge = Palette.craie
    let onTap: () -> Void
    @ViewBuilder let key: Key

    var body: some View {
        VStack(spacing: 0) {
            Button {
                Sfx.send()
                onTap()
            } label: {
                HStack(spacing: 0) {
                    key.frame(maxHeight: .infinity)
                    HStack(spacing: 6) {
                        Text(verbatim: text).font(Typeface.mono(Typeface.sp(13)).font).foregroundStyle(Palette.craie).frame(maxWidth: .infinity, alignment: .leading)
                        Text(verbatim: side).font(Typeface.mono(Typeface.sp(sideSize)).font).foregroundStyle(sideColor).fixedSize()
                    }
                    .lineLimit(1)
                    .padding(EdgeInsets(top: 0, leading: 10, bottom: 0, trailing: 6))
                    .frame(maxHeight: .infinity)
                    .background(isChosen ? Palette.acier : .clear)
                    .overlay(alignment: .bottom) { Rule() }
                }
                .frame(height: max(36, Typeface.sp(28)))
                .contentShape(Rectangle())
            }
            .buttonStyle(Still())
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(isChosen ? [.isButton, .isSelected] : .isButton)
            if isChosen {
                Facts(facts: facts)
                    .padding(.horizontal, 10)
                    .overlay(alignment: .leading) { Rectangle().fill(edge).frame(width: 3) }
                    .background(Palette.voile)
            }
        }
    }
}
