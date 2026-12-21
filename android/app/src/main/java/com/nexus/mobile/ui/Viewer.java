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
 * le losange SAVE pour l'enregistrer sur le téléphone (une capture ; une image ouverte par
 * FILES ne l'a pas), retour ou l'hexagone rouge pour fermer. L'en-tête et le losange se
 * cachent dès qu'on agrandit ; un toucher les rappelle.
 */
final class Viewer {

    private static final float PAD_X_DP = 20;
    private static final float PAD_TOP_DP = 12;
    private static final float PAD_BOTTOM_DP = 8;

    private final NexusActivity activity;
    private final FrameLayout layer;
    private final ZoomImageView image;
    /** L'en-tête et le losange, cachés et montrés ensemble. */
    private final FrameLayout controls;
    private final TextView title;
    private final TextView facts;
    private final ActionZone zone;
    private Bitmap bitmap;
    private String mime;

    Viewer(NexusActivity activity, FrameLayout parent) {
        this.activity = activity;
        layer = new FrameLayout(activity);
        layer.setBackgroundColor(Palette.NOIR);
        layer.setClickable(true);
        image = new ZoomImageView(activity);
        layer.addView(image, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        controls = new FrameLayout(activity);

        // En haut : comme TextViewer, le titre, une ligne rouge et la croix
        LinearLayout top = Ui.row(activity);
        top.setBackgroundColor(Palette.VOILE);
        top.setPadding(Ui.dp(activity, PAD_X_DP), Ui.dp(activity, PAD_TOP_DP), Ui.dp(activity, PAD_X_DP), Ui.dp(activity, PAD_BOTTOM_DP));
        LinearLayout names = Ui.column(activity);
        title = Ui.title(activity, "", TextSize.HEADING, Palette.CRAIE);
        names.addView(title, Ui.fill());
        facts = Ui.mono(activity, "", TextSize.CAPTION, Palette.ALERTE_TEXTE);
        names.addView(facts, Ui.fill());
        top.addView(names, Ui.weight(1));
        top.addView(Chrome.close(activity, this::close), Chrome.closeParams(activity));
        controls.addView(top, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // En bas : le même losange, au même endroit que sur la page SCREENSHOT
        zone = new ActionZone(activity);
        zone.view().setBackgroundColor(Palette.VOILE);
        zone.onTap(this::save);
        controls.addView(zone.view(), new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        layer.addView(controls, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        image.setListener(new ZoomImageView.Listener() {
            @Override
            public void onTap() {
                showControls(controls.getVisibility() != View.VISIBLE);
            }

            @Override
            public void onZoomed(boolean zoomed) {
                showControls(!zoomed);
            }
        });
        layer.setVisibility(View.GONE);
        parent.addView(layer, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    /** La ligne d'une capture : « SCREENS 1,2 · 5120×1440 ». */
    static String shotInfo(String screens, Bitmap picture) {
        return "SCREENS " + (screens.isEmpty() ? "ALL" : screens) + " · " + picture.getWidth() + "×" + picture.getHeight();
    }

    /** savable : le losange SAVE, pour garder l'image dans la galerie du téléphone. */
    void show(Bitmap value, String type, String name, String info, boolean savable) {
        bitmap = value;
        mime = type;
        title.setText(name);
        facts.setText(info);
        Ui.gone(facts, info.isEmpty());
        if (savable) zone.offer("SAVE", "Save", false, "tap to save in Pictures/NEXUS");
        else zone.explain("pinch or double tap to zoom");
        image.setBitmap(value);
        showControls(true);
        layer.setVisibility(View.VISIBLE);
        layer.bringToFront();
    }

    private void save() {
        final Bitmap saving = bitmap;
        if (saving == null || zone.busy()) return;
        Gallery.save(activity, saving, mime, () -> {
            // La permission a pu arriver après la fermeture, ou sur une autre image
            if (bitmap != saving) return;
            zone.setBusy(true);
            zone.hint("saved · Pictures/NEXUS");
        });
    }

    private void showControls(boolean shown) {
        controls.setVisibility(shown ? View.VISIBLE : View.INVISIBLE);
    }

    boolean isOpen() {
        return layer.getVisibility() == View.VISIBLE;
    }

    void close() {
        layer.setVisibility(View.GONE);
        image.setBitmap(null);
        bitmap = null;
    }
}
