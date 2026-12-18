package com.nexus.mobile.ui;

/**
 * L'échelle des tailles de texte, en sp. Chaque écran y pioche au lieu d'inventer la sienne ;
 * seuls les grands titres propres à un écran ont leur constante sur place.
 */
final class TextSize {

    /** Clés en capitales des fiches (NAME, SIZE…), petites mentions. */
    static final float LEGEND = 11;
    /** Sous-titres d'en-tête, indications sous un bouton. */
    static final float CAPTION = 12;
    /** Lignes de machine, compteurs, explications d'une option. */
    static final float SMALL = 13;
    /** Textes d'aide, valeurs d'une fiche, erreurs de formulaire. */
    static final float NOTE = 14;
    /** Texte courant. */
    static final float BODY = 15;
    /** Boutons, lignes d'une liste, noms des options. */
    static final float LEAD = 16;
    /** Champs de saisie, questions, état d'une commande. */
    static final float STRONG = 17;
    /** Titre en Jersey d'un volet ou d'une visionneuse. */
    static final float HEADING = 28;
    /** Titre en Jersey d'un écran. */
    static final float TITLE = 34;

    private TextSize() {
    }
}
