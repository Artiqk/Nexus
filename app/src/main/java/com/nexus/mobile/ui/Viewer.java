package com.nexus.mobile.ui;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.ZoomImageView;

/**
 * Une image en plein écran, par-dessus la page : pincer ou toucher deux fois pour agrandir,
 * « Save » pour l'enregistrer sur le téléphone (une capture ; une image ouverte par FILES
 * n'a pas ce bouton), retour (ou « Close ») pour fermer.
 */
final class Viewer {

    private final NexusActivity activity;
    private final FrameLayout parent;
    private final FrameLayout layer;
    private static final float PAD_DP = 16;
    private static final float BAR_PAD_DP = 10;
    private static final float CLOSE_GAP_DP = 14;
    private static final float HINT_BOTTOM_DP = 18;

    private final ZoomImageView image;
    private final TextView title;
    private final TextView save;
    private Bitmap bitmap;
    private String mime;

    Viewer(NexusActivity activity, FrameLayout parent) {
        this.activity = activity;
        this.parent = parent;
        layer = new FrameLayout(activity);
        layer.setBackgroundColor(Palette.NOIR);
        layer.setClickable(true);
        image = new ZoomImageView(activity);
        layer.addView(image, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // En haut : le titre, puis Save et Close
        LinearLayout top = Ui.row(activity);
        top.setBackgroundColor(Palette.VOILE);
        int pad = Ui.dp(activity, PAD_DP);
        top.setPadding(pad, Ui.dp(activity, BAR_PAD_DP), pad, Ui.dp(activity, BAR_PAD_DP));
        top.setGravity(Gravity.CENTER_VERTICAL);
        title = Ui.title(activity, "", TextSize.HEADING, Palette.CRAIE);
        top.addView(title, Ui.weight(1));
        save = Ui.button(activity, "Save", Ui.Kind.PRIMARY);
        save.setOnClickListener(v -> {
            if (bitmap != null) Gallery.save(this.activity, bitmap, mime);
        });
        top.addView(save, Ui.wrap());
        TextView close = Ui.button(activity, "Close", Ui.Kind.LINK);
        close.setOnClickListener(v -> close());
        LinearLayout.LayoutParams closeParams = Ui.wrap();
        closeParams.leftMargin = Ui.dp(activity, CLOSE_GAP_DP);
        top.addView(close, closeParams);
        layer.addView(top, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        TextView hint = Ui.mono(activity, "pinch or double tap to zoom", TextSize.CAPTION, Palette.BRUME);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hintParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        hintParams.bottomMargin = Ui.dp(activity, HINT_BOTTOM_DP);
        layer.addView(hint, hintParams);
        layer.setVisibility(View.GONE);
        parent.addView(layer, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    /** savable : le bouton Save, pour garder l'image dans la galerie du téléphone. */
    void show(Bitmap value, String type, String name, boolean savable) {
        bitmap = value;
        mime = type;
        title.setText(name);
        Ui.gone(save, !savable);
        image.setBitmap(value);
        layer.setVisibility(View.VISIBLE);
        layer.bringToFront();
    }

    boolean isOpen() {
        return layer.getVisibility() == View.VISIBLE;
    }

    void close() {
        layer.setVisibility(View.GONE);
        image.setBitmap(null);
        bitmap = null;
    }

    View view() {
        return layer;
    }
}
