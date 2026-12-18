package com.nexus.mobile.ui;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

import java.util.List;

/**
 * Les lignes de logs, en chasse fixe : heure, état, icône, commande, durée, puis le PC
 * visé en dessous (même disposition que les logs du tableau de bord sur téléphone).
 */
final class LogLines {

    private static final float PAD_X_DP = 6;
    private static final float PAD_Y_DP = 5;
    private static final float STEP_DP = 2;
    private static final float STATE_PAD_DP = 3;
    /** Entre l'heure, l'état, l'icône et le nom. */
    private static final float GAP_DP = 8;
    /** Trois écarts (avant l'état, l'icône et le nom), et le retrait de part et d'autre de l'état. */
    private static final int GAPS_BEFORE_NAME = 3;
    private static final float ICON_DP = 16;

    interface OnPick {
        void pick(Command command);
    }

    private LogLines() {
    }

    static void fill(Context c, LinearLayout list, List<Command> commands, boolean showAgent, OnPick onPick) {
        list.removeAllViews();
        if (commands.isEmpty()) {
            list.addView(Ui.mono(c, "  no command sent from this phone yet", TextSize.SMALL, Palette.BRUME));
            return;
        }
        for (Command command : commands) list.addView(line(c, command, showAgent, onPick), Ui.fill());
    }

    private static View line(Context c, final Command command, boolean showAgent, final OnPick onPick) {
        Catalogue catalogue = Session.catalogue();
        LinearLayout box = Ui.column(c);
        box.setPadding(Ui.dp(c, PAD_X_DP), Ui.dp(c, PAD_Y_DP), Ui.dp(c, PAD_X_DP), Ui.dp(c, PAD_Y_DP));
        box.setBackground(CoinDrawable.pressable(Palette.TRANSPARENT, Palette.GRAPHITE, Ui.dp(c, STEP_DP)));
        box.setClickable(true);
        box.setOnClickListener(v -> onPick.pick(command));

        LinearLayout top = Ui.row(c);
        TextView time = Ui.mono(c, Format.clock(command.createdAt), TextSize.CAPTION, Palette.BRUME);
        top.addView(time, Ui.wrap());

        TextView state = Ui.mono(c, word(command.status), TextSize.CAPTION, Palette.CRAIE);
        state.setTypeface(Ui.mono(c), android.graphics.Typeface.BOLD);
        if (command.isFailed()) {
            state.setTextColor(Palette.NOIR);
            state.setBackgroundColor(Palette.ALERTE);
        } else if ("done".equals(command.status)) {
            state.setTextColor(Palette.BRUME);
        }
        state.setPadding(Ui.dp(c, STATE_PAD_DP), 0, Ui.dp(c, STATE_PAD_DP), 0);
        LinearLayout.LayoutParams stateParams = Ui.wrap();
        stateParams.leftMargin = Ui.dp(c, GAP_DP);
        top.addView(state, stateParams);

        ImageView icon = Pixels.icon(c, catalogue == null ? "info_circled" : catalogue.icon(command.cmdId), ICON_DP);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(icon.getLayoutParams().width, icon.getLayoutParams().height);
        iconParams.leftMargin = Ui.dp(c, GAP_DP);
        top.addView(icon, iconParams);

        TextView label = Ui.text(c, catalogue == null ? command.cmdId : catalogue.label(command.cmdId), TextSize.BODY, Palette.CRAIE);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams labelParams = Ui.weight(1);
        labelParams.leftMargin = Ui.dp(c, GAP_DP);
        top.addView(label, labelParams);

        String took = command.isFinished() && command.took() > 0 ? Format.duration(command.took()) : "…";
        top.addView(Ui.mono(c, took, TextSize.CAPTION, Palette.BRUME), Ui.wrap());
        box.addView(top, Ui.fill());

        String detail = (showAgent ? "@" + Session.agentName(command.agentId) : "")
                + (command.isFailed() && command.errorCode != null ? (showAgent ? "  " : "") + command.errorCode : "");
        if (!detail.isEmpty()) {
            TextView second = Ui.mono(c, detail, TextSize.CAPTION, command.isFailed() ? Palette.ALERTE_TEXTE : Palette.BRUME);
            second.setSingleLine(true);
            second.setEllipsize(TextUtils.TruncateAt.END);
            // Aligné sous le nom de la commande
            float indent = time.getPaint().measureText(time.getText().toString()) + state.getPaint().measureText("WAIT")
                    + 2 * Ui.dp(c, STATE_PAD_DP) + GAPS_BEFORE_NAME * Ui.dp(c, GAP_DP) + iconParams.width;
            second.setPadding(Math.round(indent), 0, 0, 0);
            box.addView(second, Ui.fill());
        }
        return box;
    }

    /** Quatre lettres, pour garder les colonnes alignées. */
    private static String word(String status) {
        switch (status) {
            case "waiting":
                return "WAIT";
            case "running":
                return "RUN ";
            case "done":
                return "DONE";
            case "failed":
                return "FAIL";
            default:
                return status.toUpperCase(java.util.Locale.ROOT);
        }
    }
}
