import SwiftUI

/// Le bas d'une capture d'écran : le losange SAVE et sa légende, à la même place sur la page et en
/// plein écran. Sans losange (une image de FILES), la légende garde la sienne.
struct SaveZone: View {
    /// L'image à garder, telle que le PC l'a envoyée ; nil : seulement la légende.
    let data: Data?
    /// Déjà dans les photos : le losange n'est plus que tracé.
    @Binding var saved: Bool
    @State private var saving = false

    private static let font = Typeface.mono(Typeface.sp(12))
    private static let captionTop: CGFloat = 8
    private static let bottom: CGFloat = 14
    /// Deux lignes, toujours : une légende plus longue ne doit pas remonter le losange.
    private static var captionHeight: CGFloat { ceil(font.uiFont.lineHeight * 2) }

    /// Le haut du losange, sur lequel le pavage s'aligne.
    static func top(_ layout: ScreenLayout) -> CGFloat {
        layout.size.height - layout.insets.bottom - bottom - captionHeight - captionTop - DiamondButton.height
    }

    var body: some View {
        VStack(spacing: 0) {
            Group {
                if let data {
                    DiamondButton(label: "SAVE", busy: saved) { save(data) }.accessibilityLabel("Save")
                } else { Color.clear }
            }
            .frame(height: DiamondButton.height)
            Text(data == nil ? "pinch or double tap to zoom" : saved ? "saved · Photos" : "tap to save in Photos")
                .font(Self.font.font)
                .foregroundStyle(Palette.brume)
                .multilineTextAlignment(.center)
                .frame(height: Self.captionHeight, alignment: .top)
                .padding(EdgeInsets(top: Self.captionTop, leading: 20, bottom: Self.bottom, trailing: 20))
        }
        .frame(maxWidth: .infinity)
    }

    private func save(_ data: Data) {
        guard !saving else { return }
        saving = true
        Task {
            if await Downloads.toPhotos(data) { saved = true }
            saving = false
        }
    }
}
