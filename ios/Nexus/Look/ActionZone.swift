import SwiftUI

/// Le bas d'une page à outils : une ligne d'état, la barre rouge d'un maintien, le losange et sa
/// légende (ui/ActionZone.java sur Android). Tout garde sa place, même caché.
struct ActionZone<Control: View>: View {
    var line = ""
    var alert = false
    /// Un maintien en cours, et sa légende.
    var holdStart: Date?
    var holding = ""
    let hint: String
    /// Le losange, aux mêmes mesures que SaveZone : le pavage s'aligne sur SaveZone.top.
    @ViewBuilder let control: Control

    var body: some View {
        let small = Typeface.mono(Typeface.sp(12))
        let tall = small.uiFont.lineHeight
        VStack(spacing: 0) {
            Text(verbatim: line)
                .foregroundStyle(alert ? Palette.alerteTexte : Palette.craie)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .frame(maxWidth: .infinity, alignment: .leading)
                .frame(height: tall)
            TimelineView(.animation(paused: holdStart == nil)) { time in
                TimerBar(caption: holding, since: holdStart ?? .now, progress: holdStart.map { min(1, max(0, time.date.timeIntervalSince($0) / Timing.hold)) } ?? 0, color: Palette.alerte)
            }
            .opacity(holdStart == nil ? 0 : 1)
            .accessibilityHidden(holdStart == nil)
            .padding(.top, 6)
            ZStack { control }.frame(height: DiamondButton.height).padding(.top, 14)
            Text(verbatim: hint)
                .foregroundStyle(Palette.brume)
                .multilineTextAlignment(.center)
                .frame(height: ceil(tall * 2), alignment: .top)
                .padding(.top, 8)
        }
        .font(small.font)
        .padding(EdgeInsets(top: 0, leading: 20, bottom: 14, trailing: 20))
    }
}

/// Une étiquette-bouton sur toute sa place : l'icône puis le mot.
struct ToolTag: View {
    let name: String
    var icon: String?
    var color = Palette.noir
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 4) {
                if let icon { PixelIcon(name: icon, size: 17, tint: color) }
                Text(name).foregroundStyle(color)
            }
            .modifier(TagStyle(size: 17, wide: true))
            .contentShape(Rectangle().inset(by: -4))
        }
        .buttonStyle(Still())
        .accessibilityLabel(name.filter { $0.isLetter || $0 == " " }.capitalized)
    }
}
