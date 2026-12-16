package com.nexus.mobile.ui;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.BigIconView;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.WheelView;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mode simple : une seule commande à l'écran, son icône en très grand. On la choisit avec
 * la roue (appui long, ou bouton en bas) ou en glissant, on saisit son paramètre s'il en a
 * un, puis on touche l'icône pour l'envoyer : l'écran clignote, l'icône bat pendant
 * l'attente, puis le résultat s'affiche en une ou deux lignes.
 *
 * Seules les commandes que ce PC accepte sont proposées, et chaque application déclarée
 * par l'agent devient sa propre commande : aucun menu, aucune liste.
 */
public class SimpleActivity extends NexusActivity {

    private static final long REFRESH = 4000;
    private static final long POLL = 400;
    private static final long ARMED = 3000;
    private static final long GRACE = 15_000;
    /** Appui maintenu avant que la roue s'ouvre. */
    private static final long HOLD = 200;
    /** Favoris sur le premier anneau de la roue. */
    private static final int FAVOURITES = 4;

    /** Le PC affiché, gardé quand on change d'écran. */
    private static String lastAgentId;

    /** Une commande prête à envoyer, paramètres compris pour les applications. */
    private static final class Card {
        final Catalogue.Command def;
        final String icon;
        final String label;
        final String category;
        final String categoryIcon;
        final JSONObject preset;
        final String key;

        Card(Catalogue.Command def, String icon, String label, Catalogue.Category category, JSONObject preset, String key) {
            this.def = def;
            this.icon = icon;
            this.label = label;
            this.category = category.label;
            this.categoryIcon = category.icon;
            this.preset = preset;
            this.key = key;
        }

        /** Le paramètre à saisir sur l'écran (obligatoire ou non), ou null. */
        Catalogue.Parameter input() {
            for (Catalogue.Parameter p : def.parameters) if (!preset.has(p.name)) return p;
            return null;
        }
    }

    private enum State { IDLE, ARMED, RUNNING, RESULT }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Handler blink = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refreshAgents;
    private final List<Card> cards = new ArrayList<>();
    private List<Agent> agents = new ArrayList<>();
    private Agent agent;
    private int index;
    private State state = State.IDLE;
    private int run;
    private boolean resumed;
    private Command lastCommand;
    private int outputColor = Ui.BRUME;

    private FrameLayout stage;
    private GlitchTextView pcName;
    private TextView pcStatus;
    private TextView category;
    private BigIconView icon;
    private ImageView capture;
    private GlitchTextView label;
    private TextView output;
    private TextView details;
    private TextView counter;
    private TextView hint;
    private View center;
    private EditText input;
    private WheelView wheel;
    /** Le geste en cours a ouvert la roue (appui long) : ses mouvements vont à la roue. */
    private boolean wheelDrag;
    /** Ce qui a été tapé pour chaque commande, gardé quand on change de commande. */
    private final Map<String, String> drafts = new HashMap<>();
    private final List<View> chrome = new ArrayList<>();

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (!Session.open(this) || Session.catalogue() == null) {
            startActivity(new Intent(this, BootActivity.class));
            finish();
            return;
        }

        stage = new FrameLayout(this);
        stage.setBackgroundColor(Ui.NOIR);
        LinearLayout column = Ui.column(this);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        stage.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // En haut : le PC visé, qu'on change avec les flèches ou en touchant son nom
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 4));
        top.setBackgroundColor(Ui.NOIR); // reste noir quand l'écran clignote
        top.addView(iconButton("arrow", 90, "Previous PC", v -> switchAgent(-1)));
        LinearLayout who = Ui.column(this);
        who.setGravity(Gravity.CENTER_HORIZONTAL);
        pcName = new GlitchTextView(this);
        pcName.setTypeface(Ui.pixel(this));
        pcName.setTextSize(30);
        pcName.setTextColor(Ui.CRAIE);
        pcName.setSingleLine(true);
        pcName.setEllipsize(TextUtils.TruncateAt.END);
        pcName.setIncludeFontPadding(false);
        pcName.setIdle(false);
        who.addView(pcName, Ui.wrap());
        pcStatus = Ui.text(this, "", 14, Ui.BRUME);
        who.addView(pcStatus, Ui.wrap());
        who.setOnClickListener(v -> switchAgent(1));
        top.addView(who, Ui.weight(1));
        top.addView(iconButton("arrow", -90, "Next PC", v -> switchAgent(1)));
        top.addView(iconButton("logs", 0, "Advanced display", v -> toAdvanced()));
        column.addView(top, Ui.fill());
        chrome.add(pcName);

        category = Ui.title(this, "", 22, Ui.BRUME);
        category.setGravity(Gravity.CENTER);
        column.addView(category, Ui.margins(Ui.fill(), this, 22, 0));

        FrameLayout center = new FrameLayout(this);
        this.center = center;
        icon = new BigIconView(this);
        center.addView(icon, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        capture = new ImageView(this);
        capture.setAdjustViewBounds(true);
        capture.setScaleType(ImageView.ScaleType.FIT_CENTER);
        capture.setVisibility(View.GONE);
        int side = Ui.dp(this, 20);
        FrameLayout.LayoutParams captureParams = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        captureParams.leftMargin = side;
        captureParams.rightMargin = side;
        center.addView(capture, captureParams);
        column.addView(center, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        label = new GlitchTextView(this);
        label.setTypeface(Ui.pixel(this));
        label.setTextSize(52);
        label.setTextColor(Ui.CRAIE);
        label.setGravity(Gravity.CENTER);
        label.setIncludeFontPadding(false);
        label.setMaxLines(2);
        label.setPadding(side, 0, side, 0);
        column.addView(label, Ui.fill());

        // Le paramètre se saisit ici, puis on touche l'icône pour envoyer
        input = Ui.field(this, "", 0);
        input.setTypeface(Ui.mono(this));
        input.setTextSize(19);
        input.setGravity(Gravity.CENTER);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setOnEditorActionListener((v, action, event) -> {
            hideKeyboard();
            tap();
            return true;
        });
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence t, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable text) {
                if (!cards.isEmpty() && index < cards.size()) drafts.put(cards.get(index).key, text.toString());
            }
        });
        input.setVisibility(View.GONE);
        LinearLayout.LayoutParams inputParams = Ui.margins(Ui.fill(), this, 12, 0);
        inputParams.leftMargin = side;
        inputParams.rightMargin = side;
        column.addView(input, inputParams);

        output = Ui.mono(this, "", 17, Ui.BRUME);
        output.setGravity(Gravity.CENTER);
        output.setMinLines(2);
        output.setMaxLines(3);
        output.setPadding(side, Ui.dp(this, 10), side, 0);
        column.addView(output, Ui.fill());

        details = Ui.button(this, "Details", Ui.Kind.LINK);
        details.setVisibility(View.INVISIBLE);
        details.setOnClickListener(v -> {
            if (lastCommand != null) sheet().show(lastCommand);
        });
        column.addView(details, Ui.wrap());

        LinearLayout bottom = Ui.row(this);
        bottom.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), side, Ui.dp(this, 10));
        View wheelButton = iconButton("wheel", 0, "Command wheel", v -> openWheel(false, stage.getWidth() / 2f, stage.getHeight() / 2f));
        bottom.addView(wheelButton);
        hint = Ui.mono(this, "hold: wheel · tap the icon", 13, Ui.BRUME);
        LinearLayout.LayoutParams hintParams = Ui.weight(1);
        hintParams.leftMargin = Ui.dp(this, 8);
        bottom.addView(hint, hintParams);
        counter = Ui.mono(this, "", 13, Ui.BRUME);
        bottom.addView(counter, Ui.wrap());
        column.addView(bottom, Ui.fill());

        // Toucher et glisser n'importe où (sauf sur les boutons du haut)
        final GestureDetector gestures = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                // Seule l'icône (et son nom) envoie : toucher ailleurs ferme juste le clavier
                if (e.getY() >= center.getTop() && e.getY() <= label.getBottom()) {
                    hideKeyboard();
                    tap();
                } else {
                    hideKeyboard();
                }
                return true;
            }



            @Override
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a == null || Math.abs(vx) < Math.abs(vy) * 1.2f) return false;
                move(vx < 0 ? 1 : -1);
                return true;
            }
        });
        gestures.setIsLongpressEnabled(false);
        final int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        final MotionEvent[] down = {null};
        // Maintenir 0,2 s sans bouger ouvre la roue sous le doigt ; bouger avant, c'est glisser
        final Runnable hold = () -> {
            if (down[0] != null && openWheel(true, down[0].getX(), down[0].getY())) {
                MotionEvent cancel = MotionEvent.obtain(down[0]);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                gestures.onTouchEvent(cancel);
                cancel.recycle();
            }
        };
        stage.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (down[0] != null) down[0].recycle();
                    down[0] = MotionEvent.obtain(event);
                    handler.postDelayed(hold, HOLD);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!wheelDrag && down[0] != null && Math.hypot(event.getX() - down[0].getX(), event.getY() - down[0].getY()) > slop) {
                        handler.removeCallbacks(hold);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(hold);
                    break;
                default:
                    break;
            }
            if (wheelDrag) {
                wheel.track(event);
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) wheelDrag = false;
                return true;
            }
            return gestures.onTouchEvent(event);
        });
        stage.setClickable(true);
        stage.setContentDescription("Tap to run, swipe to change command");

        wheel = new WheelView(this, Ui.pixel(this), Ui.text(this));
        wheel.setListener(new WheelView.Listener() {
            @Override
            public void onPick(int picked) {
                wheelDrag = false;
                if (picked == index && state != State.RESULT) return;
                index = picked;
                show(true);
            }

            @Override
            public void onClose() {
                wheelDrag = false;
            }
        });
        stage.addView(wheel, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setPage(stage);
        agents = Session.agents();
        pickAgent(lastAgentId);
    }

    private View iconButton(String name, float rotation, String description, View.OnClickListener listener) {
        FrameLayout box = new FrameLayout(this);
        ImageView image = Pixels.icon(this, name, 24);
        image.setRotation(rotation);
        box.addView(image, new FrameLayout.LayoutParams(image.getLayoutParams().width, image.getLayoutParams().height, Gravity.CENTER));
        box.setBackground(CoinDrawable.pressable(0, Ui.ACIER, Ui.dp(this, 3)));
        box.setContentDescription(description);
        box.setOnClickListener(listener);
        int size = Ui.dp(this, 48);
        box.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return box;
    }

    // --- Choix du PC et des commandes ------------------------------------------------------

    private void pickAgent(String id) {
        agent = null;
        for (Agent a : agents) if (a.id.equals(id)) agent = a;
        if (agent == null && !agents.isEmpty()) agent = agents.get(0);
        lastAgentId = agent == null ? null : agent.id;
        index = 0;
        buildCards();
        show(true);
    }

    private void switchAgent(int step) {
        if (state == State.RUNNING || agents.size() < 2 || agent == null) return;
        int at = 0;
        for (int i = 0; i < agents.size(); i++) if (agents.get(i).id.equals(agent.id)) at = i;
        pickAgent(agents.get((at + step + agents.size()) % agents.size()).id);
        pcName.glitch();
        // Nouveau PC à l'écran : sa fiche profil
        Profiler.show(this, root, agent);
    }

    /** Les commandes utilisables sur ce PC, dans l'ordre du catalogue. */
    private void buildCards() {
        String keep = cards.isEmpty() || index >= cards.size() ? null : cards.get(index).key;
        cards.clear();
        if (agent == null) return;
        Catalogue catalogue = Session.catalogue();
        for (Catalogue.Category cat : catalogue.categories) {
            for (Catalogue.Command def : catalogue.in(cat.id)) {
                if (def.planned || !agent.commands.contains(def.id)) continue;
                if ("launch_app".equals(def.id)) {
                    for (Agent.App app : agent.apps) {
                        JSONObject preset = new JSONObject();
                        put(preset, "app_id", app.id);
                        cards.add(new Card(def, def.icon, app.name, cat, preset, "app:" + app.id));
                    }
                } else {
                    cards.add(new Card(def, def.icon, def.label, cat, new JSONObject(), def.id));
                }
            }
        }
        index = 0;
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).key.equals(keep)) index = i;
    }

    private void move(int step) {
        if (state == State.RUNNING || cards.size() < 2) return;
        index = (index + step + cards.size()) % cards.size();
        state = State.IDLE;
        show(true);
        if (!Pixels.calm(this)) {
            icon.setTranslationX(step * Ui.dp(this, 36));
            icon.animate().translationX(0).setDuration(140).start();
        }
    }

    /** Affiche le PC et la commande courante, sans résultat. */
    private void show(boolean glitch) {
        blink.removeCallbacksAndMessages(null);
        run++;
        state = State.IDLE;
        lastCommand = null;
        icon.setTone(BigIconView.WHITE);
        icon.setAlpha(1f);
        paint(false);
        capture.setVisibility(View.GONE);
        icon.setVisibility(View.VISIBLE);
        details.setVisibility(View.INVISIBLE);
        outputColor = Ui.BRUME;
        output.setTextColor(outputColor);

        if (agent == null) {
            pcName.setText("NO PC");
            pcStatus.setText("Pair an agent from the dashboard");
            pcStatus.setTextColor(Ui.BRUME);
            stageEmpty("computer", "Nothing to control", "");
            return;
        }
        pcName.setText(agent.name);
        boolean online = agent.isOnline();
        pcStatus.setText(!online ? "offline · seen " + Format.ago(agent.lastSeen)
                : agent.latencyMs >= 0 ? "online · " + Format.latency(agent.latencyMs) + " ms" : "online");
        pcStatus.setTextColor(online ? Ui.BRUME : Ui.ALERTE_TEXTE);

        if (!online) {
            stageEmpty("computer_off_red", "Offline", "commands come back when\nthe agent reconnects");
            return;
        }
        if (cards.isEmpty()) {
            stageEmpty("warning", "No command", "this PC accepts none of\nthe catalogue commands");
            return;
        }
        Card card = cards.get(index);
        category.setText(card.category.toUpperCase(Locale.ROOT));
        icon.setIcon(card.icon);
        label.setText(card.label);
        Catalogue.Parameter param = card.input();
        if (param != null) {
            String draft = drafts.get(card.key);
            if (!input.getText().toString().equals(draft == null ? "" : draft)) input.setText(draft == null ? "" : draft);
            input.setHint(param.placeholder.isEmpty() ? param.label : param.placeholder);
            input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(param.max > 0 ? param.max : 2000)});
            boolean host = "host".equals(param.type);
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    | (host ? InputType.TYPE_TEXT_VARIATION_URI : InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));
            input.setTypeface(Ui.mono(this));
            input.setVisibility(View.VISIBLE);
        } else {
            input.setVisibility(View.GONE);
        }
        String what = param == null ? "" : param.label.toLowerCase(Locale.ROOT) + (param.required ? "" : " (optional)") + ", then tap the icon";
        output.setText(card.def.confirm ? (param == null ? "tap twice" : what + " twice") : what);
        counter.setText(String.format(Locale.ROOT, "%02d/%02d", index + 1, cards.size()));
        hint.setVisibility(View.VISIBLE);
        if (glitch) {
            icon.glitch();
            label.glitch();
        }
    }

    private void stageEmpty(String iconName, String title, String text) {
        category.setText("");
        input.setVisibility(View.GONE);
        icon.setIcon(iconName);
        label.setText(title);
        output.setText(text);
        counter.setText("");
        hint.setVisibility(View.INVISIBLE);
        icon.glitch();
    }

    // --- Envoi ------------------------------------------------------------------------------

    private void tap() {
        if (agent == null || !agent.isOnline() || cards.isEmpty()) {
            icon.glitch();
            return;
        }
        if (state == State.RUNNING) return;
        final Card card = cards.get(index);
        JSONObject params = new JSONObject();
        for (java.util.Iterator<String> it = card.preset.keys(); it.hasNext(); ) {
            String key = it.next();
            put(params, key, card.preset.opt(key));
        }
        Catalogue.Parameter param = card.input();
        if (param != null) {
            String value = input.getText().toString().trim();
            if (value.isEmpty() && param.required) {
                // Rien de tapé : le champ clignote et prend le focus
                input.requestFocus();
                InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (keyboard != null) keyboard.showSoftInput(input, 0);
                outputColor = Ui.ALERTE_TEXTE;
                output.setTextColor(outputColor);
                output.setText("type " + param.label.toLowerCase(Locale.ROOT) + " first");
                icon.glitch();
                return;
            }
            if (!value.isEmpty()) put(params, param.name, value);
        }
        if (Screens.open(this, agent, card.def.id)) {
            Prefs.used(this, card.key);
            return;
        }
        if (card.def.confirm && state != State.ARMED) {
            arm(card);
            return;
        }
        send(card, params);
    }

    /** Action dangereuse : un premier toucher arme (rouge), un second dans les 3 s envoie. */
    private void arm(final Card card) {
        state = State.ARMED;
        final int mine = ++run;
        icon.setTone(BigIconView.RED);
        label.setTextColor(Ui.ALERTE);
        final long until = SystemClock.uptimeMillis() + ARMED;
        blink.post(new Runnable() {
            @Override
            public void run() {
                if (mine != run) return;
                long left = until - SystemClock.uptimeMillis();
                if (left <= 0) {
                    show(false);
                    return;
                }
        outputColor = Ui.ALERTE_TEXTE;
        output.setTextColor(outputColor);
                output.setText("tap again to " + card.label.toLowerCase(Locale.ROOT) + "\n" + (left / 1000 + 1));
                blink.postDelayed(this, 100);
            }
        });
        icon.glitch();
    }

    private void send(final Card card, JSONObject params) {
        Prefs.used(this, card.key);
        Sfx.send(this);
        state = State.RUNNING;
        final int mine = ++run;
        blink.removeCallbacksAndMessages(null);
        icon.setTone(BigIconView.WHITE);
        label.setTextColor(Ui.CRAIE);
        capture.setVisibility(View.GONE);
        icon.setVisibility(View.VISIBLE);
        details.setVisibility(View.INVISIBLE);
        outputColor = Ui.BRUME;
        output.setTextColor(outputColor);
        output.setText("> sending");
        hint.setVisibility(View.INVISIBLE);
        flash(3, mine, () -> pulse(mine));

        final long started = SystemClock.elapsedRealtime();
        JSONObject body = new JSONObject();
        put(body, "agent_id", agent.id);
        put(body, "cmd_id", card.def.id);
        put(body, "parameters", params);
        Session.api().post(this, "/api/v1/commands", body, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                if (mine != run) return;
                poll(new Command(json).requestId, card, mine, started, started + card.def.timeout + GRACE);
            }

            @Override
            public void failed(ApiException error) {
                if (mine != run || handleRevoked(error)) return;
                showFailure(mine, error.code, error.getMessage(), null);
            }
        });
    }

    private void poll(final String requestId, final Card card, final int mine, final long started, final long deadline) {
        Session.api().get(this, "/api/v1/commands/" + requestId, new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                if (mine != run) return;
                Command command = new Command(json);
                if (command.isFinished()) {
                    if (command.isFailed()) showFailure(mine, command.errorCode, command.errorMessage, command);
                    else succeeded(mine, command);
                    return;
                }
                if (SystemClock.elapsedRealtime() > deadline) {
                    lastCommand = command;
                    showFailure(mine, "NO_ANSWER", "No final answer yet. See Logs later.", command);
                    return;
                }
                output.setText(String.format(Locale.ROOT, "> %s %.1f s", command.status, (SystemClock.elapsedRealtime() - started) / 1000f));
                handler.postDelayed(() -> poll(requestId, card, mine, started, deadline), POLL);
            }

            @Override
            public void failed(ApiException error) {
                if (mine != run || handleRevoked(error)) return;
                if (SystemClock.elapsedRealtime() > deadline) {
                    showFailure(mine, error.code, error.getMessage(), null);
                    return;
                }
                output.setText("> connection lost, retrying");
                handler.postDelayed(() -> poll(requestId, card, mine, started, deadline), POLL * 2);
            }
        });
    }

    private void succeeded(int mine, Command command) {
        Sfx.success(this);
        blink.removeCallbacksAndMessages(null);
        state = State.RESULT;
        lastCommand = command;
        paint(false);
        icon.setTone(BigIconView.WHITE);
        icon.setAlpha(1f);
        ResultView.Built built = ResultView.build(this, command.result, command.resultExpired);
        Bitmap image = built.image;
        if (image != null) {
            capture.setImageBitmap(image);
            capture.setVisibility(View.VISIBLE);
            icon.setVisibility(View.INVISIBLE);
        }
        outputColor = Ui.CRAIE;
        output.setTextColor(outputColor);
        output.setText(Summary.of(command.result, command.resultExpired) + (command.took() > 0 ? "\n" + Format.duration(command.took()) : ""));
        details.setVisibility(View.VISIBLE);
        hint.setVisibility(View.VISIBLE);
        flash(1, mine, null);
        label.glitch();
        handler.postDelayed(this::refreshAgents, 300);
    }

    private void showFailure(int mine, String code, String message, Command command) {
        Sfx.failure(this);
        blink.removeCallbacksAndMessages(null);
        state = State.RESULT;
        lastCommand = command;
        paint(false);
        icon.setAlpha(1f);
        icon.setTone(BigIconView.RED);
        outputColor = Ui.ALERTE_TEXTE;
        output.setTextColor(outputColor);
        output.setText(code + (message == null ? "" : "\n" + message));
        details.setVisibility(command == null ? View.INVISIBLE : View.VISIBLE);
        hint.setVisibility(View.VISIBLE);
        icon.glitch();
        // L'icône rouge clignote deux fois
        final int[] left = {4};
        blink.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mine != run) return;
                icon.setVisibility(icon.getVisibility() == View.VISIBLE ? View.INVISIBLE : View.VISIBLE);
                if (--left[0] > 0) blink.postDelayed(this, 110);
                else icon.setVisibility(View.VISIBLE);
            }
        }, 120);
    }

    // --- Clignotements -------------------------------------------------------------------------

    /** Tout l'écran s'inverse, count fois, en marches franches. */
    private void flash(final int count, final int mine, final Runnable then) {
        if (Pixels.calm(this)) {
            if (then != null) then.run();
            return;
        }
        final int[] step = {0};
        blink.post(new Runnable() {
            @Override
            public void run() {
                if (mine != run) return;
                paint(step[0] % 2 == 0);
                step[0]++;
                if (step[0] < count * 2) blink.postDelayed(this, step[0] % 2 == 1 ? 70 : 60);
                else {
                    paint(false);
                    if (then != null) then.run();
                }
            }
        });
    }

    /** Pendant l'attente, l'icône bat comme un voyant. */
    private void pulse(final int mine) {
        if (Pixels.calm(this)) return;
        blink.post(new Runnable() {
            boolean dim;

            @Override
            public void run() {
                if (mine != run || state != State.RUNNING) {
                    icon.setAlpha(1f);
                    return;
                }
                dim = !dim;
                icon.setAlpha(dim ? 0.25f : 1f);
                blink.postDelayed(this, 260);
            }
        });
    }

    /** Écran normal (blanc sur noir) ou inversé (noir sur blanc). */
    private void paint(boolean inverted) {
        stage.setBackgroundColor(inverted ? Ui.CRAIE : Ui.NOIR);
        int main = inverted ? Ui.NOIR : Ui.CRAIE;
        int soft = inverted ? Ui.ENCRE_DOUCE : Ui.BRUME;
        if (icon.tone() != BigIconView.RED || inverted) icon.setTone(inverted ? BigIconView.BLACK : BigIconView.WHITE);
        label.setTextColor(main);
        category.setTextColor(soft);
        output.setTextColor(inverted ? Ui.NOIR : outputColor);
    }

    // --- Rafraîchissement --------------------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        resumed = true;
        refreshAgents();
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        blink.removeCallbacksAndMessages(null);
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void refreshAgents() {
        handler.removeCallbacks(refresh);
        Session.api().get(this, "/api/v1/agents", new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                agents = Agent.list(body);
                Session.setAgents(agents);
                Agent fresh = null;
                for (Agent a : agents) if (agent != null && a.id.equals(agent.id)) fresh = a;
                boolean changed = fresh == null || agent == null || fresh.isOnline() != agent.isOnline()
                        || !fresh.commands.equals(agent.commands) || fresh.apps.size() != agent.apps.size();
                if (fresh == null) {
                    pickAgent(null);
                } else {
                    agent = fresh;
                    // On ne touche pas à l'écran pendant un envoi ou un résultat affiché
                    if (changed && state == State.IDLE) {
                        buildCards();
                        show(true);
                    } else if (state == State.IDLE) {
                        show(false);
                    }
                }
                if (resumed) handler.postDelayed(refresh, REFRESH);
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                pcStatus.setText("server unreachable");
                pcStatus.setTextColor(Ui.ALERTE_TEXTE);
                if (resumed) handler.postDelayed(refresh, REFRESH);
            }
        });
    }

    /** Ouvre la roue. drag : le doigt est encore posé (appui long). */
    private boolean openWheel(boolean drag, float x, float y) {
        if (state == State.RUNNING || cards.isEmpty() || agent == null || !agent.isOnline()) return false;
        hideKeyboard();
        List<WheelView.Group> groups = new ArrayList<>();
        // Premier anneau : les 4 commandes les plus envoyées depuis ce téléphone
        for (String key : Prefs.favourites(this, FAVOURITES)) {
            for (int i = 0; i < cards.size(); i++) {
                Card card = cards.get(i);
                if (card.key.equals(key)) groups.add(WheelView.Group.favourite(new WheelView.Item(card.label, card.icon, i)));
            }
        }
        WheelView.Group open = null;
        String last = null;
        for (int i = 0; i < cards.size(); i++) {
            Card card = cards.get(i);
            if (!card.category.equals(last)) {
                open = new WheelView.Group(card.category, card.categoryIcon);
                groups.add(open);
                last = card.category;
            }
            open.items.add(new WheelView.Item(card.label, card.icon, i));
        }
        wheelDrag = drag;
        wheel.open(groups, index, x, y, drag);
        wheel.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
        return true;
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(stage.getWindowToken(), 0);
        input.clearFocus();
    }

    @Override
    public void onBackPressed() {
        if (Profiler.dismiss(root)) return;
        if (wheel != null && wheel.isOpen()) {
            wheel.close();
            return;
        }
        super.onBackPressed();
    }

    private void toAdvanced() {
        Session.setSimpleDisplay(this, false);
        startActivity(new Intent(this, HomeActivity.class));
        overridePendingTransition(0, 0);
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
