import SwiftUI

/// Une petite case à cocher en hexagone. Cochée, elle est blanche avec une coche ; vide, elle n'a
/// que son contour. Un toucher la remplit part après part.
struct HexCheck: View {
    let label: String
    let isOn: Bool
    /// Un nom de commande s'écrit dans la police du texte, pas en capitales pixel.
    var plain = false
    let action: () -> Void

    /// Parts visibles, de 0 à 6.
    @State private var parts: Int

    init(label: String, isOn: Bool, plain: Bool = false, action: @escaping () -> Void) {
        self.label = label
        self.isOn = isOn
        self.plain = plain
        self.action = action
        _parts = State(initialValue: isOn ? 6 : 0)
    }

    var body: some View {
        let ink = isOn ? Palette.craie : Palette.brume
        Button {
            Haptics.tap()
            action()
        } label: {
            HStack(spacing: 8) {
                Canvas { context, size in
                    let c = CGPoint(x: size.width / 2, y: size.height / 2), r: CGFloat = 9
                    for k in 0..<parts { context.fill(Hex.slice(c, r, k), with: .color(Palette.craie)) }
                    context.stroke(Hex.outline(c, r), with: .color(ink), lineWidth: 1.5)
                    if parts == 6 { context.stroke(Hex.check(c, r * 1.4), with: .color(Palette.noir), lineWidth: 2) }
                }
                .frame(width: 22, height: 22)
                Text(label).font((plain ? Typeface.bold(Typeface.sp(17)) : Typeface.pixel(Typeface.sp(17))).font).foregroundStyle(ink).lineLimit(1).minimumScaleFactor(0.7)
            }
            .padding(.horizontal, 10)
            .frame(height: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(Still())
        .task(id: isOn) {
            let target = isOn ? 6 : 0
            while parts != target {
                if calm { parts = target; return }
                parts += isOn ? 1 : -1
                guard (try? await Task.sleep(for: .seconds(Timing.checkStep))) != nil else { return }
            }
        }
        .accessibilityLabel(label.replacingOccurrences(of: "\\", with: ""))
        .accessibilityValue(isOn ? "on" : "off")
    }
}
