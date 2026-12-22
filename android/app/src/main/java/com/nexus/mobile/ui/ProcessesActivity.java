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
import android.view.ViewTreeObserver;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexCheck;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Timing;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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
    private static final String SORTED_DOWN = " ▼";
    private static final String SORTED_UP = " ▲";
    private static final String HOLD_HINT = "hold " + Format.tenths(Timing.HOLD_MS);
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
    private static final float FILTER_PAD_DP = 6;
    /** La fiche fixe, sous la liste : un cadre fin autour. */
    private static final float BLOCK_PAD_DP = 10;
    private static final float BLOCK_MARGIN_DP = 8;
    /** La liste se relit toute seule tant que la page est ouverte. */
    private static final long LIVE_MS = 3000;
    private static final float FREEZE_GAP_DP = 10;
    private static final float FREEZE_SP = 14;

    private enum Sort { CPU, RAM }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Agent agent;
    private TextView subtitle;
    private ScrollView scroll;
    private TextView cpuHead;
    private TextView ramHead;
    private LinearLayout table;
    private TextView status;
    private LoadBar loading;
    private LinearLayout details;
    private ActionZone zone;

    private final List<JSONObject> programs = new ArrayList<>();
    private Sort sort = Sort.CPU;
    /** Vrai : du plus gros au plus petit. Toucher la colonne déjà triée inverse l'ordre. */
    private boolean descending = true;
    private boolean userOnly;
    private TextView live;
    private TextView freeze;
    /** FREEZE : plus de relecture toutes les 3 s. */
    private boolean frozen;
    /** La dernière relecture a échoué : la liste affichée n'est plus à jour. */
    private boolean stale;
    private JSONObject selected;
    private boolean listing;
    private boolean killing;
    private long holdStart = -1;
    private Sfx.Playing holdSound;

    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            zone.holding("hold to kill · " + label(selected), p);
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
        LinearLayout top = Chrome.header(this, agent);
        subtitle = Chrome.subtitle(top);
        Chrome.addExit(this, top);
        page.addView(top, Ui.fill());
        Chrome.addPath(this, page, CommandIds.PROCESS_LIST);

        // Le haut du tableau reste en place ; seules les lignes défilent
        int pad = Ui.dp(this, PAD_X_DP);
        LinearLayout heading = Ui.column(this);
        heading.setPadding(pad, Ui.dp(this, PAD_TOP_DP), pad, 0);
        heading.addView(filter(), Ui.fill());
        heading.addView(head(), Ui.fill());
        page.addView(heading, Ui.fill());
        scroll = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        content.setPadding(pad, 0, pad, Ui.dp(this, PAD_BOTTOM_DP));
        table = Ui.column(this);
        content.addView(table, Ui.fill());
        status = Ui.mono(this, "", TextSize.CAPTION, Palette.BRUME);
        content.addView(status, Ui.margins(Ui.fill(), this, STATUS_TOP_DP, 0));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        loading = new LoadBar(this, false);
        LinearLayout.LayoutParams barParams = Ui.fill();
        barParams.setMargins(pad, Ui.dp(this, BLOCK_MARGIN_DP), pad, 0);
        page.addView(loading.view(), barParams);
        // La fiche du programme choisi : son propre bloc, hors de la liste, toujours visible
        details = Blocks.frame(this, Ui.dp(this, BLOCK_PAD_DP));
        Ui.gone(details, true);
        LinearLayout.LayoutParams block = Ui.fill();
        block.setMargins(pad, Ui.dp(this, BLOCK_MARGIN_DP), pad, 0);
        page.addView(details, block);

        zone = new ActionZone(this);
        zone.onHold(this::touchKill);
        page.addView(zone.view(), Ui.fill());
        // Pavage fixe autour du centre de l'écran, comme toutes les pages
        page.setBackground(new HexBackdrop(this));
        setPage(page);

        // Lancé depuis la page de la commande : la liste est déjà là
        Command ready = Screens.ready(CommandIds.PROCESS_LIST, agent.id);
        if (ready != null && !ready.isFailed() && ready.result instanceof JSONObject) {
            show((JSONObject) ready.result);
        } else {
            load(true);
        }
    }

    // --- Liste ----------------------------------------------------------------------------

    /** Relecture en direct : silencieuse, et jamais pendant un KILL. */
    private final Runnable refresh = () -> {
        if (killing || holdStart >= 0) schedule();
        else load(false);
    };

    private void schedule() {
        handler.removeCallbacks(refresh);
        if (!frozen) handler.postDelayed(refresh, LIVE_MS);
    }

    /** FREEZE : la liste ne se relit plus, les lignes restent en place pour qu'on les lise. */
    private void setFrozen(boolean value) {
        frozen = value;
        freeze.setText(Tags.of(frozen ? "RESUME" : "FREEZE"));
        freeze.setContentDescription(frozen ? "Resume live refresh" : "Freeze the list");
        paintLive();
        if (frozen) handler.removeCallbacks(refresh);
        else if (agent != null) load(false);
    }

    private void paintLive() {
        live.setText(frozen ? "■ FROZEN" : stale ? "■ STALE" : "● LIVE");
        live.setTextColor(frozen ? Palette.BRUME : stale ? Palette.ALERTE_TEXTE : Palette.CYAN);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (agent != null) schedule();
    }

    /** shown : la barre-minuteur après 1 s ; faux pour une relecture en direct, sans bruit. */
    private void load(final boolean shown) {
        if (listing) return;
        listing = true;
        if (shown) {
            say("", false);
            loading.start(CommandIds.PROCESS_LIST, agent.name);
        }
        Runner.run(this, agent.id, CommandIds.PROCESS_LIST, null, (Command command, ApiException error) -> {
            listing = false;
            loading.stop();
            if (error != null && handleRevoked(error)) return;
            stale = command == null || command.isFailed() || !(command.result instanceof JSONObject);
            paintLive();
            if (!stale) {
                show((JSONObject) command.result);
                return;
            }
            schedule();
            if (shown) {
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
        Chrome.facts(subtitle, running + " running");
        say(programs.isEmpty() ? "> nothing is running" : "", false);
        draw();
        schedule();
    }

    /** USER PROGRAMS ONLY à gauche ; à droite \\FREEZE et le témoin LIVE. */
    private LinearLayout filter() {
        LinearLayout line = Ui.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, Ui.dp(this, FILTER_PAD_DP), 0, Ui.dp(this, FILTER_PAD_DP));
        userOnly = Prefs.userProgramsOnly(this);
        HexCheck check = HexCheck.small(this, "USER PROGRAMS ONLY", Ui.pixel(this));
        check.setChecked(userOnly, false);
        check.setListener(on -> {
            userOnly = on;
            Prefs.setUserProgramsOnly(this, on);
            Sfx.select(this);
            draw();
        });
        line.addView(check, Ui.wrap());
        line.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));
        freeze = new TextView(this);
        Tags.style(freeze, FREEZE_SP);
        freeze.setText(Tags.of("FREEZE"));
        freeze.setContentDescription("Freeze the list");
        freeze.setOnClickListener(v -> {
            Sfx.select(this);
            setFrozen(!frozen);
        });
        LinearLayout.LayoutParams freezeParams = Ui.wrap();
        freezeParams.rightMargin = Ui.dp(this, FREEZE_GAP_DP);
        line.addView(freeze, freezeParams);
        live = Ui.mono(this, "● LIVE", TextSize.LEGEND, Palette.CYAN);
        line.addView(live, Ui.wrap());
        return line;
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
        String arrow = descending ? SORTED_DOWN : SORTED_UP;
        cpuHead.setText("CPU" + (sort == Sort.CPU ? arrow : ""));
        ramHead.setText("RAM" + (sort == Sort.RAM ? arrow : ""));
        cpuHead.setTextColor(sort == Sort.CPU ? Palette.CRAIE : Palette.BRUME);
        ramHead.setTextColor(sort == Sort.RAM ? Palette.CRAIE : Palette.BRUME);
    }

    /** Une autre colonne : du plus gros au plus petit ; la même colonne : l'ordre s'inverse. */
    private void sortBy(Sort value) {
        Sfx.select(this);
        descending = sort != value || !descending;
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
                int byValue = Double.compare(b.optDouble(key, 0), a.optDouble(key, 0)) * (descending ? 1 : -1);
                return byValue != 0 ? byValue : a.optString("name").compareToIgnoreCase(b.optString("name"));
            }
        });
        String chosen = selected == null ? null : selected.optString("name");
        selected = null;
        Map<String, Float> before = new HashMap<>();
        for (int i = 0; i < table.getChildCount(); i++) {
            View line = table.getChildAt(i);
            before.put((String) line.getTag(), line.getTop() + line.getTranslationY());
        }
        table.removeAllViews();
        details.removeAllViews();
        Ui.gone(details, true);
        if (holdStart < 0 && !killing) zone.clear();
        for (JSONObject program : programs) {
            boolean killable = program.optBoolean("killable", false);
            if (userOnly && !killable) continue;
            boolean pick = program.optString("name").equals(chosen) && killable;
            table.addView(row(program, pick), Ui.fill());
            if (pick) select(program);
        }
        // Fermé tout seul pendant le maintien de KILL : plus rien à tuer
        if (selected == null && holdStart >= 0) {
            cancelHold();
            zone.clear();
        }
        if (!before.isEmpty() && !Pixels.calm(this)) moveRows(before, chosen);
    }

    /**
     * Chaque ligne part de son ancienne place (before, par nom) et glisse à la nouvelle. Celles
     * qui montent passent par-dessus, le programme choisi au-dessus de toutes.
     */
    private void moveRows(final Map<String, Float> before, final String chosen) {
        table.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                table.getViewTreeObserver().removeOnPreDrawListener(this);
                float top = scroll.getScrollY();
                float bottom = top + scroll.getHeight();
                for (int i = 0; i < table.getChildCount(); i++) {
                    final View line = table.getChildAt(i);
                    Float old = before.get((String) line.getTag());
                    if (old == null || Math.abs(old - line.getTop()) < 1) continue;
                    // Hors de vue au départ comme à l'arrivée : rien à montrer
                    if (Math.max(old, line.getTop()) + line.getHeight() < top || Math.min(old, line.getTop()) > bottom) continue;
                    float climb = old - line.getTop();
                    line.setTranslationY(climb);
                    // Un fond le temps du trajet : les textes qui se croisent restent lisibles, sans ombre
                    line.setOutlineProvider(null);
                    line.setBackgroundColor(Palette.NOIR);
                    line.setTranslationZ(line.getTag().equals(chosen) ? table.getHeight() : Math.max(0, climb));
                    line.animate().translationY(0).setDuration(Timing.ROW_MOVE_MS).setInterpolator(Timing.IN_OUT).withEndAction(() -> {
                        line.setTranslationZ(0);
                        line.setBackground(null);
                    }).start();
                }
                return true;
            }
        });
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
            });
        }
        LinearLayout wrap = Ui.column(this);
        wrap.setTag(program.optString("name"));
        wrap.addView(line, Ui.fill());
        wrap.addView(Blocks.rule(this), Blocks.ruleParams(this));
        return wrap;
    }

    // --- Programme choisi -----------------------------------------------------------------

    private void select(JSONObject program) {
        selected = program;
        details.removeAllViews();
        Blocks.addSlashesTight(details);
        TableLayout facts = Blocks.facts(this);
        Blocks.fact(facts, "NAME", program.optString("name"), false);
        Blocks.fact(facts, "COPIES", String.valueOf(Math.max(1, program.optInt("count", 1))), false);
        Blocks.fact(facts, "CPU", String.format(Locale.ROOT, "%.1f %%", program.optDouble("cpu_percent", 0)), false);
        Blocks.fact(facts, "RAM", ram(program), false);
        String path = program.isNull("path") ? "" : program.optString("path", "");
        Blocks.path(facts, "PATH", path.isEmpty() ? "unknown" : path);
        details.addView(facts, Ui.fill());
        Ui.gone(details, false);
        if (holdStart >= 0 || killing) return;
        if (agent.commands.contains(CommandIds.PROCESS_KILL)) zone.offer("KILL", "Hold to kill", true, HOLD_HINT);
        else zone.explain("this PC cannot close programs yet · update its agent");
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
                zone.hint(ActionZone.CANCEL_HINT);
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
                load(true);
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
