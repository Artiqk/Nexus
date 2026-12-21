package com.nexus.mobile.ui;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexCheck;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

import java.util.Locale;

/**
 * RÉGLAGES › HOLD TO RUN : les commandes à maintenir 0,5 s avant de partir (l'hexagone se
 * remplit, comme à l'entrée sur un PC). Cochée, on maintient ; décochée, un simple toucher.
 * KILL se maintient toujours : un toucher sur une liste glisse trop facilement.
 */
public class HoldSettingsActivity extends NexusActivity {

    private static final float PAD_X_DP = 20;
    private static final float PAD_BOTTOM_DP = 24;
    private static final float NOTE_BOTTOM_DP = 8;
    private static final float CATEGORY_TOP_DP = 16;
    private static final float ROW_PAD_DP = 6;
    private static final float ICON_DP = 20;
    private static final float ICON_GAP_DP = 12;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = Ui.column(this);
        LinearLayout top = Chrome.header(this, "Hold to run", "SETTINGS · SENSITIVE COMMANDS");
        page.addView(top, Ui.fill());

        LinearLayout box = Ui.column(this);
        int pad = Ui.dp(this, PAD_X_DP);
        box.setPadding(pad, 0, pad, Ui.dp(this, PAD_BOTTOM_DP));
        box.addView(Ui.mono(this, "checked = hold 0.5 s, the hexagon fills\nunchecked = a normal tap", TextSize.CAPTION, Palette.BRUME),
                Ui.margins(Ui.fill(), this, 0, NOTE_BOTTOM_DP));
        Catalogue catalogue = Session.catalogue();
        if (catalogue == null) {
            box.addView(Ui.mono(this, "open a PC once to load its commands", TextSize.CAPTION, Palette.ALERTE_TEXTE), Ui.fill());
        } else {
            for (Catalogue.Category category : catalogue.categories) addCategory(box, catalogue, category);
            // KILL est caché dans le menu (il vit dans PROCESSES) : on le montre quand même
            Catalogue.Command kill = catalogue.command(CommandIds.PROCESS_KILL);
            if (kill != null) box.addView(row(kill), Ui.fill());
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setPage(page);
    }

    private void addCategory(LinearLayout box, Catalogue catalogue, Catalogue.Category category) {
        if (catalogue.in(category.id).isEmpty()) return;
        box.addView(Ui.title(this, category.label.toUpperCase(Locale.ROOT), TextSize.NOTE, Palette.BRUME),
                Ui.margins(Ui.fill(), this, CATEGORY_TOP_DP, 0));
        for (Catalogue.Command def : catalogue.in(category.id)) box.addView(row(def), Ui.fill());
    }

    private LinearLayout row(final Catalogue.Command def) {
        LinearLayout line = Ui.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        int padY = Ui.dp(this, ROW_PAD_DP);
        line.setPadding(0, padY, 0, padY);
        boolean always = CommandIds.PROCESS_KILL.equals(def.id);
        // L'icône de la commande, comme dans le menu, pour la repérer d'un coup d'œil
        android.widget.ImageView icon = Pixels.icon(this, Session.catalogue().icon(def.id), ICON_DP);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(icon.getLayoutParams().width, icon.getLayoutParams().height);
        iconParams.rightMargin = Ui.dp(this, ICON_GAP_DP);
        line.addView(icon, iconParams);
        HexCheck check = new HexCheck(this, def.label, Ui.pixel(this));
        check.setChecked(Prefs.holdToRun(this, def), false);
        if (always) {
            check.setEnabled(false);
            check.setClickable(false);
        } else {
            check.setListener(on -> Prefs.setHoldToRun(this, def.id, on));
        }
        line.addView(check, Ui.weight(1));
        if (always) line.addView(Ui.mono(this, "always", TextSize.LEGEND, Palette.ALERTE_TEXTE), Ui.wrap());
        return line;
    }
}
