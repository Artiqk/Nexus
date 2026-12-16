package com.nexus.mobile.ui;

import android.graphics.Bitmap;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.LevelSlider;
import com.nexus.mobile.widget.ScreenPicker;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Terminal;
import com.nexus.mobile.widget.UplinkView;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Le volet du bas : formulaire d'une commande, confirmation, puis suivi en direct jusqu'au
 * résultat. Suit docs/PROTOCOLE.md : POST /commands répond 202 tout de suite, puis on
 * interroge GET /commands/:request_id jusqu'à « done » ou « failed ».
 */
final class CommandSheet {

    /** Durée de la montée du volet. */
    private static final long SLIDE_MS = 160;
    /** Intervalle d'interrogation conseillé par le protocole : 300 à 500 ms. */
    private static final long POLL = 400;
    /** Marge au-delà du délai de la commande avant d'abandonner le suivi. */
    private static final long GRACE = 15_000;

    private final NexusActivity activity;
    private final FrameLayout host;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout overlay;
    private ImageView headIcon;
    private GlitchTextView headTitle;
    private LinearLayout body;
    private ScrollView scroll;
    /** Incrémenté à chaque ouverture : une réponse tardive d'un ancien contenu est ignorée. */
    private int generation;

    CommandSheet(NexusActivity activity, FrameLayout host) {
        this.activity = activity;
        this.host = host;
    }

    boolean isOpen() {
        return overlay != null && overlay.getVisibility() == View.VISIBLE;
    }

    void close() {
        generation++;
        handler.removeCallbacksAndMessages(null);
        if (overlay != null) overlay.setVisibility(View.GONE);
    }

    // --- Construction du volet ----------------------------------------------------

    /** Ouvre le volet vide, avec son en-tête, et retourne la zone de contenu. */
    LinearLayout open(String icon, String title) {
        if (overlay == null) build();
        generation++;
        handler.removeCallbacksAndMessages(null);
        Pixels.set(headIcon, icon);
        headTitle.setText(title);
        body.removeAllViews();
        scroll.scrollTo(0, 0);
        overlay.bringToFront();
        if (overlay.getVisibility() != View.VISIBLE) {
            overlay.setVisibility(View.VISIBLE);
            if (!Pixels.calm(activity)) {
                View panel = overlay.getChildAt(0);
                panel.setTranslationY(Ui.dp(activity, 60));
                panel.setAlpha(0f);
                panel.animate().translationY(0).alpha(1f).setDuration(SLIDE_MS).start();
            }
        }
        headTitle.glitch();
        return body;
    }

    private void build() {
        overlay = new FrameLayout(activity);
        overlay.setBackgroundColor(0xCC141719);
        overlay.setOnClickListener(v -> close());

        LinearLayout panel = new LinearLayout(activity) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int max = (int) (View.MeasureSpec.getSize(heightSpec) * 0.86f);
                super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(new CoinDrawable(Ui.NOIR, Ui.dp(activity, 4)));
        panel.setClickable(true);
        int side = Ui.dp(activity, 20);
        panel.setPadding(side, Ui.dp(activity, 16), side, Ui.dp(activity, 12));

        LinearLayout header = Ui.row(activity);
        headIcon = Pixels.icon(activity, "info_circled", 24);
        header.addView(headIcon);
        headTitle = new GlitchTextView(activity);
        headTitle.setIdle(false);
        headTitle.setTypeface(Ui.pixel(activity));
        headTitle.setTextSize(28);
        headTitle.setTextColor(Ui.CRAIE);
        headTitle.setSingleLine(true);
        headTitle.setIncludeFontPadding(false);
        LinearLayout.LayoutParams titleParams = Ui.weight(1);
        titleParams.leftMargin = Ui.dp(activity, 12);
        header.addView(headTitle, titleParams);
        ImageView close = Pixels.icon(activity, "cross_circled", 24);
        close.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        close.setContentDescription("Close");
        close.setPadding(0, 0, 0, 0);
        FrameLayout closeBox = new FrameLayout(activity);
        int touch = Ui.dp(activity, 44);
        closeBox.addView(close, new FrameLayout.LayoutParams(close.getLayoutParams().width, close.getLayoutParams().height, Gravity.CENTER));
        closeBox.setOnClickListener(v -> close());
        closeBox.setBackground(CoinDrawable.pressable(0, Ui.ACIER, Ui.dp(activity, 3)));
        header.addView(closeBox, new LinearLayout.LayoutParams(touch, touch));
        panel.addView(header, Ui.margins(Ui.fill(), activity, 0, 10));

        scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        body = Ui.column(activity);
        body.setPadding(0, 0, 0, Ui.dp(activity, 8));
        scroll.addView(body);
        panel.addView(scroll, Ui.fill());

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        overlay.addView(panel, params);
        overlay.setVisibility(View.GONE);
        host.addView(overlay, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private LinearLayout actions(View... buttons) {
        LinearLayout row = Ui.row(activity);
        for (int i = 0; i < buttons.length; i++) {
            LinearLayout.LayoutParams params = Ui.wrap();
            if (i > 0) params.leftMargin = Ui.dp(activity, 20);
            row.addView(buttons[i], params);
        }
        return row;
    }

    // --- Avant l'envoi ------------------------------------------------------------

    /** Point d'entrée d'une tuile : formulaire, confirmation, ou envoi direct. */
    void ask(Agent agent, Catalogue.Command def) {
        // SCREENSHOT sur un PC à un seul écran : rien à choisir, la capture part tout de suite
        boolean onlyScreens = def.parameters.size() == 1 && ScreenChoice.TYPE.equals(def.parameters.get(0).type);
        if (onlyScreens && Prefs.screenCount(activity, agent.id) == 1) run(agent, def, new JSONObject());
        else if (!def.parameters.isEmpty()) form(agent, def);
        else if (def.confirm) confirm(agent, def);
        else run(agent, def, new JSONObject());
    }

    private void confirm(final Agent agent, final Catalogue.Command def) {
        LinearLayout box = open(def.icon, def.label);
        box.addView(Ui.text(activity, def.label + " on " + agent.name + " now?", 17, Ui.CRAIE));
        if ("power".equals(def.category)) {
            box.addView(Ui.text(activity, agent.name + " will stop answering until it is back on and its agent reconnects.", 15, Ui.BRUME), Ui.margins(Ui.fill(), activity, 6, 0));
        }
        TextView go = Ui.button(activity, def.label, Ui.Kind.DANGER);
        go.setOnClickListener(v -> run(agent, def, new JSONObject()));
        TextView cancel = Ui.button(activity, "Cancel", Ui.Kind.LINK);
        cancel.setOnClickListener(v -> close());
        box.addView(actions(go, cancel), Ui.margins(Ui.fill(), activity, 20, 0));
    }

    private void form(final Agent agent, final Catalogue.Command def) {
        LinearLayout box = open(def.icon, def.label);
        box.addView(Ui.text(activity, "On " + agent.name, 15, Ui.BRUME));

        final Map<Catalogue.Parameter, EditText> fields = new LinkedHashMap<>();
        final Map<Catalogue.Parameter, TextView> errors = new LinkedHashMap<>();
        final String[] chosenApp = {null};
        final Upload.Picked[] chosenFile = {null};
        final LevelSlider[] slider = {null};
        final ScreenPicker[] picker = {null};
        boolean sendsFile = false;
        for (Catalogue.Parameter param : def.parameters) if ("file".equals(param.type)) sendsFile = true;
        EditText first = null;

        for (Catalogue.Parameter param : def.parameters) {
            // DROP : le nom vient du fichier choisi, il ne se tape pas
            if (sendsFile && !"file".equals(param.type)) continue;
            // Les écrans ont leur propre légende (SCREENS) sous les hexagones
            if (!ScreenChoice.TYPE.equals(param.type)) {
                box.addView(Ui.text(activity, param.label + (param.required ? "" : " (optional)"), 14, Ui.BRUME), Ui.margins(Ui.fill(), activity, 16, 4));
            }
            if (ScreenChoice.TYPE.equals(param.type)) {
                picker[0] = new ScreenPicker(activity, Ui.pixel(activity));
                final Catalogue.Parameter screensParam = param;
                ScreenChoice.attach(activity, agent, picker[0], () -> {
                    TextView error = errors.get(screensParam);
                    error.setText("At least one screen.");
                    error.setVisibility(View.VISIBLE);
                });
                box.addView(picker[0], Ui.margins(Ui.fill(), activity, 16, 0));
            } else if ("app".equals(param.type)) {
                box.addView(appPicker(agent, chosenApp));
            } else if ("percent".equals(param.type)) {
                slider[0] = new LevelSlider(activity, Ui.pixel(activity), Ui.mono(activity));
                box.addView(slider[0], Ui.fill());
                readVolume(agent, slider[0]);
            } else if ("file".equals(param.type)) {
                final TextView row = Ui.mono(activity, "tap to choose a file (up to 25 MB)", 15, Ui.BRUME);
                row.setBackgroundColor(Ui.ACIER);
                row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 12), Ui.dp(activity, 12), Ui.dp(activity, 12));
                row.setOnClickListener(v -> activity.pickFile(file -> {
                    chosenFile[0] = file;
                    row.setText(file.describe());
                    row.setTextColor(Ui.CRAIE);
                }));
                box.addView(row, Ui.fill());
            } else {
                EditText field = Ui.field(activity, param.placeholder, param.max);
                if ("host".equals(param.type)) {
                    field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    field.setTypeface(Ui.text(activity));
                } else if ("command".equals(param.name)) {
                    field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    field.setTypeface(Ui.mono(activity));
                    field.setMinLines(2);
                } else {
                    field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                    field.setTypeface(Ui.text(activity));
                    field.setMinLines(3);
                    field.setGravity(Gravity.TOP);
                }
                box.addView(field, Ui.fill());
                fields.put(param, field);
                if (first == null) first = field;
            }
            if (!param.hint.isEmpty()) box.addView(Ui.text(activity, param.hint, 14, Ui.BRUME), Ui.margins(Ui.fill(), activity, 4, 0));
            TextView error = Ui.text(activity, "", 14, Ui.ALERTE_TEXTE);
            error.setVisibility(View.GONE);
            box.addView(error, Ui.margins(Ui.fill(), activity, 4, 0));
            errors.put(param, error);
        }

        TextView send = Ui.button(activity, def.confirm ? def.label : "Send", def.confirm ? Ui.Kind.DANGER : Ui.Kind.PRIMARY);
        TextView cancel = Ui.button(activity, "Cancel", Ui.Kind.LINK);
        cancel.setOnClickListener(v -> close());
        box.addView(actions(send, cancel), Ui.margins(Ui.fill(), activity, 20, 0));

        final boolean file = sendsFile;
        send.setOnClickListener(v -> {
            if (file) {
                Catalogue.Parameter param = null;
                for (Catalogue.Parameter p : def.parameters) if ("file".equals(p.type)) param = p;
                if (chosenFile[0] == null) {
                    errors.get(param).setText("Choose a file.");
                    errors.get(param).setVisibility(View.VISIBLE);
                    return;
                }
                runFile(agent, def, chosenFile[0]);
                return;
            }
            JSONObject params = new JSONObject();
            boolean valid = true;
            for (Catalogue.Parameter param : def.parameters) {
                String value;
                if ("app".equals(param.type)) value = chosenApp[0] == null ? "" : chosenApp[0];
                else if ("percent".equals(param.type)) value = String.valueOf(slider[0].level());
                else if (ScreenChoice.TYPE.equals(param.type)) value = ScreenChoice.value(picker[0]);
                else value = fields.get(param).getText().toString().trim();
                TextView error = errors.get(param);
                if (param.required && value.isEmpty()) {
                    error.setText("app".equals(param.type) ? "Choose an application." : "Required.");
                    error.setVisibility(View.VISIBLE);
                    valid = false;
                    continue;
                }
                error.setVisibility(View.GONE);
                // Un paramètre facultatif vide n'est pas envoyé (ping sans hôte = test de l'agent).
                if (!value.isEmpty()) put(params, param.name, value);
            }
            if (valid) run(agent, def, params);
        });

        if (first != null) {
            final EditText focus = first;
            focus.requestFocus();
        }
    }

    /** Les applications déclarées par l'agent : une seule sélectionnable, inversée. */
    private View appPicker(Agent agent, final String[] chosen) {
        final LinearLayout list = Ui.column(activity);
        if (agent.apps.isEmpty()) {
            list.addView(Ui.text(activity, "No application is configured on this PC. Add them in the agent's local configuration file.", 15, Ui.ALERTE_TEXTE));
            return list;
        }
        for (final Agent.App app : agent.apps) {
            final LinearLayout row = Ui.row(activity);
            row.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 10), Ui.dp(activity, 10), Ui.dp(activity, 10));
            row.setBackground(CoinDrawable.pressable(Ui.ACIER, Ui.CRAIE, Ui.dp(activity, 3)));
            final ImageView icon = Pixels.icon(activity, "provisoires/apps", 20);
            row.addView(icon);
            final TextView name = Ui.text(activity, app.name, 16, Ui.CRAIE);
            LinearLayout.LayoutParams params = Ui.weight(1);
            params.leftMargin = Ui.dp(activity, 12);
            row.addView(name, params);
            row.setClickable(true);
            row.setOnClickListener(v -> {
                chosen[0] = app.id;
                for (int i = 0; i < list.getChildCount(); i++) {
                    LinearLayout other = (LinearLayout) list.getChildAt(i);
                    boolean on = other == row;
                    other.setSelected(on);
                    ((ImageView) other.getChildAt(0)).setColorFilter(on ? Pixels.ON_LIGHT : null);
                    ((TextView) other.getChildAt(1)).setTextColor(on ? Ui.NOIR : Ui.CRAIE);
                }
            });
            list.addView(row, Ui.margins(Ui.fill(), activity, 0, 4));
        }
        return list;
    }

    // --- Envoi et suivi -------------------------------------------------------------

    /** Ce qu'affiche un suivi en cours. */
    private final class Run {
        final int owner = generation;
        final Agent agent;
        final Catalogue.Command def;
        final JSONObject params;
        final UplinkView uplink;
        final TextView status;
        final LinearLayout result;
        final long started = SystemClock.elapsedRealtime();
        String requestId;
        String lastStatus = "";
        long deadline;

        Run(Agent agent, Catalogue.Command def, JSONObject params, boolean live, String commandLine) {
            this.agent = agent;
            this.def = def;
            this.params = params;
            LinearLayout box = body;
            if (live) {
                uplink = new UplinkView(activity, Ui.text(activity));
                uplink.setAgent(agent == null ? "PC" : agent.name, agent != null && !agent.isOnline());
                box.addView(uplink, Ui.margins(Ui.fill(), activity, 0, 10));
            } else {
                uplink = null;
            }
            Terminal terminal = new Terminal(activity, Ui.mono(activity));
            terminal.print(commandLine, Ui.CRAIE);
            status = terminal.print("  sending…", Ui.BRUME);
            box.addView(terminal, Ui.fill());
            result = Ui.column(activity);
            box.addView(result, Ui.margins(Ui.fill(), activity, 14, 0));
        }

        boolean stale() {
            return owner != generation;
        }
    }

    void run(final Agent agent, final Catalogue.Command def, final JSONObject params) {
        open(def.icon, def.label);
        final Run run = new Run(agent, def, params, true, "> " + def.id + describe(params) + "  @" + agent.name);
        run.uplink.post(run.uplink::sent);
        Sfx.send(activity);

        JSONObject request = new JSONObject();
        put(request, "agent_id", agent.id);
        put(request, "cmd_id", def.id);
        put(request, "parameters", params);
        Session.api().post(activity, "/api/v1/commands", request, posted(run, def));
    }

    /** DROP depuis le volet : le fichier part avec sa progression, puis on suit la commande. */
    void runFile(final Agent agent, final Catalogue.Command def, final Upload.Picked file) {
        open(def.icon, def.label);
        final Run run = new Run(agent, def, new JSONObject(), true, "> " + def.id + " --name " + file.name + "  @" + agent.name);
        run.uplink.post(run.uplink::sent);
        Sfx.send(activity);
        run.status.setText("  uploading 0 / " + Format.bytes(file.size));
        Upload.send(activity, agent.id, def.id, file, (done, total) -> {
            if (run.stale()) return;
            long ofFile = file.size > 0 ? Math.min(file.size, done * file.size / Math.max(1, total)) : done;
            run.status.setText("  uploading " + Format.bytes(ofFile) + " / " + Format.bytes(file.size));
        }, posted(run, def));
    }

    /** La réponse au POST d'une commande : on la suit, ou on dit pourquoi elle est refusée. */
    private Api.Callback posted(final Run run, final Catalogue.Command def) {
        return new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                if (run.stale()) return;
                Command command = new Command(json);
                run.requestId = command.requestId;
                run.deadline = SystemClock.elapsedRealtime() + def.timeout + GRACE;
                follow(run, command);
            }

            @Override
            public void failed(ApiException error) {
                if (run.stale() || activity.handleRevoked(error)) return;
                // Refusée par le serveur (PC hors ligne, commande non acceptée…) : la réponse
                // revient du serveur seulement. Réseau coupé : rien n'est revenu du tout.
                Sfx.failure(activity);
                if (error.http > 0) run.uplink.finished(true, true);
                run.status.setText("  refused · " + error.code);
                run.status.setTextColor(Ui.ALERTE_TEXTE);
                problem(run, error.getMessage());
                finishActions(run, null);
            }
        };
    }

    /** VOLUME : place le repère sur le niveau actuel du PC, et le curseur avec. */
    private void readVolume(Agent agent, final LevelSlider slider) {
        if (!agent.commands.contains("volume_get")) return;
        com.nexus.mobile.data.Runner.run(activity, agent.id, "volume_get", null, (command, error) -> {
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) return;
            int now = ((JSONObject) command.result).optInt("volume", -1);
            slider.setCurrent(now);
            if (now >= 0) slider.setLevel(now);
        });
    }

    /** Ouvre une commande déjà envoyée (depuis les logs) et la suit si elle n'est pas finie. */
    void show(final Command command) {
        Catalogue catalogue = Session.catalogue();
        Catalogue.Command def = catalogue == null ? null : catalogue.commands.get(command.cmdId);
        String icon = def == null ? "info_circled" : def.icon;
        String label = def == null ? command.cmdId : def.label;
        boolean sliding = !Pixels.calm(activity) && (overlay == null || overlay.getVisibility() != View.VISIBLE);
        open(icon, label);
        final Run run = new Run(Session.agent(command.agentId), def, command.parameters, false,
                "> " + command.cmdId + describe(command.parameters) + "  @" + Session.agentName(command.agentId));
        run.requestId = command.requestId;
        run.deadline = SystemClock.elapsedRealtime() + (def == null ? 10_000 : def.timeout) + GRACE;
        // Déjà finie : le résultat est là, sans le redemander. Il se construit une fois le volet
        // monté : une longue liste (port scan) prendrait sinon le temps de l'animation.
        if (command.isFinished()) {
            if (sliding) handler.postDelayed(() -> {
                if (!run.stale()) follow(run, command);
            }, SLIDE_MS + 20);
            else follow(run, command);
            return;
        }
        run.status.setText("  loading " + shortId(command.requestId) + "…");
        poll(run);
    }

    private void poll(final Run run) {
        Session.api().get(activity, "/api/v1/commands/" + run.requestId, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                if (!run.stale()) follow(run, new Command(json));
            }

            @Override
            public void failed(ApiException error) {
                if (run.stale() || activity.handleRevoked(error)) return;
                if (SystemClock.elapsedRealtime() > run.deadline || "COMMAND_NOT_FOUND".equals(error.code)) {
                    run.status.setText("  lost · " + error.code);
                    run.status.setTextColor(Ui.ALERTE_TEXTE);
                    problem(run, error.getMessage());
                    finishActions(run, null);
                    return;
                }
                run.status.setText("  connection lost, retrying… (" + error.code + ")");
                handler.postDelayed(() -> poll(run), POLL * 2);
            }
        });
    }

    private void follow(final Run run, Command command) {
        boolean live = run.uplink != null;
        if (!command.status.equals(run.lastStatus)) {
            if ("running".equals(command.status) && live) run.uplink.running();
            run.lastStatus = command.status;
        }
        if (!command.isFinished()) {
            long elapsed = live ? SystemClock.elapsedRealtime() - run.started : System.currentTimeMillis() - command.createdAt;
            run.status.setText(String.format(Locale.ROOT, "  %s · %s · %.1f s", shortId(command.requestId), command.status, Math.max(0, elapsed) / 1000f));
            if (SystemClock.elapsedRealtime() > run.deadline) {
                run.status.setText("  no final answer yet · " + command.status);
                problem(run, "The server has not concluded yet. Check Logs in a moment.");
                finishActions(run, null);
                return;
            }
            handler.postDelayed(() -> poll(run), POLL);
            return;
        }

        if (live) {
            run.uplink.finished(command.isFailed(), command.endedOnServer());
            if (command.isFailed()) Sfx.failure(activity);
            else Sfx.success(activity);
        }
        // PROFILER, NETWORK SCAN : le volet a servi d'attente, leur écran s'ouvre déjà rempli
        if (live && !command.isFailed() && run.agent != null && Screens.has(command.cmdId)) {
            close();
            Screens.open(activity, run.agent, command);
            activity.onCommandFinished(command);
            return;
        }
        headTitle.glitch();
        String took = command.took() > 0 ? " · " + Format.duration(command.took()) : "";
        if (command.isFailed()) {
            run.status.setText("  FAILED · " + command.errorCode + took);
            run.status.setTextColor(Ui.ALERTE_TEXTE);
            problem(run, command.errorMessage);
            finishActions(run, null);
        } else {
            run.status.setText("  done" + took + (live ? "" : " · " + Format.clock(command.finishedAt)));
            run.status.setTextColor(Ui.CRAIE);
            ResultView.Built built = ResultView.build(activity, command.result, command.resultExpired);
            run.result.addView(built.view, Ui.fill());
            View picture = built.view.findViewWithTag(ResultView.PICTURE);
            if (picture != null) {
                // Toucher la capture l'ouvre en plein écran
                final Bitmap image = built.image;
                final String mime = built.mime;
                picture.setOnClickListener(v -> activity.showImage(image, mime));
            }
            finishActions(run, built);
        }
        activity.onCommandFinished(command);
    }

    private void problem(Run run, String message) {
        if (message == null || message.isEmpty()) return;
        run.result.addView(Ui.text(activity, message, 15, Ui.ALERTE_TEXTE), Ui.fill());
    }

    private void finishActions(final Run run, final ResultView.Built built) {
        LinearLayout row = Ui.row(activity);
        if (built != null && built.image != null) {
            TextView save = Ui.button(activity, "Save image", Ui.Kind.LINK);
            save.setOnClickListener(v -> Gallery.save(activity, built.image, built.mime));
            row.addView(save, Ui.wrap());
        }
        TextView close = Ui.button(activity, "Close", Ui.Kind.LINK);
        close.setOnClickListener(v -> close());
        LinearLayout.LayoutParams params = Ui.wrap();
        params.leftMargin = row.getChildCount() > 0 ? Ui.dp(activity, 20) : 0;
        row.addView(close, params);
        run.result.addView(row, Ui.margins(Ui.fill(), activity, 18, 0));
    }

    // --- Petits outils ---------------------------------------------------------------

    /** « --host 1.1.1.1 », tronqué si c'est un long message. */
    private static String describe(JSONObject params) {
        StringBuilder text = new StringBuilder();
        for (Iterator<String> it = params.keys(); it.hasNext(); ) {
            String key = it.next();
            String value = params.optString(key);
            if (value.length() > 40) value = value.substring(0, 39) + "…";
            text.append(" --").append(key).append(' ').append(value.contains(" ") ? "\"" + value + "\"" : value);
        }
        return text.toString();
    }

    private static String shortId(String requestId) {
        return requestId == null ? "?" : requestId.length() > 8 ? requestId.substring(0, 8) : requestId;
    }

    private static void put(JSONObject json, String key, Object value) {
        try {
            json.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
