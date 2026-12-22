package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Barre de navigation du bas : un onglet par catégorie (icône et nom). L'onglet actif est
 * rempli de blanc, son icône inversée ; toucher un onglet va directement à sa page.
 */
public class TabBar extends View {

    // Tailles, en dp
    private static final float TEXT_DP = 13;
    private static final float HEIGHT_DP = 66;
    private static final float RULE_DP = 1;
    private static final float INSET_DP = 4;
    private static final float ICON_DP = 24;
    private static final float ICON_TOP_DP = 9;
    private static final float LABEL_BOTTOM_DP = 10;
    /** Le carré d'un résultat pas encore ouvert. */
    private static final float MARK_DP = 8;
    private static final int OPAQUE = 255;
    private static final int DIM_ALPHA = 140;
    /** Le trait cyan au-dessus de l'onglet choisi. */
    private static final float ACTIVE_RULE_DP = 3;
    private static final android.graphics.PorterDuffColorFilter CYAN_ICON = new android.graphics.PorterDuffColorFilter(Palette.CYAN, android.graphics.PorterDuff.Mode.SRC_IN);

    public interface Listener {
        void onTab(int index);
    }


    private final List<String> labels = new ArrayList<>();
    private final List<String> icons = new ArrayList<>();
    private final Paint pixels = new Paint();
    private final Paint block = new Paint();
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private Listener listener;
    private int selected;
    /** Les onglets d'un résultat pas encore ouvert : vrai si une commande y a échoué. */
    private Map<Integer, Boolean> marks = new HashMap<>();

    public TabBar(Context context, Typeface pixel) {
        super(context);
        pixels.setFilterBitmap(false);
        text.setTypeface(pixel);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(Pixels.dp(context, TEXT_DP));
        setClickable(true);
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /** Les onglets, dans l'ordre des pages. */
    public void set(List<String> tabLabels, List<String> tabIcons) {
        labels.clear();
        icons.clear();
        labels.addAll(tabLabels);
        icons.addAll(tabIcons);
        selected = Math.max(0, Math.min(selected, labels.size() - 1));
        StringBuilder description = new StringBuilder("Categories:");
        for (String label : labels) description.append(' ').append(label).append(',');
        setContentDescription(description.toString());
        invalidate();
    }

    public void setSelected(int index) {
        if (index == selected) return;
        selected = index;
        invalidate();
    }

    public void setMarks(Map<Integer, Boolean> value) {
        marks = value;
        invalidate();
    }

    public int selected() {
        return selected;
    }

    public int count() {
        return labels.size();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), HEIGHT_DP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        // Fond noir et trait du haut, pour séparer la barre du menu qui défile
        canvas.drawColor(Palette.NOIR);
        block.setColor(Palette.ACIER);
        canvas.drawRect(0, 0, getWidth(), Pixels.dp(getContext(), RULE_DP), block);
        int n = labels.size();
        if (n == 0) return;
        float w = getWidth() / (float) n;
        // Six onglets et plus : les noms rapetissent pour tenir dans leur case
        text.setTextSize(Pixels.dp(getContext(), TEXT_DP));
        float widest = 0;
        for (String label : labels) widest = Math.max(widest, text.measureText(label.toUpperCase(Locale.ROOT)));
        float room = w - 2 * Pixels.dp(getContext(), INSET_DP);
        if (widest > room) text.setTextSize(text.getTextSize() * room / widest);
        int inset = Pixels.dp(getContext(), INSET_DP);
        int scale = Pixels.scale(getContext(), ICON_DP);
        int size = Pixels.GRID * scale;
        for (int i = 0; i < n; i++) {
            boolean on = i == selected;
            float left = i * w;
            // 0.14 : l'onglet choisi n'est plus un bloc blanc, mais en cyan avec un trait cyan en haut
            if (on) {
                block.setColor(Palette.CYAN);
                canvas.drawRect(left + 2 * inset, 0, left + w - 2 * inset, Pixels.dp(getContext(), ACTIVE_RULE_DP), block);
            }
            int x = Math.round(left + w / 2 - size / 2f);
            int y = Pixels.dp(getContext(), ICON_TOP_DP);
            box.set(x, y, x + size, y + size);
            pixels.setColorFilter(on ? CYAN_ICON : null);
            pixels.setAlpha(on ? OPAQUE : DIM_ALPHA);
            canvas.drawBitmap(Pixels.bitmap(getContext(), icons.get(i)), null, box, pixels);
            Boolean failed = on ? null : marks.get(i);
            if (failed != null) {
                block.setColor(failed ? Palette.ALERTE : Palette.CYAN);
                int side = Pixels.dp(getContext(), MARK_DP);
                canvas.drawRect(x + size + 1, y - 1, x + size + 1 + side, y - 1 + side, block);
            }
            text.setColor(on ? Palette.CYAN : Palette.BRUME);
            canvas.drawText(labels.get(i).toUpperCase(Locale.ROOT), left + w / 2, getHeight() - Pixels.dp(getContext(), LABEL_BOTTOM_DP), text);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) return true;
        if (event.getActionMasked() != MotionEvent.ACTION_UP || labels.isEmpty()) return true;
        int i = (int) (event.getX() / (getWidth() / (float) labels.size()));
        if (i < 0 || i >= labels.size()) return true;
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (i != selected) {
            selected = i;
            invalidate();
        }
        if (listener != null) listener.onTab(i);
        return true;
    }
}
