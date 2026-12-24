import SwiftUI

/// Le curseur de VOLUME et des minuteries : la valeur en grand et « now » de part et d'autre de la
/// pointe de l'hexagone, 20 segments, un repère rouge pour le niveau actuel du PC, et l'échelle.
/// On glisse (ou on touche) pour choisir.
struct LevelSlider: View {
    static let height: CGFloat = 96
    /// Ce que le curseur prend à la place de l'hexagone, de chaque côté de sa pointe.
    static let overlap: CGFloat = 34

    let name: String
    let unit: String
    let range: ClosedRange<Int>
    var size: CGFloat = 48
    @Binding var level: Int
    /// Le niveau actuel du PC, s'il est connu.
    var current: Int?

    private static let step = 5
    private static let side: CGFloat = 4
    private static let barTop: CGFloat = 48
    private static let bar: CGFloat = 30
    private static let segments = 20

    @State private var width: CGFloat = 1

    var body: some View {
        let span = CGFloat(range.upperBound - range.lowerBound)
        Canvas { context, box in
            let w = box.width - 2 * Self.side, gap: CGFloat = 3
            let part = (w - gap * CGFloat(Self.segments - 1)) / CGFloat(Self.segments)
            let filled = Int((CGFloat(Self.segments) * CGFloat(level - range.lowerBound) / span).rounded())
            for i in 0..<Self.segments {
                let x = Self.side + CGFloat(i) * (part + gap)
                context.fill(Path(CGRect(x: x, y: Self.barTop, width: part, height: Self.bar)), with: .color(i < filled ? Palette.craie : Palette.acier))
            }
            let small = Typeface.mono(11).font
            if let current {
                let x = Self.side + w * CGFloat(current - range.lowerBound) / span
                let marker = Path { $0.addLines([CGPoint(x: x - 6, y: Self.barTop - 11), CGPoint(x: x + 6, y: Self.barTop - 11), CGPoint(x: x, y: Self.barTop - 3)]) }
                context.fill(marker, with: .color(Palette.alerteTexte))
                context.draw(Text("now \(current)%").font(small).foregroundStyle(Palette.alerteTexte), at: CGPoint(x: box.width - Self.side, y: Self.barTop - 12), anchor: .bottomTrailing)
            }
            func scale(_ value: Int, _ x: CGFloat, _ anchor: UnitPoint) {
                context.draw(Text("\(value)").font(small).foregroundStyle(Palette.brume), at: CGPoint(x: x, y: Self.barTop + Self.bar + 5), anchor: anchor)
            }
            scale(range.lowerBound, Self.side, .topLeading)
            if range.lowerBound == 0 { scale(range.upperBound / 2, box.width / 2, .top) }
            scale(range.upperBound, box.width - Self.side, .topTrailing)
        }
        .overlay(alignment: .topLeading) {
            Text("\(level)\(unit)")
                .font(Typeface.pixel(size).font)
                .foregroundStyle(Palette.craie)
                .frame(height: 44, alignment: .bottomLeading)
                .padding(.leading, Self.side)
                .allowsHitTesting(false)
        }
        .frame(height: Self.height)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
        // Au-dessus de la barre, c'est l'hexagone qu'on touche
        .contentShape(Lower(top: Self.barTop - 11))
        .gesture(DragGesture(minimumDistance: 0).onChanged { drag in
            let part = min(1, max(0, (drag.location.x - Self.side) / (width - 2 * Self.side)))
            choose(range.lowerBound + Int((part * span / CGFloat(Self.step)).rounded()) * Self.step)
        })
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(name)
        .accessibilityValue("\(level)\(unit)")
        .accessibilityAdjustableAction { choose(level + ($0 == .increment ? Self.step : -Self.step)) }
    }

    private func choose(_ value: Int) {
        let next = min(range.upperBound, max(range.lowerBound, value))
        guard next != level else { return }
        level = next
        Haptics.tick()
    }

    private struct Lower: Shape {
        let top: CGFloat
        func path(in rect: CGRect) -> Path { Path(CGRect(x: rect.minX, y: rect.minY + top, width: rect.width, height: rect.height - top)) }
    }
}
