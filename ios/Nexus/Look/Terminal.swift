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

    @State private var until: Date?

    var body: some View {
        TimelineView(.animation(paused: until == nil)) { _ in
            if until == nil { label } else { glitched }
        }
        .task(id: text) {
            guard !calm else { return }
            do {
                repeat {
                    until = .now + Timing.glitch
                    try await Task.sleep(for: .seconds(Timing.glitch))
                    until = nil
                    try await Task.sleep(for: .seconds(.random(in: Timing.idleGlitch)))
                } while idle
            } catch { until = nil }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(text)
    }

    private var label: some View {
        Text(text).font(Typeface.pixel(size).font).foregroundStyle(Palette.craie).lineLimit(1)
    }

    private var glitched: some View {
        let bands = Int.random(in: 4...7)
        return ZStack {
            label.opacity(70 / 255).offset(x: Bool.random() ? 4 : -4)
            ForEach(0..<bands, id: \.self) { i in
                label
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
