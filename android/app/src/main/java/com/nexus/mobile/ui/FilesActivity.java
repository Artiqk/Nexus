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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Le dossier de l'utilisateur du PC, dossier par dossier : FILES (regarder ; un texte ou une
 * image s'ouvre sur le téléphone sans y être gardé) ou TRANSFER vers le téléphone (GET
 * l'enregistre dans Téléchargements/NEXUS). Toucher un fichier affiche sa fiche et le bouton
 * d'action en bas ; toucher un dossier l'ouvre ; retour remonte d'un dossier.
 *
 * Depuis 0.12, FILES porte aussi SEARCH (par nom, dans ce dossier et en dessous), RENAME,
 * DELETE (tenu, vers la Corbeille) et la sous-page TRANSFER : ↓ PHONE (cocher des fichiers,
 * GET) ou ↑ PC (choisir des fichiers du téléphone, SEND dans ce dossier).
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
    /** Le dossier demandé pendant une lecture : lu juste après, à la place du résultat en cours. */
    private String queued;
    /** Où l'on en était dans chaque dossier : on y revient en remontant. */
    private final Map<String, Integer> scrolls = new HashMap<>();
    private boolean acting;

    // --- 0.12 : SEARCH, TRANSFER, RENAME, DELETE ---
    /** La sous-page TRANSFER, et son sens (gardé d'une ouverture à l'autre). */
    private boolean transfer;
    private static boolean toPc;
    private LinearLayout tools;
    private TextView searchButton;
    private TextView transferButton;
    private com.nexus.mobile.widget.RailSwitch direction;
    private android.widget.EditText searchField;
    private boolean searching;
    /** ↓ PHONE : les fichiers cochés, par nom, dans l'ordre de la liste. */
    private final Map<String, JSONObject> ticked = new LinkedHashMap<>();
    /** ↓ PHONE : les fichiers de la file en cours qui ont échoué. */
    private final List<String> missed = new ArrayList<>();
    /** Les lignes du dossier affiché, par nom : pour cocher, et retrouver un fichier après un renommage. */
    private final Map<String, Object[]> rows = new HashMap<>();
    /** Après une recherche ou un renommage : le fichier à choisir une fois le dossier lu. */
    private String pendingSelect;
    /** DELETE armé : le losange rouge se tient 0,5 s. */
    private boolean deleteArmed;
    private long holdStart = -1;
    private Sfx.Playing holdSound;
    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0 || selected == null) return;
            float p = Math.min(1, (android.os.SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            zone.progress(p);
            zone.say(String.format(Locale.ROOT, "> deleting %s · %d %%", selected.optString("name"), Math.round(p * 100)), true);
            if (p >= 1) {
                holdStart = -1;
                delete(selected);
            } else {
                handler.postDelayed(this, Timing.FRAME_MS);
            }
        }
    };
    private static final float TOOL_GAP_DP = 8;
    /** Le rail ↓ PHONE | ↑ PC. */
    private static final float RAIL_DP = 160;
    private static final float TOOL_SP = 13;
    private static final float BOX_DP = 12;
    private static final String DELETE_HINT = "hold to send it to the Recycle Bin";

    /** Une ligne de la liste et ce qu'il faut repeindre quand elle est choisie. */
    private static final class Row {
        final LinearLayout view;
        final TextView name;
        final TextView meta;
        final ImageView icon;

        Row(LinearLayout view, TextView name, TextView meta, ImageView icon) {
            this.view = view;
            this.name = name;
            this.meta = meta;
            this.icon = icon;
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
        LinearLayout top = Chrome.header(this, rootTitle(), "");
        title = Chrome.title(top);
        subtitle = Chrome.subtitle(top);
        Chrome.addExit(this, top);
        page.addView(top, Ui.fill());
        if (!get) page.addView(toolbar(), Ui.fill());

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
        zone.onHold(this::touchDelete);
        page.addView(zone.view(), Ui.fill());
        // Pavage fixe autour du centre de l'écran, comme toutes les pages
        page.setBackground(new HexBackdrop(this));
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

    private String rootTitle() {
        return get || transfer ? "Transfer" : "Files";
    }

    // --- Dossiers -------------------------------------------------------------------------

    /** Lit un dossier ; la liste actuelle reste jusqu'à la réponse. */
    private void list(final String target) {
        if (listing) {
            queued = target;
            return;
        }
        if (!searching) scrolls.put(path, scroll.getScrollY());
        listing = true;
        final Runnable slow = () -> say("> reading " + shown(target), false);
        handler.postDelayed(slow, Timing.LOADER_AFTER_MS);
        Runner.run(this, agent.id, CommandIds.FILE_LIST, pathParameter(CommandIds.FILE_LIST, target), (Command command, ApiException error) -> {
            listing = false;
            handler.removeCallbacks(slow);
            if (error != null && handleRevoked(error)) return;
            if (listQueued()) return;
            if (command != null && !command.isFailed() && command.result instanceof JSONObject) {
                show(target, (JSONObject) command.result);
            } else {
                Sfx.failure(this);
                say("> cannot open " + shown(target) + "\n> " + Runner.why(command, error), true);
            }
        });
    }

    /** Un dossier a été touché pendant la lecture : il passe avant ce résultat. */
    private boolean listQueued() {
        if (queued == null) return false;
        String next = queued;
        queued = null;
        list(next);
        return true;
    }

    private void show(String folder, JSONObject result) {
        path = folder;
        unselect();
        list.removeAllViews();
        title.setText(folder.isEmpty() ? rootTitle() : last(folder));
        subtitle.setText(((get || transfer ? "TRANSFER" : "FILES") + " · " + agent.name + " · " + shown(folder)).toUpperCase(Locale.ROOT));
        rows.clear();
        ticked.clear();
        searching = false;
        if (searchField != null) Ui.gone(searchField, true);

        JSONArray entries = result.optJSONArray("entries");
        List<JSONObject> all = new ArrayList<>();
        for (int i = 0; entries != null && i < entries.length(); i++) {
            JSONObject entry = entries.optJSONObject(i);
            if (entry != null) all.add(entry);
        }
        if (folder.isEmpty()) {
            showRoot(all);
        } else {
            crumbs(folder);
            upRow();
            for (JSONObject entry : all) addEntry(entry);
        }
        String note = all.isEmpty() ? "> empty folder"
                : result.optBoolean("truncated", false) ? "> only the first " + all.size() + " items are listed" : "";
        say(note, false);
        Integer y = scrolls.get(folder);
        scroll.post(() -> scroll.scrollTo(0, y == null ? 0 : y));
        if (transfer) offerTransfer();
        if (pendingSelect != null) {
            Object[] found = rows.get(pendingSelect);
            pendingSelect = null;
            if (found != null) {
                Row row = (Row) found[1];
                select((JSONObject) found[0], row);
                View line = (View) row.view.getParent();
                scroll.post(() -> scroll.scrollTo(0, line.getTop()));
            }
        }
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
        if (searching && !acting) {
            closeSearch();
            return;
        }
        if (!path.isEmpty() && !acting) {
            up();
            return;
        }
        if (transfer && !acting) {
            setTransfer(false);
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
        boolean tooBig = (get || (transfer && !toPc)) && size > Limits.FILE_BYTES;
        final Row row = row(name, FileTypes.describe(name, kind) + " · " + Format.bytes(size) + (tooBig ? " · too big" : ""), false, false);
        rows.put(name, new Object[]{entry, row});
        if (tooBig) {
            row.name.setTextColor(Palette.TRAIT);
            row.meta.setTextColor(Palette.TRAIT);
            return;
        }
        if (transfer && !toPc) {
            // ↓ PHONE : une case à cocher à la place de l'icône
            row.icon.setImageDrawable(box(false));
            row.icon.setVisibility(View.VISIBLE);
            row.view.setOnClickListener(v -> tick(entry, row));
            return;
        }
        // ↑ PC : les fichiers du PC sont là pour voir où l'on envoie, pas pour être choisis
        if (transfer) return;
        row.view.setOnClickListener(v -> select(entry, row));
    }

    /** « ~ \ Documents \ Photos » : chaque dossier parent s'ouvre d'un toucher. */
    private void crumbs(String folder) {
        android.text.SpannableStringBuilder text = new android.text.SpannableStringBuilder();
        crumb(text, HOME, "");
        String[] parts = folder.split("\\\\");
        String at = "";
        for (int i = 0; i < parts.length; i++) {
            at = i == 0 ? parts[0] : at + SEPARATOR + parts[i];
            text.append(" ").append(SEPARATOR).append(" ");
            if (i == parts.length - 1) text.append(parts[i]);
            else crumb(text, parts[i], at);
        }
        TextView view = Ui.mono(this, text, TextSize.LEGEND, Palette.BRUME);
        view.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        list.addView(view, Ui.margins(Ui.fill(), this, 0, TOOL_GAP_DP));
    }

    private void crumb(android.text.SpannableStringBuilder text, String label, final String target) {
        int start = text.length();
        text.append(label);
        text.setSpan(new android.text.style.ClickableSpan() {
            @Override
            public void onClick(View v) {
                if (acting) return;
                Sfx.select(FilesActivity.this);
                list(target);
            }

            @Override
            public void updateDrawState(android.text.TextPaint paint) {
                paint.setColor(Palette.CRAIE);
                paint.setUnderlineText(true);
            }
        }, start, text.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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
        return new Row(line, label, detail, icon);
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
        deleteArmed = false;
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
        if (get || transfer) return;
        // RENAME et DELETE, sous la fiche
        LinearLayout actions = Ui.row(this);
        TextView rename = tool("RENAME", v -> showRename(entry));
        actions.addView(rename, Ui.wrap());
        boolean canDelete = agent.commands.contains(CommandIds.FILE_DELETE);
        TextView delete = tool("DELETE", v -> armDelete(entry));
        delete.setTextColor(Palette.ALERTE_TEXTE);
        LinearLayout.LayoutParams gap = Ui.wrap();
        gap.leftMargin = Ui.dp(this, TOOL_GAP_DP);
        actions.addView(delete, gap);
        Ui.gone(rename, !agent.commands.contains(CommandIds.FILE_RENAME));
        Ui.gone(delete, !canDelete);
        details.addView(actions, Ui.margins(Ui.wrap(), this, BLOCK_PAD_DP, 0));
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
        if (transfer) {
            actTransfer();
            return;
        }
        if (deleteArmed) return;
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
        download(entry, null);
    }

    /** then : la suite (↓ PHONE, fichier coché suivant), ou null ; appelée aussi si ce fichier échoue. */
    private void download(final JSONObject entry, final Runnable then) {
        if (acting || (then == null && entry != selected)) return;
        final String name = entry.optString("name");
        final long size = entry.optLong("size", -1);
        start("> asking " + agent.name + " for " + name);
        zone.hint("to " + Downloads.WHERE);
        Runner.run(this, agent.id, CommandIds.FILE_GET, pathParameter(CommandIds.FILE_GET, pathOf(entry)), (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                failed(command, error, "tap to download");
                skip(name, then);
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
                            if (then != null) then.run();
                        }

                        @Override
                        public void failed(ApiException e) {
                            if (handleRevoked(e)) return;
                            FilesActivity.this.failed(null, e, "tap to download");
                            skip(name, then);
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

    // --- Barre d'outils : SEARCH, TRANSFER ------------------------------------------------

    private View toolbar() {
        LinearLayout bar = Ui.column(this);
        int pad = Ui.dp(this, PAD_X_DP);
        bar.setPadding(pad, Ui.dp(this, PAD_TOP_DP), pad, 0);
        tools = Ui.row(this);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        searchButton = tool("SEARCH", v -> openSearch());
        withIcon(searchButton, "search");
        tools.addView(searchButton, Ui.wrap());
        transferButton = tool("TRANSFER", v -> setTransfer(true));
        withIcon(transferButton, "transfer");
        LinearLayout.LayoutParams gap = Ui.wrap();
        gap.leftMargin = Ui.dp(this, TOOL_GAP_DP);
        tools.addView(transferButton, gap);
        TextView refresh = tool("REFRESH", v -> {
            if (acting) return;
            Sfx.select(this);
            if (searching) closeSearch();
            else list(path);
        });
        LinearLayout.LayoutParams refreshGap = Ui.wrap();
        refreshGap.leftMargin = Ui.dp(this, TOOL_GAP_DP);
        tools.addView(refresh, refreshGap);
        Ui.gone(searchButton, !agent.commands.contains(CommandIds.FILE_SEARCH));
        Ui.gone(transferButton, !agent.commands.contains(CommandIds.DROP_FILE) && !agent.commands.contains(CommandIds.FILE_GET));
        direction = new com.nexus.mobile.widget.RailSwitch(this, Ui.pixel(this), Ui.mono(this), "Transfer", "", "↓ PHONE", "↑ PC").width(RAIL_DP);
        // Rail : la partie droite (↑ PC) est celle que setRight(true) allume ; un tick, pas de son
        direction.setListener(right -> {
            if (acting) {
                direction.setRight(toPc);
                return;
            }
            toPc = right;
            list(path);
        });
        Ui.gone(direction, true);
        tools.addView(direction, Ui.wrap());
        bar.addView(tools, Ui.fill());

        searchField = Ui.field(this, "name contains…", 100);
        searchField.setTypeface(Ui.mono(this));
        searchField.setSingleLine(true);
        searchField.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchField.setOnEditorActionListener((v, action, event) -> {
            search(searchField.getText().toString().trim());
            return true;
        });
        Ui.gone(searchField, true);
        bar.addView(searchField, Ui.margins(Ui.fill(), this, TOOL_GAP_DP, 0));
        return bar;
    }

    /** Un bouton d'étiquette « \\NAME » (SEARCH, TRANSFER, RENAME, DELETE). */
    private TextView tool(String name, View.OnClickListener click) {
        TextView view = new TextView(this);
        Tags.style(view, TOOL_SP);
        view.setText(Tags.of(name));
        view.setClickable(true);
        view.setOnClickListener(click);
        view.setContentDescription(name.toLowerCase(Locale.ROOT));
        return view;
    }

    /** L'icône 16 px devant le mot (SEARCH, TRANSFER), noire sur l'étiquette blanche, nette. */
    private void withIcon(TextView view, String name) {
        int size = Math.round(view.getTextSize());
        android.graphics.drawable.BitmapDrawable glyph = new android.graphics.drawable.BitmapDrawable(getResources(), Pixels.bitmap(this, name));
        glyph.setFilterBitmap(false);
        glyph.setBounds(0, 0, size, size);
        glyph.setColorFilter(view.getCurrentTextColor(), android.graphics.PorterDuff.Mode.SRC_IN);
        view.setCompoundDrawables(glyph, null, null, null);
        view.setCompoundDrawablePadding(Ui.dp(this, 4));
    }

    // --- TRANSFER : ↓ PHONE / ↑ PC ------------------------------------------------------

    private void setTransfer(boolean on) {
        if (acting) return;
        Sfx.select(this);
        transfer = on;
        Ui.gone(searchButton, on || !agent.commands.contains(CommandIds.FILE_SEARCH));
        Ui.gone(transferButton, on);
        Ui.gone(direction, !on);
        direction.setRight(toPc);
        unselect();
        list(path);
    }

    private void tick(JSONObject entry, Row row) {
        if (acting) return;
        Sfx.select(this);
        String name = entry.optString("name");
        boolean on = !ticked.containsKey(name);
        if (on) ticked.put(name, entry);
        else ticked.remove(name);
        row.icon.setImageDrawable(box(on));
        offerTransfer();
    }

    private void offerTransfer() {
        details.removeAllViews();
        Ui.gone(details, true);
        if (toPc) {
            if (!agent.commands.contains(CommandIds.DROP_FILE)) zone.explain("this PC cannot receive files yet · update its agent");
            else zone.offer("SEND", "Send", false, "pick phone files · they go to " + shown(path));
        } else if (ticked.isEmpty()) {
            zone.explain("tick files to get them · to phone " + Downloads.WHERE);
        } else {
            zone.offer("GET " + ticked.size(), "Download", false, "to phone " + Downloads.WHERE);
        }
    }

    private void actTransfer() {
        if (acting) return;
        if (toPc) {
            pickFile(this::sendToPc);
            return;
        }
        if (ticked.isEmpty()) return;
        final List<JSONObject> queue = new ArrayList<>(ticked.values());
        Downloads.whenAllowed(this, () -> getNext(queue, 0));
    }

    /** ↓ PHONE : un fichier après l'autre, dans l'ordre de la liste ; un échec ne coupe pas la file. */
    private void getNext(final List<JSONObject> queue, final int at) {
        if (at == 0) missed.clear();
        if (at >= queue.size()) {
            ticked.clear();
            list(path);
            String saved = Format.plural(queue.size() - missed.size(), "file") + " saved in " + Downloads.WHERE;
            toast(missed.isEmpty() ? saved : saved + " · failed: " + TextUtils.join(", ", missed));
            return;
        }
        download(queue.get(at), () -> getNext(queue, at + 1));
    }

    /** ↑ PC : le fichier choisi part dans le dossier ouvert. */
    private void sendToPc(final Upload.Picked file) {
        if (acting || file == null) return;
        if (file.size > Limits.FILE_BYTES) {
            zone.say("> too big · " + Format.limit(Limits.FILE_BYTES) + " at most", true);
            return;
        }
        Catalogue.Command def = Session.catalogue() == null ? null : Session.catalogue().command(CommandIds.DROP_FILE);
        if (def == null) return;
        start("> sending " + file.name);
        final CommandRun[] run = new CommandRun[1];
        final Runnable progress = new Runnable() {
            @Override
            public void run() {
                if (run[0] == null || !acting) return;
                float done = run[0].uploaded();
                if (done >= 0) zone.progress(done);
                zone.say("> " + run[0].status(), false);
                handler.postDelayed(this, Timing.CLOCK_TICK_MS);
            }
        };
        run[0] = CommandRun.upload(this, agent, def, file, path, new CommandRun.Listener() {
            @Override
            public void finished(Command command) {
                handler.removeCallbacks(progress);
                if (command.isFailed()) {
                    FilesActivity.this.failed(command, null, "pick phone files · they go to " + shown(path));
                    return;
                }
                JSONObject result = command.result instanceof JSONObject ? (JSONObject) command.result : new JSONObject();
                finish("> sent · " + result.optString("name", file.name) + " in " + shown(path), "pick phone files · they go to " + shown(path));
                list(path);
            }

            @Override
            public void failed(String code, String message, Command command) {
                handler.removeCallbacks(progress);
                FilesActivity.this.failed(command, null, "pick phone files · they go to " + shown(path));
                zone.say("> failed · " + (message == null ? code : message), true);
            }
        });
        handler.post(progress);
    }

    /** Un fichier de la file ↓ PHONE a échoué : noté, puis le suivant. */
    private void skip(String name, Runnable then) {
        if (then == null) return;
        missed.add(name);
        then.run();
    }

    /** Une case à cocher carrée, pleine quand elle est cochée. */
    private android.graphics.drawable.Drawable box(boolean on) {
        android.graphics.drawable.GradientDrawable box = new android.graphics.drawable.GradientDrawable();
        int size = Ui.dp(this, BOX_DP);
        box.setSize(size, size);
        box.setStroke(Ui.dp(this, 1.5f), Palette.CRAIE);
        box.setColor(on ? Palette.CRAIE : Palette.TRANSPARENT);
        return box;
    }

    // --- SEARCH ------------------------------------------------------------------------

    private void openSearch() {
        if (acting) return;
        Sfx.select(this);
        searching = true;
        Ui.gone(searchField, false);
        searchField.requestFocus();
        android.view.inputmethod.InputMethodManager keyboard = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.showSoftInput(searchField, 0);
    }

    private void closeSearch() {
        hideKeyboard();
        searchField.setText("");
        list(path);
    }

    private void hideKeyboard() {
        android.view.inputmethod.InputMethodManager keyboard = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(searchField.getWindowToken(), 0);
    }

    private void search(final String query) {
        if (query.isEmpty() || listing) return;
        hideKeyboard();
        listing = true;
        final String from = path;
        say("> searching " + shown(from) + " for " + query, false);
        JSONObject parameters = pathParameter(CommandIds.FILE_SEARCH, from);
        try {
            parameters.put("query", query);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        Runner.run(this, agent.id, CommandIds.FILE_SEARCH, parameters, (Command command, ApiException error) -> {
            listing = false;
            if (error != null && handleRevoked(error)) return;
            if (listQueued()) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                Sfx.failure(this);
                say("> search failed\n> " + Runner.why(command, error), true);
                return;
            }
            showResults((JSONObject) command.result);
        });
    }

    private void showResults(JSONObject result) {
        unselect();
        list.removeAllViews();
        rows.clear();
        searching = true;
        title.setText("Search");
        JSONArray results = result.optJSONArray("results");
        int count = results == null ? 0 : results.length();
        TextView head = Ui.mono(this, (Format.plural(count, "result") + (result.optBoolean("truncated", false) ? "+" : "")
                + " · in this folder and below · " + Format.tenths(result.optLong("elapsed_ms", 0))).toUpperCase(Locale.ROOT), TextSize.LEGEND, Palette.BRUME);
        list.addView(head, Ui.margins(Ui.fill(), this, 0, TOOL_GAP_DP));
        for (int i = 0; i < count; i++) {
            final JSONObject found = results.optJSONObject(i);
            if (found == null) continue;
            final String where = found.optString("path");
            boolean folder = FileTypes.FOLDER.equals(found.optString("kind"));
            int cut = where.lastIndexOf(SEPARATOR);
            final String parent = cut < 0 ? "" : where.substring(0, cut);
            Row row = row(found.optString("name"), shown(parent), folder, folder);
            row.meta.setEllipsize(TextUtils.TruncateAt.START);
            row.view.setOnClickListener(v -> {
                Sfx.select(this);
                if (folder) {
                    list(where);
                } else {
                    pendingSelect = found.optString("name");
                    list(parent);
                }
            });
        }
        say(count == 0 ? "> nothing found" : "", false);
        scroll.scrollTo(0, 0);
    }

    // --- RENAME ------------------------------------------------------------------------

    private void showRename(final JSONObject entry) {
        if (acting) return;
        Sfx.select(this);
        details.removeAllViews();
        Blocks.addSlashesTight(details);
        TextView label = Ui.mono(this, "RENAME", TextSize.LEGEND, Palette.BRUME);
        details.addView(label, Ui.fill());
        final android.widget.EditText field = Ui.field(this, entry.optString("name"), 200);
        field.setTypeface(Ui.mono(this));
        field.setSingleLine(true);
        field.setText(entry.optString("name"));
        // Le nom sans l'extension est choisi : on tape tout de suite le nouveau nom
        String name = entry.optString("name");
        int dot = name.lastIndexOf('.');
        field.setSelection(0, dot > 0 ? dot : name.length());
        field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        field.setOnEditorActionListener((v, action, event) -> {
            rename(entry, field.getText().toString().trim());
            return true;
        });
        details.addView(field, Ui.margins(Ui.fill(), this, TOOL_GAP_DP, 0));
        LinearLayout buttons = Ui.row(this);
        TextView cancel = Ui.button(this, "CANCEL", Ui.Kind.LINK);
        cancel.setOnClickListener(v -> {
            Sfx.select(this);
            showDetails(entry);
        });
        buttons.addView(cancel, Ui.weight(1));
        TextView ok = Ui.button(this, "RENAME", Ui.Kind.PRIMARY);
        ok.setOnClickListener(v -> rename(entry, field.getText().toString().trim()));
        LinearLayout.LayoutParams okParams = Ui.weight(1);
        okParams.leftMargin = Ui.dp(this, TOOL_GAP_DP);
        buttons.addView(ok, okParams);
        details.addView(buttons, Ui.margins(Ui.fill(), this, TOOL_GAP_DP, 0));
        field.requestFocus();
        field.post(() -> {
            android.view.inputmethod.InputMethodManager keyboard = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.showSoftInput(field, 0);
        });
    }

    private void rename(final JSONObject entry, final String name) {
        if (acting || name.isEmpty()) return;
        if (name.equals(entry.optString("name"))) {
            showDetails(entry);
            return;
        }
        JSONObject parameters = pathParameter(CommandIds.FILE_RENAME, pathOf(entry));
        try {
            parameters.put("name", name);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        hideKeyboard();
        start("> renaming " + entry.optString("name"));
        Runner.run(this, agent.id, CommandIds.FILE_RENAME, parameters, (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                failed(command, error, "");
                return;
            }
            finish("> renamed · " + ((JSONObject) command.result).optString("name", name), "");
            pendingSelect = ((JSONObject) command.result).optString("name", name);
            list(path);
        });
    }

    // --- DELETE : tenu 0,5 s, vers la Corbeille -----------------------------------------

    private void armDelete(JSONObject entry) {
        if (acting) return;
        Sfx.select(this);
        deleteArmed = true;
        zone.offer("DELETE", "Hold to delete", true, DELETE_HINT);
    }

    private boolean touchDelete(View v, android.view.MotionEvent event) {
        if (!deleteArmed || selected == null || acting) return false;
        switch (event.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                holdStart = android.os.SystemClock.uptimeMillis();
                holdSound = Sfx.hold(this);
                zone.setBusy(true);
                zone.hint("let go to cancel");
                handler.post(holding);
                return true;
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                if (holdStart >= 0) {
                    holdStart = -1;
                    handler.removeCallbacks(holding);
                    if (holdSound != null) holdSound.stop();
                    zone.setBusy(false);
                    zone.hideBar();
                    zone.say("> delete cancelled", false);
                    zone.hint(DELETE_HINT);
                }
                return true;
            default:
                return true;
        }
    }

    private void delete(final JSONObject entry) {
        acting = true;
        final String name = entry.optString("name");
        zone.view().performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        zone.hint("");
        Runner.run(this, agent.id, CommandIds.FILE_DELETE, pathParameter(CommandIds.FILE_DELETE, pathOf(entry)), (Command command, ApiException error) -> {
            acting = false;
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed()) {
                failed(command, error, DELETE_HINT);
                return;
            }
            Sfx.success(this);
            toast(name + " moved to the Recycle Bin");
            list(path);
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
