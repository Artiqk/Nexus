import SwiftUI

/// Une attente dont la fin n'est pas connue : un mot, une légende, un trait où glisse un
/// segment cyan, et le temps écoulé.
struct TimerBar: View {
    let title: String
    let caption: String
    let since: Date

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(title).font(Typeface.text(30).font).kerning(30 * 0.08).minimumScaleFactor(0.5).foregroundStyle(Palette.craie).padding(.bottom, 6)
            Text(caption.uppercased()).font(Typeface.mono(10).font).kerning(10 * 0.2).foregroundStyle(Palette.brume).padding(.bottom, 5)
            TimelineView(.animation(paused: calm)) { time in
                Canvas { context, size in
                    context.fill(Path(CGRect(x: 0, y: 1.25, width: size.width, height: 1.5)), with: .color(Palette.craie))
                    // Un aller-retour par seconde, à vitesse constante
                    let t = calm ? 0 : time.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1) * 2
                    let part = size.width * 0.2
                    context.fill(Path(CGRect(x: (size.width - part) * (t < 1 ? t : 2 - t), y: 0, width: part, height: 4)), with: .color(Palette.cyan))
                }
            }
            .frame(height: 4)
            .padding(.bottom, 6)
            TimelineView(.periodic(from: since, by: Timing.clockTick)) { time in
                Text(Format.clock(time.date.timeIntervalSince(since))).font(Typeface.bold(14).font).monospacedDigit().foregroundStyle(Palette.craie)
            }
        }
        .lineLimit(1)
        .accessibilityElement(children: .combine)
    }
}
