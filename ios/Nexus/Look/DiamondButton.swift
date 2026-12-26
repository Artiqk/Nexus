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
        Button(action: action) { Text(label) }
            .buttonStyle(Press { word, down in
                // Sous le doigt comme pendant l'action : plus que tracé
                let line = busy || down
                let ink = line ? Palette.craie : ready ? Palette.noir : Palette.brume
                ZStack {
                    Diamond().fill(line ? Palette.noir : ready ? Palette.craie : Palette.acier)
                    if line { Diamond().stroke(Palette.craie, lineWidth: Hex.line).padding(1) }
                    word.font(Typeface.pixel(50).font).foregroundStyle(ink)
                    if edge { Edge().stroke(ink, lineWidth: 2.5) }
                }
                .frame(width: Hex.tile * Hex.halfWidth * 2, height: Self.height)
                .contentShape(Diamond())
            })
            .disabled(!ready || busy)
    }

    private struct Edge: Shape {
        func path(in rect: CGRect) -> Path {
            let arm = rect.width * 0.165, tip = rect.height * 0.915
            return Path { $0.addLines([CGPoint(x: rect.midX - arm, y: tip - arm * Hex.slope), CGPoint(x: rect.midX, y: tip), CGPoint(x: rect.midX + arm, y: tip - arm * Hex.slope)]) }
        }
    }
}

/// Une action dangereuse (ABORT, KILL) : un losange rouge, à tenir. Tenu, il n'est plus que tracé ; en
/// sortir vaut annulation, et y revenir ne reprend pas.
struct HoldDiamond: View {
    let label: String
    let busy: Bool
    let onStart: () -> Void
    let onEnd: () -> Void

    var body: some View {
        let size = CGSize(width: Hex.tile * Hex.halfWidth * 2, height: DiamondButton.height)
        ZStack {
            Diamond().fill(busy ? Palette.noir : Palette.alerte)
            if busy { Diamond().stroke(Palette.alerte, lineWidth: Hex.line).padding(1) }
            Text(label).font(Typeface.pixel(50).font).foregroundStyle(busy ? Palette.alerteTexte : Palette.craie)
        }
        .frame(width: size.width, height: size.height)
        .contentShape(Diamond())
        .gesture(TouchDown { state, finger in
            switch state {
            case .began: onStart()
            case .changed: if !Diamond().path(in: CGRect(origin: .zero, size: size)).contains(finger) { onEnd() }
            default: onEnd()
            }
        })
        .accessibilityElement(children: .ignore)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { onStart() }
    }
}

/// Le doigt, dès qu'il se pose. Un geste d'UIKit : un DragGesture de SwiftUI peut attendre un instant,
/// surtout dans une page qui défile (KILL est dans celles du rail).
private struct TouchDown: UIGestureRecognizerRepresentable {
    let onChange: (UIGestureRecognizer.State, CGPoint) -> Void

    /// Où le doigt s'est posé, dans le losange et dans la fenêtre.
    final class Coordinator { var local = CGPoint.zero, window = CGPoint.zero }

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Coordinator { Coordinator() }

    func makeUIGestureRecognizer(context: Context) -> UILongPressGestureRecognizer {
        let press = UILongPressGestureRecognizer()
        press.minimumPressDuration = 0
        return press
    }

    func handleUIGestureRecognizerAction(_ press: UILongPressGestureRecognizer, context: Context) {
        let start = context.coordinator, finger = press.location(in: nil)
        // Le converter n'est lu qu'ici : le losange peut disparaître sous le doigt (ABORT, KILL), et le
        // lire quand le doigt se lève ferait planter l'app
        if press.state == .began { (start.local, start.window) = (context.converter.localLocation, finger) }
        onChange(press.state, CGPoint(x: start.local.x + finger.x - start.window.x, y: start.local.y + finger.y - start.window.y))
    }
}

/// Sans l'effet d'iOS sous le doigt ni la pâleur d'un bouton inactif : chaque composant dessine ses états.
struct Still: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View { configuration.label }
}

/// Un bouton qui change et vibre dès que le doigt se pose, sans attendre qu'il se lève.
struct Press<Look: View>: ButtonStyle {
    @ViewBuilder let look: (_ label: ButtonStyleConfiguration.Label, _ down: Bool) -> Look

    func makeBody(configuration: Configuration) -> some View {
        look(configuration.label, configuration.isPressed)
            .onChange(of: configuration.isPressed) { if configuration.isPressed { Haptics.tap() } }
    }
}
