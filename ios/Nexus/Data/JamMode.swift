/// Ce que JAMMER montre sur le PC, dans l'ordre du rail.
enum JamMode: String, CaseIterable {
    case blackout, bsod, update

    var label: String { rawValue.uppercased() }

    var icon: String {
        switch self {
        case .blackout, .bsod: rawValue
        case .update: "fake_update"
        }
    }

    var what: String {
        switch self {
        case .blackout: "every screen goes black"
        case .bsod: "fake crash on every screen"
        case .update: "fake update on every screen"
        }
    }
}
