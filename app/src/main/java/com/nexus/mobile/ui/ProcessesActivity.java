package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * PROCESSES : les programmes ouverts sur le PC, regroupés par nom (chrome.exe ×14), triés
 * par processeur ou par mémoire. Windows et ses services sont grisés et ne se choisissent
 * pas. Toucher un programme affiche sa fiche et KILL, en rouge, à maintenir une demi-seconde
 * pour fermer toutes ses copies ; lâcher avant annule.
 */
public class ProcessesActivity extends NexusActivity {

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;

    /** Le nom du paramètre si le catalogue n'est pas encore lu. */
    private static final String NAME_PARAMETER = "name";
    private static final String TIMES = " ×";
    private static final String SORTED = " ▼";
    private static final String HOLD_HINT = "hold " + Format.tenths(Timing.HOLD_MS);
    private static final int PERCENT = 100;
    private static final double MB_PER_GB = 1024;

    private static final float PAD_X_DP = 20;
    private static final float PAD_TOP_DP = 4;
    private static final float PAD_BOTTOM_DP = 16;
    private static final float ROW_PAD_X_DP = 8;
    private static final float ROW_PAD_Y_DP = 9;
    private static final float HEAD_PAD_Y_DP = 8;
    /** Les colonnes CPU et RAM. */
    private static final float NUMBER_COLUMN_DP = 70;
    private static final float STATUS_TOP_DP = 12;

    private enum Sort { CPU, RAM }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Agent agent;
    private TextView subtitle;
    private ScrollView scroll;
    private TextView cpuHead;
    private TextView ramHead;
    private LinearLayout table;
    private TextView status;
    private LinearLayout details;
    private ActionZone zone;

    private final List<JSONObject> programs = new ArrayList<>();
    private Sort sort = Sort.CPU;
    private JSONObject selected;
    /** La ligne du programme choisi, pour ne pas la laisser à moitié cachée en défilant. */
    private View chosenRow;
    /** Place ajoutée sous la fiche, juste assez pour sortir entièrement la ligne choisie. */
    private View spare;
    private boolean listing;
    private boolean killing;
    private long holdStart = -1;
    private Sfx.Playing holdSound;

    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            zone.progress(p);
            zone.say(String.format(Locale.ROOT, "> killing %s · %d %%", label(selected), Math.round(p * PERCENT)), true);
            if (p >= 1) {
                holdStart = -1;
                kill();
            } else {
                handler.postDelayed(this, Timing.FRAME_MS);
            }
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
        LinearLayout page = Ui.column(this);
        LinearLayout top = Chrome.header(this, "Processes", agent.name.toUpperCase(Locale.ROOT), this::applyDisplay);
        subtitle = Chrome.subtitle(top);
        page.addView(top, Ui.fill());

        // Le haut du tableau reste en place ; seules les lignes défilent
        int pad = Ui.dp(this, PAD_X_DP);
        LinearLayout heading = Ui.column(this);
        heading.setPadding(pad, Ui.dp(this, PAD_TOP_DP), pad, 0);
        heading.addView(head(), Ui.fill());
        page.addView(heading, Ui.fill());
        scroll = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        content.setPadding(pad, 0, pad, Ui.dp(this, PAD_BOTTOM_DP));
        table = Ui.column(this);
        content.addView(table, Ui.fill());
        status = Ui.mono(this, "", TextSize.CAPTION, Palette.BRUME);
        content.addView(status, Ui.margins(Ui.fill(), this, STATUS_TOP_DP, 0));
        details = Ui.column(this);
        content.addView(details, Ui.fill());
        spare = new View(this);
        content.addView(spare, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        zone = new ActionZone(this);
        zone.onHold(this::touchKill);
        page.addView(zone.view(), Ui.fill());
        applyDisplay();
        new HexBackdrop(this).alignAbove(page, zone.diamond());
        setPage(page);

        // Lancé depuis la page de la commande : la liste est déjà là
        Command ready = Screens.ready(CommandIds.PROCESS_LIST, agent.id);
        if (ready != null && !ready.isFailed() && ready.result instanceof JSONObject) {
            show((JSONObject) ready.result);
        } else {
            load("> listing the programs of " + agent.name);
        }
    }

    private void applyDisplay() {
        zone.setSimple(Session.simpleDisplay(this));
    }

    // --- Liste ----------------------------------------------------------------------------

    private void load(String line) {
        if (listing) return;
        listing = true;
        say(line, false);
        Runner.run(this, agent.id, CommandIds.PROCESS_LIST, null, (Command command, ApiException error) -> {
            listing = false;
            if (error != null && handleRevoked(error)) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                show((JSONObject) command.result);
            } else {
                Sfx.failure(this);
                say("> cannot list the programs\n> " + Runner.why(command, error), true);
            }
        });
    }

    private void show(JSONObject result) {
        programs.clear();
        JSONArray list = result.optJSONArray("processes");
        int running = 0;
        for (int i = 0; list != null && i < list.length(); i++) {
            JSONObject program = list.optJSONObject(i);
            if (program == null) continue;
            programs.add(program);
            running += Math.max(1, program.optInt("count", 1));
        }
        subtitle.setText(String.format(Locale.ROOT, "%s · %d RUNNING", agent.name, running).toUpperCase(Locale.ROOT));
        say(programs.isEmpty() ? "> nothing is running" : "", false);
        draw();
    }

    /** Le haut du tableau : NAME, puis CPU et RAM, qui trient d'un toucher. */
    private LinearLayout head() {
        LinearLayout line = Ui.row(this);
        int padX = Ui.dp(this, ROW_PAD_X_DP);
        line.setPadding(padX, Ui.dp(this, HEAD_PAD_Y_DP), padX, Ui.dp(this, HEAD_PAD_Y_DP));
        line.addView(Ui.mono(this, "NAME", TextSize.LEGEND, Palette.BRUME), Ui.weight(1));
        cpuHead = Ui.mono(this, "", TextSize.LEGEND, Palette.BRUME);
        cpuHead.setOnClickListener(v -> sortBy(Sort.CPU));
        line.addView(cpuHead, column());
        ramHead = Ui.mono(this, "", TextSize.LEGEND, Palette.BRUME);
        ramHead.setOnClickListener(v -> sortBy(Sort.RAM));
        line.addView(ramHead, column());
        LinearLayout wrap = Ui.column(this);
        wrap.addView(line, Ui.fill());
        wrap.addView(Blocks.rule(this), Blocks.ruleParams(this));
        paintHead();
        return wrap;
    }

    private void paintHead() {
        cpuHead.setText("CPU" + (sort == Sort.CPU ? SORTED : ""));
        ramHead.setText("RAM" + (sort == Sort.RAM ? SORTED : ""));
        cpuHead.setTextColor(sort == Sort.CPU ? Palette.CRAIE : Palette.BRUME);
        ramHead.setTextColor(sort == Sort.RAM ? Palette.CRAIE : Palette.BRUME);
    }

    private void sortBy(Sort value) {
        if (sort == value) return;
        Sfx.select(this);
        sort = value;
        paintHead();
        draw();
    }

    private LinearLayout.LayoutParams column() {
        return new LinearLayout.LayoutParams(Ui.dp(this, NUMBER_COLUMN_DP), LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    /** Le tableau, dans l'ordre choisi ; le programme choisi reste choisi s'il est encore là. */
    private void draw() {
        final String key = sort == Sort.CPU ? "cpu_percent" : "ram_mb";
        Collections.sort(programs, new Comparator<JSONObject>() {
            @Override
            public int compare(JSONObject a, JSONObject b) {
                int byValue = Double.compare(b.optDouble(key, 0), a.optDouble(key, 0));
                return byValue != 0 ? byValue : a.optString("name").compareToIgnoreCase(b.optString("name"));
            }
        });
        String chosen = selected == null ? null : selected.optString("name");
        selected = null;
        chosenRow = null;
        setSpare(0);
        table.removeAllViews();
        details.removeAllViews();
        zone.clear();
        for (JSONObject program : programs) {
            boolean pick = program.optString("name").equals(chosen) && program.optBoolean("killable", false);
            View row = row(program, pick);
            table.addView(row, Ui.fill());
            if (pick) {
                chosenRow = row;
                select(program);
            }
        }
    }

    private View row(final JSONObject program, boolean chosen) {
        LinearLayout line = Ui.row(this);
        int padX = Ui.dp(this, ROW_PAD_X_DP);
        int padY = Ui.dp(this, ROW_PAD_Y_DP);
        line.setPadding(padX, padY, padX, padY);
        boolean killable = program.optBoolean("killable", false);
        int ink = chosen ? Palette.NOIR : killable ? Palette.CRAIE : Palette.TRAIT;
        if (chosen) line.setBackgroundColor(Palette.CRAIE);
        TextView name = Ui.mono(this, label(program), TextSize.SMALL, ink);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(name, Ui.weight(1));
        line.addView(Ui.mono(this, cpu(program), TextSize.SMALL, ink), column());
        line.addView(Ui.mono(this, ram(program), TextSize.SMALL, ink), column());
        if (killable) {
            line.setClickable(true);
            line.setOnClickListener(v -> {
                if (killing || holdStart >= 0) return;
                boolean same = selected != null && selected.optString("name").equals(program.optString("name"));
                Sfx.select(this);
                selected = same ? null : program;
                draw();
                if (selected != null) reveal();
            });
        }
        LinearLayout wrap = Ui.column(this);
        wrap.addView(line, Ui.fill());
        wrap.addView(Blocks.rule(this), Blocks.ruleParams(this));
        return wrap;
    }

    // --- Programme choisi -----------------------------------------------------------------

    private void select(JSONObject program) {
        selected = program;
        details.removeAllViews();
        Blocks.addSlashes(details);
        TableLayout facts = Blocks.facts(this);
        Blocks.fact(facts, "NAME", program.optString("name"), false);
        Blocks.fact(facts, "COPIES", String.valueOf(Math.max(1, program.optInt("count", 1))), false);
        Blocks.fact(facts, "CPU", String.format(Locale.ROOT, "%.1f %%", program.optDouble("cpu_percent", 0)), false);
        Blocks.fact(facts, "RAM", ram(program), false);
        String path = program.isNull("path") ? "" : program.optString("path", "");
        Blocks.path(facts, "PATH", path.isEmpty() ? "unknown" : path);
        details.addView(facts, Ui.fill());
        if (agent.commands.contains(CommandIds.PROCESS_KILL)) zone.offer("KILL", "Hold to kill", true, HOLD_HINT);
        else zone.explain("this PC cannot close programs yet · update its agent");
    }

    /**
     * La fiche, sous le tableau, doit se voir ; on ne défile que s'il le faut. La ligne choisie
     * reste entière ou sort tout à fait : une bande blanche coupée sous l'en-tête ressemble à un bug.
     */
    private void reveal() {
        scroll.post(() -> {
            int bottom = details.getBottom() + ((View) details.getParent()).getPaddingBottom();
            if (bottom <= scroll.getScrollY() + scroll.getHeight()) return;
            int target = bottom - scroll.getHeight();
            if (chosenRow != null) {
                int rowTop = topInScroll(chosenRow);
                int rowBottom = rowTop + chosenRow.getHeight();
                if (target > rowTop && target < rowBottom) {
                    // Sous la fiche, il manque la place pour sortir la ligne : on l'ajoute
                    setSpare(rowBottom - target);
                    target = rowBottom;
                }
            }
            final int to = target;
            scroll.post(() -> scroll.smoothScrollTo(0, to));
        });
    }

    private void setSpare(int height) {
        if (spare.getLayoutParams().height == height) return;
        spare.getLayoutParams().height = height;
        spare.requestLayout();
    }

    /** Position d'une vue dans le contenu de la liste qui défile. */
    private int topInScroll(View view) {
        int top = 0;
        for (View v = view; v != null && v != scroll; v = (View) v.getParent()) top += v.getTop();
        return top;
    }

    // --- KILL : maintenir une demi-seconde ------------------------------------------------

    private boolean touchKill(View v, MotionEvent event) {
        if (selected == null || killing) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                holdStart = SystemClock.uptimeMillis();
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                holdSound = Sfx.hold(this);
                zone.setBusy(true);
                zone.hint("let go to cancel");
                handler.post(holding);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (holdStart >= 0) cancelHold();
                return true;
            default:
                return true;
        }
    }

    private void cancelHold() {
        holdStart = -1;
        handler.removeCallbacks(holding);
        if (holdSound != null) holdSound.stop();
        zone.setBusy(false);
        zone.hideBar();
        zone.say("> kill cancelled", false);
        zone.hint(HOLD_HINT);
    }

    private void kill() {
        killing = true;
        final JSONObject program = selected;
        final String name = program.optString("name");
        zone.view().performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        zone.hint("");
        Runner.run(this, agent.id, CommandIds.PROCESS_KILL, nameParameter(name), (Command command, ApiException error) -> {
            killing = false;
            if (error != null && handleRevoked(error)) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                JSONObject result = (JSONObject) command.result;
                Sfx.success(this);
                int remaining = result.optInt("remaining", 0);
                int killed = result.optInt("killed", 1);
                toast(result.optString("name", name) + " closed · " + killed + (killed == 1 ? " copy" : " copies")
                        + (remaining > 0 ? " · " + remaining + " still running" : ""));
                selected = null;
                load("> refreshing");
            } else {
                Sfx.failure(this);
                zone.setBusy(false);
                zone.hideBar();
                zone.say("> failed · " + Runner.why(command, error), true);
                zone.hint(HOLD_HINT);
            }
        });
    }

    // --- Outils ---------------------------------------------------------------------------

    private void say(String text, boolean alert) {
        status.setText(text);
        status.setTextColor(alert ? Palette.ALERTE_TEXTE : Palette.BRUME);
        Ui.gone(status, text.isEmpty());
    }

    /** « chrome.exe ×14 », ou le nom seul pour une copie unique. */
    private static String label(JSONObject program) {
        if (program == null) return "";
        int count = program.optInt("count", 1);
        return program.optString("name") + (count > 1 ? TIMES + count : "");
    }

    private static String cpu(JSONObject program) {
        return String.format(Locale.ROOT, "%.1f%%", program.optDouble("cpu_percent", 0));
    }

    private static String ram(JSONObject program) {
        double mb = program.optDouble("ram_mb", 0);
        return mb >= MB_PER_GB ? String.format(Locale.ROOT, "%.1f GB", mb / MB_PER_GB) : String.format(Locale.ROOT, "%.0f MB", mb);
    }

    /** Le paramètre « name » de process_kill, sous le nom que lui donne le catalogue. */
    private static JSONObject nameParameter(String value) {
        Catalogue catalogue = Session.catalogue();
        Catalogue.Command def = catalogue == null ? null : catalogue.command(CommandIds.PROCESS_KILL);
        String key = def == null || def.parameters.isEmpty() ? NAME_PARAMETER : def.parameters.get(0).name;
        JSONObject parameters = new JSONObject();
        try {
            parameters.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return parameters;
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (holdSound != null) holdSound.stop();
        super.onDestroy();
    }
}
