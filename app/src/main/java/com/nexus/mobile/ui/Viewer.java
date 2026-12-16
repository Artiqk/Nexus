package com.nexus.mobile.ui;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.ZoomImageView;

/**
 * La capture en plein écran, par-dessus la page : pincer ou toucher deux fois pour
 * agrandir, « Save » pour l'enregistrer sur le téléphone, retour (ou « Close ») pour fermer.
 */
final class Viewer {

    private final NexusActivity activity;
    private final FrameLayout parent;
    private final FrameLayout layer;
    private final ZoomImageView image;
    private Bitmap bitmap;
    private String mime;

    Viewer(NexusActivity activity, FrameLayout parent) {
        this.activity = activity;
        this.parent = parent;
        layer = new FrameLayout(activity);
        layer.setBackgroundColor(Ui.NOIR);
        layer.setClickable(true);
        image = new ZoomImageView(activity);
        layer.addView(image, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // En haut : le titre, puis Save et Close
        LinearLayout top = Ui.row(activity);
        top.setBackgroundColor(0xCC000000);
        int pad = Ui.dp(activity, 16);
        top.setPadding(pad, Ui.dp(activity, 10), pad, Ui.dp(activity, 10));
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(Ui.title(activity, "Screenshot", 28, Ui.CRAIE), Ui.weight(1));
        TextView save = Ui.button(activity, "Save", Ui.Kind.PRIMARY);
        save.setOnClickListener(v -> {
            if (bitmap != null) Gallery.save(this.activity, bitmap, mime);
        });
        top.addView(save, Ui.wrap());
        TextView close = Ui.button(activity, "Close", Ui.Kind.LINK);
        close.setOnClickListener(v -> close());
        LinearLayout.LayoutParams closeParams = Ui.wrap();
        closeParams.leftMargin = Ui.dp(activity, 14);
        top.addView(close, closeParams);
        layer.addView(top, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        TextView hint = Ui.mono(activity, "pinch or double tap to zoom", 12, Ui.BRUME);
        hint.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams hintParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        hintParams.bottomMargin = Ui.dp(activity, 18);
        layer.addView(hint, hintParams);
        layer.setVisibility(View.GONE);
        parent.addView(layer, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    void show(Bitmap value, String type) {
        bitmap = value;
        mime = type;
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
