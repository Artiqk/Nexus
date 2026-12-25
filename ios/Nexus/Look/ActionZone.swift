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

/// Un petit bouton tracé : l'icône puis le mot. Une étiquette blanche est un titre, elle ne se touche
/// pas. Sous le doigt, il se remplit.
struct ToolTag: View {
    let name: String
    var icon: String?
    var color = Palette.craie
    /// Sur toute sa place, ou de la largeur de son mot.
    var wide = true
    let action: () -> Void

    var body: some View {
        Button(action: action) { Text(verbatim: name) }
            .buttonStyle(Press { word, down in
                let ink = down ? Palette.noir : color
                HStack(spacing: 6) {
                    if let icon { PixelIcon(name: icon, size: 17, tint: ink) }
                    word.font(Typeface.pixel(Typeface.sp(17)).font).foregroundStyle(ink).lineLimit(1).minimumScaleFactor(0.7)
                }
                .padding(.horizontal, 9)
                .frame(maxWidth: wide ? .infinity : nil, minHeight: 32)
                .background(down ? color : Palette.noir)
                .overlay { Rectangle().strokeBorder(color, lineWidth: 2) }
                .contentShape(Rectangle().inset(by: -6))
            })
            .accessibilityLabel(name.filter { $0.isLetter || $0 == " " }.capitalized.trimmingCharacters(in: .whitespaces))
    }
}
