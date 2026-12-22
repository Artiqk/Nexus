package com.nexus.mobile.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import com.nexus.mobile.ui.Haptics;

/**
 * La graisse des titres, de 100 à 700 ou 900 selon la police, par pas de 100 : un bloc par pas, blanc jusqu'au choix.
 * On glisse de côté ou on touche un bloc. Un geste vertical reste au volet, qui défile.
 */
public class WeightBar extends View {

    public interface Listener {
        /** Pendant le geste : la graisse sous le doigt. */
        void onDrag(int weight);

        /** Doigt levé sur une autre graisse que celle du départ. */
        void onPick(int weight);
    }

    private static final int STEP = 100;
    private static final float GAP_DP = 3;
    private static final float BLOCK_DP = 20;
    /** Une cible de toucher confortable autour des blocs. */
    private static final float TOUCH_DP = 44;

    private final Paint paint = new Paint();
    private final int slop;
    private final int blocks;
    private final Listener listener;
    private int weight;
    /** Graisse au début du geste, pour y revenir s'il est annulé. */
    private int before;
    private float downX;
    private boolean dragging;

    public WeightBar(Context context, int initial, int max, Listener listener) {
        super(context);
        slop = ViewConfiguration.get(context).getScaledTouchSlop();
        this.listener = listener;
        blocks = max / STEP;
        weight = initial;
        setClickable(true);
        describe();
    }

    private void describe() {
        setContentDescription("Title weight " + weight + ", drag to change");
    }

    private void set(int value) {
        if (value == weight) return;
        weight = value;
        describe();
        invalidate();
        listener.onDrag(weight);
    }

    private int at(float x) {
        int block = (int) (x * blocks / getWidth());
        return STEP * (1 + Math.max(0, Math.min(blocks - 1, block)));
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Pixels.dp(getContext(), TOUCH_DP));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float gap = Pixels.dp(getContext(), GAP_DP);
        float height = Pixels.dp(getContext(), BLOCK_DP);
        float width = (getWidth() - gap * (blocks - 1)) / blocks;
        float top = (getHeight() - height) / 2f;
        for (int i = 0; i < blocks; i++) {
            paint.setColor((i + 1) * STEP <= weight ? Palette.CRAIE : Palette.ACIER);
            float x = i * (width + gap);
            canvas.drawRect(x, top, x + width, top + height, paint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                before = weight;
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(event.getX() - downX) > slop) {
                    dragging = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (dragging) move(event.getX());
                return true;
            case MotionEvent.ACTION_UP:
                move(event.getX());
                if (weight != before) listener.onPick(weight);
                return true;
            case MotionEvent.ACTION_CANCEL:
                set(before);
                return true;
            default:
                return true;
        }
    }

    private void move(float x) {
        int next = at(x);
        if (next != weight) Haptics.tick(this);
        set(next);
    }
}
