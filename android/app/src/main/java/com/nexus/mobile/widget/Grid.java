package com.nexus.mobile.widget;

import android.view.View;

/**
 * Où poser un dessin sur les lignes du pavage sans que le fond bouge : le centre de l'écran, ou
 * le sommet juste au-dessus (un hexagone de la taille d'une case y suit aussi les lignes).
 */
public final class Grid {

    /** Ce que la carte étalée de DISCOVER prend au-dessus du centre de l'écran, et dessous avec étiquettes et barre. */
    private static final float ROOM_ABOVE_DP = 230;
    private static final float ROOM_BELOW_DP = 330;

    private Grid() {
    }

    /** Le centre de l'écran, en hauteur, dans la vue. */
    public static float centerY(View view) {
        int[] at = new int[2];
        view.getLocationInWindow(at);
        return view.getRootView().getHeight() / 2f - at[1];
    }

    /** Une case au-dessus du centre ; plus bas, hors des lignes, si reach ne tient pas en haut de la vue. */
    public static float above(View view, float reach) {
        return Math.max(reach, centerY(view) - Hex.tile(view.getContext()));
    }

    /** 1, ou moins sur un écran trop court pour le dessin. */
    public static float fit(View view) {
        float above = centerY(view) / Pixels.dp(view.getContext(), ROOM_ABOVE_DP);
        float below = (view.getHeight() - centerY(view)) / Pixels.dp(view.getContext(), ROOM_BELOW_DP);
        return Math.min(1, Math.min(above, below));
    }
}
