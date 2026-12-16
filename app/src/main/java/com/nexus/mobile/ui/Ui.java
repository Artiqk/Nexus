package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.InputFilter;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.R;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.Pixels;

/**
 * Les briques de l'interface, pour que chaque écran parle la même langue visuelle que le
 * tableau de bord : Jersey 10 pour les titres, Sofia Sans pour le texte, JetBrains Mono
 * pour ce qui vient des machines.
 */
public final class Ui {

    /** Le nom de l'application, avec ses deux barres obliques inversées. */
    public static final String BRAND = "\\\\NEXUS";

    public static final int NOIR = 0xFF000000;
    public static final int GRAPHITE = 0xFF1F2326;
    public static final int ACIER = 0xFF343A3F;
    public static final int BRUME = 0xFFA3ACB2;
    public static final int CRAIE = 0xFFF1F3F4;
    public static final int ALERTE = 0xFFFF0000;
    public static final int ALERTE_TEXTE = 0xFFFF7A70;
    /** Gris et rouge lisibles sur fond blanc (panneau inversé). */
    public static final int ENCRE_DOUCE = 0xFF4D565C;
    public static final int ALERTE_SUR_BLANC = 0xFFC40000;

    public enum Kind { PRIMARY, DANGER, LINK }

    private static Typeface pixel;
    private static Typeface text;
    private static Typeface bold;
    private static Typeface mono;

    private Ui() {
    }

    public static Typeface pixel(Context c) {
        if (pixel == null) pixel = c.getResources().getFont(R.font.jersey10);
        return pixel;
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
        TextView view = text(c, label, 16, kind == Kind.LINK ? CRAIE : NOIR);
        view.setTypeface(bold(c));
        view.setGravity(Gravity.CENTER);
        view.setClickable(true);
        view.setFocusable(true);
        int step = dp(c, 3);
        if (kind == Kind.LINK) {
            view.setPaintFlags(view.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
            view.setPadding(dp(c, 4), dp(c, 10), dp(c, 4), dp(c, 10));
            view.setBackground(CoinDrawable.pressable(0, ACIER, step));
        } else {
            view.setPadding(dp(c, 22), dp(c, 11), dp(c, 22), dp(c, 11));
            view.setBackground(kind == Kind.DANGER
                    ? CoinDrawable.pressable(ALERTE, 0xFFC80000, step)
                    : CoinDrawable.pressable(CRAIE, 0xFFCFD5D8, step));
        }
        return view;
    }

    /** Un champ de saisie, gris acier et souligné, comme sur le web. */
    public static EditText field(Context c, String hint, int max) {
        EditText field = new EditText(c);
        field.setBackgroundResource(R.drawable.field);
        field.setTypeface(text(c));
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        field.setTextColor(CRAIE);
        field.setHintTextColor(BRUME);
        field.setHint(hint);
        field.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        if (max > 0) field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        if (android.os.Build.VERSION.SDK_INT >= 29) field.setTextCursorDrawable(R.drawable.cursor);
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
