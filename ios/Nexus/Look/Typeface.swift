import CoreText
import SwiftUI

/// Les polices des titres, dans l'ordre du rail (option Title font).
enum TitleFont: Int, CaseIterable {
    case pixel, plex, inter, albert

    var maxWeight: Int { self == .plex ? 700 : 900 }
}

/// Le choix des réglages. Observé : tout texte en police pixel se redessine quand il change.
@Observable
final class TitleStyle: @unchecked Sendable {
    static let shared = TitleStyle()

    var font = Prefs.titleFont { didSet { Prefs.titleFont = font } }
    var weight = Prefs.titleWeight { didSet { Prefs.titleWeight = weight } }
}

/// Jersey 10 pour les titres, Sofia Sans pour le texte, JetBrains Mono pour ce qui vient des machines.
struct Typeface {
    static let brand = "\\\\NEXUS"

    let uiFont: UIFont
    var font: Font { Font(uiFont) }

    private init(_ name: String, _ size: CGFloat) { uiFont = UIFont(name: name, size: size)! }

    private init(_ uiFont: UIFont) { self.uiFont = uiFont }

    /// La police des titres : Jersey 10, ou celle des réglages. Toutes sont à l'échelle de Jersey 10.
    static func pixel(_ size: CGFloat) -> Typeface { title(TitleStyle.shared.font, TitleStyle.shared.weight, size) }

    /// Une police des titres dans une graisse donnée ; INTER et ALBERT tiennent dans un seul fichier variable.
    static func title(_ font: TitleFont, _ weight: Int, _ size: CGFloat) -> Typeface {
        let weight = min(weight, font.maxWeight)
        switch font {
        case .pixel: return Typeface("Jersey10-Regular", size)
        case .plex: return Typeface("NexusTitle-\(weight)", size)
        case .inter: return variable("InterVariable", weight, size)
        case .albert: return variable("AlbertSans-Regular", weight, size)
        }
    }

    private static func variable(_ name: String, _ weight: Int, _ size: CGFloat) -> Typeface {
        let variation = UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String)
        // « wght », en quatre octets
        let axes: [NSNumber: NSNumber] = [0x7767_6874: NSNumber(value: weight)]
        return Typeface(UIFont(descriptor: UIFontDescriptor(fontAttributes: [.name: name, variation: axes]), size: size))
    }

    static func text(_ size: CGFloat) -> Typeface { Typeface("SofiaSansSemiCondensed-Regular", size) }
    static func bold(_ size: CGFloat) -> Typeface { Typeface("SofiaSansSemiCondensed-SemiBold", size) }
    static func mono(_ size: CGFloat) -> Typeface { Typeface("JetBrainsMonoNFM-Regular", size) }

    /// Une taille qui suit le réglage de taille du texte de l'iPhone, jusqu'à 30 % de plus : au-delà, les écrans déborderaient.
    static func sp(_ size: CGFloat) -> CGFloat { min(UIFontMetrics.default.scaledValue(for: size), size * 1.3) }

    func width(_ text: String, spacing: CGFloat = 0) -> CGFloat {
        ceil((text as NSString).size(withAttributes: [.font: uiFont, .kern: spacing]).width)
    }
}
