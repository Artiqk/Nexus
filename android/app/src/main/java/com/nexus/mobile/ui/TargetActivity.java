package com.nexus.mobile.ui;

import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.data.UnlockKey;
import com.nexus.mobile.widget.DiamondButton;
import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;
import com.nexus.mobile.widget.TypedLines;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/**
 * L'écran HACK, entre la carte et les commandes. Le PC est verrouillé : le serveur refuse toute
 * commande tant que le propriétaire du téléphone n'a pas donné son empreinte ou son code.
 *
 * On maintient HACK, l'hexagone se remplit de blanc, Android demande l'empreinte, et la clé du
 * Keystore signe le défi du serveur. Le profil du PC s'écrit alors au-dessus de l'hexagone, puis
 * le menu s'ouvre. Reverrouillé en cours de route (EXTRA_EXPIRED), l'écran rend la page d'où il
 * vient au lieu d'ouvrir le menu.
 */
public class TargetActivity extends NexusActivity {

    private static final float SIDE_DP = 20;
    private static final float UNDER_TOP_DP = 14;
    private static final float STATUS_SP = 22;
    private static final float HINT_TOP_DP = 6;
    /** L'en-tête, l'étiquette et les lignes à puces ; puis, sous le losange, le status tag et le hint. */
    private static final float ROOM_ABOVE_DP = 170;
    private static final float ROOM_BELOW_DP = 72;
    private static final int PERCENT = 100;
    private static final int CONFIRM = 8;

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;
    static final String EXTRA_EXPIRED = "expired";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refreshAgent;
    private final Runnable enter = this::enter;
    private Agent agent;
    private TextView online;
    private LinearLayout top;
    private TypedLines facts;
    private HexBackdrop backdrop;
    private DiamondButton hack;
    private LinearLayout under;
    private TextView status;
    private TextView hint;
    private long holdStart = -1;
    private Sfx.Playing holdSound;
    /** Maintien fini : l'empreinte, puis le serveur, puis le menu. L'écran ne se redessine plus seul. */
    private boolean busy;
    private boolean resumed;
    /** Le serveur ne répond plus : on ne sait rien du PC. */
    private boolean unreachable;
    /** Ce que disent le status tag et le hint au repos. */
    private String restStatus = "LOCKED";
    private String restHint = "hold to hack";
    private boolean denied;

    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            backdrop.setFill(p);
            say("> BREACHING · " + Math.round(p * PERCENT) + " %", "release to cancel", Palette.CRAIE);
            if (p < 1) {
                handler.postDelayed(this, Timing.FRAME_MS);
                return;
            }
            holdStart = -1;
            busy = true;
            hack.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            hint.setText("");
            confirmOwner();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String id = getIntent().getStringExtra(EXTRA_ID);
        agent = id == null || !Session.open(this) ? null : Session.agent(id);
        if (agent == null) {
            startActivity(new Intent(this, BootActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        if (expired()) restStatus = "SESSION EXPIRED";
        FrameLayout page = new FrameLayout(this);
        int side = Ui.dp(this, SIDE_DP);

        // En haut, jusqu'à la pointe du hex : le PC, l'étiquette, et les lignes à puces
        top = Ui.column(this);
        LinearLayout header = Chrome.header(this, agent);
        online = Chrome.subtitle(header);
        top.addView(header, Ui.fill());
        Chrome.addTag(this, top, Tags.of("Target"));
        facts = new TypedLines(this, Ui.mono(this));
        facts.setPadding(side, 0, side, 0);
        top.addView(facts, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        page.addView(top, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        // Un repère vide au centre : le fond y pose le main hex
        View center = new View(this);
        page.addView(center, new FrameLayout.LayoutParams(1, 1, Gravity.CENTER));
        // Sur un petit écran, il se décale pour laisser leur place aux lignes et au losange
        View room = new View(this);
        FrameLayout.LayoutParams roomParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        roomParams.topMargin = Ui.dp(this, ROOM_ABOVE_DP);
        roomParams.bottomMargin = Math.round(Hex.tile(this)) + Ui.dp(this, ROOM_BELOW_DP);
        page.addView(room, roomParams);

        hack = new DiamondButton(this, Ui.pixel(this));
        hack.set("HACK", Palette.CRAIE);
        hack.setContentDescription("Hold to hack " + agent.name);
        hack.setOnTouchListener(this::touch);
        // Lecteur d'écran : le double toucher vaut le maintien, l'empreinte reste demandée
        hack.setOnClickListener(v -> press());
        page.addView(hack, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));

        under = Ui.column(this);
        under.setPadding(side, 0, side, 0);
        status = Ui.title(this, "", STATUS_SP, Palette.CATEGORIE);
        status.setGravity(Gravity.CENTER);
        under.addView(status, Ui.fill());
        hint = Ui.mono(this, "", TextSize.CAPTION, Palette.CRAIE);
        hint.setGravity(Gravity.CENTER);
        under.addView(hint, Ui.margins(Ui.fill(), this, HINT_TOP_DP, 0));
        page.addView(under, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        backdrop = new HexBackdrop(this);
        backdrop.setFillColor(Palette.CRAIE);
        backdrop.follow(page, center, center, room);
        page.getViewTreeObserver().addOnPreDrawListener(() -> {
            place();
            return true;
        });
        setPage(page);
        paint();
    }

    private boolean expired() {
        return getIntent().getBooleanExtra(EXTRA_EXPIRED, false);
    }

    /** Tout se range autour du main hex ; sans losange, le status tag vient juste dessous. */
    private void place() {
        float y = backdrop.mainY();
        if (Float.isNaN(y)) return;
        int above = Math.round(y - backdrop.radius());
        if (top.getLayoutParams().height != above) {
            top.getLayoutParams().height = above;
            top.requestLayout();
        }
        float below = y + backdrop.radius();
        hack.setTranslationY(below);
        under.setTranslationY(below + (hack.getVisibility() == View.VISIBLE ? hack.getHeight() : 0) + Ui.dp(this, UNDER_TOP_DP));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        resumed = true;
        // Le verrouillage d'écran a pu être posé dans les réglages entre-temps
        paint();
        refreshAgent();
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(refresh);
        cancelHold();
        super.onPause();
    }

    /** Retour sans déverrouiller : la page d'avant reviendrait aussitôt ici, donc on rentre à la carte. */
    @Override
    public void onBackPressed() {
        if (expired()) startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        super.onBackPressed();
    }

    // --- Au repos -----------------------------------------------------------------------------

    private void say(String line, String next, int color) {
        status.setText(line);
        status.setTextColor(color);
        hint.setText(next);
    }

    /** L'écran au repos : hors ligne, serveur perdu, téléphone sans verrouillage, ou prêt. */
    private void paint() {
        if (busy || holdStart >= 0) return;
        boolean up = agent.isOnline() && !unreachable;
        boolean secure = UnlockKey.phoneIsSecure(this);
        online.setText(unreachable ? "server unreachable" : Chrome.status(agent));
        online.setTextColor(up ? Palette.BRUME : Palette.ALERTE_TEXTE);
        facts.set(version(), secure ? "locked · fingerprint or pin" : "no screen lock on this phone");
        backdrop.setFill(0);
        backdrop.setDown(!up);
        hack.setBusy(false);
        hack.setVisibility(up && secure ? View.VISIBLE : View.INVISIBLE);
        under.setOnClickListener(null);
        under.setClickable(false);
        if (unreachable) {
            say("\\\\UNREACHABLE", "retrying", Palette.ALERTE_TEXTE);
        } else if (!up) {
            say("\\\\OFFLINE", "unlocks when it comes back", Palette.ALERTE_TEXTE);
        } else if (!secure) {
            say("\\\\LOCKED", "set a screen lock in Android settings", Palette.ALERTE_TEXTE);
            under.setOnClickListener(v -> openSecurity(this));
        } else {
            say("\\\\" + restStatus, restHint, denied ? Palette.ALERTE_TEXTE : Palette.CATEGORIE);
        }
    }

    /** Les réglages d'Android où poser un verrouillage d'écran. */
    static void openSecurity(NexusActivity activity) {
        Sfx.select(activity);
        try {
            activity.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
        } catch (ActivityNotFoundException e) {
            activity.toast("Open Android settings, Security.");
        }
    }

    private String version() {
        return agent.version == null || agent.version.isEmpty() ? null : "agent " + agent.version;
    }

    private void refreshAgent() {
        handler.removeCallbacks(refresh);
        // Appairage oublié (pairAgain) : plus d'API avant même onPause
        if (isFinishing()) return;
        Session.api().get(this, "/api/v1/agents", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                List<Agent> list = Agent.list(body);
                Session.setAgents(list);
                for (Agent a : list) if (a.id.equals(agent.id)) agent = a;
                unreachable = false;
                paint();
                if (resumed) handler.postDelayed(refresh, Timing.AGENT_REFRESH_MS);
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                if (isUnreachable(error)) unreachable = true;
                paint();
                if (resumed) handler.postDelayed(refresh, Timing.AGENT_REFRESH_MS);
            }
        });
    }

    /** Pas de réponse du serveur (réseau, mauvaise adresse, serveur arrêté). */
    private static boolean isUnreachable(ApiException error) {
        return ApiException.NETWORK.equals(error.code) || ApiException.BAD_RESPONSE.equals(error.code);
    }

    // --- HACK ---------------------------------------------------------------------------------

    private boolean touch(View v, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!hack.inside(event.getX(), event.getY())) return false;
                press();
                return true;
            case MotionEvent.ACTION_MOVE:
                // Sorti du losange : annulé, comme un doigt levé
                if (!hack.inside(event.getX(), event.getY())) cancelHold();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                cancelHold();
                return true;
            default:
                return true;
        }
    }

    private void press() {
        if (busy || holdStart >= 0) return;
        holdStart = SystemClock.uptimeMillis();
        hack.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        hack.setBusy(true);
        holdSound = Sfx.hold(this);
        handler.post(holding);
    }

    private void cancelHold() {
        if (holdStart < 0) return;
        holdStart = -1;
        handler.removeCallbacks(holding);
        holdSound.stop();
        paint();
    }

    /** Android demande l'empreinte ou le code du téléphone, à sa façon. */
    private void confirmOwner() {
        String title = "Hack " + agent.name;
        String why = "Confirm it is you";
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // L'écran de code d'Android, qui propose aussi l'empreinte
            Intent confirm = getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent(title, why);
            if (confirm == null) deny("hold to try again");
            else startActivityForResult(confirm, CONFIRM);
            return;
        }
        new BiometricPrompt.Builder(this)
                .setTitle(title)
                .setSubtitle(why)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
                .authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        askChallenge();
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence message) {
                        deny("hold to try again");
                    }
                });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != CONFIRM) return;
        if (result == RESULT_OK) askChallenge();
        else deny("hold to try again");
    }

    /** Le défi vient après l'empreinte : la clé n'est utilisable que quelques secondes. */
    private void askChallenge() {
        post("/api/v1/unlock/challenge", null, new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                String signature;
                try {
                    signature = UnlockKey.sign(Session.pairing().deviceId, agent.id, body.optString("challenge"));
                } catch (android.security.keystore.UserNotAuthenticatedException e) {
                    // Le serveur a mis trop longtemps à répondre
                    deny("too slow · hold to try again");
                    return;
                } catch (Exception e) {
                    // La clé est perdue : le verrouillage du téléphone a été retiré puis remis
                    pairAgain();
                    return;
                }
                post("/api/v1/unlock", signature, new Api.Callback() {
                    @Override
                    public void done(JSONObject opened) {
                        grant();
                    }

                    @Override
                    public void failed(ApiException error) {
                        refused(error);
                    }
                });
            }

            @Override
            public void failed(ApiException error) {
                refused(error);
            }
        });
    }

    private void post(String path, String signature, Api.Callback callback) {
        JSONObject body = new JSONObject();
        try {
            body.put("agent_id", agent.id);
            body.put("signature", signature);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        Session.api().post(this, path, body, callback);
    }

    private void refused(ApiException error) {
        if (handleRevoked(error)) return;
        if ("PAIR_AGAIN".equals(error.code)) {
            pairAgain();
            return;
        }
        if (isUnreachable(error)) unreachable = true;
        if ("TOO_MANY_ATTEMPTS".equals(error.code)) deny("too many attempts · wait a minute");
        else if ("NOT_FOUND".equals(error.code)) deny("update the server first");
        else deny("hold to try again");
    }

    private void deny(String next) {
        busy = false;
        denied = true;
        restStatus = "ACCESS DENIED";
        restHint = next;
        Sfx.failure(this);
        paint();
    }

    /** Le serveur a ouvert ce PC à ce téléphone : la coche, le profil qui s'écrit, puis le menu. */
    private void grant() {
        backdrop.setFill(0);
        backdrop.setDone(true);
        Sfx.granted(this);
        say("\\\\ACCESS GRANTED", "", Palette.CYAN);
        facts.set();
        if (expired() || !agent.commands.contains(CommandIds.PROFILE)) {
            handler.postDelayed(enter, Timing.GRANTED_CHECK_MS);
            return;
        }
        // Un PC lent ne retient pas le menu
        handler.postDelayed(enter, Timing.PROFILE_WAIT_MS);
        Runner.run(this, agent.id, CommandIds.PROFILE, null, (command, error) -> {
            if (error != null && handleRevoked(error)) return;
            boolean ok = command != null && !command.isFailed() && command.result instanceof JSONObject;
            handler.removeCallbacks(enter);
            Runnable then = () -> handler.postDelayed(enter, Timing.FACTS_READ_MS);
            if (ok) type((JSONObject) command.result, then);
            else facts.type(then, version(), "profile unavailable");
        });
    }

    /** Qui est là, où est le PC, et son agent. */
    private void type(JSONObject profile, Runnable then) {
        JSONObject session = part(profile, "session");
        JSONObject network = part(profile, "network");
        long idle = session.optLong("idle_seconds", -1);
        long up = session.optLong("uptime_seconds", -1);
        facts.type(then,
                join(text(session, "user"),
                        !session.has("locked") ? null : session.optBoolean("locked") ? "locked" : "unlocked",
                        idle < Format.MINUTE_S ? null : "idle " + Format.span(idle * Format.SECOND_MS)),
                join(text(network, "ipv4"), up < 0 ? null : "up " + Format.span(up * Format.SECOND_MS)),
                version());
    }

    private static JSONObject part(JSONObject profile, String key) {
        JSONObject value = profile.optJSONObject(key);
        return value == null ? new JSONObject() : value;
    }

    private static String text(JSONObject json, String key) {
        return json.isNull(key) ? null : json.optString(key);
    }

    /** Les morceaux non vides, séparés par « · ». */
    private static String join(String... parts) {
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isEmpty()) continue;
            if (out.length() > 0) out.append(" · ");
            out.append(part);
        }
        return out.toString();
    }

    private void enter() {
        if (isFinishing()) return;
        // Session expirée : la page d'où l'on vient est toujours dessous
        if (!expired()) {
            startActivity(new Intent(this, SimpleActivity.class).putExtra(EXTRA_ID, agent.id).putExtra(SimpleActivity.EXTRA_INTRO, true));
            overridePendingTransition(0, 0);
        }
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
