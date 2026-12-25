import SwiftUI

/// Les couleurs, les mêmes que sur Android (widget/Palette.java) et le tableau de bord.
enum Palette {
    static let noir = Color(hex: 0x000000)
    /// Une ligne de log sous le doigt.
    static let graphite = Color(hex: 0x1F2326)
    /// Les traits du pavage.
    static let pavage = Color(hex: 0x1B1E21)
    /// Les barres derrière DOWNLOADING...
    static let obliquesFond = Color(hex: 0x1C1F22)
    static let encreDouce = Color(hex: 0x4D565C)
    static let acier = Color(hex: 0x343A3F)
    static let obliques = Color(hex: 0x3A4046)
    static let trait = Color(hex: 0x4C5257)
    static let categorie = Color(hex: 0x8A9298)
    /// Le même gris sur une étiquette blanche, plus foncé pour se lire.
    static let categorieSurBlanc = Color(hex: 0x5B646A)
    static let brume = Color(hex: 0xA3ACB2)
    static let craie = Color(hex: 0xF1F3F4)
    static let craieEnfoncee = Color(hex: 0xCFD5D8)
    static let alerte = Color(hex: 0xFF0000)
    static let alerteEnfoncee = Color(hex: 0xC80000)
    static let alerteTexte = Color(hex: 0xFF7A70)
    static let cyan = Color(hex: 0x00E5FF)
    /// Sur une ligne blanche : le rouge lisible, et le trait.
    static let alerteSurBlanc = Color(hex: 0xC40000)
    static let acierSurBlanc = Color(hex: 0xC9CED1)
    /// Sous le volet du bas.
    static let voileVolet = Color(hex: 0x141719).opacity(0.8)
    /// L'en-tête et le losange d'une image en plein écran.
    static let voile = Color.black.opacity(0.8)
    /// Le cadre du SHELL et des résultats : un voile léger sur le pavage, et ses lignes.
    static let voileTerminal = Color.black.opacity(0.4)
    static let lignesTerminal = Color.white.opacity(15 / 255)
    /// Les lignes de balayage, par-dessus tout l'écran.
    static let balayage = Color.black.opacity(22 / 255)

    /// Sous le doigt, la page d'une commande s'inverse par différence avec la craie : ces couleurs
    /// y deviennent le rouge et le cyan, qui ne s'inversent pas.
    static let alerteInversee = Color(hex: 0x00F3F4)
    static let cyanInverse = Color(hex: 0xF10E00)
    static let alerteTexteInverse = Color(hex: 0x31F3F4)
}

extension Color {
    init(hex: UInt32) {
        self.init(.sRGB, red: Double(hex >> 16 & 0xFF) / 255, green: Double(hex >> 8 & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
}
