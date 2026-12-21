package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.LevelSlider;
import com.nexus.mobile.widget.MenuHex;
import com.nexus.mobile.widget.Palette;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Ajouter une étape : les mêmes icônes que les menus, groupées par onglet, et seulement les
 * commandes qui n'ont pas de page de résultat (le catalogue les marque « routine »). Une
 * commande qui attend une valeur (VOLUME, OUTPUT, WHISPER…) la demande juste après, avec le
 * losange ADD ; chaque application déclarée par le PC est sa propre case, comme dans le menu.
 * Le geste retour d'Android ramène de la valeur aux choix, puis à l'éditeur.
 */
public class RoutineStepActivity extends NexusActivity {

    static final String EXTRA_TITLE = "title";
    static final String EXTRA_STEP = "step";
    private static final int COLUMNS = 3;
    private static final float PAD_X_DP = 20;
    private static final float PAD_BOTTOM_DP = 24;
    private static final float GROUP_TOP_DP = 16;
    private static final float TAG_SP = 26;
    private static final float CELL_GAP_DP = 6;
    private static final float CELL_LABEL_SP = 15;
    private static final float VALUE_TOP_DP = 18;
    private static final float LEVEL_TOP_DP = 80;
    private static final float OUTPUT_DP = 44;
    private static final int DEFAULT_LEVEL = 30;
    private static final int NOTE_MAX = 40;

    private Agent agent;
    private String title;
    private TextView tag;
    private ScrollView scroll;
    private LinearLayout box;
    private ActionZone zone;
    /** La valeur demandée est à l'écran ; et ce que fait ADD. */
    private boolean asking;
    private Runnable add;
    /** Où en était la liste des choix, pour y revenir. */
    private int choicesY;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        agent = Session.agent(getIntent().getStringExtra(EXTRA_AGENT));
        title = getIntent().getStringExtra(EXTRA_TITLE);
        if (agent == null || Session.catalogue() == null) {
            finish();
            return;
        }
        if (title == null) title = "ROUTINE";
        LinearLayout page = Ui.column(this);
        page.addView(Chrome.header(this, agent), Ui.fill());
        int pad = Ui.dp(this, PAD_X_DP);
        tag = new TextView(this);
        Tags.style(tag, TAG_SP);
        LinearLayout.LayoutParams tagParams = Ui.fill();
        tagParams.leftMargin = pad;
        tagParams.rightMargin = pad;
        page.addView(tag, tagParams);
        box = Ui.column(this);
        box.setPadding(pad, 0, pad, Ui.dp(this, PAD_BOTTOM_DP));
        scroll = new ScrollView(this);
        scroll.addView(box);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        zone = new ActionZone(this);
        zone.onTap(() -> add.run());
        page.addView(zone.view(), Ui.fill());
        // Sans losange (les choix), le pavage reste centré sur l'écran
        new HexBackdrop(this).alignAbove(page, zone.diamond());
        setPage(page);
        showChoices();
    }

    @Override
    public void onBackPressed() {
        if (!asking) {
            super.onBackPressed();
            return;
        }
        Sfx.select(this);
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(box.getWindowToken(), 0);
        showChoices();
    }

    /** Une case : une commande, avec son paramètre d'application déjà rempli s'il y a lieu. */
    private static final class Choice {
        final Catalogue.Command def;
        final String label;
        final String appId;

        Choice(Catalogue.Command def, String label, String appId) {
            this.def = def;
            this.label = label;
            this.appId = appId;
        }
    }

    private void showChoices() {
        asking = false;
        tag.setText(Tags.path(title, "ADD_STEP"));
        Ui.gone(zone.view(), true);
        box.removeAllViews();
        Catalogue catalogue = Session.catalogue();
        for (Catalogue.Category category : catalogue.categories) {
            List<Choice> choices = new ArrayList<>();
            for (Catalogue.Command def : catalogue.in(category.id)) {
                if (!def.routine || def.planned || !agent.commands.contains(def.id)) continue;
                if (CommandIds.LAUNCH_APP.equals(def.id)) {
                    for (Agent.App app : agent.apps) choices.add(new Choice(def, app.name, app.id));
                } else {
                    choices.add(new Choice(def, def.tag, null));
                }
            }
            if (choices.isEmpty()) continue;
            box.addView(Tags.section(this, category.label), Ui.margins(Ui.wrap(), this, GROUP_TOP_DP, 0));
            LinearLayout line = null;
            for (int i = 0; i < choices.size(); i++) {
                if (i % COLUMNS == 0) {
                    line = Ui.row(this);
                    line.setGravity(Gravity.TOP);
                    box.addView(line, Ui.fill());
                }
                line.addView(cell(choices.get(i)), Ui.weight(1));
            }
            // Les cases de la dernière ligne gardent la même largeur
            for (int i = choices.size() % COLUMNS; i > 0 && i < COLUMNS; i++) line.addView(new View(this), Ui.weight(1));
        }
        TextView note = Ui.mono(this, "only commands that need no result page\n(no scans, Files, Processes…)", TextSize.CAPTION, Palette.BRUME);
        note.setGravity(Gravity.CENTER);
        box.addView(note, Ui.margins(Ui.fill(), this, GROUP_TOP_DP * 2, 0));
        scroll.post(() -> {
            if (!asking) scroll.scrollTo(0, choicesY);
        });
    }

    private LinearLayout cell(final Choice choice) {
        LinearLayout cell = Ui.column(this);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, Ui.dp(this, CELL_GAP_DP), 0, Ui.dp(this, CELL_GAP_DP));
        cell.addView(new MenuHex(this, choice.def.icon), Ui.fill());
        TextView label = new TextView(this);
        Tags.style(label, CELL_LABEL_SP);
        label.setText(Tags.of(choice.label));
        cell.addView(label, Ui.margins(Ui.wrap(), this, CELL_GAP_DP, 0));
        cell.setClickable(true);
        cell.setContentDescription(choice.label);
        cell.setOnClickListener(v -> {
            Sfx.select(this);
            picked(choice);
        });
        return cell;
    }

    /** La commande choisie : rendue tout de suite, ou après sa valeur. */
    private void picked(Choice choice) {
        Catalogue.Command def = choice.def;
        if (choice.appId != null) {
            JSONObject params = new JSONObject();
            put(params, appParameter(def), choice.appId);
            done(def, params, choice.label);
            return;
        }
        Catalogue.Parameter needed = null;
        for (Catalogue.Parameter p : def.parameters) if (p.required) needed = p;
        if (needed == null) {
            // Les commandes d'alimentation partent tout de suite (sans minuterie) dans une routine
            done(def, new JSONObject(), "");
        } else if (needed.is(Catalogue.Parameter.PERCENT)) {
            askLevel(def, needed);
        } else if (needed.is(Catalogue.Parameter.AUDIO_DEVICE)) {
            askOutput(def, needed);
        } else {
            askText(def, needed);
        }
    }

    private static String appParameter(Catalogue.Command def) {
        Catalogue.Parameter app = def.parameter(Catalogue.Parameter.APP);
        return app == null ? "app_id" : app.name;
    }

    /** La page d'une valeur, à la place des choix. ADD n'est offert qu'avec offerAdd(). */
    private void valuePage(Catalogue.Command def) {
        asking = true;
        choicesY = scroll.getScrollY();
        tag.setText(Tags.path("ADD_STEP", def.tag));
        box.removeAllViews();
        scroll.scrollTo(0, 0);
    }

    private void offerAdd(Runnable action) {
        add = action;
        zone.offer("ADD", "Add", false, "tap to add it to the routine");
    }

    private void askLevel(final Catalogue.Command def, final Catalogue.Parameter p) {
        valuePage(def);
        final LevelSlider slider = new LevelSlider(this, Ui.pixel(this), Ui.mono(this));
        slider.setLevel(DEFAULT_LEVEL);
        box.addView(slider, Ui.margins(Ui.fill(), this, LEVEL_TOP_DP, 0));
        offerAdd(() -> {
            JSONObject params = new JSONObject();
            put(params, p.name, String.valueOf(slider.level()));
            done(def, params, slider.level() + " %");
        });
    }

    private void askText(final Catalogue.Command def, final Catalogue.Parameter p) {
        valuePage(def);
        box.addView(Tags.section(this, p.label), Ui.margins(Ui.wrap(), this, VALUE_TOP_DP, 0));
        final EditText field = Ui.field(this, p.placeholder == null || p.placeholder.isEmpty() ? p.label : p.placeholder, p.max);
        if (p.is(Catalogue.Parameter.URL)) field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(field, Ui.fill());
        if (p.hint != null && !p.hint.isEmpty()) box.addView(Ui.mono(this, p.hint, TextSize.CAPTION, Palette.BRUME), Ui.margins(Ui.fill(), this, CELL_GAP_DP, 0));
        offerAdd(() -> {
            String value = field.getText().toString().trim();
            if (value.isEmpty()) {
                toast(p.label + " is required.");
                return;
            }
            JSONObject params = new JSONObject();
            put(params, p.name, value);
            // Un texte privé (presse-papiers) n'est pas répété à côté de l'étape
            done(def, params, p.secret ? value.length() + " characters" : value);
        });
    }

    private void askOutput(final Catalogue.Command def, final Catalogue.Parameter p) {
        valuePage(def);
        zone.explain("pick the output");
        final TextView wait = Ui.mono(this, "> reading the outputs of " + agent.name, TextSize.SMALL, Palette.BRUME);
        box.addView(wait, Ui.margins(Ui.fill(), this, VALUE_TOP_DP, 0));
        if (!agent.commands.contains(CommandIds.AUDIO_OUTPUTS)) {
            wait.setText("this PC cannot list its outputs");
            return;
        }
        // Sa propre colonne : une réponse qui arrive après un retour aux choix ne s'y ajoute pas
        final LinearLayout list = Ui.column(this);
        box.addView(list, Ui.fill());
        Runner.run(this, agent.id, CommandIds.AUDIO_OUTPUTS, null, (command, error) -> {
            JSONArray outputs = command != null && command.result instanceof JSONObject ? ((JSONObject) command.result).optJSONArray("outputs") : null;
            if (outputs == null) {
                wait.setText("cannot read the outputs · " + Runner.why(command, error));
                wait.setTextColor(Palette.ALERTE_TEXTE);
                return;
            }
            Ui.gone(wait, true);
            for (int i = 0; i < outputs.length(); i++) {
                final JSONObject output = outputs.optJSONObject(i);
                if (output != null) list.addView(outputRow(list, def, p, output), Ui.fill());
            }
        });
    }

    /** Une sortie : un toucher la choisit (ligne inversée) et offre ADD. */
    private TextView outputRow(final LinearLayout list, final Catalogue.Command def, final Catalogue.Parameter p, final JSONObject output) {
        TextView row = Ui.mono(this, output.optString("name", "?"), TextSize.BODY, Palette.CRAIE);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinHeight(Ui.dp(this, OUTPUT_DP));
        int pad = Ui.dp(this, CELL_GAP_DP);
        row.setPadding(pad, 0, pad, 0);
        row.setOnClickListener(v -> {
            Sfx.select(this);
            for (int i = 0; i < list.getChildCount(); i++) {
                boolean on = list.getChildAt(i) == v;
                list.getChildAt(i).setBackgroundColor(on ? Palette.CRAIE : Palette.TRANSPARENT);
                ((TextView) list.getChildAt(i)).setTextColor(on ? Palette.NOIR : Palette.CRAIE);
            }
            offerAdd(() -> {
                JSONObject params = new JSONObject();
                put(params, p.name, output.optString("id"));
                done(def, params, output.optString("name"));
            });
        });
        return row;
    }

    private void done(Catalogue.Command def, JSONObject params, String note) {
        JSONObject step = new JSONObject();
        put(step, "cmd_id", def.id);
        put(step, "parameters", params);
        put(step, "note", note.length() > NOTE_MAX ? note.substring(0, NOTE_MAX) : note);
        Sfx.success(this);
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_STEP, step.toString()));
        finish();
    }

    private static void put(JSONObject json, String key, Object value) {
        try {
            json.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
