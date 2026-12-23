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
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Routine;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.BigIconView;
import com.nexus.mobile.widget.DiamondButton;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.Timing;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * La page d'une routine, comme celle d'une commande : ses étapes en haut, le main hex sur la
 * case du centre, le losange EDIT dessous. Toucher le hex la lance ; si une étape se tient, on
 * le maintient 0,5 s et il se remplit de rouge (glisser dehors annule).
 *
 * Le téléphone joue les étapes l'une après l'autre avec l'API des commandes : chacune attend
 * la fin de la précédente. Après 1 s le chargeur prend le hex et la barre-minuteur avance à
 * chaque étape. Un échec arrête la suite si l'option est cochée. Quitter la page arrête aussi
 * la suite (une étape déjà partie va jusqu'au bout sur le PC).
 */
public class RoutineActivity extends NexusActivity {

    static final String EXTRA_ROUTINE = "routine";
    private static final int EDIT = 7;
    private static final long WAIT_BETWEEN_MS = 2000;
    /** Comme sur les pages de commande (CommandStage.ICON_DP). */
    private static final int ICON_DP = 176;
    private static final float PAD_X_DP = 20;
    private static final float TAG_SP = 26;
    private static final float ROW_DP = 26;
    private static final float LIST_TOP_DP = 6;
    private static final float LIST_BOTTOM_DP = 12;
    private static final float SCROLLBAR_DP = 8;
    private static final float UNDER_TOP_DP = 14;
    private static final float STATUS_SP = 22;
    private static final float HINT_TOP_DP = 6;
    private static final int FAILURE_BLINKS = 4;

    private enum Mark { WAITING, RUNNING, DONE, FAILED, SKIPPED }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Routine routine;
    private Agent agent;
    private AgentLine header;
    private GlitchTextView tag;
    private LinearLayout top;
    private ScrollView scroll;
    private LinearLayout list;
    private HexBackdrop backdrop;
    private FrameLayout center;
    private BigIconView icon;
    private HexLoader loader;
    private DiamondButton edit;
    private LinearLayout under;
    private TextView status;
    private TextView hint;
    private TimerBar timerBar;
    private final List<StepRow> rows = new ArrayList<>();
    private final List<Mark> marks = new ArrayList<>();
    private boolean running;
    private long startedAt;
    private int step;
    private CommandRun run;
    private boolean held;
    /** Pas la version que ce téléphone a enregistrée ou lancée : elle se tient, et la lancer l'accepte. */
    private boolean changed;
    private boolean failed;
    private boolean pressed;
    /** Le status tag et le hint du repos, à remettre quand un maintien est relâché trop tôt. */
    private String restStatus = "";
    private String restHint = "";
    private long holdStart = -1;
    private Sfx.Playing holdSound;
    /** La barre-minuteur suit le temps, tous les dixièmes de seconde. */
    private final Runnable tickBar = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            paintBar();
            handler.postDelayed(this, Timing.CLOCK_TICK_MS);
        }
    };
    private final Runnable holdTick = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            backdrop.setFill(p);
            say("> running " + routine.name.toLowerCase(Locale.ROOT) + " · " + Math.round(p * 100) + " %", "release to cancel", Palette.ALERTE_TEXTE, Palette.ALERTE_TEXTE);
            if (p < 1) {
                handler.postDelayed(this, Timing.FRAME_MS);
                return;
            }
            stopHold();
            center.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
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
        FrameLayout page = new FrameLayout(this);
        int pad = Ui.dp(this, PAD_X_DP);

        // En haut, jusqu'à la pointe du hex : le PC, le path tag et les étapes, qui défilent
        top = Ui.column(this);
        header = Chrome.header(this, agent);
        top.addView(header, Ui.fill());
        LinearLayout body = Ui.column(this);
        body.setPadding(pad, 0, pad, Ui.dp(this, LIST_BOTTOM_DP));
        tag = new GlitchTextView(this);
        Tags.style(tag, TAG_SP);
        tag.setIdle(false);
        body.addView(tag, Ui.fill());
        list = Ui.column(this);
        scroll = new ScrollView(this);
        scroll.addView(list);
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
        listParams.topMargin = Ui.dp(this, LIST_TOP_DP);
        // La barre de défilement passe dans la marge, à côté de la colonne de droite
        int gutter = Ui.dp(this, SCROLLBAR_DP);
        listParams.rightMargin = -gutter;
        list.setPadding(0, 0, gutter, 0);
        body.setClipToPadding(false);
        body.addView(scroll, listParams);
        top.addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        page.addView(top, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        center = new FrameLayout(this);
        icon = new BigIconView(this);
        icon.setFill(1f);
        icon.setIcon("routine");
        center.addView(icon, new FrameLayout.LayoutParams(Ui.dp(this, ICON_DP), Ui.dp(this, ICON_DP), Gravity.CENTER));
        loader = new HexLoader(this);
        // INVISIBLE : le chargeur donne sa taille à la case
        loader.setVisibility(View.INVISIBLE);
        center.addView(loader, wrapped(Gravity.CENTER));
        center.setContentDescription("Run the routine");
        // Lecteur d'écran : une routine tenue demande quand même le maintien
        center.setOnClickListener(v -> {
            if (!held) start();
        });
        center.setOnTouchListener(this::touch);
        page.addView(center, wrapped(Gravity.CENTER));

        edit = new DiamondButton(this, Ui.pixel(this));
        edit.set("EDIT", Palette.CRAIE);
        edit.setOnClickListener(v -> {
            Sfx.select(this);
            edit();
        });
        page.addView(edit, wrapped(Gravity.CENTER_HORIZONTAL));

        under = Ui.column(this);
        under.setPadding(pad, 0, pad, 0);
        status = Ui.title(this, "", STATUS_SP, Palette.CATEGORIE);
        status.setGravity(Gravity.CENTER);
        under.addView(status, Ui.fill());
        hint = Ui.mono(this, "", TextSize.CAPTION, Palette.CRAIE);
        hint.setGravity(Gravity.CENTER);
        under.addView(hint, Ui.margins(Ui.fill(), this, HINT_TOP_DP, 0));
        page.addView(under, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        timerBar = new TimerBar(this, Ui.text(this), Ui.mono(this), Ui.bold(this));
        timerBar.setPadding(pad, 0, pad, 0);
        timerBar.setVisibility(View.INVISIBLE);
        page.addView(timerBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        backdrop = new HexBackdrop(this);
        backdrop.follow(page, center);
        page.getViewTreeObserver().addOnPreDrawListener(() -> {
            place(page.getHeight());
            return true;
        });
        setPage(page);
        showRoutine();
    }

    private static FrameLayout.LayoutParams wrapped(int gravity) {
        return new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, gravity);
    }

    /** Tout se range autour du main hex : la liste s'arrête au-dessus, EDIT et le reste sont dessous. */
    private void place(int pageHeight) {
        float y = backdrop.mainY();
        if (Float.isNaN(y)) return;
        int above = Math.round(y - backdrop.radius());
        if (top.getLayoutParams().height != above) {
            top.getLayoutParams().height = above;
            top.requestLayout();
        }
        float below = y + backdrop.radius();
        edit.setTranslationY(below);
        under.setTranslationY(below + edit.getHeight() + Ui.dp(this, UNDER_TOP_DP));
        timerBar.setTranslationY((below + pageHeight - timerBar.getHeight()) / 2f);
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
        tag.setText(Tags.path(SimpleMenu.ROUTINES_LABEL, Catalogue.tagOf(routine.name)));
        tag.glitch();
        changed = !Prefs.knowsRoutine(this, routine);
        held = changed || routine.held(this, Session.catalogue());
        list.removeAllViews();
        rows.clear();
        marks.clear();
        for (int i = 0; i < routine.steps.size(); i++) {
            Routine.Step s = routine.steps.get(i);
            // La note a pu changer aussi : on montre la vraie valeur (sauf une sortie audio, un identifiant illisible)
            if (changed && !CommandIds.AUDIO_OUTPUT_SET.equals(s.cmdId)) s = new Routine.Step(s.cmdId, s.parameters, "");
            StepRow row = new StepRow(this, i, s, ROW_DP);
            rows.add(row);
            list.addView(row, Ui.fill());
            marks.add(Mark.WAITING);
        }
        settle();
        if (changed) rest("\\\\CHANGED OUTSIDE THIS PHONE", "check the steps · " + verb(), true);
        else rest("\\\\READY · " + steps(), verb(), false);
        paintMarks();
    }

    private String steps() {
        return Format.plural(routine.steps.size(), "step").toUpperCase(Locale.ROOT);
    }

    private String verb() {
        return held ? "hold to run" : "tap to run";
    }

    private void say(String line, String next, int lineColor, int nextColor) {
        status.setText(line);
        status.setTextColor(lineColor);
        hint.setText(next);
        hint.setTextColor(nextColor);
    }

    /** La page au repos : EDIT, le status tag (rouge après un échec) et ce que fait le prochain appui. */
    private void rest(String line, String next, boolean alert) {
        failed = alert;
        restStatus = line;
        restHint = next;
        edit.setVisibility(View.VISIBLE);
        under.setVisibility(View.VISIBLE);
        paintRest();
    }

    /** Écran normal, ou inversé tant que le doigt est sur le hex. */
    private void paintRest() {
        boolean inverted = backdrop.inverted();
        int alert = inverted ? Palette.ALERTE_SUR_BLANC : Palette.ALERTE_TEXTE;
        say(restStatus, restHint, failed ? alert : inverted ? Palette.NOIR : Palette.CATEGORIE, inverted ? Palette.ENCRE_DOUCE : Palette.CRAIE);
        icon.setTone(inverted ? BigIconView.BLACK : failed && !changed ? BigIconView.RED : BigIconView.WHITE);
    }

    private void invert(boolean inverted) {
        if (backdrop.inverted() == inverted) return;
        backdrop.setInverted(inverted);
        header.setInverted(inverted);
        Tags.paint(tag, inverted);
        edit.set("EDIT", inverted ? Palette.NOIR : Palette.CRAIE);
        paintRest();
        paintMarks();
    }

    /** La colonne de droite : la valeur au repos ; pendant et après la course, où en est l'étape. */
    private void paintMarks() {
        boolean light = backdrop.inverted();
        for (int i = 0; i < rows.size(); i++) {
            StepRow row = rows.get(i);
            switch (marks.get(i)) {
                case RUNNING:
                    row.mark("running", Palette.BRUME, false, light);
                    break;
                case DONE:
                    row.mark("✓", Palette.CYAN, false, light);
                    break;
                case FAILED:
                    row.mark("✗ failed", Palette.ALERTE_TEXTE, false, light);
                    break;
                case SKIPPED:
                    row.mark("skipped", Palette.TRAIT, true, light);
                    break;
                default:
                    if (running) row.mark("waiting", Palette.TRAIT, true, light);
                    else row.rest(light);
            }
        }
    }

    /** La liste suit l'étape en cours. */
    private void follow() {
        StepRow row = rows.get(step);
        int y = row.getTop() - (scroll.getHeight() - row.getHeight()) / 2;
        if (Pixels.calm(this)) scroll.scrollTo(0, y);
        else scroll.smoothScrollTo(0, y);
    }

    // --- Toucher ------------------------------------------------------------------------------

    private boolean touch(View v, MotionEvent event) {
        boolean inside = backdrop.insideMain(center.getX() + event.getX(), center.getY() + event.getY());
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (running || !inside) return false;
                pressed = true;
                if (held) {
                    holdStart = SystemClock.uptimeMillis();
                    holdSound = Sfx.hold(this);
                    handler.post(holdTick);
                } else if (!Pixels.calm(this)) {
                    invert(true);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                // Sorti du hex : rien ne partira
                if (pressed && !inside) release();
                return true;
            case MotionEvent.ACTION_UP:
                boolean tapped = pressed && !held;
                release();
                if (tapped) {
                    center.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    start();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                release();
                return true;
            default:
                return true;
        }
    }

    /** Le doigt n'est plus sur le hex : fin de l'inversion, ou du maintien avant son terme. */
    private void release() {
        pressed = false;
        invert(false);
        if (holdStart < 0) return;
        Sfx.released(this);
        stopHold();
        paintRest();
    }

    private void stopHold() {
        holdStart = -1;
        handler.removeCallbacks(holdTick);
        if (holdSound != null) holdSound.stop();
        holdSound = null;
        backdrop.setFill(0);
    }

    // --- La course ----------------------------------------------------------------------------

    private void start() {
        if (running || routine.steps.isEmpty()) return;
        handler.removeCallbacksAndMessages(null);
        settle();
        Sfx.send(this);
        Prefs.keepRoutine(this, routine.id, routine);
        changed = false;
        held = routine.held(this, Session.catalogue());
        running = true;
        failed = false;
        icon.setTone(BigIconView.WHITE);
        Collections.fill(marks, Mark.WAITING);
        step = 0;
        startedAt = SystemClock.elapsedRealtime();
        edit.setVisibility(View.INVISIBLE);
        under.setVisibility(View.INVISIBLE);
        if (!Pixels.calm(this) && Prefs.commandWave(this)) backdrop.startBeat();
        backdrop.setGhost(HexLoader.sharedStep());
        handler.postDelayed(this::showLoader, Timing.COMMAND_LOADER_AFTER_MS);
        next();
    }

    /** Après 1 s : le chargeur prend le hex, et la barre-minuteur la place sous lui. */
    private void showLoader() {
        backdrop.setGhost(-1);
        icon.setVisibility(View.INVISIBLE);
        loader.setVisibility(View.VISIBLE);
        timerBar.setVisibility(View.VISIBLE);
        tickBar.run();
    }

    /** Plus rien ne tourne dans le hex : l'icône y revient. */
    private void settle() {
        backdrop.stopBeat();
        backdrop.setGhost(-1);
        backdrop.setDone(false);
        loader.setVisibility(View.INVISIBLE);
        timerBar.setVisibility(View.INVISIBLE);
        icon.setVisibility(View.VISIBLE);
    }

    private void next() {
        if (!running) return;
        if (step >= routine.steps.size()) {
            finishRun(true);
            return;
        }
        marks.set(step, Mark.RUNNING);
        paintMarks();
        follow();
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
                SystemClock.elapsedRealtime() - startedAt, step / (float) Math.max(1, total));
    }

    private void finishRun(boolean allGood) {
        running = false;
        handler.removeCallbacksAndMessages(null);
        settle();
        int missed = Collections.frequency(marks, Mark.FAILED);
        String again = verb() + " again";
        if (missed > 0) {
            Sfx.failure(this);
            rest(allGood ? "\\\\DONE · " + missed + " FAILED" : "\\\\STOPPED AT STEP " + (step + 1), again, true);
            icon.glitch();
            blinkRed();
            return;
        }
        Sfx.success(this);
        rest("\\\\DONE · " + steps(), again, false);
        icon.setVisibility(View.INVISIBLE);
        backdrop.setDone(true);
        handler.postDelayed(this::settle, Timing.DONE_FLASH_MS);
    }

    /** L'icône rouge clignote, puis reste rouge jusqu'à la prochaine course. */
    private void blinkRed() {
        final int[] left = {FAILURE_BLINKS};
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                icon.setVisibility(--left[0] % 2 == 0 ? View.VISIBLE : View.INVISIBLE);
                if (left[0] > 0) handler.postDelayed(this, Timing.FAILURE_BLINK_MS);
            }
        }, Timing.FAILURE_BLINK_FIRST_MS);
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
        if (holdSound != null) holdSound.stop();
        if (run != null) run.cancel();
        running = false;
        super.onDestroy();
    }
}
