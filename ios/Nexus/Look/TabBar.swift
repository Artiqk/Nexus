import SwiftUI

/// La barre du bas du menu : un onglet par catégorie. L'onglet choisi est cyan, sous un trait cyan ;
/// un carré marque celui d'un résultat pas encore ouvert.
struct TabBar: View {
    static let height: CGFloat = 66

    /// Ce que la barre garde sous ses noms : elle descend dans la marge du bas d'iOS, comme celles
    /// d'Apple, juste assez haut pour laisser le trait de retour à l'accueil.
    static func under(_ inset: CGFloat) -> CGFloat { max(0, inset - 16) }

    struct Item: Identifiable, Equatable {
        let id: Int
        let label: String
        let icon: String
        /// Une commande finie y attend : vrai si elle a échoué.
        var failed: Bool?
        /// UPDATE y attend : un carré blanc, même sur l'onglet choisi.
        var waiting = false
    }

    let items: [Item]
    let selected: Int
    let width: CGFloat
    /// La marge du bas de l'écran.
    let inset: CGFloat
    /// Une case tenue au-dessus de cet onglet va l'ouvrir.
    var hovered: Int?
    let action: (Int) -> Void

    var body: some View {
        let part = width / CGFloat(max(1, items.count))
        // Les noms rapetissent ensemble pour tenir dans leur case
        let widest = items.map { Typeface.pixel(13).width("\\\\" + $0.label) }.max() ?? 1
        let size = 13 * min(1, (part - 8) / widest)
        HStack(spacing: 0) {
            ForEach(items) { item in
                let on = item.id == selected
                Button {
                    Haptics.tap()
                    action(item.id)
                } label: {
                    VStack(spacing: 0) {
                        PixelIcon(name: item.icon, size: 24, tint: on ? Palette.cyan : nil)
                            .opacity(on ? 1 : 140 / 255)
                            .overlay(alignment: .topTrailing) {
                                if !on, let failed = item.failed {
                                    Rectangle().fill(failed ? Palette.alerte : Palette.cyan).frame(width: 8, height: 8).offset(x: 9, y: -1)
                                } else if item.waiting {
                                    Rectangle().fill(Palette.craie).frame(width: 8, height: 8).offset(x: 9, y: -1)
                                }
                            }
                            .padding(.top, 9)
                        Spacer(minLength: 0)
                        Text("\\\\" + item.label).font(Typeface.pixel(size).font).foregroundStyle(on ? Palette.cyan : Palette.brume).fixedSize().padding(.bottom, 8)
                    }
                    .frame(width: part, height: Self.height)
                    .overlay(alignment: .top) {
                        if on { Rectangle().fill(Palette.cyan).frame(height: 3).padding(.horizontal, 8) }
                    }
                    .overlay {
                        if item.id == hovered { Rectangle().strokeBorder(Palette.cyan, style: StrokeStyle(lineWidth: 2, dash: [5, 5])).padding(2) }
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(Still())
                .accessibilityLabel("Tab " + item.label)
                .accessibilityValue(item.waiting ? "update waiting" : "")
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .frame(width: width, height: Self.height)
        .padding(.bottom, Self.under(inset))
        .background(Palette.noir)
        .overlay(alignment: .top) { Rectangle().fill(Palette.acier).frame(height: 1) }
    }
}
