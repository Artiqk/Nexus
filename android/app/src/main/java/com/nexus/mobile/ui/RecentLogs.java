package com.nexus.mobile.ui;

import android.graphics.drawable.GradientDrawable;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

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
 * L'onglet LOGS du menu : les dernières commandes envoyées depuis ce téléphone vers ce PC,
 * dans un bloc cadré qui défile.
 */
final class RecentLogs {

    /** Un geste vers la droite compte s'il est nettement plus horizontal que vertical. */
    private static final float DOMINANT_RATIO = 1.2f;
    private static final float BOTTOM_DP = 16;
    private static final float BLOCK_PAD_DP = 6;
    private static final float BORDER_DP = 1;
    private static final int SHOWN = 20;

    private final NexusActivity activity;
    private final FrameLayout view;
    private final LinearLayout recent;
    private String agentId;
    private boolean loaded;

    /** Glisser vers la droite revient à la page précédente (back), comme dans le menu en hexagones. */
    RecentLogs(NexusActivity activity, int sideDp, final Runnable back) {
        this.activity = activity;
        final GestureDetector swipe = new GestureDetector(activity, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || vx <= 0 || Math.abs(vx) < Math.abs(vy) * DOMINANT_RATIO) return false;
                back.run();
                return true;
            }
        });
        view = new FrameLayout(activity) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent event) {
                swipe.onTouchEvent(event);
                return super.dispatchTouchEvent(event);
            }
        };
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
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        int side = Ui.dp(activity, sideDp);
        params.setMargins(side, 0, side, Ui.dp(activity, BOTTOM_DP));
        view.addView(block, params);
    }

    View view() {
        return view;
    }

    /** Le PC suivi : ses logs se rechargent à la prochaine ouverture de LOGS. */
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
                loaded = true;
                LogLines.fill(activity, recent, mine, false, command -> activity.sheet().show(command));
            }

            @Override
            public void failed(ApiException error) {
                if (activity.handleRevoked(error) || loaded) return;
                recent.removeAllViews();
                recent.addView(Ui.mono(activity, "> cannot read the logs\n> " + error.getMessage(), TextSize.SMALL, Palette.ALERTE_TEXTE));
            }
        });
    }
}
