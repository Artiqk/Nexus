import SwiftUI

/// Une jauge en direct du PROFILER : le nom, un détail, les 20 dernières mesures en petites barres, la
/// valeur en grand, et dessous une barre en segments.
struct LiveMeter: View {
    struct Reading: Equatable {
        /// De 0 à 1 ; nil si inconnu.
        var level: Double?
        var value = "--"
        var detail = ""
    }

    struct Series: Equatable {
        static let history = 20

        let name: String
        private(set) var now = Reading()
        /// La mesure d'avant : la barre et le nombre en partent.
        private(set) var before = Reading()
        private(set) var levels: [Double?] = []
        private(set) var at: Date?

        init(_ name: String) { self.name = name }

        mutating func set(_ reading: Reading) {
            before = now
            now = reading
            levels = (levels + [reading.level]).suffix(Self.history)
            at = .now
        }
    }

    let state: Series
    /// La mesure dont le trajet est fini.
    @State private var settled: Date?

    private static let segments = 24
    private static let historyWidth: CGFloat = 104
    private static let titleWidth: CGFloat = 66

    var body: some View {
        VStack(spacing: 0) {
            // L'historique se retire s'il ne reste pas la place entre le détail et la valeur
            ViewThatFits(in: .horizontal) {
                line(history: true)
                line(history: false)
            }
            .frame(height: 44, alignment: .bottom)
            gliding { glide in Canvas { context, size in bar(context, size, glide) } }.frame(height: 12)
        }
        .padding(.bottom, 6)
        .task(id: state.at) {
            guard (try? await Task.sleep(for: .seconds(Timing.meter))) != nil else { return }
            settled = state.at
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(state.name)
        .accessibilityValue(state.now.value + (state.now.detail.isEmpty ? "" : ", " + state.now.detail))
    }

    /// Ce qui rejoint la nouvelle mesure en 0,3 s, de 0 à 1.
    private func gliding<Content: View>(@ViewBuilder _ content: @escaping (Double) -> Content) -> some View {
        let moving = !calm && state.at != settled
        return TimelineView(.animation(paused: !moving)) { time in
            let t = moving ? time.date.timeIntervalSince(state.at ?? .distantPast) / Timing.meter : 1
            content(Timing.inOut.value(at: min(1, max(0, t))))
        }
    }

    private func line(history: Bool) -> some View {
        HStack(alignment: .lastTextBaseline, spacing: 0) {
            Text(state.name).font(Typeface.pixel(24).font).foregroundStyle(Palette.craie).fixedSize().frame(width: Self.titleWidth, alignment: .leading)
            Text(state.now.detail).font(Typeface.mono(11).font).foregroundStyle(Palette.brume).fixedSize()
            Spacer(minLength: 10)
            if history {
                gliding { glide in Canvas { context, size in bars(context, size, glide) } }
                    .frame(width: Self.historyWidth, height: 16)
                    .padding(.trailing, 12)
            }
            // La place de la valeur d'arrivée : rien ne bouge pendant que le nombre court
            Text(state.now.value).fixedSize().hidden()
                .overlay(alignment: .trailing) { gliding { Text(Self.counted(state.before.value, state.now.value, $0)).fixedSize() } }
                .font(Typeface.pixel(32).font)
                .foregroundStyle(Palette.craie)
        }
    }

    /// Tout l'historique glisse d'un cran vers la gauche, la nouvelle barre entre à droite.
    private func bars(_ context: GraphicsContext, _ size: CGSize, _ glide: Double) {
        let step = size.width / CGFloat(Series.history)
        let first = Series.history - state.levels.count
        for (i, level) in state.levels.enumerated() {
            let height = level.map { max(2, $0 * size.height) } ?? 1
            let x = (CGFloat(first + i) + 1 - glide) * step
            context.fill(Path(CGRect(x: x, y: size.height - height, width: step - 1.5, height: height)), with: .color(i == state.levels.count - 1 ? Palette.craie : Palette.brume))
        }
    }

    private func bar(_ context: GraphicsContext, _ size: CGSize, _ glide: Double) {
        let count = CGFloat(Self.segments), gap: CGFloat = 2
        let width = (size.width - gap * (count - 1)) / count
        let shown = state.now.level.map { now in (state.before.level ?? now) + (now - (state.before.level ?? now)) * glide }
        // Un arrondi ne doit pas remplir un segment de trop
        let filled = Int((min(1, shown ?? 0) * Double(Self.segments) - 0.0001).rounded(.up))
        for i in 0..<Self.segments {
            context.fill(Path(CGRect(x: CGFloat(i) * (width + gap), y: 0, width: width, height: size.height)), with: .color(i < filled ? Palette.craie : Palette.acier))
        }
    }

    /// Le nombre entre deux mesures, avec les décimales et l'unité de la nouvelle ; la nouvelle tout de
    /// suite si l'unité change ou si un nombre manque.
    static func counted(_ before: String, _ now: String, _ glide: Double) -> String {
        guard glide < 1 else { return now }
        func split(_ text: String) -> (number: Substring, unit: Substring) {
            let number = text.prefix { $0.isASCII && $0.isNumber || $0 == "." }
            return (number, text[number.endIndex...])
        }
        let a = split(before), b = split(now)
        guard a.unit == b.unit, let from = Double(a.number), let to = Double(b.number) else { return now }
        let decimals = b.number.split(separator: ".").dropFirst().first?.count ?? 0
        return String(format: "%.\(decimals)f", from + (to - from) * glide) + b.unit
    }
}
