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

    // Le geste en cours : aucun, changer de page (de côté), ou défiler la page (vertical)
    private static final int NO_GESTURE = 0;
    private static final int PAGING = 1;
    private static final int SCROLLING = 2;
    // Tailles, en dp
    private static final float LABEL_DP = 15;
    private static final float TAG_PAD_X_DP = 4;
    private static final float TAG_PAD_Y_DP = 2;
    private static final float TAG_BELOW_DP = 8;
    private static final float SMALL_DP = 13;
    private static final float BADGE_DP = 10;
    private static final float BADGE_PAD_DP = 2;
    /** DONE et FAILED, plus grands que HOLD : c'est une nouvelle. */
    private static final float MARK_DP = 13;
    private static final String DONE = "DONE";
    private static final String FAILED = "FAILED";
    /** Les accents des commandes quittées : « run » + le rang de leur carte. */
    private static final String RUN_SLOT = "run";
    /** La place des traits de liaison entre deux cases d'une ligne. */
    private static final float LINKS_DP = 22;
    private static final float MAX_RADIUS_DP = 54;
    /** Sous chaque case : la ligne de « / » et le nom. */
    private static final float LABEL_ROOM_DP = 44;
    private static final float GRID_TOP_DP = 8;
    private static final float GRID_BOTTOM_DP = 12;
    private static final float THUMB_MIN_DP = 24;
    private static final float THUMB_WIDTH_DP = 3;
    /** En deçà, le retour en place s'arrête net. */
    private static final float SETTLE_STOP_DP = 2;
    private static final float EMPTY_TOP_DP = 60;
    private static final float LINK_GAP_DP = 3;
    private static final float LABEL_SIDE_DP = 6;
    /** Une icône occupe au plus 90 % du rayon, et jamais plus de 48 dp. */
    static final float ICON_OF_RADIUS = 0.9f;
    static final float ICON_MAX_DP = 48;
    private static final int OPAQUE = 255;
    private static final int DISABLED_ALPHA = 80;
    /** Animation : toutes les 16 ms, le retour en place et l'élan perdent une part. */
    private static final float SETTLE_KEEP = 0.55f;
    private static final float FLING_KEEP = 0.9f;
    /** Résistance au bord : le glissement n'avance qu'à 30 %. */
    private static final float EDGE_RESISTANCE = 0.3f;
    /** Au-delà de cette part de la largeur, la page change. */
    private static final float PAGE_THRESHOLD = 0.18f;
    /** Un onglet touché : la page arrive de cette part de la largeur. */
    private static final float JUMP_FROM = 0.35f;
    /** La vitesse de l'élan, en pixels par image (16 ms). */
    private static final int VELOCITY_UNITS_MS = 16;

    /** Une case du menu. index = sa position dans la liste de l'écran. */
    public static final class Entry {
        String label;
        /** Le nom de la commande, que label reprend quand la minuterie s'arrête. */
        final String name;
        /** Minuterie en cours : l'hexagone en cyan, l'étiquette donne le temps restant. */
        boolean accent;
        final String icon;
        final int index;
        final boolean enabled;
        /** Petite étiquette au-dessus de l'hexagone (« HOLD »), ou null. */
        String badge;

        public Entry(String label, String icon, int index, boolean enabled) {
            this.label = label;
            this.name = label;
            this.icon = icon;
            this.index = index;
            this.enabled = enabled;
        }

        /** Fin pas encore vue : faux DONE (cyan), vrai FAILED (rouge) ; null, rien. */
        Boolean failed;

        public int index() {
            return index;
        }

        public void setBadge(String value) {
            badge = value;
        }
    }

    /** Une case telle qu'elle est à l'écran, coordonnées de la vue : d'où part HexTravel, et où il revient. */
    public static final class Cell {
        public float x;
        public float y;
        float r;
        int scale;
        String icon;
        boolean accent;
    }

    /** Les entrées en cyan, par usage (minuterie, blackout) : index et étiquette. */
    private final java.util.Map<String, Object[]> accents = new java.util.HashMap<>();

    /**
     * Un état en cours : l'entrée index prend label (le temps) et le cyan ; -1 ou null rend son
     * nom. Chaque usage (slot) a son entrée : la minuterie et le blackout peuvent tourner ensemble.
     */
    public void setAccent(String slot, int index, String label) {
        if (index < 0 || label == null) accents.remove(slot);
        else accents.put(slot, new Object[] {index, label});
        applyAccents();
    }

    /** Les commandes quittées : running (rang, temps écoulé) en cyan, over (rang, échec ou non) marquées. */
    public void setRuns(java.util.Map<Integer, String> running, java.util.Map<Integer, Boolean> over) {
        accents.keySet().removeIf(slot -> slot.startsWith(RUN_SLOT));
        for (java.util.Map.Entry<Integer, String> run : running.entrySet()) {
            accents.put(RUN_SLOT + run.getKey(), new Object[] {run.getKey(), run.getValue()});
        }
        for (List<Entry> page : pages) for (Entry e : page) e.failed = over.get(e.index);
        applyAccents();
    }

    private void applyAccents() {
        for (List<Entry> page : pages) {
            for (Entry e : page) {
                e.accent = false;
                e.label = e.name;
                for (Object[] a : accents.values()) {
                    if ((Integer) a[0] != e.index) continue;
                    e.accent = true;
                    e.label = (String) a[1];
                }
            }
        }
        invalidate();
    }

    public interface Listener {
        void onPick(int index);
    }

    public interface PageListener {
        void onPage(int page, int pages);
    }

    public static final int COLUMNS = 3;
    /** Voir setTopShift. */
    private float topShift;

    private final List<List<Entry>> pages = new ArrayList<>();
    private float[] scroll = new float[0];
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixels = new Paint();
    private final Paint block = new Paint();
    private final TextPaint label = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint badge = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private final int slop;
    private Listener listener;
    private PageListener pageListener;
    private VelocityTracker velocity;
    private int selected = -1;
    /** L'entrée dont la case voyage (HexTravel) : seule son étiquette est dessinée ici. */
    private int away = -1;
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
    /** L'heure de l'image précédente de l'animation ; 0 au repos. */
    private long lastFrame;
    private String empty = "nothing here on this PC";
    /** Une page laissée vide, sans texte : une autre vue s'affiche par-dessus (LOGS). */
    private int blank = -1;

    public HexMenuView(Context context, Typeface pixel, Typeface mono) {
        super(context);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Hex.line(context));
        stroke.setColor(Palette.ACIER);
        fill.setColor(Palette.CRAIE);
        pixels.setFilterBitmap(false);
        label.setTypeface(pixel);
        label.setColor(Palette.CRAIE);
        label.setTextAlign(Paint.Align.LEFT);
        label.setTextSize(Pixels.dp(context, LABEL_DP));
        small.setTypeface(mono);
        small.setColor(Palette.BRUME);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(Pixels.dp(context, SMALL_DP));
        badge.setTypeface(pixel);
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
        // La page de la commande en cours s'ouvre, mais sa case n'est pas remplie : seul le
        // toucher remplit une case, un instant (pick). Une case restée blanche ressemblait à un appui bloqué.
        selected = -1;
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

    public void setAway(int index) {
        away = index;
        invalidate();
    }

    /** La case de l'entrée index sur la page affichée, ou null si elle n'y est pas. */
    public Cell cell(int index) {
        if (page >= pages.size() || getWidth() == 0) return null;
        List<Entry> entries = pages.get(page);
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (e.index != index) continue;
            Cell cell = new Cell();
            cell.r = radius();
            cell.x = columnCenterX(i % COLUMNS);
            cell.y = firstRowCenterY() + i / COLUMNS * rowHeight(cell.r) - scroll[page];
            cell.scale = iconScale(cell.r);
            cell.icon = e.icon;
            cell.accent = e.accent;
            return cell;
        }
        return null;
    }

    public int pages() {
        return Math.max(1, pages.size());
    }

    public int page() {
        return page;
    }

    // --- Géométrie ----------------------------------------------------------------------

    /**
     * Une demi-case du fond (la moitié de sa largeur) quand l'écran le permet : les colonnes
     * de gauche et de droite tombent alors au centre des grands hexagones du fond.
     */
    private float columnWidth(float width) {
        return Math.min(width / COLUMNS, Hex.tile(getContext()) * Hex.HALF_WIDTH);
    }

    private float columnWidth() {
        return columnWidth(getWidth());
    }

    /** Rayon des hexagones : la colonne moins la place des traits de liaison. */
    private float radius(float width) {
        return cellRadius(getContext(), width);
    }

    /** Le rayon des cases du menu pour une vue de cette largeur (la carte des agents le reprend). */
    public static float cellRadius(Context context, float width) {
        float column = Math.min(width / COLUMNS, Hex.tile(context) * Hex.HALF_WIDTH);
        float byWidth = (column - Pixels.dp(context, LINKS_DP)) / (float) Math.sqrt(3);
        return Math.min(byWidth, Pixels.dp(context, MAX_RADIUS_DP));
    }

    private float radius() {
        return radius(getWidth());
    }

    /** Taille d'un pixel d'icône dans une case de rayon r. */
    private int iconScale(float r) {
        return Math.max(1, Pixels.scale(getContext(), Math.min(ICON_MAX_DP, r * ICON_OF_RADIUS / getResources().getDisplayMetrics().density)));
    }

    private float rowHeight(float r) {
        return 2 * r + Pixels.dp(getContext(), LABEL_ROOM_DP);
    }

    /** Les colonnes sont centrées dans la vue. */
    private float gridLeft() {
        return (getWidth() - COLUMNS * columnWidth()) / 2f;
    }

    /** Centre de la colonne c, dans la vue (le fond s'aligne dessus). */
    public float columnCenterX(int c) {
        return gridLeft() + columnWidth() * c + columnWidth() / 2;
    }

    /** Centre des hexagones de la première ligne, défilement à zéro. */
    public float firstRowCenterY() {
        return gridTop() + radius();
    }

    private float gridTop() {
        return Pixels.dp(getContext(), GRID_TOP_DP) + topShift;
    }

    /** Décalage vers le bas de la grille, pour que sa première ligne tombe sur le pavage fixe. */
    public void setTopShift(float value) {
        if (Math.abs(value - topShift) < 1) return;
        topShift = value;
        clampScroll();
        invalidate();
    }

    public float topShift() {
        return topShift;
    }

    private int rows(int p) {
        if (p < 0 || p >= pages.size()) return 0;
        return (pages.get(p).size() + COLUMNS - 1) / COLUMNS;
    }

    /** Hauteur du contenu d'une page, marges comprises. */
    private float contentHeight(int p, float width) {
        float r = radius(width);
        return gridTop() + Math.max(1, rows(p)) * rowHeight(r) + Pixels.dp(getContext(), GRID_BOTTOM_DP);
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
        float offset = gesture == PAGING ? drag : settle;
        drawPage(canvas, page, offset);
        if (!jumping) {
            if (offset < 0 && page + 1 < pages()) drawPage(canvas, page + 1, offset + getWidth());
            if (offset > 0 && page > 0) drawPage(canvas, page - 1, offset - getWidth());
        }

        // Défilement : une fine barre à droite quand la page dépasse
        float max = maxScroll(page);
        if (max > 0 && page < scroll.length) {
            float track = getHeight();
            float thumb = Math.max(Pixels.dp(getContext(), THUMB_MIN_DP), track * track / (track + max));
            float y = (track - thumb) * scroll[page] / max;
            block.setColor(Palette.ACIER);
            int x = getWidth() - Pixels.dp(getContext(), THUMB_WIDTH_DP);
            canvas.drawRect(x, y, getWidth(), y + thumb, block);
        }

        // Au temps écoulé, pas à l'image : même vitesse à 60 et à 120 Hz
        long now = getDrawingTime();
        float steps = lastFrame == 0 ? 1 : Math.max(1, now - lastFrame) / (float) Timing.FRAME_MS;
        boolean again = false;
        if (gesture != PAGING && settle != 0) {
            settle = Math.abs(settle) < Pixels.dp(getContext(), SETTLE_STOP_DP) ? 0 : settle * (float) Math.pow(SETTLE_KEEP, steps);
            if (settle == 0) jumping = false;
            again = true;
        }
        if (gesture != SCROLLING && fling != 0 && page < scroll.length) {
            float before = scroll[page];
            float keep = (float) Math.pow(FLING_KEEP, steps);
            scroll[page] = Math.max(0, Math.min(max, scroll[page] + fling * (1 - keep) / (1 - FLING_KEEP)));
            fling = scroll[page] == before || Math.abs(fling) < 1 ? 0 : fling * keep;
            again |= fling != 0;
        }
        lastFrame = again ? now : 0;
        if (again) postInvalidateOnAnimation();
    }

    private void drawPage(Canvas canvas, int p, float dx) {
        if (p < 0 || p >= pages.size()) return;
        List<Entry> entries = pages.get(p);
        float dy = p < scroll.length ? -scroll[p] : 0;
        if (entries.isEmpty()) {
            if (p == blank) return;
            canvas.drawText(empty, dx + getWidth() / 2f, gridTop() + Pixels.dp(getContext(), EMPTY_TOP_DP), small);
            return;
        }
        float r = radius();
        float col = columnWidth();
        float rowH = rowHeight(r);
        float half = r * (float) Math.sqrt(3) / 2;
        int iconSize = Pixels.GRID * iconScale(r);
        float gapStub = Pixels.dp(getContext(), LINK_GAP_DP);
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            int c = i % COLUMNS;
            int row = i / COLUMNS;
            float cx = dx + gridLeft() + col * c + col / 2;
            float cy = dy + gridTop() + row * rowH + r;
            // Hors de la vue : rien à dessiner
            if (cy + rowH < 0 || cy - r > getHeight()) continue;
            boolean gone = e.index == away;
            boolean on = e.index == selected && !gone;
            if (on) canvas.drawPath(Hex.outline(cx, cy, r), fill);
            if (gone) {
                // En voyage : la place reste vide
            } else if (e.accent && !on) {
                int was = stroke.getColor();
                stroke.setColor(Palette.CYAN);
                canvas.drawPath(Hex.outline(cx, cy, r), stroke);
                stroke.setColor(was);
            } else {
                canvas.drawPath(Hex.outline(cx, cy, r), stroke);
            }
            // Liaisons vers les voisins de la ligne, qui ne se touchent pas
            boolean hasRight = c < COLUMNS - 1 && i + 1 < entries.size();
            if (hasRight) canvas.drawLine(cx + half + gapStub, cy, cx + col / 2 - gapStub, cy, stroke);
            if (c > 0) canvas.drawLine(cx - col / 2 + gapStub, cy, cx - half - gapStub, cy, stroke);

            int left = Math.round(cx - iconSize / 2f);
            int top = Math.round(cy - iconSize / 2f);
            box.set(left, top, left + iconSize, top + iconSize);
            pixels.setColorFilter(on ? Pixels.ON_LIGHT : null);
            pixels.setAlpha(e.enabled ? OPAQUE : DISABLED_ALPHA);
            if (!gone) canvas.drawBitmap(Pixels.bitmap(getContext(), e.icon), null, box, pixels);
            pixels.setAlpha(OPAQUE);

            // L'étiquette « \\NAME » : noir sur blanc, aussi large que l'hexagone, texte à gauche
            float padX = Pixels.dp(getContext(), TAG_PAD_X_DP);
            float tagTop = cy + r + Pixels.dp(getContext(), TAG_BELOW_DP);
            float tagBottom = tagTop + label.getTextSize() + 2 * Pixels.dp(getContext(), TAG_PAD_Y_DP);
            float tagRight = Math.max(cx + half, cx - half + Math.min(label.measureText(e.label) + 2 * padX, col - Pixels.dp(getContext(), LABEL_SIDE_DP)));
            block.setColor(e.enabled ? Palette.CRAIE : Palette.BRUME);
            canvas.drawRect(cx - half, tagTop, tagRight, tagBottom, block);
            CharSequence fitted = TextUtils.ellipsize(e.label, label, tagRight - (cx - half) - 2 * padX, TextUtils.TruncateAt.END);
            label.setColor(Palette.NOIR);
            Paint.FontMetrics metrics = label.getFontMetrics();
            float baseline = (tagTop + tagBottom) / 2 - (metrics.ascent + metrics.descent) / 2;
            canvas.drawText(fitted, 0, fitted.length(), cx - half + padX, baseline, label);
            if (gone) continue;
            if (e.failed != null) drawBadge(canvas, e.failed ? FAILED : DONE, cx + half, cy - r, MARK_DP, e.failed ? Palette.ALERTE : Palette.CYAN, e.failed ? Palette.CRAIE : Palette.NOIR);
            else if (e.badge != null) drawBadge(canvas, e.badge, cx + half, cy - r, BADGE_DP, Palette.CRAIE, Palette.NOIR);
        }
    }

    /** Une étiquette (« HOLD », « DONE ») posée sur le sommet de l'hexagone, à droite. */
    private void drawBadge(Canvas canvas, String text, float right, float top, float size, int color, int ink) {
        badge.setTextSize(Pixels.dp(getContext(), size));
        badge.setColor(ink);
        float pad = Pixels.dp(getContext(), BADGE_PAD_DP);
        float w = badge.measureText(text) + 2 * pad;
        float h = badge.getTextSize() + 2 * pad;
        block.setColor(color);
        canvas.drawRect(right - w, top - h / 2, right, top + h / 2, block);
        Paint.FontMetrics metrics = badge.getFontMetrics();
        canvas.drawText(text, right - w + pad, top - (metrics.ascent + metrics.descent) / 2, badge);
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
                gesture = NO_GESTURE;
                drag = 0;
                fling = 0;
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (gesture == NO_GESTURE && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                    if (Math.abs(dx) > Math.abs(dy)) gesture = PAGING;
                    else if (maxScroll(page) > 0) gesture = SCROLLING;
                    // Dans une page qui défile : le glissement de côté est pour le menu
                    if (gesture == PAGING && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    if (gesture == SCROLLING && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (gesture == PAGING) {
                    // Résistance aux bords
                    boolean edge = (dx > 0 && page == 0) || (dx < 0 && page == pages() - 1);
                    drag = edge ? dx * EDGE_RESISTANCE : dx;
                    invalidate();
                } else if (gesture == SCROLLING && page < scroll.length) {
                    scroll[page] = Math.max(0, Math.min(maxScroll(page), downScroll - dy));
                    invalidate();
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (gesture == PAGING) {
                    float threshold = getWidth() * PAGE_THRESHOLD;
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
                } else if (gesture == SCROLLING) {
                    velocity.computeCurrentVelocity(VELOCITY_UNITS_MS);
                    fling = -velocity.getYVelocity();
                    invalidate();
                } else {
                    pick(event.getX(), event.getY());
                }
                gesture = NO_GESTURE;
                recycle();
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (gesture == PAGING) settle = drag;
                gesture = NO_GESTURE;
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
        float fromLeft = x - gridLeft();
        if (fromLeft < 0) return;
        int c = (int) (fromLeft / col);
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
            settle = (target > page ? 1 : -1) * getWidth() * JUMP_FROM;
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
