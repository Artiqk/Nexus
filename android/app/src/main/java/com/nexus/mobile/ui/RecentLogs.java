package com.nexus.mobile.ui;

import android.annotation.SuppressLint;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.Palette;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Le bas de l'onglet SETTINGS : l'étiquette \\LOGS et les dernières commandes envoyées
 * depuis ce téléphone vers ce PC, dans un bloc cadré qui défile à part.
 */
final class RecentLogs {

    private static final float TAG_SP = 22;
    private static final float TAG_BOTTOM_DP = 8;
    private static final float BLOCK_HEIGHT_DP = 240;
    private static final float BLOCK_PAD_DP = 6;
    private static final float BORDER_DP = 1;
    private static final int SHOWN = 20;

    private final NexusActivity activity;
    private final LinearLayout view;
    private final LinearLayout recent;
    private String agentId;

    @SuppressLint("ClickableViewAccessibility")
    RecentLogs(NexusActivity activity) {
        this.activity = activity;
        view = Ui.column(activity);
        TextView tag = new TextView(activity);
        Tags.style(tag, TAG_SP);
        tag.setText(Tags.of("LOGS"));
        view.addView(tag, Ui.margins(Ui.fill(), activity, 0, TAG_BOTTOM_DP));

        recent = Ui.column(activity);
        recent.addView(Ui.mono(activity, "  loading…", TextSize.SMALL, Palette.BRUME));
        ScrollView block = new ScrollView(activity);
        int pad = Ui.dp(activity, BLOCK_PAD_DP);
        block.setPadding(pad, pad, pad, pad);
        block.setClipToPadding(false);
        GradientDrawable frame = new GradientDrawable();
        frame.setStroke(Ui.dp(activity, BORDER_DP), Palette.ACIER);
        block.setBackground(frame);
        block.setVerticalFadingEdgeEnabled(true);
        block.addView(recent);
        // Le doigt dans le bloc fait défiler les logs, pas la page autour
        block.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) v.getParent().requestDisallowInterceptTouchEvent(true);
            return false;
        });
        view.addView(block, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, BLOCK_HEIGHT_DP)));
    }

    LinearLayout view() {
        return view;
    }

    /** Le PC suivi : ses logs se rechargent à la prochaine ouverture de SETTINGS. */
    void show(Agent agent) {
        agentId = agent.id;
    }

    /** Les dernières commandes de ce téléphone vers ce PC ; un toucher en montre le détail. */
    void refreshRecent() {
        if (agentId == null) return;
        final String wanted = agentId;
        Session.api().get(activity, "/api/v1/commands", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                if (!wanted.equals(agentId)) return;
                List<Command> mine = new ArrayList<>();
                for (Command command : Command.list(body)) {
                    if (command.agentId.equals(wanted)) mine.add(command);
                    if (mine.size() == SHOWN) break;
                }
                LogLines.fill(activity, recent, mine, false, command -> activity.sheet().show(command));
            }

            @Override
            public void failed(ApiException error) {
                activity.handleRevoked(error);
            }
        });
    }
}
