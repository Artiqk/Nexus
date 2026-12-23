package com.nexus.mobile.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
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
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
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
import com.nexus.mobile.widget.ActionHex;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexGlyph;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Timing;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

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
    static final float ROW_PAD_X_DP = 6;
    static final float ROW_PAD_Y_DP = 10;
    private static final float ICON_DP = 16;
    private static final float CHECK_GAP_DP = 10;
    static final float TYPE_SLOT_DP = 34;
    static final float META_GAP_DP = 10;
    private static final float STATUS_TOP_DP = 12;
    private static final float TAG_SP = 22;
    private static final float TOOL_GAP_DP = 6;
    private static final float TOOLS_TOP_DP = 8;
    private static final float TYPE_SP = 9;
    private static final float TYPE_LINE_DP = 1;
    private static final float FACTS_TOP_DP = 10;
    /** D'un dossier à l'autre : les lignes glissent d'autant. */
    private static final float FOLDER_SHIFT_DP = 40;
    private static final int OPAQUE = 255;
    private static final String HELP = "tap a file to select it";
    private static final String DELETE_HINT = "hold bin to delete";
    private static final String CANCEL_HINT = "let go to cancel";
    private static final String ONE_ONLY = "tap one file first";
    private static final String OLD_AGENT = "update agent first";
    private static final float CAPTION_SPACING = 0.25f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Agent agent;
    private TextView pathTag;
    private ScrollView scroll;
    private LinearLayout list;
    private TextView status;
    private LinearLayout details;
    private FileZone zone;
    private TextViewer textViewer;
    private EditText searchField;

    /** Le dossier affiché, relatif au dossier de l'utilisateur (« » : lui-même). */
    private String path = "";
    private boolean listing;
    /** Le passage d'un dossier à l'autre, en cours ou fini. */
    private ValueAnimator passage;
    private boolean acting;
    private boolean searching;
    /** Le dossier demandé pendant une lecture : lu juste après, à la place du résultat en cours. */
    private String queued;
    /** Où l'on en était dans chaque dossier : on y revient en remontant. */
    private final Map<String, Integer> scrolls = new HashMap<>();
    /** Le fichier touché, sur fond blanc : OPEN et RENAME ne servent qu'à lui. */
    private String current;
    /** Les fichiers cochés, par nom, dans l'ordre des touchers : TRANSFER et DELETE ; sans coche, le fichier touché. */
    private final Map<String, JSONObject> ticked = new LinkedHashMap<>();
    /** Les lignes du dossier affiché, par nom : pour retrouver un fichier après un renommage. */
    private final Map<String, Row> rows = new HashMap<>();
    /** Après une recherche ou un renommage : le fichier à choisir une fois le dossier lu. */
    private String pendingSelect;
    /** Pendant le maintien de DELETE, puis l'effacement : les fichiers qui partent, en rouge. */
    private final Set<String> doomed = new HashSet<>();
    /** Un dossier ou une recherche qui tarde. */
    private LoadBar loading;
    private long holdStart = -1;
    private Sfx.Playing holdSound;
    private final Runnable holding = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            zone.hex().setHold(p);
            if (p >= 1) {
                holdStart = -1;
                deleteAll(group());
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
        final View box;

        Row(JSONObject entry, LinearLayout view, TextView name, TextView meta, TextView type, ImageView check, View box) {
            this.entry = entry;
            this.view = view;
            this.name = name;
            this.meta = meta;
            this.type = type;
            this.check = check;
            this.box = box;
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
        page.addView(new AgentLine(this, agent.name), Ui.fill());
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
        // Le nouveau nom d'un fichier, sous la liste, à la place de l'hexagone
        details = Ui.column(this);
        Ui.gone(details, true);
        LinearLayout.LayoutParams block = Ui.fill();
        block.setMargins(pad, Ui.dp(this, FACTS_TOP_DP), pad, 0);
        page.addView(details, block);

        // L'hexagone passe par-dessus la page ; le pavage reste celui de toutes les pages
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(new HexBackdrop(this));
        frame.addView(page, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        zone = new FileZone(this, frame, page, scroll, new ActionHex.Listener() {
            @Override
            public void onTap(ActionHex.Part part) {
                act(part);
            }

            @Override
            public void onHoldStart() {
                holdDelete();
            }

            @Override
            public void onHoldEnd() {
                cancelDelete();
            }
        });
        root.setClipToPadding(false);
        root.setClipChildren(false);
        setPage(frame);
        textViewer = new TextViewer(this, root);

        // Lancé depuis la page de la commande : le dossier de l'utilisateur est déjà lu
        Command ready = Screens.ready(CommandIds.FILE_LIST, agent.id);
        if (ready != null && !ready.isFailed() && ready.result instanceof JSONObject) {
            show("", (JSONObject) ready.result);
        } else {
            list("");
        }
    }

    // --- En-tête : path tag, SEARCH / REFRESH --------------------------------------------

    private View toolbar() {
        LinearLayout bar = Ui.column(this);
        int pad = Ui.dp(this, PAD_X_DP);
        bar.setPadding(pad, 0, pad, 0);
        pathTag = new TextView(this);
        Tags.style(pathTag, TAG_SP);
        pathTag.setMovementMethod(LinkMovementMethod.getInstance());
        bar.addView(pathTag, Ui.fill());
        Chrome.addExit(this, pathTag);

        LinearLayout tools = Ui.row(this);
        TextView search = Tags.tool(this, "SEARCH", "search", v -> openSearch());
        TextView refresh = Tags.tool(this, "REFRESH", "reboot", v -> refresh());
        tools.addView(search, Ui.weight(1));
        tools.addView(refresh, gapped(Ui.weight(1)));
        Ui.gone(search, !agent.commands.contains(CommandIds.FILE_SEARCH));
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
        stopHold();
        Ui.gone(details, true);
        list.removeAllViews();
        rows.clear();
        // Le choix ne survit pas à un changement de dossier
        if (moved) {
            ticked.clear();
            current = null;
        }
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
        // Un fichier choisi qui n'est plus là (supprimé, renommé ailleurs) ne compte plus
        ticked.keySet().retainAll(rows.keySet());
        if (!rows.containsKey(current)) current = null;
        ticked.replaceAll((name, entry) -> rows.get(name).entry);
        String note = all.isEmpty() ? "> empty folder"
                : result.optBoolean("truncated", false) ? "> only the first " + all.size() + " items are listed" : "";
        say(note, false);
        Integer y = scrolls.get(folder);
        scroll.post(() -> scroll.scrollTo(0, y == null ? 0 : y));
        Row found = pendingSelect == null ? null : rows.get(pendingSelect);
        pendingSelect = null;
        if (found != null) {
            current = found.entry.optString("name");
            View line = (View) found.view.getParent();
            scroll.post(() -> scroll.scrollTo(0, line.getTop()));
        }
        paintRows();
        offer(found);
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
            if (!shortcuts.isEmpty()) section("USER FOLDER");
            for (JSONObject entry : rest) addEntry(entry);
        }
    }

    /** « SHORTCUTS ──── » : une légende grise et un trait, qui ne ressemble pas à un bouton. */
    private void section(String name) {
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView caption = Ui.mono(this, name, TextSize.LEGEND, Palette.BRUME);
        caption.setLetterSpacing(CAPTION_SPACING);
        row.addView(caption, Ui.wrap());
        LinearLayout.LayoutParams line = Blocks.ruleParams(this);
        line.width = 0;
        line.weight = 1;
        line.leftMargin = Ui.dp(this, META_GAP_DP);
        row.addView(Blocks.rule(this), line);
        list.addView(row, Ui.margins(Ui.fill(), this, list.getChildCount() == 0 ? TOOL_GAP_DP : STATUS_TOP_DP, TOOL_GAP_DP));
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
        final Row row = row(entry, name, Format.bytes(size) + (tooBig(entry) ? " · too big" : ""), false);
        rows.put(name, row);
        row.view.setOnClickListener(v -> choose(row));
        row.box.setContentDescription("Tick " + name);
        row.box.setOnClickListener(v -> tick(row));
    }

    /** Trop gros pour TRANSFER ; il reste ouvrable, renommable, supprimable. */
    private static boolean tooBig(JSONObject entry) {
        return entry.optLong("size", -1) > Limits.DOWNLOAD_BYTES;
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
        LinearLayout tickBox = Ui.row(this);
        tickBox.setGravity(Gravity.CENTER_VERTICAL);
        tickBox.setPadding(padX, 0, 0, 0);
        line.addView(tickBox, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT));

        ImageView check = new ImageView(this);
        int box = Ui.dp(this, HexGlyph.BOX_DP);
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(box + Ui.dp(this, CHECK_GAP_DP), box);
        check.setPadding(0, 0, Ui.dp(this, CHECK_GAP_DP), 0);
        tickBox.addView(check, checkParams);

        LinearLayout slot = Ui.row(this);
        slot.setGravity(Gravity.CENTER_VERTICAL);
        TextView type = null;
        if (folder && !UP.equals(name)) {
            slot.addView(Pixels.icon(this, FOLDER_ICON, ICON_DP));
        } else if (UP.equals(name)) {
            slot.addView(Pixels.icon(this, FOLDER_ICON, ICON_DP));
        } else {
            type = typeTag(this, name);
            slot.addView(type, Ui.wrap());
        }
        tickBox.addView(slot, new LinearLayout.LayoutParams(Ui.dp(this, TYPE_SLOT_DP), LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView label = Ui.mono(this, name, TextSize.SMALL, Palette.CRAIE);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.MIDDLE);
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
        return new Row(entry, line, label, detail, type, check, tickBox);
    }

    /** « PDF », « JPG », « MD » dans un fin cadre gris ; « ? » sans extension. */
    static TextView typeTag(Context c, String name) {
        int dot = name.lastIndexOf('.');
        String ext = dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1).toUpperCase(Locale.ROOT) : "?";
        if (ext.length() > TYPE_CHARS) ext = ext.substring(0, TYPE_CHARS);
        TextView view = Ui.mono(c, ext, TYPE_SP, Palette.BRUME);
        int pad = Ui.dp(c, 2);
        view.setPadding(pad * 2, 0, pad * 2, 0);
        view.setBackground(typeFrame(c, Palette.TRAIT));
        return view;
    }

    static GradientDrawable typeFrame(Context c, int color) {
        GradientDrawable frame = new GradientDrawable();
        frame.setStroke(Ui.dp(c, TYPE_LINE_DP), color);
        return frame;
    }

    /** Touché : la ligne s'inverse. Coché : fond gris, case pleine. Sur le point de partir à la Corbeille : rouge. */
    private void paint(Row row) {
        String name = row.entry.optString("name");
        boolean on = ticked.containsKey(name);
        boolean red = doomed.contains(name);
        boolean white = !red && name.equals(current);
        int plain = red ? Palette.CRAIE : white ? Palette.NOIR : 0;
        int quiet = tooBig(row.entry) && !on ? Palette.TRAIT : 0;
        row.view.setBackgroundColor(red ? Palette.ALERTE : white ? Palette.CRAIE : on ? Palette.GRAPHITE : Palette.TRANSPARENT);
        row.name.setTextColor(plain != 0 ? plain : quiet != 0 ? quiet : Palette.CRAIE);
        row.meta.setTextColor(plain != 0 ? plain : quiet != 0 ? quiet : Palette.BRUME);
        row.type.setTextColor(plain != 0 ? plain : Palette.BRUME);
        row.type.setBackground(typeFrame(this, plain != 0 ? plain : Palette.TRAIT));
        row.check.setImageDrawable(on && white ? HexGlyph.boxOnLight(this) : HexGlyph.box(this, on));
        row.view.setSelected(white);
        row.box.setSelected(on);
    }

    private void paintRows() {
        for (Row row : rows.values()) paint(row);
    }

    // --- Fichiers choisis -----------------------------------------------------------------

    /** Un toucher sur la ligne : le fichier passe en blanc, un seul à la fois ; un second toucher le laisse. */
    private void choose(Row row) {
        if (busy()) return;
        feel(row);
        String name = row.entry.optString("name");
        current = name.equals(current) ? null : name;
        paintRows();
        offer(current == null ? null : row);
    }

    /** Un toucher sur la case : le fichier entre dans le groupe, ou en sort. */
    private void tick(Row row) {
        if (busy()) return;
        feel(row);
        String name = row.entry.optString("name");
        boolean on = ticked.remove(name) == null;
        if (on) ticked.put(name, row.entry);
        paint(row);
        offer(on ? row : null);
    }

    private boolean busy() {
        return acting || holdStart >= 0 || details.getVisibility() == View.VISIBLE;
    }

    private void feel(Row row) {
        Sfx.select(this);
        row.view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    /** Le fichier d'OPEN et de RENAME : celui touché, sinon le seul coché, sinon null. */
    private JSONObject single() {
        if (current != null) return rows.get(current).entry;
        return ticked.size() == 1 ? ticked.values().iterator().next() : null;
    }

    /** Les fichiers de TRANSFER et DELETE : les cochés, sinon celui touché. */
    private List<JSONObject> group() {
        List<JSONObject> files = new ArrayList<>(ticked.values());
        if (files.isEmpty() && current != null) files.add(rows.get(current).entry);
        return files;
    }

    private static String size(List<JSONObject> files) {
        long total = 0;
        for (JSONObject entry : files) total += Math.max(0, entry.optLong("size", 0));
        return Format.bytes(total);
    }

    private static String names(List<JSONObject> files) {
        List<String> names = new ArrayList<>();
        for (JSONObject entry : files) names.add(entry.optString("name"));
        return TextUtils.join(", ", names);
    }

    /** L'hexagone et les faits pour les fichiers choisis ; row, s'il y en a une, reste en vue. */
    private void offer(Row row) {
        // Pendant une recherche, rows ne tient plus les fichiers du dossier
        if (searching || group().isEmpty()) {
            zone.help(rows.isEmpty() || searching ? "" : HELP);
            zone.close();
            return;
        }
        List<JSONObject> group = group();
        JSONObject single = single();
        Set<ActionHex.Part> usable = EnumSet.noneOf(ActionHex.Part.class);
        for (ActionHex.Part part : ActionHex.Part.values()) if (refusal(part) == null) usable.add(part);
        zone.hex().set(usable, ticked.size());
        String hint = refusal(ActionHex.Part.TRANSFER);
        if (hint == null && single != null) hint = refusal(ActionHex.Part.OPEN);
        if (hint == null) hint = refusal(ActionHex.Part.DELETE) == null ? DELETE_HINT : "";
        String kind = single == null ? "" : FileTypes.describe(single.optString("name"), single.optString("kind"));
        if (ticked.isEmpty()) {
            zone.facts(kind, Format.date(single.optLong("modified", 0)), Format.bytes(single.optLong("size", -1)), hint);
        } else {
            zone.facts(single == null ? "no file to open" : "open: " + single.optString("name"), single == null ? "tap one" : kind,
                    ticked.size() + " ticked · " + size(group), hint);
        }
        zone.open(row == null ? null : row.view);
    }

    /** Pourquoi une partie de l'hexagone ne peut pas servir, ou null si elle le peut. */
    private String refusal(ActionHex.Part part) {
        String needs = part == ActionHex.Part.OPEN ? CommandIds.FILE_PREVIEW : part == ActionHex.Part.RENAME ? CommandIds.FILE_RENAME
                : part == ActionHex.Part.DELETE ? CommandIds.FILE_DELETE : CommandIds.FILE_GET;
        if (!agent.commands.contains(needs)) return OLD_AGENT;
        if (part == ActionHex.Part.DELETE) return null;
        if (part == ActionHex.Part.TRANSFER) {
            for (JSONObject entry : group()) if (tooBig(entry)) return "too big to transfer";
            return null;
        }
        JSONObject entry = single();
        if (entry == null) return ONE_ONLY;
        // Sans type connu, l'agent regarde le contenu (texte ou image)
        boolean heavy = FileTypes.IMAGE.equals(entry.optString("kind")) && entry.optLong("size", 0) > Limits.IMAGE_PREVIEW_BYTES;
        return part == ActionHex.Part.OPEN && heavy ? "too big to open" : null;
    }

    private void act(ActionHex.Part part) {
        if (acting || searching || group().isEmpty()) return;
        String refusal = refusal(part);
        if (refusal != null) {
            Sfx.failure(this);
            zone.hint(refusal);
            return;
        }
        if (part == ActionHex.Part.OPEN) preview(single());
        else if (part == ActionHex.Part.RENAME) showRename(single());
        else if (part == ActionHex.Part.TRANSFER) openTransfer();
    }

    private String pathOf(JSONObject entry) {
        String name = entry.optString("name");
        return path.isEmpty() ? name : path + SEPARATOR + name;
    }

    // --- OPEN : regarder sans garder ----------------------------------------------------

    private void preview(final JSONObject entry) {
        final String name = entry.optString("name");
        start(ActionHex.Part.OPEN, "opening · " + name);
        Runner.run(this, agent.id, CommandIds.FILE_PREVIEW, pathParameter(CommandIds.FILE_PREVIEW, pathOf(entry)), (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                failed(command, error);
                return;
            }
            final JSONObject result = (JSONObject) command.result;
            if (FileTypes.TEXT.equals(result.optString("kind"))) {
                succeeded();
                textViewer.show(result.optString("name", name), result.optLong("size", -1), result.optString("text"), result.optBoolean("truncated", false));
                return;
            }
            final Downloads.ImageSink sink = Downloads.image();
            final long size = result.optLong("size", -1);
            Session.api().download(this, String.format(Locale.ROOT, FILE_ROUTE, command.requestId), sink,
                    (got, total) -> {
                        long all = total > 0 ? total : size;
                        zone.progress("loading · " + Format.progress(got, all), all > 0 ? got / (float) all : -1);
                    },
                    new Api.Callback() {
                        @Override
                        public void done(JSONObject body) {
                            succeeded();
                            showImage(sink.bitmap(), result.optString("mime"), result.optString("name", name), size < 0 ? "" : Format.bytes(size).toUpperCase(Locale.ROOT), false, null);
                        }

                        @Override
                        public void failed(ApiException e) {
                            if (!handleRevoked(e)) FilesActivity.this.failed(null, e);
                        }
                    });
        });
    }

    // --- TRANSFER : la page de téléchargement --------------------------------------------

    private void openTransfer() {
        Sfx.select(this);
        JSONArray files = new JSONArray();
        for (JSONObject entry : group()) files.put(entry);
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
        // Les fichiers sont arrivés : plus rien n'est choisi
        if (result == RESULT_OK) {
            ticked.clear();
            current = null;
            paintRows();
            offer(null);
            list(path);
        }
    }

    // --- SEARCH ------------------------------------------------------------------------

    private void openSearch() {
        if (acting) return;
        Sfx.select(this);
        searching = true;
        Ui.gone(details, true);
        offer(null);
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
        list.removeAllViews();
        rows.clear();
        searching = true;
        offer(null);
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
        Sfx.select(this);
        zone.help("");
        zone.close();
        details.removeAllViews();
        Ui.gone(details, false);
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
            endRename();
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

    /** Le champ du nouveau nom s'en va, l'hexagone revient. */
    private void endRename() {
        hideKeyboard();
        Ui.gone(details, true);
        offer(rows.get(single().optString("name")));
    }

    private void rename(final JSONObject entry, final String name) {
        if (acting || name.isEmpty()) return;
        endRename();
        if (name.equals(entry.optString("name"))) return;
        JSONObject parameters = pathParameter(CommandIds.FILE_RENAME, pathOf(entry));
        try {
            parameters.put("name", name);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        start(ActionHex.Part.RENAME, "renaming · " + entry.optString("name"));
        Runner.run(this, agent.id, CommandIds.FILE_RENAME, parameters, (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                failed(command, error);
                return;
            }
            succeeded();
            pendingSelect = ((JSONObject) command.result).optString("name", name);
            // Renommé, un fichier coché le reste
            if (ticked.remove(entry.optString("name")) != null) ticked.put(pendingSelect, entry);
            list(path);
        });
    }

    // --- DELETE : tenu 0,5 s, vers la Corbeille -----------------------------------------

    private void holdDelete() {
        List<JSONObject> group = group();
        if (acting || searching || group.isEmpty()) return;
        holdStart = SystemClock.uptimeMillis();
        holdSound = Sfx.hold(this);
        for (JSONObject entry : group) doomed.add(entry.optString("name"));
        paintRows();
        zone.facts("delete " + Format.plural(group.size(), "file"), names(group), size(group), CANCEL_HINT);
        handler.post(holding);
    }

    private void cancelDelete() {
        if (holdStart < 0) return;
        stopHold();
        offer(null);
    }

    private void stopHold() {
        if (holdStart < 0) return;
        holdStart = -1;
        handler.removeCallbacks(holding);
        if (holdSound != null) holdSound.stop();
        doomed.clear();
        paintRows();
    }

    /** Un fichier après l'autre ; un échec ne coupe pas la suite, le toast le nomme. */
    private void deleteAll(final List<JSONObject> targets) {
        acting = true;
        zone.hex().performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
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
            doomed.clear();
            for (JSONObject entry : targets) {
                ticked.remove(entry.optString("name"));
                if (entry.optString("name").equals(current)) current = null;
            }
            paintRows();
            offer(null);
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

    private void start(ActionHex.Part part, String legend) {
        acting = true;
        Sfx.send(this);
        zone.hex().setBusy(part);
        zone.progress(legend, -1);
    }

    private void succeeded() {
        acting = false;
        Sfx.success(this);
        offer(null);
    }

    private void failed(Command command, ApiException error) {
        acting = false;
        Sfx.failure(this);
        offer(null);
        zone.failure("failed · " + Runner.why(command, error));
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
