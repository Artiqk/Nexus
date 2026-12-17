package com.nexus.mobile.ui;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Runner;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Timing;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Affichage simple. On arrive sur le menu des commandes en hexagones (SimpleMenu) ; une case
 * choisie ouvre la page de sa commande (CommandStage). On saisit son paramètre s'il en a un,
 * puis on touche l'icône pour l'envoyer : l'écran reste inversé tant que le doigt est posé, et
 * si la réponse tarde, le chargeur prend la place de l'icône avec le temps écoulé (CommandRun).
 * Une fois finie, la poignée DETAILS ouvre le résultat complet (ou glisser vers le haut).
 * Glisser de côté passe à la commande voisine (StageTouch) ; le geste retour ramène au menu,
 * puis à la carte.
 *
 * Seules les commandes que ce PC accepte sont proposées, et chaque application déclarée
 * par l'agent devient sa propre commande.
 */
public class SimpleActivity extends NexusActivity implements CommandStage.Listener, StageTouch.Actions, SimpleMenu.Listener {

    public static final String EXTRA_ID = NexusActivity.EXTRA_AGENT;
    /** Un nombre de 0 à 100 laissé dans le brouillon du curseur de volume. */
    private static final String LEVEL_DRAFT = "\\d{1,3}";
    private static final int DEFAULT_LEVEL = 50;
    /** Les champs du résultat lus ici. */
    private static final String VOLUME = "volume";
    private static final String TEXT = "text";

    private enum State { IDLE, RUNNING, RESULT }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refreshAgents;
    private final List<Card> cards = new ArrayList<>();
    /** Ce qui a été tapé, choisi ou réglé pour chaque carte, gardé quand on change de carte. */
    private final Map<String, String> drafts = new HashMap<>();
    private final Map<String, Upload.Picked> files = new HashMap<>();
    private final Map<String, Boolean> toPhone = new HashMap<>();
    private String agentId;
    private Agent agent;
    private int index;
    private State state = State.IDLE;
    private CommandRun run;
    /** Change à chaque nouvel état : un minuteur d'un ancien état s'arrête. */
    private int generation;
    /** HOLD TO RUN : début du maintien (-1 : rien), et vrai une fois la commande partie. */
    private long holdStart = -1;
    private boolean holdSent;
    private Sfx.Playing holdSound;
    private final Runnable holdTick = new Runnable() {
        @Override
        public void run() {
            if (holdStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - holdStart) / (float) Timing.HOLD_MS);
            stage.holding(p, null);
            if (p < 1) {
                handler.postDelayed(this, Timing.FRAME_MS);
                return;
            }
            holdStart = -1;
            holdSent = true;
            stage.paint(false);
            stage.holding(0, null);
            stage.view().performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            tap(true);
        }
    };
    private boolean resumed;
    /** Une commande a déjà été choisie : le menu la montre sélectionnée en revenant. */
    private boolean chosen;
    private Command lastCommand;
    /** LAST RUN : le dernier lancement connu de chaque carte (clé de la carte). */
    private final java.util.Map<String, Command> lastRuns = new java.util.HashMap<>();
    /** Les cartes dont le dernier lancement a déjà été demandé au serveur. */
    private final java.util.Set<String> lastRunAsked = new java.util.HashSet<>();
    private CommandStage stage;
    private SimpleMenu menu;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        agentId = getIntent().getStringExtra(EXTRA_ID);
        if (!Session.open(this) || Session.catalogue() == null || agentId == null || Session.agent(agentId) == null) {
            startActivity(new Intent(this, BootActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        agent = Session.agent(agentId);
        stage = new CommandStage(this, this);
        stage.view().setOnTouchListener(new StageTouch(this, this));
        setPage(stage.view());
        menu = new SimpleMenu(this, stage.frame(), agent.name, this);
        buildCards();
        show(true);
        // On arrive sur le menu des commandes ; une commande choisie ouvre sa page
        openMenu();
    }

    // --- Les cartes ---------------------------------------------------------------------------

    private void buildCards() {
        String keep = card() == null ? null : card().key;
        cards.clear();
        cards.addAll(Card.build(Session.catalogue(), agent));
        index = 0;
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).key.equals(keep)) index = i;
    }

    private Card card() {
        return cards.isEmpty() || index >= cards.size() ? null : cards.get(index);
    }

    private void move(int step) {
        if (state == State.RUNNING || cards.size() < 2) return;
        index = (index + step + cards.size()) % cards.size();
        show(true);
        stage.slideIn(step);
    }

    /** Affiche le PC et la carte courante, au repos. */
    private void show(boolean glitch) {
        generation++;
        cancelRun();
        state = State.IDLE;
        lastCommand = null;
        stage.setAgent(agent);
        if (menu != null) menu.setStatus(stage.agentStatus());
        if (!agent.isOnline()) {
            stage.down("commands come back when\nthe agent reconnects");
            return;
        }
        Card card = card();
        if (card == null) {
            stage.empty("warning", "No command", "this PC accepts none of\nthe catalogue commands");
            return;
        }
        stage.show(card, stateOf(card), index, cards.size(), glitch);
        showLastRun(card);
        Catalogue.Parameter param = card.input();
        if (param != null && param.is(Catalogue.Parameter.PERCENT)) showLevel(card);
        if (param != null && param.is(Catalogue.Parameter.SCREENS)) ScreenChoice.attach(this, agent, stage.screens(), this::needOneScreen);
    }

    private CommandStage.CardState stateOf(Card card) {
        CommandStage.CardState state = new CommandStage.CardState();
        state.draft = drafts.get(card.key);
        state.file = files.get(card.key);
        state.toPhone = toPhone(card);
        state.autoDetails = Prefs.autoDetails(this, card.key);
        state.openPage = Prefs.openPage(this, card.def.id);
        if (card.sendsClipboard() && !state.toPhone) state.clipboard = PhoneClipboard.read(this);
        return state;
    }

    private boolean toPhone(Card card) {
        Boolean value = toPhone.get(card.key);
        return card.twoWay != null && value != null && value;
    }

    // --- Ce que la page signale ---------------------------------------------------------------

    @Override
    public void onDraft(String text) {
        if (card() != null) drafts.put(card().key, text);
    }

    @Override
    public void onLevel(int level) {
        if (card() != null) drafts.put(card().key, String.valueOf(level));
    }

    @Override
    public void onOpenPage(boolean on) {
        if (card() != null) Prefs.setOpenPage(this, card().def.id, on);
    }

    @Override
    public void onAutoDetails(boolean on) {
        if (card() != null) Prefs.setAutoDetails(this, card().key, on);
    }

    @Override
    public void onDirection(boolean value) {
        if (card() == null || state == State.RUNNING) return;
        Sfx.select(this);
        toPhone.put(card().key, value);
        show(false);
    }

    @Override
    public void onChooseFile() {
        if (card() == null || state == State.RUNNING) return;
        final String key = card().key;
        stage.hideKeyboard();
        pickFile(file -> {
            files.put(key, file);
            if (card() != null && card().key.equals(key) && state != State.RUNNING) show(false);
        });
    }

    @Override
    public void onDetails() {
        Card card = card();
        Command shown = lastCommand != null ? lastCommand : card == null ? null : lastRuns.get(card.key);
        if (shown != null) sheet().show(shown);
    }

    /**
     * LAST RUN : la poignée des détails montre le dernier lancement de la carte, gardé par le
     * serveur (sauf les applications, qui partagent une même commande).
     */
    private void showLastRun(final Card card) {
        Command known = lastRuns.get(card.key);
        if (known != null) {
            stage.lastRun(known.isFailed());
            return;
        }
        if (!card.key.equals(card.def.id) || !lastRunAsked.add(card.key)) return;
        final int mine = generation;
        final String agentId = agent.id;
        String path = "/api/v1/commands?agent_id=" + android.net.Uri.encode(agentId) + "&cmd_id=" + android.net.Uri.encode(card.def.id) + "&limit=1";
        Session.api().get(this, path, new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                List<Command> found = Command.list(body);
                if (found.isEmpty() || !found.get(0).isFinished()) return;
                if (!lastRuns.containsKey(card.key)) lastRuns.put(card.key, found.get(0));
                if (mine == generation && state == State.IDLE && card() == card && !isFinishing()) stage.lastRun(lastRuns.get(card.key).isFailed());
            }

            @Override
            public void failed(ApiException error) {
                lastRunAsked.remove(card.key);
                handleRevoked(error);
            }
        });
    }

    /** Une commande de cette carte vient de finir : c'est son nouveau LAST RUN. */
    private void remember(Command command) {
        Card card = card();
        if (command != null && card != null) lastRuns.put(card.key, command);
    }

    @Override
    public void onSubmit() {
        tap(false);
    }

    // --- Les gestes -----------------------------------------------------------------------------

    @Override
    public boolean canPress() {
        return !Pixels.calm(this) && state != State.RUNNING && card() != null && agent.isOnline();
    }

    @Override
    public boolean onIcon(float x, float y) {
        return stage.onIcon(x, y);
    }

    @Override
    public void pressed(boolean down) {
        stage.paint(down);
        Card card = card();
        if (down) {
            holdSent = false;
            if (card != null && Prefs.holdToRun(this, card.def) && state != State.RUNNING && agent.isOnline()) startHold(card);
        } else if (holdStart >= 0) {
            cancelHold(card);
        }
    }

    private void startHold(Card card) {
        holdStart = SystemClock.uptimeMillis();
        holdSound = Sfx.hold(this);
        stage.holding(0, "> hold to " + card.label.toLowerCase(Locale.ROOT));
        handler.post(holdTick);
    }

    /** Lâché trop tôt, ou sorti de l'hexagone : rien ne part. */
    private void cancelHold(Card card) {
        holdStart = -1;
        handler.removeCallbacks(holdTick);
        if (holdSound != null) holdSound.stop();
        stage.holding(0, card == null ? null : "hold " + Format.tenths(Timing.HOLD_MS) + " to " + card.label.toLowerCase(Locale.ROOT));
    }

    @Override
    public void send() {
        stage.hideKeyboard();
        if (holdSent) {
            // Déjà partie à la fin du maintien : le doigt qui se lève n'envoie rien de plus
            holdSent = false;
            return;
        }
        tap(false);
    }

    @Override
    public void elsewhere() {
        stage.hideKeyboard();
    }

    @Override
    public void swipe(int step) {
        move(step);
    }

    @Override
    public void swipeUp() {
        onDetails();
    }

    @Override
    public boolean onHandle(float x, float y) {
        return stage.onHandle(x, y);
    }

    // --- Envoi ----------------------------------------------------------------------------------

    /** held : vrai quand l'envoi vient d'un maintien complet (commande sensible). */
    private void tap(boolean held) {
        Card card = card();
        if (!agent.isOnline() || card == null) {
            stage.glitch();
            return;
        }
        if (state == State.RUNNING) return;
        if (!held && Prefs.holdToRun(this, card.def)) {
            stage.glitch();
            return;
        }
        if (card.twoWay != null && toPhone(card)) {
            // Le sens inverse : la commande du PC vers le téléphone, sans paramètre
            send(Session.catalogue().command(card.twoWay.toPhone), new JSONObject(), null);
            return;
        }
        JSONObject params = copy(card.preset);
        Catalogue.Parameter param = card.input();
        if (card.sendsClipboard()) {
            if (!putClipboard(card, params)) return;
        } else if (card.def.sendsFile()) {
            if (files.get(card.key) == null) {
                // Pas encore de fichier : on ouvre le sélecteur
                onChooseFile();
                return;
            }
        } else if (param != null && param.is(Catalogue.Parameter.PERCENT)) {
            put(params, param.name, String.valueOf(stage.level().level()));
        } else if (param != null && param.is(Catalogue.Parameter.SCREENS)) {
            String screens = ScreenChoice.value(stage.screens());
            if (!screens.isEmpty()) put(params, param.name, screens);
        } else if (param != null) {
            String value = stage.inputText();
            if (value.isEmpty() && param.required) {
                stage.needInput("type " + param.label.toLowerCase(Locale.ROOT) + " first");
                return;
            }
            if (!value.isEmpty()) put(params, param.name, value);
        }
        send(card.def, params, card.def.sendsFile() ? files.get(card.key) : null);
    }

    /** CLIPBOARD vers le PC : le texte du presse-papiers du téléphone. Faux s'il n'y a rien à envoyer. */
    private boolean putClipboard(Card card, JSONObject params) {
        String text = PhoneClipboard.read(this);
        if (text == null) {
            stage.notice("your clipboard is empty");
            return false;
        }
        Catalogue.Parameter field = card.def.parameter(Catalogue.Parameter.TEXT);
        if (field != null && field.max > 0 && text.length() > field.max) {
            stage.notice("too long: " + field.max + " characters at most");
            return false;
        }
        put(params, field == null ? TEXT : field.name, text);
        return true;
    }

    private void send(final Catalogue.Command def, JSONObject params, Upload.Picked file) {
        // La confirmation au lever du doigt ; le résultat réussi est muet (la case cyan suffit)
        Sfx.released(this);
        cancelRun();
        state = State.RUNNING;
        final int mine = ++generation;
        lastCommand = null;
        stage.sending();
        CommandRun.Listener listener = new CommandRun.Listener() {
            @Override
            public void finished(Command command) {
                if (mine != generation) return;
                if (command.isFailed()) failed(command.errorCode, command.errorMessage, command);
                else succeeded(command);
            }

            @Override
            public void failed(String code, String message, Command command) {
                if (mine == generation) SimpleActivity.this.failed(code, message, command);
            }
        };
        run = file != null ? CommandRun.upload(this, agent, def, file, listener) : CommandRun.send(this, agent, def, params, listener);
        // Pas de réponse après 1 s : le chargeur prend la place de l'icône, avec le temps écoulé
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mine != generation || state != State.RUNNING || run == null) return;
                stage.showLoader();
                stage.waiting(run.status(), run.uploaded());
                handler.postDelayed(this, Timing.CLOCK_TICK_MS);
            }
        }, Timing.COMMAND_LOADER_AFTER_MS);
    }

    private void succeeded(Command command) {
        state = State.RESULT;
        run = null;
        lastCommand = command;
        remember(command);
        JSONObject result = command.result instanceof JSONObject ? (JSONObject) command.result : null;
        // VOLUME : le repère suit le nouveau niveau du PC
        if (result != null && result.has(VOLUME)) stage.currentLevel(result.optInt(VOLUME, -1));
        String line = null;
        if (CommandIds.CLIPBOARD_GET.equals(command.cmdId) && result != null) {
            String text = result.optString(TEXT, "");
            PhoneClipboard.write(this, text);
            line = "> copied to your phone · " + Format.plural(text.length(), "char");
        }
        stage.done(line);
        // PROFILER, NETWORK SCAN, FILES, PROCESSES : le chargeur a tourné ici, leur écran
        // s'ouvre déjà rempli. TRANSFER vers le téléphone ouvre le navigateur, pour choisir.
        Card card = card();
        boolean transfer = card != null && card.is(CommandIds.DROP_FILE);
        if (Screens.has(command.cmdId) && (transfer || Prefs.openPage(this, command.cmdId))) {
            Screens.open(this, agent, command, transfer ? FilesActivity.MODE_GET : null);
        } else {
            autoOpen(command);
        }
        handler.postDelayed(this::refreshAgents, Timing.AFTER_RESULT_REFRESH_MS);
    }

    private void failed(String code, String message, Command command) {
        Sfx.failure(this);
        state = State.RESULT;
        run = null;
        lastCommand = command;
        remember(command);
        stage.failed(code, message, command != null);
        autoOpen(command);
    }

    /** AUTO DETAILS : le résultat complet s'ouvre tout seul, un instant après la fin. */
    private void autoOpen(final Command command) {
        if (command == null || card() == null || !Prefs.autoDetails(this, card().key)) return;
        final int mine = generation;
        handler.postDelayed(() -> {
            if (mine == generation && !isFinishing()) sheet().show(command);
        }, Timing.AUTO_DETAILS_MS);
    }

    private void cancelRun() {
        if (run != null) run.cancel();
        run = null;
    }

    /** SCREENSHOT : on a voulu retirer le dernier écran. */
    private void needOneScreen() {
        if (state != State.RUNNING) stage.notice("at least one screen");
    }

    /** VOLUME : le curseur se place sur le dernier choix, puis le niveau actuel du PC est lu. */
    private void showLevel(final Card card) {
        // Le champ texte, caché, peut avoir laissé un brouillon vide : seul un nombre compte
        String draft = drafts.get(card.key);
        boolean picked = draft != null && draft.matches(LEVEL_DRAFT);
        if (!picked) drafts.remove(card.key);
        stage.level().setLevel(picked ? Integer.parseInt(draft) : DEFAULT_LEVEL);
        stage.currentLevel(-1);
        if (!agent.commands.contains(CommandIds.VOLUME_GET)) return;
        Runner.run(this, agent.id, CommandIds.VOLUME_GET, null, (command, error) -> {
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) return;
            if (card() == null || !card().key.equals(card.key)) return;
            int now = ((JSONObject) command.result).optInt(VOLUME, -1);
            stage.currentLevel(now);
            // Sans choix précédent, le curseur part du niveau actuel
            String mine = drafts.get(card.key);
            if ((mine == null || !mine.matches(LEVEL_DRAFT)) && now >= 0 && state == State.IDLE) stage.level().setLevel(now);
        });
    }

    // --- Rafraîchissement ------------------------------------------------------------------

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        resumed = true;
        refreshAgents();
    }

    /** CLIPBOARD : le presse-papiers du téléphone a pu changer pendant qu'on était ailleurs. */
    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        Card card = card();
        if (focused && state == State.IDLE && card != null && card.sendsClipboard()) show(false);
    }

    @Override
    protected void onPause() {
        resumed = false;
        handler.removeCallbacks(refresh);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        cancelRun();
        if (stage != null) stage.stop();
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
                // On ne touche pas à la page pendant un envoi ou un résultat affiché
                if (state == State.IDLE) {
                    if (changed) buildCards();
                    show(changed);
                } else {
                    stage.setAgent(agent);
                }
                menu.setStatus(stage.agentStatus());
                menu.setAgent(agent);
                if (resumed) handler.postDelayed(refresh, Timing.AGENT_REFRESH_MS);
            }

            @Override
            public void failed(ApiException error) {
                if (handleRevoked(error)) return;
                stage.serverUnreachable();
                if (resumed) handler.postDelayed(refresh, Timing.AGENT_REFRESH_MS);
            }
        });
    }

    // --- Menu -------------------------------------------------------------------------------

    void openMenu() {
        if (card() == null || !agent.isOnline()) {
            // Rien à choisir : la page de la commande dit pourquoi (hors ligne, aucune commande)
            closeMenu();
            stage.glitch();
            return;
        }
        stage.hideKeyboard();
        menu.open(Session.catalogue(), agent, cards, chosen ? index : -1, stage.agentStatus());
    }

    @Override
    public void picked(int picked) {
        chosen = true;
        index = picked;
        show(true);
    }

    private void closeMenu() {
        menu.close();
    }

    boolean menuOpen() {
        return menu.isOpen();
    }

    @Override
    public void onBackPressed() {
        // Capture en grand ou détails → commande → menu des commandes → carte
        if (overlayOpen()) {
            super.onBackPressed();
            return;
        }
        if (!menuOpen() && card() != null && agent.isOnline()) {
            openMenu();
            return;
        }
        super.onBackPressed();
    }

    // --- Outils -------------------------------------------------------------------------------

    private static JSONObject copy(JSONObject source) {
        JSONObject copy = new JSONObject();
        for (Iterator<String> it = source.keys(); it.hasNext(); ) {
            String key = it.next();
            put(copy, key, source.opt(key));
        }
        return copy;
    }

    private static void put(JSONObject json, String key, Object value) {
        try {
            json.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
