package com.nexus.mobile.widget;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.nexus.mobile.R;

import java.util.HashMap;
import java.util.Map;

/**
 * Les icônes 16×16 d'Antoine, agrandies par multiples entiers seulement et sans lissage,
 * comme sur le tableau de bord. Les icônes sont blanches sur fond transparent.
 */
public final class Pixels {

    /** Taille d'origine des icônes, en pixels. */
    public static final int GRID = 16;

    /**
     * Inverse une icône pour la poser sur du blanc : le blanc devient noir, le rouge reste
     * rouge (même effet que « invert(1) hue-rotate(180deg) » sur le web).
     */
    public static final ColorMatrixColorFilter ON_LIGHT = new ColorMatrixColorFilter(new ColorMatrix(new float[]{
            1, -1, -1, 0, 255,
            0, 0, 0, 0, 0,
            0, 0, 0, 0, 0,
            0, 0, 0, 1, 0,
    }));

    private static final Map<String, Bitmap> CACHE = new HashMap<>();

    /**
     * Icônes remplacées côté application, quel que soit le nom envoyé par le catalogue du
     * serveur. À reporter dans src/catalogue/definitions.js pour que le tableau de bord suive.
     */
    private static final Map<String, String> ALIASES = new HashMap<>();

    static {
        ALIASES.put("provisoires/port_scan", "spying");   // le scan de ports, c'est l'œil
        ALIASES.put("audio_down", "audio_low");           // une onde : on baisse
        ALIASES.put("audio_up", "audio_high");            // trois ondes : on monte
        ALIASES.put("provisoires/phone", "phone");         // téléphone avec ondes
        ALIASES.put("provisoires/server", "server");       // baie de trois unités
    }

    private Pixels() {
    }

    /** « provisoires/media » → R.drawable.px_provisoires_media. Icône d'info si inconnue. */
    public static int resource(Context context, String name) {
        String alias = name == null ? null : ALIASES.get(name);
        if (alias != null) name = alias;
        String key = "px_" + (name == null ? "" : name.replace('/', '_').replace('-', '_'));
        int id = context.getResources().getIdentifier(key, "drawable", context.getPackageName());
        return id != 0 ? id : R.drawable.px_info_circled;
    }

    public static Bitmap bitmap(Context context, String name) {
        Bitmap bitmap = CACHE.get(name);
        if (bitmap == null) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inScaled = false;
            bitmap = BitmapFactory.decodeResource(context.getResources(), resource(context, name), options);
            CACHE.put(name, bitmap);
        }
        return bitmap;
    }

    /** Le multiple entier le plus proche de la taille visée, en dp. */
    public static int scale(Context context, float dp) {
        float px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics());
        return Math.max(1, Math.round(px / GRID));
    }

    public static BitmapDrawable drawable(Context context, String name) {
        BitmapDrawable drawable = new BitmapDrawable(context.getResources(), bitmap(context, name));
        drawable.setFilterBitmap(false);
        drawable.setAntiAlias(false);
        return drawable;
    }

    /** Une icône prête à poser, de 16 × scale pixels de côté. */
    public static ImageView icon(Context context, String name, float dp) {
        ImageView view = new ImageView(context);
        set(view, name);
        int size = GRID * scale(context, dp);
        view.setLayoutParams(new ViewGroup.LayoutParams(size, size));
        view.setScaleType(ImageView.ScaleType.FIT_XY);
        view.setImportantForAccessibility(ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    public static void set(ImageView view, String name) {
        view.setImageDrawable(drawable(view.getContext(), name));
    }

    public static int dp(Context context, float dp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, context.getResources().getDisplayMetrics()));
    }

    /** Une taille de texte en pixels, selon le réglage de taille du texte d'Android. */
    public static float sp(Context context, float sp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.getResources().getDisplayMetrics());
    }

    /** Vrai si les animations sont coupées dans les réglages d'Android. */
    public static boolean calm(Context context) {
        try {
            return Settings.Global.getFloat(context.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE) == 0f;
        } catch (Settings.SettingNotFoundException e) {
            return false;
        }
    }

    public static Resources res(Context context) {
        return context.getResources();
    }
}
