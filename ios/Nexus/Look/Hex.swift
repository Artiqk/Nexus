import SwiftUI

/// La géométrie des hexagones, pointe en haut (widget/Hex.java).
enum Hex {
    /// Le rayon d'une case du pavage.
    static let tile: CGFloat = 130
    static let line: CGFloat = 2
    static let mainLine: CGFloat = 5
    /// La coche et la croix noires.
    static let markLine: CGFloat = 20
    /// La croix : demi-longueur, en part du rayon.
    static let crossRatio: CGFloat = 0.42
    /// Demi-largeur, en part du rayon : √3 / 2.
    static let halfWidth: CGFloat = 3.0.squareRoot() / 2
    /// La hauteur perdue par unité d'écart horizontal : 1 / √3.
    static let slope: CGFloat = 1 / 3.0.squareRoot()

    /// Sommet k : 0 en haut, puis dans le sens des aiguilles d'une montre.
    static func vertex(_ c: CGPoint, _ r: CGFloat, _ k: Int) -> CGPoint {
        let angle = CGFloat(-90 + 60 * k) * .pi / 180
        return CGPoint(x: c.x + r * cos(angle), y: c.y + r * sin(angle))
    }

    static func outline(_ c: CGPoint, _ r: CGFloat) -> Path {
        Path { path in
            path.addLines((0..<6).map { vertex(c, r, $0) })
            path.closeSubpath()
        }
    }

    /// Le triangle entre le centre et les sommets k et k + 1.
    static func slice(_ c: CGPoint, _ r: CGFloat, _ k: Int) -> Path {
        Path { path in
            path.addLines([c, vertex(c, r, k), vertex(c, r, k + 1)])
            path.closeSubpath()
        }
    }

    static func diagonals(_ c: CGPoint, _ r: CGFloat) -> Path {
        Path { path in for k in 0..<3 { path.addLines([vertex(c, r, k), vertex(c, r, k + 3)]) } }
    }

    /// Les branches suivent l'axe des sommets latéraux, à ±30°.
    static func cross(_ c: CGPoint, _ r: CGFloat) -> Path {
        let half = r * crossRatio
        return Path { path in
            for angle in [-CGFloat.pi / 6, .pi / 6] {
                let d = CGSize(width: half * cos(angle), height: half * sin(angle))
                path.addLines([CGPoint(x: c.x - d.width, y: c.y - d.height), CGPoint(x: c.x + d.width, y: c.y + d.height)])
            }
        }
    }

    static func check(_ c: CGPoint, _ r: CGFloat) -> Path {
        let u = r * 0.36
        return Path { $0.addLines([CGPoint(x: c.x - u, y: c.y + u * 0.05), CGPoint(x: c.x - u * 0.3, y: c.y + u * 0.72), CGPoint(x: c.x + u, y: c.y - u * 0.6)]) }
    }
}

/// Un hexagone inscrit dans la hauteur de son cadre.
struct HexShape: Shape {
    func path(in rect: CGRect) -> Path { Hex.outline(CGPoint(x: rect.midX, y: rect.midY), rect.height / 2) }
}

/// Un rectangle aux angles en marche d'escalier, comme ceux des icônes.
struct CoinShape: Shape {
    var step: CGFloat = 3

    func path(in rect: CGRect) -> Path {
        var path = Path(rect.insetBy(dx: step, dy: 0))
        path.addRect(CGRect(x: rect.minX, y: rect.minY + step, width: step, height: rect.height - 2 * step))
        path.addRect(CGRect(x: rect.maxX - step, y: rect.minY + step, width: step, height: rect.height - 2 * step))
        return path
    }
}
