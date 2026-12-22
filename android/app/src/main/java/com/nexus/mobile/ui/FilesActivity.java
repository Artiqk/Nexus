package com.nexus.mobile.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
import com.nexus.mobile.widget.HexGlyph;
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
 * FILES : le dossier de l'utilisateur du PC, dossier par dossier. Le path tag en haut est le
 * chemin, et ses dossiers parents s'ouvrent d'un toucher. Toucher le nom d'un fichier le
 * choisit (sa fiche, RENAME / DELETE, le losange OPEN) ; toucher sa case ou son étiquette
 * de type le coche. Les fichiers cochés partent sur la page TRANSFER (TransferActivity), ou à la Corbeille avec le
 * losange DELETE tenu. Retour remonte d'un dossier.
 *
 * 0.27 : refonte. Plus de sous-page TRANSFER ↓ PHONE / ↑ PC ni de mode GET : les deux
 * passent par les cases et la page TRANSFER (téléchargement seul pour l'instant).
 */
public class FilesActivity extends NexusActivity {

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;
    /** Lu par Screens et CommandSheet ; depuis 0.27, FILES ne fait plus de différence. */
    public static final String EXTRA_MODE = "files_mode";
    public static final String MODE_GET = "get";

    /** Les dossiers proposés en raccourcis, en haut du dossier de l'utilisateur, dans cet ordre. */
    private static final String[] SHORTCUTS = {"Desktop", "Documents", "Downloads", "Pictures", "Videos", "Music"};
    static final String SEPARATOR = "\\";
    private static final String HOME = "~";
    private static final String UP = "..";
    private static final String ELLIPSIS = "…";
    /** Au-delà, le path tag est raccourci : « ~\…\Parent\Dossier ». */
    private static final int PATH_PARTS_SHOWN = 2;
    static final String FILE_ROUTE = "/api/v1/commands/%s/file";
    private static final String FOLDER_ICON = "files";
    /** Le nom du paramètre si le catalogue n'est pas encore lu. */
    private static final String PATH_PARAMETER = "path";
    private static final int REQUEST_TRANSFER = 41;
    /** L'étiquette de type d'une ligne : 4 lettres au plus (« JPEG »). */
    private static final int TYPE_CHARS = 4;

    private static final float PAD_X_DP = 20;
    private static final float PAD_TOP_DP = 4;
    private static final float PAD_BOTTOM_DP = 16;
    private static final float ROW_PAD_X_DP = 6;
    private static final float ROW_PAD_Y_DP = 10;
    private static final float ICON_DP = 16;
    private static final float CHECK_GAP_DP = 10;
    private static final float TYPE_SLOT_DP = 34;
    private static final float META_GAP_DP = 10;
    private static final float STATUS_TOP_DP = 12;
    private static final float TAG_SP = 22;
    private static final float SMALL_TOOL_SP = 15;
    private static final float TOOL_GAP_DP = 6;
    private static final float TOOLS_TOP_DP = 8;
    private static final float TYPE_SP = 9;
    private static final float TYPE_LINE_DP = 1;
    private static final float FACTS_TOP_DP = 10;
    /** D'un dossier à l'autre : les lignes glissent d'autant. */
    private static final float FOLDER_SHIFT_DP = 40;
    private static final int OPAQUE = 255;
    private static final String DELETE_HINT = "hold to send it to the Recycle Bin";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Agent agent;
    private TextView pathTag;
    private ScrollView scroll;
    private LinearLayout list;
    private TextView status;
    private LinearLayout details;
    private ActionZone zone;
    private TextViewer textViewer;
    private TextView transferButton;
    private EditText searchField;

    /** Le dossier affiché, relatif au dossier de l'utilisateur (« » : lui-même). */
    private String path = "";
    private JSONObject selected;
    private Row selectedRow;
    private boolean listing;
    /** Le passage d'un dossier à l'autre, en cours ou fini. */
    private ValueAnimator passage;
    private boolean acting;
    private boolean searching;
    /** Le dossier demandé pendant une lecture : lu juste après, à la place du résultat en cours. */
    private String queued;
    /** Où l'on en était dans chaque dossier : on y revient en remontant. */
    private final Map<String, Integer> scrolls = new HashMap<>();
    /** Les fichiers cochés, par nom, dans l'ordre de la liste. */
    private final Map<String, JSONObject> ticked = new LinkedHashMap<>();
    /** Les lignes du dossier affiché, par nom : pour retrouver un fichier après un renommage. */
    private final Map<String, Row> rows = new HashMap<>();
    /** Après une recherche ou un renommage : le fichier à choisir une fois le dossier lu. */
    private String pendingSelect;
    /** DELETE proposé : le losange rouge se tient 0,5 s (le fichier choisi, ou les cochés). */
    private boolean deleteArmed;
    /** Un dossier ou une recherche qui tarde. */
    private LoadBar loading;
    private long holdStart = -1;
    private Sfx.Playing holdSound;
    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            List<JSONObject> targets = deleteTargets();
            if (holdStart < 0 || targets.isEmpty()) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            zone.holding("hold to delete · " + what(targets), p);
            if (p >= 1) {
                holdStart = -1;
                deleteAll(targets);
            } else {
                handler.postDelayed(this, Timing.FRAME_MS);
            }
        }
    };

    /** Une ligne de fichier (ou de dossier) et ce qu'il faut repeindre quand elle est choisie. */
    private static final class Row {
        final JSONObject entry;
        final LinearLayout view;
        final TextView name;
        final TextView meta;
        final TextView type;
        final ImageView check;
        /** Ce qui coche au toucher : la case et l'étiquette de type, sur toute la hauteur de la ligne. */
        final View tickZone;

        Row(JSONObject entry, LinearLayout view, TextView name, TextView meta, TextView type, ImageView check, View tickZone) {
            this.entry = entry;
            this.view = view;
            this.name = name;
            this.meta = meta;
            this.type = type;
            this.check = check;
            this.tickZone = tickZone;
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

        LinearLayout page = Ui.column(this);
        LinearLayout top = Chrome.header(this, agent.name, "");
        Ui.gone(Chrome.subtitle(top), true);
        Chrome.addExit(this, top);
        page.addView(top, Ui.fill());
        page.addView(toolbar(), Ui.fill());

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
        loading = new LoadBar(this, false);
        LinearLayout.LayoutParams barParams = Ui.fill();
        barParams.setMargins(pad, Ui.dp(this, FACTS_TOP_DP), pad, 0);
        page.addView(loading.view(), barParams);
        // La fiche du fichier choisi : deux lignes à puces et RENAME / DELETE, hors de la liste
        details = Ui.column(this);
        Ui.gone(details, true);
        LinearLayout.LayoutParams block = Ui.fill();
        block.setMargins(pad, Ui.dp(this, FACTS_TOP_DP), pad, 0);
        page.addView(details, block);

        zone = new ActionZone(this);
        zone.onTap(this::act);
        zone.onHold(this::touchDelete);
        page.addView(zone.view(), Ui.fill());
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

    // --- En-tête : path tag, SEARCH / REFRESH / TRANSFER ---------------------------------

    private View toolbar() {
        LinearLayout bar = Ui.column(this);
        int pad = Ui.dp(this, PAD_X_DP);
        bar.setPadding(pad, 0, pad, 0);
        pathTag = new TextView(this);
        Tags.style(pathTag, TAG_SP);
        pathTag.setMovementMethod(LinkMovementMethod.getInstance());
        bar.addView(pathTag, Ui.fill());

        LinearLayout tools = Ui.row(this);
        TextView search = Tags.tool(this, "SEARCH", "search", v -> openSearch());
        TextView refresh = Tags.tool(this, "REFRESH", "reboot", v -> refresh());
        transferButton = Tags.tool(this, "TRANSFER", "transfer", v -> openTransfer());
        tools.addView(search, Ui.weight(1));
        tools.addView(refresh, gapped(Ui.weight(1)));
        tools.addView(transferButton, gapped(Ui.weight(1)));
        Ui.gone(search, !agent.commands.contains(CommandIds.FILE_SEARCH));
        Ui.gone(transferButton, !agent.commands.contains(CommandIds.FILE_GET));
        paintTransfer();
        bar.addView(tools, Ui.margins(Ui.fill(), this, TOOLS_TOP_DP, 0));

        searchField = Ui.field(this, "name contains…", 100);
        searchField.setTypeface(Ui.mono(this));
        searchField.setSingleLine(true);
        searchField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        searchField.setOnEditorActionListener((v, action, event) -> {
            search(searchField.getText().toString().trim());
            return true;
        });
        Ui.gone(searchField, true);
        bar.addView(searchField, Ui.margins(Ui.fill(), this, TOOL_GAP_DP, 0));
        return bar;
    }

    private LinearLayout.LayoutParams gapped(LinearLayout.LayoutParams params) {
        params.leftMargin = Ui.dp(this, TOOL_GAP_DP);
        return params;
    }

    /** TRANSFER : grisé sans fichier coché ; sinon blanc, avec leur nombre. */
    private void paintTransfer() {
        boolean on = !ticked.isEmpty();
        transferButton.setText(on ? "TRANSFER " + ticked.size() : "TRANSFER");
        transferButton.setBackgroundColor(on ? Palette.CRAIE : Palette.ACIER);
        transferButton.setTextColor(on ? Palette.NOIR : Palette.CATEGORIE);
        // Un nombre à deux chiffres doit tenir dans le tiers de la largeur
        transferButton.setTextSize(ticked.size() >= 10 ? SMALL_TOOL_SP : Tags.TOOL_SP);
        Tags.icon(transferButton, "transfer");
    }

    /** « ~ », « ~\Documents\Photos », « ~\…\Photos\2026 » : les parents s'ouvrent d'un toucher. */
    private void showPath(String folder) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        if (searching) {
            text.append("SEARCH");
            pathTag.setText(text);
            return;
        }
        if (folder.isEmpty()) {
            pathTag.setText(HOME);
            return;
        }
        String[] parts = folder.split("\\\\");
        int first = Math.max(0, parts.length - PATH_PARTS_SHOWN);
        link(text, HOME, "");
        if (first > 0) {
            text.append(SEPARATOR);
            link(text, ELLIPSIS, join(parts, first));
        }
        for (int i = first; i < parts.length; i++) {
            text.append(SEPARATOR);
            if (i == parts.length - 1) text.append(parts[i]);
            else link(text, parts[i], join(parts, i + 1));
        }
        pathTag.setText(text);
    }

    private static String join(String[] parts, int count) {
        return TextUtils.join(SEPARATOR, java.util.Arrays.copyOf(parts, count));
    }

    /** Un dossier parent dans le path tag : gris, souligné, il s'ouvre d'un toucher. */
    private void link(SpannableStringBuilder text, String label, final String target) {
        int start = text.length();
        text.append(label);
        text.setSpan(new ClickableSpan() {
            @Override
            public void onClick(View v) {
                if (acting) return;
                Sfx.select(FilesActivity.this);
                list(target);
            }

            @Override
            public void updateDrawState(TextPaint paint) {
                paint.setColor(Palette.CATEGORIE);
                paint.setUnderlineText(true);
            }
        }, start, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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
        loading.start(CommandIds.FILE_LIST, shown(target));
        Runner.run(this, agent.id, CommandIds.FILE_LIST, pathParameter(CommandIds.FILE_LIST, target), (Command command, ApiException error) -> {
            listing = false;
            loading.stop();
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

    private void refresh() {
        if (acting) return;
        Sfx.select(this);
        if (searching) closeSearch();
        else list(path);
    }

    private void show(String folder, JSONObject result) {
        boolean moved = !folder.equals(path);
        boolean up = path.startsWith(folder);
        if (passage != null) passage.end();
        BitmapDrawable old = moved && scroll.getWidth() > 0 && !Pixels.calm(this) ? new BitmapDrawable(getResources(), Ui.snapshot(scroll)) : null;
        CharSequence oldPath = pathTag.getText();
        path = folder;
        unselect();
        list.removeAllViews();
        rows.clear();
        // Les cases cochées ne survivent pas à un changement de dossier
        if (moved) ticked.clear();
        searching = false;
        Ui.gone(searchField, true);
        showPath(folder);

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
        // Un fichier coché qui n'est plus là (supprimé, renommé ailleurs) ne compte plus
        ticked.keySet().retainAll(rows.keySet());
        paintTransfer();
        offer();
        String note = all.isEmpty() ? "> empty folder"
                : result.optBoolean("truncated", false) ? "> only the first " + all.size() + " items are listed" : "";
        say(note, false);
        Integer y = scrolls.get(folder);
        scroll.post(() -> scroll.scrollTo(0, y == null ? 0 : y));
        if (pendingSelect != null) {
            Row found = rows.get(pendingSelect);
            pendingSelect = null;
            if (found != null) {
                select(found);
                View line = (View) found.view.getParent();
                scroll.post(() -> scroll.scrollTo(0, line.getTop()));
            }
        }
        if (old != null) pass(old, oldPath, up);
    }

    /**
     * D'un dossier à l'autre : l'image de l'ancienne liste sort d'un côté pendant que la nouvelle
     * entre de l'autre (vers la gauche en descendant, vers la droite en remontant), et le path tag
     * écrit ou efface le nom du dossier.
     */
    private void pass(final BitmapDrawable old, CharSequence oldPath, final boolean up) {
        final ViewGroup page = (ViewGroup) scroll.getParent();
        final View content = scroll.getChildAt(0);
        final float shift = Ui.dp(this, up ? -FOLDER_SHIFT_DP : FOLDER_SHIFT_DP);
        final CharSequence shown = pathTag.getText();
        final CharSequence typed = up ? oldPath : shown;
        final int cut = typed.toString().lastIndexOf(SEPARATOR);
        page.getOverlay().add(old);
        passage = ValueAnimator.ofFloat(0, 1).setDuration(Timing.FOLDER_MS);
        passage.setInterpolator(Timing.OUT);
        passage.addUpdateListener(a -> {
            float q = (float) a.getAnimatedValue();
            int x = scroll.getLeft() - Math.round(shift * q);
            old.setBounds(x, scroll.getTop(), x + scroll.getWidth(), scroll.getTop() + old.getBitmap().getHeight());
            old.setAlpha(Math.round(OPAQUE * Math.max(0, 1 - 2 * q)));
            content.setTranslationX(shift * (1 - q));
            content.setAlpha(Math.max(0, Math.min(1, (q - 0.3f) * 1.5f)));
            if (cut >= 0) pathTag.setText(typed.subSequence(0, cut + Math.round((typed.length() - cut) * (up ? 1 - q : q))));
        });
        passage.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                page.getOverlay().remove(old);
                content.setTranslationX(0);
                content.setAlpha(1);
                pathTag.setText(shown);
            }
        });
        passage.start();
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
            section("SHORTCUTS");
            for (JSONObject entry : shortcuts) addEntry(entry);
        }
        if (!rest.isEmpty()) {
            if (!shortcuts.isEmpty()) section("USER_FOLDER");
            for (JSONObject entry : rest) addEntry(entry);
        }
    }

    /** Un tag « \\SHORTCUTS » à gauche, à sa taille (remplace les lignes « //// »). */
    private void section(String name) {
        list.addView(Tags.section(this, name), Ui.margins(Ui.wrap(), this, list.getChildCount() == 0 ? 0 : STATUS_TOP_DP, TOOL_GAP_DP));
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
        super.onBackPressed();
    }

    // --- Lignes ---------------------------------------------------------------------------

    private void addEntry(final JSONObject entry) {
        final String name = entry.optString("name");
        String kind = entry.optString("kind");
        if (FileTypes.FOLDER.equals(kind)) {
            int items = entry.optInt("items", -1);
            Row row = row(entry, name, items < 0 ? "" : Format.plural(items, "item"), true);
            row.view.setOnClickListener(v -> open(name));
            return;
        }
        long size = entry.optLong("size", -1);
        boolean tooBig = size > Limits.DOWNLOAD_BYTES;
        final Row row = row(entry, name, Format.bytes(size) + (tooBig ? " · too big" : ""), false);
        rows.put(name, row);
        row.view.setOnClickListener(v -> select(row));
        if (tooBig) {
            // Trop gros pour TRANSFER : pas de case ; il reste ouvrable, renommable, supprimable
            row.name.setTextColor(Palette.TRAIT);
            row.meta.setTextColor(Palette.TRAIT);
            return;
        }
        row.check.setImageDrawable(HexGlyph.box(this, ticked.containsKey(name)));
        row.tickZone.setOnClickListener(v -> tick(row));
    }

    /** « .. » : remonte d'un dossier. */
    private void upRow() {
        Row row = row(null, UP, "", true);
        row.view.setOnClickListener(v -> {
            if (!acting) up();
        });
    }

    /**
     * Une ligne : la case (fichiers), l'icône de dossier ou l'étiquette de type (« PDF »), le
     * nom, le détail à droite, « > » pour entrer dans un dossier.
     */
    private Row row(JSONObject entry, String name, String meta, boolean folder) {
        LinearLayout line = Ui.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        int padX = Ui.dp(this, ROW_PAD_X_DP);
        int padY = Ui.dp(this, ROW_PAD_Y_DP);
        line.setPadding(0, 0, padX, 0);
        line.setClickable(true);

        // La case et l'étiquette de type : touchées, elles cochent sans choisir le fichier
        LinearLayout tickZone = Ui.row(this);
        tickZone.setGravity(Gravity.CENTER_VERTICAL);
        tickZone.setPadding(padX, 0, 0, 0);
        line.addView(tickZone, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT));

        ImageView check = new ImageView(this);
        int box = Ui.dp(this, HexGlyph.BOX_DP);
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(box + Ui.dp(this, CHECK_GAP_DP), box);
        check.setPadding(0, 0, Ui.dp(this, CHECK_GAP_DP), 0);
        tickZone.addView(check, checkParams);

        LinearLayout slot = Ui.row(this);
        slot.setGravity(Gravity.CENTER_VERTICAL);
        TextView type = null;
        if (folder && !UP.equals(name)) {
            slot.addView(Pixels.icon(this, FOLDER_ICON, ICON_DP));
        } else if (UP.equals(name)) {
            slot.addView(Pixels.icon(this, FOLDER_ICON, ICON_DP));
        } else {
            type = typeTag(name);
            slot.addView(type, Ui.wrap());
        }
        tickZone.addView(slot, new LinearLayout.LayoutParams(Ui.dp(this, TYPE_SLOT_DP), LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView label = Ui.mono(this, name, TextSize.SMALL, Palette.CRAIE);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        // La marge verticale est sur les textes, pas sur la ligne : la zone de la case va d'un bord à l'autre
        label.setPadding(0, padY, 0, padY);
        line.addView(label, Ui.weight(1));
        TextView detail = Ui.mono(this, meta, TextSize.LEGEND, Palette.BRUME);
        LinearLayout.LayoutParams metaParams = Ui.wrap();
        metaParams.leftMargin = Ui.dp(this, META_GAP_DP);
        line.addView(detail, metaParams);
        TextView chevron = Ui.mono(this, ">", TextSize.LEAD, Palette.CRAIE);
        chevron.setPadding(0, padY, 0, padY);
        LinearLayout.LayoutParams chevronParams = Ui.wrap();
        chevronParams.leftMargin = Ui.dp(this, META_GAP_DP);
        line.addView(chevron, chevronParams);
        Ui.gone(chevron, !folder);

        LinearLayout wrap = Ui.column(this);
        wrap.addView(line, Ui.fill());
        wrap.addView(Blocks.rule(this), Blocks.ruleParams(this));
        list.addView(wrap, Ui.fill());
        return new Row(entry, line, label, detail, type, check, tickZone);
    }

    /** « PDF », « JPG », « MD » dans un fin cadre gris ; « ? » sans extension. */
    private TextView typeTag(String name) {
        int dot = name.lastIndexOf('.');
        String ext = dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1).toUpperCase(Locale.ROOT) : "?";
        if (ext.length() > TYPE_CHARS) ext = ext.substring(0, TYPE_CHARS);
        TextView view = Ui.mono(this, ext, TYPE_SP, Palette.BRUME);
        int pad = Ui.dp(this, 2);
        view.setPadding(pad * 2, 0, pad * 2, 0);
        view.setBackground(typeFrame(Palette.TRAIT));
        return view;
    }

    private GradientDrawable typeFrame(int color) {
        GradientDrawable frame = new GradientDrawable();
        frame.setStroke(Ui.dp(this, TYPE_LINE_DP), color);
        return frame;
    }

    /** La ligne choisie s'inverse : fond blanc, texte noir. */
    private void paint(Row row, boolean chosen) {
        row.view.setBackgroundColor(chosen ? Palette.CRAIE : Palette.TRANSPARENT);
        row.name.setTextColor(chosen ? Palette.NOIR : Palette.CRAIE);
        row.meta.setTextColor(chosen ? Palette.NOIR : Palette.BRUME);
        if (row.type != null) {
            row.type.setTextColor(chosen ? Palette.NOIR : Palette.BRUME);
            row.type.setBackground(typeFrame(chosen ? Palette.NOIR : Palette.TRAIT));
        }
    }

    private void tick(Row row) {
        if (acting || holdStart >= 0) return;
        Sfx.select(this);
        row.check.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        String name = row.entry.optString("name");
        boolean on = !ticked.containsKey(name);
        if (on) ticked.put(name, row.entry);
        else ticked.remove(name);
        row.check.setImageDrawable(HexGlyph.box(this, on));
        paintTransfer();
        offer();
    }

    // --- Fichier choisi -------------------------------------------------------------------

    private void select(Row row) {
        if (acting) return;
        if (row == selectedRow) {
            unselect();
            offer();
            return;
        }
        unselect();
        Sfx.select(this);
        selected = row.entry;
        selectedRow = row;
        paint(row, true);
        showDetails(row.entry);
        offer();
    }

    private void unselect() {
        // Liste relue ou autre choix pendant le maintien de DELETE : la cible a changé, on annule
        stopHold();
        deleteArmed = false;
        if (selectedRow != null) paint(selectedRow, false);
        selected = null;
        selectedRow = null;
        details.removeAllViews();
        Ui.gone(details, true);
        zone.clear();
    }

    /** Deux lignes à puces (type · taille, date), puis RENAME et DELETE. */
    private void showDetails(JSONObject entry) {
        details.removeAllViews();
        Ui.gone(details, false);
        String name = entry.optString("name");
        details.addView(Ui.mono(this, ("▪ " + FileTypes.describe(name, entry.optString("kind")) + " · " + Format.bytes(entry.optLong("size", -1))).toUpperCase(Locale.ROOT),
                TextSize.CAPTION, Palette.CRAIE), Ui.fill());
        details.addView(Ui.mono(this, ("▪ modified " + Format.date(entry.optLong("modified", 0))).toUpperCase(Locale.ROOT), TextSize.CAPTION, Palette.BRUME), Ui.fill());
        LinearLayout actions = Ui.row(this);
        TextView rename = Tags.tool(this, "RENAME", "rename", v -> showRename(entry));
        actions.addView(rename, Ui.wrap());
        TextView delete = Tags.tool(this, "DELETE", "trash", v -> armDelete());
        delete.setTextColor(Palette.ALERTE_SUR_BLANC);
        Tags.icon(delete, "trash");
        actions.addView(delete, gapped(Ui.wrap()));
        Ui.gone(rename, !agent.commands.contains(CommandIds.FILE_RENAME));
        Ui.gone(delete, !agent.commands.contains(CommandIds.FILE_DELETE));
        details.addView(actions, Ui.margins(Ui.wrap(), this, TOOL_GAP_DP, 0));
    }

    /**
     * Le losange qui convient : OPEN pour le fichier choisi, DELETE n (tenu) pour les fichiers
     * cochés, rien sinon.
     */
    private void offer() {
        deleteArmed = false;
        if (selected != null) {
            offerOpen(selected);
        } else if (!ticked.isEmpty() && agent.commands.contains(CommandIds.FILE_DELETE)) {
            deleteArmed = true;
            zone.offer("DELETE " + ticked.size(), "Hold to delete", true, "hold to send " + Format.plural(ticked.size(), "file") + " to the Recycle Bin");
        } else {
            zone.explain("tap a name to choose · tick to transfer");
        }
    }

    private void offerOpen(JSONObject entry) {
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
        if (deleteArmed || selected == null || acting) return;
        preview(selected);
    }

    private String pathOf(JSONObject entry) {
        String name = entry.optString("name");
        return path.isEmpty() ? name : path + SEPARATOR + name;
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
                        zone.progress("loading", all > 0 ? got / (float) all : 0);
                        zone.say("> loading " + Format.progress(got, all), false);
                    },
                    new Api.Callback() {
                        @Override
                        public void done(JSONObject body) {
                            finish("", hint);
                            showImage(sink.bitmap(), result.optString("mime"), result.optString("name", name), size < 0 ? "" : Format.bytes(size).toUpperCase(Locale.ROOT), false, null);
                        }

                        @Override
                        public void failed(ApiException e) {
                            if (!handleRevoked(e)) FilesActivity.this.failed(null, e, hint);
                        }
                    });
        });
    }

    // --- TRANSFER : la page de téléchargement --------------------------------------------

    private void openTransfer() {
        if (acting) return;
        if (ticked.isEmpty()) {
            Sfx.failure(this);
            say("> tick files first, then TRANSFER", false);
            return;
        }
        Sfx.select(this);
        JSONArray files = new JSONArray();
        for (JSONObject entry : ticked.values()) files.put(entry);
        startActivityForResult(new Intent(this, TransferActivity.class)
                .putExtra(TransferActivity.EXTRA_ID, agent.id)
                .putExtra(TransferActivity.EXTRA_FOLDER, path)
                .putExtra(TransferActivity.EXTRA_FILES, files.toString()), REQUEST_TRANSFER);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != REQUEST_TRANSFER) {
            super.onActivityResult(request, result, data);
            return;
        }
        // Les fichiers sont arrivés : les cases se vident
        if (result == RESULT_OK) {
            ticked.clear();
            list(path);
        }
    }

    // --- SEARCH ------------------------------------------------------------------------

    private void openSearch() {
        if (acting) return;
        Sfx.select(this);
        searching = true;
        Ui.gone(searchField, false);
        searchField.requestFocus();
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.showSoftInput(searchField, 0);
    }

    private void closeSearch() {
        hideKeyboard();
        searchField.setText("");
        list(path);
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(searchField.getWindowToken(), 0);
    }

    private void search(final String query) {
        if (query.isEmpty() || listing) return;
        hideKeyboard();
        listing = true;
        final String from = path;
        say("", false);
        loading.start(CommandIds.FILE_SEARCH, query);
        JSONObject parameters = pathParameter(CommandIds.FILE_SEARCH, from);
        try {
            parameters.put("query", query);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        Runner.run(this, agent.id, CommandIds.FILE_SEARCH, parameters, (Command command, ApiException error) -> {
            listing = false;
            loading.stop();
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
        showPath(path);
        JSONArray results = result.optJSONArray("results");
        int count = results == null ? 0 : results.length();
        TextView head = Ui.mono(this, (Format.plural(count, "result") + (result.optBoolean("truncated", false) ? "+" : "")
                + " · in " + shown(path) + " and below · " + Format.tenths(result.optLong("elapsed_ms", 0))).toUpperCase(Locale.ROOT), TextSize.LEGEND, Palette.BRUME);
        list.addView(head, Ui.margins(Ui.fill(), this, 0, TOOL_GAP_DP));
        for (int i = 0; i < count; i++) {
            final JSONObject found = results.optJSONObject(i);
            if (found == null) continue;
            final String where = found.optString("path");
            boolean folder = FileTypes.FOLDER.equals(found.optString("kind"));
            int cut = where.lastIndexOf(SEPARATOR);
            final String parent = cut < 0 ? "" : where.substring(0, cut);
            Row row = row(found, found.optString("name"), shown(parent), folder);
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
        TextView label = Ui.mono(this, "RENAME", TextSize.LEGEND, Palette.BRUME);
        details.addView(label, Ui.fill());
        final EditText field = Ui.field(this, entry.optString("name"), 200);
        field.setTypeface(Ui.mono(this));
        field.setSingleLine(true);
        field.setText(entry.optString("name"));
        // Le nom sans l'extension est choisi : on tape tout de suite le nouveau nom
        String name = entry.optString("name");
        int dot = name.lastIndexOf('.');
        field.setSelection(0, dot > 0 ? dot : name.length());
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setOnEditorActionListener((v, action, event) -> {
            rename(entry, field.getText().toString().trim());
            return true;
        });
        details.addView(field, Ui.margins(Ui.fill(), this, TOOL_GAP_DP, 0));
        LinearLayout buttons = Ui.row(this);
        TextView cancel = Ui.button(this, "Cancel", Ui.Kind.LINK);
        cancel.setOnClickListener(v -> {
            Sfx.select(this);
            hideKeyboard();
            showDetails(entry);
        });
        buttons.addView(cancel, Ui.weight(1));
        TextView ok = Ui.button(this, "Rename", Ui.Kind.PRIMARY);
        ok.setOnClickListener(v -> rename(entry, field.getText().toString().trim()));
        buttons.addView(ok, gapped(Ui.weight(1)));
        details.addView(buttons, Ui.margins(Ui.fill(), this, TOOL_GAP_DP, 0));
        field.requestFocus();
        field.post(() -> {
            InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.showSoftInput(field, 0);
        });
    }

    private void rename(final JSONObject entry, final String name) {
        if (acting || name.isEmpty()) return;
        hideKeyboard();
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
        start("> renaming " + entry.optString("name"));
        Runner.run(this, agent.id, CommandIds.FILE_RENAME, parameters, (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                failed(command, error, "");
                return;
            }
            finish("> renamed · " + ((JSONObject) command.result).optString("name", name), "");
            ticked.remove(entry.optString("name"));
            pendingSelect = ((JSONObject) command.result).optString("name", name);
            list(path);
        });
    }

    // --- DELETE : tenu 0,5 s, vers la Corbeille -----------------------------------------

    /** DELETE sous la fiche : le losange passe au rouge, à tenir. */
    private void armDelete() {
        if (acting || selected == null) return;
        Sfx.select(this);
        deleteArmed = true;
        zone.offer("DELETE", "Hold to delete", true, DELETE_HINT);
    }

    /** Le fichier choisi s'il y en a un, sinon les fichiers cochés. */
    private List<JSONObject> deleteTargets() {
        List<JSONObject> targets = new ArrayList<>();
        if (selected != null) targets.add(selected);
        else targets.addAll(ticked.values());
        return targets;
    }

    private static String what(List<JSONObject> targets) {
        return targets.size() == 1 ? targets.get(0).optString("name") : Format.plural(targets.size(), "file");
    }

    private boolean touchDelete(View v, MotionEvent event) {
        if (!deleteArmed || acting || deleteTargets().isEmpty()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                holdStart = SystemClock.uptimeMillis();
                holdSound = Sfx.hold(this);
                zone.setBusy(true);
                zone.hint(ActionZone.CANCEL_HINT);
                handler.post(holding);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (holdStart >= 0) {
                    stopHold();
                    zone.setBusy(false);
                    zone.hideBar();
                    zone.say("> delete cancelled", false);
                    offer();
                }
                return true;
            default:
                return true;
        }
    }

    private void stopHold() {
        if (holdStart < 0) return;
        holdStart = -1;
        handler.removeCallbacks(holding);
        if (holdSound != null) holdSound.stop();
    }

    /** Un fichier après l'autre ; un échec ne coupe pas la suite, le toast le nomme. */
    private void deleteAll(final List<JSONObject> targets) {
        acting = true;
        zone.view().performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        zone.hint("");
        // Les chemins sont fixés ici : un dossier lu entre-temps changerait path en cours de route
        List<String> paths = new ArrayList<>();
        for (JSONObject entry : targets) paths.add(pathOf(entry));
        deleteNext(targets, paths, 0, new ArrayList<>());
    }

    private void deleteNext(final List<JSONObject> targets, final List<String> paths, final int at, final List<String> missed) {
        if (at >= targets.size()) {
            acting = false;
            int done = targets.size() - missed.size();
            if (missed.isEmpty()) Sfx.success(this);
            else Sfx.failure(this);
            String moved = (done == 1 && targets.size() == 1 ? targets.get(0).optString("name") : Format.plural(done, "file")) + " moved to the Recycle Bin";
            toast(missed.isEmpty() ? moved : moved + " · failed: " + TextUtils.join(", ", missed));
            for (JSONObject entry : targets) ticked.remove(entry.optString("name"));
            list(path);
            return;
        }
        final JSONObject entry = targets.get(at);
        zone.progress("deleting · " + (at + 1) + "/" + targets.size() + " · " + entry.optString("name"), at / (float) targets.size());
        Runner.run(this, agent.id, CommandIds.FILE_DELETE, pathParameter(CommandIds.FILE_DELETE, paths.get(at)), (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed()) missed.add(entry.optString("name"));
            deleteNext(targets, paths, at + 1, missed);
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
    static JSONObject pathParameter(String cmdId, String value) {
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
    static String shown(String folder) {
        if (folder.isEmpty()) return HOME;
        String[] parts = folder.split("\\\\");
        if (parts.length <= PATH_PARTS_SHOWN) return HOME + SEPARATOR + folder;
        return HOME + SEPARATOR + ELLIPSIS + SEPARATOR + parts[parts.length - 2] + SEPARATOR + parts[parts.length - 1];
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
