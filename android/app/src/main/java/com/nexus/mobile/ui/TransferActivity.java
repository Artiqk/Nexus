package com.nexus.mobile.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.BigIconView;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.Timing;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * TRANSFER : les fichiers choisis dans FILES arrivent sur le téléphone (Téléchargements/NEXUS).
 * Une page de commande, déjà lancée quand elle s'ouvre : la vague, le chargeur dans le main hex,
 * et en haut l'icône transfer à côté de DOWNLOADING..., sur un bloc de barres obliques, sa flèche
 * du bas faisant un pas d'un pixel à droite et revenant. Sous le hex, la barre-minuteur pour
 * l'ensemble, puis la liste de tous les fichiers, qui suit celui qui arrive. À la fin, la coche
 * cyan, et la page reste ouverte. Un toucher sur le main hex ne sert qu'à retenter les fichiers manqués.
 * L'envoi vers le PC (↑ PC) viendra plus tard.
 */
public class TransferActivity extends NexusActivity {

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;
    /** Le dossier de FILES, relatif au dossier de l'utilisateur. */
    public static final String EXTRA_FOLDER = "transfer_folder";
    /** Les fichiers cochés, tels que file_list les donne (tableau JSON). */
    public static final String EXTRA_FILES = "transfer_files";

    /** Comme sur les pages de commande (CommandStage.ICON_DP). */
    private static final int ICON_DP = 176;
    private static final float PAD_X_DP = 20;
    private static final float BULLETS_TOP_DP = 10;
    private static final float STATUS_SP = 22;
    private static final float HINT_TOP_DP = 6;
    /** La flèche du bas de l'icône transfer : lignes 9 à 11 de la grille de 16. */
    private static final int ARROW_FIRST_ROW = 9;
    private static final long STEP_MS = 150;
    /** En haut pendant le transfert : un bloc de barres obliques, l'icône et DOWNLOADING... dessus. */
    private static final float TOP_MARGIN_DP = 16;
    private static final int TOP_DP = 42;
    private static final int TOP_ICON_DP = 64;
    /** BigIconView garde 8 % de marge en hauteur : 70 dp pour dessiner l'icône à 64. */
    private static final int TOP_ICON_HEIGHT_DP = 70;
    private static final float TOP_ICON_LEFT_DP = 1;
    private static final float TOP_GAP_DP = 10;
    /** Le mot rétrécit s'il ne tient pas dans la largeur. */
    private static final int WORD_MAX_DP = 48;
    private static final int WORD_MIN_DP = 20;
    /** Les barres, à 45° : pixels de 2 dp, 2 pixels d'épaisseur, une barre tous les 6 pixels. */
    private static final float SLASH_PIXEL_DP = 2;
    private static final int SLASH_WIDTH = 2;
    private static final int SLASH_PERIOD = 6;
    /** Sous la pointe du hex : la barre (ou le status tag), puis la liste. */
    private static final float FOOT_TOP_DP = 12;
    private static final float LIST_TOP_DP = 8;
    /** Devant chaque fichier : arrivé, manqué, en cours. */
    private static final float MARK_SLOT_DP = 26;
    private static final float ROW_BAR_DP = 4;
    private static final int REASON_MAX_DP = 170;
    /** Un ClipDrawable est entier à ce niveau. */
    private static final int FULL_LEVEL = 10000;
    private static final String ICON = "transfer";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Agent agent;
    private String folder;
    private final List<Item> items = new ArrayList<>();
    private HexBackdrop backdrop;
    private BigIconView icon;
    private BigIconView topIcon;
    private HexLoader loader;
    private AgentLine header;
    private TextView tag;
    private LinearLayout top;
    private final List<TextView> bullets = new ArrayList<>();
    private Bitmap rest;
    private Bitmap stepped;
    private boolean step;
    private LinearLayout foot;
    private LinearLayout under;
    private ScrollView scroll;
    /** La liste suit le fichier en cours, jusqu'à ce qu'on la fasse défiler soi-même. */
    private boolean following = true;
    private TextView statusTag;
    private TextView hint;
    private TimerBar timerBar;
    private boolean running;
    private long startedAt;
    private final Runnable animate = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            step = !step;
            topIcon.setBitmap(step ? stepped : rest);
            handler.postDelayed(this, STEP_MS);
        }
    };

    private enum State { WAITING, RUNNING, SAVED, FAILED }

    /** Un fichier et sa ligne : la marque, l'étiquette de type, le nom, et la taille, le % ou la raison de l'échec. */
    private static final class Item {
        final String name;
        /** -1 : inconnue. */
        final long size;
        State state = State.WAITING;
        String reason = "";
        View wrap;
        LinearLayout line;
        TextView mark;
        TextView type;
        TextView label;
        TextView meta;
        ClipDrawable bar;

        Item(JSONObject file) {
            name = file.optString("name");
            size = file.optLong("size", -1);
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
        folder = getIntent().getStringExtra(EXTRA_FOLDER);
        if (folder == null) folder = "";
        try {
            JSONArray list = new JSONArray(getIntent().getStringExtra(EXTRA_FILES));
            for (int i = 0; i < list.length(); i++) items.add(new Item(list.getJSONObject(i)));
        } catch (JSONException | NullPointerException e) {
            items.clear();
        }

        LinearLayout page = Ui.column(this);
        header = new AgentLine(this, agent.name);
        page.addView(header, Ui.fill());
        LinearLayout head = Ui.column(this);
        int pad = Ui.dp(this, PAD_X_DP);
        head.setPadding(pad, 0, pad, 0);
        tag = new TextView(this);
        Tags.style(tag, STATUS_SP);
        tag.setText(Tags.path("FILES", "TRANSFER"));
        head.addView(tag, Ui.fill());
        Chrome.addExit(this, tag);
        head.addView(bullet(Format.plural(items.size(), "file") + " · " + Format.bytes(total()), true), Ui.margins(Ui.fill(), this, BULLETS_TOP_DP, 0));
        head.addView(bullet("to phone · " + Downloads.WHERE, false), Ui.fill());
        // Pendant le transfert, à la place des puces : l'icône animée et DOWNLOADING...
        top = Ui.row(this);
        top.setBackground(slashes());
        topIcon = new BigIconView(this);
        topIcon.setFill(1f);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(Ui.dp(this, TOP_ICON_DP), Ui.dp(this, TOP_ICON_HEIGHT_DP));
        iconParams.leftMargin = Ui.dp(this, TOP_ICON_LEFT_DP);
        top.addView(topIcon, iconParams);
        TextView word = new TextView(this);
        word.setText("DOWNLOADING...");
        word.setTypeface(Ui.pixel(this));
        word.setTextColor(Palette.CRAIE);
        word.setGravity(Gravity.CENTER_VERTICAL);
        word.setMaxLines(1);
        word.setIncludeFontPadding(false);
        word.setAutoSizeTextTypeUniformWithConfiguration(WORD_MIN_DP, WORD_MAX_DP, 1, TypedValue.COMPLEX_UNIT_DIP);
        // Aussi haut que l'icône : la hauteur du bloc ne doit pas faire rétrécir le mot
        LinearLayout.LayoutParams wordParams = new LinearLayout.LayoutParams(0, Ui.dp(this, TOP_ICON_DP), 1);
        wordParams.leftMargin = Ui.dp(this, TOP_GAP_DP);
        top.addView(word, wordParams);
        Ui.gone(top, true);
        head.addView(top, Ui.margins(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, TOP_DP)), this, TOP_MARGIN_DP, 0));
        page.addView(head, Ui.fill());

        // La case centrale : l'icône transfer ; un toucher lance le téléchargement
        FrameLayout center = new FrameLayout(this);
        center.setClickable(true);
        center.setOnClickListener(v -> start());
        // Comme sur les pages de commande : l'écran s'inverse tant que le doigt est sur le hex
        center.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) paint(!running && left() > 0 && !Pixels.calm(this));
            else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) paint(false);
            return false;
        });
        center.setContentDescription("Tap to download the files");
        icon = new BigIconView(this);
        icon.setFill(1f);
        rest = Pixels.bitmap(this, ICON);
        stepped = stepArrow(rest);
        icon.setBitmap(rest);
        center.addView(icon, new FrameLayout.LayoutParams(Ui.dp(this, ICON_DP), Ui.dp(this, ICON_DP), Gravity.CENTER));
        loader = new HexLoader(this);
        Ui.gone(loader, true);
        center.addView(loader, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        page.addView(center, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        backdrop = new HexBackdrop(this);
        backdrop.follow(page, center);
        setPage(page);

        // Sous le hex : status tag et hint, ou la barre-minuteur à la même place, puis la liste
        foot = Ui.column(this);
        under = Ui.column(this);
        under.setGravity(Gravity.CENTER_HORIZONTAL);
        statusTag = Ui.title(this, "", STATUS_SP, Palette.CATEGORIE);
        statusTag.setTypeface(Ui.pixel(this));
        statusTag.setGravity(Gravity.CENTER);
        under.addView(statusTag, Ui.fill());
        hint = Ui.mono(this, "", TextSize.CAPTION, Palette.CRAIE);
        hint.setGravity(Gravity.CENTER);
        under.addView(hint, Ui.margins(Ui.fill(), this, HINT_TOP_DP, 0));
        foot.addView(under, Ui.fill());
        timerBar = new TimerBar(this, Ui.pixel(this), Ui.mono(this), Ui.bold(this));
        timerBar.setPadding(pad, 0, pad, 0);
        Ui.gone(timerBar, true);
        foot.addView(timerBar, Ui.fill());
        scroll = new ScrollView(this);
        scroll.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) following = false;
            return false;
        });
        LinearLayout list = Ui.column(this);
        list.setPadding(pad, 0, pad, 0);
        for (Item item : items) list.addView(row(item), Ui.fill());
        scroll.addView(list);
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
        listParams.topMargin = Ui.dp(this, LIST_TOP_DP);
        foot.addView(scroll, listParams);
        foot.setVisibility(View.INVISIBLE);
        root.addView(foot, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.getViewTreeObserver().addOnPreDrawListener(this::place);

        if (items.isEmpty()) idle("\\\\NOTHING", "tick files in Files first");
        else idle("\\\\READY · " + Format.plural(items.size(), "FILE").toUpperCase(Locale.ROOT), "tap to download them");
        // FILES a déjà montré les fichiers : le transfert part tout de suite (pas à une page recréée par Android)
        if (state == null) start();
    }

    private TextView bullet(String text, boolean strong) {
        TextView view = Ui.mono(this, "▪ " + text.toUpperCase(Locale.ROOT), TextSize.CAPTION, strong ? Palette.CRAIE : Palette.BRUME);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setTag(strong);
        bullets.add(view);
        return view;
    }

    private View row(Item item) {
        LinearLayout line = Ui.row(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        int padX = Ui.dp(this, FilesActivity.ROW_PAD_X_DP);
        int padY = Ui.dp(this, FilesActivity.ROW_PAD_Y_DP);
        line.setPadding(padX, 0, padX, 0);
        item.mark = Ui.mono(this, "", TextSize.LEAD, Palette.CYAN);
        line.addView(item.mark, new LinearLayout.LayoutParams(Ui.dp(this, MARK_SLOT_DP), LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout slot = Ui.row(this);
        item.type = FilesActivity.typeTag(this, item.name);
        slot.addView(item.type, Ui.wrap());
        line.addView(slot, new LinearLayout.LayoutParams(Ui.dp(this, FilesActivity.TYPE_SLOT_DP), LinearLayout.LayoutParams.WRAP_CONTENT));
        item.label = Ui.oneLine(Ui.mono(this, item.name, TextSize.SMALL, Palette.CRAIE));
        item.label.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        item.label.setPadding(0, padY, 0, padY);
        line.addView(item.label, Ui.weight(1));
        item.meta = Ui.oneLine(Ui.mono(this, "", TextSize.LEGEND, Palette.BRUME));
        item.meta.setMaxWidth(Ui.dp(this, REASON_MAX_DP));
        LinearLayout.LayoutParams metaParams = Ui.wrap();
        metaParams.leftMargin = Ui.dp(this, FilesActivity.META_GAP_DP);
        line.addView(item.meta, metaParams);
        // Le fichier en cours : fond blanc, et son avancement en cyan au bas de la ligne
        item.bar = new ClipDrawable(new ColorDrawable(Palette.CYAN), Gravity.START, ClipDrawable.HORIZONTAL);
        LayerDrawable running = new LayerDrawable(new Drawable[]{new ColorDrawable(Palette.CRAIE), item.bar});
        running.setLayerGravity(1, Gravity.BOTTOM);
        running.setLayerHeight(1, Ui.dp(this, ROW_BAR_DP));
        line.setBackground(running);
        item.line = line;
        LinearLayout wrap = Ui.column(this);
        wrap.addView(line, Ui.fill());
        wrap.addView(Blocks.rule(this), Blocks.ruleParams(this));
        item.wrap = wrap;
        paint(item, false);
        return wrap;
    }

    private void paint(Item item, boolean inverted) {
        boolean now = item.state == State.RUNNING;
        boolean failed = item.state == State.FAILED;
        int alert = inverted ? Palette.ALERTE_SUR_BLANC : Palette.ALERTE_TEXTE;
        int quiet = inverted ? Palette.ENCRE_DOUCE : Palette.BRUME;
        boolean black = now || inverted;
        item.line.getBackground().setAlpha(now ? 255 : 0);
        item.mark.setText(item.state == State.SAVED ? "✓" : failed ? "✗" : now ? "↓" : "");
        item.mark.setTextColor(failed ? alert : black ? Palette.NOIR : Palette.CYAN);
        item.label.setTextColor(failed ? alert : black ? Palette.NOIR : item.state == State.WAITING ? Palette.CATEGORIE : Palette.CRAIE);
        item.meta.setTextColor(failed ? alert : now ? Palette.NOIR : quiet);
        item.type.setTextColor(failed ? alert : now ? Palette.NOIR : quiet);
        item.type.setBackground(FilesActivity.typeFrame(this, failed ? alert : now ? Palette.NOIR : Palette.TRAIT));
        item.meta.setText(failed ? item.reason : now ? "0 %" : Format.bytes(item.size));
        item.wrap.setContentDescription(item.name + " · " + item.state.name().toLowerCase(Locale.ROOT) + (failed ? " · " + item.reason : ""));
    }

    private void turn(Item item, State state) {
        item.state = state;
        paint(item, false);
    }

    private long total() {
        long sum = 0;
        for (Item item : items) sum += Math.max(0, item.size);
        return sum;
    }

    /** Ce qui n'est pas encore arrivé. */
    private int left() {
        return items.size() - count(State.SAVED);
    }

    private int count(State state) {
        int n = 0;
        for (Item item : items) if (item.state == state) n++;
        return n;
    }

    /** L'icône, la flèche du bas décalée d'un pixel à droite (elle s'arrête colonne 14 : le bout tient dans la grille). */
    private static Bitmap stepArrow(Bitmap icon) {
        int size = icon.getWidth();
        Bitmap out = Bitmap.createBitmap(size, icon.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Rect top = new Rect(0, 0, size, ARROW_FIRST_ROW);
        canvas.drawBitmap(icon, top, top, null);
        Rect bottom = new Rect(0, ARROW_FIRST_ROW, size, icon.getHeight());
        canvas.drawBitmap(icon, bottom, new Rect(1, ARROW_FIRST_ROW, size + 1, icon.getHeight()), null);
        return out;
    }

    /** Les barres obliques derrière l'icône et le mot : un motif carré répété, en gros pixels. */
    private BitmapDrawable slashes() {
        Bitmap tile = Bitmap.createBitmap(SLASH_PERIOD, SLASH_PERIOD, Bitmap.Config.ARGB_8888);
        for (int y = 0; y < SLASH_PERIOD; y++) {
            for (int x = 0; x < SLASH_WIDTH; x++) tile.setPixel((SLASH_PERIOD - 1 - y + x) % SLASH_PERIOD, y, Palette.OBLIQUES_FOND);
        }
        int size = SLASH_PERIOD * Ui.dp(this, SLASH_PIXEL_DP);
        BitmapDrawable drawable = new BitmapDrawable(getResources(), Bitmap.createScaledBitmap(tile, size, size, false));
        drawable.setTargetDensity(getResources().getDisplayMetrics());
        drawable.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        return drawable;
    }

    /** Écran normal ou inversé (doigt sur le hex), le pavage restant en place. */
    private void paint(boolean inverted) {
        if (backdrop.inverted() == inverted) return;
        backdrop.setInverted(inverted);
        icon.setTone(inverted ? BigIconView.BLACK : BigIconView.WHITE);
        header.setInverted(inverted);
        Tags.paint(tag, inverted);
        for (TextView bullet : bullets) bullet.setTextColor(Boolean.TRUE.equals(bullet.getTag()) ? (inverted ? Palette.NOIR : Palette.CRAIE) : (inverted ? Palette.ENCRE_DOUCE : Palette.BRUME));
        boolean failed = statusTag.getCurrentTextColor() == Palette.ALERTE_TEXTE || statusTag.getCurrentTextColor() == Palette.ALERTE_SUR_BLANC;
        statusTag.setTextColor(failed ? (inverted ? Palette.ALERTE_SUR_BLANC : Palette.ALERTE_TEXTE) : inverted ? Palette.NOIR : Palette.CATEGORIE);
        hint.setTextColor(inverted ? Palette.ENCRE_DOUCE : Palette.CRAIE);
        for (Item item : items) paint(item, inverted);
    }

    /** Le bas de la page part de la pointe du hex. Faux : la mise en page a changé, cette image est sautée. */
    private boolean place() {
        float y = backdrop.mainY();
        if (Float.isNaN(y)) return true;
        int below = Math.round(y + backdrop.radius()) + Ui.dp(this, FOOT_TOP_DP);
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) foot.getLayoutParams();
        if (params.topMargin == below && foot.getVisibility() == View.VISIBLE) return true;
        params.topMargin = below;
        foot.setLayoutParams(params);
        foot.setVisibility(View.VISIBLE);
        return false;
    }

    private void idle(String status, String next) {
        statusTag.setText(status);
        hint.setText(next);
        Ui.gone(under, false);
        Ui.gone(timerBar, true);
    }

    private void start() {
        if (running || left() == 0) return;
        Downloads.whenAllowed(this, () -> {
            if (running) return;
            running = true;
            Sfx.send(this);
            following = true;
            for (Item item : items) if (item.state == State.FAILED) turn(item, State.WAITING);
            startedAt = SystemClock.elapsedRealtime();
            Ui.gone(under, true);
            Ui.gone(timerBar, false);
            transferring();
            // La vague part de la case centrale, qui n'a sa place qu'après la mise en page
            under.post(() -> {
                if (running && !Pixels.calm(this) && Prefs.commandWave(this)) backdrop.startBeat();
            });
            next();
        });
    }

    /** Le chargeur prend le hex, l'icône monte en haut et s'anime. */
    private void transferring() {
        icon.setVisibility(View.INVISIBLE);
        Ui.gone(loader, false);
        for (TextView bullet : bullets) Ui.gone(bullet, true);
        topIcon.setBitmap(rest);
        Ui.gone(top, false);
        if (!Pixels.calm(this)) handler.postDelayed(animate, STEP_MS);
    }

    /** Fin du transfert : plus de vague ni de chargeur, les puces reviennent (l'icône, selon le cas). */
    private void settle() {
        running = false;
        handler.removeCallbacks(animate);
        backdrop.stopBeat();
        Ui.gone(loader, true);
        Ui.gone(top, true);
        for (TextView bullet : bullets) Ui.gone(bullet, false);
    }

    /** Un fichier après l'autre ; un échec est noté, puis le suivant. */
    private void next() {
        Item found = null;
        for (Item item : items) if (found == null && item.state == State.WAITING) found = item;
        if (found == null) {
            done();
            return;
        }
        final Item item = found;
        turn(item, State.RUNNING);
        progress(item, 0);
        follow(item);
        String where = folder.isEmpty() ? item.name : folder + FilesActivity.SEPARATOR + item.name;
        Runner.run(this, agent.id, CommandIds.FILE_GET, FilesActivity.pathParameter(CommandIds.FILE_GET, where), (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                skip(item, command, error);
                return;
            }
            JSONObject result = (JSONObject) command.result;
            Session.api().download(this, String.format(Locale.ROOT, FilesActivity.FILE_ROUTE, command.requestId),
                    Downloads.file(this, result.optString("name", item.name), result.optString("mime", null)),
                    (got, all) -> {
                        long whole = all > 0 ? all : item.size;
                        progress(item, whole > 0 ? Math.min(1, got / (float) whole) : 0);
                    },
                    new Api.Callback() {
                        @Override
                        public void done(JSONObject body) {
                            turn(item, State.SAVED);
                            next();
                        }

                        @Override
                        public void failed(ApiException e) {
                            if (!handleRevoked(e)) skip(item, null, e);
                        }
                    });
        });
    }

    private void skip(Item item, Command command, ApiException error) {
        // « file not found » : le code suffit, la ligne porte déjà le nom
        String code = command != null && command.errorCode != null ? command.errorCode : error != null ? error.code : "NO_ANSWER";
        item.reason = code.toLowerCase(Locale.ROOT).replace('_', ' ');
        turn(item, State.FAILED);
        next();
    }

    /** L'avancement du fichier sur sa ligne, celui de l'ensemble (en octets) sur la barre-minuteur. */
    private void progress(Item item, float part) {
        item.bar.setLevel(Math.round(part * FULL_LEVEL));
        item.meta.setText(Math.round(part * 100) + " %");
        double got = Math.max(0, item.size) * (double) part;
        for (Item other : items) if (other.state == State.SAVED || other.state == State.FAILED) got += Math.max(0, other.size);
        long all = total();
        timerBar.set("", (items.indexOf(item) + 1) + "/" + items.size() + " · " + Format.bytes(all), elapsed(), all > 0 ? (float) (got / all) : 0);
    }

    /** Le fichier en cours reste en vue, avec celui d'avant au-dessus. */
    private void follow(Item item) {
        scroll.post(() -> {
            if (!following) return;
            int y = Math.max(0, item.wrap.getTop() - item.wrap.getHeight());
            if (Pixels.calm(this)) scroll.scrollTo(0, y);
            else scroll.smoothScrollTo(0, y);
        });
    }

    private long elapsed() {
        return SystemClock.elapsedRealtime() - startedAt;
    }

    /** Coche cyan et liste complète, ou les fichiers manqués en rouge. FILES vide son choix si au moins un fichier est arrivé. */
    private void done() {
        settle();
        int missed = left();
        if (missed < items.size()) setResult(RESULT_OK);
        if (missed == 0) {
            Sfx.success(this);
            backdrop.setDone(true);
            timerBar.set("", items.size() + "/" + items.size() + " · " + Format.bytes(total()), elapsed(), 1);
            return;
        }
        Sfx.failure(this);
        icon.setVisibility(View.VISIBLE);
        idle("\\\\FAILED · " + missed, "tap to try again");
        statusTag.setTextColor(Palette.ALERTE_TEXTE);
        for (Item item : items) {
            if (item.state != State.FAILED) continue;
            following = true;
            follow(item);
            break;
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
