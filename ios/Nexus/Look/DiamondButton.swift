import SwiftUI

struct Diamond: Shape {
    func path(in rect: CGRect) -> Path {
        Path { path in
            path.addLines([CGPoint(x: rect.midX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.midY),
                           CGPoint(x: rect.midX, y: rect.maxY), CGPoint(x: rect.minX, y: rect.midY)])
            path.closeSubpath()
        }
    }
}

/// Le grand losange d'action, aussi large qu'une case du pavage. Seul le losange réagit.
struct DiamondButton: View {
    static let height = Hex.tile

    let label: String
    /// Gris : le bouton attend encore quelque chose.
    var ready = true
    /// Pendant l'action, le losange n'est plus que tracé.
    var busy = false
    /// UNLOCK : un V sous le mot, parallèle aux deux côtés du bas.
    var edge = false
    let action: () -> Void

    var body: some View {
        let ink = busy ? Palette.craie : ready ? Palette.noir : Palette.brume
        Button(action: action) {
            ZStack {
                Diamond().fill(busy ? Palette.noir : ready ? Palette.craie : Palette.acier)
                if busy { Diamond().stroke(Palette.craie, lineWidth: Hex.line).padding(1) }
                Text(label).font(Typeface.pixel(50).font).foregroundStyle(ink)
                if edge { Edge().stroke(ink, lineWidth: 2.5) }
            }
            .contentShape(Diamond())
        }
        .buttonStyle(Still())
        .disabled(!ready || busy)
        .frame(width: Hex.tile * Hex.halfWidth * 2, height: Self.height)
    }

    private struct Edge: Shape {
        func path(in rect: CGRect) -> Path {
            let arm = rect.width * 0.165, tip = rect.height * 0.915
            return Path { $0.addLines([CGPoint(x: rect.midX - arm, y: tip - arm * Hex.slope), CGPoint(x: rect.midX, y: tip), CGPoint(x: rect.midX + arm, y: tip - arm * Hex.slope)]) }
        }
    }
}

/// Sans l'effet d'iOS sous le doigt ni la pâleur d'un bouton inactif : chaque composant dessine ses états.
struct Still: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View { configuration.label }
}
