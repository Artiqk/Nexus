import SwiftUI

/// Les couleurs, les mêmes que sur Android (widget/Palette.java) et le tableau de bord.
enum Palette {
    static let noir = Color(hex: 0x000000)
    /// Les traits du pavage.
    static let pavage = Color(hex: 0x1B1E21)
    static let acier = Color(hex: 0x343A3F)
    static let obliques = Color(hex: 0x3A4046)
    static let trait = Color(hex: 0x4C5257)
    static let categorie = Color(hex: 0x8A9298)
    static let brume = Color(hex: 0xA3ACB2)
    static let craie = Color(hex: 0xF1F3F4)
    static let craieEnfoncee = Color(hex: 0xCFD5D8)
    static let alerte = Color(hex: 0xFF0000)
    static let alerteEnfoncee = Color(hex: 0xC80000)
    static let alerteTexte = Color(hex: 0xFF7A70)
    static let cyan = Color(hex: 0x00E5FF)
    /// Sous le volet du bas.
    static let voileVolet = Color(hex: 0x141719).opacity(0.8)
    /// Les lignes de balayage, par-dessus tout l'écran.
    static let balayage = Color.black.opacity(22 / 255)
}

extension Color {
    init(hex: UInt32) {
        self.init(.sRGB, red: Double(hex >> 16 & 0xFF) / 255, green: Double(hex >> 8 & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
}
