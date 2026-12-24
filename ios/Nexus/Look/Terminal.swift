import SwiftUI

/// Les lignes d'un terminal, tapées lettre après lettre dans l'ordre où elles arrivent.
@MainActor @Observable
final class TerminalText {
    struct Line: Identifiable {
        let id: Int
        var text: String
        let color: Color
    }

    private(set) var lines: [Line] = []

    /// Remplace tout, sans rien taper.
    func set(_ texts: [(String, Color)]) { lines = texts.enumerated().map { Line(id: $0.offset, text: $0.element.0, color: $0.element.1) } }

    func type(_ text: String, _ color: Color) async throws {
        let at = lines.count
        lines.append(Line(id: at, text: calm ? text : "", color: color))
        var shown = 0
        while !calm && shown < text.count {
            shown += 2
            lines[at].text = String(text.prefix(shown))
            try await Task.sleep(for: .seconds(Timing.type))
        }
    }
}

struct Terminal: View {
    let text: TerminalText

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            ForEach(text.lines) { line in
                Text(line.text).foregroundStyle(line.color)
            }
            TimelineView(.periodic(from: .now, by: Timing.cursorBlink)) { time in
                let on = calm || Int(time.date.timeIntervalSinceReferenceDate / Timing.cursorBlink) % 2 == 0
                Rectangle().fill(Palette.craie).frame(width: 8, height: 15).opacity(on ? 1 : 0)
            }
            .padding(.top, 3)
            .accessibilityHidden(true)
        }
        .font(Typeface.mono(Typeface.sp(13)).font)
        .lineSpacing(2)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(CoinShape().fill(Palette.noir))
    }
}

/// Un titre qui se brouille un instant : des bandes décalées et un fantôme gris.
struct GlitchText: View {
    let text: String
    let size: CGFloat
    /// De temps en temps tout seul, ou seulement à l'apparition.
    var idle = true

    var body: some View {
        Text(text)
            .font(Typeface.pixel(size).font)
            .foregroundStyle(Palette.craie)
            .lineLimit(1)
            .modifier(Glitch(trigger: text, idle: idle))
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(text)
    }
}

/// Brouille un texte chaque fois que trigger change.
struct Glitch: ViewModifier {
    let trigger: AnyHashable
    /// Aussi à l'apparition.
    var atStart = true
    /// Et de temps en temps tout seul.
    var idle = false

    @State private var glitching = false
    @State private var seen: AnyHashable?

    func body(content: Content) -> some View {
        TimelineView(.animation(paused: !glitching)) { _ in
            if glitching { bands(content) } else { content }
        }
        .task(id: trigger) {
            let first = seen == nil
            seen = trigger
            guard !calm, atStart || !first else { return }
            do {
                repeat {
                    glitching = true
                    try await Task.sleep(for: .seconds(Timing.glitch))
                    glitching = false
                    guard idle else { return }
                    try await Task.sleep(for: .seconds(.random(in: Timing.idleGlitch)))
                } while true
            } catch { glitching = false }
        }
    }

    private func bands(_ content: Content) -> some View {
        let bands = Int.random(in: 4...7)
        return ZStack {
            content.opacity(70 / 255).offset(x: Bool.random() ? 4 : -4)
            ForEach(0..<bands, id: \.self) { i in
                content
                    .mask { Band(from: CGFloat(i) / CGFloat(bands), to: CGFloat(i + 1) / CGFloat(bands)) }
                    // Deux bandes sur trois bougent, de 8 points au plus, par blocs de 2
                    .offset(x: Int.random(in: 0..<3) > 0 ? CGFloat(Int.random(in: -4...4) * 2) : 0)
            }
        }
    }

    private struct Band: Shape {
        let from: CGFloat
        let to: CGFloat
        func path(in rect: CGRect) -> Path { Path(CGRect(x: rect.minX, y: rect.height * from, width: rect.width, height: rect.height * (to - from))) }
    }
}
