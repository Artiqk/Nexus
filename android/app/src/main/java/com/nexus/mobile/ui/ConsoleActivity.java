package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;

/**
 * SHELL en mode CONSOLE (maquette H1) : l'historique de la session, l'invite en bas, le dossier
 * gardé d'une commande à l'autre (cd marche). Un carré cyan ou rouge donne le code de sortie.
 * Les puces remplissent l'invite. La session vit tant que l'application tourne, par PC.
 */
public class ConsoleActivity extends NexusActivity {

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;

    /** Le dossier de départ : l'agent prend le dossier de l'utilisateur pour un dossier qui n'existe pas. */
    private static final String HOME = "~";
    private static final String[] CHIPS = {"ipconfig", "tasklist", "systeminfo", "dir"};
    private static final String LAST = "↑ last";
    /** Au-delà, la sortie d'une commande est coupée (le texte entier reste dans l'historique des commandes). */
    private static final int LINES_SHOWN = 200;
    private static final int COMMAND_MAX = 2000;

    private static final float PAD_X_DP = 14;
    private static final float LABEL_SP = 30;
    private static final float ENTRY_GAP_DP = 12;
    private static final float EXIT_DP = 10;
    private static final float CHIP_GAP_DP = 6;
    private static final float CHIP_PAD_X_DP = 8;
    private static final float CHIP_PAD_Y_DP = 4;
    private static final float PROMPT_PAD_DP = 10;

    /** Une commande passée et sa réponse. */
    private static final class Entry {
        final String command;
        String out = "";
        String err = "";
        /** null : pas de code (échec avant le PC, ou en cours). */
        Integer exit;
        double seconds;

        Entry(String command) {
            this.command = command;
        }
    }

    /** La session d'un PC : son dossier et ses commandes. */
    private static final class Shell {
        String cwd = HOME;
        final List<Entry> entries = new ArrayList<>();
        boolean running;
        /** La console affichée, ou null : une commande finit même si on a quitté l'écran. */
        ConsoleActivity screen;
    }

    private static final Map<String, Shell> SHELLS = new HashMap<>();

    private Agent agent;
    private Shell shell;
    private ScrollView scroll;
    private LinearLayout history;
    private TextView prompt;
    private EditText input;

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
        shell = SHELLS.get(agent.id);
        if (shell == null) SHELLS.put(agent.id, shell = new Shell());
        shell.screen = this;
        int pad = Ui.dp(this, PAD_X_DP);

        LinearLayout page = Ui.column(this);
        LinearLayout top = Chrome.header(this, agent.name, "");
        Chrome.subtitle(top).setVisibility(View.GONE);
        Chrome.addExit(this, top);
        page.addView(top, Ui.fill());
        TextView label = new TextView(this);
        Tags.style(label, LABEL_SP);
        label.setText(Tags.path("INTEL", "SHELL"));
        LinearLayout.LayoutParams labelParams = Ui.fill();
        labelParams.setMargins(Ui.dp(this, 20), 0, Ui.dp(this, 20), 0);
        page.addView(label, labelParams);
        TextView about = Ui.mono(this, "cmd.exe · " + agent.name + " · folder kept", TextSize.LEGEND, Palette.BRUME);
        about.setPadding(Ui.dp(this, 20), Ui.dp(this, 6), Ui.dp(this, 20), Ui.dp(this, 6));
        page.addView(about, Ui.fill());

        scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xC7000000);
        history = Ui.column(this);
        history.setPadding(pad, pad, pad, pad);
        scroll.addView(history);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        page.addView(chips(), Ui.fill());

        LinearLayout bar = Ui.row(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Palette.GRAPHITE);
        bar.setPadding(pad, 0, pad, 0);
        prompt = Ui.mono(this, "", TextSize.SMALL, Palette.CYAN);
        prompt.setSingleLine(true);
        prompt.setEllipsize(TextUtils.TruncateAt.START);
        prompt.setMaxWidth(getResources().getDisplayMetrics().widthPixels / 2);
        bar.addView(prompt, Ui.wrap());
        input = new EditText(this);
        input.setBackground(null);
        input.setTypeface(Ui.mono(this));
        input.setTextSize(TextSize.SMALL);
        input.setTextColor(Palette.CRAIE);
        input.setSingleLine(true);
        input.setPadding(Ui.dp(this, 6), Ui.dp(this, PROMPT_PAD_DP), 0, Ui.dp(this, PROMPT_PAD_DP));
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(COMMAND_MAX)});
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setOnEditorActionListener((v, action, event) -> {
            run();
            return true;
        });
        bar.addView(input, Ui.weight(1));
        page.addView(bar, Ui.fill());

        page.setBackground(new HexBackdrop(this));
        setPage(page);
        for (Entry entry : shell.entries) history.addView(view(entry));
        showPrompt();
        scrollDown();
    }

    private HorizontalScrollView chips() {
        LinearLayout row = Ui.row(this);
        int pad = Ui.dp(this, PAD_X_DP);
        row.setPadding(pad, Ui.dp(this, 8), pad, Ui.dp(this, 8));
        List<String> names = new ArrayList<>();
        for (String c : CHIPS) names.add(c);
        names.add(LAST);
        for (final String name : names) {
            TextView chip = Ui.mono(this, name, TextSize.CAPTION, Palette.CRAIE_ENFONCEE);
            android.graphics.drawable.GradientDrawable edge = new android.graphics.drawable.GradientDrawable();
            edge.setStroke(Ui.dp(this, 1), Palette.ENCRE_DOUCE);
            chip.setBackground(edge);
            chip.setPadding(Ui.dp(this, CHIP_PAD_X_DP), Ui.dp(this, CHIP_PAD_Y_DP), Ui.dp(this, CHIP_PAD_X_DP), Ui.dp(this, CHIP_PAD_Y_DP));
            chip.setOnClickListener(v -> fill(LAST.equals(name) ? last() : name));
            LinearLayout.LayoutParams params = Ui.wrap();
            params.rightMargin = Ui.dp(this, CHIP_GAP_DP);
            row.addView(chip, params);
        }
        HorizontalScrollView strip = new HorizontalScrollView(this);
        strip.setHorizontalScrollBarEnabled(false);
        strip.addView(row);
        return strip;
    }

    private String last() {
        return shell.entries.isEmpty() ? "" : shell.entries.get(shell.entries.size() - 1).command;
    }

    private void fill(String text) {
        Sfx.select(this);
        input.setText(text);
        input.setSelection(input.getText().length());
        input.requestFocus();
    }

    private void showPrompt() {
        prompt.setText(shell.cwd + ">");
    }

    private void run() {
        final String command = input.getText().toString().trim();
        if (command.isEmpty() || shell.running) return;
        shell.running = true;
        input.setText("");
        final Entry entry = new Entry(command);
        shell.entries.add(entry);
        history.addView(view(entry));
        scrollDown();
        JSONObject params = new JSONObject();
        try {
            params.put("command", command);
            params.put("cwd", shell.cwd);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        // Sans écran propriétaire : la réponse arrive dans la session, même console fermée
        final Shell session = shell;
        Runner.run(null, agent.id, CommandIds.SHELL, params, (Command done, ApiException error) -> {
            session.running = false;
            if (done != null && !done.isFailed() && done.result instanceof JSONObject) {
                JSONObject result = (JSONObject) done.result;
                entry.out = result.optString("stdout", "");
                entry.err = result.optString("stderr", "");
                entry.exit = result.optInt("exit_code", 0);
                String cwd = result.optString("cwd", "");
                if (!cwd.isEmpty()) session.cwd = cwd;
                if (done.took() > 0) entry.seconds = done.took() / 1000.0;
            } else {
                entry.err = Runner.why(done, error);
            }
            if (session.screen != null) session.screen.answered(entry);
        });
    }

    /** La réponse est là : l'entrée se redessine à sa place (une vue par entrée, même ordre). */
    private void answered(Entry entry) {
        int at = shell.entries.indexOf(entry);
        history.removeViewAt(at);
        history.addView(view(entry), at);
        showPrompt();
        scrollDown();
    }

    @Override
    protected void onDestroy() {
        if (shell != null && shell.screen == this) shell.screen = null;
        super.onDestroy();
    }

    /** Une commande : la ligne tapée, la sortie (grise), les erreurs (rouges), le code de sortie. */
    private View view(Entry entry) {
        LinearLayout block = Ui.column(this);
        block.addView(Ui.mono(this, "> " + entry.command, TextSize.CAPTION, Palette.CRAIE), Ui.fill());
        boolean pending = entry.exit == null && entry.err.isEmpty();
        if (pending) {
            block.addView(Ui.mono(this, "running…", TextSize.LEGEND, Palette.BRUME), Ui.fill());
        }
        if (!entry.out.trim().isEmpty()) block.addView(Ui.mono(this, cut(entry.out), TextSize.LEGEND, Palette.BRUME), Ui.fill());
        if (!entry.err.trim().isEmpty()) block.addView(Ui.mono(this, cut(entry.err), TextSize.LEGEND, Palette.ALERTE_TEXTE), Ui.fill());
        if (!pending) {
            boolean ok = entry.exit != null && entry.exit == 0;
            LinearLayout mark = Ui.row(this);
            mark.setGravity(Gravity.CENTER_VERTICAL);
            View square = new View(this);
            square.setBackgroundColor(ok ? Palette.CYAN : Palette.ALERTE);
            int size = Ui.dp(this, EXIT_DP);
            mark.addView(square, new LinearLayout.LayoutParams(size, size));
            String text = entry.exit == null ? "failed" : String.format(Locale.ROOT, "exit %d · %.1f s", entry.exit, entry.seconds);
            TextView code = Ui.mono(this, text, TextSize.LEGEND, ok ? Palette.CYAN : Palette.ALERTE_TEXTE);
            code.setPadding(Ui.dp(this, 6), 0, 0, 0);
            mark.addView(code, Ui.wrap());
            block.addView(mark, Ui.margins(Ui.fill(), this, 4, 0));
        }
        block.setPadding(0, 0, 0, Ui.dp(this, ENTRY_GAP_DP));
        return block;
    }

    /** Les LINES_SHOWN premières lignes, puis « … N more lines ». */
    private static String cut(String text) {
        String[] lines = text.replace("\r", "").replaceAll("\n+$", "").split("\n", -1);
        if (lines.length <= LINES_SHOWN) return TextUtils.join("\n", lines);
        StringBuilder shown = new StringBuilder();
        for (int i = 0; i < LINES_SHOWN; i++) shown.append(lines[i]).append('\n');
        return shown.append("… ").append(lines.length - LINES_SHOWN).append(" more lines").toString();
    }

    private void scrollDown() {
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }
}
