package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Roue de sélection, pensée pour le pouce.
 *
 * - Un grand aperçu en haut de l'écran montre ce qui est visé : on n'a pas besoin de voir
 *   sous son doigt.
 * - La roue s'ouvre un peu au-dessus du pouce. Le doigt la pilote à distance, mouvement
 *   pour mouvement : glisser vers le haut vise le haut de la roue.
 * - Près du centre : rien n'est visé (relâcher referme la roue).
 * - Sur l'anneau intérieur : la catégorie se choisit par la direction, comme une part de
 *   tarte, sans zone morte.
 * - Au-delà : la catégorie se verrouille et ses commandes s'ouvrent en arc dans la même
 *   direction, cinq au plus ; au-delà, une case « More » passe à la page suivante.
 * - La case visée grossit et ressort de l'anneau.
 *
 * Sans appui maintenu (bouton roue), elle s'ouvre au milieu et se pilote au toucher.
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

    public static final class Group {
        public final String label;
        public final String icon;
        public final List<Item> items = new ArrayList<>();

        public Group(String label, String icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    public interface Listener {
        void onPick(int index);

        void onClose();
    }

    private static final int CRAIE = 0xFFF1F3F4;
    private static final int BRUME = 0xFFA3ACB2;
    private static final int LIEN = 0xFF5B646B;

    /** Commandes par arc. Au-delà, la dernière case devient « More ». */
    private static final int PER_ARC = 5;
    /** Rester sur « More » tourne la page. */
    private static final long MORE_DWELL = 450;
    /** Ouverture et dépliage de l'arc, en marches : part du rayon à chaque image. */
    private static final float[] STEPS = {0.45f, 0.7f, 0.88f, 1f};
    private static final long STEP_MS = 34;
    /** Durée du flash de la commande choisie. */
    private static final long PICK_MS = 130;
    /** La case visée est dessinée à cette taille. */
    private static final float ZOOM = 2.2f;

    private final List<Group> groups = new ArrayList<>();
    private final Paint scrim = new Paint();
    private final Paint pixels = new Paint();
    private final Paint block = new Paint();
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Rect box = new Rect();
    private final boolean calm;
    private final Item more = new Item("More", "plus_circled", -1);
    private final Runnable turnPage = this::turnPage;
    private Listener listener;
    private int group = -1;
    private int page;
    /** La catégorie ne change plus tant que le doigt reste au-delà de l'anneau. */
    private boolean locked;
    private int hover = -1;
    private int selectedIndex = -1;
    private float cx;
    private float cy;
    /** Où le doigt s'est posé : ses déplacements depuis ce point pilotent la roue. */
    private float ox;
    private float oy;
    private float wantY;
    private boolean underFinger;
    private float inner;
    private float outer;
    private float band;
    private int scale;
    private int slot;
    private int previewScale;
    private long openedAt;
    private long groupAt;
    private long pickedAt;
    private int pickedIndex = -1;

    public WheelView(Context context, Typeface pixel, Typeface text) {
        super(context);
        calm = Pixels.calm(context);
        scrim.setColor(0xF5000000);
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
     * Ouvre la roue. underFinger : le doigt est posé en (x, y) et la pilote à distance ;
     * sinon elle s'ouvre au milieu et se pilote au toucher.
     */
    public void open(List<Group> list, int selected, float x, float y, boolean underFinger) {
        groups.clear();
        groups.addAll(list);
        selectedIndex = selected;
        group = -1;
        hover = -1;
        page = 0;
        locked = false;
        pickedIndex = -1;
        this.underFinger = underFinger;
        wantY = y;
        ox = x;
        oy = y;
        place();
        if (!underFinger) {
            ox = cx;
            oy = cy;
        }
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
        float room = Math.min(w, h);
        scale = Pixels.scale(getContext(), 34);
        slot = Pixels.GRID * scale + Pixels.dp(getContext(), 10);
        outer = room / 2f - slot / 2f - Pixels.dp(getContext(), 4);
        inner = outer * 0.5f;
        band = h * 0.3f;
        previewScale = Math.max(1, (int) (band * 0.5f / Pixels.GRID));
        place();
    }

    /** Un peu au-dessus du pouce, sans empiéter sur l'aperçu ni sortir de l'écran. */
    private void place() {
        if (getWidth() == 0) return;
        float lift = underFinger ? Pixels.dp(getContext(), 64) : 0;
        float top = band + outer + slot * 0.8f;
        float bottom = getHeight() - outer - slot * 0.6f;
        cx = getWidth() / 2f;
        cy = underFinger ? clamp(wantY - lift, top, bottom) : clamp((band + getHeight()) / 2f, top, bottom);
    }

    private static float clamp(float v, float min, float max) {
        return max < min ? (min + max) / 2 : Math.max(min, Math.min(max, v));
    }

    // --- Géométrie ----------------------------------------------------------------------

    private double groupAngle(int g) {
        return -Math.PI / 2 + 2 * Math.PI * g / Math.max(1, groups.size());
    }

    private int pages(int g) {
        int count = groups.get(g).items.size();
        return count <= PER_ARC ? 1 : (count + PER_ARC - 2) / (PER_ARC - 1);
    }

    /** Les cases de l'arc : la page courante, plus « More » s'il y a d'autres pages. */
    private List<Item> visible(int g) {
        List<Item> items = groups.get(g).items;
        if (items.size() <= PER_ARC) return items;
        int per = PER_ARC - 1;
        int from = Math.min(page * per, items.size());
        List<Item> shown = new ArrayList<>(items.subList(from, Math.min(items.size(), from + per)));
        shown.add(more);
        return shown;
    }

    private double itemStep(int g) {
        int count = visible(g).size();
        return Math.min(2 * Math.PI / Math.max(1, count), (slot * 1.15) / outer);
    }

    /** Les commandes en arc, centrées sur la direction de la catégorie. */
    private double itemAngle(int g, int i) {
        int count = visible(g).size();
        return groupAngle(g) + (i - (count - 1) / 2.0) * itemStep(g);
    }

    private float x(double angle, float radius) {
        return cx + (float) Math.cos(angle) * radius;
    }

    private float y(double angle, float radius) {
        return cy + (float) Math.sin(angle) * radius;
    }

    /** Écart entre deux angles, entre 0 et π. */
    private static double gap(double a, double b) {
        double d = Math.abs(a - b) % (2 * Math.PI);
        return d > Math.PI ? 2 * Math.PI - d : d;
    }

    /** Part de l'animation atteinte depuis start, en marches. */
    private float step(long start) {
        if (calm) return 1f;
        int frame = (int) ((SystemClock.uptimeMillis() - start) / STEP_MS);
        return frame >= STEPS.length ? 1f : STEPS[frame];
    }

    // --- Toucher ------------------------------------------------------------------------

    /** Reçoit aussi les mouvements du geste qui a ouvert la roue (appui maintenu). */
    public void track(MotionEvent event) {
        if (pickedIndex >= 0) return;
        // Le doigt pilote à distance : son déplacement depuis le point de départ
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
            // Au toucher (roue ouverte par le bouton, ou deuxième toucher) : pilotage direct
            ox = cx;
            oy = cy;
        }
        track(event);
        return true;
    }

    private void aim(float px, float py) {
        double distance = Math.hypot(px - cx, py - cy);
        double angle = Math.atan2(py - cy, px - cx);
        int newGroup = group;
        int newHover = -1;

        if (distance < inner * 0.4) {
            newGroup = -1;
            locked = false;
        } else if (distance < inner + slot * 0.6) {
            locked = false;
            newGroup = nearestGroup(angle);
        } else {
            if (!locked) {
                if (newGroup < 0) newGroup = nearestGroup(angle);
                locked = true;
            }
            if (newGroup != group) page = 0;
            newHover = nearestItem(newGroup, angle);
        }

        boolean changed = newGroup != group || newHover != hover;
        if (newGroup != group) {
            groupAt = SystemClock.uptimeMillis();
            page = 0;
        }
        group = newGroup;
        hover = newHover;
        if (changed) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            removeCallbacks(turnPage);
            if (onMore()) postDelayed(turnPage, MORE_DWELL);
            invalidate();
        }
    }

    private boolean onMore() {
        return group >= 0 && hover >= 0 && visible(group).get(hover) == more;
    }

    /** Page suivante de l'arc, en boucle. */
    private void turnPage() {
        if (group < 0) return;
        page = (page + 1) % pages(group);
        groupAt = SystemClock.uptimeMillis();
        hover = -1;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        invalidate();
    }

    private int nearestGroup(double angle) {
        int best = -1;
        double bestGap = Double.MAX_VALUE;
        for (int g = 0; g < groups.size(); g++) {
            double d = gap(angle, groupAngle(g));
            if (d < bestGap) {
                bestGap = d;
                best = g;
            }
        }
        return best;
    }

    /** La case la plus proche en direction, si le doigt n'est pas trop loin de l'arc. */
    private int nearestItem(int g, double angle) {
        int best = -1;
        double bestGap = Double.MAX_VALUE;
        List<Item> items = visible(g);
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
        if (group >= 0 && hover >= 0) {
            Item item = visible(group).get(hover);
            if (item == more) {
                turnPage();
                locked = true;
                return;
            }
            pick(item.index);
            return;
        }
        if (group < 0) {
            close();
            return;
        }
        // Sur une catégorie : une seule commande, on la prend ; sinon l'arc reste ouvert
        if (groups.get(group).items.size() == 1) {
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
        // Le bandeau d'aperçu est opaque : rien de l'écran ne transparaît sous le nom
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

        List<Item> arc = group >= 0 ? visible(group) : new ArrayList<Item>();
        if (group >= 0) {
            double a = groupAngle(group);
            dotted(canvas, cx, cy, x(a, ringIn), y(a, ringIn), dot, CRAIE);
            for (int i = 0; i < arc.size(); i++) {
                double b = itemAngle(group, i);
                dotted(canvas, x(a, ringIn), y(a, ringIn), x(b, ringOut), y(b, ringOut), dot, i == hover ? CRAIE : LIEN);
            }
        }

        // Les cases au repos d'abord, la case visée en dernier, par-dessus, agrandie
        for (int g = 0; g < groups.size(); g++) {
            if (g == group && hover < 0) continue;
            double a = groupAngle(g);
            icon(canvas, groups.get(g).icon, x(a, ringIn), y(a, ringIn), false, g == group, group >= 0 && locked && g != group, 1f);
        }
        for (int i = 0; i < arc.size(); i++) {
            if (i == hover) continue;
            double b = itemAngle(group, i);
            icon(canvas, arc.get(i).icon, x(b, ringOut), y(b, ringOut), false, arc.get(i).index == selectedIndex, false, 1f);
        }
        if (group >= 0 && hover < 0) {
            double a = groupAngle(group);
            float r = ringIn + slot * 0.35f;
            icon(canvas, groups.get(group).icon, x(a, r), y(a, r), true, false, false, 1.5f);
        } else if (group >= 0) {
            double b = itemAngle(group, hover);
            float r = ringOut + slot * 0.35f;
            boolean flash = pickedIndex < 0 || ((SystemClock.uptimeMillis() - pickedAt) / 40) % 2 == 0;
            icon(canvas, arc.get(hover).icon, x(b, r), y(b, r), flash, false, false, ZOOM);
        }

        // Mire au centre : relâcher ici referme la roue
        block.setColor(group < 0 ? CRAIE : LIEN);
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
        String iconName;
        String main;
        String sub;
        if (group < 0) {
            iconName = null;
            main = "";
            sub = "slide toward a category";
        } else if (hover >= 0) {
            Item item = visible(group).get(hover);
            iconName = item.icon;
            if (item == more) {
                main = "More";
                sub = groups.get(group).label + " · page " + (page + 1) + "/" + pages(group);
            } else {
                main = item.label;
                sub = groups.get(group).label;
            }
        } else {
            Group g = groups.get(group);
            iconName = g.icon;
            main = g.label;
            sub = g.items.size() == 1 ? "release for " + g.items.get(0).label : "keep going: " + g.items.size() + " commands";
            if (pages(group) > 1) sub += " · page " + (page + 1) + "/" + pages(group);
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

        // Ligne pointillée sous le bandeau
        block.setColor(LIEN);
        int y = Math.round(band / dot) * dot;
        for (int x = Pixels.dp(getContext(), 20); x < getWidth() - Pixels.dp(getContext(), 20); x += dot * 3) {
            canvas.drawRect(x, y, x + dot, y + dot, block);
        }
    }

    /**
     * Une case : inversée si visée, encadrée si c'est la commande actuelle, éteinte à
     * moitié si une autre catégorie est verrouillée. zoom agrandit la case visée.
     */
    private void icon(Canvas canvas, String name, float x, float y, boolean highlighted, boolean marked, boolean dim, float zoom) {
        int s = Math.max(1, Math.round(scale * zoom));
        int size = Pixels.GRID * s;
        int cell = size + Math.round((slot - Pixels.GRID * scale) * zoom);
        if (zoom > 1f) {
            // Une case agrandie reste entière à l'écran et sous le bandeau
            float half = cell / 2f;
            x = clamp(x, half, getWidth() - half);
            y = clamp(y, band + half, getHeight() - half);
        }
        int left = Math.round(x) - cell / 2;
        int top = Math.round(y) - cell / 2;
        if (highlighted) {
            block.setColor(CRAIE);
            canvas.drawRect(left, top, left + cell, top + cell, block);
        } else if (marked) {
            block.setColor(BRUME);
            int t = Math.max(2, scale / 2);
            canvas.drawRect(left, top, left + cell, top + t, block);
            canvas.drawRect(left, top + cell - t, left + cell, top + cell, block);
            canvas.drawRect(left, top, left + t, top + cell, block);
            canvas.drawRect(left + cell - t, top, left + cell, top + cell, block);
        }
        Bitmap bitmap = Pixels.bitmap(getContext(), name);
        int il = Math.round(x) - size / 2;
        int it = Math.round(y) - size / 2;
        box.set(il, it, il + size, it + size);
        pixels.setColorFilter(highlighted ? Pixels.ON_LIGHT : null);
        pixels.setAlpha(dim ? 90 : 255);
        canvas.drawBitmap(bitmap, null, box, pixels);
        pixels.setAlpha(255);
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
