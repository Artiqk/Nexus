import SwiftUI

/// Où en est la page sous le doigt, lu par le seul rail : sa page ne se redessine pas à chaque image.
@MainActor @Observable
final class RailPosition {
    /// En pages ; nil quand aucun doigt ne la mène.
    fileprivate(set) var at: CGFloat?
}

/// Les pages d'un rail, côte à côte : elles suivent le doigt, et glissent quand on touche le rail.
struct RailPager<Page: View>: View {
    let count: Int
    @Binding var choice: Int
    let position: RailPosition
    /// Un maintien est en cours : la page ne bouge pas.
    var locked = false
    @ViewBuilder let page: (Int) -> Page

    @State private var scroll = ScrollPosition()
    /// Faux pendant le glissement parti du rail : lui seul mène alors la page.
    @State private var byFinger = false
    /// La page où le doigt a mené : un autre choix vient du rail.
    @State private var reached = 0
    @Environment(\.layout) private var layout
    @Environment(\.front) private var front

    var body: some View {
        let width = layout.size.width
        ScrollView(.horizontal) {
            HStack(spacing: 0) {
                ForEach(0..<count, id: \.self) { i in
                    page(i)
                        .frame(width: width)
                        // Les pages d'à côté restent là, mais n'interrogent pas le serveur
                        .environment(\.front, front && i == choice)
                        .accessibilityHidden(i != choice)
                }
            }
        }
        .scrollTargetBehavior(.paging)
        .scrollPosition($scroll)
        .scrollDisabled(locked)
        .scrollIndicators(.hidden, axes: .horizontal)
        .onScrollPhaseChange { _, phase in
            if phase == .interacting { byFinger = true }
            if phase == .idle {
                byFinger = false
                position.at = nil
            }
        }
        .onScrollGeometryChange(for: CGFloat.self) { $0.contentOffset.x } action: { _, x in
            guard byFinger else { return }
            let at = min(CGFloat(count - 1), max(0, x / width))
            position.at = at
            let next = Int(at.rounded())
            guard next != choice else { return }
            Haptics.tick()
            reached = next
            choice = next
        }
        .onChange(of: choice) {
            guard choice != reached else { return }
            reached = choice
            byFinger = false
            position.at = nil
            withAnimation(calm ? nil : Timing.out(Timing.pageSlide)) { scroll.scrollTo(x: CGFloat(choice) * width) }
        }
    }
}
