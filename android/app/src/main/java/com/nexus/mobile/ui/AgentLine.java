package com.nexus.mobile.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.Palette;

import java.util.Locale;

/**
 * La ligne au-dessus de l'étiquette d'un écran : une puce carrée, le nom du PC en capitales
 * espacées, et à droite son état ou les faits du résultat. La puce et l'état passent au rouge
 * quand le PC est hors ligne ou le serveur injoignable.
 */
final class AgentLine extends LinearLayout {

    private static final float SIDE_DP = 20;
    private static final float TOP_DP = 26;
    private static final float BOTTOM_DP = 5;
    private static final float DOT_DP = 7;
    private static final float DOT_GAP_DP = 7;
    private static final float INFO_GAP_DP = 12;
    private static final float SPACING = 0.16f;
    /** La part de l'écran que l'état peut prendre : le nom garde toujours le début de la ligne. */
    private static final float INFO_SHARE = 0.62f;

    private final View dot;
    private final TextView name;
    private final TextView info;
    private boolean trouble;
    private boolean inverted;

    AgentLine(Context context, String title) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        int side = Ui.dp(context, SIDE_DP);
        setPadding(side, Ui.dp(context, TOP_DP), side, Ui.dp(context, BOTTOM_DP));
        dot = new View(context);
        LayoutParams dotParams = new LayoutParams(Ui.dp(context, DOT_DP), Ui.dp(context, DOT_DP));
        dotParams.rightMargin = Ui.dp(context, DOT_GAP_DP);
        addView(dot, dotParams);
        name = Ui.oneLine(Ui.mono(context, "", TextSize.CAPTION, Palette.CRAIE));
        name.setLetterSpacing(SPACING);
        addView(name, Ui.weight(1));
        info = Ui.oneLine(Ui.mono(context, "", TextSize.LEGEND, Palette.BRUME));
        info.setMaxWidth(Math.round(getResources().getDisplayMetrics().widthPixels * INFO_SHARE));
        LayoutParams infoParams = Ui.wrap();
        infoParams.leftMargin = Ui.dp(context, INFO_GAP_DP);
        addView(info, infoParams);
        setName(title);
        paint();
    }

    void setName(String title) {
        name.setText(title.toUpperCase(Locale.ROOT));
    }

    void setInfo(String text, boolean trouble) {
        info.setText(text);
        this.trouble = trouble;
        paint();
    }

    /** Noir sur blanc tant que l'icône est pressée. */
    void setInverted(boolean inverted) {
        this.inverted = inverted;
        paint();
    }

    private void paint() {
        int main = inverted ? Palette.NOIR : Palette.CRAIE;
        dot.setBackgroundColor(trouble ? Palette.ALERTE : main);
        name.setTextColor(main);
        info.setTextColor(inverted ? Palette.ENCRE_DOUCE : trouble ? Palette.ALERTE_TEXTE : Palette.BRUME);
    }
}
