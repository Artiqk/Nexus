package com.nexus.mobile.ui;

import android.animation.ValueAnimator;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.widget.ActionHex;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.Timing;

/**
 * Le bas de FILES. Rien de choisi : une ligne d'aide, la liste prend la hauteur. Un fichier
 * choisi : l'hexagone d'actions grandit, la liste raccourcit et garde la ligne choisie en vue.
 * L'hexagone suit le pavage commun à toutes les pages (HexBackdrop, centré sur la fenêtre) :
 * deux crans sous le centre, ou un seul si l'écran est trop court. Les faits du fichier, puis la
 * barre-minuteur, tiennent de part et d'autre de sa pointe.
 */
final class FileZone {

    private static final float PAD_DP = 20;
    /** La ligne d'aide, hexagone fermé. */
    private static final float CLOSED_DP = 40;
    /** Ce que les faits prennent au-dessus de la pointe, et l'écart laissé au milieu pour elle. */
    private static final float INFO_DP = 26;
    private static final float TIP_GAP_DP = 56;
    /** La pointe basse peut passer sous la barre de gestes d'Android, pas sous des boutons. */
    private static final float UNDER_BAR_DP = 24;
    /** Les icônes paraissent sur la fin de l'ouverture, et partent au début de la fermeture. */
    private static final float ICONS_FROM = 0.6f;

    private final NexusActivity activity;
    private final FrameLayout frame;
    private final ScrollView scroll;
    /** Le vide sous la liste, à la place de l'hexagone. */
    private final FrameLayout foot;
    private final TextView help;
    private final ActionHex hex;
    private final LinearLayout info;
    private final LinearLayout second;
    private final TextView kind;
    private final TextView size;
    private final TextView detail;
    private final TextView hint;
    private final TimerBar bar;
    private long barSince;

    private boolean open;
    /** L'ouverture en cours, de 0 à 1. */
    private float at;
    private ValueAnimator run;
    private int scrollFrom;
    private int scrollTo = -1;
    private int openFoot;
    /** La plus grande hauteur vue : le clavier réduit la page sans déplacer l'hexagone. */
    private int tallest;

    /** column : la page, en colonne ; frame la contient et reçoit l'hexagone par-dessus. */
    FileZone(NexusActivity activity, FrameLayout frame, LinearLayout column, ScrollView scroll, ActionHex.Listener listener) {
        this.activity = activity;
        this.frame = frame;
        this.scroll = scroll;
        int pad = Ui.dp(activity, PAD_DP);
        foot = new FrameLayout(activity);
        help = Ui.mono(activity, "", TextSize.CAPTION, Palette.BRUME);
        help.setGravity(Gravity.CENTER);
        foot.addView(help, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, CLOSED_DP), Gravity.TOP));
        column.addView(foot, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, CLOSED_DP)));

        hex = new ActionHex(activity, Ui.pixel(activity), listener);
        hex.setOpen(0, 0);
        frame.addView(hex, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        info = Ui.column(activity);
        info.setPadding(pad, 0, pad, 0);
        kind = fact(Palette.CRAIE, Gravity.START);
        size = fact(Palette.CRAIE, Gravity.END);
        LinearLayout first = Ui.row(activity);
        first.addView(kind, Ui.weight(1));
        first.addView(size, Ui.wrap());
        info.addView(first, Ui.fill());
        detail = fact(Palette.BRUME, Gravity.START);
        hint = fact(Palette.BRUME, Gravity.END);
        second = Ui.row(activity);
        second.addView(detail, Ui.weight(1));
        second.addView(new View(activity), new LinearLayout.LayoutParams(Ui.dp(activity, TIP_GAP_DP), 0));
        second.addView(hint, Ui.weight(1));
        info.addView(second, Ui.fill());
        frame.addView(info, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        bar = new TimerBar(activity, Ui.pixel(activity), Ui.mono(activity), Ui.bold(activity));
        bar.setPadding(pad, 0, pad, 0);
        bar.setVisibility(View.INVISIBLE);
        frame.addView(bar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        // La pointe basse peut sortir de la page, sous la barre de gestes
        frame.setClipChildren(false);
        frame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (b - t != ob - ot || r - l != or - ol) frame.post(this::place);
        });
        // Le défilement suit la hauteur de la liste, image par image, une fois celle-ci posée
        scroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> follow());
        apply(0);
    }

    private TextView fact(int color, int gravity) {
        TextView view = Ui.oneLine(Ui.mono(activity, "", TextSize.LEGEND, color));
        view.setGravity(gravity);
        view.setIncludeFontPadding(false);
        return view;
    }

    ActionHex hex() {
        return hex;
    }

    /** La place de l'hexagone sur le pavage de la fenêtre, et ce qu'il laisse à la liste. */
    private void place() {
        if (activity.isDestroyed() || frame.getHeight() == 0) return;
        int[] here = new int[2];
        frame.getLocationInWindow(here);
        View window = frame.getRootView();
        float r = hex.radius();
        float cx = window.getWidth() / 2f - here[0];
        float cy = window.getHeight() / 2f - here[1];
        tallest = Math.max(tallest, frame.getHeight());
        boolean low = cy + 3 * r <= tallest + Ui.dp(activity, UNDER_BAR_DP);
        float middle = cy + (low ? 2 : 1) * r;
        hex.setTranslationX(cx - hex.getMeasuredWidth() / 2f);
        hex.setTranslationY(middle - hex.getMeasuredHeight() / 2f);
        float top = middle - r - Ui.dp(activity, INFO_DP);
        info.setTranslationY(top);
        bar.setTranslationY(top);
        openFoot = Math.max(0, Math.round(frame.getHeight() - top));
        apply(at);
    }

    /** Ouvre l'hexagone (s'il ne l'est pas) et amène row en vue ; row peut être null. */
    void open(View row) {
        // La liste vient peut-être d'être remplie : ses lignes n'ont leur place qu'après la mise en page
        scroll.post(() -> {
            if (activity.isDestroyed() || !open) return;
            scrollFrom = scroll.getScrollY();
            scrollTo = row == null || row.getParent() == null ? scrollFrom : inView(row);
            if (at >= 1) scroll.scrollTo(0, scrollTo);
            else glide(1);
        });
        open = true;
    }

    void close() {
        if (!open) return;
        open = false;
        hideBar();
        scrollTo = -1;
        glide(0);
    }

    /** Où défiler pour voir row, et une ligne de plus de chaque côté, l'hexagone une fois ouvert. */
    private int inView(View row) {
        View content = scroll.getChildAt(0);
        int top = 0;
        for (View v = row; v != content; v = (View) v.getParent()) top += v.getTop();
        int tall = row.getHeight();
        int room = scroll.getHeight() + foot.getHeight() - openFoot;
        int y = Math.max(scrollFrom, top + 2 * tall - room);
        y = Math.min(y, top - tall);
        return Math.max(0, Math.min(y, content.getHeight() - room));
    }

    private void glide(float to) {
        if (run != null) run.cancel();
        if (Pixels.calm(activity)) {
            apply(to);
            return;
        }
        run = ValueAnimator.ofFloat(at, to).setDuration(to > 0 ? Timing.ACTIONS_OPEN_MS : Timing.ACTIONS_CLOSE_MS);
        run.setInterpolator(Timing.OUT);
        run.addUpdateListener(a -> apply((float) a.getAnimatedValue()));
        run.start();
    }

    private void apply(float value) {
        at = value;
        float icons = Math.max(0, (at - ICONS_FROM) / (1 - ICONS_FROM));
        hex.setOpen(at, icons);
        info.setAlpha(icons);
        help.setAlpha(Math.max(0, 1 - 3 * at));
        int closed = Ui.dp(activity, CLOSED_DP);
        ViewGroup.LayoutParams params = foot.getLayoutParams();
        int height = Math.round(closed + (openFoot - closed) * at);
        if (params.height == height) return;
        params.height = height;
        foot.setLayoutParams(params);
    }

    private void follow() {
        if (scrollTo < 0) return;
        scroll.scrollTo(0, Math.round(scrollFrom + (scrollTo - scrollFrom) * at));
        if (at >= 1) scrollTo = -1;
    }

    /** L'aide sous la liste, quand rien n'est choisi. */
    void help(String text) {
        help.setText(text);
    }

    /** Les faits du fichier choisi (ou des fichiers) : deux à gauche de la pointe, deux à droite. */
    void facts(String kind, String detail, String size, String hint) {
        this.kind.setText(kind);
        this.kind.setTextColor(Palette.CRAIE);
        this.detail.setText(detail);
        this.size.setText(size);
        this.hint.setText(hint);
        second.setVisibility(View.VISIBLE);
        hideBar();
    }

    void hint(String text) {
        hint.setText(text);
    }

    /** Un échec : une ligne rouge à la place des faits. */
    void failure(String text) {
        hideBar();
        kind.setText(text);
        kind.setTextColor(Palette.ALERTE_TEXTE);
        size.setText("");
        second.setVisibility(View.INVISIBLE);
    }

    /** Une action en cours : la barre-minuteur à la place des faits ; -1 si la fin n'est pas connue. */
    void progress(String legend, float value) {
        if (bar.getVisibility() != View.VISIBLE) barSince = SystemClock.elapsedRealtime();
        bar.set("", legend, SystemClock.elapsedRealtime() - barSince, value);
        bar.setVisibility(View.VISIBLE);
        info.setVisibility(View.INVISIBLE);
    }

    private void hideBar() {
        bar.setVisibility(View.INVISIBLE);
        info.setVisibility(View.VISIBLE);
    }
}
