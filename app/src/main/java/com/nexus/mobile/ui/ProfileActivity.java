package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;

import org.json.JSONObject;

import java.util.Locale;

/**
 * PROFILER : tout le profil d'un PC en trois blocs (système, session, réseau), d'une seule
 * commande « profile ». Le chargeur pendant la lecture, puis la fiche et « Run again ».
 */
public class ProfileActivity extends NexusActivity {

    public static final String EXTRA_ID = "agent_id";
    private static final int SLASHES = 0xFF3A4046;

    private Agent agent;
    private TextView subtitle;
    private View waiting;
    private ScrollView results;
    private LinearLayout blocks;
    private TextView status;
    private boolean busy;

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
        LinearLayout page = Ui.column(this);
        LinearLayout top = HudActivity.header(this, "Profiler", agent.name.toUpperCase(Locale.ROOT));
        subtitle = (TextView) ((LinearLayout) top.getChildAt(1)).getChildAt(1);
        page.addView(top, Ui.fill());

        FrameLayout body = new FrameLayout(this);
        LinearLayout wait = Ui.column(this);
        wait.setGravity(Gravity.CENTER_HORIZONTAL);
        HexLoader loader = new HexLoader(this);
        LinearLayout.LayoutParams loaderParams = Ui.wrap();
        loaderParams.gravity = Gravity.CENTER_HORIZONTAL;
        wait.addView(loader, loaderParams);
        TextView waitText = Ui.mono(this, "> profiling " + agent.name, 12, Ui.BRUME);
        waitText.setGravity(Gravity.CENTER);
        wait.addView(waitText, Ui.margins(Ui.fill(), this, 18, 0));
        waiting = wait;
        body.addView(wait, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        results = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, 20);
        content.setPadding(pad, Ui.dp(this, 4), pad, Ui.dp(this, 32));
        blocks = Ui.column(this);
        content.addView(blocks, Ui.fill());
        status = Ui.mono(this, "", 12, Ui.BRUME);
        content.addView(status, Ui.margins(Ui.fill(), this, 10, 14));
        TextView again = Ui.button(this, "Run again", Ui.Kind.PRIMARY);
        again.setOnClickListener(v -> load());
        content.addView(again, Ui.wrap());
        results.addView(content);
        body.addView(results, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        page.addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        new HexBackdrop(this).follow(page, loader);
        setPage(page);
        load();
    }

    private void load() {
        if (busy) return;
        busy = true;
        results.setVisibility(View.GONE);
        waiting.setVisibility(View.VISIBLE);
        Sfx.send(this);
        final long at = System.currentTimeMillis();
        Runner.run(this, agent.id, Profiler.COMMAND, null, (Command command, ApiException error) -> {
            busy = false;
            if (error != null && handleRevoked(error)) return;
            waiting.setVisibility(View.GONE);
            results.setVisibility(View.VISIBLE);
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                Sfx.success(this);
                show((JSONObject) command.result);
                subtitle.setText(agent.name.toUpperCase(Locale.ROOT) + " · " + Format.duration(System.currentTimeMillis() - at).toUpperCase(Locale.ROOT));
                Ui.gone(status, true);
            } else {
                Sfx.failure(this);
                blocks.removeAllViews();
                String why = command != null ? command.errorCode + " · " + command.errorMessage : error != null ? error.getMessage() : "no answer";
                status.setTextColor(Ui.ALERTE_TEXTE);
                status.setText("> profile failed\n> " + why);
                Ui.gone(status, false);
            }
        });
    }

    private void show(JSONObject profile) {
        blocks.removeAllViews();
        for (Profiler.Section section : Profiler.sections(agent, profile)) {
            TextView slashes = Ui.mono(this, "////////////////////", 11, SLASHES);
            slashes.setSingleLine(true);
            blocks.addView(slashes, Ui.margins(Ui.fill(), this, 18, 0));
            blocks.addView(Ui.title(this, section.title, 30, Ui.CRAIE), Ui.fill());
            View rule = new View(this);
            rule.setBackgroundColor(Ui.ACIER);
            blocks.addView(rule, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)), this, 2, 6));
            TableLayout table = new TableLayout(this);
            table.setColumnShrinkable(1, true);
            for (Profiler.Fact fact : section.facts) {
                TableRow row = new TableRow(this);
                TextView key = Ui.mono(this, fact.key, 11, Ui.BRUME);
                key.setPadding(0, Ui.dp(this, 4), Ui.dp(this, 18), Ui.dp(this, 4));
                TextView value = Ui.mono(this, fact.value, 13, fact.alert ? Ui.ALERTE_TEXTE : Ui.CRAIE);
                value.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
                row.addView(key);
                row.addView(value);
                table.addView(row);
            }
            blocks.addView(table, Ui.fill());
        }
    }
}
