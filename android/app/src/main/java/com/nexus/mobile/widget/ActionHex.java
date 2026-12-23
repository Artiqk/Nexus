package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.EnumSet;
import java.util.Set;

/**
 * L'hexagone d'actions de FILES, grand comme une case du fond : OPEN en haut, TRANSFER en bas
 * (deux losanges), RENAME à gauche, DELETE à droite (deux triangles). Une icône par partie ;
 * une partie qui ne peut pas servir est grise. Il grandit depuis son centre, et se remplit de
 * rouge, un triangle après l'autre depuis la corbeille, pendant le maintien de DELETE.
 */
public class ActionHex extends View {

    /** Une partie : son icône, ses sommets autour du centre, la place de l'icône en part du rayon. */
    public enum Part {
        OPEN("page", 48, "Open", 0, -0.5f, 5, 0, 1),
        DELETE("trash", 48, "Delete", 0.577f, 0, 1, 2),
        // Les flèches n'occupent que la moitié de leur grille : un cran plus grandes que les autres
        TRANSFER("transfer", 64, "Transfer to the phone", 0, 0.5f, 2, 3, 4),
        RENAME("rename", 48, "Rename", -0.577f, 0, 4, 5);

        final String icon;
        final float iconDp;
        final String label;
        final float x;
        final float y;
        final int[] corners;

        Part(String icon, float iconDp, String label, float x, float y, int... corners) {
            this.icon = icon;
            this.iconDp = iconDp;
            this.label = label;
            this.x = x;
            this.y = y;
            this.corners = corners;
        }
    }

    /** Les gestes : un toucher sur une partie, ou l'appui maintenu sur DELETE. */
    public interface Listener {
        void onTap(Part part);

        void onHoldStart();

        /** Le doigt est parti ou a glissé hors de la corbeille. */
        void onHoldEnd();
    }

    private static final float COUNT_DP = 25;
    private static final float GAP_DP = 4;
    private static final float LINE_DP = 2;
    /** Le nombre de fichiers : à droite des flèches, et en haut à droite de la corbeille. */
    private static final float COUNT_TRANSFER_X_DP = 38;
    private static final float COUNT_DELETE_X_DP = 107;
    private static final float COUNT_DELETE_Y_DP = -29;
    /** Le premier triangle du remplissage : celui de la corbeille. */
    private static final int HOLD_FROM = 1;
    /** Les actions d'accessibilité maison doivent avoir un identifiant hors de la plage d'Android. */
    private static final int ACCESS_BASE = 0x7E000000;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gap = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint icon = new Paint();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect target = new Rect();
    private final float r;
    private final Listener listener;
    private final Set<Part> ready = EnumSet.noneOf(Part.class);
    private int count;
    private Part busy;
    /** Le maintien de DELETE, de 0 à 1, ou -1. */
    private float hold = -1;
    /** L'ouverture, de 0 à 1, et l'opacité des icônes. */
    private float open;
    private float icons;
    private Part pressed;

    public ActionHex(Context context, Typeface pixel, Listener listener) {
        super(context);
        this.listener = listener;
        r = Hex.tile(context);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Pixels.dp(context, LINE_DP));
        gap.setStyle(Paint.Style.STROKE);
        gap.setStrokeWidth(Pixels.dp(context, GAP_DP));
        gap.setColor(Palette.NOIR);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(Hex.mainLine(context));
        edge.setColor(Palette.TRAIT);
        icon.setFilterBitmap(false);
        text.setTypeface(pixel);
        text.setTextSize(Pixels.dp(context, COUNT_DP));
        setContentDescription("File actions");
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    /** Les parties qui peuvent servir (les autres sont grises) et le nombre de fichiers cochés, écrit sur TRANSFER et DELETE (0 : rien). */
    public void set(Set<Part> usable, int files) {
        ready.clear();
        ready.addAll(usable);
        count = files;
        busy = null;
        hold = -1;
        invalidate();
    }

    /** Pendant une action : sa partie n'est plus que tracée, les autres sont grises. */
    public void setBusy(Part part) {
        busy = part;
        invalidate();
    }

    public void setHold(float value) {
        hold = value;
        invalidate();
    }

    /** L'ouverture : la taille (0 à 1) et l'opacité des icônes (0 à 1). */
    public void setOpen(float size, float iconAlpha) {
        open = size;
        icons = iconAlpha;
        setVisibility(size > 0 ? VISIBLE : INVISIBLE);
        invalidate();
    }

    public float radius() {
        return r;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        // Le trait du maintien déborde d'une demi-épaisseur
        int spare = Math.round(edge.getStrokeWidth());
        setMeasuredDimension(Math.round(2 * r * Hex.HALF_WIDTH) + spare, Math.round(2 * r) + spare);
    }

    /** La partie sous le doigt, ou null hors de l'hexagone. */
    private Part at(float x, float y) {
        float dx = x - getWidth() / 2f;
        float dy = y - getHeight() / 2f;
        if (Math.abs(dx) > r * Hex.HALF_WIDTH || Math.abs(dy) > r - Math.abs(dx) * Hex.SLOPE) return null;
        // Les deux diagonales à ±30° séparent les quatre parties
        if (Math.abs(dy) < Math.abs(dx) * Hex.SLOPE) return dx > 0 ? Part.DELETE : Part.RENAME;
        return dy < 0 ? Part.OPEN : Part.TRANSFER;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        Part under = at(event.getX(), event.getY());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (under == null || open < 1) return false;
                pressed = under;
                if (holds(under)) listener.onHoldStart();
                return true;
            case MotionEvent.ACTION_MOVE:
                // Sortir de la partie vaut annulation, y revenir ne reprend pas
                if (pressed != null && under != pressed) release();
                return true;
            case MotionEvent.ACTION_UP:
                Part done = pressed;
                release();
                if (done != null && !holds(done)) {
                    playSoundEffect(android.view.SoundEffectConstants.CLICK);
                    listener.onTap(done);
                }
                return true;
            default:
                release();
                return true;
        }
    }

    private boolean holds(Part part) {
        return part == Part.DELETE && ready.contains(part);
    }

    private void release() {
        Part was = pressed;
        pressed = null;
        if (was != null && holds(was)) listener.onHoldEnd();
    }

    /** TalkBack : les quatre parties dans le menu des actions ; DELETE y reste à maintenir au doigt. */
    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        for (Part part : ready) {
            if (part != Part.DELETE) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(ACCESS_BASE + part.ordinal(), part.label));
        }
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        for (Part part : ready) {
            if (part != Part.DELETE && action == ACCESS_BASE + part.ordinal()) {
                listener.onTap(part);
                return true;
            }
        }
        return super.performAccessibilityAction(action, arguments);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (open <= 0) return;
        float cx = getWidth() / 2f;
        float cy = getHeight() / 2f;
        float size = r * open;
        fill.setColor(Palette.NOIR);
        canvas.drawPath(Hex.outline(cx, cy, size), fill);
        if (hold >= 0) {
            fill.setColor(Palette.ALERTE);
            // Le premier triangle dès l'appui, le dernier avant la fin : tous se voient
            int parts = Math.min(Hex.SIDES, 1 + (int) (hold * Hex.SIDES));
            for (int k = 0; k < parts; k++) {
                Path slice = Hex.slice(cx, cy, size, (HOLD_FROM + k) % Hex.SIDES);
                canvas.drawPath(slice, fill);
                canvas.drawPath(slice, gap);
            }
            canvas.drawPath(Hex.outline(cx, cy, size), edge);
            drawIcon(canvas, Part.DELETE, cx, cy, Palette.CRAIE);
            return;
        }
        for (Part part : Part.values()) {
            Path shape = shape(part, cx, cy, size);
            boolean on = busy == null && ready.contains(part);
            int tone = !on ? Palette.ACIER : part == Part.DELETE ? Palette.ALERTE : Palette.CRAIE;
            fill.setColor(part == busy ? Palette.NOIR : tone);
            canvas.drawPath(shape, fill);
            if (part == busy) {
                line.setColor(Palette.CRAIE);
                line.setStrokeWidth(gap.getStrokeWidth() + 2 * Pixels.dp(getContext(), LINE_DP));
                canvas.save();
                canvas.clipPath(shape);
                canvas.drawPath(shape, line);
                canvas.restore();
            }
            canvas.drawPath(shape, gap);
            drawIcon(canvas, part, cx, cy, part == busy ? Palette.CRAIE : !on ? Palette.CATEGORIE : part == Part.DELETE ? Palette.CRAIE : Palette.NOIR);
        }
    }

    private static Path shape(Part part, float cx, float cy, float size) {
        Path path = new Path();
        path.moveTo(cx, cy);
        for (int k : part.corners) path.lineTo(Hex.x(cx, size, k), Hex.y(cy, size, k));
        path.close();
        return path;
    }

    /** L'icône au centre de sa partie, agrandie d'un multiple entier, puis le nombre de fichiers. */
    private void drawIcon(Canvas canvas, Part part, float cx, float cy, int color) {
        if (icons <= 0) return;
        int alpha = Math.round(255 * icons);
        Bitmap glyph = Pixels.bitmap(getContext(), part.icon);
        int side = Pixels.GRID * Pixels.scale(getContext(), part.iconDp);
        int left = Math.round(cx + part.x * r - side / 2f);
        int top = Math.round(cy + part.y * r - side / 2f);
        target.set(left, top, left + side, top + side);
        icon.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
        icon.setAlpha(alpha);
        canvas.drawBitmap(glyph, null, target, icon);
        if (count < 1) return;
        text.setColor(color);
        text.setAlpha(alpha);
        if (part == Part.TRANSFER) {
            text.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(String.valueOf(count), cx + dp(COUNT_TRANSFER_X_DP), cy + r / 2 - (text.ascent() + text.descent()) / 2, text);
        } else if (part == Part.DELETE) {
            text.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(String.valueOf(count), cx + dp(COUNT_DELETE_X_DP), cy + dp(COUNT_DELETE_Y_DP), text);
        }
    }

    private float dp(float value) {
        return Pixels.dp(getContext(), value);
    }
}
