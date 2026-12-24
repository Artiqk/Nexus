import SwiftUI

/// Ce qui joue sur le PC, d'après now_playing.
struct Track: Equatable {
    let playing: Bool
    let app: String
    let title: String
    let artist: String
    let position: Double?
    let duration: Double?
    let readAt = Date.now

    /// nil : rien ne joue.
    init?(_ json: Json) {
        guard let state = json.text("state"), !state.isEmpty else { return nil }
        playing = state == "playing"
        app = json.text("app") ?? ""
        title = json.text("title") ?? ""
        artist = json.text("artist") ?? ""
        position = (json["position_s"] as? NSNumber)?.doubleValue
        duration = (json["duration_s"] as? NSNumber)?.doubleValue
    }
}

/// Le bandeau « now playing » : état, application, titre, artiste et progression ; un cadre en
/// pointillés quand rien ne joue. La position avance toute seule entre deux lectures du PC.
struct NowPlaying: View {
    let track: Track?

    static func height(_ track: Track?) -> CGFloat { track == nil ? 36 : 84 }

    var body: some View {
        Group {
            if let track { card(track) } else {
                Text("nothing playing").font(Typeface.mono(10).font).foregroundStyle(Palette.brume)
                    .frame(maxWidth: .infinity)
                    .frame(height: Self.height(nil))
                    .overlay { Rectangle().strokeBorder(Palette.trait, style: StrokeStyle(lineWidth: 1, dash: [4, 4])) }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(track.map { ($0.playing ? "Playing " : "Paused ") + $0.title + ($0.artist.isEmpty ? "" : " by " + $0.artist) + " in " + $0.app } ?? "Nothing playing")
    }

    private func card(_ track: Track) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 0) {
                Text(track.playing ? "▶ PLAYING" : "❚❚ PAUSED").foregroundStyle(track.playing ? Palette.cyan : Palette.brume)
                Text(" · " + track.app).foregroundStyle(Palette.brume)
            }
            Text(track.title.isEmpty ? "Unknown title" : track.title).font(Typeface.bold(15).font).foregroundStyle(Palette.craie).padding(.top, 2)
            Text(track.artist).foregroundStyle(Palette.brume)
            Spacer(minLength: 0)
            if let position = track.position, let duration = track.duration, duration > 0 {
                TimelineView(.periodic(from: track.readAt, by: track.playing ? 0.5 : 3600)) { time in
                    let now = min(duration, position + (track.playing ? max(0, time.date.timeIntervalSince(track.readAt)) : 0))
                    HStack(spacing: 6) {
                        GeometryReader { box in
                            ZStack(alignment: .leading) {
                                Palette.acier
                                Palette.cyan.frame(width: box.size.width * now / duration)
                            }
                        }
                        .frame(height: 3)
                        Text(Format.elapsed(now) + " / " + Format.elapsed(duration)).foregroundStyle(Palette.brume).fixedSize()
                    }
                }
                .frame(height: 10)
            }
        }
        .font(Typeface.mono(10).font)
        .lineLimit(1)
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .frame(height: Self.height(track))
        .overlay { Rectangle().strokeBorder(Palette.trait, lineWidth: 1) }
    }
}
