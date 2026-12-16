package com.nexus.mobile.ui;

import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.DiamondButton;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.SegmentBar;

/**
 * Le bas des écrans FILES, TRANSFER et PROCESSES : une ligne d'état, la barre en segments,
 * le bouton d'action (le losange de l'écran HACK en affichage simple, un rectangle en
 * avancé) et sa légende. Le losange garde toujours sa place, même caché (INVISIBLE) : le
 * pavage du fond s'aligne sur lui et ne doit pas sauter.
 */
final class ActionZone {

    private static final float PAD_DP = 20;
    private static final float BOTTOM_DP = 14;
    private static final float BAR_TOP_DP = 6;
    private static final float CONTROL_TOP_DP = 14;
    private static final float CAPTION_TOP_DP = 8;
    /** Le rectangle pendant l'action : estompé, il ne répond plus. */
    private static final float DISABLED_ALPHA = 0.5f;

    private final NexusActivity activity;
    private final LinearLayout view;
    private final TextView line;
    private final SegmentBar bar;
    private final DiamondButton diamond;
    private final TextView button;
    private final TextView caption;
    private boolean simple;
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
        bar = new SegmentBar(activity);
        view.addView(bar, Ui.margins(Ui.fill(), activity, BAR_TOP_DP, 0));

        FrameLayout slot = new FrameLayout(activity);
        diamond = new DiamondButton(activity, Ui.pixel(activity));
        slot.addView(diamond, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        button = Ui.button(activity, "", Ui.Kind.PRIMARY);
        slot.addView(button, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        LinearLayout.LayoutParams slotParams = Ui.margins(Ui.wrap(), activity, CONTROL_TOP_DP, 0);
        slotParams.width = LinearLayout.LayoutParams.MATCH_PARENT;
        view.addView(slot, slotParams);

        caption = Ui.mono(activity, "", TextSize.CAPTION, Palette.BRUME);
        caption.setGravity(Gravity.CENTER);
        view.addView(caption, Ui.margins(Ui.fill(), activity, CAPTION_TOP_DP, 0));
        clear();
        setSimple(true);
    }

    View view() {
        return view;
    }

    /** Le losange, sur lequel le fond s'aligne. */
    DiamondButton diamond() {
        return diamond;
    }

    /** Affichage simple (losange) ou avancé (rectangle). */
    void setSimple(boolean value) {
        simple = value;
        showControl();
    }

    /** Un toucher sur le bouton, quel qu'il soit. */
    void onTap(Runnable action) {
        diamond.setOnClickListener(v -> action.run());
        button.setOnClickListener(v -> action.run());
    }

    /** Un appui maintenu (KILL) : touch reçoit les gestes, seulement dans le losange. */
    void onHold(View.OnTouchListener touch) {
        diamond.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !diamond.inside(event.getX(), event.getY())) return false;
            return touch.onTouch(v, event);
        });
        button.setOnTouchListener(touch);
    }

    /**
     * Propose une action : shortLabel dans le losange (GET, OPEN, KILL), label dans le
     * rectangle (Download, Open, Hold to kill), en blanc ou en rouge (danger).
     */
    void offer(String shortLabel, String label, boolean danger, String hint) {
        offered = true;
        diamond.set(shortLabel, danger ? Palette.ALERTE : Palette.CRAIE);
        diamond.setBusy(false);
        button.setText(label);
        button.setEnabled(true);
        button.setBackground(Ui.buttonBackground(activity, danger ? Ui.Kind.DANGER : Ui.Kind.PRIMARY));
        button.setTextColor(danger ? Palette.CRAIE : Palette.NOIR);
        bar.setColor(danger ? Palette.ALERTE : Palette.CRAIE);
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

    /** Pendant l'action : le losange n'est plus que tracé, le rectangle ne répond plus. */
    void setBusy(boolean busy) {
        diamond.setBusy(busy);
        button.setEnabled(!busy);
        button.setAlpha(busy ? DISABLED_ALPHA : 1f);
    }

    boolean busy() {
        return diamond.busy();
    }

    /** La ligne d'état, au-dessus de la barre ; en rouge pour un échec. */
    void say(String text, boolean alert) {
        line.setText(text);
        line.setTextColor(alert ? Palette.ALERTE_TEXTE : Palette.CRAIE);
    }

    /** La barre n'apparaît qu'avec une action en cours (ou finie). */
    void progress(float value) {
        bar.setProgress(value);
        bar.setVisibility(View.VISIBLE);
    }

    /** La barre se cache sans libérer sa place. */
    void hideBar() {
        bar.setProgress(0);
        bar.setVisibility(View.INVISIBLE);
    }

    void hint(String text) {
        caption.setText(text);
    }

    private void showControl() {
        // Le losange reste en place même caché : le pavage du fond s'aligne sur lui
        diamond.setVisibility(simple ? (offered ? View.VISIBLE : View.INVISIBLE) : View.GONE);
        button.setVisibility(!simple && offered ? View.VISIBLE : View.GONE);
    }
}
