package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Routine;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.RoutineHex;
import com.nexus.mobile.widget.Timing;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * La page d'une routine : le grand hexagone, ses étapes en dessous. Toucher l'icône la lance
 * (la maintenir 0,5 s si une étape se tient), un appui long ou EDIT ouvre l'éditeur.
 *
 * Le téléphone joue les étapes l'une après l'autre avec l'API des commandes : chacune attend
 * la fin de la précédente. Le bord de l'hexagone se remplit en cyan à chaque étape ; un échec
 * le passe en rouge et, si l'option est cochée, arrête la suite. Quitter la page arrête aussi
 * la suite (une étape déjà partie va jusqu'au bout sur le PC).
 */
public class RoutineActivity extends NexusActivity {

    static final String EXTRA_ROUTINE = "routine";
    private static final int EDIT = 7;
    private static final long WAIT_BETWEEN_MS = 2000;
    private static final long LONG_PRESS_MS = 600;
    private static final float SIDE_DP = 20;
    private static final float AGENT_SP = 34;
    private static final float TAG_SP = 34;
    private static final float TAG_TOP_DP = 14;
    private static final float HEX_TOP_DP = 28;
    private static final float LIST_TOP_DP = 24;
    private static final float ROW_PAD_DP = 9;
    private static final float STEP_ICON_DP = 18;
    private static final float GAP_DP = 10;
    private static final float HINT_TOP_DP = 26;
    private static final float NUMBER_DP = 22;

    private enum Mark { WAITING, RUNNING, DONE, FAILED, SKIPPED }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Routine routine;
    private Agent agent;
    private GlitchTextView tag;
    private RoutineHex hex;
    private LinearLayout list;
    private TextView hint;
    private TextView status;
    private final List<TextView> values = new ArrayList<>();
    private final List<Mark> marks = new ArrayList<>();
    private boolean running;
    private TimerBar timerBar;
    private long startedAt;
    /** La barre-minuteur suit le temps, tous les dixièmes de seconde. */
    private final Runnable tickBar = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            paintBar();
            handler.postDelayed(this, TICK_MS);
        }
    };
    private static final long TICK_MS = 100;
    private int step;
    private CommandRun run;
    private boolean held;
    private long holdStart = -1;
    private boolean longPressed;
    private Sfx.Playing holdSound;
    private final Runnable longPress = () -> {
        longPressed = true;
        stopHold();
        hex.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        edit();
    };
    private final Runnable holdTick = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            hex.setHold(p);
            if (p < 1) {
                handler.postDelayed(this, Timing.FRAME_MS);
                return;
            }
            stopHold();
            hex.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            start();
        }
    };

    static void open(NexusActivity from, Routine routine) {
        from.startActivity(new Intent(from, RoutineActivity.class)
                .putExtra(EXTRA_AGENT, routine.agentId)
                .putExtra(EXTRA_ROUTINE, routine.toJson().toString()));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        agent = Session.agent(getIntent().getStringExtra(EXTRA_AGENT));
        routine = read(getIntent());
        if (agent == null || routine == null || Session.catalogue() == null) {
            finish();
            return;
        }
        LinearLayout page = Ui.column(this);
        page.setBackground(new HexBackdrop(this));
        int side = Ui.dp(this, SIDE_DP);
        LinearLayout box = Ui.column(this);
        box.setPadding(side, Ui.dp(this, TAG_TOP_DP), side, side);

        box.addView(Ui.title(this, agent.name, AGENT_SP, Palette.CRAIE), Ui.fill());
        TextView pc = Ui.mono(this, agent.isOnline() ? "online" : "offline", TextSize.CAPTION, agent.isOnline() ? Palette.BRUME : Palette.ALERTE_TEXTE);
        box.addView(pc, Ui.fill());
        tag = new GlitchTextView(this);
        Tags.style(tag, TAG_SP);
        tag.setIdle(false);
        box.addView(tag, Ui.margins(Ui.fill(), this, TAG_TOP_DP, 0));

        hex = new RoutineHex(this);
        hex.setContentDescription("Run the routine");
        hex.setOnTouchListener(this::touch);
        box.addView(hex, Ui.margins(Ui.fill(), this, HEX_TOP_DP, 0));

        // Pendant la course : la barre-minuteur (étapes faites, temps écoulé)
        timerBar = new TimerBar(this, Ui.text(this), Ui.mono(this), Ui.bold(this));
        timerBar.setVisibility(View.GONE);
        box.addView(timerBar, Ui.margins(Ui.fill(), this, LIST_TOP_DP, 0));
        list = Ui.column(this);
        box.addView(list, Ui.margins(Ui.fill(), this, LIST_TOP_DP, 0));
        hint = Ui.mono(this, "", TextSize.SMALL, Palette.BRUME);
        hint.setGravity(Gravity.CENTER);
        box.addView(hint, Ui.margins(Ui.fill(), this, HINT_TOP_DP, 0));
        status = Ui.mono(this, "", TextSize.SMALL, Palette.CRAIE);
        status.setGravity(Gravity.CENTER);
        box.addView(status, Ui.margins(Ui.fill(), this, GAP_DP, 0));
        TextView edit = Ui.button(this, "EDIT", Ui.Kind.LINK);
        edit.setOnClickListener(v -> {
            if (running) return;
            Sfx.select(this);
            edit();
        });
        LinearLayout.LayoutParams editParams = Ui.margins(Ui.wrap(), this, GAP_DP, 0);
        editParams.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(edit, editParams);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        setPage(page);
        showRoutine();
    }

    private static Routine read(Intent intent) {
        String json = intent.getStringExtra(EXTRA_ROUTINE);
        if (json == null) return null;
        try {
            return new Routine(new JSONObject(json));
        } catch (JSONException e) {
            return null;
        }
    }

    /** Le nom, les étapes au repos, et la consigne. */
    private void showRoutine() {
        tag.setText(Tags.path(SimpleMenu.ROUTINES_LABEL, Tags.of(routine.name)));
        tag.glitch();
        held = routine.held(this, Session.catalogue());
        list.removeAllViews();
        values.clear();
        marks.clear();
        Catalogue catalogue = Session.catalogue();
        for (int i = 0; i < routine.steps.size(); i++) {
            Routine.Step s = routine.steps.get(i);
            Catalogue.Command def = catalogue.command(s.cmdId);
            list.addView(row(i, def, s), Ui.fill());
            marks.add(Mark.WAITING);
        }
        hint.setText(held ? "hold the icon to run · EDIT below\na held step makes the whole routine held"
                : "tap the icon to run · long-press to edit");
        hint.setTextColor(held ? Palette.ALERTE_TEXTE : Palette.BRUME);
        status.setText("");
        hex.setProgress(0);
        hex.setFailed(false);
        hex.setDim(false);
        paintMarks();
    }

    private LinearLayout row(int i, Catalogue.Command def, Routine.Step s) {
        LinearLayout line = Ui.row(this);
        int pad = Ui.dp(this, ROW_PAD_DP);
        line.setPadding(0, pad, 0, pad);
        line.setBackground(new RuleDrawable());
        TextView number = Ui.mono(this, String.valueOf(i + 1), TextSize.SMALL, Palette.BRUME);
        line.addView(number, new LinearLayout.LayoutParams(Ui.dp(this, NUMBER_DP), LinearLayout.LayoutParams.WRAP_CONTENT));
        android.widget.ImageView icon = Pixels.icon(this, def == null ? Catalogue.UNKNOWN_ICON : def.icon, STEP_ICON_DP);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(icon.getLayoutParams().width, icon.getLayoutParams().height);
        iconParams.rightMargin = Ui.dp(this, GAP_DP);
        line.addView(icon, iconParams);
        line.addView(Ui.mono(this, def == null ? s.cmdId : def.label, TextSize.BODY, Palette.CRAIE), Ui.weight(1));
        TextView value = Ui.mono(this, s.value(), TextSize.SMALL, Palette.BRUME);
        values.add(value);
        line.addView(value, Ui.wrap());
        return line;
    }

    /** La colonne de droite : la valeur au repos, puis ✓, « > running », ✗ ou « skipped ». */
    private void paintMarks() {
        for (int i = 0; i < values.size(); i++) {
            TextView value = values.get(i);
            Routine.Step s = routine.steps.get(i);
            switch (marks.get(i)) {
                case RUNNING:
                    value.setText("> running");
                    value.setTextColor(Palette.CRAIE);
                    break;
                case DONE:
                    value.setText("✓");
                    value.setTextColor(Palette.CYAN);
                    break;
                case FAILED:
                    value.setText("✗ failed");
                    value.setTextColor(Palette.ALERTE_TEXTE);
                    break;
                case SKIPPED:
                    value.setText("skipped");
                    value.setTextColor(Palette.ENCRE_DOUCE);
                    break;
                default:
                    value.setText(s.value());
                    value.setTextColor(Palette.BRUME);
            }
        }
    }

    // --- Toucher ------------------------------------------------------------------------------

    private boolean touch(View v, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (running || !hex.inside(event.getX(), event.getY())) return false;
                longPressed = false;
                if (held) {
                    holdStart = SystemClock.uptimeMillis();
                    holdSound = Sfx.hold(this);
                    handler.post(holdTick);
                } else {
                    handler.postDelayed(longPress, LONG_PRESS_MS);
                }
                return true;
            case MotionEvent.ACTION_UP:
                handler.removeCallbacks(longPress);
                if (held) {
                    if (holdStart >= 0) Sfx.released(this);
                    stopHold();
                } else if (!longPressed && !running && hex.inside(event.getX(), event.getY())) {
                    hex.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    start();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                handler.removeCallbacks(longPress);
                stopHold();
                return true;
            default:
                return true;
        }
    }

    private void stopHold() {
        holdStart = -1;
        handler.removeCallbacks(holdTick);
        if (holdSound != null) holdSound.stop();
        holdSound = null;
        hex.setHold(0);
    }

    // --- La course ----------------------------------------------------------------------------

    private void start() {
        if (running || routine.steps.isEmpty()) return;
        Sfx.send(this);
        running = true;
        hex.setFailed(false);
        hex.setDim(true);
        for (int i = 0; i < marks.size(); i++) marks.set(i, Mark.WAITING);
        step = 0;
        startedAt = android.os.SystemClock.elapsedRealtime();
        timerBar.setVisibility(View.VISIBLE);
        handler.post(tickBar);
        next();
    }

    private void next() {
        if (!running) return;
        if (step >= routine.steps.size()) {
            finishRun(true);
            return;
        }
        marks.set(step, Mark.RUNNING);
        paintMarks();
        status.setText("");
        paintBar();
        Routine.Step s = routine.steps.get(step);
        Catalogue.Command def = Session.catalogue().command(s.cmdId);
        if (def == null) {
            stepEnded(false, "unknown command");
            return;
        }
        Agent fresh = Session.agent(agent.id);
        run = CommandRun.send(this, fresh == null ? agent : fresh, def, s.parameters, new CommandRun.Listener() {
            @Override
            public void finished(Command command) {
                stepEnded(!command.isFailed(), command.errorMessage);
            }

            @Override
            public void failed(String code, String message, Command command) {
                stepEnded(false, message);
            }
        });
    }

    private void stepEnded(boolean ok, String message) {
        run = null;
        marks.set(step, ok ? Mark.DONE : Mark.FAILED);
        hex.setProgress((step + 1) / (float) routine.steps.size());
        boolean last = step == routine.steps.size() - 1;
        if (!ok && message != null && !message.isEmpty()) toast(message);
        if (!ok && routine.stopOnFailure) {
            for (int i = step + 1; i < marks.size(); i++) marks.set(i, Mark.SKIPPED);
            paintMarks();
            finishRun(false);
            return;
        }
        paintMarks();
        step++;
        handler.postDelayed(this::next, routine.waitBetween && !last ? WAIT_BETWEEN_MS : 0);
    }

    /** « RUNNING... », « STEP 2 / 4 · VOLUME 30 % », la part des étapes finies. */
    private void paintBar() {
        int total = routine.steps.size();
        int shown = Math.min(step + 1, total);
        String what = "";
        if (step < total) {
            Routine.Step s = routine.steps.get(step);
            Catalogue.Command def = Session.catalogue().command(s.cmdId);
            what = s.note != null && !s.note.isEmpty() ? s.note : def != null ? def.tag : s.cmdId;
        }
        timerBar.set("RUNNING...", String.format(Locale.ROOT, "step %d / %d", shown, total) + (what.isEmpty() ? "" : " · " + what),
                android.os.SystemClock.elapsedRealtime() - startedAt, step / (float) Math.max(1, total));
    }

    private void finishRun(boolean allGood) {
        handler.removeCallbacks(tickBar);
        timerBar.setVisibility(View.GONE);
        running = false;
        hex.setDim(false);
        boolean anyFailed = marks.contains(Mark.FAILED);
        hex.setFailed(anyFailed);
        if (anyFailed) {
            Sfx.failure(this);
            status.setText(allGood ? "> done, with failures" : "> stopped at step " + (step + 1));
            status.setTextColor(Palette.ALERTE_TEXTE);
        } else {
            Sfx.success(this);
            status.setText("> done");
            status.setTextColor(Palette.CYAN);
        }
    }

    // --- Édition ------------------------------------------------------------------------------

    private void edit() {
        if (running) return;
        startActivityForResult(RoutineEditActivity.intent(this, routine), EDIT);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != EDIT) {
            super.onActivityResult(request, result, data);
            return;
        }
        if (result != RESULT_OK || data == null) return;
        if (data.getBooleanExtra(RoutineEditActivity.EXTRA_DELETED, false)) {
            finish();
            return;
        }
        Routine fresh = read(data);
        if (fresh != null) {
            routine = fresh;
            showRoutine();
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (run != null) run.cancel();
        running = false;
        super.onDestroy();
    }

    /** Un trait fin sous chaque étape. */
    private static final class RuleDrawable extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint();

        RuleDrawable() {
            paint.setColor(Palette.ACIER);
        }

        @Override
        public void draw(android.graphics.Canvas canvas) {
            android.graphics.Rect b = getBounds();
            canvas.drawRect(b.left, b.bottom - 1, b.right, b.bottom, paint);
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
