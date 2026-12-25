import SwiftUI

/// Le rail (docs/UI-CONVENTIONS.md) : une légende grise, les choix, un trait gris et un bloc
/// blanc sous le choix. Le bloc s'étire vers l'autre côté, puis sa queue le rattrape.
struct RailSwitch: View {
    let caption: String
    let labels: [String]
    @Binding var choice: Int
    var width: CGFloat = 180
    /// Faux : la légende n'est que lue par VoiceOver.
    var showsCaption = true
    /// Les pages qu'il commande : sous le doigt, le bloc les suit.
    var follows: RailPosition?

    @State private var previous = 0
    @State private var start: Date?

    var body: some View {
        let finger = follows?.at
        TimelineView(.animation(paused: start == nil)) { time in
            let p = start.map { min(1, max(0, time.date.timeIntervalSince($0) / Timing.railSwitch)) } ?? 1
            let part = width / CGFloat(labels.count)
            let from = CGFloat(previous) * part, to = CGFloat(choice) * part
            let lead = finger.map { $0 * part } ?? from + (to - from) * min(1, p * 2)
            let tail = finger.map { $0 * part } ?? from + (to - from) * max(0, p * 2 - 1)
            VStack(alignment: .leading, spacing: 0) {
                if showsCaption { Text(caption.uppercased()).font(Typeface.mono(Typeface.sp(11)).font).kerning(11 * 0.2).foregroundStyle(Palette.brume).padding(.bottom, 5) }
                HStack(spacing: 0) {
                    ForEach(labels.indices, id: \.self) { i in
                        // Les libellés s'échangent à mi-course
                        Text(labels[i])
                            .foregroundStyle(i == (finger == nil && p < 0.5 ? previous : choice) ? Palette.craie : Palette.brume)
                            .padding(.leading, 2)
                            .frame(width: part, alignment: .leading)
                    }
                }
                .font(Typeface.pixel(Typeface.sp(18)).font)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .padding(.bottom, 6)
                ZStack(alignment: .leading) {
                    Rectangle().fill(Palette.trait).frame(height: 1.5)
                    Rectangle().fill(Palette.craie).frame(width: abs(lead - tail) + part, height: 4).offset(x: min(lead, tail))
                }
                .frame(height: 4)
            }
        }
        .frame(width: width)
        .frame(minHeight: 44)
        .contentShape(Rectangle())
        .onTapGesture { choose(min(labels.count - 1, max(0, Int($0.x * CGFloat(labels.count) / width)))) }
        .task(id: start) {
            guard start != nil, (try? await Task.sleep(for: .seconds(Timing.railSwitch))) != nil else { return }
            start = nil
        }
        // Changé d'ailleurs, en glissant la page : le bloc y va aussi
        .onChange(of: choice) { old, _ in
            guard follows == nil, start == nil, !calm else { return }
            previous = old
            start = .now
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(caption)
        .accessibilityValue(labels[choice])
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { choose((choice + 1) % labels.count) }
    }

    private func choose(_ value: Int) {
        guard value != choice else { return }
        previous = choice
        choice = value
        start = calm ? nil : .now
        Haptics.tick()
    }
}
