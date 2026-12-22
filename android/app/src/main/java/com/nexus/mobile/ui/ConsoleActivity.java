package com.nexus.mobile.ui;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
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
import com.nexus.mobile.widget.HexGlyph;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Scanlines;

/**
 * SHELL en mode CONSOLE : l'historique de la session, puis l'invite à la suite, comme dans cmd.exe
 * (maquette shell-send-v2). Le dossier est gardé d'une commande à l'autre (cd marche). Un carré cyan
 * ou rouge donne le code de sortie. Les puces remplissent l'invite, l'hexagone l'envoie sans clavier.
 * La session vit tant que l'application tourne, par PC.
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
    /** La barre du bas (puces et envoi), aussi la zone à toucher de l'hexagone. */
    private static final float FOOT_DP = 48;
    private static final float SEND_PAD_DP = 7;
    private static final float SEND_ICON_DP = 16;
    private static final float VEIL_LINE_DP = 4;

    /** Une commande passée et sa réponse. */
    private static final class Entry {
        final String command;
        /** Le dossier où elle a été lancée. */
        final String cwd;
        String out = "";
        String err = "";
        /** null : pas de code (échec avant le PC, ou en cours). */
        Integer exit;
        double seconds;

        Entry(String command, String cwd) {
            this.command = command;
            this.cwd = cwd;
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
    /** La ligne de saisie, sous la dernière réponse : cachée pendant qu'une commande tourne. */
    private LinearLayout line;
    private TextView prompt;
    private EditText input;
    private ImageView send;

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
        GradientDrawable veil = new GradientDrawable();
        veil.setColor(Palette.VOILE_TERMINAL);
        veil.setStroke(Ui.dp(this, 1), Palette.TRAIT);
        scroll.setBackground(new LayerDrawable(new Drawable[]{
                new Scanlines(Ui.dp(this, VEIL_LINE_DP), Ui.dp(this, 1), Palette.LIGNES_TERMINAL), veil}));
        scroll.setFillViewport(true);
        // La ligne de saisie garde sa marge avec le cadre quand le champ se ramène dans la vue
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(pad);
        LinearLayout terminal = Ui.column(this);
        terminal.setPadding(pad, pad, pad, pad);
        terminal.setOnClickListener(v -> type());
        history = Ui.column(this);
        terminal.addView(history, Ui.fill());
        scroll.addView(terminal);
        LinearLayout.LayoutParams frame = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
        frame.setMargins(Ui.dp(this, 20), 0, Ui.dp(this, 20), Ui.dp(this, 12));
        page.addView(scroll, frame);

        line = Ui.row(this);
        prompt = Ui.mono(this, "", TextSize.CAPTION, Palette.CYAN);
        prompt.setSingleLine(true);
        prompt.setEllipsize(TextUtils.TruncateAt.START);
        prompt.setMaxWidth(getResources().getDisplayMetrics().widthPixels / 2);
        line.addView(prompt, Ui.wrap());
        input = new EditText(this);
        input.setBackground(null);
        input.setTypeface(Ui.mono(this));
        input.setTextSize(TextSize.CAPTION);
        input.setTextColor(Palette.CRAIE);
        input.setSingleLine(true);
        input.setPadding(0, 0, 0, 0);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(COMMAND_MAX)});
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setOnEditorActionListener((v, action, event) -> {
            run();
            return true;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                showSend();
            }
        });
        line.addView(input, Ui.weight(1));
        terminal.addView(line, Ui.fill());

        LinearLayout foot = Ui.row(this);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        foot.setBackgroundColor(Palette.GRAPHITE);
        foot.addView(chips(), Ui.weight(1));
        send = new ImageView(this);
        int inset = Ui.dp(this, SEND_PAD_DP);
        send.setPadding(inset, inset, inset, inset);
        send.setContentDescription("Send");
        send.setOnClickListener(v -> run());
        int side = Ui.dp(this, FOOT_DP);
        foot.addView(send, new LinearLayout.LayoutParams(side, side));
        page.addView(foot, Ui.fill());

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
            GradientDrawable edge = new GradientDrawable();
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
        scrollDown();
    }

    private void showPrompt() {
        prompt.setText(shell.cwd + "> ");
        // Transparente et non GONE : le curseur reste dans le champ, et le clavier ouvert
        line.setAlpha(shell.running ? 0 : 1);
        showSend();
    }

    /** Hexagone blanc : prêt à envoyer. Contour gris : ligne vide, ou une commande tourne. */
    private void showSend() {
        boolean ready = !shell.running && !input.getText().toString().trim().isEmpty();
        Drawable play = Pixels.drawable(this, "play");
        play.setTint(ready ? Palette.NOIR : Palette.TRAIT);
        LayerDrawable hex = new LayerDrawable(new Drawable[]{HexGlyph.send(this, ready), play});
        int icon = Ui.dp(this, SEND_ICON_DP);
        hex.setLayerSize(1, icon, icon);
        hex.setLayerGravity(1, Gravity.CENTER);
        send.setImageDrawable(hex);
        send.setEnabled(ready);
    }

    /** Un toucher dans le terminal : on écrit au bout de la ligne. */
    private void type() {
        if (shell.running) return;
        input.requestFocus();
        getSystemService(InputMethodManager.class).showSoftInput(input, 0);
    }

    private void run() {
        final String command = input.getText().toString().trim();
        if (command.isEmpty() || shell.running) return;
        shell.running = true;
        input.setText("");
        final Entry entry = new Entry(command, shell.cwd);
        shell.entries.add(entry);
        history.addView(view(entry));
        showPrompt();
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
        SpannableString typed = new SpannableString(entry.cwd + "> " + entry.command);
        typed.setSpan(new ForegroundColorSpan(Palette.CYAN), 0, entry.cwd.length() + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        block.addView(Ui.mono(this, typed, TextSize.CAPTION, Palette.CRAIE), Ui.fill());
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
        // Pas fullScroll : il donnerait le curseur à l'invite, et le clavier s'ouvrirait tout seul
        scroll.post(() -> scroll.scrollTo(0, scroll.getChildAt(0).getBottom()));
    }
}
