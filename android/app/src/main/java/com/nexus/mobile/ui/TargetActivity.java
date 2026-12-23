package com.nexus.mobile.ui;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.CommandKey;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.data.UnlockKey;
import com.nexus.mobile.widget.BulletInfo;
import com.nexus.mobile.widget.DiamondButton;
import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;

import org.json.JSONObject;

import java.util.List;
import java.util.Locale;

/**
 * L'écran HACK, entre la carte et les commandes. Le PC est verrouillé : le serveur refuse toute
 * commande tant que le propriétaire du téléphone n'a pas donné son empreinte ou son code.
 *
 * On touche HACK, Android demande l'empreinte, et la clé du Keystore signe le défi du serveur
 * pendant que l'hexagone se remplit de blanc. Plein, il se montre un instant, puis vient la
 * coche cyan et le menu s'ouvre. Verrou coupé pour ce PC (LockSettingsActivity) : pas d'empreinte. Reverrouillé en cours de route (EXTRA_EXPIRED), l'écran rend la page d'où il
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
    private static final float CODE_DP = 44;
    private static final int CODE_MIN_DP = 18;
    private static final int CODE_MAX_DP = 36;
    private static final float CODE_SPACING = 0.2f;
    private static final float CODE_TOP_DP = 8;
    /** La fenêtre d'approbation reste ouverte 2 minutes sur le PC. */
    private static final long APPROVAL_MS = 120_000;

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;
    static final String EXTRA_EXPIRED = "expired";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refreshAgent;
    private Agent agent;
    private AgentLine header;
    private LinearLayout top;
    private BulletInfo facts;
    private HexBackdrop backdrop;
    private DiamondButton hack;
    private LinearLayout under;
    /** Le code de ce téléphone, à la place des lignes à puces tant que le PC ne le connaît pas. */
    private LinearLayout phoneCode;
    private TextView code;
    private HexLoader loader;
    private TextView status;
    private TextView hint;
    /** Début du remplissage de l'hexagone, ou -1. */
    private long fillStart = -1;
    private Sfx.Playing fillSound;
    /** L'hexagone plein s'est montré assez longtemps. */
    private boolean filled;
    /** Le serveur et le PC ont dit oui : la coche vient dès que filled. */
    private boolean opened;
    /** HACK touché : l'empreinte, puis le serveur, puis le menu. L'écran ne se redessine plus seul. */
    private boolean busy;
    private boolean resumed;
    /** Le serveur ne répond plus : on ne sait rien du PC. */
    private boolean unreachable;
    /** Ce que disent le status tag et le hint au repos. */
    private String restStatus = "LOCKED";
    private String restHint = "tap to unlock";
    private boolean denied;
    /** Quand la fenêtre du PC se ferme, ou -1. */
    private long approvalEnds = -1;
    private final Runnable countdown = this::paintCountdown;

    private final Runnable filling = new Runnable() {
        @Override
        public void run() {
            if (fillStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - fillStart) / (float) Timing.HOLD_MS);
            backdrop.setFill(p);
            say("> BREACHING · " + Math.round(p * PERCENT) + " %", "", Palette.CRAIE);
            if (p < 1) handler.postDelayed(this, Timing.FRAME_MS);
            else handler.postDelayed(full, Timing.FULL_HEX_MS);
        }
    };
    /** Sans réponse du serveur, l'hexagone reste plein jusque-là. */
    private final Runnable full = () -> {
        filled = true;
        if (opened) grant("ACCESS GRANTED");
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
        header = Chrome.header(this, agent);
        top.addView(header, Ui.fill());
        Chrome.addTag(this, top, Tags.of("Target"));
        facts = new BulletInfo(this, Ui.mono(this));
        facts.setPadding(side, 0, side, 0);
        top.addView(facts, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        phoneCode = Ui.column(this);
        phoneCode.setGravity(Gravity.CENTER);
        phoneCode.setPadding(side, 0, side, 0);
        TextView caption = Ui.mono(this, "CODE OF THIS PHONE", TextSize.LEGEND, Palette.BRUME);
        caption.setLetterSpacing(CODE_SPACING);
        caption.setGravity(Gravity.CENTER);
        phoneCode.addView(caption, Ui.fill());
        // La police pixel, comme sur le PC, à la taille qui tient sur une ligne
        code = new TextView(this);
        code.setTypeface(Ui.pixel(this));
        code.setTextColor(Palette.CRAIE);
        code.setGravity(Gravity.CENTER);
        code.setMaxLines(1);
        code.setIncludeFontPadding(false);
        code.setAutoSizeTextTypeUniformWithConfiguration(CODE_MIN_DP, CODE_MAX_DP, 1, TypedValue.COMPLEX_UNIT_DIP);
        phoneCode.addView(code, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, CODE_DP)), this, CODE_TOP_DP, 0));
        phoneCode.setVisibility(View.GONE);
        top.addView(phoneCode, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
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

        loader = new HexLoader(this);
        // INVISIBLE : il lui faut sa taille pour se placer
        loader.setVisibility(View.INVISIBLE);
        page.addView(loader, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL));

        hack = new DiamondButton(this, Ui.pixel(this));
        hack.set("UNLOCK", Palette.CRAIE);
        hack.showEdge();
        hack.setContentDescription("Unlock " + agent.name);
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
        loader.setTranslationY(y - loader.getHeight() / 2f);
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
        header.setInfo(unreachable ? "server unreachable" : Chrome.status(agent), !up);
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
            say("\\\\" + (agent.lock || denied ? restStatus : "SECURITY DISABLED"), restHint, denied ? Palette.ALERTE_TEXTE : Palette.CATEGORIE);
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
        confirmOwner("Unlock " + agent.name, "Confirm it is you", () -> {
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
        filled = false;
        fillStart = SystemClock.uptimeMillis();
        fillSound = Sfx.hold(this);
        handler.post(filling);
    }

    private void stopFill() {
        if (fillStart < 0) return;
        fillStart = -1;
        handler.removeCallbacks(filling);
        handler.removeCallbacks(full);
        fillSound.stop();
    }

    /** signature : null si le verrou de ce PC est coupé. */
    private void unlock(String signature) {
        Session.api().post(this, "/api/v1/unlock", Api.body("agent_id", agent.id, "signature", signature), new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                trust();
            }

            @Override
            public void failed(ApiException error) {
                refused(error);
            }
        });
    }

    // --- Le PC connaît-il ce téléphone ? --------------------------------------------------------

    /** Le serveur a ouvert le PC, mais le PC n'obéit qu'aux téléphones approuvés sur place. */
    private void trust() {
        if (Session.catalogue() == null || Session.catalogue().command(CommandIds.TRUST_PHONE) == null) {
            deny("update the server first");
            return;
        }
        Runner.run(this, agent.id, CommandIds.TRUST_PHONE, null, (command, error) -> {
            if (error != null) {
                refused(error);
            } else if (command.isFailed()) {
                deny("the PC did not answer · tap to try again");
            } else if (approved(command)) {
                opened = true;
                if (filled) grant("ACCESS GRANTED");
            } else {
                askPc();
            }
        });
    }

    private static boolean approved(Command command) {
        return command.result instanceof JSONObject && ((JSONObject) command.result).optBoolean("approved");
    }

    /** Premier déverrouillage de ce PC : le code s'affiche ici et dans la fenêtre du PC, où on l'approuve. */
    private void askPc() {
        try {
            code.setText(CommandKey.code());
        } catch (Exception e) {
            deny("this phone's key does not answer · tap to try again");
            return;
        }
        stopFill();
        backdrop.setFill(0);
        facts.setVisibility(View.GONE);
        phoneCode.setVisibility(View.VISIBLE);
        loader.setVisibility(View.VISIBLE);
        approvalEnds = SystemClock.elapsedRealtime() + APPROVAL_MS;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        paintCountdown();
        JSONObject name = Api.body("name", Session.pairing().name);
        Runner.run(this, agent.id, CommandIds.TRUST_PHONE, name, (command, error) -> {
            stopAsking();
            if (error != null) refused(error);
            else if (!command.isFailed() && approved(command)) grant("PHONE APPROVED");
            else if ("PHONE_REFUSED".equals(command.errorCode)) deny("REFUSED ON THE PC", "tap to ask again");
            else if ("APPROVAL_TIMEOUT".equals(command.errorCode)) deny("NO ANSWER ON THE PC", "tap to ask again");
            else if ("APPROVAL_BUSY".equals(command.errorCode)) deny("answer the window on the PC, then tap");
            else if ("APPROVAL_BLOCKED".equals(command.errorCode)) deny("too many requests · wait 10 minutes");
            else deny("tap to try again");
        });
    }

    private void paintCountdown() {
        long left = Math.max(0, approvalEnds - SystemClock.elapsedRealtime()) / 1000;
        say("\\\\WAITING FOR THE PC", String.format(Locale.ROOT, "same code on the PC? approve it there · %d:%02d", left / 60, left % 60), Palette.CRAIE);
        handler.postDelayed(countdown, Timing.CLOCK_TICK_MS);
    }

    private void stopAsking() {
        handler.removeCallbacks(countdown);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        loader.setVisibility(View.INVISIBLE);
        phoneCode.setVisibility(View.GONE);
        facts.setVisibility(View.VISIBLE);
    }

    private void refused(ApiException error) {
        if (handleRevoked(error)) return;
        if ("PAIR_AGAIN".equals(error.code)) {
            pairAgain();
            return;
        }
        if (isUnreachable(error)) unreachable = true;
        if ("TOO_MANY_ATTEMPTS".equals(error.code)) deny("too many attempts · wait a minute");
        else if ("AGENT_OUTDATED".equals(error.code)) deny("update the agent on the PC first");
        else if ("NOT_FOUND".equals(error.code)) deny("update the server first");
        else if (ApiException.TOO_SLOW.equals(error.code)) deny("too slow · tap to try again");
        else deny("tap to try again");
    }

    private void deny(String next) {
        deny("ACCESS DENIED", next);
    }

    private void deny(String line, String next) {
        stopFill();
        busy = false;
        denied = true;
        restStatus = line;
        restHint = next;
        Sfx.failure(this);
        paint();
    }

    /** Le serveur et le PC ont dit oui : la coche, puis le menu. */
    private void grant(String line) {
        fillStart = -1;
        backdrop.setFill(0);
        backdrop.setDone(true);
        Sfx.granted(this);
        say("\\\\" + line, "", Palette.CYAN);
        facts.set();
        handler.postDelayed(this::enter, Timing.GRANTED_CHECK_MS);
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
