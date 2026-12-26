import SwiftUI

/// L'icône d'une commande, dans la case principale. Elle se découpe en bandes décalées chaque fois
/// que glitch change.
struct BigIcon: View {
    /// Un cinquième de moins que les 160 d'Android, au choix d'Antoine.
    static let size: CGFloat = 128

    let name: String
    var tint: Color?
    var glitch = 0

    @Environment(\.displayScale) private var scale
    @State private var glitching = false

    var body: some View {
        let pixel = (Self.size * scale / 16).rounded(.down) / scale
        TimelineView(.animation(paused: !glitching)) { time in
            Canvas { context, size in
                _ = time.date
                var icon = context.resolve(Image(uiImage: PixelIcon.image(name)).renderingMode(tint == nil ? .original : .template).interpolation(.none))
                if let tint { icon.shading = .color(tint) }
                let holes = PixelIcon.holes(name).map { context.resolve(Image(uiImage: $0).interpolation(.none)) }
                let side = pixel * 16
                let left = ((size.width - side) / 2 * scale).rounded() / scale, top = ((size.height - side) / 2 * scale).rounded() / scale
                guard glitching else {
                    let place = CGRect(x: left, y: top, width: side, height: side)
                    if let holes { context.draw(holes, in: place) }
                    return context.draw(icon, in: place)
                }
                // Des bandes d'une à quatre lignes, une sur trois décalée d'un ou deux pixels de l'icône
                var row = 0
                while row < 16 {
                    let end = min(16, row + .random(in: 1...4))
                    let shift = Int.random(in: 0..<3) == 0 ? CGFloat(Int.random(in: -2...2)) * pixel : 0
                    context.drawLayer { band in
                        band.clip(to: Path(CGRect(x: 0, y: top + CGFloat(row) * pixel, width: size.width, height: CGFloat(end - row) * pixel)))
                        if let holes { band.draw(holes, in: CGRect(x: left + shift, y: top, width: side, height: side)) }
                        band.draw(icon, in: CGRect(x: left + shift, y: top, width: side, height: side))
                    }
                    row = end
                }
            }
        }
        // De la place pour les bandes décalées
        .frame(width: Self.size + 48, height: Self.size)
        .task(id: glitch) {
            guard glitch > 0, !calm else { return }
            glitching = true
            try? await Task.sleep(for: .seconds(Timing.iconGlitch))
            if !Task.isCancelled { glitching = false }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
