package com.nexus.mobile.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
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
 * du bas faisant un pas d'un pixel à droite et revenant. Un fichier après l'autre, sous la
 * barre-minuteur. À la fin, la coche cyan seule. Un toucher sur le main hex ne sert qu'à retenter les fichiers manqués.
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
    /** La coche cyan reste un instant avant le retour à FILES. */
    private static final long DONE_MS = 600;
    private static final String ICON = "transfer";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Agent agent;
    private String folder;
    private final List<JSONObject> files = new ArrayList<>();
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
    private LinearLayout under;
    private TextView statusTag;
    private TextView hint;
    private TimerBar timerBar;
    private boolean running;
    private long startedAt;
    private final List<String> missed = new ArrayList<>();
    private final Runnable animate = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            step = !step;
            topIcon.setBitmap(step ? stepped : rest);
            handler.postDelayed(this, STEP_MS);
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
        folder = getIntent().getStringExtra(EXTRA_FOLDER);
        if (folder == null) folder = "";
        try {
            JSONArray list = new JSONArray(getIntent().getStringExtra(EXTRA_FILES));
            for (int i = 0; i < list.length(); i++) files.add(list.getJSONObject(i));
        } catch (JSONException | NullPointerException e) {
            files.clear();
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
        head.addView(bullet(Format.plural(files.size(), "file") + " · " + Format.bytes(total()), true), Ui.margins(Ui.fill(), this, BULLETS_TOP_DP, 0));
        head.addView(bullet(names(), false), Ui.fill());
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
            if (action == MotionEvent.ACTION_DOWN) paint(!running && !files.isEmpty() && !Pixels.calm(this));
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

        // Sous le hex : status tag et hint, puis la barre-minuteur à la même place pendant le téléchargement
        under = Ui.column(this);
        under.setGravity(Gravity.CENTER_HORIZONTAL);
        statusTag = Ui.title(this, "", STATUS_SP, Palette.CATEGORIE);
        statusTag.setTypeface(Ui.pixel(this));
        statusTag.setGravity(Gravity.CENTER);
        under.addView(statusTag, Ui.fill());
        hint = Ui.mono(this, "", TextSize.CAPTION, Palette.CRAIE);
        hint.setGravity(Gravity.CENTER);
        under.addView(hint, Ui.margins(Ui.fill(), this, HINT_TOP_DP, 0));
        root.addView(under, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        timerBar = new TimerBar(this, Ui.pixel(this), Ui.mono(this), Ui.bold(this));
        timerBar.setPadding(pad, 0, pad, 0);
        Ui.gone(timerBar, true);
        root.addView(timerBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            place();
            return true;
        });

        if (files.isEmpty()) idle("\\\\NOTHING", "tick files in Files first");
        else idle("\\\\READY · " + Format.plural(files.size(), "FILE").toUpperCase(Locale.ROOT), "tap to download them");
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

    private long total() {
        long sum = 0;
        for (JSONObject file : files) sum += Math.max(0, file.optLong("size", 0));
        return sum;
    }

    private String names() {
        List<String> all = new ArrayList<>();
        for (JSONObject file : files) all.add(file.optString("name"));
        return TextUtils.join(" · ", all);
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
    }

    /** Status tag et hint sous la pointe du hex ; la barre-minuteur au même endroit. */
    private void place() {
        float y = backdrop.mainY();
        if (Float.isNaN(y)) return;
        float below = y + backdrop.radius() + Ui.dp(this, BULLETS_TOP_DP * 2);
        under.setTranslationY(below);
        timerBar.setTranslationY(below);
    }

    private void idle(String status, String next) {
        statusTag.setText(status);
        hint.setText(next);
        Ui.gone(under, false);
        Ui.gone(timerBar, true);
    }

    private void start() {
        if (running || files.isEmpty()) return;
        Downloads.whenAllowed(this, () -> {
            if (running) return;
            running = true;
            Sfx.send(this);
            missed.clear();
            startedAt = SystemClock.elapsedRealtime();
            Ui.gone(under, true);
            Ui.gone(timerBar, false);
            transferring();
            // La vague part de la case centrale, qui n'a sa place qu'après la mise en page
            under.post(() -> {
                if (running && !Pixels.calm(this) && Prefs.commandWave(this)) backdrop.startBeat();
            });
            next(0);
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
    private void next(final int at) {
        if (at >= files.size()) {
            done();
            return;
        }
        final JSONObject file = files.get(at);
        final String name = file.optString("name");
        final long size = file.optLong("size", -1);
        // DOWNLOADING... est déjà en haut : la barre porte le nom du fichier, pas un second mot
        final String legend = (at + 1) + "/" + files.size() + (size >= 0 ? " · " + Format.bytes(size) : "");
        timerBar.set(name, legend, elapsed(), 0);
        String where = folder.isEmpty() ? name : folder + FilesActivity.SEPARATOR + name;
        Runner.run(this, agent.id, CommandIds.FILE_GET, FilesActivity.pathParameter(CommandIds.FILE_GET, where), (Command command, ApiException error) -> {
            if (error != null && handleRevoked(error)) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                skip(name, at);
                return;
            }
            JSONObject result = (JSONObject) command.result;
            Session.api().download(this, String.format(Locale.ROOT, FilesActivity.FILE_ROUTE, command.requestId),
                    Downloads.file(this, result.optString("name", name), result.optString("mime", null)),
                    (got, all) -> {
                        long whole = all > 0 ? all : size;
                        timerBar.set(name, legend, elapsed(), whole > 0 ? got / (float) whole : 0);
                    },
                    new Api.Callback() {
                        @Override
                        public void done(JSONObject body) {
                            next(at + 1);
                        }

                        @Override
                        public void failed(ApiException e) {
                            if (!handleRevoked(e)) skip(name, at);
                        }
                    });
        });
    }

    private void skip(String name, int at) {
        missed.add(name);
        next(at + 1);
    }

    private long elapsed() {
        return SystemClock.elapsedRealtime() - startedAt;
    }

    /** Coche cyan seule, toast, puis retour à FILES (qui vide ses cases si au moins un fichier est arrivé). */
    private void done() {
        settle();
        int saved = files.size() - missed.size();
        String line = Format.plural(saved, "file") + " saved in " + Downloads.WHERE;
        if (missed.isEmpty()) {
            Sfx.success(this);
            icon.setVisibility(View.INVISIBLE);
            backdrop.setDone(true);
            toast(line);
            setResult(RESULT_OK);
            handler.postDelayed(this::finish, DONE_MS);
            return;
        }
        Sfx.failure(this);
        icon.setVisibility(View.VISIBLE);
        toast(line + " · failed: " + TextUtils.join(", ", missed));
        if (saved > 0) setResult(RESULT_OK);
        idle("\\\\FAILED · " + missed.size(), "tap to try again");
        // Il ne reste que les fichiers manqués : un nouveau toucher les retente
        List<JSONObject> left = new ArrayList<>();
        for (JSONObject file : files) if (missed.contains(file.optString("name"))) left.add(file);
        files.clear();
        files.addAll(left);
        statusTag.setTextColor(Palette.ALERTE_TEXTE);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
