import SwiftUI

/// La barre du bas du menu : un onglet par catégorie. L'onglet choisi est cyan, sous un trait cyan ;
/// un carré marque celui d'un résultat pas encore ouvert.
struct TabBar: View {
    static let height: CGFloat = 66

    struct Item: Identifiable, Equatable {
        let id: Int
        let label: String
        let icon: String
        /// Une commande finie y attend : vrai si elle a échoué.
        var failed: Bool?
    }

    let items: [Item]
    let selected: Int
    let width: CGFloat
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
                    .contentShape(Rectangle())
                }
                .buttonStyle(Still())
                .accessibilityLabel("Tab " + item.label)
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .frame(width: width, height: Self.height)
        .overlay(alignment: .top) { Rectangle().fill(Palette.acier).frame(height: 1) }
    }
}
