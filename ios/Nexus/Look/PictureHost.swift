import SwiftUI

/// Une image à montrer en plein écran : une capture d'écran, ou une image de FILES.
struct Picture: Identifiable {
    let id = UUID()
    let image: UIImage
    let title: String
    let info: String
    /// Ce que SAVE garde ; nil : l'image ne s'enregistre pas.
    var data: Data?
    /// La vignette d'où l'image grandit, dans l'écran ; nil : elle paraît sur place.
    var from: CGRect?

    /// « SCREENS 1,2 · 5120×1440 »
    static func shotInfo(_ screens: String, _ image: UIImage) -> String {
        "SCREENS " + (screens.isEmpty ? "ALL" : screens) + " · \(Int(image.size.width * image.scale))×\(Int(image.size.height * image.scale))"
    }
}

/// L'image de FILES, de SCREENSHOT et du volet, par-dessus tout l'écran. Elle reste là le temps de
/// retourner à sa vignette.
struct PictureHost: View {
    let picture: Picture?
    @State private var shown: Picture?

    var body: some View {
        ZStack {
            if let shown {
                PictureViewer(picture: shown, closing: picture == nil) {
                    self.shown = nil
                    Router.shared.pictureOpen = false
                }
                .id(shown.id)
            }
        }
        .onChange(of: picture?.id) {
            guard let picture else { return }
            shown = picture
            Router.shared.pictureOpen = true
        }
    }
}

/// Pincer, glisser et toucher deux fois. Un toucher cache ou montre l'en-tête et le losange ; ils se
/// cachent aussi quand on agrandit.
private struct PictureViewer: View {
    let picture: Picture
    let closing: Bool
    let onClosed: () -> Void

    /// L'image est à sa place à l'écran ; sinon, sur sa vignette.
    @State private var grown = false
    @State private var controls = true
    @State private var saved = false
    /// Agrandissement par-dessus l'image entière à l'écran, et décalage de son centre.
    @State private var zoom: CGFloat = 1
    @State private var pan = CGSize.zero
    /// Ce qu'ils valaient au début du geste.
    @State private var pinchFrom: CGFloat?
    @State private var panFrom: CGSize?
    @Environment(\.layout) private var layout

    private static let maxZoom: CGFloat = 6
    /// Au moins 4 pixels de l'écran par pixel de l'image.
    private static let maxPixel: CGFloat = 4
    private static let doubleTap: CGFloat = 2.5
    /// Au-delà, un double toucher ramène l'image entière.
    private static let zoomed: CGFloat = 1.05

    @Environment(\.displayScale) private var scale

    var body: some View {
        let place = grown ? target : picture.from ?? target
        ZStack(alignment: .topLeading) {
            Color.black.opacity(grown ? 1 : 0)
            Image(uiImage: picture.image)
                .resizable()
                .frame(width: place.width, height: place.height)
                .opacity(grown || picture.from != nil ? 1 : 0)
                .position(x: place.midX, y: place.midY)
                .accessibilityLabel(picture.title + ", pinch or double tap to zoom")
            Color.clear
                .contentShape(Rectangle())
                .gesture(taps)
                .simultaneousGesture(drag)
                .simultaneousGesture(pinch)
                .accessibilityHidden(true)
            if controls { bars.modifier(Along(p: grown ? 1 : 0, opacity: { max(0, ($0 - 0.6) / 0.4) })) }
        }
        .frame(width: layout.size.width, height: layout.size.height)
        .clipped()
        .allowsHitTesting(!closing)
        .accessibilityAddTraits(.isModal)
        .accessibilityAction(.escape) { Router.shared.back() }
        .onAppear { withAnimation(calm ? nil : Timing.inOut(Timing.pictureOpen)) { grown = true } }
        .onChange(of: closing) {
            guard closing else { return }
            if calm { return onClosed() }
            withAnimation(Timing.inOut(Timing.pictureBack)) { grown = false } completion: { onClosed() }
        }
    }

    private var bars: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(verbatim: picture.title).font(Typeface.pixel(Typeface.sp(28)).font).foregroundStyle(Palette.craie)
                    if !picture.info.isEmpty { Text(verbatim: picture.info).font(Typeface.mono(Typeface.sp(12)).font).foregroundStyle(Palette.brume) }
                }
                .lineLimit(1)
                .frame(maxWidth: .infinity, alignment: .leading)
                CloseHex { Router.shared.back() }
            }
            .padding(EdgeInsets(top: 12 + layout.insets.top, leading: 20, bottom: 8, trailing: 20))
            .background(Palette.voile)
            Spacer(minLength: 0)
            SaveZone(data: picture.data, saved: $saved)
                .padding(.bottom, layout.insets.bottom)
                .background(Palette.voile)
        }
    }

    // MARK: - La place de l'image

    /// L'image entière à l'écran, en points.
    private var fitted: CGSize {
        let size = picture.image.size
        let fit = min(layout.size.width / size.width, layout.size.height / size.height)
        return CGSize(width: size.width * fit, height: size.height * fit)
    }

    private var target: CGRect {
        let size = CGSize(width: fitted.width * zoom, height: fitted.height * zoom)
        return CGRect(x: layout.center.x + pan.width - size.width / 2, y: layout.center.y + pan.height - size.height / 2, width: size.width, height: size.height)
    }

    /// L'image ne quitte jamais le bord de l'écran.
    private func clamped(_ value: CGSize) -> CGSize {
        let x = max(0, (fitted.width * zoom - layout.size.width) / 2), y = max(0, (fitted.height * zoom - layout.size.height) / 2)
        return CGSize(width: max(-x, min(x, value.width)), height: max(-y, min(y, value.height)))
    }

    /// Agrandit en gardant point sous le doigt.
    private func zoom(to value: CGFloat, around point: CGPoint) {
        let before = zoom > Self.zoomed
        let most = max(Self.maxZoom, Self.maxPixel * picture.image.size.width / (fitted.width * scale))
        let next = max(1, min(most, value)), ratio = next / zoom
        let c = CGPoint(x: layout.center.x + pan.width, y: layout.center.y + pan.height)
        zoom = next
        pan = clamped(CGSize(width: point.x + (c.x - point.x) * ratio - layout.center.x, height: point.y + (c.y - point.y) * ratio - layout.center.y))
        let after = zoom > Self.zoomed
        if before != after { controls = !after }
    }

    // MARK: - Les gestes

    private var taps: some Gesture {
        SpatialTapGesture(count: 2).onEnded { tap in
            // Au moins de quoi remplir l'écran, sans bande noire
            let fill = max(layout.size.width / fitted.width, layout.size.height / fitted.height)
            zoom(to: zoom > Self.zoomed ? 1 : max(Self.doubleTap, fill), around: tap.location)
        }
        .exclusively(before: TapGesture().onEnded { controls.toggle() })
    }

    private var drag: some Gesture {
        DragGesture()
            .onChanged { drag in
                // Pendant un pincement, l'image suit déjà les doigts
                guard pinchFrom == nil else { return panFrom = nil }
                let from = panFrom ?? CGSize(width: pan.width - drag.translation.width, height: pan.height - drag.translation.height)
                panFrom = from
                pan = clamped(CGSize(width: from.width + drag.translation.width, height: from.height + drag.translation.height))
            }
            .onEnded { drag in
                guard let from = panFrom else { return }
                panFrom = nil
                // Lancée, elle glisse encore un peu
                withAnimation(calm ? nil : .easeOut(duration: 0.4)) {
                    pan = clamped(CGSize(width: from.width + drag.predictedEndTranslation.width, height: from.height + drag.predictedEndTranslation.height))
                }
            }
    }

    private var pinch: some Gesture {
        MagnifyGesture(minimumScaleDelta: 0)
            .onChanged { pinch in
                let from = pinchFrom ?? zoom
                pinchFrom = from
                zoom(to: from * pinch.magnification, around: pinch.startLocation)
            }
            .onEnded { _ in pinchFrom = nil }
    }
}
