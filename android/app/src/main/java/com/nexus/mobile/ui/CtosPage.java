package com.nexus.mobile.ui;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.util.TypedValue;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.widget.BigIconView;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.RailSwitch;
import com.nexus.mobile.widget.Timing;

import java.util.Locale;

/**
 * Une page de programme CTOS, faite comme la page de commande : en-tête (« CTOS », « phone
 * only · no PC », compteur), étiquette \\CTOS\NET, case principale sur la case du centre
 * avec son icône, ligne d'état et indice, puis les options (légendes, rails, champs) et la
 * rangée du bas (le rail ZONE). La case se touche (tap) ou se tient (hold, remplissage rouge).
 */
final class CtosPage {

    interface Action {
        void run();
    }

    private static final int SIDE_DP = 20;
    private static final int HEADER_TOP_DP = 12;
    private static final int HEADER_END_DP = 16;
    private static final int HEADER_BOTTOM_DP = 4;
    private static final float TITLE_SP = 30;
    private static final float TAG_SP = 34;
    private static final int TAG_TOP_DP = 4;
    private static final int ICON_DP = 176;
    private static final int STATUS_TOP_DP = 8;
    private static final int OPTION_TOP_DP = 10;
    private static final float CAPTION_DP = 9;
    private static final float CAPTION_SPACING = 0.2f;
    private static final float VALUE_SP = 15;
    private static final int BOTTOM_PAD_DP = 6;
    private static final int BOTTOM_ROW_DP = 46;
    /** Laisse voir la case remplie un instant avant d'ouvrir le plein écran. */
    private static final long FULL_PAUSE_MS = 180;

    final NexusActivity activity;
    final FrameLayout root;
    final HexBackdrop backdrop;
    final TextView subtitle;
    final TextView counter;
    final TextView tag;
    final BigIconView icon;
    final TextView status;
    final TextView hint;
    final LinearLayout options;
    final LinearLayout bottom;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Action tap;
    private Action held;
    private long holdStart = -1;
    private Sfx.Playing holdSound;
    private String readyStatus = "";
    private String readyHint = "";
    private boolean busy;

    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS;
            backdrop.setFill(Math.min(1, p));
            int parts = Math.min(Hex.SIDES, (int) Math.floor(p * Hex.SIDES));
            say("\\\\ARMING · " + parts + "/" + Hex.SIDES, Palette.ALERTE_TEXTE, "keep holding");
            if (p >= 1) {
                holdStart = -1;
                busy = true;
                handler.postDelayed(() -> held.run(), Timing.HOLD_FULL_MS);
            } else {
                handler.postDelayed(this, Timing.FRAME_MS);
            }
        }
    };

    CtosPage(NexusActivity activity, String title, String sub, String iconName) {
        this.activity = activity;
        root = new FrameLayout(activity);
        LinearLayout column = Ui.column(activity);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        int side = Ui.dp(activity, SIDE_DP);

        LinearLayout top = header(activity, title, sub);
        subtitle = (TextView) ((LinearLayout) top.getChildAt(0)).getChildAt(1);
        counter = (TextView) top.getChildAt(1);
        column.addView(top, Ui.fill());
        tag = tag(activity);
        column.addView(tag, sided(Ui.margins(Ui.fill(), activity, TAG_TOP_DP, 0), side));

        FrameLayout middle = new FrameLayout(activity);
        icon = new BigIconView(activity);
        icon.setIcon(iconName);
        icon.setFill(1f);
        middle.addView(icon, new FrameLayout.LayoutParams(Ui.dp(activity, ICON_DP), Ui.dp(activity, ICON_DP), Gravity.CENTER));
        column.addView(middle, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        status = Ui.mono(activity, "", TextSize.BODY, Palette.BRUME);
        status.setGravity(Gravity.CENTER);
        status.setPadding(side, Ui.dp(activity, STATUS_TOP_DP), side, 0);
        column.addView(status, Ui.fill());
        hint = Ui.mono(activity, "", TextSize.SMALL, Palette.BRUME);
        hint.setGravity(Gravity.CENTER);
        column.addView(hint, Ui.fill());

        options = Ui.column(activity);
        options.setPadding(side, 0, side, 0);
        column.addView(options, Ui.fill());

        bottom = Ui.row(activity);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(side, 0, side, Ui.dp(activity, BOTTOM_PAD_DP));
        bottom.setMinimumHeight(Ui.dp(activity, BOTTOM_ROW_DP));
        column.addView(bottom, Ui.fill());

        root.setClickable(true);
        // Aucun champ ne prend la main à l'ouverture (pas de clavier, pas de curseur)
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        backdrop = new HexBackdrop(activity);
        // L'icône va sur la case du centre de l'écran, si la place le permet
        backdrop.follow(root, icon, middle, middle);
        root.setOnTouchListener(this::touch);
    }

    /** L'en-tête de toutes les pages CTOS : titre en police pixel, sous-titre gris, compteur à droite. */
    static LinearLayout header(NexusActivity activity, String title, String sub) {
        int side = Ui.dp(activity, SIDE_DP);
        LinearLayout top = Ui.row(activity);
        top.setPadding(side, Ui.dp(activity, HEADER_TOP_DP), Ui.dp(activity, HEADER_END_DP), Ui.dp(activity, HEADER_BOTTOM_DP));
        LinearLayout names = Ui.column(activity);
        GlitchTextView name = new GlitchTextView(activity);
        name.setText(title);
        name.setTypeface(Ui.pixel(activity));
        name.setTextSize(TITLE_SP);
        name.setTextColor(Palette.CRAIE);
        name.setIncludeFontPadding(false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setIdle(false);
        names.addView(name, Ui.wrap());
        TextView sub2 = Ui.text(activity, sub, TextSize.NOTE, Palette.BRUME);
        sub2.setSingleLine(true);
        sub2.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(sub2, Ui.wrap());
        top.addView(names, Ui.weight(1));
        top.addView(Ui.mono(activity, "", TextSize.SMALL, Palette.BRUME), Ui.wrap());
        return top;
    }

    /** Une étiquette pleine largeur (\\CTOS\NET), à remplir avec path(). */
    static TextView tag(NexusActivity activity) {
        final float full = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TAG_SP, activity.getResources().getDisplayMetrics());
        TextView tag = new TextView(activity) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                // Un long chemin (\\domaine\APPAREIL) rapetisse pour tenir, sans « … »
                int room = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
                getPaint().setTextSize(full);
                float wide = getPaint().measureText(getText().toString());
                setTextSize(TypedValue.COMPLEX_UNIT_PX, room > 0 && wide > room ? full * room / wide : full);
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        Tags.style(tag, TAG_SP);
        return tag;
    }

    /** « \\head\name » : head en gris, tel quel (un domaine garde ses minuscules). */
    static CharSequence path(String head, String name) {
        SpannableStringBuilder text = new SpannableStringBuilder(Tags.PREFIX + head);
        text.setSpan(new ForegroundColorSpan(Palette.CATEGORIE), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.append('\\').append(name);
        return text;
    }

    static LinearLayout.LayoutParams sided(LinearLayout.LayoutParams params, int side) {
        params.leftMargin = side;
        params.rightMargin = side;
        return params;
    }

    /** La ligne d'état et l'indice au repos, remis après chaque programme. */
    void ready(String state, String hintText) {
        readyStatus = state;
        readyHint = hintText;
        busy = false;
        backdrop.setFill(0);
        say(state, Palette.BRUME, hintText);
    }

    void say(String state, int color, String hintText) {
        status.setText(state);
        status.setTextColor(color);
        hint.setText(hintText);
    }

    /** Un toucher sur la case principale lance le programme. */
    void onTap(Action action) {
        tap = action;
    }

    /** Tenir la case (Timing.HOLD_MS) le lance : remplissage rouge, son et vibration qui montent. */
    void onHold(Action action) {
        held = action;
    }

    private boolean touch(View v, MotionEvent event) {
        boolean inside = backdrop.insideMain(event.getX(), event.getY());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!inside || busy) return false;
                hideKeyboard();
                if (held != null) {
                    holdStart = SystemClock.uptimeMillis();
                    root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    holdSound = Sfx.hold(activity);
                    handler.post(holding);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (held != null) {
                    cancelHold();
                } else if (inside && tap != null && !busy) {
                    busy = true;
                    Sfx.released(activity);
                    backdrop.flash();
                    handler.postDelayed(() -> tap.run(), FULL_PAUSE_MS);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                cancelHold();
                return true;
            default:
                return true;
        }
    }

    /** Relâché avant la fin : rien ne se passe. */
    void cancelHold() {
        if (holdStart < 0) return;
        holdStart = -1;
        handler.removeCallbacks(holding);
        if (holdSound != null) holdSound.stop();
        backdrop.setFill(0);
        say(readyStatus, Palette.BRUME, readyHint);
    }

    /** Après un programme : le bord reprend son gris (flash() l'avait blanchi). */
    void reset() {
        backdrop.setInverted(true);
        backdrop.setInverted(false);
        ready(readyStatus, readyHint);
    }

    // --- Options ---------------------------------------------------------------------------

    /** Petite légende grise en capitales espacées, comme celle des rails. */
    static TextView caption(NexusActivity activity, String text) {
        TextView caption = Ui.mono(activity, text.toUpperCase(Locale.ROOT), CAPTION_DP, Palette.BRUME);
        caption.setLetterSpacing(CAPTION_SPACING);
        return caption;
    }

    /** Un rail sous les options, réglage gardé sous key. */
    RailSwitch rail(String what, String caption, String left, String right, final String key) {
        RailSwitch rail = new RailSwitch(activity, Ui.pixel(activity), Ui.mono(activity), what, caption, left, right);
        rail.setRight(Ctos.flag(activity, key));
        rail.setListener(on -> Ctos.setFlag(activity, key, on));
        options.addView(rail, Ui.margins(Ui.wrap(), activity, OPTION_TOP_DP, 0));
        return rail;
    }

    /** Un champ : légende, puis la valeur soulignée, gardée sous key. */
    EditText field(String caption, String key, String fallback) {
        options.addView(caption(activity, caption), Ui.margins(Ui.fill(), activity, OPTION_TOP_DP, 0));
        final EditText field = Ui.field(activity, fallback, 0);
        field.setTypeface(Ui.bold(activity));
        field.setTextSize(VALUE_SP);
        field.setSingleLine(true);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setText(Ctos.text(activity, key, fallback));
        field.setOnFocusChangeListener((v, focus) -> {
            if (!focus) Ctos.setText(activity, key, value(field, fallback));
        });
        field.setOnEditorActionListener((v, action, e) -> {
            Ctos.setText(activity, key, value(field, fallback));
            hideKeyboard();
            return true;
        });
        options.addView(field, Ui.fill());
        return field;
    }

    static String value(EditText field, String fallback) {
        String text = field.getText().toString().trim();
        return text.isEmpty() ? fallback : text;
    }

    void hideKeyboard() {
        View focus = activity.getCurrentFocus();
        if (focus == null) return;
        InputMethodManager input = (InputMethodManager) activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
        if (input != null) input.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        focus.clearFocus();
    }

    /** Le rail ZONE NET | CITY, en bas. */
    RailSwitch zone(boolean city) {
        RailSwitch rail = zoneRail(activity);
        rail.setRight(city);
        bottom.addView(rail, Ui.wrap());
        return rail;
    }

    static RailSwitch zoneRail(NexusActivity activity) {
        return new RailSwitch(activity, Ui.pixel(activity), Ui.mono(activity), "Zone", "ZONE", "NET", "CITY");
    }

    void destroy() {
        handler.removeCallbacksAndMessages(null);
        if (holdSound != null) holdSound.stop();
    }
}
