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
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Menu des commandes : une page par catégorie, chaque icône dans un hexagone, trois par
 * ligne. Des traits courts partent des côtés vers les voisins sans les toucher. Le nom est
 * en capitales, sous une ligne discrète de « //// ». On glisse de côté pour changer de
 * catégorie ; si une page a trop de cases, elle défile de haut en bas. Un toucher
 * sélectionne seulement (l'hexagone se remplit de blanc), sans rien envoyer.
 *
 * Avec une hauteur imposée (mode simple), la page défile dans la vue ; sinon (dans une page
 * qui défile déjà, mode avancé) la vue prend la hauteur de la page affichée.
 */
public class HexMenuView extends View {

    /** Une case du menu. index = sa position dans la liste de l'écran. */
    public static final class Entry {
        final String label;
        final String icon;
        final int index;
        final boolean enabled;

        public Entry(String label, String icon, int index, boolean enabled) {
            this.label = label;
            this.icon = icon;
            this.index = index;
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
    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int SLASH = 0xFF3A4046;

    private final List<List<Entry>> pages = new ArrayList<>();
    private float[] scroll = new float[0];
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
    private VelocityTracker velocity;
    private int selected = -1;
    private int page;
    private float downX;
    private float downY;
    private float downScroll;
    private float drag;
    /** 0 : pas encore décidé, 1 : de côté (pages), 2 : de haut en bas (défilement). */
    private int gesture;
    private float settle;
    /** Saut direct vers une page lointaine (onglet) : on ne dessine pas les voisines. */
    private boolean jumping;
    private float fling;
    private String empty = "nothing here on this PC";
    /** Une page laissée vide, sans texte : une autre vue s'affiche par-dessus (SETTINGS). */
    private int blank = -1;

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
        small.setTextSize(Pixels.dp(context, 13));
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

    /** Le texte d'une page sans case. */
    public void setBlankPage(int p) {
        blank = p;
        invalidate();
    }

    public void setEmptyText(String value) {
        empty = value;
        invalidate();
    }

    private void pageChanged() {
        if (pageListener != null) pageListener.onPage(page, pages());
        // Sans hauteur imposée, la vue suit la hauteur de la page affichée
        requestLayout();
    }

    /**
     * Les pages (une liste de cases par catégorie). S'ouvre sur la page de la commande
     * sélectionnée, ou garde la page en cours si aucune ne l'est.
     */
    public void set(List<List<Entry>> list, int selectedIndex) {
        pages.clear();
        for (List<Entry> entries : list) pages.add(new ArrayList<>(entries));
        if (scroll.length != pages.size()) scroll = new float[pages.size()];
        selected = selectedIndex;
        for (int p = 0; p < pages.size(); p++) for (Entry e : pages.get(p)) if (e.index == selectedIndex) page = p;
        page = Math.max(0, Math.min(page, pages() - 1));
        drag = 0;
        settle = 0;
        clampScroll();
        pageChanged();
        invalidate();
    }

    public void setSelected(int index) {
        selected = index;
        invalidate();
    }

    public int pages() {
        return Math.max(1, pages.size());
    }

    public int page() {
        return page;
    }

    // --- Géométrie ----------------------------------------------------------------------

    private float columnWidth() {
        return getWidth() / (float) COLUMNS;
    }

    /** Rayon des hexagones : la colonne moins la place des traits de liaison. */
    private float radius(float width) {
        float byWidth = (width / COLUMNS - Pixels.dp(getContext(), 22)) / (float) Math.sqrt(3);
        return Math.min(byWidth, Pixels.dp(getContext(), 54));
    }

    private float radius() {
        return radius(getWidth());
    }

    private float rowHeight(float r) {
        return 2 * r + Pixels.dp(getContext(), 44);
    }

    private float gridTop() {
        return Pixels.dp(getContext(), 8);
    }

    private int rows(int p) {
        if (p < 0 || p >= pages.size()) return 0;
        return (pages.get(p).size() + COLUMNS - 1) / COLUMNS;
    }

    /** Hauteur du contenu d'une page, marges comprises. */
    private float contentHeight(int p, float width) {
        float r = radius(width);
        return gridTop() + Math.max(1, rows(p)) * rowHeight(r) + Pixels.dp(getContext(), 12);
    }

    private float maxScroll(int p) {
        return Math.max(0, contentHeight(p, getWidth()) - getHeight());
    }

    private void clampScroll() {
        for (int p = 0; p < scroll.length; p++) scroll[p] = Math.max(0, Math.min(scroll[p], getHeight() == 0 ? 0 : maxScroll(p)));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int wanted = (int) Math.ceil(contentHeight(page, width));
        setMeasuredDimension(width, MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(heightSpec) : wanted);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        clampScroll();
    }

    // --- Dessin ---------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        float offset = gesture == 1 ? drag : settle;
        drawPage(canvas, page, offset);
        if (!jumping) {
            if (offset < 0 && page + 1 < pages()) drawPage(canvas, page + 1, offset + getWidth());
            if (offset > 0 && page > 0) drawPage(canvas, page - 1, offset - getWidth());
        }

        // Défilement : une fine barre à droite quand la page dépasse
        float max = maxScroll(page);
        if (max > 0 && page < scroll.length) {
            float track = getHeight();
            float thumb = Math.max(Pixels.dp(getContext(), 24), track * track / (track + max));
            float y = (track - thumb) * scroll[page] / max;
            block.setColor(Hex.ACIER);
            int x = getWidth() - Pixels.dp(getContext(), 3);
            canvas.drawRect(x, y, getWidth(), y + thumb, block);
        }

        boolean again = false;
        if (gesture != 1 && settle != 0) {
            settle = Math.abs(settle) < Pixels.dp(getContext(), 2) ? 0 : settle * 0.55f;
            if (settle == 0) jumping = false;
            again = true;
        }
        if (gesture != 2 && fling != 0 && page < scroll.length) {
            float before = scroll[page];
            scroll[page] = Math.max(0, Math.min(max, scroll[page] + fling));
            fling = scroll[page] == before || Math.abs(fling) < 1 ? 0 : fling * 0.9f;
            again |= fling != 0;
        }
        if (again) postInvalidateOnAnimation();
    }

    private void drawPage(Canvas canvas, int p, float dx) {
        if (p < 0 || p >= pages.size()) return;
        List<Entry> entries = pages.get(p);
        float dy = p < scroll.length ? -scroll[p] : 0;
        if (entries.isEmpty()) {
            if (p == blank) return;
            canvas.drawText(empty, dx + getWidth() / 2f, gridTop() + Pixels.dp(getContext(), 60), small);
            return;
        }
        float r = radius();
        float col = columnWidth();
        float rowH = rowHeight(r);
        float half = r * (float) Math.sqrt(3) / 2;
        int iconScale = Math.max(1, Pixels.scale(getContext(), Math.min(48, r * 0.9f / getResources().getDisplayMetrics().density)));
        int iconSize = Pixels.GRID * iconScale;
        float gapStub = Pixels.dp(getContext(), 3);
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            int c = i % COLUMNS;
            int row = i / COLUMNS;
            float cx = dx + col * c + col / 2;
            float cy = dy + gridTop() + row * rowH + r;
            // Hors de la vue : rien à dessiner
            if (cy + rowH < 0 || cy - r > getHeight()) continue;
            boolean on = e.index == selected;
            if (on) canvas.drawPath(Hex.outline(cx, cy, r), fill);
            canvas.drawPath(Hex.outline(cx, cy, r), stroke);
            // Liaisons vers les voisins de la ligne, qui ne se touchent pas
            boolean hasRight = c < COLUMNS - 1 && i + 1 < entries.size();
            if (hasRight) canvas.drawLine(cx + half + gapStub, cy, cx + col / 2 - gapStub, cy, stroke);
            if (c > 0) canvas.drawLine(cx - col / 2 + gapStub, cy, cx - half - gapStub, cy, stroke);

            int left = Math.round(cx - iconSize / 2f);
            int top = Math.round(cy - iconSize / 2f);
            box.set(left, top, left + iconSize, top + iconSize);
            pixels.setColorFilter(on ? Pixels.ON_LIGHT : null);
            pixels.setAlpha(e.enabled ? 255 : 80);
            canvas.drawBitmap(Pixels.bitmap(getContext(), e.icon), null, box, pixels);
            pixels.setAlpha(255);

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
        if (velocity == null) velocity = VelocityTracker.obtain();
        velocity.addMovement(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                downScroll = page < scroll.length ? scroll[page] : 0;
                gesture = 0;
                drag = 0;
                fling = 0;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (gesture == 0 && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                    if (Math.abs(dx) > Math.abs(dy)) gesture = 1;
                    else if (maxScroll(page) > 0) gesture = 2;
                    // Dans une page qui défile : le glissement de côté est pour le menu
                    if (gesture == 1 && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    if (gesture == 2 && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (gesture == 1) {
                    // Résistance aux bords
                    boolean edge = (dx > 0 && page == 0) || (dx < 0 && page == pages() - 1);
                    drag = edge ? dx * 0.3f : dx;
                    invalidate();
                } else if (gesture == 2 && page < scroll.length) {
                    scroll[page] = Math.max(0, Math.min(maxScroll(page), downScroll - dy));
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (gesture == 1) {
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
                    jumping = false;
                    drag = 0;
                    invalidate();
                } else if (gesture == 2) {
                    velocity.computeCurrentVelocity(16);
                    fling = -velocity.getYVelocity();
                    invalidate();
                } else {
                    pick(event.getX(), event.getY());
                }
                gesture = 0;
                recycle();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (gesture == 1) settle = drag;
                gesture = 0;
                drag = 0;
                recycle();
                invalidate();
                return true;
            default:
                return true;
        }
    }

    private void recycle() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    private void pick(float x, float y) {
        if (page >= pages.size()) return;
        float col = columnWidth();
        float r = radius();
        int c = (int) (x / col);
        float inPage = y + (page < scroll.length ? scroll[page] : 0) - gridTop();
        if (inPage < 0) return;
        int row = (int) (inPage / rowHeight(r));
        if (c < 0 || c >= COLUMNS) return;
        int i = row * COLUMNS + c;
        List<Entry> entries = pages.get(page);
        if (i >= entries.size()) return;
        Entry e = entries.get(i);
        selected = e.index;
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        invalidate();
        if (listener != null) listener.onPick(e.index);
    }

    /** Va à une page, en glissant depuis le côté si animate (onglets, tests). */
    public void showPage(int p, boolean animate) {
        int target = Math.max(0, Math.min(pages() - 1, p));
        if (animate && target != page && !Pixels.calm(getContext())) {
            settle = (target > page ? 1 : -1) * getWidth() * 0.35f;
            jumping = true;
        } else {
            settle = 0;
            jumping = false;
        }
        page = target;
        fling = 0;
        pageChanged();
        invalidate();
    }

    public void showPage(int p) {
        showPage(p, false);
    }
}
