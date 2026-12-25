import SwiftUI

/// L'ouverture IRIS, de HACK au menu : du noir, un hexagone cyan s'ouvre au centre et dévoile le
/// menu. WAVE et TRIANGLES sont des passages d'une page à l'autre (Router, HexReveal).
/// Un toucher passe directement au menu.
struct IntroOverlay: View {
    /// Le menu commence à paraître.
    let onReveal: () -> Void
    let onDone: () -> Void

    @State private var revealed = false
    @State private var iris: HexRun?
    @Environment(\.layout) private var layout

    private static let length = 0.34

    var body: some View {
        HexReveal(run: iris) { Palette.noir.modifier(Skip(finish: finish)) }
            .task {
                reveal()
                iris = opening
                // IRIS finit quand iOS le dit ; cette attente ne sert qu'à ne jamais rester sur le noir
                guard (try? await Task.sleep(for: .seconds(Self.length + 1))) != nil else { return }
                finish()
            }
    }

    /// Un hexagone couvre l'écran quand son apothème dépasse la demi-diagonale. Il part doucement : p³.
    private var opening: HexRun {
        HexRun(id: UUID(), center: layout.center, from: 30, to: hypot(layout.center.x, layout.center.y) / Hex.halfWidth, length: Self.length,
               curve: CAMediaTimingFunction(controlPoints: 1 / 3, 0, 2 / 3, 0), inverse: true, line: 3, onEnd: finish)
    }

    /// Un toucher, n'importe où, passe au menu.
    private struct Skip: ViewModifier {
        let finish: () -> Void

        func body(content: Content) -> some View {
            content
                .contentShape(Rectangle())
                .onTapGesture { finish() }
                .accessibilityLabel("Opening animation, tap to skip")
        }
    }

    private func reveal() {
        guard !revealed else { return }
        revealed = true
        onReveal()
    }

    private func finish() {
        reveal()
        onDone()
    }
}
