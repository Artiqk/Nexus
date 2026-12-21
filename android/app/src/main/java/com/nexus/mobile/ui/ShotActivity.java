package com.nexus.mobile.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.Base64;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

import org.json.JSONObject;

import java.util.Locale;

/**
 * SCREENSHOT : la capture en grand dans un cadre de viseur (la toucher l'ouvre en plein
 * écran), deux lignes à puces, et le losange SAVE pour la garder dans Pictures/NEXUS. L'image se découvre de haut
 * en bas derrière une ligne cyan à son arrivée.
 */
public class ShotActivity extends ResultPage {

    /** Les marges de ResultPage autour du contenu. */
    private static final float PAD_X_DP = 20;
    private static final float IMAGE_TOP_DP = 24;
    private static final float FACTS_TOP_DP = 18;
    private static final float HINT_TOP_DP = 14;
    /** L'image ne prend pas plus de cette part de la hauteur de l'écran. */
    private static final float MAX_HEIGHT = 0.5f;
    private static final long REVEAL_MS = 400;

    private ActionZone zone;

    @Override
    String cmdId() {
        return CommandIds.SCREENSHOT;
    }

    @Override
    String title() {
        return "Screenshot";
    }

    /** Les écrans à capturer se choisissent sur la page de la commande. */
    @Override
    boolean canRunAlone() {
        return false;
    }

    /** Le fond s'aligne sur le losange, qui garde sa place même sans capture. */
    @Override
    protected void setPage(View page) {
        zone = new ActionZone(this);
        bottom.addView(zone.view(), Ui.fill());
        new HexBackdrop(this).alignAbove(page, zone.diamond());
        super.setPage(page);
    }

    @Override
    void show(JSONObject result) {
        String data = result.optString("data");
        Bitmap image;
        try {
            byte[] bytes = Base64.decode(data, Base64.DEFAULT);
            image = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (IllegalArgumentException e) {
            image = null;
        }
        if (image == null) {
            say("> the picture could not be read", true);
            return;
        }
        final Bitmap picture = image;
        final String mime = result.optString("mime", "image/jpeg");
        String screens = result.optString("screens", "");
        subtitle.setText((agent.name + (screens.isEmpty() ? "" : " · SCREENS " + screens)).toUpperCase(Locale.ROOT));

        content.removeAllViews();
        // Pleine largeur, à la proportion de l'image, sans dépasser la moitié de l'écran
        int width = getResources().getDisplayMetrics().widthPixels - 2 * Ui.dp(this, PAD_X_DP);
        int height = Math.min(Math.round(width * picture.getHeight() / (float) picture.getWidth()),
                Math.round(getResources().getDisplayMetrics().heightPixels * MAX_HEIGHT));
        FrameLayout frame = new FrameLayout(this);
        ImageView thumb = new ImageView(this);
        thumb.setImageBitmap(picture);
        thumb.setContentDescription("Screenshot, tap to open it");
        final String info = Viewer.shotInfo(screens, picture);
        thumb.setOnClickListener(v -> open(picture, mime, info));
        // Pincer l'ouvre aussi
        thumb.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) open(picture, mime, info);
            return false;
        });
        frame.addView(thumb, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        Viewfinder finder = new Viewfinder(this);
        frame.addView(finder, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        content.addView(frame, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height), this, IMAGE_TOP_DP, 0));
        finder.reveal();

        long size = data.length() * 3L / 4;
        content.addView(Ui.mono(this, "▪ " + info, TextSize.CAPTION, Palette.CRAIE),
                Ui.margins(Ui.fill(), this, FACTS_TOP_DP, 0));
        content.addView(Ui.mono(this, "▪ " + Format.clock(System.currentTimeMillis()) + " · " + Format.bytes(size).toUpperCase(Locale.ROOT), TextSize.CAPTION, Palette.BRUME), Ui.fill());
        TextView hint = Ui.mono(this, "tap the picture to open it", TextSize.CAPTION, Palette.BRUME);
        hint.setGravity(android.view.Gravity.CENTER);
        content.addView(hint, Ui.margins(Ui.fill(), this, HINT_TOP_DP, 0));

        zone.offer("SAVE", "Save", false, "tap to save in Pictures/NEXUS");
        zone.onTap(() -> {
            if (zone.busy()) return;
            Gallery.save(this, picture, mime, () -> {
                zone.setBusy(true);
                zone.hint("saved · Pictures/NEXUS");
            });
        });
    }

    /** Un pincement finit aussi par un toucher : on n'ouvre qu'une fois. */
    private void open(Bitmap picture, String mime, String info) {
        if (!imageOpen()) showImage(picture, mime, "Screenshot", info, true);
    }

    /** Les quatre coins du viseur, et le rideau noir que la ligne cyan lève à l'arrivée. */
    private static final class Viewfinder extends View {
        private static final float CORNER_DP = 16;
        private static final float LINE_DP = 2;

        private final Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint curtain = new Paint();
        private final Paint scan = new Paint();
        /** La part de l'image déjà découverte, de 0 à 1. */
        private float shown = 1f;

        Viewfinder(Context context) {
            super(context);
            corner.setColor(Palette.CRAIE);
            corner.setStyle(Paint.Style.STROKE);
            corner.setStrokeWidth(Pixels.dp(context, LINE_DP));
            curtain.setColor(Palette.NOIR);
            scan.setColor(Palette.CYAN);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void reveal() {
            ValueAnimator anim = ValueAnimator.ofFloat(0f, 1f).setDuration(REVEAL_MS);
            anim.addUpdateListener(a -> {
                shown = (float) a.getAnimatedValue();
                invalidate();
            });
            anim.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            if (shown < 1f) {
                float y = h * shown;
                canvas.drawRect(0, y, w, h, curtain);
                canvas.drawRect(0, y, w, y + Pixels.dp(getContext(), LINE_DP), scan);
            }
            float c = Pixels.dp(getContext(), CORNER_DP);
            float i = corner.getStrokeWidth() / 2f;
            canvas.drawLine(i, i, c, i, corner);
            canvas.drawLine(i, i, i, c, corner);
            canvas.drawLine(w - c, i, w - i, i, corner);
            canvas.drawLine(w - i, i, w - i, c, corner);
            canvas.drawLine(i, h - i, c, h - i, corner);
            canvas.drawLine(i, h - c, i, h - i, corner);
            canvas.drawLine(w - c, h - i, w - i, h - i, corner);
            canvas.drawLine(w - i, h - c, w - i, h - i, corner);
        }
    }
}
