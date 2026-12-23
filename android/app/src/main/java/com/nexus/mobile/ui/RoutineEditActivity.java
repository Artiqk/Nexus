package com.nexus.mobile.ui;

import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Routine;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexCheck;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

/**
 * L'éditeur d'une routine, un écran-outil comme FILES : son nom, ses étapes, deux options, et
 * le losange SAVE. Toucher une étape la choisit : UP, DOWN et REMOVE paraissent au-dessus du
 * losange. DELETE rend le losange rouge, à tenir 0,5 s. Rien ne part avant SAVE : quitter avec
 * des changements prévient d'abord.
 */
public class RoutineEditActivity extends NexusActivity {

    static final String EXTRA_DELETED = "deleted";
    /** Le nom montré dans les path tags tant que la routine n'en a pas. */
    private static final String UNNAMED = "NEW";
    private static final int ADD_STEP = 8;
    private static final float PAD_X_DP = 20;
    private static final float PAD_BOTTOM_DP = 12;
    private static final float TAG_SP = 26;
    private static final float TOOLS_DP = 8;
    private static final float TOOL_GAP_DP = 6;
    private static final float SECTION_TOP_DP = 14;
    private static final float ROW_DP = 36;
    /** HexCheck garde une marge à gauche : on la rattrape pour l'aligner sur les étiquettes. */
    private static final float CHECK_LEFT_DP = -12;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Routine routine;
    /** La routine telle qu'elle est sur le serveur, et telle qu'on a prévenu qu'elle serait perdue. */
    private String kept;
    private String warned;
    private EditText name;
    private LinearLayout steps;
    private TextView add;
    private LinearLayout stepTools;
    private ActionZone zone;
    /** L'étape choisie, ou -1. */
    private int chosen = -1;
    private boolean deleteArmed;
    private boolean busy;
    private long holdStart = -1;
    private Sfx.Playing holdSound;
    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            zone.holding("hold to delete · " + routine.name, p);
            if (p < 1) {
                handler.postDelayed(this, Timing.FRAME_MS);
                return;
            }
            holdStart = -1;
            delete();
        }
    };

    static Intent intent(NexusActivity from, Routine routine) {
        return new Intent(from, RoutineEditActivity.class)
                .putExtra(EXTRA_AGENT, routine.agentId)
                .putExtra(RoutineActivity.EXTRA_ROUTINE, routine.toJson().toString());
    }

    static void open(NexusActivity from, Routine routine) {
        from.startActivity(intent(from, routine));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        try {
            routine = new Routine(new JSONObject(getIntent().getStringExtra(RoutineActivity.EXTRA_ROUTINE)));
        } catch (JSONException | NullPointerException e) {
            finish();
            return;
        }
        Agent agent = Session.agent(routine.agentId);
        if (agent == null || Session.catalogue() == null) {
            finish();
            return;
        }
        kept = routine.toJson().toString();
        LinearLayout page = Ui.column(this);
        page.addView(Chrome.header(this, agent), Ui.fill());
        int pad = Ui.dp(this, PAD_X_DP);

        LinearLayout bar = Ui.column(this);
        bar.setPadding(pad, 0, pad, 0);
        TextView tag = new TextView(this);
        Tags.style(tag, TAG_SP);
        tag.setText(Tags.path(SimpleMenu.ROUTINES_LABEL, routine.name.isEmpty() ? UNNAMED : Catalogue.tagOf(routine.name)));
        bar.addView(tag, Ui.fill());
        Chrome.addClose(this, tag, () -> {
            Sfx.select(this);
            leave();
        });
        add = Tags.tool(this, "ADD STEP", "plus_circled", v -> addStep());
        View delete = new Space(this);
        if (routine.id > 0) {
            TextView tool = Tags.tool(this, "DELETE", "trash", v -> armDelete());
            tool.setTextColor(Palette.ALERTE_SUR_BLANC);
            Tags.icon(tool, "trash");
            delete = tool;
        }
        bar.addView(tools(add, delete, new Space(this)), Ui.margins(Ui.fill(), this, TOOLS_DP, TOOLS_DP));
        page.addView(bar, Ui.fill());

        LinearLayout box = Ui.column(this);
        box.setPadding(pad, 0, pad, Ui.dp(this, PAD_BOTTOM_DP));
        box.addView(Tags.section(this, "NAME"), Ui.wrap());
        name = Ui.field(this, "Movie, Leaving, Night…", Routine.NAME_MAX);
        name.setText(routine.name);
        name.setSingleLine(true);
        box.addView(name, Ui.fill());
        box.addView(Tags.section(this, "STEPS"), Ui.margins(Ui.wrap(), this, SECTION_TOP_DP, 0));
        steps = Ui.column(this);
        box.addView(steps, Ui.fill());
        box.addView(Tags.section(this, "OPTIONS"), Ui.margins(Ui.wrap(), this, SECTION_TOP_DP, 0));
        box.addView(check("STOP AT THE FIRST FAILURE", routine.stopOnFailure, on -> routine.stopOnFailure = on), checkParams());
        box.addView(check("WAIT 2 S BETWEEN STEPS", routine.waitBetween, on -> routine.waitBetween = on), checkParams());
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // L'étape choisie : trois étiquettes-boutons au-dessus du losange
        stepTools = tools(Tags.tool(this, "↑ UP", null, v -> move(-1)),
                Tags.tool(this, "↓ DOWN", null, v -> move(1)),
                Tags.tool(this, "REMOVE", "trash", v -> remove()));
        LinearLayout.LayoutParams toolParams = Ui.margins(Ui.fill(), this, TOOLS_DP, 0);
        toolParams.leftMargin = pad;
        toolParams.rightMargin = pad;
        page.addView(stepTools, toolParams);

        zone = new ActionZone(this);
        zone.onTap(() -> {
            if (!deleteArmed) save();
        });
        zone.onHold(this::touchDelete);
        page.addView(zone.view(), Ui.fill());
        new HexBackdrop(this).alignAbove(page, zone.diamond());
        setPage(page);
        choose(-1);
    }

    /** Trois places égales : des étiquettes-boutons, ou du vide. */
    private LinearLayout tools(View... views) {
        LinearLayout row = Ui.row(this);
        for (int i = 0; i < views.length; i++) {
            LinearLayout.LayoutParams params = Ui.weight(1);
            if (i > 0) params.leftMargin = Ui.dp(this, TOOL_GAP_DP);
            row.addView(views[i], params);
        }
        return row;
    }

    private HexCheck check(String label, boolean on, HexCheck.Listener listener) {
        HexCheck check = new HexCheck(this, label, Ui.pixel(this));
        check.setChecked(on, false);
        check.setListener(listener);
        return check;
    }

    private LinearLayout.LayoutParams checkParams() {
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = Ui.dp(this, CHECK_LEFT_DP);
        return params;
    }

    // --- Les étapes -----------------------------------------------------------------------------

    /** Repeint les étapes avec celle-ci choisie (-1 : aucune), et le losange SAVE. */
    private void choose(int position) {
        chosen = position;
        deleteArmed = false;
        steps.removeAllViews();
        for (int i = 0; i < routine.steps.size(); i++) {
            final int at = i;
            StepRow row = new StepRow(this, i, routine.steps.get(i), ROW_DP);
            row.rest(i == chosen);
            row.setBackgroundColor(i == chosen ? Palette.CRAIE : Palette.TRANSPARENT);
            row.setOnClickListener(v -> {
                if (busy) return;
                Sfx.select(this);
                choose(at == chosen ? -1 : at);
            });
            steps.addView(row, Ui.fill());
        }
        add.setVisibility(routine.steps.size() >= Routine.STEPS_MAX ? View.INVISIBLE : View.VISIBLE);
        Ui.gone(stepTools, chosen < 0);
        offerSave();
        // UP, DOWN et REMOVE prennent de la place : l'étape choisie reste en vue
        if (chosen >= 0) steps.post(this::showChosen);
    }

    private void showChosen() {
        if (chosen < 0) return;
        View row = steps.getChildAt(chosen);
        row.requestRectangleOnScreen(new Rect(0, 0, row.getWidth(), row.getHeight()), true);
    }

    private void offerSave() {
        String hint = routine.steps.isEmpty() ? "add at least one step" : "tap a step to move or remove it";
        if (chosen >= 0) hint = "step " + (chosen + 1) + " · " + ((StepRow) steps.getChildAt(chosen)).label.toLowerCase(Locale.ROOT);
        zone.offer("SAVE", "Save", false, hint);
    }

    private void move(int by) {
        int to = chosen + by;
        if (busy || to < 0 || to >= routine.steps.size()) return;
        Sfx.select(this);
        routine.steps.add(to, routine.steps.remove(chosen));
        choose(to);
    }

    private void remove() {
        if (busy) return;
        Sfx.select(this);
        routine.steps.remove(chosen);
        choose(-1);
    }

    private void addStep() {
        if (busy) return;
        Sfx.select(this);
        String called = name.getText().toString().trim();
        startActivityForResult(new Intent(this, RoutineStepActivity.class)
                .putExtra(EXTRA_AGENT, routine.agentId)
                .putExtra(RoutineStepActivity.EXTRA_TITLE, called.isEmpty() ? UNNAMED : called), ADD_STEP);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != ADD_STEP) {
            super.onActivityResult(request, result, data);
            return;
        }
        if (result != RESULT_OK || data == null) return;
        try {
            JSONObject json = new JSONObject(data.getStringExtra(RoutineStepActivity.EXTRA_STEP));
            routine.steps.add(new Routine.Step(json.optString("cmd_id"), json.optJSONObject("parameters"), json.optString("note", "")));
            choose(-1);
        } catch (JSONException | NullPointerException e) {
            toast("This step could not be added.");
        }
    }

    // --- Quitter, enregistrer -------------------------------------------------------------------

    @Override
    public void onBackPressed() {
        leave();
    }

    /** Des changements non enregistrés : on prévient, et quitter une seconde fois les abandonne. */
    private void leave() {
        routine.name = name.getText().toString().trim();
        String now = routine.toJson().toString();
        if (now.equals(kept) || now.equals(warned)) {
            finish();
            return;
        }
        warned = now;
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(name.getWindowToken(), 0);
        zone.say("> not saved · close again to drop the changes", true);
    }

    private void save() {
        if (busy) return;
        routine.name = name.getText().toString().trim();
        if (routine.name.isEmpty()) {
            toast("Give the routine a name.");
            return;
        }
        if (routine.steps.isEmpty()) {
            toast("Add at least one step.");
            return;
        }
        busy = true;
        zone.setBusy(true);
        Sfx.send(this);
        Api.Callback done = new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                busy = false;
                Sfx.success(RoutineEditActivity.this);
                // Ce qui a été envoyé, pas ce que le serveur dit avoir gardé
                Prefs.keepRoutine(RoutineEditActivity.this, body.optLong("id"), routine);
                setResult(RESULT_OK, new Intent().putExtra(RoutineActivity.EXTRA_ROUTINE, body.toString()));
                finish();
            }

            @Override
            public void failed(ApiException error) {
                busy = false;
                zone.setBusy(false);
                if (handleRevoked(error)) return;
                Sfx.failure(RoutineEditActivity.this);
                toast(error.getMessage());
            }
        };
        if (routine.id > 0) Session.api().put(this, Routine.PATH + "/" + routine.id, routine.toJson(), done);
        else Session.api().post(this, Routine.PATH, routine.toJson(), done);
    }

    // --- Supprimer ------------------------------------------------------------------------------

    /** Le losange devient DELETE, rouge et tenu ; toucher encore l'étiquette rend SAVE. */
    private void armDelete() {
        if (busy) return;
        Sfx.select(this);
        boolean arm = !deleteArmed;
        choose(-1);
        if (!arm) return;
        deleteArmed = true;
        zone.offer("DELETE", "Hold to delete", true, "hold to delete this routine");
    }

    private boolean touchDelete(View v, MotionEvent event) {
        if (!deleteArmed || busy) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                holdStart = SystemClock.uptimeMillis();
                holdSound = Sfx.hold(this);
                zone.setBusy(true);
                zone.hint(ActionZone.CANCEL_HINT);
                handler.post(holding);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (holdStart >= 0) {
                    holdStart = -1;
                    handler.removeCallbacks(holding);
                    if (holdSound != null) holdSound.stop();
                    choose(-1);
                    zone.say("> delete cancelled", false);
                }
                return true;
            default:
                return true;
        }
    }

    private void delete() {
        busy = true;
        Session.api().delete(this, Routine.PATH + "/" + routine.id, new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                setResult(RESULT_OK, new Intent().putExtra(EXTRA_DELETED, true));
                finish();
            }

            @Override
            public void failed(ApiException error) {
                busy = false;
                choose(-1);
                if (handleRevoked(error)) return;
                Sfx.failure(RoutineEditActivity.this);
                toast(error.getMessage());
            }
        });
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (holdSound != null) holdSound.stop();
        super.onDestroy();
    }
}
