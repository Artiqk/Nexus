package com.nexus.mobile.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.BigIconView;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.TimerBar;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * TRANSFER : les fichiers cochés dans FILES arrivent sur le téléphone (Téléchargements/NEXUS).
 * Une page de commande : le main hex et l'icône transfer ; un toucher sur le hex lance le
 * téléchargement, un fichier après l'autre, sous la barre-minuteur DOWNLOADING... Pendant ce
 * temps, la flèche du bas de l'icône fait un pas d'un pixel à droite et revient.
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
    private static final long STEP_MS = 300;
    /** La coche cyan reste un instant avant le retour à FILES. */
    private static final long DONE_MS = 600;
    private static final String ICON = "transfer";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Agent agent;
    private String folder;
    private final List<JSONObject> files = new ArrayList<>();
    private HexBackdrop backdrop;
    private BigIconView icon;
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
            icon.setBitmap(step ? stepped : rest);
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
        LinearLayout top = Chrome.header(this, agent.name, "");
        Ui.gone(Chrome.subtitle(top), true);
        Chrome.addExit(this, top);
        page.addView(top, Ui.fill());
        LinearLayout head = Ui.column(this);
        int pad = Ui.dp(this, PAD_X_DP);
        head.setPadding(pad, 0, pad, 0);
        TextView tag = new TextView(this);
        Tags.style(tag, STATUS_SP);
        tag.setText(Tags.path("FILES", "TRANSFER"));
        head.addView(tag, Ui.fill());
        head.addView(bullet(Format.plural(files.size(), "file") + " · " + Format.bytes(total()), true), Ui.margins(Ui.fill(), this, BULLETS_TOP_DP, 0));
        head.addView(bullet(names(), false), Ui.fill());
        head.addView(bullet("to phone · " + Downloads.WHERE, false), Ui.fill());
        page.addView(head, Ui.fill());

        // La case centrale : l'icône transfer ; un toucher lance le téléchargement
        FrameLayout center = new FrameLayout(this);
        center.setClickable(true);
        center.setOnClickListener(v -> start());
        center.setContentDescription("Tap to download the files");
        icon = new BigIconView(this);
        icon.setFill(1f);
        rest = Pixels.bitmap(this, ICON);
        stepped = stepArrow(rest);
        icon.setBitmap(rest);
        center.addView(icon, new FrameLayout.LayoutParams(Ui.dp(this, ICON_DP), Ui.dp(this, ICON_DP), Gravity.CENTER));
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
    }

    private TextView bullet(String text, boolean strong) {
        TextView view = Ui.mono(this, "▪ " + text.toUpperCase(Locale.ROOT), TextSize.CAPTION, strong ? Palette.CRAIE : Palette.BRUME);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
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

    /** L'icône, la flèche du bas décalée d'un pixel à droite (le bout sort de la grille, coupé). */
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
            if (!Pixels.calm(this)) handler.postDelayed(animate, STEP_MS);
            next(0);
        });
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
        final String legend = (at + 1) + "/" + files.size() + " · " + name;
        timerBar.set("DOWNLOADING...", legend, elapsed(), 0);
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
                        timerBar.set("DOWNLOADING...", legend, elapsed(), whole > 0 ? got / (float) whole : 0);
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

    /** Coche cyan, toast, puis retour à FILES (qui vide ses cases si au moins un fichier est arrivé). */
    private void done() {
        running = false;
        handler.removeCallbacks(animate);
        icon.setBitmap(rest);
        int saved = files.size() - missed.size();
        String line = Format.plural(saved, "file") + " saved in " + Downloads.WHERE;
        if (missed.isEmpty()) {
            Sfx.success(this);
            backdrop.setDone(true);
            toast(line);
            setResult(RESULT_OK);
            handler.postDelayed(this::finish, DONE_MS);
            return;
        }
        Sfx.failure(this);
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
