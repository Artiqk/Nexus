package com.nexus.mobile.ui;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexGlyph;

/**
 * Ce qui revient sur tous les écrans d'un PC : la ligne du PC (AgentLine), puis
 * l'étiquette de l'écran.
 */
final class Chrome {

    private static final float PAD_LEFT_DP = 20;
    /** Sous l'étiquette. */
    static final float PAD_BOTTOM_DP = 8;
    private static final float TAG_SP = 30;
    private static final float CLOSE_GAP_DP = 12;

    private Chrome() {
    }

    /** En-tête des pages d'un PC : son nom, et « online · < 1 ms » (en rouge s'il est hors ligne). */
    static AgentLine header(NexusActivity activity, Agent agent) {
        AgentLine line = new AgentLine(activity, agent.name);
        line.setInfo(status(agent), !agent.isOnline());
        return line;
    }

    /** L'étiquette de l'écran d'une commande : « \\NETWORK\SMAP », lue dans le catalogue. */
    static TextView addPath(NexusActivity activity, LinearLayout page, String cmdId) {
        Catalogue catalogue = Session.catalogue();
        Catalogue.Command def = catalogue == null ? null : catalogue.command(cmdId);
        CharSequence path = Tags.of(def == null ? cmdId : def.tag);
        if (def != null) {
            for (Catalogue.Category category : catalogue.categories) {
                if (category.id.equals(def.category)) path = Tags.path(category.label, def.tag);
            }
        }
        return addTag(activity, page, path);
    }

    /** L'étiquette d'un écran, sur toute la largeur. */
    static TextView addTag(NexusActivity activity, LinearLayout page, CharSequence text) {
        TextView tag = new TextView(activity);
        Tags.style(tag, TAG_SP);
        tag.setText(text);
        LinearLayout.LayoutParams params = Ui.fill();
        params.setMargins(Ui.dp(activity, PAD_LEFT_DP), 0, Ui.dp(activity, PAD_LEFT_DP), Ui.dp(activity, PAD_BOTTOM_DP));
        page.addView(tag, params);
        return tag;
    }

    /** « online · 12 ms », ou « offline · seen 5 min ago ». */
    static String status(Agent agent) {
        if (!agent.isOnline()) return "offline · seen " + Format.agoRounded(agent.lastSeen);
        return agent.latencyMs >= 0 ? "online · " + Format.latency(agent.latencyMs) + " ms" : "online";
    }

    /** Le bouton de fermeture à droite de l'étiquette : quitte l'écran d'un coup (FILES). */
    static void addExit(NexusActivity activity, TextView tag) {
        addClose(activity, tag, () -> {
            Sfx.select(activity);
            activity.finish();
        });
    }

    /** L'étiquette, déjà posée, laisse la place à droite au bouton de fermeture. */
    static void addClose(NexusActivity activity, TextView tag, Runnable action) {
        ViewGroup parent = (ViewGroup) tag.getParent();
        int at = parent.indexOfChild(tag);
        ViewGroup.LayoutParams place = tag.getLayoutParams();
        parent.removeView(tag);
        LinearLayout row = Ui.row(activity);
        row.addView(tag, Ui.weight(1));
        LinearLayout.LayoutParams params = closeParams(activity);
        params.leftMargin = Ui.dp(activity, CLOSE_GAP_DP);
        row.addView(close(activity, action), params);
        parent.addView(row, at, place);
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
}
