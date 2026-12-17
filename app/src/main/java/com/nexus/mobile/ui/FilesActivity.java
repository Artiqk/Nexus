package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Limits;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Timing;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Le dossier de l'utilisateur du PC, dossier par dossier : FILES (regarder ; un texte ou une
 * image s'ouvre sur le téléphone sans y être gardé) ou TRANSFER vers le téléphone (GET
 * l'enregistre dans Téléchargements/NEXUS). Toucher un fichier affiche sa fiche et le bouton
 * d'action en bas ; toucher un dossier l'ouvre ; retour remonte d'un dossier.
 */
public class FilesActivity extends NexusActivity {

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;
    /** MODE_BROWSE (FILES, par défaut) ou MODE_GET (TRANSFER vers le téléphone). */
    public static final String EXTRA_MODE = "files_mode";
    public static final String MODE_BROWSE = "browse";
    public static final String MODE_GET = "get";

    /** Les dossiers proposés en raccourcis, en haut du dossier de l'utilisateur, dans cet ordre. */
    private static final String[] SHORTCUTS = {"Desktop", "Documents", "Downloads", "Pictures", "Videos", "Music"};
    private static final String SEPARATOR = "\\";
    private static final String HOME = "~";
    private static final String UP = "..";
    private static final String ELLIPSIS = "…";
    /** Au-delà, le chemin du sous-titre est raccourci : « ~\…\Parent\Dossier ». */
    private static final int PATH_PARTS_SHOWN = 2;
    private static final String FILE_ROUTE = "/api/v1/commands/%s/file";
    private static final String FOLDER_ICON = "files";
    /** Le nom du paramètre si le catalogue n'est pas encore lu. */
    private static final String PATH_PARAMETER = "path";

    private static final float PAD_X_DP = 20;
    private static final float PAD_TOP_DP = 4;
    private static final float PAD_BOTTOM_DP = 16;
    private static final float ROW_PAD_X_DP = 8;
    private static final float ROW_PAD_Y_DP = 11;
    private static final float ICON_DP = 18;
    private static final float ICON_GAP_DP = 12;
    private static final float META_GAP_DP = 10;
    private static final float STATUS_TOP_DP = 12;
    private static final float BLOCK_PAD_DP = 10;
    private static final float BLOCK_MARGIN_DP = 8;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Agent agent;
    private boolean get;
    private TextView title;
    private TextView subtitle;
    private ScrollView scroll;
    private LinearLayout list;
    private TextView status;
    private LinearLayout details;
    private ActionZone zone;
    private TextViewer textViewer;

    /** Le dossier affiché, relatif au dossier de l'utilisateur (« » : lui-même). */
    private String path = "";
    private JSONObject selected;
    private Row selectedRow;
    private boolean listing;
    private boolean acting;

    /** Une ligne de la liste et ce qu'il faut repeindre quand elle est choisie. */
    private static final class Row {
        final LinearLayout view;
        final TextView name;
        final TextView meta;

        Row(LinearLayout view, TextView name, TextView meta) {
            this.view = view;
            this.name = name;
            this.meta = meta;
        }
    }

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
        get = MODE_GET.equals(getIntent().getStringExtra(EXTRA_MODE));

        LinearLayout page = Ui.column(this);
        LinearLayout top = Chrome.header(this, rootTitle(), "", this::applyDisplay);
        title = Chrome.title(top);
        subtitle = Chrome.subtitle(top);
        Chrome.addExit(this, top);
        page.addView(top, Ui.fill());

        scroll = new ScrollView(this);
        LinearLayout content = Ui.column(this);
        int pad = Ui.dp(this, PAD_X_DP);
        content.setPadding(pad, Ui.dp(this, PAD_TOP_DP), pad, Ui.dp(this, PAD_BOTTOM_DP));
        list = Ui.column(this);
        content.addView(list, Ui.fill());
        status = Ui.mono(this, "", TextSize.CAPTION, Palette.BRUME);
        content.addView(status, Ui.margins(Ui.fill(), this, STATUS_TOP_DP, 0));
        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        // La fiche du fichier choisi : son propre bloc, hors de la liste, toujours visible
        details = Blocks.frame(this, Ui.dp(this, BLOCK_PAD_DP));
        Ui.gone(details, true);
        LinearLayout.LayoutParams block = Ui.fill();
        block.setMargins(pad, Ui.dp(this, BLOCK_MARGIN_DP), pad, 0);
        page.addView(details, block);

        zone = new ActionZone(this);
        zone.onTap(this::act);
        page.addView(zone.view(), Ui.fill());
        applyDisplay();
        new HexBackdrop(this).alignAbove(page, zone.diamond());
        setPage(page);
        textViewer = new TextViewer(this, root);

        // Lancé depuis la page de la commande : le dossier de l'utilisateur est déjà lu
        Command ready = Screens.ready(CommandIds.FILE_LIST, agent.id);
        if (ready != null && !ready.isFailed() && ready.result instanceof JSONObject) {
            show("", (JSONObject) ready.result);
        } else {
            list("");
        }
    }

    /** SIMPLE / ADV : le losange ou le rectangle, sans relire le dossier. */
    private void applyDisplay() {
        zone.setSimple(Session.simpleDisplay(this));
    }

    private String rootTitle() {
        return get ? "Transfer" : "Files";
    }

    // --- Dossiers -------------------------------------------------------------------------

    /** Lit un dossier ; la liste actuelle reste jusqu'à la réponse. */
    private void list(final String target) {
        if (listing) return;
        listing = true;
        final Runnable slow = () -> say("> reading " + shown(target), false);
        handler.postDelayed(slow, Timing.LOADER_AFTER_MS);
        Runner.run(this, agent.id, CommandIds.FILE_LIST, pathParameter(CommandIds.FILE_LIST, target), (Command command, ApiException error) -> {
            listing = false;
            handler.removeCallbacks(slow);
            if (error != null && handleRevoked(error)) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                show(target, (JSONObject) command.result);
            } else {
                Sfx.failure(this);
                say("> cannot open " + shown(target) + "\n> " + Runner.why(command, error), true);
            }
        });
    }

    private void show(String folder, JSONObject result) {
        path = folder;
        unselect();
        list.removeAllViews();
        title.setText(folder.isEmpty() ? rootTitle() : last(folder));
        subtitle.setText(((get ? "TRANSFER" : "FILES") + " · " + agent.name + " · " + shown(folder)).toUpperCase(Locale.ROOT));

        JSONArray entries = result.optJSONArray("entries");
        List<JSONObject> all = new ArrayList<>();
        for (int i = 0; entries != null && i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry != null) all.add(entry);
        }
        if (folder.isEmpty()) {
            showRoot(all);
        } else {
            upRow();
            for (JSONObject entry : all) addEntry(entry);
        }
        String note = all.isEmpty() ? "> empty folder"
                : result.optBoolean("truncated", false) ? "> only the first " + all.size() + " items are listed" : "";
        say(note, false);
        scroll.scrollTo(0, 0);
    }

    /** Le dossier de l'utilisateur : les raccourcis d'abord, puis tout le reste. */
    private void showRoot(List<JSONObject> all) {
        List<JSONObject> rest = new ArrayList<>(all);
        List<JSONObject> shortcuts = new ArrayList<>();
        for (String name : SHORTCUTS) {
            for (JSONObject entry : all) {
                if (FileTypes.FOLDER.equals(entry.optString("kind")) && name.equalsIgnoreCase(entry.optString("name"))) {
                    shortcuts.add(entry);
                    rest.remove(entry);
                }
            }
        }
        if (!shortcuts.isEmpty()) {
            Blocks.section(list, Ui.title(this, "SHORTCUTS", TextSize.HEADING, Palette.CRAIE));
            for (JSONObject entry : shortcuts) addEntry(entry);
        }
        if (!rest.isEmpty()) {
            if (!shortcuts.isEmpty()) Blocks.section(list, Ui.title(this, "USER FOLDER", TextSize.HEADING, Palette.CRAIE));
            for (JSONObject entry : rest) addEntry(entry);
        }
    }

    private void open(String folder) {
        if (acting) return;
        Sfx.select(this);
        list(path.isEmpty() ? folder : path + SEPARATOR + folder);
    }

    private void up() {
        int cut = path.lastIndexOf(SEPARATOR);
        list(cut < 0 ? "" : path.substring(0, cut));
    }

    @Override
    public void onBackPressed() {
        if (textViewer != null && textViewer.isOpen()) {
            textViewer.close();
            return;
        }
        if (overlayOpen()) {
            super.onBackPressed();
            return;
        }
        if (!path.isEmpty() && !acting) {
            up();
            return;
        }
        super.onBackPressed();
    }

    // --- Lignes ---------------------------------------------------------------------------

    private void addEntry(final JSONObject entry) {
        final String name = entry.optString("name");
        String kind = entry.optString("kind");
        if (FileTypes.FOLDER.equals(kind)) {
            int items = entry.optInt("items", -1);
            Row row = row(name, items < 0 ? "" : Format.plural(items, "item"), true, true);
            row.view.setOnClickListener(v -> open(name));
            return;
        }
        long size = entry.optLong("size", -1);
        boolean tooBig = get && size > Limits.FILE_BYTES;
        final Row row = row(name, Format.bytes(size) + (tooBig ? " · too big" : ""), false, false);
        if (tooBig) {
            row.name.setTextColor(Palette.TRAIT);
            row.meta.setTextColor(Palette.TRAIT);
            return;
        }
        row.view.setOnClickListener(v -> select(entry, row));
    }

    /** « .. » : remonte d'un dossier. */
    private void upRow() {
        Row row = row(UP, "", false, true);
        row.view.setOnClickListener(v -> {
            if (!acting) up();
        });
    }

    /** Une ligne : icône de dossier (ou sa place), nom, détail à droite, « > » pour entrer. */
    private Row row(String name, String meta, boolean folder, boolean enter) {
        LinearLayout line = Ui.row(this);
        int padX = Ui.dp(this, ROW_PAD_X_DP);
        int padY = Ui.dp(this, ROW_PAD_Y_DP);
        line.setPadding(padX, padY, padX, padY);
        line.setClickable(true);
        ImageView icon = Pixels.icon(this, FOLDER_ICON, ICON_DP);
        icon.setVisibility(folder ? View.VISIBLE : View.INVISIBLE);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(icon.getLayoutParams().width, icon.getLayoutParams().height);
        iconParams.rightMargin = Ui.dp(this, ICON_GAP_DP);
        line.addView(icon, iconParams);
        TextView label = Ui.mono(this, name, TextSize.SMALL, Palette.CRAIE);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        line.addView(label, Ui.weight(1));
        TextView detail = Ui.mono(this, meta, TextSize.LEGEND, Palette.BRUME);
        LinearLayout.LayoutParams metaParams = Ui.wrap();
        metaParams.leftMargin = Ui.dp(this, META_GAP_DP);
        line.addView(detail, metaParams);
        TextView chevron = Ui.mono(this, ">", TextSize.LEAD, Palette.CRAIE);
        LinearLayout.LayoutParams chevronParams = Ui.wrap();
        chevronParams.leftMargin = Ui.dp(this, META_GAP_DP);
        line.addView(chevron, chevronParams);
        Ui.gone(chevron, !enter);

        LinearLayout wrap = Ui.column(this);
        wrap.addView(line, Ui.fill());
        wrap.addView(Blocks.rule(this), Blocks.ruleParams(this));
        list.addView(wrap, Ui.fill());
        return new Row(line, label, detail);
    }

    /** La ligne choisie s'inverse : fond blanc, texte noir. */
    private static void paint(Row row, boolean chosen) {
        row.view.setBackgroundColor(chosen ? Palette.CRAIE : Palette.TRANSPARENT);
        row.name.setTextColor(chosen ? Palette.NOIR : Palette.CRAIE);
        row.meta.setTextColor(chosen ? Palette.NOIR : Palette.BRUME);
    }

    // --- Fichier choisi -------------------------------------------------------------------

    private void select(JSONObject entry, Row row) {
        if (acting) return;
        if (entry == selected) {
            unselect();
            return;
        }
        unselect();
        Sfx.select(this);
        selected = entry;
        selectedRow = row;
        paint(row, true);
        showDetails(entry);
        offer(entry);
    }

    private void unselect() {
        if (selectedRow != null) paint(selectedRow, false);
        selected = null;
        selectedRow = null;
        details.removeAllViews();
        Ui.gone(details, true);
        zone.clear();
    }

    private void showDetails(JSONObject entry) {
        details.removeAllViews();
        Blocks.addSlashesTight(details);
        Ui.gone(details, false);
        TableLayout facts = Blocks.facts(this);
        String name = entry.optString("name");
        Blocks.fact(facts, "NAME", name, false);
        Blocks.fact(facts, "SIZE", Format.bytes(entry.optLong("size", -1)), false);
        Blocks.fact(facts, "TYPE", FileTypes.describe(name, entry.optString("kind")), false);
        Blocks.fact(facts, "MODIFIED", Format.date(entry.optLong("modified", 0)), false);
        if (get) Blocks.fact(facts, "TO", "phone · " + Downloads.WHERE, false);
        else Blocks.fact(facts, "CREATED", Format.date(entry.optLong("created", 0)), false);
        details.addView(facts, Ui.fill());
    }

    /** Le bouton qui convient au fichier choisi, ou pourquoi il n'y en a pas. */
    private void offer(JSONObject entry) {
        if (get) {
            if (!agent.commands.contains(CommandIds.FILE_GET)) zone.explain("this PC cannot send files yet · update its agent");
            else zone.offer("GET", "Download", false, "tap to download");
            return;
        }
        String kind = entry.optString("kind");
        boolean text = FileTypes.TEXT.equals(kind);
        boolean image = FileTypes.IMAGE.equals(kind);
        if (!agent.commands.contains(CommandIds.FILE_PREVIEW)) {
            zone.explain("this PC cannot show files yet · update its agent");
        } else if (!text && !image) {
            // Le nom ne dit rien : l'agent regarde le contenu (texte ou image)
            zone.offer("OPEN", "Open", false, "opens if it is text or an image");
        } else if (image && entry.optLong("size", 0) > Limits.IMAGE_PREVIEW_BYTES) {
            zone.explain("too big to open here · images up to " + Format.limit(Limits.IMAGE_PREVIEW_BYTES));
        } else {
            zone.offer("OPEN", "Open", false, "text and images · nothing is saved");
        }
    }

    private void act() {
        if (selected == null || acting) return;
        final JSONObject entry = selected;
        if (get) Downloads.whenAllowed(this, () -> download(entry));
        else preview(entry);
    }

    private String pathOf(JSONObject entry) {
        String name = entry.optString("name");
        return path.isEmpty() ? name : path + SEPARATOR + name;
    }

    // --- GET : vers Téléchargements/NEXUS ----------------------------------------------

    private void download(final JSONObject entry) {
        if (acting || entry != selected) return;
        final String name = entry.optString("name");
        final long size = entry.optLong("size", -1);
        start("> asking " + agent.name + " for " + name);
        zone.hint("to " + Downloads.WHERE);
        Runner.run(this, agent.id, CommandIds.FILE_GET, pathParameter(CommandIds.FILE_GET, pathOf(entry)), (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                failed(command, error, "tap to download");
                return;
            }
            JSONObject file = (JSONObject) command.result;
            Session.api().download(this, String.format(Locale.ROOT, FILE_ROUTE, command.requestId),
                    Downloads.file(this, file.optString("name", name), file.optString("mime", null)),
                    (got, total) -> {
                        long all = total > 0 ? total : size;
                        zone.progress(all > 0 ? got / (float) all : 0);
                        zone.say("> downloading " + Format.progress(got, all), false);
                    },
                    new Api.Callback() {
                        @Override
                        public void done(JSONObject body) {
                            finish("> saved in " + Downloads.WHERE + " · " + name, "tap to download");
                        }

                        @Override
                        public void failed(ApiException e) {
                            if (!handleRevoked(e)) FilesActivity.this.failed(null, e, "tap to download");
                        }
                    });
        });
    }

    // --- OPEN : regarder sans garder ----------------------------------------------------

    private void preview(final JSONObject entry) {
        final String name = entry.optString("name");
        final String hint = "text and images · nothing is saved";
        start("> opening " + name);
        Runner.run(this, agent.id, CommandIds.FILE_PREVIEW, pathParameter(CommandIds.FILE_PREVIEW, pathOf(entry)), (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                failed(command, error, hint);
                return;
            }
            final JSONObject result = (JSONObject) command.result;
            if (FileTypes.TEXT.equals(result.optString("kind"))) {
                finish("", hint);
                textViewer.show(result.optString("name", name), result.optLong("size", -1), result.optString("text"), result.optBoolean("truncated", false));
                return;
            }
            final Downloads.ImageSink sink = Downloads.image();
            final long size = result.optLong("size", -1);
            Session.api().download(this, String.format(Locale.ROOT, FILE_ROUTE, command.requestId), sink,
                    (got, total) -> {
                        long all = total > 0 ? total : size;
                        zone.progress(all > 0 ? got / (float) all : 0);
                        zone.say("> loading " + Format.progress(got, all), false);
                    },
                    new Api.Callback() {
                        @Override
                        public void done(JSONObject body) {
                            finish("", hint);
                            showImage(sink.bitmap(), result.optString("mime"), result.optString("name", name), false);
                        }

                        @Override
                        public void failed(ApiException e) {
                            if (!handleRevoked(e)) FilesActivity.this.failed(null, e, hint);
                        }
                    });
        });
    }

    // --- État de l'action ---------------------------------------------------------------

    private void start(String line) {
        acting = true;
        Sfx.send(this);
        zone.setBusy(true);
        zone.progress(0);
        zone.say(line, false);
    }

    private void finish(String line, String hint) {
        acting = false;
        Sfx.success(this);
        zone.setBusy(false);
        if (line.isEmpty()) zone.hideBar();
        else zone.progress(1);
        zone.say(line, false);
        zone.hint(hint);
    }

    private void failed(Command command, ApiException error, String hint) {
        acting = false;
        Sfx.failure(this);
        zone.setBusy(false);
        zone.hideBar();
        zone.say("> failed · " + Runner.why(command, error), true);
        zone.hint(hint);
    }

    // --- Outils ---------------------------------------------------------------------------

    /** Une ligne sous la liste (dossier vide, erreur), ou rien. */
    private void say(String text, boolean alert) {
        status.setText(text);
        status.setTextColor(alert ? Palette.ALERTE_TEXTE : Palette.BRUME);
        Ui.gone(status, text.isEmpty());
    }

    /** Le paramètre « path » de la commande, sous le nom que lui donne le catalogue. */
    private static JSONObject pathParameter(String cmdId, String value) {
        JSONObject parameters = new JSONObject();
        if (value.isEmpty()) return parameters;
        Catalogue catalogue = Session.catalogue();
        Catalogue.Command def = catalogue == null ? null : catalogue.command(cmdId);
        Catalogue.Parameter parameter = def == null ? null : def.parameter(Catalogue.Parameter.PATH);
        try {
            parameters.put(parameter == null ? PATH_PARAMETER : parameter.name, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return parameters;
    }

    /** « ~ », « ~\Documents », « ~\…\Photos\2026 ». */
    private static String shown(String folder) {
        if (folder.isEmpty()) return HOME;
        String[] parts = folder.split("\\\\");
        if (parts.length <= PATH_PARTS_SHOWN) return HOME + SEPARATOR + folder;
        return HOME + SEPARATOR + ELLIPSIS + SEPARATOR + parts[parts.length - 2] + SEPARATOR + parts[parts.length - 1];
    }

    private static String last(String folder) {
        return folder.substring(folder.lastIndexOf(SEPARATOR) + 1);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
