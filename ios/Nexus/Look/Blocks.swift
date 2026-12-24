import SwiftUI

/// L'en-tête d'une page de résultat : la ligne du PC, puis l'étiquette « \\NETWORK\SMAP » lue dans le
/// catalogue, et le bouton de fermeture des écrans où l'on travaille (ui/Chrome.java sur Android).
struct PageHead: View {
    let agent: Agent
    let cmdId: String
    /// Par défaut, l'état du PC.
    var info: String?
    var closes = false

    var body: some View {
        let def = Session.shared.catalogue?.command(cmdId)
        let category = Session.shared.catalogue?.categories.first { $0.id == def?.category }?.label ?? ""
        VStack(spacing: 0) {
            AgentLine(title: agent.name, info: info ?? Format.status(agent), trouble: info == nil && !agent.isOnline)
            HStack(spacing: 12) {
                PathTag(category: category, name: def?.tag ?? Format.tagName(cmdId), p: 1, size: 30)
                if closes { CloseHex() }
            }
            .padding(EdgeInsets(top: 0, leading: 20, bottom: 8, trailing: 20))
        }
    }
}

/// Un trait fin, gris acier, sur toute la largeur.
struct Rule: View {
    var body: some View { Rectangle().fill(Palette.acier).frame(height: 1) }
}

/// La fiche fixe sous une liste : un cadre fin, une ligne de « //// », puis des lignes clé et valeur.
struct FactsBlock: View {
    struct Fact: Equatable {
        let key: String
        let value: String
        /// Une seule ligne, coupée au début : « …\AppData\Spotify ».
        var isPath = false
    }

    let facts: [Fact]

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(verbatim: "////////////////////").font(Typeface.mono(Typeface.sp(11)).font).foregroundStyle(Palette.obliques).lineLimit(1).accessibilityHidden(true)
            Grid(alignment: .topLeading, horizontalSpacing: 18, verticalSpacing: 8) {
                ForEach(facts, id: \.key) { fact in
                    GridRow {
                        Text(fact.key).font(Typeface.mono(Typeface.sp(11)).font).foregroundStyle(Palette.brume)
                        Text(verbatim: fact.value)
                            .font(Typeface.mono(Typeface.sp(13)).font)
                            .foregroundStyle(Palette.craie)
                            .lineLimit(fact.isPath ? 1 : nil)
                            .truncationMode(.head)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
            }
            .padding(.vertical, 4)
        }
        .padding(10)
        .background(Palette.noir)
        .overlay { Rectangle().strokeBorder(Palette.trait, lineWidth: 1) }
    }
}

/// Le cadre du SHELL et des résultats : le pavage se voit au travers, sous un voile et des lignes de balayage.
struct Veil: View {
    var body: some View {
        Canvas { context, size in
            let lines = Path { path in for y in stride(from: 0, to: size.height, by: 4) { path.addRect(CGRect(x: 0, y: y, width: size.width, height: 1)) } }
            context.fill(lines, with: .color(Palette.lignesTerminal))
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(Palette.voileTerminal))
        }
        .overlay { Rectangle().strokeBorder(Palette.trait, lineWidth: 1) }
        .accessibilityHidden(true)
    }
}
