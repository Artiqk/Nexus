import SwiftUI

/// Un mot, une légende, un trait et le temps écoulé. Pendant une attente, dont la fin n'est pas
/// connue, un segment cyan glisse sur le trait ; un transfert remplit le trait et dit son % ; un état
/// en direct n'a que le trait et les secondes.
struct TimerBar: View {
    /// Sans mot, la barre perd sa première ligne.
    var title = ""
    let caption: String
    let since: Date
    var live = false
    /// De 0 à 1 ; nil si la fin n'est pas connue.
    var progress: Double?
    /// Fini : l'horloge s'est arrêtée là.
    var until: Date?
    /// Le remplissage : rouge pendant un maintien dangereux.
    var color = Palette.cyan

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if !title.isEmpty { Text(title).font(Typeface.text(30).font).kerning(30 * 0.08).minimumScaleFactor(0.5).foregroundStyle(Palette.craie).padding(.bottom, 6) }
            Text(caption.uppercased()).font(Typeface.mono(10).font).kerning(10 * 0.2).foregroundStyle(Palette.brume).padding(.bottom, 5)
            TimelineView(.animation(paused: calm || live || progress != nil)) { time in
                Canvas { context, size in
                    context.fill(Path(CGRect(x: 0, y: 1.25, width: size.width, height: 1.5)), with: .color(Palette.craie))
                    if live { return }
                    if let progress { return context.fill(Path(CGRect(x: 0, y: 0, width: size.width * min(1, progress), height: 4)), with: .color(color)) }
                    // Un aller-retour par seconde, à vitesse constante
                    let t = calm ? 0 : time.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 1) * 2
                    let part = size.width * 0.2
                    context.fill(Path(CGRect(x: (size.width - part) * (t < 1 ? t : 2 - t), y: 0, width: part, height: 4)), with: .color(Palette.cyan))
                }
            }
            .frame(height: 4)
            .padding(.bottom, 6)
            HStack {
                TimelineView(.periodic(from: since, by: until != nil ? 3600 : live ? 1 : Timing.clockTick)) { time in
                    let clock = Format.clock((until ?? time.date).timeIntervalSince(since))
                    Text(live ? String(clock.dropLast(2)) : clock).foregroundStyle(Palette.craie)
                }
                Spacer()
                if let progress { Text("\(Int((min(1, progress) * 100).rounded())) %").foregroundStyle(color) }
            }
            .font(Typeface.bold(14).font)
            .monospacedDigit()
        }
        .lineLimit(1)
        .accessibilityElement(children: .combine)
    }
}

/// La barre d'une page qui lit seule : « SCANNING... », « SMAP · DESKTOP PC ». Rien avant 1 s.
struct LoadBar: View {
    let cmdId: String
    let target: String
    let since: Date
    @State private var late = false

    var body: some View {
        ZStack {
            if late { TimerBar(title: Waiting.word(cmdId), caption: (Session.shared.catalogue?.command(cmdId)?.tag).map { $0 + " · " + target } ?? target, since: since) }
        }
        .task {
            guard (try? await Task.sleep(for: .seconds(Timing.loaderAfter))) != nil else { return }
            late = true
        }
    }
}
