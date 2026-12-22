package com.nexus.mobile.ui;

import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.data.UnlockKey;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;

import org.json.JSONObject;

/**
 * RÉGLAGES › FINGERPRINT LOCK : pour chaque PC, HACK demande l'empreinte (ON, par défaut) ou non.
 * Le réglage vit sur le serveur, pour ce téléphone et ce PC. Couper le verrou demande l'empreinte,
 * que le serveur vérifie ; le remettre ne demande rien.
 */
public class LockSettingsActivity extends NexusActivity {

    private static final float PAGE_TOP_DP = 16;
    private static final float PAD_X_DP = 20;
    private static final float PAD_BOTTOM_DP = 24;
    private static final float NOTE_BOTTOM_DP = 8;

    /** Une bascule attend l'empreinte ou le serveur : une seule à la fois. */
    private boolean busy;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!Session.open(this)) {
            finish();
            return;
        }
        LinearLayout page = Ui.column(this);
        page.setPadding(0, Ui.dp(this, PAGE_TOP_DP), 0, 0);
        Chrome.addTag(this, page, Tags.path("Settings", Tags.of("Fingerprint lock")));

        LinearLayout box = Ui.column(this);
        int pad = Ui.dp(this, PAD_X_DP);
        box.setPadding(pad, 0, pad, Ui.dp(this, PAD_BOTTOM_DP));
        box.addView(Ui.mono(this, "on = UNLOCK asks for your fingerprint or PIN\noff = a tap on UNLOCK is enough", TextSize.CAPTION, Palette.BRUME),
                Ui.margins(Ui.fill(), this, 0, NOTE_BOTTOM_DP));
        if (Session.agents().isEmpty()) box.addView(Ui.mono(this, "no PC yet", TextSize.CAPTION, Palette.BRUME), Ui.fill());
        for (Agent agent : Session.agents()) {
            LinearLayout slot = Ui.column(this);
            show(slot, agent);
            box.addView(slot, Ui.fill());
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setPage(page);
    }

    /** La ligne d'un PC, redessinée après chaque bascule : elle dit toujours l'état réel. */
    private void show(LinearLayout slot, Agent agent) {
        slot.removeAllViews();
        slot.addView(Options.toggle(this, agent.name, agent.lock ? "Asks at UNLOCK, and after 5 min idle" : "Never asks", agent.lock,
                on -> change(slot, agent, on)), Ui.fill());
    }

    private void change(LinearLayout slot, Agent agent, boolean on) {
        if (busy) {
            show(slot, agent);
            return;
        }
        busy = true;
        if (on) {
            send(slot, agent, true, null);
            return;
        }
        confirmOwner("Turn off the lock", agent.name, () -> signChallenge(UnlockKey.LOCK_OFF, agent.id, new Signed() {
            @Override
            public void signed(String signature) {
                send(slot, agent, false, signature);
            }

            @Override
            public void failed(ApiException error) {
                refused(slot, agent, error);
            }
        }), () -> {
            settle(slot, agent);
            toast("Not confirmed. The lock stays on.");
        });
    }

    private void send(LinearLayout slot, Agent agent, boolean on, String signature) {
        Session.api().put(this, "/api/v1/unlock/lock", Api.body("agent_id", agent.id, "on", on, "signature", signature), new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                agent.lock = on;
                // La carte a pu recharger la liste entre-temps
                Agent known = Session.agent(agent.id);
                if (known != null) known.lock = on;
                settle(slot, agent);
            }

            @Override
            public void failed(ApiException error) {
                refused(slot, agent, error);
            }
        });
    }

    private void refused(LinearLayout slot, Agent agent, ApiException error) {
        if (handleRevoked(error)) return;
        if ("PAIR_AGAIN".equals(error.code)) {
            pairAgain();
            return;
        }
        Sfx.failure(this);
        settle(slot, agent);
        toast("NOT_FOUND".equals(error.code) ? "Update the server first." : error.getMessage());
    }

    /** L'état réel, une fois le rail arrivé. */
    private void settle(LinearLayout slot, Agent agent) {
        busy = false;
        slot.postDelayed(() -> show(slot, agent), Timing.RAIL_SWITCH_MS);
    }
}
