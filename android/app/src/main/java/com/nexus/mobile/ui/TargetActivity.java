package com.nexus.mobile.ui;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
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

import org.json.JSONObject;

import java.util.List;

/**
 * L'écran HACK, entre la carte et les commandes. Le PC est verrouillé : le serveur refuse toute
 * commande tant que le propriétaire du téléphone n'a pas donné son empreinte ou son code.
 *
 * On touche HACK, Android demande l'empreinte, et la clé du Keystore signe le défi du serveur
 * pendant que l'hexagone se remplit de blanc. Le profil du PC s'écrit alors au-dessus de
 * l'hexagone, puis le menu s'ouvre. Verrou coupé pour ce PC (LockSettingsActivity) : pas d'empreinte. Reverrouillé en cours de route (EXTRA_EXPIRED), l'écran rend la page d'où il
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
    /** Début du remplissage de l'hexagone, ou -1. */
    private long fillStart = -1;
    private Sfx.Playing fillSound;
    /** Le serveur a dit oui : la coche vient dès que l'hexagone est plein. */
    private boolean opened;
    /** HACK touché : l'empreinte, puis le serveur, puis le menu. L'écran ne se redessine plus seul. */
    private boolean busy;
    private boolean resumed;
    /** Le serveur ne répond plus : on ne sait rien du PC. */
    private boolean unreachable;
    /** Ce que disent le status tag et le hint au repos. */
    private String restStatus = "LOCKED";
    private String restHint = "tap to hack";
    private boolean denied;

    private final Runnable filling = new Runnable() {
        @Override
        public void run() {
            if (fillStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - fillStart) / (float) Timing.HOLD_MS);
            backdrop.setFill(p);
            say("> BREACHING · " + Math.round(p * PERCENT) + " %", "", Palette.CRAIE);
            if (p < 1) handler.postDelayed(this, Timing.FRAME_MS);
            else if (opened) grant();
            // Sinon l'hexagone reste plein jusqu'à la réponse du serveur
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
        hack.setContentDescription("Hack " + agent.name);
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
        if (busy) return;
        boolean up = agent.isOnline() && !unreachable;
        // Verrou coupé : rien à demander au téléphone
        boolean secure = !agent.lock || UnlockKey.phoneIsSecure(this);
        online.setText(unreachable ? "server unreachable" : Chrome.status(agent));
        online.setTextColor(up ? Palette.BRUME : Palette.ALERTE_TEXTE);
        facts.set(version(), !agent.lock ? "lock off · no fingerprint" : secure ? "locked · fingerprint or pin" : "no screen lock on this phone");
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
            say("\\\\" + (agent.lock || denied ? restStatus : "LOCK OFF"), restHint, denied ? Palette.ALERTE_TEXTE : Palette.CATEGORIE);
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

    private void press() {
        if (busy) return;
        busy = true;
        hack.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        hack.setBusy(true);
        hint.setText("");
        if (!agent.lock) {
            fill();
            unlock(null);
            return;
        }
        confirmOwner("Hack " + agent.name, "Confirm it is you", () -> {
            fill();
            signChallenge(UnlockKey.UNLOCK, agent.id, new Signed() {
                @Override
                public void signed(String signature) {
                    unlock(signature);
                }

                @Override
                public void failed(ApiException error) {
                    refused(error);
                }
            });
        }, () -> deny("tap to try again"));
    }

    /** L'hexagone se remplit tout seul, pendant que le serveur vérifie. */
    private void fill() {
        opened = false;
        fillStart = SystemClock.uptimeMillis();
        fillSound = Sfx.hold(this);
        handler.post(filling);
    }

    private void stopFill() {
        if (fillStart < 0) return;
        fillStart = -1;
        handler.removeCallbacks(filling);
        fillSound.stop();
    }

    /** signature : null si le verrou de ce PC est coupé. */
    private void unlock(String signature) {
        Session.api().post(this, "/api/v1/unlock", Api.body("agent_id", agent.id, "signature", signature), new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                opened = true;
                if (backdrop.isFull()) grant();
            }

            @Override
            public void failed(ApiException error) {
                refused(error);
            }
        });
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
        else if (ApiException.TOO_SLOW.equals(error.code)) deny("too slow · tap to try again");
        else deny("tap to try again");
    }

    private void deny(String next) {
        stopFill();
        busy = false;
        denied = true;
        restStatus = "ACCESS DENIED";
        restHint = next;
        Sfx.failure(this);
        paint();
    }

    /** Le serveur a ouvert ce PC à ce téléphone : la coche, le profil qui s'écrit, puis le menu. */
    private void grant() {
        fillStart = -1;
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
