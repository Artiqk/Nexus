package com.nexus.mobile.ui;

import android.content.Intent;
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
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.BigIconView;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexCheck;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.LevelSlider;
import com.nexus.mobile.widget.SegmentBar;
import com.nexus.mobile.widget.HexMenuView;
import com.nexus.mobile.widget.ModeButton;
import com.nexus.mobile.widget.TabBar;
import com.nexus.mobile.widget.Pixels;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mode simple. On arrive sur le menu des commandes en hexagones, une page par catégorie
 * (glisser de côté, ou la barre d'onglets du bas) ; toucher une case la sélectionne et
 * ouvre sa page : son icône en très grand dans la case principale du fond. On saisit son
 * paramètre s'il en a un, puis on touche l'icône pour l'envoyer : l'écran clignote, et si
 * la réponse tarde plus de 0,4 s, le chargeur en hexagone prend la place de l'icône avec
 * le temps écoulé. Le geste retour d'Android ramène au menu, puis à la carte. Glisser
 * passe à la commande voisine. Le bouton SIMPLE / ADV passe à l'affichage avancé.
 *
 * Seules les commandes que ce PC accepte sont proposées, et chaque application déclarée
 * par l'agent devient sa propre commande.
 */
public class SimpleActivity extends NexusActivity {

    private static final long REFRESH = 4000;
    private static final long POLL = 400;
    private static final long ARMED = 3000;
    private static final long GRACE = 15_000;
    /** Au-delà, l'attente se voit : le chargeur remplace l'icône. */
    private static final long LOADER_AFTER = 400;
    private static final int SLASHES = 0xFF3A4046;

    public static final String EXTRA_ID = "agent_id";

    /** Une commande prête à envoyer, paramètres compris pour les applications. */
    private static final class Card {
        final Catalogue.Command def;
        final String icon;
        final String label;
        final String category;
        final String categoryId;
        final JSONObject preset;
        final String key;

        Card(Catalogue.Command def, String icon, String label, Catalogue.Category category, JSONObject preset, String key) {
            this.def = def;
            this.icon = icon;
            this.label = label;
            this.category = category.label;
            this.categoryId = category.id;
            this.preset = preset;
            this.key = key;
        }

        /** Le paramètre à saisir sur l'écran (obligatoire ou non), ou null. */
        Catalogue.Parameter input() {
            if (sendsFile()) return null; // nom et contenu viennent du fichier choisi
            for (Catalogue.Parameter p : def.parameters) if (!preset.has(p.name)) return p;
            return null;
        }

        /** DROP : un fichier du téléphone. */
        boolean sendsFile() {
            for (Catalogue.Parameter p : def.parameters) if ("file".equals(p.type)) return true;
            return false;
        }
    }

    private enum State { IDLE, ARMED, RUNNING, RESULT }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Handler blink = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refreshAgents;
    private final List<Card> cards = new ArrayList<>();
    private String agentId;
    private Agent agent;
    private int index;
    private State state = State.IDLE;
    private int run;
    private boolean resumed;
    private Command lastCommand;
    private int outputColor = Ui.BRUME;
    /** L'état de la commande en attente, montré sous le chargeur. */
    private String waitStatus = "running";

    private FrameLayout stage;
    private GlitchTextView pcName;
    private TextView pcStatus;
    private TextView category;
    private BigIconView icon;
    private GlitchTextView label;
    private TextView output;
    private TextView details;
    private TextView counter;
    private TextView hint;
    private HexCheck autoDetails;
    private LevelSlider level;
    /** SCREENSHOT : les écrans à capturer. */
    private com.nexus.mobile.widget.ScreenPicker screens;
    private TextView fileRow;
    private SegmentBar uploadBar;
    /** Le fichier choisi pour chaque commande DROP. */
    private final Map<String, Upload.Picked> files = new HashMap<>();
    /** Pendant l'envoi d'un fichier : « uploading 1.1 / 2.4 MB », montré sous le chargeur. */
    private String uploading;
    private ModeButton mode;
    private HexLoader loader;
    private View center;
    private EditText input;
    private HexBackdrop backdrop;
    /** BLINK : l'écran est inversé sous le doigt. */
    private boolean pressed;
    private float pressX;
    private float pressY;
    /** BLINK : le doigt a bougé pendant l'appui (Android n'y voit plus un simple toucher). */
    private boolean pressMoved;
    /** Le menu en hexagones, par-dessus l'écran ; null tant qu'il n'a pas servi. */
    private FrameLayout menu;
    private HexMenuView menuGrid;
    private TextView menuPage;
    private GlitchTextView menuTitle;
    private TextView menuStatus;
    private ModeButton menuMode;
    private TabBar tabs;
    /** L'onglet SETTINGS du menu. */
    private View menuSettings;
    private final List<Catalogue.Category> menuCategories = new ArrayList<>();
    /** Une commande a déjà été choisie : le menu la montre sélectionnée en revenant. */
    private boolean chosen;
    /** Ce qui a été tapé pour chaque commande, gardé quand on change de commande. */
    private final Map<String, String> drafts = new HashMap<>();
    private final List<View> chrome = new ArrayList<>();

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        agentId = getIntent().getStringExtra(EXTRA_ID);
        if (!Session.open(this) || Session.catalogue() == null || agentId == null || Session.agent(agentId) == null) {
            startActivity(new Intent(this, BootActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }

        stage = new FrameLayout(this);
        LinearLayout column = Ui.column(this);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        stage.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // En haut, sans fond (il s'inverse avec l'écran) : le PC visé et le bouton SIMPLE / ADV.
        // Pas de flèche : le geste retour d'Android ramène au menu.
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 4));
        LinearLayout who = Ui.column(this);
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
        top.addView(who, Ui.weight(1));
        mode = Chrome.mode(this, this::toAdvanced);
        top.addView(mode, Ui.wrap());
        column.addView(top, Ui.fill());
        chrome.add(pcName);

        category = Ui.title(this, "", 22, Ui.BRUME);
        category.setGravity(Gravity.CENTER);
        column.addView(category, Ui.margins(Ui.fill(), this, 22, 0));

        FrameLayout center = new FrameLayout(this);
        this.center = center;
        icon = new BigIconView(this);
        icon.setFill(1f);
        int iconSide = Ui.dp(this, 176);
        center.addView(icon, new FrameLayout.LayoutParams(iconSide, iconSide, Gravity.CENTER));
        // Le chargeur, dans la même case principale, quand la réponse tarde
        loader = new HexLoader(this);
        loader.setVisibility(View.GONE);
        center.addView(loader, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        int side = Ui.dp(this, 20);
        column.addView(center, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        // Une ligne discrète de barres obliques au-dessus du nom
        TextView slashes = Ui.mono(this, "//////////////////////////", 13, SLASHES);
        slashes.setGravity(Gravity.CENTER);
        slashes.setSingleLine(true);
        column.addView(slashes, Ui.fill());
        label = new GlitchTextView(this);
        label.setTypeface(Ui.pixel(this));
        label.setTextSize(46);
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

        // VOLUME : le curseur remplace le champ
        level = new LevelSlider(this, Ui.pixel(this), Ui.mono(this));
        level.setVisibility(View.GONE);
        level.setListener(value -> {
            if (!cards.isEmpty() && index < cards.size()) drafts.put(cards.get(index).key, String.valueOf(value));
        });
        LinearLayout.LayoutParams levelParams = Ui.margins(Ui.fill(), this, 6, 0);
        levelParams.leftMargin = side;
        levelParams.rightMargin = side;
        column.addView(level, levelParams);

        // SCREENSHOT : un hexagone numéroté par écran (caché s'il n'y en a qu'un)
        screens = new com.nexus.mobile.widget.ScreenPicker(this, Ui.pixel(this));
        screens.setVisibility(View.GONE);
        column.addView(screens, Ui.margins(Ui.fill(), this, 12, 0));

        // DROP : le fichier choisi ; le toucher ouvre le sélecteur d'Android
        fileRow = Ui.mono(this, "", 16, Ui.CRAIE);
        fileRow.setBackgroundColor(Ui.GRAPHITE);
        fileRow.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        fileRow.setSingleLine(true);
        fileRow.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        fileRow.setVisibility(View.GONE);
        fileRow.setOnClickListener(v -> chooseFile());
        column.addView(fileRow, inputParams);

        output = Ui.mono(this, "", 17, Ui.BRUME);
        output.setGravity(Gravity.CENTER);
        output.setMinLines(2);
        output.setMaxLines(3);
        output.setPadding(side, Ui.dp(this, 10), side, 0);
        column.addView(output, Ui.fill());
        uploadBar = new SegmentBar(this);
        uploadBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams barParams = Ui.margins(Ui.fill(), this, 8, 0);
        barParams.leftMargin = side;
        barParams.rightMargin = side;
        column.addView(uploadBar, barParams);

        details = Ui.button(this, "Details", Ui.Kind.LINK);
        details.setVisibility(View.INVISIBLE);
        details.setOnClickListener(v -> {
            if (lastCommand != null) sheet().show(lastCommand);
        });
        LinearLayout actions = Ui.row(this);
        actions.setGravity(Gravity.CENTER);
        actions.addView(details, Ui.wrap());
        column.addView(actions, Ui.fill());

        // AUTO DETAILS : le résultat complet s'ouvre tout seul pour cette commande
        autoDetails = new HexCheck(this, "AUTO DETAILS", Ui.pixel(this));
        autoDetails.setListener(on -> {
            if (!cards.isEmpty() && index < cards.size()) Prefs.setAutoDetails(this, cards.get(index).key, on);
        });
        LinearLayout.LayoutParams autoParams = Ui.wrap();
        autoParams.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(autoDetails, autoParams);

        LinearLayout bottom = Ui.row(this);
        bottom.setPadding(side, Ui.dp(this, 14), side, Ui.dp(this, 14));
        hint = Ui.mono(this, "tap the icon to run · swipe for next", 13, Ui.BRUME);
        LinearLayout.LayoutParams hintParams = Ui.weight(1);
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
        stage.setOnTouchListener((v, event) -> {
            // BLINK : un appui qui a un peu bougé n'est plus un « toucher » pour Android ;
            // relâché sur l'icône sans avoir glissé de côté, il envoie quand même
            boolean heldUp = pressed && event.getActionMasked() == MotionEvent.ACTION_UP;
            boolean moved = pressMoved;
            int before = index;
            pressInvert(event);
            boolean handled = gestures.onTouchEvent(event);
            if (heldUp && moved && index == before && state != State.RUNNING
                    && Math.abs(event.getX() - pressX) < Ui.dp(this, 48)
                    && event.getY() >= center.getTop() && event.getY() <= label.getBottom()) {
                hideKeyboard();
                tap();
            }
            return handled;
        });
        stage.setClickable(true);
        stage.setContentDescription("Tap the icon to run, swipe to change command");

        backdrop = new HexBackdrop(this);
        backdrop.follow(stage, icon);
        setPage(stage);
        agent = Session.agent(agentId);
        buildCards();
        show(true);
        // On arrive sur le menu des commandes ; une commande choisie ouvre sa page
        openMenu();
    }

    // --- Choix du PC et des commandes ------------------------------------------------------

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
        loader.setVisibility(View.GONE);
        icon.setVisibility(View.VISIBLE);
        details.setVisibility(View.INVISIBLE);
        uploadBar.setVisibility(View.GONE);
        uploading = null;
        outputColor = Ui.BRUME;
        output.setTextColor(outputColor);

        pcName.setText(agent.name);
        boolean online = agent.isOnline();
        pcStatus.setText(!online ? "offline · seen " + Format.ago(agent.lastSeen)
                : agent.latencyMs >= 0 ? "online · " + Format.latency(agent.latencyMs) + " ms" : "online");
        pcStatus.setTextColor(online ? Ui.BRUME : Ui.ALERTE_TEXTE);
        if (menuStatus != null) menuStatus.setText(pcStatus.getText().toString().toUpperCase(Locale.ROOT));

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
        label.setText(card.label.toUpperCase(Locale.ROOT));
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
        autoDetails.setVisibility(View.VISIBLE);
        autoDetails.setChecked(Prefs.autoDetails(this, card.key), false);
        boolean percent = param != null && "percent".equals(param.type);
        boolean pickScreens = param != null && ScreenChoice.TYPE.equals(param.type);
        if (percent || pickScreens) input.setVisibility(View.GONE);
        if (pickScreens) ScreenChoice.attach(this, agent, screens, this::needOneScreen);
        else screens.setVisibility(View.GONE);
        level.setVisibility(percent ? View.VISIBLE : View.GONE);
        if (percent) showLevel(card);
        fileRow.setVisibility(card.sendsFile() ? View.VISIBLE : View.GONE);
        Upload.Picked picked = files.get(card.key);
        fileRow.setText(picked == null ? "tap to choose a file" : picked.describe());
        fileRow.setTextColor(picked == null ? Ui.BRUME : Ui.CRAIE);
        String what = percent ? "drag to choose, then tap the icon"
                : pickScreens ? "tap the icon to run"
                : card.sendsFile() ? (picked == null ? "choose a file, up to 25 MB" : "tap the file to change it, then tap the icon")
                : param == null ? "tap the icon to run"
                : !param.required && !param.hint.isEmpty() ? param.hint.toLowerCase(Locale.ROOT).replace(".", "") + "\nor type " + param.label.toLowerCase(Locale.ROOT) + ", then tap the icon"
                : param.label.toLowerCase(Locale.ROOT) + (param.required ? "" : " (optional)") + ", then tap the icon";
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
        level.setVisibility(View.GONE);
        screens.setVisibility(View.GONE);
        fileRow.setVisibility(View.GONE);
        autoDetails.setVisibility(View.INVISIBLE);
        icon.setIcon(iconName);
        label.setText(title.toUpperCase(Locale.ROOT));
        output.setText(text);
        counter.setText("");
        hint.setVisibility(View.INVISIBLE);
        icon.glitch();
    }

    // --- Envoi ------------------------------------------------------------------------------

    private void tap() {
        if (!agent.isOnline() || cards.isEmpty()) {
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
        if (param != null && "percent".equals(param.type)) {
            put(params, param.name, String.valueOf(level.level()));
        } else if (param != null && ScreenChoice.TYPE.equals(param.type)) {
            String chosen = ScreenChoice.value(screens);
            if (!chosen.isEmpty()) put(params, param.name, chosen);
        } else if (card.sendsFile() && files.get(card.key) == null) {
            // Pas encore de fichier : on ouvre le sélecteur
            chooseFile();
            return;
        } else if (param != null) {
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
        if (card.def.confirm && state != State.ARMED) {
            arm(card);
            return;
        }
        send(card, params);
    }

    /** AUTO DETAILS : le résultat complet s'ouvre tout seul, un instant après la fin. */
    private void autoOpen(final int mine, final Command command) {
        if (command == null || cards.isEmpty() || !Prefs.autoDetails(this, cards.get(index).key)) return;
        handler.postDelayed(() -> {
            if (mine == run && !isFinishing()) sheet().show(command);
        }, 350);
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
        Sfx.send(this);
        state = State.RUNNING;
        final int mine = ++run;
        blink.removeCallbacksAndMessages(null);
        icon.setTone(BigIconView.WHITE);
        label.setTextColor(Ui.CRAIE);
        icon.setVisibility(View.VISIBLE);
        details.setVisibility(View.INVISIBLE);
        outputColor = Ui.BRUME;
        output.setTextColor(outputColor);
        output.setText("> sending");
        hint.setVisibility(View.INVISIBLE);
        flash(3, mine, () -> pulse(mine));

        final long started = SystemClock.elapsedRealtime();
        waitStatus = "running";
        // Pas de réponse après 0,4 s : le chargeur prend la place de l'icône, avec le temps écoulé
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mine != run || state != State.RUNNING) return;
                if (loader.getVisibility() != View.VISIBLE) {
                    icon.setVisibility(View.INVISIBLE);
                    loader.setVisibility(View.VISIBLE);
                }
                output.setText(uploading != null ? "> " + uploading
                        : String.format(Locale.ROOT, "> %s %.1f s", waitStatus, (SystemClock.elapsedRealtime() - started) / 1000f));
                handler.postDelayed(this, 100);
            }
        }, LOADER_AFTER);
        Api.Callback posted = new Api.Callback() {
            @Override
            public void done(JSONObject json) {
                if (mine != run) return;
                poll(new Command(json).requestId, card, mine, started, started + card.def.timeout + GRACE);
            }

            @Override
            public void failed(ApiException error) {
                if (mine != run || handleRevoked(error)) return;
                uploading = null;
                uploadBar.setVisibility(View.GONE);
                showFailure(mine, error.code, error.getMessage(), null);
            }
        };
        final Upload.Picked file = card.sendsFile() ? files.get(card.key) : null;
        if (file != null) {
            // DROP : le fichier part avec sa progression, puis on suit la commande
            uploading = "uploading 0 / " + Format.bytes(file.size);
            uploadBar.setProgress(0);
            uploadBar.setVisibility(View.VISIBLE);
            Upload.send(this, agent.id, card.def.id, file, (done, total) -> {
                if (mine != run) return;
                // Le corps compte un tiers de plus que le fichier (base64)
                long sentOfFile = file.size > 0 ? Math.min(file.size, done * file.size / Math.max(1, total)) : done;
                uploading = "uploading " + Format.bytes(sentOfFile) + " / " + Format.bytes(file.size);
                uploadBar.setProgress(done / (float) Math.max(1, total));
            }, new Api.Callback() {
                @Override
                public void done(JSONObject json) {
                    uploading = null;
                    uploadBar.setVisibility(View.GONE);
                    posted.done(json);
                }

                @Override
                public void failed(ApiException error) {
                    posted.failed(error);
                }
            });
            return;
        }
        JSONObject body = new JSONObject();
        put(body, "agent_id", agent.id);
        put(body, "cmd_id", card.def.id);
        put(body, "parameters", params);
        Session.api().post(this, "/api/v1/commands", body, posted);
    }

    /** Ouvre le sélecteur de fichiers ; le fichier choisi est gardé pour cette commande. */
    private void chooseFile() {
        if (cards.isEmpty() || state == State.RUNNING) return;
        final String key = cards.get(index).key;
        hideKeyboard();
        pickFile(file -> {
            files.put(key, file);
            if (!cards.isEmpty() && cards.get(index).key.equals(key) && state != State.RUNNING) show(false);
        });
    }

    /** SCREENSHOT : on a voulu retirer le dernier écran. Le message reste un instant. */
    private void needOneScreen() {
        if (state == State.RUNNING) return;
        final int mine = run;
        output.setTextColor(Ui.ALERTE_TEXTE);
        output.setText("at least one screen");
        icon.glitch();
        handler.postDelayed(() -> {
            if (mine != run || state == State.RUNNING) return;
            output.setTextColor(outputColor);
            output.setText(state == State.RESULT && lastCommand != null
                    ? Summary.of(lastCommand.result, lastCommand.resultExpired) : "tap the icon to run");
        }, 1500);
    }

    /** VOLUME : le curseur se place sur le dernier choix, puis le niveau actuel du PC est lu. */
    private void showLevel(final Card card) {
        // Le champ texte, caché, peut avoir laissé un brouillon vide : seul un nombre compte
        String draft = drafts.get(card.key);
        boolean chosen = draft != null && draft.matches("\\d{1,3}");
        if (!chosen) drafts.remove(card.key);
        level.setLevel(chosen ? Integer.parseInt(draft) : 50);
        level.setCurrent(-1);
        if (!agent.commands.contains("volume_get")) return;
        final int shown = index;
        Runner.run(this, agent.id, "volume_get", null, (command, error) -> {
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) return;
            if (shown != index || cards.isEmpty() || !cards.get(index).key.equals(card.key)) return;
            int now = ((JSONObject) command.result).optInt("volume", -1);
            level.setCurrent(now);
            // Sans choix précédent, le curseur part du niveau actuel
            String mine = drafts.get(card.key);
            if ((mine == null || !mine.matches("\\d{1,3}")) && now >= 0 && state == State.IDLE) level.setLevel(now);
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
                waitStatus = command.status;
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
        loader.setVisibility(View.GONE);
        icon.setVisibility(View.VISIBLE);
        // Une capture d'écran reste dans les détails : l'icône reste, la toucher en reprend une
        // VOLUME : le repère suit le nouveau niveau du PC
        if (level.getVisibility() == View.VISIBLE && command.result instanceof JSONObject) {
            int now = ((JSONObject) command.result).optInt("volume", -1);
            if (now >= 0) level.setCurrent(now);
        }
        outputColor = Ui.CRAIE;
        output.setTextColor(outputColor);
        output.setText(Summary.of(command.result, command.resultExpired) + (command.took() > 0 ? "\n" + Format.duration(command.took()) : ""));
        details.setVisibility(View.VISIBLE);
        hint.setVisibility(View.VISIBLE);
        label.glitch();
        // PROFILER, NETWORK SCAN : le chargeur a tourné ici, leur écran s'ouvre déjà rempli
        if (Screens.has(command.cmdId)) {
            Screens.open(this, agent, command);
        } else {
            flash(1, mine, null);
            autoOpen(mine, command);
        }
        handler.postDelayed(this::refreshAgents, 300);
    }

    private void showFailure(int mine, String code, String message, Command command) {
        Sfx.failure(this);
        blink.removeCallbacksAndMessages(null);
        state = State.RESULT;
        lastCommand = command;
        paint(false);
        loader.setVisibility(View.GONE);
        icon.setVisibility(View.VISIBLE);
        icon.setAlpha(1f);
        icon.setTone(BigIconView.RED);
        outputColor = Ui.ALERTE_TEXTE;
        output.setTextColor(outputColor);
        output.setText(code + (message == null ? "" : "\n" + message));
        details.setVisibility(command == null ? View.INVISIBLE : View.VISIBLE);
        hint.setVisibility(View.VISIBLE);
        icon.glitch();
        autoOpen(mine, command);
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
        if (Prefs.blink(this)) {
            // Réglage BLINK : l'écran s'est déjà inversé sous le doigt (pressInvert), rien de plus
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

    /**
     * Réglage BLINK : tout l'écran s'inverse tant que le doigt est posé sur l'icône (ou son nom),
     * même s'il bouge, et revient à la normale quand il se lève ; la commande part ensuite si
     * le doigt est relâché sur l'icône. Un glissement de côté change de commande sans envoyer.
     */
    private void pressInvert(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressX = event.getX();
                pressY = event.getY();
                pressMoved = false;
                if (Prefs.blink(this) && !Pixels.calm(this) && state != State.RUNNING && !cards.isEmpty()
                        && agent != null && agent.isOnline()
                        && event.getY() >= center.getTop() && event.getY() <= label.getBottom()) {
                    pressed = true;
                    paint(true);
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (pressed && Math.hypot(event.getX() - pressX, event.getY() - pressY) > ViewConfiguration.get(this).getScaledTouchSlop()) {
                    pressMoved = true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (pressed) {
                    pressed = false;
                    paint(false);
                }
                break;
            default:
                break;
        }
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
        // Le fond s'inverse sur place : le pavage ne bouge pas
        backdrop.setInverted(inverted);
        if (stage.getBackground() != backdrop) stage.setBackground(backdrop);
        int main = inverted ? Ui.NOIR : Ui.CRAIE;
        int soft = inverted ? Ui.ENCRE_DOUCE : Ui.BRUME;
        if (icon.tone() != BigIconView.RED || inverted) icon.setTone(inverted ? BigIconView.BLACK : BigIconView.WHITE);
        label.setTextColor(main);
        category.setTextColor(soft);
        pcName.setTextColor(main);
        pcStatus.setTextColor(inverted ? Ui.ENCRE_DOUCE : agent != null && agent.isOnline() ? Ui.BRUME : Ui.ALERTE_TEXTE);
        mode.setInverted(inverted);
        autoDetails.setInverted(inverted);
        level.setInverted(inverted);
        screens.setInverted(inverted);
        output.setTextColor(inverted ? Ui.NOIR : outputColor);
    }

    // --- Rafraîchissement --------------------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        // Le bouton SIMPLE / ADV a pu changer d'affichage depuis un écran de commande
        if (!Session.simpleDisplay(this)) {
            toAdvanced();
            return;
        }
        mode.setMode(true);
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
                List<Agent> agents = Agent.list(body);
                Session.setAgents(agents);
                Agent fresh = null;
                for (Agent a : agents) if (a.id.equals(agentId)) fresh = a;
                if (fresh == null) {
                    // Révoqué depuis le tableau de bord : retour à la carte
                    toast(agent.name + " was revoked.");
                    finish();
                    return;
                }
                boolean changed = fresh.isOnline() != agent.isOnline()
                        || !fresh.commands.equals(agent.commands) || fresh.apps.size() != agent.apps.size();
                agent = fresh;
                // On ne touche pas à l'écran pendant un envoi ou un résultat affiché
                if (changed && state == State.IDLE) {
                    buildCards();
                    show(true);
                } else if (state == State.IDLE) {
                    show(false);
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

    /**
     * Ouvre le menu en hexagones par-dessus l'écran : une page par catégorie, qu'on change
     * en glissant de côté ou avec les onglets du bas. Toucher une case la sélectionne (elle
     * se remplit de blanc) et ramène à l'écran de la commande : on l'envoie en touchant
     * l'icône, comme toujours.
     */
    void openMenu() {
        if (cards.isEmpty() || !agent.isOnline()) {
            // Rien à choisir : l'écran de la commande dit pourquoi (hors ligne, aucune commande)
            closeMenu();
            icon.glitch();
            return;
        }
        hideKeyboard();
        if (menu == null) {
            menu = new FrameLayout(this);
            menu.setClickable(true);
            menu.setBackground(new HexBackdrop(this));
            LinearLayout column = Ui.column(this);
            // En-tête : le PC, son état, et le bouton SIMPLE / ADV
            LinearLayout top = Ui.row(this);
            top.setPadding(Ui.dp(this, 20), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 4));
            LinearLayout names = Ui.column(this);
            names.addView(Ui.title(this, agent.name, 34, Ui.CRAIE), Ui.fill());
            menuStatus = Ui.mono(this, "", 12, Ui.ALERTE_TEXTE);
            names.addView(menuStatus, Ui.fill());
            top.addView(names, Ui.weight(1));
            menuMode = Chrome.mode(this, this::toAdvanced);
            top.addView(menuMode, Ui.wrap());
            column.addView(top, Ui.fill());

            // Le nom de la catégorie, sous sa ligne de « //// », et la page sur le total
            int side = Ui.dp(this, 20);
            TextView slashes = Ui.mono(this, "//////////////////", 11, SLASHES);
            slashes.setSingleLine(true);
            slashes.setPadding(side, 0, side, 0);
            column.addView(slashes, Ui.margins(Ui.fill(), this, 14, 0));
            LinearLayout heading = Ui.row(this);
            heading.setGravity(Gravity.BOTTOM);
            heading.setPadding(side, 0, side, 0);
            menuTitle = new GlitchTextView(this);
            menuTitle.setTypeface(Ui.pixel(this));
            menuTitle.setTextSize(40);
            menuTitle.setTextColor(Ui.CRAIE);
            menuTitle.setIncludeFontPadding(false);
            menuTitle.setIdle(false);
            heading.addView(menuTitle, Ui.weight(1));
            menuPage = Ui.mono(this, "", 13, Ui.BRUME);
            heading.addView(menuPage, Ui.wrap());
            column.addView(heading, Ui.fill());

            menuGrid = new HexMenuView(this, Ui.pixel(this), Ui.mono(this));
            menuGrid.setListener(picked -> {
                Sfx.select(this);
                chosen = true;
                index = picked;
                show(true);
                // Laisse voir la case remplie un instant, puis revient à la commande
                handler.postDelayed(this::closeMenu, Pixels.calm(this) ? 0 : 180);
            });
            menuGrid.setPageListener(this::menuPageShown);
            int pad = Ui.dp(this, 8);
            // La grille, et par-dessus, sur la dernière page, l'onglet SETTINGS
            FrameLayout gridBox = new FrameLayout(this);
            FrameLayout.LayoutParams inGrid = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
            inGrid.leftMargin = pad;
            inGrid.rightMargin = pad;
            gridBox.addView(menuGrid, inGrid);
            menuSettings = Options.tab(this, 20, () -> {
                Sfx.select(this);
                menuGrid.showPage(menuGrid.page() - 1, true);
            });
            menuSettings.setVisibility(View.GONE);
            gridBox.addView(menuSettings, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
            gridParams.topMargin = Ui.dp(this, 10);
            column.addView(gridBox, gridParams);

            tabs = new TabBar(this, Ui.pixel(this));
            tabs.setListener(tab -> {
                if (tab == menuGrid.page()) return;
                Sfx.select(this);
                menuGrid.showPage(tab, true);
            });
            column.addView(tabs, Ui.fill());
            menu.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            stage.addView(menu, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        }
        // Une page par catégorie du catalogue, dans son ordre, même vide sur ce PC
        menuCategories.clear();
        menuCategories.addAll(Session.catalogue().categories);
        List<List<HexMenuView.Entry>> pages = new ArrayList<>();
        List<String> tabLabels = new ArrayList<>();
        List<String> tabIcons = new ArrayList<>();
        for (Catalogue.Category cat : menuCategories) {
            List<HexMenuView.Entry> entries = new ArrayList<>();
            for (int i = 0; i < cards.size(); i++) {
                Card card = cards.get(i);
                if (card.categoryId.equals(cat.id)) entries.add(new HexMenuView.Entry(card.label, card.icon, i, true));
            }
            pages.add(entries);
            tabLabels.add(cat.label);
            tabIcons.add(cat.icon);
        }
        // Dernier onglet : SETTINGS, une page vide de la grille recouverte par les options
        pages.add(new ArrayList<>());
        tabLabels.add(Options.TAB_LABEL);
        tabIcons.add(Options.TAB_ICON);
        menuGrid.setBlankPage(pages.size() - 1);
        tabs.set(tabLabels, tabIcons);
        menuGrid.set(pages, chosen ? index : -1);
        menuMode.setMode(true);
        menuStatus.setText(pcStatus.getText().toString().toUpperCase(Locale.ROOT));
        menu.setVisibility(View.VISIBLE);
        menu.bringToFront();
        menuGrid.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK);
    }

    /** La page du menu a changé : titre, compteur et onglet suivent. */
    private void menuPageShown(int page, int pages) {
        if (menuTitle == null) return;
        boolean settings = page >= menuCategories.size();
        if (menuSettings != null) menuSettings.setVisibility(settings ? View.VISIBLE : View.GONE);
        String title = (settings ? Options.TAB_LABEL : menuCategories.get(page).label).toUpperCase(Locale.ROOT);
        if (!title.equals(menuTitle.getText().toString())) {
            menuTitle.setText(title);
            menuTitle.glitch();
        }
        menuPage.setText(String.format(Locale.ROOT, "%d/%d", page + 1, pages));
        if (tabs != null) tabs.setSelected(page);
    }

    private void closeMenu() {
        if (menu != null) menu.setVisibility(View.GONE);
    }

    boolean menuOpen() {
        return menu != null && menu.getVisibility() == View.VISIBLE;
    }

    private void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(stage.getWindowToken(), 0);
        input.clearFocus();
    }

    @Override
    public void onBackPressed() {
        // Capture en grand → commande → menu des commandes → carte
        if (overlayOpen()) {
            super.onBackPressed();
            return;
        }
        if (!menuOpen() && !cards.isEmpty() && agent.isOnline()) {
            openMenu();
            return;
        }
        super.onBackPressed();
    }

    /** Passe à l'affichage avancé du même PC, et s'en souvient. */
    private void toAdvanced() {
        Session.setSimpleDisplay(this, false);
        startActivity(new Intent(this, AgentActivity.class).putExtra(AgentActivity.EXTRA_ID, agentId));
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
