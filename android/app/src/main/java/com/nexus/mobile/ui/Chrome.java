package com.nexus.mobile.ui;

import android.view.View;
import android.view.Gravity;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexGlyph;
import com.nexus.mobile.widget.Palette;

/**
 * Ce qui revient sur tous les écrans d'un PC : l'en-tête (nom du PC, ligne grise), puis
 * l'étiquette de l'écran.
 */
final class Chrome {

    private static final float PAD_LEFT_DP = 20;
    private static final float PAD_TOP_DP = 12;
    private static final float PAD_RIGHT_DP = 16;
    private static final float PAD_BOTTOM_DP = 8;
    private static final float TAG_SP = 30;

    private Chrome() {
    }

    /** En-tête : titre et ligne grise ; le rouge est réservé aux ennuis. Le geste retour d'Android ferme l'écran. */
    static LinearLayout header(NexusActivity activity, String title, String subtitle) {
        LinearLayout top = Ui.row(activity);
        top.setPadding(Ui.dp(activity, PAD_LEFT_DP), Ui.dp(activity, PAD_TOP_DP), Ui.dp(activity, PAD_RIGHT_DP), Ui.dp(activity, PAD_BOTTOM_DP));
        LinearLayout names = Ui.column(activity);
        names.addView(Ui.title(activity, title, TextSize.TITLE, Palette.CRAIE), Ui.fill());
        names.addView(Ui.mono(activity, subtitle, TextSize.CAPTION, Palette.BRUME), Ui.fill());
        top.addView(names, Ui.weight(1));
        return top;
    }

    /** En-tête des pages d'un PC : son nom, et « online · < 1 ms » (en rouge s'il est hors ligne). */
    static LinearLayout header(NexusActivity activity, Agent agent) {
        LinearLayout top = header(activity, agent.name, status(agent));
        subtitle(top).setTextColor(agent.isOnline() ? Palette.BRUME : Palette.ALERTE_TEXTE);
        return top;
    }

    /** La ligne de l'en-tête dit maintenant ce que montre l'écran : « 6 devices · 4.2 s ». */
    static void facts(TextView subtitle, String text) {
        subtitle.setText(text);
        subtitle.setTextColor(Palette.BRUME);
    }

    /** L'étiquette de l'écran d'une commande : « \\NETWORK\SMAP », lue dans le catalogue. */
    static void addPath(NexusActivity activity, LinearLayout page, String cmdId) {
        Catalogue catalogue = Session.catalogue();
        Catalogue.Command def = catalogue == null ? null : catalogue.command(cmdId);
        CharSequence path = Tags.of(def == null ? cmdId : def.tag);
        if (def != null) {
            for (Catalogue.Category category : catalogue.categories) {
                if (category.id.equals(def.category)) path = Tags.path(category.label, def.tag);
            }
        }
        addTag(activity, page, path);
    }

    /** L'étiquette d'un écran, sur toute la largeur. */
    static void addTag(NexusActivity activity, LinearLayout page, CharSequence text) {
        TextView tag = new TextView(activity);
        Tags.style(tag, TAG_SP);
        tag.setText(text);
        LinearLayout.LayoutParams params = Ui.fill();
        params.setMargins(Ui.dp(activity, PAD_LEFT_DP), 0, Ui.dp(activity, PAD_LEFT_DP), Ui.dp(activity, PAD_BOTTOM_DP));
        page.addView(tag, params);
    }

    /** « online · 12 ms », ou « offline · seen 5 min ago ». */
    static String status(Agent agent) {
        if (!agent.isOnline()) return "offline · seen " + Format.agoRounded(agent.lastSeen);
        return agent.latencyMs >= 0 ? "online · " + Format.latency(agent.latencyMs) + " ms" : "online";
    }

    /** Le bouton de fermeture, seul dans le coin de l'en-tête : quitte l'écran d'un coup (FILES). */
    static void addExit(NexusActivity activity, LinearLayout header) {
        header.addView(close(activity, () -> {
            Sfx.select(activity);
            activity.finish();
        }), closeParams(activity));
    }

    /** 0.27 : un petit hexagone rouge plein, croix noire fine (était un carré rouge). */
    static ImageView close(NexusActivity activity, Runnable action) {
        ImageView close = new ImageView(activity);
        close.setImageDrawable(HexGlyph.close(activity));
        close.setContentDescription("Close");
        close.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        close.setOnClickListener(v -> action.run());
        return close;
    }

    static LinearLayout.LayoutParams closeParams(NexusActivity activity) {
        int size = Ui.dp(activity, HexGlyph.CLOSE_DP);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(size, size);
        params.gravity = Gravity.CENTER_VERTICAL;
        return params;
    }

    /** Le titre d'un en-tête fait par header(). */
    static TextView title(LinearLayout header) {
        return (TextView) ((LinearLayout) header.getChildAt(0)).getChildAt(0);
    }

    /** Le sous-titre d'un en-tête fait par header(). */
    static TextView subtitle(LinearLayout header) {
        return (TextView) ((LinearLayout) header.getChildAt(0)).getChildAt(1);
    }
}
