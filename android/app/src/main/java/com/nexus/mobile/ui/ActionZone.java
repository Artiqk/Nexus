package com.nexus.mobile.ui;

import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.DiamondButton;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.Timing;

/**
 * Le bas des écrans FILES, TRANSFER et PROCESSES : une ligne d'état, la barre (timer bar sans mot),
 * le bouton d'action (le losange de l'écran HACK) et sa légende. Le losange garde toujours sa place, même caché (INVISIBLE) : le
 * pavage du fond s'aligne sur lui et ne doit pas sauter.
 */
final class ActionZone {

    /** La légende pendant un maintien (KILL, DELETE). */
    static final String CANCEL_HINT = "slide off or let go to cancel";

    private static final float PAD_DP = 20;
    private static final float BOTTOM_DP = 14;
    private static final float BAR_TOP_DP = 6;
    private static final float CONTROL_TOP_DP = 14;
    private static final float CAPTION_TOP_DP = 8;
    private static final int CAPTION_LINES = 2;

    private final NexusActivity activity;
    private final LinearLayout view;
    private final TextView line;
    private final TimerBar bar;
    /** Légende de la barre, et début de l'action (le temps écoulé). */
    private String legend = "";
    private long startedAt;
    private long waitingSince;
    private final Runnable waitTick = new Runnable() {
        @Override
        public void run() {
            if (activity.isDestroyed()) return;
            show(legend, -1, Palette.CYAN);
            startedAt = waitingSince;
            view.postDelayed(this, Timing.CLOCK_TICK_MS);
        }
    };
    private final DiamondButton diamond;
    private final TextView caption;
    /** Un bouton est proposé (sinon seule la légende reste). */
    private boolean offered;

    ActionZone(NexusActivity activity) {
        this.activity = activity;
        view = Ui.column(activity);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Ui.dp(activity, PAD_DP);
        view.setPadding(pad, 0, pad, Ui.dp(activity, BOTTOM_DP));

        line = Ui.mono(activity, "", TextSize.CAPTION, Palette.CRAIE);
        line.setSingleLine(true);
        line.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        view.addView(line, Ui.fill());
        bar = new TimerBar(activity, Ui.pixel(activity), Ui.mono(activity), Ui.bold(activity));
        view.addView(bar, Ui.margins(Ui.fill(), activity, BAR_TOP_DP, 0));

        FrameLayout slot = new FrameLayout(activity);
        diamond = new DiamondButton(activity, Ui.pixel(activity));
        slot.addView(diamond, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        LinearLayout.LayoutParams slotParams = Ui.margins(Ui.wrap(), activity, CONTROL_TOP_DP, 0);
        slotParams.width = LinearLayout.LayoutParams.MATCH_PARENT;
        view.addView(slot, slotParams);

        caption = Ui.mono(activity, "", TextSize.CAPTION, Palette.BRUME);
        caption.setGravity(Gravity.CENTER);
        // Toujours la même hauteur : une légende plus longue ne doit pas remonter le losange,
        // ni donc le fond qui s'aligne sur lui
        caption.setLines(CAPTION_LINES);
        caption.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.addView(caption, Ui.margins(Ui.fill(), activity, CAPTION_TOP_DP, 0));
        clear();
    }

    View view() {
        return view;
    }

    /** Le losange, sur lequel le fond s'aligne. */
    DiamondButton diamond() {
        return diamond;
    }

    /** Un toucher sur le losange. */
    void onTap(Runnable action) {
        diamond.setOnClickListener(v -> action.run());
    }

    /** Un appui maintenu (KILL) : touch reçoit les gestes, seulement dans le losange ; en sortir vaut annulation. */
    void onHold(View.OnTouchListener touch) {
        diamond.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !diamond.inside(event.getX(), event.getY())) return false;
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE && !diamond.inside(event.getX(), event.getY())) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                boolean taken = touch.onTouch(v, cancel);
                cancel.recycle();
                return taken;
            }
            return touch.onTouch(v, event);
        });
    }

    /**
     * Propose une action : shortLabel dans le losange (GET, OPEN, KILL), en blanc ou en
     * rouge (danger). label (Download, Open, Hold to kill) servait au rectangle de l'ancien
     * affichage ADV ; gardé pour ne pas changer les appels.
     */
    void offer(String shortLabel, String label, boolean danger, String hint) {
        offered = true;
        diamond.set(shortLabel, danger ? Palette.ALERTE : Palette.CRAIE);
        diamond.setBusy(false);
        line.setText("");
        hideBar();
        caption.setText(hint);
        view.setVisibility(View.VISIBLE);
        showControl();
    }

    /** Aucune action pour ce choix : seulement une légende (le losange garde sa place). */
    void explain(String hint) {
        offered = false;
        line.setText("");
        hideBar();
        caption.setText(hint);
        view.setVisibility(View.VISIBLE);
        showControl();
    }

    /** Rien n'est choisi : la zone se cache, sans libérer sa place. */
    void clear() {
        offered = false;
        line.setText("");
        hideBar();
        caption.setText("");
        view.setVisibility(View.INVISIBLE);
    }

    /** Pendant l'action : le losange n'est plus que tracé. */
    void setBusy(boolean busy) {
        diamond.setBusy(busy);
    }

    boolean busy() {
        return diamond.busy();
    }

    /** La ligne d'état, au-dessus de la barre ; en rouge pour un échec. */
    void say(String text, boolean alert) {
        line.setText(text);
        line.setTextColor(alert ? Palette.ALERTE_TEXTE : Palette.CRAIE);
    }

    /** La barre n'apparaît qu'avec une action en cours (ou finie) : remplissage cyan, même légende. */
    void progress(float value) {
        progress(legend, value);
    }

    void progress(String text, float value) {
        show(text, value, Palette.CYAN);
    }

    /** Appui maintenu (DELETE, KILL) : le remplissage en rouge. */
    void holding(String text, float value) {
        show(text, value, Palette.ALERTE);
    }

    /** Une action sans fin connue (SHOT) : la barre après 1 s, avec le temps, jusqu'à hideBar(). */
    void waiting(String text) {
        hideBar();
        legend = text;
        waitingSince = SystemClock.elapsedRealtime();
        view.postDelayed(waitTick, Timing.COMMAND_LOADER_AFTER_MS);
    }

    private void show(String text, float value, int color) {
        if (bar.getVisibility() != View.VISIBLE) startedAt = SystemClock.elapsedRealtime();
        legend = text;
        bar.setColor(color);
        bar.set("", text, SystemClock.elapsedRealtime() - startedAt, value);
        bar.setVisibility(View.VISIBLE);
    }

    /** La barre se cache sans libérer sa place. */
    void hideBar() {
        view.removeCallbacks(waitTick);
        legend = "";
        bar.setVisibility(View.INVISIBLE);
    }

    void hint(String text) {
        caption.setText(text);
    }

    private void showControl() {
        // Le losange reste en place même caché : le pavage du fond s'aligne sur lui
        diamond.setVisibility(offered ? View.VISIBLE : View.INVISIBLE);
    }
}
