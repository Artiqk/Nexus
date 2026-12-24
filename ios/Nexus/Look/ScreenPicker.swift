import SwiftUI

/// SCREENSHOT : un petit hexagone numéroté par écran du PC, blanc quand il est choisi. Il en reste
/// toujours au moins un.
struct ScreenPicker: View {
    let count: Int
    /// « 1,2 » ; vide pour tous les écrans.
    let selection: String
    let onChange: (String) -> Void
    let onRefused: () -> Void

    private static let r: CGFloat = 17

    static func chosen(_ selection: String, _ count: Int) -> Set<Int> {
        let picked = Set(selection.split(separator: ",").compactMap { Int($0) }.filter { (1...max(1, count)).contains($0) })
        return picked.isEmpty ? Set(1...max(1, count)) : picked
    }

    var body: some View {
        let chosen = Self.chosen(selection, count)
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                ForEach(1...max(1, count), id: \.self) { n in
                    let on = chosen.contains(n)
                    Button { toggle(n, chosen) } label: {
                        ZStack {
                            if on { HexShape().fill(Palette.craie) }
                            HexShape().stroke(on ? Palette.craie : Palette.brume, lineWidth: 1.5)
                            Text("\(n)").font(Typeface.pixel(22).font).foregroundStyle(on ? Palette.noir : Palette.brume)
                        }
                        .frame(width: 2 * Self.r * Hex.halfWidth, height: 2 * Self.r)
                        .padding(.horizontal, 10)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(Still())
                    .accessibilityLabel("Screen \(n)")
                    .accessibilityValue(on ? "chosen" : "")
                }
            }
            Text("SCREENS").font(Typeface.pixel(14).font).foregroundStyle(Palette.brume).padding(.top, 6)
        }
        .frame(height: 2 * Self.r + 22, alignment: .top)
    }

    private func toggle(_ n: Int, _ chosen: Set<Int>) {
        guard chosen != [n] else {
            Haptics.granted()
            return onRefused()
        }
        Haptics.tap()
        let next = chosen.symmetricDifference([n])
        onChange(next.count == count ? "" : next.sorted().map(String.init).joined(separator: ","))
    }
}
