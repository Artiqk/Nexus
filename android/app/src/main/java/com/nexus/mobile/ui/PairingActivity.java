package com.nexus.mobile.ui;

import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Discovery;
import com.nexus.mobile.data.PairingCode;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.data.TokenStore;
import com.nexus.mobile.data.UnlockKey;
import com.nexus.mobile.widget.DiamondButton;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.Timing;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Appairage : le serveur, trouvé tout seul sur le réseau local ou tapé, et un code « Application »
 * créé dans le tableau de bord. Le code s'échange une seule fois contre un jeton propre à ce
 * téléphone, et le serveur reçoit la clé publique qui servira à HACK. Rien ne part vers un
 * serveur avant PAIR.
 */
public class PairingActivity extends NexusActivity {

    // Tailles de l'écran, en dp (et sp pour le code)
    private static final float SIDE_DP = 20;
    private static final float SECTION_TOP_DP = 14;
    private static final float CODE_TOP_DP = 22;
    private static final float NOTE_TOP_DP = 8;
    private static final float ROW_PAD_X_DP = 6;
    private static final float ROW_PAD_Y_DP = 13;
    private static final float ROW_GAP_DP = 10;
    private static final float CODE_SP = 40;
    private static final float LINE_DP = 2;
    private static final float HINT_TOP_DP = 10;
    private static final float HINT_BOTTOM_DP = 22;
    /** La page perd au moins cette hauteur quand le clavier s'ouvre. */
    private static final float KEYBOARD_MIN_DP = 120;
    private static final int SERVER_CHARS_MAX = 200;
    /** Un code collé avec des espaces autour : seuls ses huit caractères comptent. */
    private static final int CODE_CHARS_MAX = 24;
    private static final String HELP = "On the PC that runs the server: open the dashboard, Add a device, Application.";

    public static final String EXTRA_NOTICE = "notice";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Discovery.Server> found = new ArrayList<>();
    private Discovery.Server chosen;
    private boolean searching;
    private long searchStart;
    /** L'adresse se tape : rien trouvé, ou « Other address ». */
    private boolean typed;
    private boolean busy;
    private boolean failed;
    private boolean writingCode;
    private int fullHeight;

    private HexBackdrop backdrop;
    private ScrollView scroll;
    private LinearLayout form;
    private TextView again;
    private TimerBar searchBar;
    private LinearLayout rows;
    private TextView nothing;
    private EditText server;
    private TextView exposed;
    private EditText code;
    private TextView note;
    private LinearLayout zone;
    private DiamondButton pair;
    private TextView hint;

    private final Runnable tickSearch = new Runnable() {
        @Override
        public void run() {
            if (!searching) return;
            searchBar.set("", "SEARCHING · LOCAL NETWORK", SystemClock.elapsedRealtime() - searchStart, -1);
            handler.postDelayed(this, Timing.CLOCK_TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Runs.clear();
        FrameLayout page = new FrameLayout(this);
        int side = Ui.dp(this, SIDE_DP);

        LinearLayout content = Ui.column(this);
        AgentLine header = new AgentLine(this, "Nexus");
        header.setInfo("this phone is not paired", false);
        content.addView(header, Ui.fill());
        Chrome.addTag(this, content, Tags.of("Pair this phone"));
        form = Ui.column(this);
        form.setPadding(side, 0, side, 0);
        String notice = getIntent().getStringExtra(EXTRA_NOTICE);
        if (notice != null) form.addView(Ui.mono(this, notice, TextSize.CAPTION, Palette.ALERTE_TEXTE), Ui.margins(Ui.fill(), this, NOTE_TOP_DP, 0));
        addServer();
        addCode();
        content.addView(form, Ui.fill());
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(content);
        page.addView(scroll, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        zone = Ui.column(this);
        zone.setGravity(Gravity.CENTER_HORIZONTAL);
        pair = new DiamondButton(this, Ui.pixel(this));
        pair.setOnClickListener(v -> submit());
        zone.addView(pair, Ui.wrap());
        hint = Ui.mono(this, "", TextSize.CAPTION, Palette.BRUME);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(side, Ui.dp(this, HINT_TOP_DP), side, Ui.dp(this, HINT_BOTTOM_DP));
        zone.addView(hint, Ui.fill());
        page.addView(zone, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        backdrop = new HexBackdrop(this);
        backdrop.alignAbove(page, pair);
        page.getViewTreeObserver().addOnPreDrawListener(() -> {
            place(page.getHeight());
            return true;
        });
        setPage(page);
        search();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Le verrouillage d'écran a pu être posé dans les réglages entre-temps
        refresh();
    }

    /** Clavier ouvert : le losange disparaît sans bouger (le pavage tient à lui), et le formulaire peut défiler. */
    private void place(int height) {
        fullHeight = Math.max(fullHeight, height);
        boolean keyboard = fullHeight - height > Ui.dp(this, KEYBOARD_MIN_DP);
        zone.setTranslationY(fullHeight - height);
        zone.setVisibility(keyboard ? View.INVISIBLE : View.VISIBLE);
        int bottom = keyboard ? 0 : zone.getHeight();
        if (scroll.getPaddingBottom() != bottom) scroll.setPadding(0, 0, 0, bottom);
    }

    // --- Le serveur ---------------------------------------------------------------------------

    private void addServer() {
        LinearLayout head = Ui.row(this);
        head.addView(Tags.section(this, "Server"), Ui.wrap());
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        again = Tags.tool(this, "SEARCH AGAIN", null, v -> {
            Sfx.select(this);
            search();
        });
        head.addView(again, Ui.wrap());
        form.addView(head, Ui.margins(Ui.fill(), this, SECTION_TOP_DP, NOTE_TOP_DP));

        searchBar = new TimerBar(this, Ui.text(this), Ui.mono(this), Ui.bold(this));
        form.addView(searchBar, Ui.fill());
        rows = Ui.column(this);
        form.addView(rows, Ui.fill());
        nothing = Ui.mono(this, "none found on this network", TextSize.CAPTION, Palette.BRUME);
        form.addView(nothing, Ui.margins(Ui.fill(), this, 0, NOTE_TOP_DP));

        server = Ui.field(this, "https://nexus.example.com", SERVER_CHARS_MAX);
        server.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        server.setSingleLine(true);
        server.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        style(server);
        server.setTypeface(Ui.mono(this)); // après setInputType, qui remet une police par défaut
        server.setText(TokenStore.lastServer(this));
        server.addTextChangedListener(new Typed() {
            @Override
            public void afterTextChanged(Editable s) {
                failed = false;
                refresh();
            }
        });
        form.addView(server, Ui.fill());
        exposed = Ui.mono(this, "Refused: http:// outside your local network. Anyone on the way could read the token. Use https://", TextSize.CAPTION, Palette.ALERTE_TEXTE);
        form.addView(exposed, Ui.margins(Ui.fill(), this, NOTE_TOP_DP, 0));
    }

    /** Un champ sans fond : le pavage passe derrière, un trait blanc dessous. */
    private void style(EditText field) {
        field.setBackground(underline(Palette.CRAIE));
        field.setPadding(Ui.dp(this, ROW_PAD_X_DP), Ui.dp(this, NOTE_TOP_DP), Ui.dp(this, ROW_PAD_X_DP), Ui.dp(this, NOTE_TOP_DP));
        field.setHintTextColor(Palette.TRAIT);
    }

    private LayerDrawable underline(int color) {
        GradientDrawable line = new GradientDrawable();
        line.setColor(color);
        LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{line});
        layers.setLayerHeight(0, Ui.dp(this, LINE_DP));
        layers.setLayerGravity(0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
        return layers;
    }

    /** Demande au réseau local qui est le serveur : 2 s au plus. */
    private void search() {
        if (searching || busy) return;
        searching = true;
        searchStart = SystemClock.elapsedRealtime();
        found.clear();
        chosen = null;
        tickSearch.run();
        drawRows();
        refresh();
        Discovery.search(this, servers -> {
            searching = false;
            found.addAll(servers);
            // Un seul : choisi. Plusieurs : celui du dernier appairage, sinon à l'utilisateur de dire
            for (Discovery.Server one : found) {
                if (found.size() == 1 || one.url.equals(TokenStore.lastServer(this))) chosen = one;
            }
            typed = found.isEmpty();
            drawRows();
            refresh();
        });
    }

    private void drawRows() {
        rows.removeAllViews();
        if (searching || found.isEmpty()) return;
        for (Discovery.Server one : found) {
            rows.addView(row(one.name.toUpperCase(Locale.ROOT), shortUrl(one.url), !typed && one == chosen, () -> {
                chosen = one;
                typed = false;
            }));
            rows.addView(Blocks.rule(this), Blocks.ruleParams(this));
        }
        rows.addView(row("Other address", "", false, () -> {
            typed = true;
            server.post(() -> focus(server));
        }));
        if (!typed) rows.addView(Blocks.rule(this), Blocks.ruleParams(this));
    }

    private View row(String name, String address, boolean on, Runnable pick) {
        LinearLayout line = Ui.row(this);
        int padX = Ui.dp(this, ROW_PAD_X_DP);
        int padY = Ui.dp(this, ROW_PAD_Y_DP);
        line.setPadding(padX, padY, padX, padY);
        if (on) line.setBackgroundColor(Palette.CRAIE);
        int ink = on ? Palette.NOIR : Palette.CRAIE;
        TextView left = Ui.mono(this, name, TextSize.CAPTION, ink);
        left.setSingleLine(true);
        left.setEllipsize(android.text.TextUtils.TruncateAt.END);
        line.addView(left, Ui.weight(1));
        // L'adresse en entier, sur plusieurs lignes s'il le faut : c'est elle qu'on compare au tableau de bord
        TextView right = Ui.mono(this, address, TextSize.CAPTION, ink);
        right.setGravity(Gravity.END);
        if (!address.isEmpty()) {
            LinearLayout.LayoutParams params = Ui.weight(address.length() > name.length() ? 2 : 1);
            params.leftMargin = Ui.dp(this, ROW_GAP_DP);
            line.addView(right, params);
        }
        line.setSelected(on);
        line.setOnClickListener(v -> {
            if (busy) return;
            Sfx.select(this);
            failed = false;
            pick.run();
            drawRows();
            refresh();
        });
        return line;
    }

    /** L'adresse vers laquelle PAIR enverrait le code, ou "" s'il n'y en a pas encore. */
    private String url() {
        if (searching) return "";
        if (typed) return Api.normalizeServer(server.getText().toString());
        return chosen == null ? "" : chosen.url;
    }

    private static String shortUrl(String url) {
        return url.startsWith("http://") ? url.substring("http://".length()) : url;
    }

    // --- Le code ------------------------------------------------------------------------------

    private void addCode() {
        form.addView(Tags.section(this, "Code"), Ui.margins(Ui.wrap(), this, CODE_TOP_DP, 0));
        code = Ui.field(this, "K7QF-2M9X", CODE_CHARS_MAX);
        code.setTextSize(CODE_SP);
        code.setGravity(Gravity.CENTER);
        code.setSingleLine(true);
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        style(code);
        code.setTypeface(Ui.pixel(this)); // après setInputType, qui remet une police par défaut
        code.setImeOptions(EditorInfo.IME_ACTION_GO);
        code.setOnEditorActionListener((v, action, event) -> {
            submit();
            return true;
        });
        code.addTextChangedListener(new Typed() {
            private boolean deleting;

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (!writingCode) deleting = count < before;
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (writingCode) return;
                writeCode(s, deleting);
                failed = false;
                say(HELP, false);
                refresh();
            }
        });
        form.addView(code, Ui.fill());
        note = Ui.mono(this, HELP, TextSize.CAPTION, Palette.BRUME);
        form.addView(note, Ui.margins(Ui.fill(), this, NOTE_TOP_DP, 0));
    }

    /** Remet le code en forme, le curseur après la même lettre. */
    private void writeCode(Editable s, boolean deleting) {
        String clean = PairingCode.clean(s);
        String text = PairingCode.format(clean, deleting);
        if (text.contentEquals(s)) return;
        int caret = Math.max(0, code.getSelectionStart());
        int letters = PairingCode.clean(s.subSequence(0, caret)).length();
        writingCode = true;
        s.replace(0, s.length(), text);
        writingCode = false;
        // Après la dernière lettre tapée, tiret compris
        code.setSelection(letters == clean.length() ? text.length() : PairingCode.format(clean.substring(0, letters), deleting).length());
    }

    private void say(String text, boolean alert) {
        note.setText(text);
        note.setTextColor(alert ? Palette.ALERTE_TEXTE : Palette.BRUME);
        code.setBackground(underline(alert ? Palette.ALERTE_TEXTE : Palette.CRAIE));
    }

    // --- PAIR ---------------------------------------------------------------------------------

    /** Ce qui manque encore : le losange reste gris, et le hint le dit. */
    private void refresh() {
        if (busy) return;
        String url = url();
        boolean refused = !url.isEmpty() && Api.isExposed(url);
        boolean secure = UnlockKey.phoneIsSecure(this);
        boolean ready = secure && !url.isEmpty() && !refused && PairingCode.isComplete(PairingCode.clean(code.getText()));

        again.setVisibility(searching ? View.INVISIBLE : View.VISIBLE);
        Ui.gone(searchBar, !searching);
        Ui.gone(nothing, searching || !found.isEmpty());
        Ui.gone(server, searching || !typed);
        Ui.gone(exposed, !refused);

        pair.set("PAIR", ready ? Palette.CRAIE : Palette.ACIER);
        pair.setEnabled(ready);
        hint.setOnClickListener(null);
        hint.setClickable(false);
        String next;
        if (!secure) {
            // HACK demande l'empreinte ou le code : sans verrouillage d'écran, pas de clé
            next = "set a screen lock in Android settings first";
            hint.setOnClickListener(v -> openSecurity());
        } else if (searching) next = "looking for your server";
        else if (url.isEmpty()) next = typed ? "enter the server address" : "choose your server";
        else if (refused) next = "change the address";
        else if (!ready) next = "enter the code";
        else if (failed) next = "tap to try again";
        else next = "tap to pair with " + target(url);
        hint.setText(next);
        hint.setTextColor(secure ? Palette.BRUME : Palette.ALERTE_TEXTE);
    }

    private void openSecurity() {
        TargetActivity.openSecurity(this);
    }

    private String target(String url) {
        return typed ? shortUrl(url) : chosen.name.toLowerCase(Locale.ROOT);
    }

    private void submit() {
        if (busy || !pair.isEnabled()) return;
        final String url = url();
        JSONObject body = new JSONObject();
        try {
            body.put("code", code.getText().toString());
            body.put("unlock_key", UnlockKey.create());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        } catch (Exception e) {
            fail("This phone could not create its key in the Android Keystore: " + e.getMessage());
            return;
        }
        busy = true;
        Sfx.send(this);
        hideKeyboard();
        pair.setBusy(true);
        hint.setText("pairing with " + target(url));
        enableFields(false);

        new Api(url, null).post(this, "/api/v1/pairing", body, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                if (!"application".equals(json.optString("type"))) {
                    // Le code était un code d'agent : le serveur a créé un faux PC. À révoquer.
                    fail("This was an agent code, so the server created a PC named “" + json.optString("name")
                            + "”. Revoke it in the dashboard, then create an Application code.");
                    return;
                }
                try {
                    Session.start(PairingActivity.this, new TokenStore.Pairing(url, json.optString("token"), json.optString("device_id"), json.optString("name")));
                } catch (Exception e) {
                    fail("Could not store the token in the Android Keystore: " + e.getMessage());
                    return;
                }
                paired(json.optString("name"));
            }

            @Override
            public void failed(ApiException error) {
                switch (error.code) {
                    case "INVALID_CODE":
                        fail("Unknown, used or expired code. Create a new one in the dashboard.");
                        break;
                    case "TOO_MANY_ATTEMPTS":
                        fail("Too many attempts. Wait a minute, then try again.");
                        break;
                    default:
                        fail(error.getMessage());
                }
            }
        });
    }

    private void fail(String why) {
        busy = false;
        failed = true;
        pair.setBusy(false);
        enableFields(true);
        Sfx.failure(this);
        say(why, true);
        refresh();
    }

    /** La coche cyan sur la case au-dessus du losange, puis le démarrage. */
    private void paired(String name) {
        form.setVisibility(View.INVISIBLE);
        backdrop.showMain(true);
        backdrop.setDone(true);
        hint.setText("paired as " + name);
        Sfx.success(this);
        handler.postDelayed(() -> {
            Intent intent = new Intent(this, BootActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        }, Timing.GRANTED_CHECK_MS);
    }

    private void enableFields(boolean enabled) {
        server.setEnabled(enabled);
        code.setEnabled(enabled);
        again.setEnabled(enabled);
    }

    private void focus(EditText field) {
        field.requestFocus();
        getSystemService(InputMethodManager.class).showSoftInput(field, 0);
    }

    private void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(code.getWindowToken(), 0);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    /** Un TextWatcher dont seule la fin compte. */
    private abstract static class Typed implements TextWatcher {
        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }
    }
}
