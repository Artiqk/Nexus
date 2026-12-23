package com.nexus.mobile.widget;

/**
 * Toutes les couleurs de l'application, au même endroit. Un écran ou un composant ne
 * définit jamais sa propre couleur : il prend la sienne ici, par son rôle.
 */
public final class Palette {

    // --- Les tons de base, du noir au blanc ---

    public static final int NOIR = 0xFF000000;
    /** Presque noir : les traits fins du pavage du fond. */
    public static final int FOND = 0xFF181B1E;
    /** Les traits du pavage du fond (0.14 : plus visibles, comme les écrans de référence). */
    public static final int GRILLE = 0xFF272B2F;
    /** Panneaux et lignes de fichier sur le noir. */
    public static final int GRAPHITE = 0xFF1F2326;
    /** Contours, séparateurs, segments éteints. */
    public static final int ACIER = 0xFF343A3F;
    /** Les barres obliques décoratives « //// ». */
    public static final int OBLIQUES = 0xFF3A4046;
    /** Les barres obliques derrière un titre (Transfer), aussi discrètes que le pavage. */
    public static final int OBLIQUES_FOND = 0xFF1C1F22;
    /** Gris lisible sur fond blanc (écran inversé). */
    public static final int ENCRE_DOUCE = 0xFF4D565C;
    /** Le trait de l'hexagone principal, un peu plus clair que l'acier pour ressortir. */
    public static final int TRAIT = 0xFF4C5257;
    /** La catégorie dans l'étiquette « \\NETWORK\SMAP » : lisible sur blanc comme sur noir. */
    public static final int CATEGORIE = 0xFF8A9298;
    /** Texte secondaire. */
    public static final int BRUME = 0xFFA3ACB2;
    /** Segments éteints sur fond blanc. */
    public static final int ACIER_SUR_BLANC = 0xFFC9CED1;
    /** Un bouton blanc enfoncé. */
    public static final int CRAIE_ENFONCEE = 0xFFCFD5D8;
    /** Texte principal, boutons. */
    public static final int CRAIE = 0xFFF1F3F4;
    /** Blanc pur : les paquets qui circulent sur la carte du réseau. */
    public static final int BLANC = 0xFFFFFFFF;

    // --- Les alertes ---

    /** Rouge franc : échec, action dangereuse. */
    public static final int ALERTE = 0xFFFF0000;
    /** Un bouton rouge enfoncé. */
    public static final int ALERTE_ENFONCEE = 0xFFC80000;
    /** Rouge sombre, lisible sur fond blanc. */
    public static final int ALERTE_SUR_BLANC = 0xFFC40000;
    /** Rouge adouci pour un texte sur le noir. */
    public static final int ALERTE_TEXTE = 0xFFFF7A70;

    /**
     * Cyan : l'accès accordé (HACK), la réussite (coche cyan) et l'état actif (bord cyan : une
     * commande lancée tourne encore sur le PC). Jamais pour un danger. Seule couleur hors du
     * noir, du blanc et du rouge. Voir docs/UI-CONVENTIONS.md.
     */
    public static final int CYAN = 0xFF00E5FF;

    // --- La carte du réseau ---

    public static final int LIEN_REPOS = 0xFF3C4349;
    public static final int LIEN_ACTIF = 0xFF8D979E;

    // --- Transparences ---

    /** Voile sous le volet du bas. */
    public static final int VOILE_VOLET = 0xCC141719;
    /** Voile de la barre du haut de la visionneuse. */
    public static final int VOILE = 0xCC000000;
    /** Les lignes de balayage, à peine visibles, sur tout l'écran. */
    public static final int BALAYAGE = 0x16000000;
    /** Le terminal de SHELL : un voile léger sur le fond, et ses lignes. */
    public static final int VOILE_TERMINAL = 0x66000000;
    public static final int LIGNES_TERMINAL = 0x0FFFFFFF;
    public static final int TRANSPARENT = 0x00000000;

    private Palette() {
    }

    /** Le négatif d'une couleur opaque (écran inversé). */
    public static int negative(int color) {
        return NOIR | (~color & 0x00FFFFFF);
    }
}
