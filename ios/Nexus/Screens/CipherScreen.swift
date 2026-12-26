import SwiftUI

/// SEC_CHAT : la discussion avec la personne au PC (maquette 2-phone-v2). Ouvrir la page ouvre la ligne ;
/// la quitter la laisse ouverte, le bouton rouge la coupe.
struct CipherScreen: View {
    let agent: Agent

    private static let side: CGFloat = 20

    @State private var draft = ""
    @State private var keyboard: CGFloat = 0
    @State private var started = false
    @State private var position = ScrollPosition(edge: .bottom)
    @State private var holdStart: Date?
    @State private var stopSound: (() -> Void)?
    @FocusState private var focused: Bool
    @Environment(\.layout) private var layout
    @Environment(\.front) private var front

    private var session: CipherSession { .of(agent) }
    private var text: String { draft.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: layout.center).equatable()
            switch session.state {
            case .open: chat
            case .cut: ended
            case .keyChanged: newKey
            case .failed(let why): failure(why)
            case .idle, .opening: opening
            }
        }
        .readsKeyboard($keyboard)
        .onAppear {
            guard !started else { return }
            started = true
            session.start()
        }
        .onChange(of: front, initial: true) { session.visible = front }
        .onChange(of: session.isOpen) { if !session.isOpen { draft = "" } }
        .onBack {
            session.abandon()
            return false
        }
        .onClose { session.visible = false }
    }

    private func head(_ info: String, live: Bool = false) -> some View {
        VStack(spacing: 0) {
            AgentLine(title: agent.name, info: info, live: live)
            HStack(spacing: 12) {
                PathTag(category: Session.shared.catalogue?.category(CommandIds.cipher)?.label ?? "", name: Session.shared.catalogue?.command(CommandIds.cipher)?.tag ?? "SEC_CHAT", p: 1, size: 30)
                CloseHex {
                    if session.isOpen { return session.close() }
                    session.abandon()
                    Router.shared.close()
                }
                    .accessibilityLabel(session.isOpen ? "Cut the line" : "Close")
            }
            .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 8, trailing: Self.side))
        }
        .padding(.top, layout.insets.top)
    }

    private var status: String { Format.status(Session.shared.agents.first { $0.id == agent.id } ?? agent) }

    // MARK: - La discussion

    private var chat: some View {
        VStack(alignment: .leading, spacing: 0) {
            TimelineView(.periodic(from: session.opened, by: 1)) { time in
                head("line open · " + Format.elapsed(max(0, time.date.timeIntervalSince(session.opened))), live: true)
            }
            Text("LOCKED END TO END")
                .font(Typeface.mono(Typeface.sp(11)).font)
                .kerning(1)
                .foregroundStyle(Palette.brume)
                .padding(.leading, Self.side)
                .padding(.bottom, 6)
            log
            foot
        }
        .frame(width: layout.size.width, height: layout.size.height)
        .onChange(of: session.messages.count) { position.scrollTo(edge: .bottom) }
        .onChange(of: keyboard) { position.scrollTo(edge: .bottom) }
    }

    private var log: some View {
        let messages = session.messages
        let me = CipherSession.firstName(Session.shared.pairing?.name ?? "me")
        return ScrollView {
            VStack(spacing: 8) {
                ForEach(Array(messages.enumerated()), id: \.element.id) { i, message in
                    // Le nom et l'heure, au début de chaque suite
                    if i == 0 || messages[i - 1].mine != message.mine || Format.hour(messages[i - 1].at) != Format.hour(message.at) {
                        Sender(name: message.mine ? me : agent.name, message: message)
                    }
                    Bubble(message: message)
                }
            }
            .padding(12)
        }
        .scrollPosition($position)
        .defaultScrollAnchor(.bottom)
        .scrollDismissesKeyboard(.interactively)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background {
            CipherSkull(pixel: 14, seed: 7, broken: 1).opacity(0.13)
        }
        .background(Veil())
        .clipped()
        .padding(EdgeInsets(top: 0, leading: Self.side, bottom: 12, trailing: Self.side))
    }

    private var foot: some View {
        let ready = !text.isEmpty
        return HStack(spacing: 10) {
            TextField("", text: $draft, prompt: Text(verbatim: "message").font(Typeface.mono(Typeface.sp(15)).font).foregroundStyle(Palette.brume))
                .font(Typeface.pixel(Typeface.sp(22)).font)
                .foregroundStyle(Palette.craie)
                .tint(Palette.cyan)
                .submitLabel(.send)
                .focused($focused)
                .onChange(of: draft) { if draft.utf16.count > CipherLine.most { draft = CipherLine.cut(draft) } }
                .onSubmit {
                    send()
                    focused = true
                }
                .padding(.horizontal, 12)
                .frame(height: 44)
                .background(Palette.acier)
                .overlay(alignment: .bottom) { Rectangle().fill(ready ? Palette.craie : Palette.brume).frame(height: 2) }
                .accessibilityLabel("Message")
                .accessibilityIdentifier("cipher")
            // Blanc : prêt à envoyer
            Button { send() } label: {
                ZStack {
                    HexShape().fill(ready ? Palette.craie : Palette.noir)
                    HexShape().stroke(ready ? Palette.craie : Palette.trait, lineWidth: 1.5)
                    PixelIcon(name: "play", size: 20, tint: ready ? Palette.noir : Palette.trait)
                }
                .frame(width: 44, height: 48)
                .contentShape(Rectangle())
            }
            .buttonStyle(Still())
            .disabled(!ready)
            .accessibilityLabel("Send")
        }
        .padding(.horizontal, Self.side)
        .padding(.bottom, keyboard > 0 ? keyboard + 10 : layout.insets.bottom + 10)
    }

    private func send() {
        guard !text.isEmpty else { return }
        session.send(text)
        draft = ""
    }

    // MARK: - Les autres états

    private var ended: some View {
        VStack(spacing: 0) {
            head(status)
            VStack(spacing: 26) {
                CipherSkull(pixel: 13.5, seed: 9, broken: 1.35)
                Text("LINE CUT.")
                    .font(Typeface.pixel(44).font)
                    .foregroundStyle(Palette.noir)
                    .padding(EdgeInsets(top: 2, leading: 12, bottom: 2, trailing: 16))
                    .modifier(Slab(small: false))
                    .modifier(Glitch(trigger: "cut"))
                VStack(spacing: 6) {
                    Text("keys and messages are gone, on both sides")
                    Text("open for \(session.lasted < 60 ? "\(Int(session.lasted)) s" : "\(Int(session.lasted / 60)) min") · " + Format.plural(session.count, "message"))
                }
                .font(Typeface.mono(Typeface.sp(12)).font)
                .foregroundStyle(Palette.brume)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 12)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Veil())
            .padding(EdgeInsets(top: 10, leading: Self.side, bottom: layout.insets.bottom + 16, trailing: Self.side))
        }
        .frame(width: layout.size.width, height: layout.size.height)
    }

    private var opening: some View {
        let c = layout.center
        return ZStack(alignment: .top) {
            HexLoader().position(c)
            note("opening the line").position(x: c.x, y: c.y + Hex.tile + 40)
            head(status)
        }
    }

    private func failure(_ why: String) -> some View {
        let c = layout.center
        return ZStack(alignment: .top) {
            Button { session.start() } label: {
                ZStack {
                    MainHex()
                    BigIcon(name: "cipher", tint: Palette.alerte)
                }
                .contentShape(HexShape())
            }
            .buttonStyle(Still())
            .accessibilityLabel("Try again")
            .position(c)
            VStack(spacing: 6) {
                note("> " + why, Palette.alerteTexte)
                note("tap to try again")
            }
            .frame(width: layout.size.width - 2 * Self.side)
            .position(x: c.x, y: c.y + Hex.tile + 60)
            head(status)
        }
    }

    /// Le PC a changé de clé : rien ne s'ouvre tant qu'on ne l'a pas acceptée.
    private var newKey: some View {
        let below = Hex.tile + 114 + DiamondButton.height + 44
        let c = CGPoint(x: layout.center.x, y: min(layout.center.y, layout.size.height - layout.insets.bottom - below))
        return ZStack(alignment: .top) {
            MainHex().position(c)
            BigIcon(name: "cipher", tint: Palette.alerte).position(c)
            VStack(spacing: 6) {
                note("\\\\NOT THE SAME PC KEY", Palette.alerteTexte)
                note("normal if you reinstalled the agent\nif not, the server may be hacked", size: 12)
            }
            .position(x: c.x, y: c.y + Hex.tile + 62)
            HoldDiamond(label: "TRUST", busy: holdStart != nil, onStart: startHold, onEnd: endHold)
                .accessibilityLabel("Trust the new key of the PC")
                .position(x: c.x, y: c.y + Hex.tile + 114 + DiamondButton.height / 2)
            note("hold " + Format.tenths(Timing.hold) + " to trust the new key", size: 12)
                .position(x: c.x, y: c.y + Hex.tile + 114 + DiamondButton.height + 22)
            head(status)
        }
    }

    private func note(_ text: String, _ color: Color = Palette.brume, size: CGFloat = 15) -> some View {
        Text(verbatim: text).font(Typeface.mono(Typeface.sp(size)).font).foregroundStyle(color).multilineTextAlignment(.center)
    }

    private func startHold() {
        guard holdStart == nil else { return }
        let start = Date.now
        holdStart = start
        stopSound = Sfx.hold()
        Task {
            try? await Task.sleep(for: .seconds(Timing.hold))
            guard holdStart == start else { return }
            // Le son va au bout : seul un maintien rompu le coupe
            stopSound = nil
            holdStart = nil
            Haptics.granted()
            session.trust()
        }
    }

    private func endHold() {
        holdStart = nil
        stopSound?()
        stopSound = nil
    }
}

/// « \\ANTOINE 21:34 », au-dessus de ses messages.
private struct Sender: View {
    let name: String
    let message: CipherSession.Message

    var body: some View {
        HStack(spacing: 7) {
            Text(verbatim: "\\\\" + Format.tagName(name))
                .font(Typeface.pixel(16).font)
                .foregroundStyle(Palette.noir)
                .lineLimit(1)
                .padding(.horizontal, 5)
                .background(Palette.craie)
            Text(Format.hour(message.at)).font(Typeface.mono(12).font).foregroundStyle(Palette.brume).fixedSize()
        }
        .padding(.top, 6)
        .frame(maxWidth: .infinity, alignment: message.mine ? .trailing : .leading)
        .accessibilityElement(children: .combine)
    }
}

/// Un message : bloc blanc à droite pour soi, noir au bord blanc à gauche pour le PC, comme WHISPER. Il
/// s'affiche en capitales, mais se copie tel qu'il a été écrit. Celui du PC arrive en bruit, puis se déchiffre.
private struct Bubble: View {
    private static let noise = Array("#/\\<>[]{}=+*%01XN")

    let message: CipherSession.Message
    @State private var settled: Bool

    init(message: CipherSession.Message) {
        self.message = message
        _settled = State(initialValue: message.mine || calm || message.at.timeIntervalSinceNow < -Timing.cipherDecode)
    }

    var body: some View {
        let mine = message.mine
        let type = Typeface.pixel(Typeface.sp(22)).font
        Text(verbatim: message.text.uppercased())
            .opacity(settled ? 1 : 0)
            .overlay(alignment: .topLeading) {
                if !settled {
                    TimelineView(.periodic(from: message.at, by: 1 / 12)) { time in Text(verbatim: scrambled(time.date)) }
                }
            }
            .clipped()
            .font(type)
            .foregroundStyle(mine ? Palette.noir : Palette.craie)
            .padding(EdgeInsets(top: 6, leading: 11, bottom: 6, trailing: 11))
            .background {
                if mine { CutCorner(cut: 10).fill(Palette.craie) } else { Palette.noir.border(Palette.craie, width: 2) }
            }
            // Pas encore reçu par le PC
            .opacity(message.arrived ? 1 : 0.55)
            .contextMenu { Button("Copy", systemImage: "doc.on.doc") { UIPasteboard.general.string = message.text } }
            .padding(mine ? .leading : .trailing, 17)
            .background(alignment: mine ? .leading : .trailing) {
                HStack(spacing: 5) {
                    Rectangle().frame(width: mine ? 2 : 5)
                    Rectangle().frame(width: mine ? 5 : 2)
                }
                .foregroundStyle(Palette.trait)
            }
            .padding(mine ? .leading : .trailing, 28)
            .frame(maxWidth: .infinity, alignment: mine ? .trailing : .leading)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(message.text)
            .accessibilityValue(message.arrived ? "" : "sending")
            .task {
                guard !settled else { return }
                try? await Task.sleep(for: .seconds(Timing.cipherDecode))
                settled = true
            }
    }

    private func scrambled(_ now: Date) -> String {
        let text = Array(message.text.uppercased())
        let shown = Int(Double(text.count) * now.timeIntervalSince(message.at) / Timing.cipherDecode)
        return String(text.enumerated().map { $0.offset < shown || $0.element.isWhitespace ? $0.element : Self.noise.randomElement()! })
    }
}

/// La tête de SEC_CHAT, en gros pixels : des lignes décalées, et la moitié droite qui se défait
/// (CipherSkull dans CipherForm.cs, sur le PC).
struct CipherSkull: View {
    private static let rows = [
        "..############..", ".##############.", "################", "################",
        "##....####....##", "##....####....##", "##....####....##", "###..##..##..###",
        "#######..#######", ".##############.", "..############..", "..##.##..##.##..",
        "..##.##..##.##..", "..##............", "..#.............",
    ].map(Array.init)

    /// Le côté d'un pixel de la tête.
    let pixel: CGFloat
    /// Un autre nombre, un autre désordre.
    let seed: Int
    /// 0 : entière ; plus haut, plus défaite.
    let broken: Double

    var body: some View {
        Canvas { context, _ in
            for (row, cells) in Self.rows.enumerated() {
                let shift: Double = switch row { case 4, 5: -1.6; case 8: 2.2; case 11: -0.9; default: 0 }
                // Chaque pixel est fait de quatre petits carrés
                for i in 0..<64 {
                    let column = Double(i / 2) / 2, half = Double(i % 2) / 2
                    guard cells[Int(column)] == "#" else { continue }
                    let loose = max(0, (column - 8.5) / 8) * broken
                    if roll(row, i, 1) < loose * 0.75 { continue }
                    let dx = shift * broken + (roll(row, i, 2) < loose ? roll(row, i, 3) * 2.2 * loose : 0)
                    // Deux pixels de marge à gauche, pour les lignes décalées
                    let square = CGRect(x: (column + dx + 2) * pixel, y: (Double(row) + half) * pixel, width: pixel * 0.42, height: pixel * 0.42)
                    context.fill(Path(square), with: .color(Palette.craie.opacity(max(0.2, 1 - 0.62 * loose * roll(row, i, 4)))))
                }
            }
        }
        .frame(width: 21 * pixel, height: 15 * pixel)
        .accessibilityHidden(true)
    }

    /// Un hasard fixe entre 0 et 1.
    private func roll(_ row: Int, _ cell: Int, _ n: Int) -> Double {
        var hash = UInt32(truncatingIfNeeded: (seed * 64 + row) &* 73_856_093 ^ cell &* 19_349_663 ^ (n + 1) &* 83_492_791)
        hash = (hash ^ hash >> 13) &* 0x5bd1_e995
        return Double((hash ^ hash >> 15) % 10_007) / 10_007
    }
}
