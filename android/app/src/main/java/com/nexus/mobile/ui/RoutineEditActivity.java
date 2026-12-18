package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Routine;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexCheck;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * L'éditeur d'une routine : son nom, ses étapes (≡ la remonte d'un cran, × la retire), deux
 * options, puis SAVE. Une étape tenue (HOLD TO RUN) rend toute la routine tenue : la ligne
 * rouge le rappelle. DELETE demande un second toucher.
 */
public class RoutineEditActivity extends NexusActivity {

    static final String EXTRA_DELETED = "deleted";
    private static final int ADD_STEP = 8;
    private static final float PAD_X_DP = 20;
    private static final float PAD_BOTTOM_DP = 24;
    private static final float LABEL_TOP_DP = 14;
    private static final float ROW_GAP_DP = 8;
    private static final float ROW_PAD_DP = 10;
    private static final float STEP_ICON_DP = 18;
    private static final float GAP_DP = 10;
    private static final float OPTIONS_TOP_DP = 20;
    private static final float BUTTONS_TOP_DP = 24;
    private static final float BORDER_DP = 1;

    private Routine routine;
    private EditText name;
    private LinearLayout steps;
    private TextView add;
    private TextView heldNote;
    private TextView delete;
    private TextView save;
    private boolean deleteArmed;
    private boolean busy;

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
        if (Session.catalogue() == null) {
            finish();
            return;
        }
        String pc = Session.agent(routine.agentId) == null ? "" : " · " + Session.agent(routine.agentId).name.toUpperCase(java.util.Locale.ROOT);
        LinearLayout page = Ui.column(this);
        LinearLayout top = Chrome.header(this, routine.id > 0 ? "Edit routine" : "New routine", "ROUTINES" + pc);
        Chrome.addExit(this, top);
        page.addView(top, Ui.fill());

        LinearLayout box = Ui.column(this);
        int pad = Ui.dp(this, PAD_X_DP);
        box.setPadding(pad, 0, pad, Ui.dp(this, PAD_BOTTOM_DP));
        box.addView(caption("NAME"), Ui.margins(Ui.fill(), this, LABEL_TOP_DP, 0));
        name = Ui.field(this, "Movie, Leaving, Night…", Routine.NAME_MAX);
        name.setText(routine.name);
        name.setSingleLine(true);
        box.addView(name, Ui.fill());

        box.addView(caption("STEPS · RUN IN ORDER · ≡ MOVES UP"), Ui.margins(Ui.fill(), this, OPTIONS_TOP_DP, ROW_GAP_DP));
        steps = Ui.column(this);
        box.addView(steps, Ui.fill());
        add = Ui.button(this, "+ ADD STEP", Ui.Kind.LINK);
        add.setBackground(new Outline(Palette.CRAIE, Ui.dp(this, BORDER_DP)));
        add.setOnClickListener(v -> {
            Sfx.select(this);
            routine.name = name.getText().toString().trim();
            startActivityForResult(new Intent(this, RoutineStepActivity.class)
                    .putExtra(EXTRA_AGENT, routine.agentId)
                    .putExtra(RoutineStepActivity.EXTRA_TITLE, (routine.name.isEmpty() ? "ROUTINE" : routine.name.toUpperCase(java.util.Locale.ROOT))
                            + " · STEP " + (routine.steps.size() + 1)), ADD_STEP);
        });
        box.addView(add, Ui.fill());

        HexCheck stop = new HexCheck(this, "stop at the first failure", Ui.pixel(this));
        stop.setChecked(routine.stopOnFailure, false);
        stop.setListener(on -> routine.stopOnFailure = on);
        box.addView(stop, Ui.margins(Ui.fill(), this, OPTIONS_TOP_DP, 0));
        HexCheck wait = new HexCheck(this, "wait 2 s between steps", Ui.pixel(this));
        wait.setChecked(routine.waitBetween, false);
        wait.setListener(on -> routine.waitBetween = on);
        box.addView(wait, Ui.margins(Ui.fill(), this, ROW_GAP_DP, 0));
        heldNote = Ui.mono(this, "", TextSize.SMALL, Palette.ALERTE_TEXTE);
        box.addView(heldNote, Ui.margins(Ui.fill(), this, OPTIONS_TOP_DP, 0));

        LinearLayout buttons = Ui.row(this);
        delete = Ui.button(this, "DELETE", Ui.Kind.LINK);
        delete.setTextColor(Palette.ALERTE_TEXTE);
        delete.setBackground(new Outline(Palette.ALERTE, Ui.dp(this, BORDER_DP)));
        delete.setOnClickListener(v -> delete());
        if (routine.id > 0) {
            LinearLayout.LayoutParams deleteParams = Ui.weight(1);
            deleteParams.rightMargin = Ui.dp(this, GAP_DP);
            buttons.addView(delete, deleteParams);
        }
        save = Ui.button(this, "SAVE", Ui.Kind.PRIMARY);
        save.setOnClickListener(v -> save());
        buttons.addView(save, Ui.weight(2));
        box.addView(buttons, Ui.margins(Ui.fill(), this, BUTTONS_TOP_DP, 0));

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setPage(page);
        showSteps();
    }

    private TextView caption(String text) {
        return Ui.mono(this, text, TextSize.LEGEND, Palette.BRUME);
    }

    /** Les étapes, avec HELD sur celles qui se tiennent, et la note rouge s'il y en a. */
    private void showSteps() {
        steps.removeAllViews();
        Catalogue catalogue = Session.catalogue();
        String heldName = null;
        for (int i = 0; i < routine.steps.size(); i++) {
            Routine.Step s = routine.steps.get(i);
            Catalogue.Command def = catalogue.command(s.cmdId);
            boolean held = def != null && Prefs.holdToRun(this, def);
            if (held && heldName == null) heldName = def.label;
            steps.addView(row(i, s, def, held), Ui.margins(Ui.fill(), this, 0, ROW_GAP_DP));
        }
        add.setVisibility(routine.steps.size() >= Routine.STEPS_MAX ? android.view.View.GONE : android.view.View.VISIBLE);
        heldNote.setText(heldName == null ? "" : "contains " + heldName + " → the whole routine is held");
    }

    private LinearLayout row(final int i, Routine.Step s, Catalogue.Command def, boolean held) {
        LinearLayout line = Ui.row(this);
        int pad = Ui.dp(this, ROW_PAD_DP);
        line.setPadding(pad, pad, pad, pad);
        line.setBackground(new Outline(held ? Palette.ALERTE : Palette.TRAIT, Ui.dp(this, BORDER_DP)));
        TextView grip = Ui.mono(this, "≡", TextSize.LEAD, Palette.BRUME);
        grip.setContentDescription("Move up");
        grip.setOnClickListener(v -> {
            if (i == 0) return;
            Sfx.select(this);
            routine.steps.add(i - 1, routine.steps.remove(i));
            showSteps();
        });
        LinearLayout.LayoutParams gripParams = Ui.wrap();
        gripParams.rightMargin = Ui.dp(this, GAP_DP);
        line.addView(grip, gripParams);
        ImageView icon = Pixels.icon(this, def == null ? Catalogue.UNKNOWN_ICON : def.icon, STEP_ICON_DP);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(icon.getLayoutParams().width, icon.getLayoutParams().height);
        iconParams.rightMargin = Ui.dp(this, GAP_DP);
        line.addView(icon, iconParams);
        String value = s.value();
        line.addView(Ui.mono(this, (def == null ? s.cmdId : def.label) + (value.isEmpty() ? "" : "  " + value), TextSize.BODY, Palette.CRAIE), Ui.weight(1));
        if (held) line.addView(Ui.mono(this, "HELD", TextSize.LEGEND, Palette.ALERTE_TEXTE), Ui.wrap());
        TextView remove = Ui.mono(this, "×", TextSize.LEAD, Palette.BRUME);
        remove.setContentDescription("Remove");
        remove.setPadding(Ui.dp(this, GAP_DP), 0, 0, 0);
        remove.setOnClickListener(v -> {
            Sfx.select(this);
            routine.steps.remove(i);
            showSteps();
        });
        line.addView(remove, Ui.wrap());
        return line;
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
            showSteps();
        } catch (JSONException | NullPointerException e) {
            toast("This step could not be added.");
        }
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
        Sfx.send(this);
        Api.Callback done = new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                busy = false;
                Sfx.success(RoutineEditActivity.this);
                setResult(RESULT_OK, new Intent().putExtra(RoutineActivity.EXTRA_ROUTINE, body.toString()));
                finish();
            }

            @Override
            public void failed(ApiException error) {
                busy = false;
                if (handleRevoked(error)) return;
                Sfx.failure(RoutineEditActivity.this);
                toast(error.getMessage());
            }
        };
        if (routine.id > 0) Session.api().put(this, Routine.PATH + "/" + routine.id, routine.toJson(), done);
        else Session.api().post(this, Routine.PATH, routine.toJson(), done);
    }

    private void delete() {
        if (busy) return;
        if (!deleteArmed) {
            // Un second toucher confirme : rien ne se supprime par accident
            deleteArmed = true;
            delete.setText("TAP AGAIN");
            Sfx.select(this);
            return;
        }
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
                if (handleRevoked(error)) return;
                toast(error.getMessage());
            }
        });
    }

    /** Un cadre fin d'une couleur, sans fond (lignes d'étapes, + ADD STEP, DELETE). */
    static final class Outline extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint();

        Outline(int color, float width) {
            paint.setColor(color);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setStrokeWidth(width);
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            float half = paint.getStrokeWidth() / 2;
            canvas.drawRect(b.left + half, b.top + half, b.right - half, b.bottom - half, paint);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }
}
