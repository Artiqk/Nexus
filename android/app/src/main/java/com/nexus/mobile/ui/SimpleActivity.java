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
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.Timing;

import org.json.JSONArray;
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
    /** Arrivée depuis HACK : l'animation d'ouverture (si elle n'est pas coupée). */
    public static final String EXTRA_INTRO = "intro";
    /** Un nombre de 0 à 100 laissé dans le brouillon du curseur de volume. */
    private static final String LEVEL_DRAFT = "\\d{1,3}";
    private static final int DEFAULT_LEVEL = 50;
    private static final int DEFAULT_MINUTES = 30;
    private static final long SECOND_MS = 1000;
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
    /** Le lancement que cette page montre, ou null ; les autres continuent dans Runs. */
    private Runs.Entry current;
    /** La case touchée rejoint encore la page : current se montre à l'arrivée. */
    private boolean arriving;
    private final Runnable runsTick = this::tickRuns;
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
    /** \\ROUTINES : les routines de ce PC, relues à chaque retour sur l'écran. */
    private final List<com.nexus.mobile.data.Routine> routines = new ArrayList<>();

    // --- Now playing ---
    /** Les commandes dont la page montre le bandeau « now playing ». */
    private static final java.util.Set<String> MEDIA_CARDS = new java.util.HashSet<>(java.util.Arrays.asList(
            "media_previous", "media_play_pause", "media_next", "mute", "volume_set"));
    private static final long NOW_PLAYING_MS = 3000;
    private static final long NOW_PLAYING_CHECK_MS = 500;
    private static final long NOW_PLAYING_AFTER_MS = 400;
    /** La dernière réponse de now_playing (null : rien ne joue), et quand on l'a demandée. */
    private JSONObject nowPlaying;
    /** OUTPUT : la dernière liste lue, par PC (gardée d'une page à l'autre : rien ne saute à l'arrivée). */
    private static final java.util.Map<String, JSONArray> OUTPUTS_SEEN = new java.util.HashMap<>();
    /** OUTPUT : lignes vides montrées avant la toute première lecture. */
    private static final int OUTPUT_BLANKS = 3;
    /** OUTPUT : la sortie que l'icône choisira (id), ou null pour « la suivante ». */
    private String outputChoice;
    private long nowPlayingAsked;
    private boolean nowPlayingBusy;
    private final Runnable nowPlayingTick = this::tickNowPlaying;

    // --- Blackout ---
    /** Écrans éteints par Nexus depuis (horloge du téléphone), ou -1 ; rallumés sur le PC à, ou -1. */
    private long blackoutSince = -1;
    private long blackoutWoken = -1;
    /** Dernière lecture de blackout_status (uptime), et lecture en cours. */
    private long blackoutAsked;
    private boolean blackoutBusy;
    /** Écrans éteints : on relit l'état toutes les 5 s, quelqu'un a pu toucher le PC. */
    private static final long BLACKOUT_READ_MS = 5000;
    private final Runnable blackoutTick = this::tickBlackout;

    // --- Minuterie d'alimentation ---
    /** La minuterie du PC : son action (shutdown, restart, sleep) ou null, son échéance (horloge du téléphone) et sa durée. */
    private String timerAction;
    private long timerDue;
    private long timerTotal;
    /** \\TIMER coché, par carte, et les minutes choisies (les mêmes pour les trois cartes). */
    private final Map<String, Boolean> timerOn = new HashMap<>();
    private int timerMinutes = DEFAULT_MINUTES;
    /** ABORT : début du maintien (-1 : rien). */
    private long abortStart = -1;
    private Sfx.Playing abortSound;
    private final Runnable timerTick = this::tickTimer;

    // --- BSOD ---
    /** Le faux écran bleu du PC : affiché ou non, depuis quand (horloge du téléphone), sur combien d'écrans. */
    private boolean bsodUp;
    private long bsodSince;
    private int bsodScreens;
    /** Dernière lecture de bsod_status (uptime) : relue toutes les 5 s, pour voir un Échap sur le PC. */
    private long bsodAsked;
    private static final long BSOD_CHECK_MS = 5000;
    private final Runnable bsodTick = this::tickBsod;
    private final Runnable abortTick = new Runnable() {
        @Override
        public void run() {
            if (abortStart < 0) return;
            float p = Math.min(1, (SystemClock.uptimeMillis() - abortStart) / (float) Timing.HOLD_MS);
            stage.aborting(p);
            if (p < 1) {
                handler.postDelayed(this, Timing.FRAME_MS);
                return;
            }
            abortStart = -1;
            abortTimer();
        }
    };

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
        Runs.screen = this;
        stage = new CommandStage(this, this);
        stage.abort().setOnTouchListener(this::touchAbort);
        stage.view().setOnTouchListener(new StageTouch(this, this));
        setPage(stage.view());
        menu = new SimpleMenu(this, stage, agent.name, this);
        buildCards();
        show(true);
        // On arrive sur le menu des commandes ; une commande choisie ouvre sa page
        openMenu();
        if (saved == null && getIntent().getBooleanExtra(EXTRA_INTRO, false) && Prefs.openingStyle(this) != 0 && !Pixels.calm(this) && menu.isOpen()) {
            playIntro();
        }
    }

    /** Animation d'ouverture : les lignes de connexion sur le noir, puis le menu se dévoile (iris ou onde) en se déchiffrant. */
    private void playIntro() {
        int style = Prefs.openingStyle(this);
        final com.nexus.mobile.widget.IntroOverlay intro = new com.nexus.mobile.widget.IntroOverlay(this, style, agent.name, Ui.mono(this));
        // Appelés pendant un dessin : on agit juste après
        intro.setReveal(() -> root.post(menu::intro));
        intro.setDone(() -> root.post(() -> root.removeView(intro)));
        root.addView(intro, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        // Au cas où aucune image ne serait dessinée (écran éteint) : le menu vient quand même
        handler.postDelayed(intro::finish, com.nexus.mobile.widget.IntroOverlay.total(style) + Timing.FRAME_MS * 2);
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
        arrive(false);
    }

    /** Affiche le PC et la carte courante, au repos. */
    private void show(boolean glitch) {
        generation++;
        leaveRun();
        state = State.IDLE;
        lastCommand = null;
        stage.setAgent(agent);
        if (menu != null) menu.setStatus(stage.agentStatus(), stage.agentTrouble());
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
        if (timerFor(card)) tickTimer();
        if (bsodUp) tickBsod();
        if (card.is(CommandIds.BLACKOUT)) {
            showBlackout();
            tickBlackout();
        }
        stage.nowPlaying(MEDIA_CARDS.contains(card.def.id), nowPlaying);
        if (MEDIA_CARDS.contains(card.def.id)) askNowPlaying();
        Catalogue.Parameter param = card.input();
        if (param != null && param.is(Catalogue.Parameter.PERCENT)) showLevel(card);
        if (param != null && param.is(Catalogue.Parameter.AUDIO_DEVICE)) {
            showOutputs(card);
            loadOutputs(card);
        }
        if (param != null && param.is(Catalogue.Parameter.SCREENS)) ScreenChoice.attach(this, agent, stage.screens(), this::needOneScreen);
    }

    private CommandStage.CardState stateOf(Card card) {
        CommandStage.CardState state = new CommandStage.CardState();
        state.draft = drafts.get(card.key);
        state.file = files.get(card.key);
        state.toPhone = toPhone(card);
        state.autoDetails = Prefs.autoDetails(this, card.key);
        state.openPage = Prefs.openPage(this, card.def.id);
        state.console = Prefs.shellConsole(this);
        state.smiler = Prefs.screamerSmiler(this);
        if (card.sendsClipboard() && !state.toPhone) state.clipboard = PhoneClipboard.read(this);
        state.timerOn = Boolean.TRUE.equals(timerOn.get(card.key));
        state.minutes = timerMinutes;
        Catalogue.Parameter param = card.input();
        if (param != null && param.is(Catalogue.Parameter.MINUTES) && timerAction != null && !timerFor(card)) {
            state.timerWarning = "replaces the " + timerAction + " set for " + clock(timerDue);
        }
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
    public void onTimer(boolean on) {
        Card card = card();
        if (card == null) return;
        Sfx.select(this);
        timerOn.put(card.key, on);
        stage.timerChanged(card, on, timerMinutes, Prefs.holdToRun(this, card.def));
    }

    @Override
    public void onMinutes(int minutes) {
        Card card = card();
        timerMinutes = minutes;
        if (card != null) stage.timerChanged(card, true, minutes, Prefs.holdToRun(this, card.def));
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
    public void onConsole(boolean on) {
        if (card() == null || state == State.RUNNING) return;
        Prefs.setShellConsole(this, on);
        show(false);
    }

    @Override
    public void onFace(boolean smiler) {
        Prefs.setScreamerSmiler(this, smiler);
    }

    /** SHELL en mode CONSOLE : l'icône ouvre la console au lieu d'envoyer. */
    private boolean console(Card card) {
        return card != null && card.is(CommandIds.SHELL) && Prefs.shellConsole(this);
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
        if (shown == null) return;
        Runs.Entry entry = card == null ? null : Runs.get(agent.id, card.key);
        if (entry != null && entry.command == shown) Runs.remove(entry);
        sheet().show(shown);
    }

    /**
     * LAST RUN : la poignée des détails montre le dernier lancement de la carte, gardé par le
     * serveur (sauf les applications, qui partagent une même commande).
     */
    private void showLastRun(final Card card) {
        Command known = lastRuns.get(card.key);
        if (known != null) {
            stage.lastRun(known.isFailed());
            prefill(card, known);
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
                if (mine == generation && state == State.IDLE && card() == card && !isFinishing()) {
                    stage.lastRun(lastRuns.get(card.key).isFailed());
                    prefill(card, lastRuns.get(card.key));
                }
            }

            @Override
            public void failed(ApiException error) {
                lastRunAsked.remove(card.key);
                handleRevoked(error);
            }
        });
    }

    /**
     * Dernière saisie : une commande à saisir (hôte, message, lien…) repart de ce qui a été
     * envoyé la dernière fois, lu dans son LAST RUN. Pas le volume ni les écrans (ils viennent
     * du PC), ni un texte privé, Clipboard ou Shell (le serveur n'en garde que la longueur). Ce qu'on a déjà tapé gagne.
     */
    private void prefill(Card card, Command run) {
        Catalogue.Parameter param = card.input();
        if (param == null || param.is(Catalogue.Parameter.PERCENT) || param.is(Catalogue.Parameter.SCREENS)
                || param.is(Catalogue.Parameter.MINUTES) || param.is(Catalogue.Parameter.AUDIO_DEVICE) || param.secret) return;
        if (drafts.containsKey(card.key)) return;
        String value = run.parameters.optString(param.name, "");
        if (value.isEmpty()) return;
        drafts.put(card.key, value);
        stage.prefill(value);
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
        return state != State.RUNNING && card() != null && agent.isOnline() && !stage.counting();
    }

    @Override
    public boolean onIcon(float x, float y) {
        return stage.onIcon(x, y);
    }

    @Override
    public void pressed(boolean down) {
        // Sans animations : pas d'écran inversé, mais le maintien marche
        stage.paint(down && !Pixels.calm(this));
        Card card = card();
        if (down) {
            holdSent = false;
            if (card != null && !console(card) && Prefs.holdToRun(this, card.def) && !bsodShown(card) && state != State.RUNNING && agent.isOnline()) startHold(card);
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
        // Le menu s'est ouvert sous le doigt (commande disparue) : rien ne part
        if (menuOpen()) return;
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
        Haptics.tick(stage.view());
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
        if (state == State.RUNNING || stage.counting()) return;
        if (bsodShown(card)) {
            // Affiché : un simple toucher le ferme
            closeBsod();
            return;
        }
        if (console(card)) {
            // Ouvrir une page ne change rien sur le PC : un simple toucher suffit
            Sfx.select(this);
            startActivity(new Intent(this, ConsoleActivity.class).putExtra(ConsoleActivity.EXTRA_ID, agent.id));
            return;
        }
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
        // HOWLER ne s'envoie pas : c'est le visage par défaut, et un agent d'avant 0.17.0 refuse « face »
        Catalogue.Parameter face = card.def.parameter(Catalogue.Parameter.FACE);
        if (face != null && Prefs.screamerSmiler(this)) put(params, face.name, CommandSheet.SMILER);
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
        } else if (param != null && param.is(Catalogue.Parameter.AUDIO_DEVICE)) {
            // OUTPUT : l'icône bascule vers la ligne au bord cyan (la suivante, ou celle touchée)
            JSONObject output = chosenOutput();
            if (output == null) {
                stage.notice(OUTPUTS_SEEN.get(agent.id) == null ? "still reading the outputs" : "no other output to switch to");
                return;
            }
            put(params, param.name, output.optString("id", ""));
        } else if (param != null && param.is(Catalogue.Parameter.MINUTES)) {
            if (Boolean.TRUE.equals(timerOn.get(card.key))) put(params, param.name, String.valueOf(timerMinutes));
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
        leaveRun();
        state = State.RUNNING;
        generation++;
        lastCommand = null;
        stage.sending(true);
        current = new Runs.Entry(agent.id, card(), def, params);
        Runs.put(current);
        current.run = file != null ? CommandRun.upload(this, agent, def, file, current) : CommandRun.send(this, agent, def, params, current);
        watch(current, Timing.COMMAND_LOADER_AFTER_MS);
    }

    /** Pas de réponse après 1 s : le chargeur prend la place de l'icône, avec le temps écoulé. */
    private void watch(final Runs.Entry entry, long delay) {
        final int mine = generation;
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mine != generation || state != State.RUNNING || entry != current || entry.run == null) return;
                stage.showLoader();
                stage.waiting(entry.def, entry.params, entry.run.elapsed(), entry.run.phase(), entry.run.uploaded());
                handler.postDelayed(this, Timing.CLOCK_TICK_MS);
            }
        }, delay);
    }

    /** La page montre autre chose : la commande continue, son résultat attendra dans le menu. */
    private void leaveRun() {
        if (current != null && current.run != null) current.run.setAway(true);
        current = null;
        arriving = false;
    }

    /**
     * La page d'une carte vient de s'ouvrir. Une commande qui tourne encore y reprend son chargeur ;
     * une commande finie s'y montre comme si on était resté, si on a touché sa case (tapped). En
     * glissant d'une page à l'autre, LAST RUN suffit : rien ne s'ouvre tout seul.
     */
    private void arrive(boolean tapped) {
        final Runs.Entry entry = card() == null || !agent.isOnline() ? null : Runs.get(agent.id, card().key);
        if (entry == null || (entry.over && !tapped)) return;
        current = entry;
        arriving = true;
        state = State.RUNNING;
        if (entry.run != null) entry.run.setAway(false);
        // Le temps que la case du menu rejoigne la page (SimpleMenu.travel)
        long travel = tapped && !Pixels.calm(this) ? Timing.MENU_FLASH_MS + Timing.MENU_GROW_MS + 2 * Timing.FRAME_MS : 0;
        final int mine = generation;
        handler.postDelayed(() -> {
            if (mine != generation || entry != current) return;
            arriving = false;
            if (entry.over) {
                deliver(entry);
                return;
            }
            stage.sending(false);
            watch(entry, Math.max(0, Timing.COMMAND_LOADER_AFTER_MS - entry.run.elapsed()));
        }, travel);
    }

    /** Montre la fin de la commande de cette page. */
    private void deliver(Runs.Entry entry) {
        Runs.remove(entry);
        current = null;
        if (entry.isFailed()) failed(entry.code, entry.message, entry.command);
        else succeeded(entry.command);
    }

    String agentId() {
        return agentId;
    }

    /** Une commande de ce PC a fini (Runs). Vrai si l'écran le montre déjà : pas de message en plus. */
    boolean ended(Runs.Entry entry) {
        if (entry == current) {
            if (!arriving) deliver(entry);
            return true;
        }
        Command command = entry.command;
        if (command != null) lastRuns.put(entry.key, command);
        if (command != null && !command.isFailed()) {
            JSONObject result = command.result instanceof JSONObject ? (JSONObject) command.result : new JSONObject();
            if (CommandIds.BSOD.equals(command.cmdId)) setBsod(result, false);
            if (CommandIds.BLACKOUT.equals(command.cmdId)) {
                setBlackout(result);
                tickBlackout();
            }
            if (isPower(command.cmdId)) setTimer(result.optJSONObject("timer"));
        }
        tickRuns();
        return resumed && menu.shows(cardAt(entry.key));
    }

    private int cardAt(String key) {
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).key.equals(key)) return i;
        return -1;
    }

    /** Le menu : bord cyan et temps écoulé des commandes qui tournent, DONE ou FAILED des finies. */
    private void tickRuns() {
        handler.removeCallbacks(runsTick);
        Map<Integer, String> running = new HashMap<>();
        Map<Integer, Boolean> over = new HashMap<>();
        for (Runs.Entry entry : Runs.of(agentId)) {
            int at = cardAt(entry.key);
            if (at < 0 || entry == current) continue;
            if (entry.over) {
                if (!Runs.isState(entry.command)) over.put(at, entry.isFailed());
            } else if (entry.run != null) {
                running.put(at, Tags.of(elapsedShort(entry.run.elapsed())));
            }
        }
        menu.runs(running, over);
        if (resumed && !running.isEmpty()) handler.postDelayed(runsTick, SECOND_MS);
    }

    private void succeeded(Command command) {
        state = State.RESULT;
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
        if (CommandIds.BSOD.equals(command.cmdId) && result != null) {
            // Affiché : après la case cyan, le bord cyan et le temps écoulé
            setBsod(result, false);
            final int mine = generation;
            handler.postDelayed(() -> {
                if (mine == generation && state == State.RESULT) show(false);
            }, Timing.GRANTED_MS);
            return;
        }
        if (result != null && result.optJSONObject("timer") != null) {
            // La minuterie est posée : après la case cyan, l'hexagone devient l'horloge
            setTimer(result.optJSONObject("timer"));
            final int mine = generation;
            handler.postDelayed(() -> {
                if (mine == generation && state == State.RESULT) show(false);
            }, Timing.GRANTED_MS);
            return;
        }
        if (CommandIds.BLACKOUT.equals(command.cmdId) && result != null) {
            // Après la case cyan, la page montre le nouvel état des écrans
            setBlackout(result);
            final int mine = generation;
            handler.postDelayed(() -> {
                if (mine == generation && state == State.RESULT) show(false);
            }, Timing.GRANTED_MS);
            autoOpen(command);
            return;
        }
        if (isPower(command.cmdId)) setTimer(null);
        if (CommandIds.AUDIO_OUTPUT_SET.equals(command.cmdId) && card() != null) {
            outputChoice = null;
            final Card shown = card();
            handler.postDelayed(() -> {
                if (card() == shown) loadOutputs(shown);
            }, Timing.GRANTED_MS);
        }
        // Média : le nouveau morceau ou l'état se voient tout de suite
        if (MEDIA_CARDS.contains(command.cmdId)) handler.postDelayed(this::askNowPlaying, NOW_PLAYING_AFTER_MS);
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

    // --- Sortie audio ------------------------------------------------------------------------

    /** OUTPUT : relit les sorties du PC ; la liste se met à jour sur place. */
    private void loadOutputs(final Card card) {
        if (!agent.commands.contains(CommandIds.AUDIO_OUTPUTS)) return;
        Runner.run(this, agent.id, CommandIds.AUDIO_OUTPUTS, null, (command, error) -> {
            if (card() != card || state == State.RUNNING) return;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) {
                stage.notice(command == null ? "server unreachable" : "cannot read the outputs");
                return;
            }
            JSONArray list = ((JSONObject) command.result).optJSONArray("outputs");
            OUTPUTS_SEEN.put(agent.id, list == null ? new JSONArray() : list);
            showOutputs(card);
        });
    }

    /** OUTPUT : dessine la liste connue (ou des lignes vides), avec la sortie choisie au bord cyan. */
    private void showOutputs(final Card card) {
        JSONArray list = OUTPUTS_SEEN.get(agent.id);
        JSONObject chosen = chosenOutput();
        stage.outputs(list, OUTPUT_BLANKS, chosen == null ? null : chosen.optString("id", ""),
                Prefs.holdToRun(this, card.def), output -> chooseOutput(card, output));
    }

    /**
     * La sortie que l'icône choisira : celle touchée si elle existe encore et n'est pas déjà
     * l'actuelle, sinon la suivante après l'actuelle (toucher l'icône encore et encore fait le tour).
     */
    private JSONObject chosenOutput() {
        JSONArray list = OUTPUTS_SEEN.get(agent.id);
        if (list == null || list.length() < 2) return null;
        int current = -1;
        for (int i = 0; i < list.length(); i++) {
            JSONObject output = list.optJSONObject(i);
            if (output == null) continue;
            if (output.optBoolean("default", false)) current = i;
            else if (output.optString("id", "").equals(outputChoice)) return output;
        }
        for (int step = 1; step <= list.length(); step++) {
            JSONObject output = list.optJSONObject((Math.max(current, 0) + step) % list.length());
            if (output != null && !output.optBoolean("default", false)) return output;
        }
        return null;
    }

    /** Toucher une ligne la choisit (bord cyan) ; c'est l'icône qui bascule. */
    private void chooseOutput(Card card, JSONObject output) {
        if (card() != card || state == State.RUNNING) return;
        if (output.optBoolean("default", false)) {
            stage.notice("already the output");
            return;
        }
        Sfx.select(this);
        outputChoice = output.optString("id", "");
        // Après un résultat, on revient au repos (la poignée DETAILS cède la place à l'invite)
        if (state == State.RESULT) show(false);
        else showOutputs(card);
    }

    // --- Now playing -----------------------------------------------------------------------

    @Override
    public void mediaShown() {
        askNowPlaying();
    }

    /** Le bandeau est-il à l'écran : onglet MEDIA du menu, ou page d'une commande média. */
    private boolean nowPlayingShown() {
        if (menuOpen()) return menu.onMedia();
        Card card = card();
        return card != null && MEDIA_CARDS.contains(card.def.id) && !stage.counting();
    }

    /** Toutes les 0,5 s : relit le PC toutes les 3 s, seulement quand le bandeau se voit. */
    private void tickNowPlaying() {
        handler.removeCallbacks(nowPlayingTick);
        if (!resumed) return;
        if (nowPlayingShown() && SystemClock.uptimeMillis() - nowPlayingAsked >= NOW_PLAYING_MS) askNowPlaying();
        handler.postDelayed(nowPlayingTick, NOW_PLAYING_CHECK_MS);
    }

    private void askNowPlaying() {
        if (nowPlayingBusy || !agent.isOnline() || !agent.commands.contains(CommandIds.NOW_PLAYING) || !nowPlayingShown()) return;
        nowPlayingBusy = true;
        nowPlayingAsked = SystemClock.uptimeMillis();
        Runner.run(this, agent.id, CommandIds.NOW_PLAYING, null, (command, error) -> {
            nowPlayingBusy = false;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) return;
            JSONObject result = (JSONObject) command.result;
            String state = result.optString("state", "");
            nowPlaying = state.isEmpty() || "null".equals(state) ? null : result;
            menu.nowPlaying(nowPlaying);
            Card card = card();
            if (card != null && MEDIA_CARDS.contains(card.def.id)) stage.nowPlaying(true, nowPlaying);
        });
    }

    // --- Minuterie d'alimentation -----------------------------------------------------------

    private static boolean isPower(String cmdId) {
        return "shutdown".equals(cmdId) || "restart".equals(cmdId) || "sleep".equals(cmdId);
    }

    /** Vrai si la minuterie en cours est celle de cette carte. */
    private boolean timerFor(Card card) {
        return card != null && timerAction != null && card.def.id.equals(timerAction) && timerDue > System.currentTimeMillis();
    }

    /** Lit la minuterie du PC (timer_status), au retour sur l'écran. */
    private void readTimer() {
        if (!agent.isOnline() || !agent.commands.contains(CommandIds.TIMER_STATUS)) return;
        Runner.run(this, agent.id, CommandIds.TIMER_STATUS, null, (command, error) -> {
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) return;
            String before = timerAction;
            setTimer((JSONObject) command.result);
            Card card = card();
            boolean mine = card != null && isPower(card.def.id);
            if (mine && state == State.IDLE && !menuOpen() && !java.util.Objects.equals(before, timerAction)) show(false);
        });
    }

    /** Une description { action, remaining_s, total_s } du PC, ou null : plus de minuterie. */
    private void setTimer(JSONObject timer) {
        handler.removeCallbacks(timerTick);
        String action = timer == null ? null : timer.optString("action", "");
        long remaining = timer == null ? 0 : timer.optLong("remaining_s", 0);
        if (action == null || action.isEmpty() || "null".equals(action) || remaining <= 0) {
            timerAction = null;
            menu.timer(-1, null);
            return;
        }
        timerAction = action;
        timerDue = System.currentTimeMillis() + remaining * SECOND_MS;
        timerTotal = Math.max(remaining, timer.optLong("total_s", remaining)) * SECOND_MS;
        tickTimer();
    }

    /** Chaque seconde : l'horloge de la carte, l'étiquette du menu ; à zéro, tout revient. */
    private void tickTimer() {
        handler.removeCallbacks(timerTick);
        if (timerAction == null) return;
        long left = timerDue - System.currentTimeMillis();
        int cardIndex = -1;
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).def.id.equals(timerAction)) cardIndex = i;
        if (left <= 0) {
            boolean shown = stage.counting();
            timerAction = null;
            menu.timer(-1, null);
            if (shown) show(false);
            return;
        }
        String time = countdown(left);
        menu.timer(cardIndex, Tags.of(time));
        Card card = card();
        if (timerFor(card) && state != State.RUNNING && abortStart < 0) {
            String at = (timerAction + " at " + clock(timerDue)).toUpperCase(Locale.ROOT);
            stage.countdown(time, Tags.PREFIX + at, timerTotal > 0 ? left / (float) timerTotal : 1, at, Math.max(0, timerTotal - left));
        }
        handler.postDelayed(timerTick, (left % SECOND_MS) + 1);
    }

    // --- Blackout -----------------------------------------------------------------------------

    /** { screens: "off", elapsed_s } ou { screens: "on", woken_s } (secondes depuis, ou null). */
    private void setBlackout(JSONObject status) {
        long now = System.currentTimeMillis();
        boolean off = "off".equals(status.optString("screens", ""));
        blackoutSince = off ? now - status.optLong("elapsed_s", 0) * SECOND_MS : -1;
        blackoutWoken = off || status.isNull("woken_s") ? -1 : now - status.optLong("woken_s", 0) * SECOND_MS;
    }

    /** La page BLACKOUT : écrans éteints (cyan), allumés (gris), ou rallumés sur le PC (rouge). */
    private void showBlackout() {
        long now = System.currentTimeMillis();
        if (blackoutSince >= 0) {
            stage.screens(true, Tags.PREFIX + "SCREENS OFF · " + elapsed(now - blackoutSince), Palette.CYAN,
                    "tap to turn them back on", "SCREENS OFF SINCE " + clock(blackoutSince), now - blackoutSince);
        } else if (blackoutWoken >= 0) {
            stage.screens(false, Tags.PREFIX + "WOKEN ON THE PC · " + clock(blackoutWoken), Palette.ALERTE_TEXTE,
                    "tap to turn them off again", null, -1);
        } else {
            stage.screens(false, Tags.PREFIX + "SCREENS ON", Palette.BRUME, "tap to turn the screens off", null, -1);
        }
    }

    /** Chaque seconde, écrans éteints ou page BLACKOUT ouverte : temps écoulé, case du menu, relecture. */
    private void tickBlackout() {
        handler.removeCallbacks(blackoutTick);
        int cardIndex = -1;
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).is(CommandIds.BLACKOUT)) cardIndex = i;
        boolean off = blackoutSince >= 0;
        menu.blackout(off ? cardIndex : -1, off ? Tags.of("OFF " + elapsed(System.currentTimeMillis() - blackoutSince)) : null);
        Card card = card();
        boolean here = card != null && card.is(CommandIds.BLACKOUT) && !menuOpen();
        if (here && state == State.IDLE && agent.isOnline()) showBlackout();
        if (!resumed || !(off || here)) return;
        if (SystemClock.uptimeMillis() - blackoutAsked >= BLACKOUT_READ_MS) readBlackout();
        handler.postDelayed(blackoutTick, SECOND_MS);
    }

    private void readBlackout() {
        if (blackoutBusy || !agent.isOnline() || !agent.commands.contains(CommandIds.BLACKOUT_STATUS)) return;
        blackoutBusy = true;
        blackoutAsked = SystemClock.uptimeMillis();
        Runner.run(this, agent.id, CommandIds.BLACKOUT_STATUS, null, (command, error) -> {
            blackoutBusy = false;
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) return;
            setBlackout((JSONObject) command.result);
            tickBlackout();
        });
    }

    /** 2:14, ou 1:05:00 au-delà d'une heure. */
    private static String elapsed(long ms) {
        long s = Math.max(0, ms) / SECOND_MS;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** 29:41, ou 1:05:00 au-delà d'une heure. */
    private static String countdown(long ms) {
        long s = (ms + SECOND_MS - 1) / SECOND_MS;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60);
    }

    private static String clock(long when) {
        return new java.text.SimpleDateFormat("HH:mm", Locale.ROOT).format(new java.util.Date(when));
    }

    // --- BSOD -----------------------------------------------------------------------------------

    /** Vrai si cette carte est celle du BSOD et qu'il est affiché sur le PC. */
    private boolean bsodShown(Card card) {
        return bsodUp && card != null && CommandIds.BSOD.equals(card.def.id);
    }

    /** Lit l'état du faux écran bleu (bsod_status). */
    private void readBsod() {
        if (!agent.isOnline() || !agent.commands.contains(CommandIds.BSOD_STATUS)) return;
        bsodAsked = SystemClock.uptimeMillis();
        Runner.run(this, agent.id, CommandIds.BSOD_STATUS, null, (command, error) -> {
            if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) return;
            setBsod((JSONObject) command.result, true);
        });
    }

    /** Une description { up, elapsed_s, screens } du PC. fromPc : lue sur le PC, pas après un envoi d'ici. */
    private void setBsod(JSONObject result, boolean fromPc) {
        boolean was = bsodUp;
        bsodUp = result.optBoolean("up", false);
        if (bsodUp) {
            bsodSince = System.currentTimeMillis() - result.optLong("elapsed_s", 0) * SECOND_MS;
            bsodScreens = result.optInt("screens", 0);
        }
        if (was && !bsodUp && fromPc) {
            // Fermé sur le PC (Échap, Alt+F4) : le bord redevient gris, l'étiquette rouge dit quand
            menu.bsod(-1, null);
            Card card = card();
            if (card != null && CommandIds.BSOD.equals(card.def.id) && state == State.IDLE && !menuOpen()) {
                stage.stoppedOnPc(Tags.PREFIX + "CLOSED ON THE PC · " + clock(System.currentTimeMillis()), "hold the icon to run it again");
            }
        }
        tickBsod();
    }

    /** Chaque seconde : le temps écoulé sur la carte et dans le menu ; l'état du PC relu toutes les 5 s. */
    private void tickBsod() {
        handler.removeCallbacks(bsodTick);
        if (!bsodUp) {
            menu.bsod(-1, null);
            return;
        }
        long elapsed = Math.max(0, System.currentTimeMillis() - bsodSince);
        int cardIndex = -1;
        for (int i = 0; i < cards.size(); i++) if (cards.get(i).def.id.equals(CommandIds.BSOD)) cardIndex = i;
        menu.bsod(cardIndex, Tags.of("ON " + elapsedShort(elapsed)));
        if (bsodShown(card()) && state == State.IDLE && holdStart < 0) {
            String legend = "FAKE CRASH · " + (bsodScreens > 0 ? Format.plural(bsodScreens, "screen").toUpperCase(Locale.ROOT) + " · " : "") + "TAP TO CLOSE";
            stage.live("ON SCREEN", legend, elapsed);
        }
        if (resumed && SystemClock.uptimeMillis() - bsodAsked >= BSOD_CHECK_MS) readBsod();
        handler.postDelayed(bsodTick, SECOND_MS - elapsed % SECOND_MS);
    }

    /** Un toucher sur l'hexagone pendant le BSOD : bsod_close. */
    private void closeBsod() {
        Sfx.released(this);
        state = State.RUNNING;
        Runner.run(this, agent.id, CommandIds.BSOD_CLOSE, null, (command, error) -> {
            state = State.IDLE;
            if (command == null || command.isFailed()) {
                Sfx.failure(this);
                stage.notice(command == null ? "server unreachable" : command.errorCode + (command.errorMessage == null ? "" : " · " + command.errorMessage));
                return;
            }
            bsodUp = false;
            menu.bsod(-1, null);
            show(false);
        });
    }

    /** 0:42, ou 1:05:00 au-delà d'une heure. */
    private static String elapsedShort(long ms) {
        long s = ms / SECOND_MS;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /** ABORT : seul le losange compte, tenu 0,5 s ; lâché ou quitté avant, rien ne part. */
    private boolean touchAbort(android.view.View v, android.view.MotionEvent event) {
        switch (event.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                if (!stage.abort().inside(event.getX(), event.getY()) || state == State.RUNNING) return false;
                abortStart = SystemClock.uptimeMillis();
                abortSound = Sfx.hold(this);
                handler.post(abortTick);
                return true;
            case android.view.MotionEvent.ACTION_MOVE:
                if (stage.abort().inside(event.getX(), event.getY())) return true;
                // Sorti du losange : annulé, comme un doigt levé
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                if (abortStart >= 0) {
                    abortStart = -1;
                    handler.removeCallbacks(abortTick);
                    if (abortSound != null) abortSound.stop();
                    stage.aborting(-1);
                }
                return true;
            default:
                return true;
        }
    }

    private void abortTimer() {
        state = State.RUNNING;
        Runner.run(this, agent.id, CommandIds.TIMER_ABORT, null, (command, error) -> {
            state = State.IDLE;
            boolean gone = command != null && (!command.isFailed() || "NO_TIMER".equals(command.errorCode));
            if (!gone) {
                Sfx.failure(this);
                stage.aborting(-1);
                stage.notice(command == null ? "server unreachable" : command.errorCode + (command.errorMessage == null ? "" : " · " + command.errorMessage));
                tickTimer();
                return;
            }
            Sfx.granted(this);
            setTimer(null);
            show(false);
            stage.notice("timer aborted");
        });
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
        readTimer();
        readBsod();
        readBlackout();
        tickNowPlaying();
        loadRoutines();
        tickRuns();
    }

    // --- Routines -------------------------------------------------------------------------------

    /** Relit les routines du PC (une routine a pu être créée, changée ou supprimée). */
    private void loadRoutines() {
        Session.api().get(this, com.nexus.mobile.data.Routine.PATH + "?agent_id=" + android.net.Uri.encode(agentId), new Api.Callback() {
            @Override
            public void done(JSONObject body) {
                routines.clear();
                routines.addAll(com.nexus.mobile.data.Routine.list(body));
                List<String> names = new ArrayList<>();
                List<Boolean> held = new ArrayList<>();
                for (com.nexus.mobile.data.Routine routine : routines) {
                    names.add(routine.name);
                    held.add(routine.held(SimpleActivity.this, Session.catalogue()));
                }
                menu.setRoutines(names, held);
            }

            @Override
            public void failed(ApiException error) {
                handleRevoked(error);
            }
        });
    }

    @Override
    public void routinePicked(int position) {
        if (position < 0) {
            RoutineEditActivity.open(this, new com.nexus.mobile.data.Routine(agentId));
        } else if (position < routines.size()) {
            RoutineActivity.open(this, routines.get(position));
        }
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
        leaveRun();
        if (Runs.screen == this) Runs.screen = null;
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
                    String open = card() == null ? null : card().key;
                    if (changed) {
                        buildCards();
                        if (menuOpen()) refillMenu();
                    }
                    boolean gone = open != null && (card() == null || !card().key.equals(open));
                    if (gone && holdStart >= 0) cancelHold(null);
                    // Pendant la frappe, redessiner la carte ferait perdre le focus au champ
                    if (changed || !stage.typing()) show(changed);
                    else stage.setAgent(agent);
                    if (gone && !menuOpen()) {
                        // La commande affichée n'existe plus : au menu, pas sur une autre commande
                        chosen = false;
                        openMenu();
                    }
                } else {
                    stage.setAgent(agent);
                }
                menu.setStatus(stage.agentStatus(), stage.agentTrouble());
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
        // Une commande tourne encore : sa page revient au repos, elle continue dans le menu
        if (current != null) show(false);
        menu.open(Session.catalogue(), agent, cards, chosen ? index : -1, stage.agentStatus(), stage.agentTrouble());
        // La minuterie : le menu reconstruit ses cases, le temps restant y revient
        tickTimer();
        tickBlackout();
        tickRuns();
    }

    /** Les cartes ont changé, menu ouvert : ses cases portent leur rang, elles doivent suivre. */
    private void refillMenu() {
        menu.fill(Session.catalogue(), cards, -1);
        tickTimer();
        tickBlackout();
        tickBsod();
        tickRuns();
    }

    @Override
    public void picked(int picked) {
        chosen = true;
        index = picked;
        // Sans brouillage : la case du menu arrive et l'étiquette se complète (SimpleMenu.travel)
        show(false);
        arrive(true);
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
        if (menu.traveling()) return;
        if (!menuOpen() && card() != null && agent.isOnline()) {
            openMenu();
            menu.back(index);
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
