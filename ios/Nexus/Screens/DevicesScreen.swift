import SwiftUI

/// Un appareil du réseau du PC, tel que network_devices le décrit.
struct Device: Identifiable, Equatable {
    /// Son adresse.
    let id: String
    let name: String
    let vendor: String
    let mac: String
    let isSelf: Bool

    init(_ json: Json) {
        id = json.text("ip") ?? ""
        name = json.text("name") ?? ""
        vendor = json.text("vendor") ?? ""
        mac = json.text("mac") ?? ""
        isSelf = json.bool("self") ?? false
    }

    var shownName: String { name.isEmpty ? "unknown" : name }

    /// L'icône, puis ce qui la désigne n'importe où dans le nom. L'ordre compte : « android-tv » est une télé.
    private static let parts: [(String, [String])] = [
        ("tv", ["chromecast", "bravia", "roku", "androidtv", "smarttv", "appletv", "googletv", "firetv"]),
        ("phone", ["phone", "ipad", "android", "galaxy", "pixel", "redmi", "xiaomi", "oneplus", "huawei", "tablet"]),
        ("printer", ["printer", "imprimante", "epson", "canon", "laserjet", "officejet", "deskjet"]),
        ("webcam", ["webcam", "camera", "ipcam"]),
        ("server", ["server", "raspberry", "synology", "diskstation", "qnap", "proxmox"]),
        ("router", ["router", "gateway", "livebox", "freebox", "bbox", "fritz", "repeater", "unifi"]),
    ]
    /// Trop courts pour être cherchés dans un mot : le mot entier seulement.
    private static let words = [("tv", "tv"), ("webcam", "cam"), ("server", "nas"), ("server", "pi")]

    /// Devinée d'après le nom ; un écran d'ordinateur sinon.
    static func icon(_ name: String) -> String {
        let low = name.lowercased()
        let split = low.split { !("a"..."z").contains($0) }.map(String.init)
        return words.first { split.contains($0.1) }?.0 ?? parts.first { $0.1.contains { low.contains($0) } }?.0 ?? "computer"
    }
}

/// Le résultat du balayage.
struct Devices {
    /// Ce PC d'abord, le reste dans l'ordre des adresses.
    let list: [Device]
    let gateway: String
    let subnet: String
    /// Ce que le balayage n'a pas pu voir.
    let notes: [String]

    init(_ json: Json) {
        let all = json.list("devices").map(Device.init)
        list = all.filter(\.isSelf) + all.filter { !$0.isSelf }
        // Un agent d'avant 1.1.0 ne dit pas la passerelle : on la cherche par son nom
        let told = json.text("gateway") ?? ""
        gateway = told.isEmpty ? list.first { Device.icon($0.name) == "router" }?.id ?? "" : told
        subnet = json.text("subnet") ?? ""
        let scanned = json.text("scanned") ?? ""
        notes = (scanned.isEmpty || scanned == subnet ? [] : ["> network too big to scan whole\n  only \(scanned) was scanned"])
            + (json.bool("partial") == true ? ["> time is up: some devices may be missing"] : [])
    }

    func icon(_ device: Device) -> String { device.id == gateway ? "router" : device.isSelf ? "computer" : Device.icon(device.name) }
}

/// DISCOVER (ui/LanActivity.java sur Android) : le réseau local vu depuis le PC. La carte, et la liste
/// qui se replie. L'appareil touché s'allume dans les deux.
struct DevicesScreen: View {
    let agent: Agent
    let took: Int
    let devices: Devices
    @State private var chosen: String?
    @State private var folded = false
    /// Touché sur la carte : la liste défile jusqu'à lui.
    @State private var reveal: String?
    @Environment(\.layout) private var layout

    private static let barHeight: CGFloat = 40

    init(agent: Agent, command: Command) {
        self.agent = agent
        took = command.took
        devices = Devices(command.object ?? [:])
    }

    var body: some View {
        ZStack(alignment: .top) {
            HexBackdrop(origin: layout.center).equatable()
            VStack(spacing: 0) {
                PageHead(agent: agent, cmdId: CommandIds.networkDevices, info: Format.plural(devices.list.count, "device") + " · " + Format.duration(took))
                ResultBody(reach: DeviceMap.reach, folded: Self.barHeight, fold: folded ? 1 : 0) { grid, fold in
                    DeviceMap(devices: devices, chosen: chosen, grid: grid, fold: fold, onDevice: { ip in
                        choose(ip)
                        reveal = chosen
                    }, onMore: { setFolded(false) })
                } block: { fold in
                    VStack(spacing: 0) {
                        bar(fold)
                        // Repliée, la liste n'est plus lue par VoiceOver
                        list.accessibilityHidden(folded)
                    }
                    .clipped()
                }
            }
            .padding(.top, layout.insets.top)
            .padding(.bottom, layout.insets.bottom)
            .frame(width: layout.size.width, height: layout.size.height)
        }
    }

    private func choose(_ ip: String) { chosen = chosen == ip ? nil : ip }

    private func setFolded(_ value: Bool) {
        guard value != folded else { return }
        Haptics.tick()
        withAnimation(calm ? nil : Timing.inOut(Timing.listFold)) { folded = value }
    }

    /// Un toucher ou un glissement replie la liste, ou la rouvre.
    private func bar(_ fold: Double) -> some View {
        HStack(spacing: 12) {
            Text(verbatim: "\\\\LIST").font(Typeface.pixel(Typeface.sp(20)).font).foregroundStyle(Palette.craie)
            Text(Format.plural(devices.list.count, "device")).font(Typeface.mono(Typeface.sp(11)).font).foregroundStyle(Palette.brume)
            Spacer(minLength: 0)
            PixelIcon(name: "arrow", size: 16).rotationEffect(.degrees(180 * fold))
        }
        .lineLimit(1)
        .padding(.horizontal, 12)
        .frame(height: Self.barHeight)
        .background(Palette.noir)
        .overlay { Rectangle().strokeBorder(Palette.trait, lineWidth: 1) }
        .contentShape(Rectangle())
        .onTapGesture { setFolded(!folded) }
        .gesture(DragGesture(minimumDistance: 10, coordinateSpace: .global).onEnded { setFolded($0.translation.height > 0) })
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("List of devices, tap to fold or open")
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { setFolded(!folded) }
    }

    private var list: some View {
        ScrollViewReader { scroll in
            ResultList {
                ForEach(devices.notes, id: \.self) { ResultNote(text: $0, alert: true) }
                if devices.list.isEmpty { ResultNote(text: "> nobody answered") }
                ForEach(devices.list) { strip($0).id($0.id) }
            }
            .onChange(of: reveal) {
                guard let reveal else { return }
                withAnimation(calm ? nil : .default) { scroll.scrollTo(reveal, anchor: .top) }
                self.reveal = nil
            }
        }
    }

    private func strip(_ device: Device) -> some View {
        let on = chosen == device.id
        return ResultStrip(text: device.name.isEmpty && !device.vendor.isEmpty ? device.shownName + " · " + device.vendor : device.shownName, side: device.id, sideSize: 12,
                           sideColor: on ? Palette.craie : Palette.brume, isChosen: on,
                           facts: [Fact(key: "MAKER", value: device.vendor.isEmpty ? "unknown" : device.vendor), Fact(key: "MAC", value: device.mac)]) { choose(device.id) } key: {
            // Noire sur blanc ; ce PC à l'inverse, bord cyan
            PixelIcon(name: devices.icon(device), size: 24, onLight: !device.isSelf)
                .frame(width: 40)
                .frame(maxHeight: .infinity)
                .background(device.isSelf ? Palette.noir : Palette.craie)
                .overlay { if device.isSelf { Rectangle().strokeBorder(Palette.cyan, lineWidth: 1) } }
        }
    }
}

/// La carte : le routeur au milieu, les appareils autour (widget/DeviceMap.java). Liste ouverte, elle est
/// petite et n'a que des icônes ; repliée, elle s'étale et montre noms et adresses. Un balayage ne voit
/// pas les câbles : chaque appareil est relié au routeur.
private struct DeviceMap: View {
    /// Du routeur au haut de la carte quand la liste est ouverte.
    static let reach = Hex.tile + radius + 2

    let devices: Devices
    let chosen: String?
    let grid: BodyGrid
    let fold: Double
    let onDevice: (String) -> Void
    /// « +4 » : les appareils sans place sur la carte.
    let onMore: () -> Void
    @Environment(\.front) private var front

    private static let radius: CGFloat = 23
    /// Les places, en côtés de case autour du routeur : six sommets du pavage, puis quatre de plus.
    private static let w = Hex.halfWidth
    private static let near: [CGPoint] = places([(0, -1), (w, -0.5), (w, 0.5), (0, 1), (-w, 0.5), (-w, -0.5), (w / 3, -0.5), (-w / 3, 0.5), (w / 3, 0.5), (-w / 3, -0.5)])
    private static let wide: [CGPoint] = places([(0, -1), (w, -0.5), (w, 0.5), (0, 1), (-w, 0.5), (-w, -0.5), (w, -1.5), (-w, 1.5), (w, 1.5), (-w, -1.5)])
    private static func places(_ list: [(CGFloat, CGFloat)]) -> [CGPoint] { list.map { CGPoint(x: $0.0, y: $0.1) } }

    private func mix(_ open: CGFloat, _ wide: CGFloat) -> CGFloat { open + (wide - open) * fold }
    private var r: CGFloat { mix(Self.radius, 32) * grid.fit }
    private var hubR: CGFloat { mix(33, 44) * grid.fit }
    private var hub: CGPoint { CGPoint(x: grid.x, y: mix(grid.above(Self.reach * grid.fit), grid.centerY)) }

    private func place(_ i: Int) -> CGPoint {
        let tile = Hex.tile * grid.fit
        return CGPoint(x: hub.x + tile * mix(Self.near[i].x, Self.wide[i].x), y: hub.y + tile * mix(Self.near[i].y, Self.wide[i].y))
    }

    var body: some View {
        let router = devices.list.first { $0.id == devices.gateway }
        let others = devices.list.filter { $0.id != devices.gateway }
        // Au-delà de dix, la dernière place compte les autres
        let more = others.count > Self.wide.count ? others.count - Self.wide.count + 1 : 0
        let nodes = more > 0 ? Array(others.prefix(Self.wide.count - 1)) : others
        let count = nodes.count + (more > 0 ? 1 : 0)
        ZStack(alignment: .topLeading) {
            Canvas { context, _ in
                for i in 0..<count {
                    let line = Path { $0.addLines([hub, place(i)]) }
                    context.stroke(line, with: .color(i < nodes.count && nodes[i].isSelf ? Palette.cyan : Palette.trait), style: StrokeStyle(lineWidth: 2, dash: [2, 5]))
                }
            }
            if let me = nodes.firstIndex(where: \.isSelf), !calm { packet(to: place(me)) }
            network
            ForEach(Array(nodes.enumerated()), id: \.element.id) { i, device in
                node(place(i), r, devices.icon(device), device.isSelf ? Palette.cyan : Palette.trait, device.id == chosen, device.shownName) { onDevice(device.id) }
            }
            if more > 0 { moreHex(more, place(nodes.count)) }
            node(hub, hubR, "router", Palette.craie, router != nil && router?.id == chosen, router?.shownName ?? "Router") { if let router { onDevice(router.id) } }
            // Les noms n'apparaissent qu'une fois la carte presque étalée
            if fold > 0.6 {
                Group {
                    ForEach(Array(nodes.enumerated()), id: \.element.id) { i, device in
                        label(place(i), r, device.shownName, device.isSelf ? "this PC" : device.id, device.isSelf ? Palette.cyan : Palette.brume)
                    }
                    if more > 0 { label(place(nodes.count), r, nil, "in the list", Palette.brume) }
                    if let router { label(hub, hubR, router.shownName, router.id, Palette.brume) }
                }
                .opacity((fold - 0.6) / 0.4)
            }
        }
    }

    /// Le réseau balayé, en haut à gauche.
    private var network: some View {
        let partly = !devices.notes.isEmpty
        return VStack(alignment: .leading, spacing: 0) {
            if !devices.subnet.isEmpty {
                if !partly { Text("on") }
                Text(verbatim: devices.subnet)
            }
            if partly { Text("partly scanned").foregroundStyle(Palette.alerteTexte) }
        }
        .font(Typeface.mono(11).font)
        .foregroundStyle(Palette.brume)
        .padding(.leading, 20)
    }

    /// Le carré qui va du routeur à ce PC, sans fin.
    private func packet(to end: CGPoint) -> some View {
        TimelineView(.animation(paused: !front)) { time in
            let t = time.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: Timing.mapPacket) / Timing.mapPacket
            Rectangle().fill(Palette.cyan).frame(width: 6, height: 6).position(x: hub.x + (end.x - hub.x) * t, y: hub.y + (end.y - hub.y) * t)
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    private func hexagon<Inside: View>(_ p: CGPoint, _ r: CGFloat, _ fill: Color, _ edge: Color, _ name: String, _ action: @escaping () -> Void, @ViewBuilder _ inside: () -> Inside) -> some View {
        Button {
            Haptics.tap()
            action()
        } label: {
            ZStack {
                HexShape().fill(fill)
                HexShape().stroke(edge, lineWidth: Hex.line * (edge == Palette.trait || edge == Palette.brume ? 1 : 1.5))
                inside()
            }
            .frame(width: 2 * r * Hex.halfWidth, height: 2 * r)
            .contentShape(HexShape())
        }
        .buttonStyle(Still())
        .accessibilityLabel(name)
        .position(p)
    }

    private func node(_ p: CGPoint, _ r: CGFloat, _ icon: String, _ edge: Color, _ on: Bool, _ name: String, _ action: @escaping () -> Void) -> some View {
        hexagon(p, r, on ? Palette.craie : Palette.noir, edge, name, action) { PixelIcon(name: icon, size: r * 1.05, onLight: on) }
    }

    private func moreHex(_ more: Int, _ p: CGPoint) -> some View {
        hexagon(p, r, Palette.acier, Palette.brume, "\(more) more in the list", onMore) {
            Text("+\(more)").font(Typeface.pixel(22 * r / Self.radius).font).foregroundStyle(Palette.craie)
        }
    }

    /// L'étiquette « \\NAME » (ou rien) et la ligne grise, sous un hexagone de la carte étalée.
    private func label(_ p: CGPoint, _ r: CGFloat, _ name: String?, _ line: String, _ color: Color) -> some View {
        // Pas plus large que l'écart entre deux colonnes, ni que la marge
        let column = Hex.tile * Hex.halfWidth
        let widest = 2 * min(grid.x - column, column / 2) - 4
        return VStack(spacing: 0) {
            if let name {
                Text(verbatim: "\\\\" + Format.tagName(name))
                    .font(Typeface.pixel(16).font)
                    .foregroundStyle(Palette.noir)
                    .padding(.horizontal, 4)
                    .padding(.vertical, 1)
                    .background(Palette.craie)
                    .frame(maxWidth: max(0, widest))
            }
            Text(verbatim: line).font(Typeface.mono(11).font).foregroundStyle(color).fixedSize().padding(.horizontal, 3).background(Palette.noir)
        }
        .lineLimit(1)
        // Un cadre sans hauteur : le haut de l'étiquette tombe sur le point
        .frame(width: 200, height: 0, alignment: .top)
        .position(x: p.x, y: p.y + r + 5)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
