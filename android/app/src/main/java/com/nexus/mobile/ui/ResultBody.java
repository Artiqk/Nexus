package com.nexus.mobile.ui;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import com.nexus.mobile.widget.Grid;

/**
 * Le corps d'une page de résultat (SMAP, DISCOVER) : un dessin posé sur le pavage, et dessous le
 * bloc de la liste. Le bloc peut se replier (fold) jusqu'à sa barre, en bas.
 */
final class ResultBody extends FrameLayout {

    private static final float SIDE_DP = 20;
    private static final float GAP_DP = 10;
    private static final float BOTTOM_DP = 12;

    private final View block;
    private final float reachDp;
    private final int folded;
    private float fold;

    /** reachDp : ce que le dessin prend de chaque côté de son centre. folded : la hauteur du bloc replié. */
    ResultBody(Context context, View drawing, View block, float reachDp, int folded) {
        super(context);
        this.block = block;
        this.reachDp = reachDp;
        this.folded = folded;
        addView(drawing, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(block);
    }

    /** 0 : la liste est ouverte ; 1 : repliée. */
    void setFold(float value) {
        fold = value;
        requestLayout();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        // La place du bloc dépend du centre de l'écran, connu seulement ici
        float reach = Ui.dp(getContext(), reachDp) * Grid.fit(this);
        int side = Ui.dp(getContext(), SIDE_DP);
        int bottom = getHeight() - Ui.dp(getContext(), BOTTOM_DP);
        float open = Grid.above(this, reach) + reach + Ui.dp(getContext(), GAP_DP);
        int top = Math.min(bottom, Math.round(open + fold * (bottom - folded - open)));
        block.measure(MeasureSpec.makeMeasureSpec(getWidth() - 2 * side, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY));
        block.layout(side, top, getWidth() - side, bottom);
    }
}
