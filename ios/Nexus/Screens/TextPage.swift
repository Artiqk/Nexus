import SwiftUI

/// Un fichier texte du PC en plein écran, par-dessus FILES : son nom, sa taille et son nombre de
/// lignes, puis le texte numéroté. Lecture seule ; rien n'est gardé sur l'iPhone.
struct TextPage: View {
    let file: FilesModel.TextFile
    let onClose: () -> Void

    @Environment(\.layout) private var layout

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(verbatim: file.title).font(Typeface.pixel(Typeface.sp(28)).font).foregroundStyle(Palette.craie)
                    Text(verbatim: file.facts).font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.brume)
                }
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
                CloseHex(action: onClose)
            }
            .padding(EdgeInsets(top: 12, leading: 20, bottom: 8, trailing: 20))
            Rectangle().fill(Palette.acier).frame(height: 1)
            NumberedText(lines: file.lines, longest: file.lines.reduce(0) { max($0, $1.count) })
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(file.lines.prefix(200).map { String($0) }.joined(separator: "\n"))
        }
        .padding(.top, layout.insets.top)
        .padding(.bottom, layout.insets.bottom)
        .frame(width: layout.size.width, height: layout.size.height)
        .background(Palette.noir)
        .accessibilityAddTraits(.isModal)
    }
}

/// Le texte défile dans les deux sens et se pince. Seules les lignes et les colonnes visibles sont
/// dessinées ; les numéros restent à gauche.
private struct NumberedText: View {
    let lines: [[Character]]
    /// Le nombre de lettres de la plus longue ligne.
    let longest: Int

    private static let pad: CGFloat = 12
    /// Entre les numéros et le texte.
    private static let gap: CGFloat = 14
    private static let zooms: ClosedRange<CGFloat> = 0.6...3

    @State private var zoom: CGFloat = 1
    @State private var position = ScrollPosition(edge: .top)
    @State private var offset = CGPoint.zero
    @State private var size = CGSize.zero
    /// Au début d'un pincement : l'agrandissement, et la ligne et la colonne sous les doigts.
    @State private var pinchFrom: (zoom: CGFloat, column: CGFloat, row: CGFloat)?

    /// Les mesures du texte à un agrandissement donné.
    private struct Metrics {
        let font: Font
        let letter: CGFloat
        let line: CGFloat
        let gutter: CGFloat

        init(_ zoom: CGFloat, _ count: Int) {
            let type = Typeface.mono(Typeface.sp(13) * zoom)
            font = type.font
            letter = ("M" as NSString).size(withAttributes: [.font: type.uiFont]).width
            line = type.uiFont.lineHeight
            gutter = NumberedText.pad + letter * CGFloat("\(count)".count) + NumberedText.gap
        }
    }

    var body: some View {
        let m = Metrics(zoom, lines.count)
        Canvas { context, box in
            let first = max(0, Int((offset.y - Self.pad) / m.line)), last = min(lines.count - 1, Int((offset.y - Self.pad + box.height) / m.line) + 1)
            guard first <= last else { return }
            let from = max(0, Int(offset.x / m.letter)), columns = Int((box.width - m.gutter) / m.letter) + 2
            var text = context
            text.clip(to: Path(CGRect(x: m.gutter - Self.gap / 2, y: 0, width: box.width, height: box.height)))
            for i in first...last {
                let y = Self.pad + CGFloat(i) * m.line - offset.y, line = lines[i]
                context.draw(Text(verbatim: "\(i + 1)").font(m.font).foregroundStyle(Palette.trait), at: CGPoint(x: m.gutter - Self.gap, y: y), anchor: .topTrailing)
                guard from < line.count else { continue }
                text.draw(Text(verbatim: String(line[from..<min(line.count, from + columns)])).font(m.font).foregroundStyle(Palette.craie),
                          at: CGPoint(x: m.gutter + CGFloat(from) * m.letter - offset.x, y: y), anchor: .topLeading)
            }
        }
        .overlay {
            ScrollView([.horizontal, .vertical]) {
                Color.clear
                    .frame(width: max(size.width, m.gutter + CGFloat(longest) * m.letter + Self.pad), height: max(size.height, CGFloat(lines.count) * m.line + 2 * Self.pad))
                    .contentShape(Rectangle())
            }
            .scrollIndicators(.hidden)
            .scrollPosition($position)
            .scrollDisabled(pinchFrom != nil)
            .onScrollGeometryChange(for: CGPoint.self) { $0.contentOffset } action: { _, point in offset = CGPoint(x: max(0, point.x), y: max(0, point.y)) }
            .simultaneousGesture(
                MagnifyGesture()
                    .onChanged { pinch in
                        let at = pinch.startLocation
                        let from = pinchFrom ?? (zoom, (offset.x + at.x - m.gutter) / m.letter, (offset.y + at.y - Self.pad) / m.line)
                        pinchFrom = from
                        zoom = min(Self.zooms.upperBound, max(Self.zooms.lowerBound, from.zoom * pinch.magnification))
                        // La même ligne et la même colonne restent sous les doigts
                        let next = Metrics(zoom, lines.count)
                        position.scrollTo(point: CGPoint(x: max(0, from.column * next.letter + next.gutter - at.x), y: max(0, from.row * next.line + Self.pad - at.y)))
                    }
                    .onEnded { _ in pinchFrom = nil }
            )
        }
        .onGeometryChange(for: CGSize.self) { $0.size } action: { size = $0 }
    }
}
