import SwiftUI

/// Le volet du bas. La barre se tire vers le bas pour fermer ; toucher le voile ou le geste retour ferment aussi.
struct PanelHost: View {
    let panel: Panel?
    @Environment(\.layout) private var layout
    @State private var dragged: CGFloat = 0
    @State private var bodyHeight: CGFloat = 0

    var body: some View {
        ZStack(alignment: .bottom) {
            if let panel {
                Palette.voileVolet
                    .onTapGesture { Router.shared.back() }
                    .accessibilityHidden(true)
                    .transition(.opacity)
                content(panel)
                    .offset(y: dragged)
                    .transition(.move(edge: .bottom))
                    .accessibilityAddTraits(.isModal)
                    .accessibilityAction(.escape) { Router.shared.back() }
            }
        }
        .animation(calm ? nil : .easeOut(duration: Timing.slide), value: panel == nil)
        .onChange(of: panel?.id) { dragged = 0 }
    }

    private func content(_ panel: Panel) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            VStack(spacing: 8) {
                CoinShape(step: 2).fill(Palette.brume).frame(width: 44, height: 4)
                HStack(spacing: 12) {
                    PixelIcon(name: panel.icon, size: 24)
                    GlitchText(text: panel.title, size: Typeface.sp(28), idle: false).minimumScaleFactor(0.6)
                    Spacer(minLength: 0)
                }
                .frame(minHeight: 44)
            }
            .contentShape(Rectangle())
            .gesture(drag)
            .padding(.bottom, 10)
            ScrollView {
                panel.content
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.bottom, 8)
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { bodyHeight = $0 }
            }
            .scrollBounceBehavior(.basedOnSize)
            .frame(height: min(bodyHeight, layout.size.height * 0.86 - 90 - layout.insets.bottom))
        }
        .padding(EdgeInsets(top: 10, leading: 20, bottom: 12 + layout.insets.bottom, trailing: 20))
        .background(CoinShape(step: 4).fill(Palette.noir))
    }

    private var drag: some Gesture {
        DragGesture(coordinateSpace: .global)
            .onChanged { dragged = max(0, $0.translation.height) }
            .onEnded {
                // Fermé si tiré d'un quart de sa hauteur, ou lancé vers le bas
                if $0.translation.height > (bodyHeight + 90) / 4 || $0.velocity.height > 900 { Router.shared.back() }
                else { withAnimation(.easeOut(duration: Timing.slide)) { dragged = 0 } }
            }
    }
}
