import SwiftUI

/// Jersey 10 pour les titres, Sofia Sans pour le texte, JetBrains Mono pour ce qui vient des machines.
struct Typeface {
    static let brand = "\\\\NEXUS"

    let uiFont: UIFont
    var font: Font { Font(uiFont) }

    private init(_ name: String, _ size: CGFloat) { uiFont = UIFont(name: name, size: size)! }

    static func pixel(_ size: CGFloat) -> Typeface { Typeface("Jersey10-Regular", size) }
    static func text(_ size: CGFloat) -> Typeface { Typeface("SofiaSansSemiCondensed-Regular", size) }
    static func bold(_ size: CGFloat) -> Typeface { Typeface("SofiaSansSemiCondensed-SemiBold", size) }
    static func mono(_ size: CGFloat) -> Typeface { Typeface("JetBrainsMonoNFM-Regular", size) }

    /// Une taille qui suit le réglage de taille du texte de l'iPhone, jusqu'à 30 % de plus : au-delà, les écrans déborderaient.
    static func sp(_ size: CGFloat) -> CGFloat { min(UIFontMetrics.default.scaledValue(for: size), size * 1.3) }

    func width(_ text: String, spacing: CGFloat = 0) -> CGFloat {
        ceil((text as NSString).size(withAttributes: [.font: uiFont, .kern: spacing]).width)
    }
}
