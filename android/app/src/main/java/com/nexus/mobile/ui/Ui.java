package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.InputFilter;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.R;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

/**
 * Les briques de l'interface, pour que chaque écran parle la même langue visuelle que le
 * tableau de bord : Jersey 10 pour les titres, Sofia Sans pour le texte, JetBrains Mono
 * pour ce qui vient des machines.
 */
public final class Ui {

    /** Le nom de l'application, avec ses deux barres obliques inversées. */
    public static final String BRAND = "\\\\NEXUS";

    /** Le pas des coins coupés des boutons. */
    private static final float BUTTON_STEP_DP = 3;
    private static final float BUTTON_PAD_X_DP = 22;
    private static final float BUTTON_PAD_Y_DP = 11;
    private static final float LINK_PAD_X_DP = 4;
    private static final float LINK_PAD_Y_DP = 10;
    private static final float FIELD_PAD_X_DP = 12;
    private static final float FIELD_PAD_Y_DP = 10;

    public enum Kind { PRIMARY, DANGER, LINK }

    private static Typeface pixel;
    private static Typeface text;
    private static Typeface bold;
    private static Typeface mono;

    private Ui() {
    }

    /** Les polices des titres, dans l'ordre du rail de l'option Title font. */
    static final int PIXEL = 0;
    static final int PLEX = 1;
    static final int INTER = 2;

    /** nexus_title (IBM Plex Sans), de 100 à 700 : une police par graisse. */
    private static final int[] PLEX_WEIGHTS = {R.font.nexus_title_100, R.font.nexus_title_200, R.font.nexus_title_300,
            R.font.nexus_title_400, R.font.nexus_title_500, R.font.nexus_title_600, R.font.nexus_title_700};

    /** IBM Plex Sans s'arrête à 700. */
    static int maxWeight(int font) {
        return font == PLEX ? 700 : 900;
    }

    /** Une police des titres dans une graisse donnée ; INTER et ALBERT tiennent dans un seul fichier variable. */
    static Typeface title(Context c, int font, int weight) {
        if (font == PIXEL) return c.getResources().getFont(R.font.jersey10);
        if (font == PLEX) return c.getResources().getFont(PLEX_WEIGHTS[Math.min(weight, maxWeight(PLEX)) / 100 - 1]);
        return new Typeface.Builder(c.getAssets(), font == INTER ? "nexus_inter.ttf" : "nexus_albert.ttf")
                .setFontVariationSettings("'wght' " + weight).build();
    }

    /** La police des titres (options Title font et Title weight). Toutes sont à l'échelle de Jersey 10. */
    public static Typeface pixel(Context c) {
        if (pixel == null) pixel = title(c, Prefs.titleFont(c), Prefs.titleWeight(c));
        return pixel;
    }

    /** L'option a changé : la police est relue au prochain écran construit. */
    static void setTitleFont(Context c, int font) {
        Prefs.setTitleFont(c, font);
        pixel = null;
    }

    static void setTitleWeight(Context c, int weight) {
        Prefs.setTitleWeight(c, weight);
        pixel = null;
    }

    public static Typeface text(Context c) {
        if (text == null) text = c.getResources().getFont(R.font.sofia_regular);
        return text;
    }

    public static Typeface bold(Context c) {
        if (bold == null) bold = c.getResources().getFont(R.font.sofia_semibold);
        return bold;
    }

    public static Typeface mono(Context c) {
        if (mono == null) mono = c.getResources().getFont(R.font.jetbrains_mono);
        return mono;
    }

    public static int dp(Context c, float value) {
        return Pixels.dp(c, value);
    }

    public static TextView text(Context c, CharSequence value, float sp, int color) {
        TextView view = new TextView(c);
        view.setText(value);
        view.setTypeface(text(c));
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        return view;
    }

    public static TextView title(Context c, CharSequence value, float sp, int color) {
        TextView view = text(c, value, sp, color);
        view.setTypeface(pixel(c));
        view.setIncludeFontPadding(false);
        return oneLine(view);
    }

    /** Une seule ligne, coupée par « … » si elle est trop longue. */
    static TextView oneLine(TextView view) {
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    public static TextView mono(Context c, CharSequence value, float sp, int color) {
        TextView view = text(c, value, sp, color);
        view.setTypeface(mono(c));
        return view;
    }

    /** Bouton principal (blanc), action dangereuse (rouge) ou lien souligné. */
    public static TextView button(Context c, String label, Kind kind) {
        TextView view = text(c, label, TextSize.LEAD, kind == Kind.LINK ? Palette.CRAIE : Palette.NOIR);
        view.setTypeface(bold(c));
        view.setGravity(Gravity.CENTER);
        view.setClickable(true);
        view.setFocusable(true);
        if (kind == Kind.LINK) {
            view.setPaintFlags(view.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
            view.setPadding(dp(c, LINK_PAD_X_DP), dp(c, LINK_PAD_Y_DP), dp(c, LINK_PAD_X_DP), dp(c, LINK_PAD_Y_DP));
        } else {
            view.setPadding(dp(c, BUTTON_PAD_X_DP), dp(c, BUTTON_PAD_Y_DP), dp(c, BUTTON_PAD_X_DP), dp(c, BUTTON_PAD_Y_DP));
        }
        view.setBackground(buttonBackground(c, kind));
        return view;
    }

    /** Le fond d'un bouton, qui fonce quand on appuie. */
    public static Drawable buttonBackground(Context c, Kind kind) {
        int step = dp(c, BUTTON_STEP_DP);
        switch (kind) {
            case LINK:
                return CoinDrawable.pressable(Palette.TRANSPARENT, Palette.ACIER, step);
            case DANGER:
                return CoinDrawable.pressable(Palette.ALERTE, Palette.ALERTE_ENFONCEE, step);
            default:
                return CoinDrawable.pressable(Palette.CRAIE, Palette.CRAIE_ENFONCEE, step);
        }
    }

    /** Un champ de saisie, gris acier et souligné, comme sur le web. */
    public static EditText field(Context c, String hint, int max) {
        EditText field = new EditText(c);
        field.setBackgroundResource(R.drawable.field);
        field.setTypeface(text(c));
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, TextSize.STRONG);
        field.setTextColor(Palette.CRAIE);
        field.setHintTextColor(Palette.BRUME);
        field.setHint(hint);
        field.setPadding(dp(c, FIELD_PAD_X_DP), dp(c, FIELD_PAD_Y_DP), dp(c, FIELD_PAD_X_DP), dp(c, FIELD_PAD_Y_DP));
        if (max > 0) field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) field.setTextCursorDrawable(R.drawable.cursor);
        return field;
    }

    public static LinearLayout column(Context c) {
        LinearLayout layout = new LinearLayout(c);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    public static LinearLayout row(Context c) {
        LinearLayout layout = new LinearLayout(c);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    /** L'image de ce qu'une vue montre en ce moment, défilement compris. */
    static Bitmap snapshot(View view) {
        Bitmap image = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        canvas.translate(-view.getScrollX(), -view.getScrollY());
        view.draw(canvas);
        return image;
    }

    public static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams fill() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    public static LinearLayout.LayoutParams weight(float weight) {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight);
    }

    public static LinearLayout.LayoutParams margins(LinearLayout.LayoutParams params, Context c, float top, float bottom) {
        params.topMargin = dp(c, top);
        params.bottomMargin = dp(c, bottom);
        return params;
    }

    public static void gone(View view, boolean gone) {
        view.setVisibility(gone ? View.GONE : View.VISIBLE);
    }
}
