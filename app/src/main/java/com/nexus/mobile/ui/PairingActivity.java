package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.data.TokenStore;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.Terminal;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Appairage : l'adresse du serveur et un code « Application » créé dans le tableau de bord.
 * Le code s'échange une seule fois contre un jeton propre à ce téléphone.
 */
public class PairingActivity extends NexusActivity {

    public static final String EXTRA_NOTICE = "notice";

    private EditText server;
    private EditText code;
    private TextView exposed;
    private TextView pair;
    private Terminal terminal;
    private boolean busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Ui.GRAPHITE);
        LinearLayout page = Ui.column(this);
        int pad = Ui.dp(this, 24);
        page.setPadding(pad, pad, pad, pad);
        scroll.addView(page);

        GlitchTextView brand = new GlitchTextView(this);
        brand.setText(Ui.BRAND);
        brand.setTypeface(Ui.pixel(this));
        brand.setTextSize(72);
        brand.setTextColor(Ui.CRAIE);
        brand.setIncludeFontPadding(false);
        page.addView(brand, Ui.wrap());
        page.addView(Ui.title(this, "Pair this phone", 30, Ui.CRAIE), Ui.margins(Ui.fill(), this, 4, 8));

        String notice = getIntent().getStringExtra(EXTRA_NOTICE);
        if (notice != null) page.addView(Ui.text(this, notice, 15, Ui.ALERTE_TEXTE), Ui.margins(Ui.fill(), this, 4, 4));

        page.addView(Ui.text(this, "Server address", 14, Ui.BRUME), Ui.margins(Ui.fill(), this, 16, 4));
        server = Ui.field(this, "http://192.168.1.20:3000", 200);
        server.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        server.setSingleLine(true);
        server.setTypeface(Ui.text(this));
        server.setText(TokenStore.lastServer(this));
        page.addView(server, Ui.fill());
        exposed = Ui.text(this, "Unencrypted over the internet: the token would travel in clear text. Use https:// outside your home network.", 14, Ui.ALERTE_TEXTE);
        page.addView(exposed, Ui.margins(Ui.fill(), this, 4, 0));

        page.addView(Ui.text(this, "Pairing code", 14, Ui.BRUME), Ui.margins(Ui.fill(), this, 18, 4));
        code = Ui.field(this, "K7QF-2M9X", 12);
        code.setTextSize(40);
        code.setGravity(Gravity.CENTER);
        code.setSingleLine(true);
        code.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        code.setTypeface(Ui.pixel(this)); // après setInputType, qui remet une police par défaut
        code.setImeOptions(EditorInfo.IME_ACTION_GO);
        code.setOnEditorActionListener((v, action, event) -> {
            submit();
            return true;
        });
        page.addView(code, Ui.fill());
        page.addView(Ui.text(this, "In the dashboard: Add a device → Application. The code works once and expires after 10 minutes.", 14, Ui.BRUME), Ui.margins(Ui.fill(), this, 6, 0));

        pair = Ui.button(this, "Pair", Ui.Kind.PRIMARY);
        pair.setOnClickListener(v -> submit());
        page.addView(pair, Ui.margins(Ui.fill(), this, 22, 18));

        terminal = new Terminal(this, Ui.mono(this));
        terminal.print("> waiting for a code", Ui.BRUME);
        page.addView(terminal, Ui.fill());

        setPage(scroll);

        server.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                refreshWarning();
            }
        });
        refreshWarning();
        (server.length() == 0 ? server : code).requestFocus();
    }

    private void refreshWarning() {
        String url = Api.normalizeServer(server.getText().toString());
        exposed.setVisibility(!url.isEmpty() && Api.isExposed(url) ? View.VISIBLE : View.GONE);
    }

    private void submit() {
        if (busy) return;
        final String url = Api.normalizeServer(server.getText().toString());
        String value = code.getText().toString().trim();
        if (url.isEmpty()) {
            terminal.type("! enter the server address", Ui.ALERTE_TEXTE);
            server.requestFocus();
            return;
        }
        if (value.isEmpty()) {
            terminal.type("! enter the pairing code", Ui.ALERTE_TEXTE);
            code.requestFocus();
            return;
        }
        busy = true;
        pair.setEnabled(false);
        pair.setAlpha(0.5f);
        terminal.type("> POST " + url + "/api/v1/pairing", Ui.BRUME);

        JSONObject body = new JSONObject();
        try {
            body.put("code", value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        new Api(url, null).post(this, "/api/v1/pairing", body, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                if (!"application".equals(json.optString("type"))) {
                    // Le code était un code d'agent : le serveur a créé un faux PC. À révoquer.
                    terminal.type("! this was an agent code, so the server created a PC named “" + json.optString("name")
                            + "”. Revoke it in the dashboard, then create an Application code.", Ui.ALERTE_TEXTE);
                    release();
                    return;
                }
                try {
                    Session.start(PairingActivity.this, new TokenStore.Pairing(url, json.optString("token"), json.optString("device_id"), json.optString("name")));
                } catch (Exception e) {
                    terminal.type("! could not store the token in the Android Keystore: " + e.getMessage(), Ui.ALERTE_TEXTE);
                    release();
                    return;
                }
                terminal.type("> paired as " + json.optString("name") + " [" + json.optString("device_id") + "]", Ui.CRAIE);
                terminal.pause(350);
                terminal.then(() -> {
                    Intent intent = new Intent(PairingActivity.this, BootActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    overridePendingTransition(0, 0);
                    finish();
                });
            }

            @Override
            public void failed(ApiException error) {
                String text;
                switch (error.code) {
                    case "INVALID_CODE":
                        text = "unknown, used or expired code. Create a new one in the dashboard.";
                        break;
                    case "TOO_MANY_ATTEMPTS":
                        text = "too many attempts. Wait a minute, then try again.";
                        break;
                    default:
                        text = error.getMessage();
                }
                terminal.type("! " + error.code + ": " + text, Ui.ALERTE_TEXTE);
                release();
            }
        });
    }

    private void release() {
        busy = false;
        pair.setEnabled(true);
        pair.setAlpha(1f);
    }
}
