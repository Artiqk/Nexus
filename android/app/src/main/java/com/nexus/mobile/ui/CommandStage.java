package com.nexus.mobile.ui;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Catalogue;
import org.json.JSONObject;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Limits;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.widget.BigIconView;
import com.nexus.mobile.widget.RailSwitch;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.DiamondButton;
import com.nexus.mobile.widget.HexCheck;
import com.nexus.mobile.widget.TimerBar;
import com.nexus.mobile.widget.HexLoader;
import com.nexus.mobile.widget.LevelSlider;
import com.nexus.mobile.widget.NowPlayingView;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.ScreenPicker;
import com.nexus.mobile.widget.SegmentBar;
import com.nexus.mobile.widget.Timing;

import java.util.Locale;

/**
 * La page d'une commande en affichage simple : le PC visé, la catégorie, l'icône en très grand
 * dans la case principale du fond (le chargeur prend sa place quand la réponse tarde), le nom
 * de la commande, ce qu'il faut saisir, une seule ligne d'état, la poignée DETAILS, et en bas
 * le rail RESULT IN : SCREEN | PANEL (avec AUTO), ou AUTO PANEL, et le compteur. Elle ne fait qu'afficher : SimpleActivity décide.
 */
final class CommandStage {

    /** Ce que la page signale à l'écran qui la porte. */
    interface Listener {
        void onDraft(String text);

        void onLevel(int level);

        void onAutoDetails(boolean on);

        /** SCREEN (vrai) ou PANEL (faux), pour une commande qui a sa propre page. */
        void onOpenPage(boolean on);

        void onDirection(boolean toPhone);

        /** SHELL : le rail MODE, RUN (faux) ou CONSOLE (vrai). */
        void onConsole(boolean on);

        /** SCREAMER : le rail FACE, HOWLER (faux) ou SMILER (vrai). */
        void onFace(boolean smiler);

        void onChooseFile();

        void onDetails();

        /** La touche « Envoyer » du clavier. */
        void onSubmit();

        /** Minuterie d'alimentation : la case \\TIMER. */
        void onTimer(boolean on);

        /** Minuterie d'alimentation : le curseur des minutes. */
        void onMinutes(int minutes);
    }

    /** Ce qui change d'une carte à l'autre, gardé par SimpleActivity. */
    static final class CardState {
        String draft;
        Upload.Picked file;
        boolean toPhone;
        boolean autoDetails;
        /** Commande à page : l'ouvrir au résultat (SCREEN) plutôt que rester sur le volet (PANEL). */
        boolean openPage;
        /** Le texte du presse-papiers du téléphone (CLIPBOARD), ou null. */
        String clipboard;
        /** Minuterie d'alimentation : case cochée, minutes choisies, et l'avertissement « remplace » ou null. */
        boolean timerOn;
        int minutes;
        String timerWarning;
        /** SHELL : le rail MODE sur CONSOLE (l'icône ouvre la console, pas de champ). */
        boolean console;
        /** SCREAMER : le rail FACE sur SMILER. */
        boolean smiler;
    }

    // --- Tailles ---
    private static final float PC_NAME_SP = 30;
    private static final float CATEGORY_SP = 22;
    private static final float LABEL_SP = 34;
    private static final float INPUT_SP = 19;
    private static final int STATUS_LINES = 2;
    /** Le temps restant dans l'hexagone : gros, il doit se lire de loin (plus petit au-delà d'une heure). */
    private static final float CLOCK_SP = 84;
    private static final float CLOCK_LONG_SP = 60;
    private static final float PLAYING_TOP_DP = 10;
    private static final float OUTPUT_PAD_DP = 10;
    private static final float OUTPUT_LINE_DP = 1;
    /** Bord cyan de la sortie que l'icône choisira. */
    private static final float OUTPUT_PICKED_DP = 2;
    private static final float OUTPUT_ICON_DP = 18;
    private static final float OUTPUT_GAP_DP = 6;
    private static final float MINUTES_BIG_DP = 34;
    static final int MINUTES_MIN = 5;
    static final int MINUTES_MAX = 180;
    static final int MINUTES_STEP = 5;
    private static final int ICON_DP = 176;
    private static final int SIDE_DP = 20;
    private static final int HEADER_TOP_DP = 12;
    private static final int HEADER_END_DP = 16;
    private static final int HEADER_BOTTOM_DP = 4;
    private static final int CATEGORY_TOP_DP = 14;
    private static final int LABEL_TOP_DP = 4;
    private static final int INPUT_TOP_DP = 12;
    private static final int PASTE_TOP_DP = 8;
    private static final float PASTE_SP = 13;
    private static final int STATUS_TOP_DP = 8;
    private static final int BAR_TOP_DP = 8;
    private static final int FILE_PAD_DP = 14;
    private static final int FILE_PAD_V_DP = 12;
    /** Place de la ligne d'état et de la poignée : la page ne saute pas d'un état à l'autre. */
    private static final int FEEDBACK_DP = 96;
    private static final int BOTTOM_PAD_DP = 6;
    /** La rangée du bas garde cette hauteur, quoi qu'elle montre. */
    private static final int BOTTOM_ROW_DP = 46;
    /** Un champ sans limite dans le catalogue. */
    private static final int INPUT_MAX = 2000;
    /** L'icône glisse d'autant quand on change de commande. */
    private static final int SWAP_DP = 36;
    private static final float OPAQUE = 1f;
    /** Du menu à la commande : le nom est écrit un peu avant l'arrivée, la catégorie grise à 30 %. */
    private static final float TYPE_AHEAD = 1.4f;
    private static final float GREY_AT = 0.3f;
    /** Échec : nombre de changements d'état de l'icône rouge (deux clignements). */
    private static final int FAILURE_BLINKS = 4;

    private static final String TAP_TO_RUN = "tap the icon to run";
    private static final String HOLD_TO_RUN = "hold the icon to run";
    private static final String AUTO_DETAILS = "AUTO PANEL";
    /** Le mot de la barre-minuteur pendant une minuterie d'alimentation. */
    private static final String COUNTDOWN = "COUNTDOWN";
    private static final String BLACKOUT = "BLACKOUT";
    private static final String AUTO = "AUTO";
    private static final float TOGGLE_GAP_DP = 10;
    /** Le rail du sens de l'échange (CLIPBOARD, TRANSFER). */
    private static final float DIRECTION_DP = 220;
    private static final String DETAILS = "DETAILS";
    private static final String FAILED_DETAILS = "FAILED · DETAILS";
    private static final String LAST_RUN = "LAST RUN";
    private static final String LAST_RUN_FAILED = "LAST RUN · FAILED";

    private final NexusActivity activity;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final FrameLayout root;
    private final HexBackdrop backdrop;
    private final GlitchTextView pcName;
    private final TextView pcStatus;
    private final TextView category;
    private final View center;
    private final BigIconView icon;
    private final HexLoader loader;
    private final GlitchTextView label;
    private final RailSwitch direction;
    /** SHELL : MODE RUN | CONSOLE, sous le titre. */
    private final RailSwitch mode;
    /** SCREAMER : FACE HOWLER | SMILER, à la même place. */
    private final RailSwitch face;
    private final EditText input;
    /** OPEN_URL : colle le lien du presse-papiers du téléphone dans le champ. */
    private final TextView paste;
    private final LevelSlider level;
    private final HexCheck timerBox;
    /** Le curseur des minutes et la case : même place cochée ou non, rien ne bouge. */
    private final FrameLayout timerRow;
    private final LevelSlider minutes;
    private final View clock;
    private final TextView clockTime;
    private final TextView clockAt;
    private final DiamondButton abort;
    private final NowPlayingView playing;
    /** OUTPUT : une ligne par sortie audio du PC, celle par défaut en blanc. */
    private final LinearLayout outputs;
    /** « replaces the sleep set for 03:17 », ou null. */
    private String timerWarning;
    private final ScreenPicker screens;
    private final TextView fileRow;
    private final TextView status;
    /** Un état en direct est affiché (live) : le bord cyan et la barre-minuteur. */
    private boolean live;
    private final SegmentBar bar;
    private final TimerBar timerBar;
    private final View handle;
    private final TextView handleArrow;
    private final TextView handleTitle;
    private final TextView handleHint;
    private final HexCheck autoDetails;
    /** RESULT IN : SCREEN | PANEL, pour les commandes qui ont leur propre page. */
    private final RailSwitch pageToggle;
    private final TextView counter;
    /** La rangée du bas (rail, AUTO) : la barre-minuteur se centre au-dessus. */
    private final View bottomRow;
    /** L'étiquette « \\POWER\RESTART » de la carte affichée, et la longueur de « \\POWER » ; null hors d'une carte. */
    private CharSequence path;
    private int pathHead;
    /** Couleur normale de la ligne d'état (hors écran inversé). */
    private int statusColor = Palette.BRUME;
    /** La poignée des détails annonce un échec (en rouge). */
    private boolean handleFailed;
    private boolean online;
    /** Change à chaque nouvel état : une animation d'un ancien état s'arrête. */
    private int generation;

    CommandStage(NexusActivity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
        root = new FrameLayout(activity);
        LinearLayout column = Ui.column(activity);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        int side = dp(SIDE_DP);

        // En haut, sans fond (il s'inverse avec l'écran) : le PC visé.
        // Pas de flèche : le geste retour d'Android ramène au menu.
        LinearLayout top = Ui.row(activity);
        top.setPadding(side, dp(HEADER_TOP_DP), dp(HEADER_END_DP), dp(HEADER_BOTTOM_DP));
        LinearLayout who = Ui.column(activity);
        pcName = glitchTitle(PC_NAME_SP);
        pcName.setIdle(false);
        pcName.setSingleLine(true);
        pcName.setEllipsize(TextUtils.TruncateAt.END);
        who.addView(pcName, Ui.wrap());
        pcStatus = Ui.text(activity, "", TextSize.NOTE, Palette.BRUME);
        who.addView(pcStatus, Ui.wrap());
        top.addView(who, Ui.weight(1));
        // Le compteur (08/24) tout en haut à droite, sur la ligne du nom du PC
        counter = Ui.mono(activity, "", TextSize.SMALL, Palette.BRUME);
        top.addView(counter, Ui.wrap());
        column.addView(top, Ui.fill());

        // En haut : « \\NETWORK » en gris, puis le nom de la commande, noir sur blanc
        category = Ui.title(activity, "", CATEGORY_SP, Palette.BRUME);
        category.setGravity(Gravity.START);
        column.addView(category, sided(Ui.margins(Ui.fill(), activity, CATEGORY_TOP_DP, 0)));
        // La catégorie est maintenant dans l'étiquette (« \\NETWORK\SMAP ») : la ligne du dessus disparaît
        category.setVisibility(View.GONE);
        label = glitchTitle(LABEL_SP);
        Tags.style(label, LABEL_SP);
        column.addView(label, sided(Ui.margins(Ui.fill(), activity, LABEL_TOP_DP, 0)));
        // SHELL : MODE RUN | CONSOLE, sous le titre (en bas, la place est au rail RESULT IN)
        mode = new RailSwitch(activity, Ui.pixel(activity), Ui.mono(activity), "Mode", "MODE", "RUN", "CONSOLE");
        mode.setVisibility(View.GONE);
        mode.setListener(listener::onConsole);
        column.addView(mode, sided(Ui.margins(Ui.wrap(), activity, INPUT_TOP_DP, 0)));
        face = faceRail(activity);
        face.setVisibility(View.GONE);
        face.setListener(listener::onFace);
        column.addView(face, sided(Ui.margins(Ui.wrap(), activity, INPUT_TOP_DP, 0)));
        // Commandes média : ce qui joue sur le PC, sous le nom
        playing = new NowPlayingView(activity, Ui.mono(activity), Ui.bold(activity));
        playing.setVisibility(View.GONE);
        column.addView(playing, sided(Ui.margins(Ui.fill(), activity, PLAYING_TOP_DP, 0)));

        // L'icône, et le chargeur dans la même case principale quand la réponse tarde
        FrameLayout middle = new FrameLayout(activity);
        center = middle;
        icon = new BigIconView(activity);
        icon.setFill(OPAQUE);
        middle.addView(icon, new FrameLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER));
        loader = new HexLoader(activity);
        loader.setVisibility(View.GONE);
        middle.addView(loader, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        // Minuterie : l'hexagone devient l'horloge (temps restant, puis l'heure prévue en cyan)
        LinearLayout face = Ui.column(activity);
        face.setGravity(Gravity.CENTER_HORIZONTAL);
        clockTime = Ui.title(activity, "", CLOCK_SP, Palette.CRAIE);
        face.addView(clockTime, Ui.wrap());
        clockAt = Ui.mono(activity, "", TextSize.NOTE, Palette.CYAN);
        face.addView(clockAt, Ui.wrap());
        face.setVisibility(View.GONE);
        clock = face;
        middle.addView(face, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        column.addView(middle, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));


        // Minuterie : ABORT dans un losange rouge collé sous l'hexagone, sur les deux triangles du
        // pavage, comme l'écran HACK (tenu 0,5 s). Placé par-dessus la page : voir placeAbort().
        abort = new DiamondButton(activity, Ui.pixel(activity));
        abort.set("ABORT", Palette.ALERTE);
        abort.setContentDescription("Hold to abort the power timer");
        abort.setVisibility(View.GONE);

        // SHUT DOWN, RESTART, SLEEP : la case \\TIMER, puis le curseur des minutes
        timerBox = HexCheck.small(activity, Tags.of("TIMER"), Ui.pixel(activity));
        timerBox.setListener(listener::onTimer);
        minutes = new LevelSlider(activity, Ui.pixel(activity), Ui.mono(activity)).beside();
        minutes.setRange(MINUTES_MIN, MINUTES_MAX, MINUTES_STEP, " MIN", "Timer", MINUTES_BIG_DP);
        minutes.setListener(listener::onMinutes);
        timerRow = new FrameLayout(activity);
        timerRow.setVisibility(View.GONE);
        timerRow.addView(minutes);
        timerRow.addView(timerBox, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END));
        column.addView(timerRow, sided(Ui.margins(Ui.fill(), activity, -LevelSlider.BESIDE_OVERLAP_DP, 0)));

        outputs = Ui.column(activity);
        outputs.setVisibility(View.GONE);
        column.addView(outputs, sided(Ui.margins(Ui.fill(), activity, INPUT_TOP_DP, 0)));

        // CLIPBOARD, TRANSFER : le sens de l'échange
        direction = new RailSwitch(activity, Ui.pixel(activity), Ui.mono(activity), "Direction", "DIRECTION", "PHONE > PC", "PC > PHONE").width(DIRECTION_DP);
        direction.setVisibility(View.GONE);
        direction.setListener(listener::onDirection);
        LinearLayout.LayoutParams directionParams = Ui.margins(Ui.wrap(), activity, INPUT_TOP_DP, 0);
        directionParams.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(direction, directionParams);

        // Le paramètre se saisit ici, puis on touche l'icône pour envoyer
        input = Ui.field(activity, "", 0);
        input.setTypeface(Ui.mono(activity));
        input.setTextSize(INPUT_SP);
        input.setGravity(Gravity.CENTER);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_GO);
        input.setOnEditorActionListener((v, action, event) -> {
            hideKeyboard();
            listener.onSubmit();
            return true;
        });
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable text) {
                listener.onDraft(text.toString());
            }
        });
        input.setVisibility(View.GONE);
        column.addView(input, sided(Ui.margins(Ui.fill(), activity, INPUT_TOP_DP, 0)));

        paste = new TextView(activity);
        Tags.style(paste, PASTE_SP);
        paste.setText(Tags.of("PASTE"));
        paste.setVisibility(View.GONE);
        paste.setOnClickListener(v -> {
            String text = PhoneClipboard.read(activity);
            if (text == null) return;
            input.setText(text.trim());
            input.setSelection(input.getText().length());
        });
        LinearLayout.LayoutParams pasteParams = Ui.margins(Ui.wrap(), activity, PASTE_TOP_DP, 0);
        pasteParams.gravity = Gravity.CENTER_HORIZONTAL;
        column.addView(paste, pasteParams);

        // VOLUME : le curseur remplace le champ
        level = new LevelSlider(activity, Ui.pixel(activity), Ui.mono(activity)).beside();
        level.setVisibility(View.GONE);
        level.setListener(listener::onLevel);
        column.addView(level, sided(Ui.margins(Ui.fill(), activity, -LevelSlider.BESIDE_OVERLAP_DP, 0)));

        // SCREENSHOT : un hexagone numéroté par écran (caché s'il n'y en a qu'un)
        screens = new ScreenPicker(activity, Ui.pixel(activity));
        screens.setVisibility(View.GONE);
        column.addView(screens, Ui.margins(Ui.fill(), activity, INPUT_TOP_DP, 0));

        // TRANSFER vers le PC : le fichier choisi ; le toucher ouvre le sélecteur d'Android
        fileRow = Ui.mono(activity, "", TextSize.LEAD, Palette.CRAIE);
        fileRow.setBackgroundColor(Palette.GRAPHITE);
        fileRow.setPadding(dp(FILE_PAD_DP), dp(FILE_PAD_V_DP), dp(FILE_PAD_DP), dp(FILE_PAD_V_DP));
        fileRow.setSingleLine(true);
        fileRow.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        fileRow.setVisibility(View.GONE);
        fileRow.setOnClickListener(v -> listener.onChooseFile());
        column.addView(fileRow, sided(Ui.margins(Ui.fill(), activity, INPUT_TOP_DP, 0)));

        // Une seule ligne d'état, puis la poignée des détails, dans une place fixe
        LinearLayout feedback = Ui.column(activity);
        // La barre-minuteur se déplace hors de cette zone (placeTimerBar) : ne pas la couper
        feedback.setClipChildren(false);
        column.setClipChildren(false);
        feedback.setGravity(Gravity.CENTER_HORIZONTAL);
        status = Ui.mono(activity, "", TextSize.BODY, Palette.BRUME);
        status.setGravity(Gravity.CENTER);
        status.setMaxLines(STATUS_LINES);
        status.setPadding(side, dp(STATUS_TOP_DP), side, 0);
        feedback.addView(status, Ui.fill());
        bar = new SegmentBar(activity);
        bar.setVisibility(View.GONE);
        feedback.addView(bar, sided(Ui.margins(Ui.fill(), activity, BAR_TOP_DP, 0)));
        // La barre-minuteur des longues tâches, à la place de la ligne d'état
        timerBar = new TimerBar(activity, Ui.text(activity), Ui.mono(activity), Ui.bold(activity));
        timerBar.setVisibility(View.GONE);
        timerBar.setPadding(side, 0, side, 0);
        feedback.addView(timerBar, Ui.fill());
        // La poignée ne capte pas le toucher : le geste passe à StageTouch, qui sait si on a
        // touché la poignée (onHandle) ou glissé vers le haut depuis elle
        LinearLayout grip = new LinearLayout(activity) {
            @Override
            public boolean performAccessibilityAction(int action, android.os.Bundle arguments) {
                if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) {
                    listener.onDetails();
                    return true;
                }
                return super.performAccessibilityAction(action, arguments);
            }
        };
        grip.setOrientation(LinearLayout.VERTICAL);
        grip.setGravity(Gravity.CENTER_HORIZONTAL);
        handleArrow = Ui.text(activity, "▲", TextSize.CAPTION, Palette.CRAIE);
        grip.addView(handleArrow, Ui.wrap());
        handleTitle = Ui.title(activity, DETAILS, TextSize.LEAD, Palette.CRAIE);
        grip.addView(handleTitle, Ui.wrap());
        handleHint = Ui.mono(activity, "swipe up or tap", TextSize.CAPTION, Palette.BRUME);
        grip.addView(handleHint, Ui.wrap());
        grip.setContentDescription("Details");
        grip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        grip.setVisibility(View.GONE);
        handle = grip;
        feedback.addView(grip, Ui.margins(Ui.wrap(), activity, STATUS_TOP_DP, 0));
        column.addView(feedback, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(FEEDBACK_DP)));

        // En bas : le rail SCREEN | PANEL (s'il y a une page) à gauche, AUTO à droite
        LinearLayout bottom = Ui.row(activity);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, 0, side, dp(BOTTOM_PAD_DP));
        // Hauteur fixe : montrer ou cacher le rail ou AUTO ne doit rien faire bouger
        bottom.setMinimumHeight(dp(BOTTOM_ROW_DP));
        pageToggle = new RailSwitch(activity, Ui.pixel(activity), Ui.mono(activity), "Result in", "RESULT IN", "SCREEN", "PANEL");
        pageToggle.setVisibility(View.GONE);
        LinearLayout.LayoutParams toggleParams = Ui.wrap();
        toggleParams.leftMargin = side;
        toggleParams.rightMargin = dp(TOGGLE_GAP_DP);
        bottom.addView(pageToggle, toggleParams);
        // Un vide sans hauteur : une vue « wrap_content » prendrait toute la hauteur
        bottom.addView(new View(activity), new LinearLayout.LayoutParams(0, 0, 1));
        autoDetails = HexCheck.small(activity, AUTO_DETAILS, Ui.pixel(activity));
        autoDetails.setListener(listener::onAutoDetails);
        bottom.addView(autoDetails, Ui.wrap());
        final HexCheck auto = autoDetails;
        final RailSwitch rail = pageToggle;
        // Le texte AUTO sur la ligne de SCREEN et PANEL (sous la légende du rail)
        bottom.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> auto.setTranslationY(rail.getVisibility() == View.VISIBLE
                ? rail.getTop() + rail.labelCenterY() - (auto.getTop() + auto.getHeight() / 2f) : 0));
        // Rail : un tick, pas de son (conventions, feuille 5)
        pageToggle.setListener(details -> {
            listener.onOpenPage(!details);
            auto.setVisibility(details ? View.VISIBLE : View.INVISIBLE);
        });
        column.addView(bottom, Ui.fill());
        bottomRow = bottom;

        root.setClickable(true);
        root.setContentDescription("Tap the icon to run, swipe to change command, swipe up for details");
        backdrop = new HexBackdrop(activity);
        // L'icône (et le chargeur, l'horloge) va sur la case du centre de l'écran, si la place le permet
        backdrop.follow(root, icon, center, center);
        root.addView(abort, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        root.getViewTreeObserver().addOnPreDrawListener(() -> {
            placeAbort();
            placeTimerBar();
            return true;
        });
    }

    /**
     * La barre-minuteur : centrée dans le vide entre le bas de la case principale (ou d'ABORT)
     * et la rangée du bas (le rail).
     */
    private void placeTimerBar() {
        if (timerBar.getVisibility() != View.VISIBLE || timerBar.getHeight() == 0) return;
        float y = backdrop.mainY();
        if (Float.isNaN(y)) return;
        float above = y + backdrop.radius() + (abort.getVisibility() == View.VISIBLE ? abort.getHeight() : 0);
        // BLACKOUT : l'étiquette d'état et l'invite restent sous l'hexagone, la barre se centre en dessous
        if (status.getVisibility() == View.VISIBLE) above = Math.max(above, topIn(status) + status.getHeight());
        float below = topIn(bottomRow);
        float natural = topIn(timerBar) - timerBar.getTranslationY() + timerBar.getHeight() / 2f;
        timerBar.setTranslationY((above + below) / 2f - natural);
    }

    /** Le haut d'une vue, compté depuis le haut de la page (root). */
    private float topIn(View view) {
        float y = 0;
        for (View v = view; v != root && v != null; v = (View) v.getParent()) y += v.getTop() + v.getTranslationY();
        return y;
    }

    /** ABORT : son sommet haut sur le sommet bas de la case principale, aligné sur le pavage. */
    private void placeAbort() {
        if (abort.getVisibility() != View.VISIBLE || abort.getWidth() == 0) return;
        float x = backdrop.mainX();
        float y = backdrop.mainY();
        if (Float.isNaN(x)) return;
        abort.setTranslationX(x - abort.getWidth() / 2f);
        abort.setTranslationY(y + backdrop.radius());
    }

    View view() {
        return root;
    }

    FrameLayout frame() {
        return root;
    }

    HexBackdrop backdrop() {
        return backdrop;
    }

    ScreenPicker screens() {
        return screens;
    }

    LevelSlider level() {
        return level;
    }

    String inputText() {
        return input.getText().toString().trim();
    }


    /** Vrai si y (coordonnées de la page) tombe sur l'icône ou son nom. */
    /** Vrai si (x, y) tombe dans l'hexagone de l'icône : seul endroit qui inverse et envoie. */
    boolean onIcon(float x, float y) {
        return backdrop.insideMain(x, y);
    }

    /** Vrai si (x, y), coordonnées de la page, tombe sur la poignée des détails affichée. */
    boolean onHandle(float x, float y) {
        if (handle.getVisibility() != View.VISIBLE || handle.getWidth() == 0) return false;
        android.graphics.Rect box = new android.graphics.Rect();
        handle.getDrawingRect(box);
        root.offsetDescendantRectToMyCoords(handle, box);
        return box.contains((int) x, (int) y);
    }

    // --- Du menu à la commande, et retour --------------------------------------------------

    /** Vrai si la case du menu peut rejoindre la case principale (pas un PC hors ligne). */
    boolean canTravel() {
        return path != null && !Float.isNaN(backdrop.mainX());
    }

    int iconScale() {
        return icon.scale();
    }

    GlitchTextView label() {
        return label;
    }

    /**
     * La page pendant le trajet de la case (HexTravel) : p de 0 (menu) à 1 (page posée).
     * L'étiquette part de la place du titre du menu (labelShift plus bas) et se complète
     * lettre à lettre ; l'en-tête paraît, puis le bas de la page dans la seconde moitié.
     */
    void travel(float p, float labelShift) {
        boolean landed = p >= 1;
        backdrop.showMain(landed);
        center.setAlpha(landed ? 1 : 0);
        LinearLayout column = (LinearLayout) label.getParent();
        for (int i = 0; i < column.getChildCount(); i++) {
            View child = column.getChildAt(i);
            if (child != label && child != center) child.setAlpha(i == 0 ? p : Math.max(0, 2 * p - 1));
        }
        abort.setAlpha(Math.max(0, 2 * p - 1));
        label.setTranslationY(labelShift * (1 - p));
        if (path == null) return;
        int typed = Math.round((path.length() - pathHead) * Math.min(1, p * TYPE_AHEAD));
        CharSequence text = path.subSequence(0, pathHead + typed);
        // La catégorie passe au gris une fois le nom commencé
        label.setText(landed ? path : p > GREY_AT ? text : text.toString());
    }

    // --- Le PC ----------------------------------------------------------------------------

    void setAgent(Agent agent) {
        pcName.setText(agent.name);
        online = agent.isOnline();
        pcStatus.setText(Chrome.status(agent));
        pcStatus.setTextColor(online ? Palette.BRUME : Palette.ALERTE_TEXTE);
    }

    void serverUnreachable() {
        pcStatus.setText("server unreachable");
        pcStatus.setTextColor(Palette.ALERTE_TEXTE);
    }

    /** Hors ligne ou serveur injoignable : la ligne est rouge. */
    boolean agentTrouble() {
        return pcStatus.getCurrentTextColor() == Palette.ALERTE_TEXTE;
    }

    String agentStatus() {
        return pcStatus.getText().toString();
    }

    // --- Une carte, au repos -------------------------------------------------------------

    /** Hors ligne, ou aucune commande : l'icône et le nom disent pourquoi. */
    /** L'agent est tombé : case rouge pleine et croix noire à la place de l'icône. */
    void down(String text) {
        empty("computer_off_red", "Offline", text);
        icon.setVisibility(View.INVISIBLE);
        backdrop.setDown(true);
    }

    void empty(String iconName, String title, String text) {
        reset();
        category.setText("");
        hideInputs();
        autoDetails.setVisibility(View.INVISIBLE);
        pageToggle.setVisibility(View.GONE);
        icon.setIcon(iconName);
        path = null;
        label.setText(Tags.of(title));
        say(text, Palette.BRUME);
        counter.setText("");
        icon.glitch();
    }

    /** Le rail des visages de SCREAMER, sur la page et dans le volet. */
    static RailSwitch faceRail(Context context) {
        return new RailSwitch(context, Ui.pixel(context), Ui.mono(context), "Face", "FACE", "HOWLER", "SMILER");
    }

    /** La carte au repos : son icône, son nom, sa saisie et ce qu'il faut faire. */
    void show(Card card, CardState state, int position, int total, boolean glitch) {
        reset();
        category.setText(Tags.of(card.category));
        icon.setIcon(card.icon);
        path = Tags.path(card.category, card.tag);
        pathHead = Tags.of(card.category).length();
        label.setText(path);
        hideInputs();
        Catalogue.Parameter param = card.input();
        boolean twoWay = card.twoWay != null;
        boolean toPhone = twoWay && state.toPhone;
        if (twoWay) {
            direction.setRight(toPhone);
            direction.setVisibility(View.VISIBLE);
        }
        String what;
        boolean console = card.is(CommandIds.SHELL) && state.console;
        if (card.is(CommandIds.SHELL)) {
            mode.setRight(state.console);
            mode.setVisibility(View.VISIBLE);
        }
        // Un serveur d'avant 0.18.0 n'a pas ce paramètre : pas de rail
        if (card.def.parameter(Catalogue.Parameter.FACE) != null) {
            face.setRight(state.smiler);
            face.setVisibility(View.VISIBLE);
        }
        if (console) {
            what = "tap the icon to open the console\nfolder kept · history";
        } else if (toPhone) {
            what = card.sendsClipboard() ? "tap the icon to copy the PC clipboard"
                    : "tap the icon to browse the PC\nyour user folder · up to " + Format.limit(Limits.FILE_BYTES);
        } else if (card.sendsClipboard()) {
            what = state.clipboard == null ? "your clipboard is empty"
                    : "your clipboard: " + PhoneClipboard.preview(state.clipboard) + "\ntap the icon to paste it on the PC";
        } else if (card.def.sendsFile()) {
            fileRow.setVisibility(View.VISIBLE);
            fileRow.setText(state.file == null ? "tap to choose a file" : state.file.describe());
            fileRow.setTextColor(state.file == null ? Palette.BRUME : Palette.CRAIE);
            what = state.file == null ? "choose a file, up to " + Format.limit(Limits.FILE_BYTES)
                    : "tap the file to change it, then tap the icon";
        } else if (param == null) {
            what = card.is(CommandIds.FILE_LIST) ? "tap the icon to browse the PC" : TAP_TO_RUN;
        } else if (param.is(Catalogue.Parameter.PERCENT)) {
            level.setVisibility(View.VISIBLE);
            what = "drag to choose, then tap the icon";
        } else if (param.is(Catalogue.Parameter.MINUTES)) {
            timerRow.setVisibility(View.VISIBLE);
            timerBox.setChecked(state.timerOn, false);
            minutes.setLevel(state.minutes);
            minutes.setVisibility(state.timerOn ? View.VISIBLE : View.INVISIBLE);
            what = timerHint(card, state.timerOn, state.minutes);
        } else if (param.is(Catalogue.Parameter.AUDIO_DEVICE)) {
            // Les lignes (déjà vues, ou des lignes vides de la même hauteur) sont posées tout de
            // suite par l'activité : la page ne saute plus quand la liste arrive
            outputs.setVisibility(View.VISIBLE);
            what = "> reading the outputs";
        } else if (param.is(Catalogue.Parameter.SCREENS)) {
            // Le sélecteur apparaît s'il y a plusieurs écrans (ScreenChoice)
            what = TAP_TO_RUN;
        } else {
            showInput(param, state.draft);
            what = !param.required && !param.hint.isEmpty()
                    ? param.hint.toLowerCase(Locale.ROOT).replace(".", "") + "\nor type " + param.label.toLowerCase(Locale.ROOT) + ", then tap the icon"
                    : param.label.toLowerCase(Locale.ROOT) + (param.required ? "" : " (optional)") + ", then tap the icon";
        }
        if (!console && Prefs.holdToRun(activity, card.def)) what = param == null ? HOLD_TO_RUN : what.replace("tap the icon", "hold the icon");
        say(what, Palette.BRUME);
        timerWarning = state.timerWarning;
        if (timerWarning != null && state.timerOn) say(timerWarning + "\n" + what, Palette.ALERTE_TEXTE);
        // CONSOLE : pas de RESULT IN ni d'AUTO, la console est le résultat
        boolean hasPage = !console && Screens.has(card.def.id);
        pageToggle.setVisibility(hasPage ? View.VISIBLE : View.GONE);
        pageToggle.setRight(!state.openPage);
        autoDetails.setLabel(hasPage ? AUTO : AUTO_DETAILS);
        autoDetails.setVisibility(console ? View.GONE : hasPage && state.openPage ? View.INVISIBLE : View.VISIBLE);
        autoDetails.setChecked(state.autoDetails, false);
        counter.setText(String.format(Locale.ROOT, "%02d/%02d", position + 1, total));
        if (glitch) {
            icon.glitch();
            label.glitch();
        }
    }

    /** « sleep in 45 min · tap the icon », ou l'invite habituelle sans minuterie. */
    static String timerHint(Card card, boolean on, int minutes) {
        return on ? card.def.label.toLowerCase(Locale.ROOT) + " in " + minutes + " min · tap the icon" : TAP_TO_RUN;
    }

    /** La case \\TIMER a changé : le curseur paraît ou disparaît, l'invite suit. */
    void timerChanged(Card card, boolean on, int value, boolean hold) {
        minutes.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
        String what = timerHint(card, on, value);
        if (hold) what = what.replace("tap the icon", "hold the icon");
        // Une autre minuterie tourne : celle-ci la remplacera
        if (on && timerWarning != null) say(timerWarning + "\n" + what, Palette.ALERTE_TEXTE);
        else say(what, Palette.BRUME);
    }

    /**
     * La minuterie tourne pour cette carte : l'horloge prend la place de l'icône, le bord cyan
     * se vide (left, de 1 à 0) et ABORT paraît. Sous ABORT, la barre-minuteur d'un état en
     * direct : le temps écoulé depuis la pose, sans remplissage. Rappelée chaque seconde.
     */
    void countdown(String time, String at, float left, String legend, long elapsed) {
        if (clock.getVisibility() != View.VISIBLE) {
            reset();
            hideInputs();
            icon.setVisibility(View.INVISIBLE);
            clock.setVisibility(View.VISIBLE);
            abort.setVisibility(View.VISIBLE);
            abort.setBusy(false);
            backdrop.setFill(0);
            status.setVisibility(View.GONE);
            timerBar.setVisibility(View.VISIBLE);
        }
        timerBar.live(COUNTDOWN, legend + " · HOLD ABORT TO CANCEL", elapsed);
        clockTime.setText(time);
        clockTime.setTextSize(time.length() > 5 ? CLOCK_LONG_SP : CLOCK_SP);
        clockAt.setText(at);
        backdrop.setDrain(left);
    }

    /**
     * Un état en direct (BSOD affiché) : le bord cyan reste, la barre-minuteur montre le temps
     * écoulé, sans remplissage. Rappelée chaque seconde.
     */
    void live(String word, String legend, long elapsed) {
        if (!live) {
            reset();
            hideInputs();
            live = true;
            status.setVisibility(View.GONE);
            timerBar.setVisibility(View.VISIBLE);
            backdrop.setDrain(1);
        }
        timerBar.live(word, legend, elapsed);
    }

    boolean isLive() {
        return live;
    }

    /** L'état en direct a été arrêté sur le PC : l'étiquette rouge dit quand, l'invite en dessous. */
    void stoppedOnPc(String tag, String hint) {
        reset();
        android.text.SpannableString text = new android.text.SpannableString(tag + "\n" + hint);
        text.setSpan(new android.text.style.ForegroundColorSpan(Palette.ALERTE_TEXTE), 0, tag.length(), 0);
        say(text, Palette.BRUME);
    }

    /**
     * BLACKOUT : l'état des écrans sous l'hexagone, l'étiquette dans sa couleur (cyan éteints,
     * gris allumés, rouge rallumés sur le PC), l'invite en gris. Éteints : bord cyan et
     * barre-minuteur d'un état en direct (temps écoulé, sans remplissage).
     */
    void screens(boolean off, String tag, int color, String hint, String legend, long elapsed) {
        backdrop.setDrain(off ? 1 : -1);
        android.text.SpannableString text = new android.text.SpannableString(tag + "\n" + hint);
        text.setSpan(new android.text.style.ForegroundColorSpan(color), 0, tag.length(), 0);
        say(text, Palette.BRUME);
        timerBar.setVisibility(off ? View.VISIBLE : View.GONE);
        if (off) timerBar.live(BLACKOUT, legend, elapsed);
    }

    boolean counting() {
        return clock.getVisibility() == View.VISIBLE;
    }

    DiamondButton abort() {
        return abort;
    }

    /** Pendant le maintien d'ABORT : le losange n'est plus que tracé, l'état dit où on en est. */
    void aborting(float progress) {
        // Comme HACK : au repos le losange est plein ; tenu, il n'est plus que tracé et
        // l'hexagone se remplit de rouge, triangle par triangle
        abort.setBusy(progress >= 0);
        backdrop.setFill(Math.max(0, progress));
        // Tenu : la ligne d'état dit l'avancement à la place de la barre-minuteur ; lâché, la barre revient
        if (progress >= 0) {
            timerBar.setVisibility(View.GONE);
            say(String.format(Locale.ROOT, "> aborting · %d %%", Math.round(progress * 100)), Palette.ALERTE_TEXTE);
        } else if (counting()) {
            status.setVisibility(View.GONE);
            timerBar.setVisibility(View.VISIBLE);
        }
    }

    /** Le bandeau « now playing » : montré sur les commandes média, avec la dernière lecture. */
    void nowPlaying(boolean shown, org.json.JSONObject result) {
        playing.setVisibility(shown ? View.VISIBLE : View.GONE);
        if (shown) playing.set(result);
    }

    /**
     * OUTPUT : la liste lue sur le PC. La ligne blanche est la sortie actuelle, la ligne au bord
     * cyan celle que l'icône choisira ; toucher une ligne la choisit, toucher l'icône bascule.
     * list null : des lignes vides (blanks), le temps de lire le PC, pour garder la mise en page.
     */
    void outputs(org.json.JSONArray list, int blanks, String chosen, boolean hold, final OutputPick pick) {
        outputs.removeAllViews();
        outputs.setVisibility(View.VISIBLE);
        if (list == null) {
            for (int i = 0; i < blanks; i++) outputs.addView(outputRow(null, false, false, null), outputParams());
            return;
        }
        String next = null;
        for (int i = 0; i < list.length(); i++) {
            final org.json.JSONObject output = list.optJSONObject(i);
            if (output == null) continue;
            boolean on = output.optBoolean("default", false);
            boolean picked = !on && output.optString("id", "").equals(chosen);
            if (picked) next = output.optString("name", "Output");
            outputs.addView(outputRow(output, on, picked, pick), outputParams());
        }
        String what = list.length() == 0 ? "no audio output found"
                : list.length() == 1 ? "only one output on this PC"
                : next == null ? "tap an output to choose it"
                : (hold ? "hold" : "tap") + " the icon to switch to " + next + "\nor tap another output";
        say(what, Palette.BRUME);
    }

    private LinearLayout.LayoutParams outputParams() {
        LinearLayout.LayoutParams params = Ui.fill();
        params.bottomMargin = dp(OUTPUT_GAP_DP);
        return params;
    }

    /** Une ligne : actuelle (pleine, blanche), choisie (bord cyan), autre (bord gris), ou vide (output null). */
    private View outputRow(final org.json.JSONObject output, boolean on, boolean picked, final OutputPick pick) {
        int pad = dp(OUTPUT_PAD_DP);
        LinearLayout row = Ui.row(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(pad, pad, pad, pad);
        android.graphics.drawable.GradientDrawable box = new android.graphics.drawable.GradientDrawable();
        box.setColor(on ? Palette.CRAIE : Palette.NOIR);
        box.setStroke(dp(picked ? OUTPUT_PICKED_DP : OUTPUT_LINE_DP), on ? Palette.CRAIE : picked ? Palette.CYAN : Palette.TRAIT);
        row.setBackground(box);
        String kind = output == null ? "speakers" : output.optString("kind", "speakers");
        android.widget.ImageView glyph = Pixels.icon(activity, "headphones".equals(kind) ? "headphones" : "display".equals(kind) ? "screen" : "audio_high", OUTPUT_ICON_DP);
        if (on) glyph.setColorFilter(Palette.NOIR, android.graphics.PorterDuff.Mode.SRC_IN);
        else if (picked) glyph.setColorFilter(Palette.CYAN, android.graphics.PorterDuff.Mode.SRC_IN);
        // Ligne vide : même hauteur qu'une vraie, rien dedans
        if (output == null) glyph.setVisibility(View.INVISIBLE);
        row.addView(glyph, new LinearLayout.LayoutParams(glyph.getLayoutParams().width, glyph.getLayoutParams().height));
        String title = output == null ? " " : output.optString("name", "Output");
        TextView name = Ui.text(activity, title, TextSize.LEAD, on ? Palette.NOIR : picked ? Palette.CYAN : Palette.CRAIE);
        name.setTypeface(Ui.bold(activity));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameParams = Ui.weight(1);
        nameParams.leftMargin = pad;
        row.addView(name, nameParams);
        if (output == null) return row;
        String adapter = output.optString("adapter", "");
        if (!adapter.isEmpty() && !"null".equals(adapter)) {
            TextView side = Ui.mono(activity, Format.shortAdapter(adapter), TextSize.CAPTION, on ? Palette.ENCRE_DOUCE : Palette.BRUME);
            side.setSingleLine(true);
            row.addView(side, Ui.wrap());
        }
        row.setContentDescription(title + (on ? ", current output" : picked ? ", chosen, tap the icon to switch" : ", tap to choose"));
        row.setOnClickListener(v -> pick.picked(output));
        return row;
    }

    interface OutputPick {
        void picked(org.json.JSONObject output);
    }

    LevelSlider minutes() {
        return minutes;
    }

    private void showInput(Catalogue.Parameter param, String draft) {
        String text = draft == null ? "" : draft;
        if (!input.getText().toString().equals(text)) input.setText(text);
        input.setHint(param.placeholder.isEmpty() ? param.label : param.placeholder);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(param.max > 0 ? param.max : INPUT_MAX)});
        boolean host = param.is(Catalogue.Parameter.HOST) || param.is(Catalogue.Parameter.URL);
        paste.setVisibility(param.is(Catalogue.Parameter.URL) ? View.VISIBLE : View.GONE);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | (host ? InputType.TYPE_TEXT_VARIATION_URI : 0));
        input.setTypeface(Ui.mono(activity));
        input.setVisibility(View.VISIBLE);
    }

    /** Vrai tant que le champ a le focus. */
    boolean typing() {
        return input.hasFocus();
    }

    /** Dernière saisie arrivée du serveur : remplit le champ s'il est encore vide et pas en cours de frappe. */
    void prefill(String text) {
        if (input.getVisibility() == View.VISIBLE && input.getText().length() == 0 && !input.hasFocus()) input.setText(text);
    }

    private void hideInputs() {
        direction.setVisibility(View.GONE);
        mode.setVisibility(View.GONE);
        face.setVisibility(View.GONE);
        input.setVisibility(View.GONE);
        paste.setVisibility(View.GONE);
        level.setVisibility(View.GONE);
        timerRow.setVisibility(View.GONE);
        outputs.setVisibility(View.GONE);
        screens.setVisibility(View.GONE);
        fileRow.setVisibility(View.GONE);
    }

    /** Fin de l'attente : le champ caché par la barre-minuteur revient. */
    private void showHiddenInput() {
        if (input.getVisibility() == View.INVISIBLE) input.setVisibility(View.VISIBLE);
        if (paste.getVisibility() == View.INVISIBLE) paste.setVisibility(View.VISIBLE);
    }

    /** L'icône glisse en place depuis le côté d'où vient la commande. */
    void slideIn(int step) {
        if (Pixels.calm(activity)) return;
        icon.setTranslationX(step * dp(SWAP_DP));
        icon.animate().translationX(0).setDuration(Timing.COMMAND_SWAP_MS).start();
    }

    // --- Pendant l'envoi ----------------------------------------------------------------

    /** Action dangereuse armée : tout passe au rouge, avec le compte à rebours. */
    /** HOLD TO RUN : l'hexagone se remplit en rouge ; 0 l'efface. */
    void holding(float progress, String text) {
        backdrop.setFill(progress);
        if (text != null) say(text, Palette.ALERTE_TEXTE);
    }

    void glitch() {
        icon.glitch();
    }

    /** Parti : l'icône bat, la poignée disparaît. La vague part avec l'envoi, pas au retour sur la page (fresh faux). */
    void sending(boolean fresh) {
        reset();
        say("> sending", Palette.BRUME);
        if (fresh && !Pixels.calm(activity) && Prefs.commandWave(activity)) backdrop.startBeat();
        ghost(generation);
    }

    /** Dès l'envoi : un triangle pâle tourne derrière l'icône, du pas du chargeur. */
    private void ghost(final int mine) {
        backdrop.setGhost(HexLoader.sharedStep());
        if (Pixels.calm(activity)) return;
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mine != generation || loader.getVisibility() == View.VISIBLE) return;
                HexLoader.advanceShared();
                backdrop.setGhost(HexLoader.sharedStep());
                handler.postDelayed(this, Timing.LOADER_STEP_MS);
            }
        }, Timing.LOADER_STEP_MS);
    }

    /** La réponse tarde : le chargeur prend la place de l'icône. */
    void showLoader() {
        if (loader.getVisibility() == View.VISIBLE) return;
        backdrop.setGhost(-1);
        icon.setVisibility(View.INVISIBLE);
        loader.setVisibility(View.VISIBLE);
    }

    /**
     * Pendant l'attente (après 1 s) : la barre-minuteur remplace la ligne d'état. Le mot dit ce
     * qui se passe, la légende la commande, sa cible et l'étape ; upload de 0 à 1 pendant
     * l'envoi d'un fichier (le trait se remplit), sinon -1 (un segment glisse).
     */
    void waiting(Catalogue.Command def, JSONObject params, long elapsed, String phase, float upload) {
        status.setVisibility(View.GONE);
        bar.setVisibility(View.GONE);
        // Le champ se cache pendant la barre : la légende montre déjà ce qui a été tapé
        if (input.getVisibility() == View.VISIBLE) {
            input.setVisibility(View.INVISIBLE);
            paste.setVisibility(paste.getVisibility() == View.VISIBLE ? View.INVISIBLE : paste.getVisibility());
        }
        timerBar.setVisibility(View.VISIBLE);
        timerBar.set(Waiting.word(def, upload >= 0), Waiting.legend(def, params, phase), elapsed, upload);
    }

    // --- Après ------------------------------------------------------------------------------

    /** Réussie : la poignée DETAILS, et une ligne s'il y a quelque chose à dire. */
    void done(String line) {
        showHiddenInput();
        reset();
        if (line != null) say(line, Palette.CRAIE);
        else status.setVisibility(View.GONE);
        showHandle(false);
        label.glitch();
        flashDone(generation);
    }

    /** Réussie : la case cyan et la coche (comme ACCESS GRANTED), puis l'icône revient. */
    private void flashDone(final int mine) {
        icon.setVisibility(View.INVISIBLE);
        backdrop.setDone(true);
        handler.postDelayed(() -> {
            if (mine != generation) return;
            backdrop.setDone(false);
            icon.setVisibility(View.VISIBLE);
        }, Timing.DONE_FLASH_MS);
    }

    /**
     * Échouée : l'icône rouge clignote. Avec des détails (la commande existe), la poignée
     * rouge ; sans (refus du serveur, réseau coupé), le code et le message à la place.
     */
    void failed(String code, String message, boolean details) {
        showHiddenInput();
        reset();
        icon.setTone(BigIconView.RED);
        if (details) {
            status.setVisibility(View.GONE);
            showHandle(true);
        } else {
            say(code + (message == null ? "" : "\n" + message), Palette.ALERTE_TEXTE);
        }
        icon.glitch();
        blinkRed(generation);
    }

    /** VOLUME : le repère suit le niveau actuel du PC. */
    void currentLevel(int value) {
        level.setCurrent(value);
    }

    /** Un message passager en rouge (« at least one screen »), puis la ligne d'avant revient. */
    void notice(String text) {
        final CharSequence before = status.getText();
        final int color = statusColor;
        final boolean shown = status.getVisibility() == View.VISIBLE;
        // La barre-minuteur (minuterie) laisse la place au message, puis revient
        final boolean timed = timerBar.getVisibility() == View.VISIBLE;
        final int mine = generation;
        timerBar.setVisibility(View.GONE);
        say(text, Palette.ALERTE_TEXTE);
        icon.glitch();
        handler.postDelayed(() -> {
            if (mine != generation) return;
            say(before.toString(), color);
            if (!shown) status.setVisibility(View.GONE);
            if (timed) timerBar.setVisibility(View.VISIBLE);
        }, Timing.NOTICE_MS);
    }

    /** Au repos : la poignée ouvre le dernier lancement de la commande (LAST RUN). */
    void lastRun(boolean failure) {
        handleFailed = failure;
        handleTitle.setText(failure ? LAST_RUN_FAILED : LAST_RUN);
        paintHandle(false);
        handle.setVisibility(View.VISIBLE);
    }

    private void showHandle(boolean failure) {
        handleFailed = failure;
        handleTitle.setText(failure ? FAILED_DETAILS : DETAILS);
        paintHandle(false);
        handle.setVisibility(View.VISIBLE);
    }

    /** La poignée suit l'écran inversé ; un échec reste rouge. */
    private void paintHandle(boolean inverted) {
        int color = handleFailed ? (inverted ? Palette.ALERTE_SUR_BLANC : Palette.ALERTE_TEXTE) : inverted ? Palette.NOIR : Palette.CRAIE;
        handleArrow.setTextColor(color);
        handleTitle.setTextColor(color);
        handleHint.setTextColor(inverted ? Palette.ENCRE_DOUCE : Palette.BRUME);
    }

    private void say(CharSequence text, int color) {
        statusColor = color;
        status.setText(text);
        status.setTextColor(color);
        status.setVisibility(View.VISIBLE);
    }

    /** Retour à un état propre : icône blanche et visible, pas de chargeur, de barre, de poignée. */
    private void reset() {
        live = false;
        timerBar.setVisibility(View.GONE);
        showHiddenInput();
        generation++;
        handler.removeCallbacksAndMessages(null);
        icon.setTone(BigIconView.WHITE);
        icon.setAlpha(OPAQUE);
        icon.setVisibility(View.VISIBLE);
        loader.setVisibility(View.GONE);
        bar.setVisibility(View.GONE);
        handle.setVisibility(View.GONE);
        backdrop.setDown(false);
        backdrop.setGhost(-1);
        backdrop.stopBeat();
        backdrop.setDone(false);
        backdrop.setDrain(-1);
        backdrop.setFill(0);
        clock.setVisibility(View.GONE);
        abort.setVisibility(View.GONE);
        icon.setVisibility(View.VISIBLE);
        paint(false);
    }

    /** L'icône rouge clignote deux fois. */
    private void blinkRed(final int mine) {
        final int[] left = {FAILURE_BLINKS};
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mine != generation) return;
                icon.setVisibility(icon.getVisibility() == View.VISIBLE ? View.INVISIBLE : View.VISIBLE);
                if (--left[0] > 0) handler.postDelayed(this, Timing.FAILURE_BLINK_MS);
                else icon.setVisibility(View.VISIBLE);
            }
        }, Timing.FAILURE_BLINK_FIRST_MS);
    }

    // --- Écran inversé sous le doigt ------------------------------------------------------

    /** Écran normal (blanc sur noir) ou inversé (noir sur blanc), le pavage restant en place. */
    void paint(boolean inverted) {
        backdrop.setInverted(inverted);
        if (root.getBackground() != backdrop) root.setBackground(backdrop);
        int main = inverted ? Palette.NOIR : Palette.CRAIE;
        int soft = inverted ? Palette.ENCRE_DOUCE : Palette.BRUME;
        if (icon.tone() != BigIconView.RED || inverted) icon.setTone(inverted ? BigIconView.BLACK : BigIconView.WHITE);
        Tags.paint(label, inverted);
        category.setTextColor(soft);
        pcName.setTextColor(main);
        pcStatus.setTextColor(inverted ? Palette.ENCRE_DOUCE : online ? Palette.BRUME : Palette.ALERTE_TEXTE);
        autoDetails.setInverted(inverted);
        pageToggle.setInverted(inverted);
        level.setInverted(inverted);
        screens.setInverted(inverted);
        direction.setInverted(inverted);
        mode.setInverted(inverted);
        face.setInverted(inverted);
        status.setTextColor(inverted ? Palette.NOIR : statusColor);
        paintHandle(inverted);
        counter.setTextColor(soft);
    }

    // --- Clavier ----------------------------------------------------------------------------

    /** Rien de tapé alors qu'il le faut : le champ prend le focus, en rouge. */
    void needInput(String text) {
        input.requestFocus();
        InputMethodManager keyboard = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.showSoftInput(input, 0);
        say(text, Palette.ALERTE_TEXTE);
        icon.glitch();
    }

    void hideKeyboard() {
        InputMethodManager keyboard = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (keyboard != null) keyboard.hideSoftInputFromWindow(root.getWindowToken(), 0);
        input.clearFocus();
    }

    void stop() {
        generation++;
        handler.removeCallbacksAndMessages(null);
    }

    // --- Outils -------------------------------------------------------------------------------

    private GlitchTextView glitchTitle(float sp) {
        GlitchTextView view = new GlitchTextView(activity);
        view.setTypeface(Ui.pixel(activity));
        view.setTextSize(sp);
        view.setTextColor(Palette.CRAIE);
        view.setIncludeFontPadding(false);
        return view;
    }

    private LinearLayout.LayoutParams sided(LinearLayout.LayoutParams params) {
        params.leftMargin = dp(SIDE_DP);
        params.rightMargin = dp(SIDE_DP);
        return params;
    }

    private int dp(float value) {
        return Ui.dp(activity, value);
    }
}
