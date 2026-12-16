package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Menu des commandes : chaque icône dans un hexagone, trois par ligne, quatre lignes par
 * page. Des traits courts partent des côtés vers les voisins sans les toucher. Le nom est
 * en capitales, sous une ligne discrète de « //// ». On glisse pour changer de page ; un
 * toucher sélectionne seulement (l'hexagone se remplit de blanc), sans rien envoyer.
 */
public class HexMenuView extends View {

    /** Une case du menu. index = sa position dans la liste de l'écran. */
    public static final class Entry {
        final String label;
        final String icon;
        final int index;
        final boolean favourite;
        final boolean enabled;

        public Entry(String label, String icon, int index, boolean favourite, boolean enabled) {
            this.label = label;
            this.icon = icon;
            this.index = index;
            this.favourite = favourite;
            this.enabled = enabled;
        }
    }

    public interface Listener {
        void onPick(int index);
    }

    public interface PageListener {
        void onPage(int page, int pages);
    }

    public static final int COLUMNS = 3;
    public static final int ROWS = 4;
    public static final int PER_PAGE = COLUMNS * ROWS;
    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int ALERTE = 0xFFFF0000;
    private static final int SLASH = 0xFF3A4046;

    private final List<Entry> entries = new ArrayList<>();
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixels = new Paint();
    private final Paint block = new Paint();
    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint slash = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private final int slop;
    private Listener listener;
    private PageListener pageListener;
    private int selected = -1;
    private int page;
    private float downX;
    private float downY;
    private float drag;
    private boolean dragging;
    private float settle;
    private boolean showFooter = true;

    public HexMenuView(Context context, Typeface pixel, Typeface mono) {
        super(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Hex.line(context));
        stroke.setColor(Hex.ACIER);
        fill.setColor(CRAIE);
        pixels.setFilterBitmap(false);
        label.setTypeface(pixel);
        label.setColor(CRAIE);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTextSize(Pixels.dp(context, 18));
        slash.setTypeface(mono);
        slash.setColor(SLASH);
        slash.setTextSize(Pixels.dp(context, 10));
        small.setTypeface(mono);
        small.setColor(BRUME);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(Pixels.dp(context, 12));
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClickable(true);
    }

    public void setListener(Listener value) {
        listener = value;
    }

    public void setPageListener(PageListener value) {
        pageListener = value;
        pageChanged();
    }

    private void pageChanged() {
        if (pageListener != null) pageListener.onPage(page, pages());
    }

    /** Les cases à afficher ; s'ouvre sur la page de la commande sélectionnée. */
    public void set(List<Entry> list, int selectedIndex) {
        entries.clear();
        entries.addAll(list);
        selected = selectedIndex;
        page = 0;
        for (int i = 0; i < entries.size(); i++) if (entries.get(i).index == selectedIndex) {
            page = i / PER_PAGE;
            break;
        }
        drag = 0;
        settle = 0;
        pageChanged();
        invalidate();
    }

    public void setSelected(int index) {
        selected = index;
        invalidate();
    }

    /** Sans la ligne d'aide du bas (menu intégré à une page qui défile). */
    public void setFooter(boolean show) {
        showFooter = show;
        requestLayout();
    }

    public int pages() {
        return Math.max(1, (entries.size() + PER_PAGE - 1) / PER_PAGE);
    }

    public int page() {
        return page;
    }

    // --- Géométrie ----------------------------------------------------------------------

    private float columnWidth() {
        return getWidth() / (float) COLUMNS;
    }

    /** Rayon des hexagones : la colonne moins la place des traits de liaison. */
    private float radius() {
        float byWidth = (columnWidth() - Pixels.dp(getContext(), 22)) / (float) Math.sqrt(3);
        return Math.min(byWidth, Pixels.dp(getContext(), 54));
    }

    private float rowHeight() {
        return 2 * radius() + Pixels.dp(getContext(), 40);
    }

    private float gridTop() {
        return Pixels.dp(getContext(), 8);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        float col = width / (float) COLUMNS;
        float r = Math.min((col - Pixels.dp(getContext(), 22)) / (float) Math.sqrt(3), Pixels.dp(getContext(), 54));
        float rows = ROWS * (2 * r + Pixels.dp(getContext(), 40));
        int footer = showFooter ? Pixels.dp(getContext(), 46) : Pixels.dp(getContext(), 24);
        int wanted = (int) (Pixels.dp(getContext(), 8) + rows + footer);
        setMeasuredDimension(width, MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightSpec) : wanted);
    }

    // --- Dessin ---------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        float offset = dragging ? drag : settle;
        drawPage(canvas, page, offset);
        if (offset < 0 && page + 1 < pages()) drawPage(canvas, page + 1, offset + getWidth());
        if (offset > 0 && page > 0) drawPage(canvas, page - 1, offset - getWidth());

        // Points de page
        float dotsY = gridTop() + ROWS * rowHeight() + Pixels.dp(getContext(), 4);
        int dot = Pixels.dp(getContext(), 6);
        int gap = Pixels.dp(getContext(), 8);
        int count = pages();
        float startX = (getWidth() - (count * dot + (count - 1) * gap)) / 2f;
        for (int i = 0; i < count; i++) {
            block.setColor(i == page ? CRAIE : Hex.ACIER);
            float x = startX + i * (dot + gap);
            canvas.drawRect(x, dotsY, x + dot, dotsY + dot, block);
        }
        if (showFooter) canvas.drawText(count > 1 ? "swipe for more · tap to select" : "tap to select", getWidth() / 2f, dotsY + dot + small.getTextSize() * 1.8f, small);

        if (!dragging && settle != 0) {
            settle = Math.abs(settle) < Pixels.dp(getContext(), 2) ? 0 : settle * 0.55f;
            postInvalidateOnAnimation();
        }
    }

    private void drawPage(Canvas canvas, int p, float dx) {
        float r = radius();
        float col = columnWidth();
        float half = r * (float) Math.sqrt(3) / 2;
        int iconScale = Math.max(1, Pixels.scale(getContext(), Math.min(48, r * 0.9f / getResources().getDisplayMetrics().density)));
        int iconSize = Pixels.GRID * iconScale;
        int from = p * PER_PAGE;
        int to = Math.min(entries.size(), from + PER_PAGE);
        float gapStub = Pixels.dp(getContext(), 3);
        for (int i = from; i < to; i++) {
            Entry e = entries.get(i);
            int c = (i - from) % COLUMNS;
            int row = (i - from) / COLUMNS;
            float cx = dx + col * c + col / 2;
            float cy = gridTop() + row * rowHeight() + r;
            boolean on = e.index == selected;
            if (on) canvas.drawPath(Hex.outline(cx, cy, r), fill);
            canvas.drawPath(Hex.outline(cx, cy, r), stroke);
            // Liaisons vers les voisins de la ligne, qui ne se touchent pas
            boolean hasRight = c < COLUMNS - 1 && i + 1 < to;
            if (hasRight) canvas.drawLine(cx + half + gapStub, cy, cx + col / 2 - gapStub, cy, stroke);
            if (c > 0) canvas.drawLine(cx - col / 2 + gapStub, cy, cx - half - gapStub, cy, stroke);

            int left = Math.round(cx - iconSize / 2f);
            int top = Math.round(cy - iconSize / 2f);
            box.set(left, top, left + iconSize, top + iconSize);
            pixels.setColorFilter(on ? Pixels.ON_LIGHT : null);
            pixels.setAlpha(e.enabled ? 255 : 80);
            canvas.drawBitmap(Pixels.bitmap(getContext(), e.icon), null, box, pixels);
            pixels.setAlpha(255);
            if (e.favourite) {
                block.setColor(ALERTE);
                float vx = Hex.x(cx, r, 1);
                float vy = Hex.y(cy, r, 1);
                int t = Pixels.dp(getContext(), 3);
                canvas.drawRect(vx - t, vy - t, vx + t, vy + t, block);
            }

            String text = e.label.toUpperCase(Locale.ROOT);
            CharSequence fitted = TextUtils.ellipsize(text, label, col - Pixels.dp(getContext(), 6), TextUtils.TruncateAt.END);
            float width = label.measureText(fitted, 0, fitted.length());
            float slashWidth = Math.min(col - Pixels.dp(getContext(), 8), width + Pixels.dp(getContext(), 12));
            StringBuilder line = new StringBuilder();
            while (slash.measureText(line + "/") < slashWidth) line.append('/');
            float baseY = cy + r + Pixels.dp(getContext(), 14);
            canvas.drawText(line.toString(), cx - slash.measureText(line.toString()) / 2, baseY, slash);
            label.setColor(e.enabled ? CRAIE : BRUME);
            canvas.drawText(fitted, 0, fitted.length(), cx, baseY + label.getTextSize() * 1.05f, label);
        }
    }

    // --- Toucher ------------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                drag = 0;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getX() - downX;
                if (!dragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(event.getY() - downY)) {
                    dragging = true;
                    // Dans une page qui défile : le glissement horizontal est pour le menu
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) {
                    // Résistance aux bords
                    boolean edge = (dx > 0 && page == 0) || (dx < 0 && page == pages() - 1);
                    drag = edge ? dx * 0.3f : dx;
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    dragging = false;
                    float threshold = getWidth() * 0.18f;
                    if (drag < -threshold && page < pages() - 1) {
                        page++;
                        pageChanged();
                        settle = drag + getWidth();
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else if (drag > threshold && page > 0) {
                        page--;
                        pageChanged();
                        settle = drag - getWidth();
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    } else {
                        settle = drag;
                    }
                    drag = 0;
                    invalidate();
                } else {
                    pick(event.getX(), event.getY());
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                settle = drag;
                drag = 0;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void pick(float x, float y) {
        float col = columnWidth();
        int c = (int) (x / col);
        int row = (int) ((y - gridTop()) / rowHeight());
        if (c < 0 || c >= COLUMNS || row < 0 || row >= ROWS) return;
        int i = page * PER_PAGE + row * COLUMNS + c;
        if (i >= entries.size()) return;
        Entry e = entries.get(i);
        selected = e.index;
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        invalidate();
        if (listener != null) listener.onPick(e.index);
    }

    /** Va à une page (tests, accessibilité). */
    public void showPage(int p) {
        page = Math.max(0, Math.min(pages() - 1, p));
        settle = 0;
        pageChanged();
        invalidate();
    }
}
