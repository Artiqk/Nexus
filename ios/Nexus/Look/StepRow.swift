import SwiftUI

/// Une étape d'une routine : son numéro, l'icône et le nom de la commande, sa valeur, et HOLD si elle
/// se tient. Pendant une course, où en est l'étape prend la place de la valeur.
struct StepRow: View {
    struct Mark {
        let text: String
        let color: Color
        var dim = false
    }

    let number: Int
    let step: Routine.Step
    let height: CGFloat
    var mark: Mark?
    /// Choisie : sur du blanc.
    var onLight = false

    @MainActor static func label(_ step: Routine.Step) -> String { Session.shared.catalogue?.label(step.cmdId) ?? step.cmdId }

    var body: some View {
        let def = Session.shared.catalogue?.command(step.cmdId)
        let small = Typeface.mono(Typeface.sp(11)).font
        let gray = onLight ? Palette.noir : Palette.brume
        HStack(spacing: 0) {
            Text("\(number)").font(small).foregroundStyle(gray).frame(width: 22, alignment: .leading)
            PixelIcon(name: def?.icon ?? "info_circled", size: 16, onLight: onLight).padding(.trailing, 10)
            Text(verbatim: Self.label(step))
                .font(Typeface.mono(Typeface.sp(13)).font)
                .foregroundStyle(onLight ? Palette.noir : mark?.dim == true ? Palette.trait : Palette.craie)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(verbatim: mark?.text ?? step.value)
                .font(small)
                .foregroundStyle(onLight ? Palette.noir : mark?.color ?? Palette.brume)
                .frame(maxWidth: 140, alignment: .trailing)
                .fixedSize(horizontal: true, vertical: false)
            if mark == nil, def?.isHeld == true {
                Text("HOLD").font(small).foregroundStyle(onLight ? Palette.alerteSurBlanc : Palette.alerteTexte).padding(.leading, 10)
            }
        }
        .lineLimit(1)
        .padding(.horizontal, 6)
        .frame(minHeight: height)
        .background(onLight ? Palette.craie : .clear)
        .overlay(alignment: .bottom) { Rectangle().fill(onLight ? Palette.acierSurBlanc : Palette.graphite).frame(height: 1) }
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}
