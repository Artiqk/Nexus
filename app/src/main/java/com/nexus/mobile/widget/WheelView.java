package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Roue de sélection plein écran, pensée pour le pouce.
 *
 * - Un grand aperçu en haut de l'écran montre ce qui est visé : inutile de voir sous le doigt.
 * - La roue occupe tout l'écran sous l'aperçu, avec de très grandes icônes. Le doigt la
 *   pilote à distance, mouvement pour mouvement, depuis l'endroit où il s'est posé.
 * - Premier anneau : les favoris (commandes les plus utilisées, choisies en relâchant),
 *   puis les catégories. S'il n'y a pas la place pour tout, une case « More » tourne la page.
 * - Au-delà de l'anneau : la catégorie visée se verrouille et ses commandes s'ouvrent en arc
 *   dans la même direction, quatre au plus, plus « More » s'il y en a d'autres.
 * - La case visée grossit et ressort ; chaque changement de case vibre.
 * - Relâcher au centre referme la roue.
 */
public class WheelView extends View {

    /** Une commande de la roue. index = sa position dans la liste de l'écran. */
    public static final class Item {
        public final String label;
        public final String icon;
        public final int index;

        public Item(String label, String icon, int index) {
            this.label = label;
            this.icon = icon;
            this.index = index;
        }
    }

    /** Une case du premier anneau : une catégorie, ou un favori (une seule commande). */
    public static final class Group {
        public final String label;
        public final String icon;
        public final boolean favourite;
        public final List<Item> items = new ArrayList<>();

        public Group(String label, String icon) {
            this(label, icon, false);
        }

        public Group(String label, String icon, boolean favourite) {
            this.label = label;
            this.icon = icon;
            this.favourite = favourite;
        }

        /** Un favori : relâcher dessus lance sa commande. */
        public static Group favourite(Item item) {
            Group group = new Group(item.label, item.icon, true);
            group.items.add(item);
            return group;
        }
    }

    public interface Listener {
        void onPick(int index);

        void onClose();
    }

    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int LIEN = 0xFF5B646B;
    private static final int ALERTE = 0xFFFF0000;

    /** Commandes par arc, « More » en plus s'il y en a d'autres. */
    private static final int PER_ARC = 4;
    /** Taille des icônes : ×4 au repos, ×6 sous le doigt (une icône fait 16 dp à ×1). */
    private static final float ICON_DP = 64;
    private static final float HOVER_DP = 96;
    /** Rester sur « More » tourne la page. */
    private static final long MORE_DWELL = 450;
    private static final float[] STEPS = {0.45f, 0.7f, 0.88f, 1f};
    private static final long STEP_MS = 34;
    private static final long PICK_MS = 130;

    private final List<Group> groups = new ArrayList<>();
    private final Paint scrim = new Paint();
    private final Paint pixels = new Paint();
    private final Paint block = new Paint();
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private final boolean calm;
    private final Group ringMore = new Group("More", "plus_circled");
    private final Item arcMore = new Item("More", "plus_circled", -1);
    private final Runnable turnPage = this::turnPage;
    private Listener listener;

    /** Case visée sur l'anneau (indice dans la page), -1 si aucune. */
    private int slot = -1;
    private int ringPage;
    /** Catégorie ouverte (indice dans groups), -1 si aucune. */
    private int group = -1;
    private int arcPage;
    /** La catégorie ne change plus tant que le doigt reste au-delà de l'anneau. */
    private boolean locked;
    private int hover = -1;
    private int selectedIndex = -1;
    private float cx;
    private float cy;
    private float ox;
    private float oy;
    private float inner;
    private float outer;
    private float band;
    private int scale;
    private int hoverScale;
    private int cell;
    private int ringCapacity = 8;
    private int previewScale;
    private long openedAt;
    private long groupAt;
    private long pickedAt;
    private int pickedIndex = -1;

    public WheelView(Context context, Typeface pixel, Typeface text) {
        super(context);
        calm = Pixels.calm(context);
        scrim.setColor(0xFF000000);
        pixels.setFilterBitmap(false);
        block.setAntiAlias(false);
        title.setTypeface(pixel);
        title.setColor(CRAIE);
        title.setTextAlign(Paint.Align.CENTER);
        title.setTextSize(Pixels.dp(context, 46));
        small.setTypeface(text);
        small.setColor(BRUME);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(Pixels.dp(context, 15));
        setVisibility(GONE);
        setClickable(true);
    }

    public void setListener(Listener value) {
        listener = value;
    }

    /**
     * Ouvre la roue. underFinger : le doigt est posé en (x, y) et la pilote à distance depuis
     * ce point ; sinon elle se pilote au toucher.
     */
    public void open(List<Group> list, int selected, float x, float y, boolean underFinger) {
        groups.clear();
        groups.addAll(list);
        selectedIndex = selected;
        slot = -1;
        group = -1;
        hover = -1;
        ringPage = 0;
        arcPage = 0;
        locked = false;
        pickedIndex = -1;
        ox = underFinger ? x : cx;
        oy = underFinger ? y : cy;
        openedAt = SystemClock.uptimeMillis();
        setVisibility(VISIBLE);
        invalidate();
    }

    public boolean isOpen() {
        return getVisibility() == VISIBLE && pickedIndex < 0;
    }

    public void close() {
        removeCallbacks(turnPage);
        setVisibility(GONE);
        if (listener != null) listener.onClose();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        Context c = getContext();
        band = h * 0.28f;
        scale = Pixels.scale(c, ICON_DP);
        hoverScale = Math.max(scale + 1, Pixels.scale(c, HOVER_DP));
        cell = Pixels.GRID * scale + Pixels.dp(c, 6);
        // Toute la place sous l'aperçu : le cercle le plus grand qui y tient
        cx = w / 2f;
        cy = band + (h - band) / 2f;
        outer = Math.min(w / 2f, (h - band) / 2f) - cell / 2f - Pixels.dp(c, 4);
        // L'anneau laisse juste la place d'une case avant les arcs
        inner = Math.max(cell * 1.1f, outer - cell * 1.08f);
        ringCapacity = Math.max(4, (int) (2 * Math.PI * inner / (cell * 1.04f)));
        previewScale = Math.max(1, (int) (band * 0.42f / Pixels.GRID));
    }

    // --- Pages ----------------------------------------------------------------------------

    private int ringPages() {
        int n = groups.size();
        return n <= ringCapacity ? 1 : (n + ringCapacity - 2) / (ringCapacity - 1);
    }

    /** Les cases de l'anneau sur la page courante, « More » compris. */
    private List<Group> ring() {
        if (groups.size() <= ringCapacity) return groups;
        int per = ringCapacity - 1;
        int from = Math.min(ringPage * per, groups.size());
        List<Group> shown = new ArrayList<>(groups.subList(from, Math.min(groups.size(), from + per)));
        shown.add(ringMore);
        return shown;
    }

    private int arcPages(int g) {
        int n = groups.get(g).items.size();
        return n <= PER_ARC + 1 ? 1 : (n + PER_ARC - 1) / PER_ARC;
    }

    /** Les commandes de l'arc : quatre (cinq s'il n'y en a pas plus), plus « More ». */
    private List<Item> arc(int g) {
        List<Item> items = groups.get(g).items;
        if (items.size() <= PER_ARC + 1) return items;
        int from = Math.min(arcPage * PER_ARC, items.size());
        List<Item> shown = new ArrayList<>(items.subList(from, Math.min(items.size(), from + PER_ARC)));
        shown.add(arcMore);
        return shown;
    }

    /** La catégorie ouverte a-t-elle un arc ? Un favori ou une catégorie d'une commande, non. */
    private boolean hasArc(int g) {
        return g >= 0 && !groups.get(g).favourite && groups.get(g).items.size() > 1;
    }

    // --- Géométrie ----------------------------------------------------------------------

    private double ringAngle(int i) {
        return -Math.PI / 2 + 2 * Math.PI * i / Math.max(1, ring().size());
    }

    private double itemStep(int g) {
        int count = arc(g).size();
        return Math.min(2 * Math.PI / Math.max(1, count), (cell * 1.08) / outer);
    }

    /** Les commandes en arc, centrées sur la direction de la catégorie. */
    private double itemAngle(int g, int i) {
        int count = arc(g).size();
        return ringAngle(slotOf(g)) + (i - (count - 1) / 2.0) * itemStep(g);
    }

    /** Position d'une catégorie sur la page courante de l'anneau. */
    private int slotOf(int g) {
        if (groups.size() <= ringCapacity) return g;
        return g - ringPage * (ringCapacity - 1);
    }

    private float x(double angle, float radius) {
        return cx + (float) Math.cos(angle) * radius;
    }

    private float y(double angle, float radius) {
        return cy + (float) Math.sin(angle) * radius;
    }

    private static double gap(double a, double b) {
        double d = Math.abs(a - b) % (2 * Math.PI);
        return d > Math.PI ? 2 * Math.PI - d : d;
    }

    private static float clamp(float v, float min, float max) {
        return max < min ? (min + max) / 2 : Math.max(min, Math.min(max, v));
    }

    private float step(long start) {
        if (calm) return 1f;
        int frame = (int) ((SystemClock.uptimeMillis() - start) / STEP_MS);
        return frame >= STEPS.length ? 1f : STEPS[frame];
    }

    // --- Toucher ------------------------------------------------------------------------

    /** Reçoit aussi les mouvements du geste qui a ouvert la roue (appui maintenu). */
    public void track(MotionEvent event) {
        if (pickedIndex >= 0) return;
        float px = event.getX() - ox + cx;
        float py = event.getY() - oy + cy;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_MOVE:
                aim(px, py);
                break;
            case MotionEvent.ACTION_UP:
                aim(px, py);
                release();
                break;
            case MotionEvent.ACTION_CANCEL:
                hover = -1;
                invalidate();
                break;
            default:
                break;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            // Au toucher : pilotage direct, le doigt est là où il vise
            ox = cx;
            oy = cy;
        }
        track(event);
        return true;
    }

    private void aim(float px, float py) {
        double distance = Math.hypot(px - cx, py - cy);
        double angle = Math.atan2(py - cy, px - cx);
        int newSlot = slot;
        int newGroup = group;
        int newHover = -1;

        if (distance < inner * 0.45) {
            newSlot = -1;
            newGroup = -1;
            locked = false;
        } else if (distance < inner + cell * 0.55) {
            locked = false;
            newSlot = nearestSlot(angle);
            newGroup = groupAt(newSlot);
        } else {
            if (!locked) {
                // Au-delà de l'anneau : la catégorie déjà visée se verrouille, même si le doigt
                // part en biais vers sa voisine. Sans arc (favori), on suit la direction.
                int candidateSlot = slot >= 0 ? slot : nearestSlot(angle);
                int candidate = groupAt(candidateSlot);
                if (hasArc(candidate)) {
                    newSlot = candidateSlot;
                    newGroup = candidate;
                    locked = true;
                } else {
                    newSlot = nearestSlot(angle);
                    newGroup = groupAt(newSlot);
                }
            }
            if (locked) newHover = nearestItem(newGroup, angle);
        }

        boolean changed = newSlot != slot || newGroup != group || newHover != hover;
        if (newGroup != group) {
            groupAt = SystemClock.uptimeMillis();
            arcPage = 0;
        }
        slot = newSlot;
        group = newGroup;
        hover = newHover;
        if (changed) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            removeCallbacks(turnPage);
            if (onMore()) postDelayed(turnPage, MORE_DWELL);
            invalidate();
        }
    }

    /** La catégorie d'une case de l'anneau, -1 pour « More » ou rien. */
    private int groupAt(int ringSlot) {
        if (ringSlot < 0) return -1;
        Group g = ring().get(ringSlot);
        return g == ringMore ? -1 : groups.indexOf(g);
    }

    private boolean onMore() {
        if (hover >= 0 && group >= 0) return arc(group).get(hover) == arcMore;
        return hover < 0 && slot >= 0 && ring().get(slot) == ringMore;
    }

    /** Page suivante de l'arc visé, ou de l'anneau, en boucle. */
    private void turnPage() {
        if (hover >= 0 && group >= 0) {
            arcPage = (arcPage + 1) % arcPages(group);
            groupAt = SystemClock.uptimeMillis();
            hover = -1;
        } else if (slot >= 0) {
            ringPage = (ringPage + 1) % ringPages();
            openedAt = SystemClock.uptimeMillis();
            slot = -1;
            group = -1;
        } else {
            return;
        }
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        invalidate();
    }

    private int nearestSlot(double angle) {
        int best = -1;
        double bestGap = Double.MAX_VALUE;
        int count = ring().size();
        for (int i = 0; i < count; i++) {
            double d = gap(angle, ringAngle(i));
            if (d < bestGap) {
                bestGap = d;
                best = i;
            }
        }
        return best;
    }

    private int nearestItem(int g, double angle) {
        int best = -1;
        double bestGap = Double.MAX_VALUE;
        List<Item> items = arc(g);
        for (int i = 0; i < items.size(); i++) {
            double d = gap(angle, itemAngle(g, i));
            if (d < bestGap) {
                bestGap = d;
                best = i;
            }
        }
        return bestGap <= itemStep(g) * 0.5 + 0.35 ? best : -1;
    }

    private void release() {
        removeCallbacks(turnPage);
        if (onMore()) {
            turnPage();
            locked = group >= 0;
            return;
        }
        if (group >= 0 && hover >= 0) {
            pick(arc(group).get(hover).index);
            return;
        }
        if (group < 0) {
            close();
            return;
        }
        // Sur un favori ou une catégorie d'une commande : on la prend ; sinon l'arc reste ouvert
        if (!hasArc(group)) {
            pick(groups.get(group).items.get(0).index);
            return;
        }
        locked = true;
    }

    private void pick(final int index) {
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        pickedIndex = index;
        pickedAt = SystemClock.uptimeMillis();
        invalidate();
        postDelayed(() -> {
            setVisibility(GONE);
            pickedIndex = -1;
            if (listener != null) listener.onPick(index);
        }, calm ? 0 : PICK_MS);
    }

    // --- Dessin ---------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawRect(0, 0, getWidth(), getHeight(), scrim);
        block.setColor(0xFF000000);
        canvas.drawRect(0, 0, getWidth(), band, block);
        if (groups.isEmpty()) return;
        int dot = Math.max(2, scale / 2);
        float open = step(openedAt);
        float ringIn = inner * open;
        float unfold = step(groupAt);
        float ringOut = ringIn + (outer - inner) * open * unfold;
        boolean again = open < 1f || unfold < 1f || pickedIndex >= 0;

        preview(canvas, dot);

        List<Group> ring = ring();
        boolean arcOpen = locked && hasArc(group);
        List<Item> arc = arcOpen ? arc(group) : new ArrayList<Item>();
        if (slot >= 0) {
            double a = ringAngle(slot);
            dotted(canvas, cx, cy, x(a, ringIn), y(a, ringIn), dot, CRAIE);
            for (int i = 0; i < arc.size(); i++) {
                double b = itemAngle(group, i);
                dotted(canvas, x(a, ringIn), y(a, ringIn), x(b, ringOut), y(b, ringOut), dot, i == hover ? CRAIE : LIEN);
            }
        }

        // Au repos d'abord, la case visée en dernier, par-dessus et agrandie
        for (int i = 0; i < ring.size(); i++) {
            if (i == slot && hover < 0) continue;
            Group g = ring.get(i);
            double a = ringAngle(i);
            boolean current = g.items.size() == 1 && g.items.get(0).index == selectedIndex;
            icon(canvas, g.icon, x(a, ringIn), y(a, ringIn), false, current || i == slot, arcOpen && i != slot, false, g.favourite);
        }
        for (int i = 0; i < arc.size(); i++) {
            if (i == hover) continue;
            double b = itemAngle(group, i);
            icon(canvas, arc.get(i).icon, x(b, ringOut), y(b, ringOut), false, arc.get(i).index == selectedIndex, false, false, false);
        }
        if (slot >= 0 && hover < 0) {
            double a = ringAngle(slot);
            float r = ringIn + cell * 0.25f;
            icon(canvas, ring.get(slot).icon, x(a, r), y(a, r), true, false, false, true, ring.get(slot).favourite);
        } else if (hover >= 0) {
            double b = itemAngle(group, hover);
            float r = ringOut + cell * 0.3f;
            boolean flash = pickedIndex < 0 || ((SystemClock.uptimeMillis() - pickedAt) / 40) % 2 == 0;
            icon(canvas, arc.get(hover).icon, x(b, r), y(b, r), flash, false, false, true, false);
        }

        // Mire au centre : relâcher ici referme la roue
        block.setColor(slot < 0 ? CRAIE : LIEN);
        int arm = dot * 3;
        int mx = Math.round(cx / dot) * dot;
        int my = Math.round(cy / dot) * dot;
        canvas.drawRect(mx - arm, my, mx - dot, my + dot, block);
        canvas.drawRect(mx + 2 * dot, my, mx + arm + dot, my + dot, block);
        canvas.drawRect(mx, my - arm, mx + dot, my - dot, block);
        canvas.drawRect(mx, my + 2 * dot, mx + dot, my + arm + dot, block);

        if (again) postInvalidateOnAnimation();
    }

    /** Le bandeau du haut : très grande icône et nom de ce qui est visé. */
    private void preview(Canvas canvas, int dot) {
        String iconName = null;
        String main = "";
        String sub;
        if (slot < 0) {
            sub = ringPages() > 1 ? "slide toward a command · page " + (ringPage + 1) + "/" + ringPages() : "slide toward a command";
        } else if (hover >= 0) {
            Item item = arc(group).get(hover);
            iconName = item.icon;
            main = item.label;
            sub = item == arcMore
                    ? groups.get(group).label + " · page " + (arcPage + 1) + "/" + arcPages(group)
                    : groups.get(group).label;
        } else {
            Group g = ring().get(slot);
            iconName = g.icon;
            main = g.label;
            if (g == ringMore) sub = "page " + (ringPage + 1) + "/" + ringPages();
            else if (g.favourite) sub = "favourite · release to run";
            else if (g.items.size() == 1) sub = "release for " + g.items.get(0).label;
            else sub = "keep going: " + g.items.size() + " commands";
        }

        float textBlock = title.getTextSize() * 1.1f + small.getTextSize() * 1.8f;
        int size = Pixels.GRID * previewScale;
        float top = Math.max(Pixels.dp(getContext(), 12), (band - size - textBlock) / 2f);
        if (iconName != null) {
            int left = Math.round(cx) - size / 2;
            box.set(left, Math.round(top), left + size, Math.round(top) + size);
            pixels.setColorFilter(null);
            canvas.drawBitmap(Pixels.bitmap(getContext(), iconName), null, box, pixels);
        }
        float base = top + size + title.getTextSize();
        float max = getWidth() - Pixels.dp(getContext(), 32);
        CharSequence fitted = TextUtils.ellipsize(main, title, max, TextUtils.TruncateAt.END);
        canvas.drawText(fitted, 0, fitted.length(), cx, base, title);
        CharSequence fittedSub = TextUtils.ellipsize(sub, small, max, TextUtils.TruncateAt.END);
        canvas.drawText(fittedSub, 0, fittedSub.length(), cx, base + small.getTextSize() * 1.6f, small);

        block.setColor(LIEN);
        int y = Math.round(band / dot) * dot;
        for (int x = Pixels.dp(getContext(), 20); x < getWidth() - Pixels.dp(getContext(), 20); x += dot * 3) {
            canvas.drawRect(x, y, x + dot, y + dot, block);
        }
    }

    /**
     * Une case : inversée si visée, encadrée si c'est la commande actuelle, éteinte à moitié
     * pendant qu'un arc est ouvert, agrandie sous le doigt. Un favori porte une marque rouge.
     */
    private void icon(Canvas canvas, String name, float x, float y, boolean highlighted, boolean marked,
                      boolean dim, boolean big, boolean favourite) {
        int s = big ? hoverScale : scale;
        int size = Pixels.GRID * s;
        int side = size + (cell - Pixels.GRID * scale) * s / scale;
        if (big) {
            // Une case agrandie reste entière à l'écran et sous le bandeau
            float half = side / 2f;
            x = clamp(x, half, getWidth() - half);
            y = clamp(y, band + half, getHeight() - half);
        }
        int left = Math.round(x) - side / 2;
        int top = Math.round(y) - side / 2;
        int t = Math.max(2, s / 2);
        if (highlighted) {
            block.setColor(CRAIE);
            canvas.drawRect(left, top, left + side, top + side, block);
        } else if (marked) {
            block.setColor(BRUME);
            canvas.drawRect(left, top, left + side, top + t, block);
            canvas.drawRect(left, top + side - t, left + side, top + side, block);
            canvas.drawRect(left, top, left + t, top + side, block);
            canvas.drawRect(left + side - t, top, left + side, top + side, block);
        }
        int il = Math.round(x) - size / 2;
        int it = Math.round(y) - size / 2;
        box.set(il, it, il + size, it + size);
        pixels.setColorFilter(highlighted ? Pixels.ON_LIGHT : null);
        pixels.setAlpha(dim ? 45 : 255);
        canvas.drawBitmap(Pixels.bitmap(getContext(), name), null, box, pixels);
        pixels.setAlpha(255);
        if (favourite) {
            // Coin rouge en escalier : la marque des favoris
            block.setColor(ALERTE);
            block.setAlpha(dim ? 45 : 255);
            canvas.drawRect(left + side - 3 * t, top, left + side, top + t, block);
            canvas.drawRect(left + side - t, top, left + side, top + 3 * t, block);
            canvas.drawRect(left + side - 2 * t, top + t, left + side - t, top + 2 * t, block);
            block.setAlpha(255);
        }
    }

    private void dotted(Canvas canvas, float x0, float y0, float x1, float y1, int dot, int color) {
        block.setColor(color);
        float length = (float) Math.hypot(x1 - x0, y1 - y0);
        int steps = (int) (length / (dot * 3));
        for (int i = 1; i < steps; i++) {
            float t = i / (float) steps;
            int px = Math.round((x0 + (x1 - x0) * t) / dot) * dot;
            int py = Math.round((y0 + (y1 - y0) * t) / dot) * dot;
            canvas.drawRect(px, py, px + dot, py + dot, block);
        }
    }
}
