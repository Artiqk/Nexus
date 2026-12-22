package com.nexus.mobile.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.Hex;
import com.nexus.mobile.widget.HexBackdrop;
import com.nexus.mobile.widget.HexMenuView;
import com.nexus.mobile.widget.HexTravel;
import com.nexus.mobile.widget.NowPlayingView;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.TabBar;
import com.nexus.mobile.widget.Timing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Le menu en hexagones, par-dessus la page d'une commande : une page par catégorie, qu'on
 * change en glissant de côté ou avec les onglets du bas, et LOGS en dernier. Toucher une
 * case la sélectionne (elle se remplit de blanc) et ramène à la page de la commande.
 */
final class SimpleMenu {

    interface Listener {
        void picked(int index);

        /** L'onglet MEDIA vient de paraître : relire ce qui joue tout de suite. */
        void mediaShown();

        /** Une routine touchée dans \\ROUTINES (son rang), ou NEW_ROUTINE pour en créer une. */
        void routinePicked(int position);
    }

    /** Les cases de \\ROUTINES : ROUTINE_BASE + rang de la routine, et la case \\NEW. */
    static final int ROUTINE_BASE = 100_000;
    static final int NEW_ROUTINE = ROUTINE_BASE - 1;
    static final String ROUTINES_LABEL = "Routines";
    static final String ROUTINE_ICON = "routine";
    private static final String NEW_ICON = "plus_circled";
    private static final String HOLD_BADGE = "HOLD";

    private static final float AGENT_SP = 34;
    private static final float TITLE_SP = 34;
    private static final int PAGE_GAP_DP = 10;
    private static final int SIDE_DP = 20;
    private static final int HEADER_TOP_DP = 12;
    private static final int HEADER_END_DP = 16;
    private static final int HEADER_BOTTOM_DP = 4;
    private static final int HEADING_TOP_DP = 14;
    private static final int GRID_SIDE_DP = 8;
    /** La première ligne peut monter d'un peu (part du rayon d'une case du fond)… */
    private static final float ROW_UP_FRACTION = 0.12f;
    /** … ou descendre jusqu'à cette part du rayon, sinon elle reste à sa place. */
    private static final float ROW_DOWN_FRACTION = 0.6f;
    private static final int GRID_TOP_DP = 10;
    private static final int PLAYING_TOP_DP = 10;
    /** L'identifiant de la catégorie qui porte le bandeau « now playing ». */
    static final String MEDIA = "media";
    private static final String LOGS_LABEL = "Logs";
    private static final String LOGS_ICON = "logs";
    /** Le menu de l'animation d'ouverture : 0,25 s après le noir (0,6 s en tout). */
    private static final long INTRO_MS = 250;
    private static final float TABS_RISE_DP = 66;
    /** Les cases s'effacent 2,2 fois plus vite que la case touchée ne voyage. */
    private static final float FADE_SPEED = 2.2f;
    private static final float ALMOST = 0.999f;

    private final NexusActivity activity;
    private final Listener listener;
    private final CommandStage stage;
    private final FrameLayout menu;
    private final HexBackdrop backdrop;
    private final HexMenuView grid;
    private final TextView page;
    private final GlitchTextView title;
    private final TextView status;
    /** Les dernières commandes, dans l'onglet LOGS. */
    private final RecentLogs info;
    private final LinearLayout header;
    private final TabBar tabs;
    /** MEDIA : ce qui joue sur le PC, sous le titre de l'onglet. */
    private final NowPlayingView playing;
    private boolean media;
    /** L'onglet LOGS, par-dessus la grille. */
    private final View logs;
    /** Le trajet en cours d'une case vers la page de la commande, ou retour ; null sinon. */
    private ValueAnimator trip;
    private final List<Catalogue.Category> categories = new ArrayList<>();
    /** Les pages telles que données à la grille : \\ROUTINES se remplace seule. */
    private final List<List<HexMenuView.Entry>> pages = new ArrayList<>();
    private List<HexMenuView.Entry> routinePage = new ArrayList<>();

    SimpleMenu(NexusActivity activity, CommandStage stage, String agentName, Listener listener) {
        this.activity = activity;
        this.stage = stage;
        this.listener = listener;
        menu = new FrameLayout(activity);
        menu.setClickable(true);
        backdrop = new HexBackdrop(activity);
        menu.setBackground(backdrop);
        LinearLayout column = Ui.column(activity);
        int side = Ui.dp(activity, SIDE_DP);

        // En-tête : le PC et son état
        LinearLayout top = Ui.row(activity);
        header = top;
        top.setPadding(side, Ui.dp(activity, HEADER_TOP_DP), Ui.dp(activity, HEADER_END_DP), Ui.dp(activity, HEADER_BOTTOM_DP));
        LinearLayout names = Ui.column(activity);
        names.addView(Ui.title(activity, agentName, AGENT_SP, Palette.CRAIE), Ui.fill());
        status = Ui.mono(activity, "", TextSize.CAPTION, Palette.ALERTE_TEXTE);
        names.addView(status, Ui.fill());
        top.addView(names, Ui.weight(1));
        column.addView(top, Ui.fill());

        // Le nom de la catégorie en étiquette « \\INTEL », et la page sur le total
        LinearLayout heading = Ui.row(activity);
        heading.setGravity(Gravity.BOTTOM);
        heading.setPadding(side, 0, side, 0);
        title = new GlitchTextView(activity);
        Tags.style(title, TITLE_SP);
        title.setIdle(false);
        heading.addView(title, Ui.weight(1));
        page = Ui.mono(activity, "", TextSize.SMALL, Palette.BRUME);
        LinearLayout.LayoutParams pageParams = Ui.wrap();
        pageParams.leftMargin = Ui.dp(activity, PAGE_GAP_DP);
        heading.addView(page, pageParams);
        // 0.14 : plus de « 1/6 », la barre d'onglets du bas dit déjà où l'on est
        page.setVisibility(View.GONE);
        column.addView(heading, Ui.margins(Ui.fill(), activity, HEADING_TOP_DP, 0));
        playing = new NowPlayingView(activity, Ui.mono(activity), Ui.bold(activity));
        playing.setVisibility(View.GONE);
        LinearLayout.LayoutParams playingParams = Ui.margins(Ui.fill(), activity, PLAYING_TOP_DP, 0);
        playingParams.leftMargin = side;
        playingParams.rightMargin = side;
        column.addView(playing, playingParams);

        grid = new HexMenuView(activity, Ui.pixel(activity), Ui.mono(activity));
        grid.setListener(picked -> {
            Sfx.select(activity);
            if (picked >= NEW_ROUTINE) {
                // Une routine s'ouvre dans son propre écran : le menu reste derrière
                listener.routinePicked(picked == NEW_ROUTINE ? -1 : picked - ROUTINE_BASE);
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> grid.setSelected(-1), Timing.MENU_PICKED_MS);
                return;
            }
            listener.picked(picked);
            // Laisse voir la case remplie un instant, puis elle rejoint la page de la commande
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> travel(picked, true), Pixels.calm(activity) ? 0 : Timing.MENU_FLASH_MS);
        });
        // La grille, et par-dessus, sur la dernière page, l'onglet LOGS
        FrameLayout box = new FrameLayout(activity);
        FrameLayout.LayoutParams inGrid = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        inGrid.leftMargin = Ui.dp(activity, GRID_SIDE_DP);
        inGrid.rightMargin = Ui.dp(activity, GRID_SIDE_DP);
        box.addView(grid, inGrid);
        info = new RecentLogs(activity, SIDE_DP, () -> {
            Sfx.select(activity);
            grid.showPage(grid.page() - 1, true);
        });
        logs = info.view();
        logs.setVisibility(View.GONE);
        box.addView(logs, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
        gridParams.topMargin = Ui.dp(activity, GRID_TOP_DP);
        column.addView(box, gridParams);

        tabs = new TabBar(activity, Ui.pixel(activity));
        tabs.setListener(tab -> {
            if (tab == grid.page()) return;
            Sfx.select(activity);
            grid.showPage(tab, true);
        });
        column.addView(tabs, Ui.fill());
        menu.addView(column, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        menu.setVisibility(View.GONE);
        stage.frame().addView(menu, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        // Le pavage ne bouge plus (construit autour du centre de l'écran) : c'est la grille qui
        // descend un peu pour que sa première ligne tombe sur une rangée de cases du pavage
        final int[] gridAt = new int[2];
        menu.getViewTreeObserver().addOnPreDrawListener(() -> {
            if (grid.getWidth() > 0 && menu.getVisibility() == View.VISIBLE) {
                grid.getLocationInWindow(gridAt);
                float natural = gridAt[1] + grid.firstRowCenterY() - grid.topShift();
                grid.setTopShift(rowShift(natural, menu.getRootView().getHeight() / 2f, Hex.tile(activity)));
            }
            return true;
        });
        // En dernier : la grille signale tout de suite sa page, et tout doit déjà exister
        grid.setPageListener(this::pageShown);
    }

    /**
     * De combien descendre la première ligne de la grille (centre natural, fenêtre) pour qu'elle
     * tombe sur une rangée du pavage (center + k × 1,5 r). Jamais plus haut que ROW_UP_DP ; 0 si
     * la rangée suivante est trop loin (petit écran) : la grille garde alors sa place.
     */
    static float rowShift(float natural, float center, float r) {
        float step = 1.5f * r;
        double k = Math.ceil((natural - ROW_UP_FRACTION * r - center) / step);
        float shift = (float) (center + k * step - natural);
        return shift > ROW_DOWN_FRACTION * r ? 0 : shift;
    }

    /**
     * Ouvre le menu : une page par catégorie du catalogue, dans son ordre, même vide sur ce PC.
     * chosen est la carte déjà choisie (remplie), ou -1.
     */
    void open(Catalogue catalogue, Agent agent, List<Card> cards, int chosen, String agentStatus, boolean trouble) {
        fill(catalogue, cards, chosen);
        info.show(agent);
        setStatus(agentStatus, trouble);
        menu.setVisibility(View.VISIBLE);
        menu.bringToFront();
        grid.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
    }

    /** Les cases du menu ; chosen à -1 garde la page affichée. */
    void fill(Catalogue catalogue, List<Card> cards, int chosen) {
        categories.clear();
        categories.addAll(catalogue.categories);
        pages.clear();
        List<String> labels = new ArrayList<>();
        List<String> icons = new ArrayList<>();
        for (Catalogue.Category category : categories) {
            List<HexMenuView.Entry> entries = new ArrayList<>();
            for (int i = 0; i < cards.size(); i++) {
                Card card = cards.get(i);
                if (card.categoryId.equals(category.id)) entries.add(new HexMenuView.Entry(card.tag, card.icon, i, true));
            }
            pages.add(entries);
            labels.add(Tags.of(category.label));
            icons.add(category.icon);
        }
        // Avant-dernier : ROUTINES (remplie par setRoutines, \\NEW en attendant)
        if (routinePage.isEmpty()) routinePage.add(new HexMenuView.Entry(Tags.of("New"), NEW_ICON, NEW_ROUTINE, true));
        pages.add(routinePage);
        labels.add(Tags.of(ROUTINES_LABEL));
        icons.add(ROUTINE_ICON);
        // Dernier onglet : LOGS, une page vide de la grille recouverte par les logs
        pages.add(new ArrayList<>());
        labels.add(Tags.of(LOGS_LABEL));
        icons.add(LOGS_ICON);
        grid.setBlankPage(pages.size() - 1);
        tabs.set(labels, icons);
        grid.set(pages, chosen);
    }

    /**
     * Les routines du PC, dans \\ROUTINES : leurs noms, et HOLD au-dessus de celles qui se
     * lancent en maintenant. \\NEW vient en dernier.
     */
    void setRoutines(List<String> names, List<Boolean> held) {
        List<HexMenuView.Entry> entries = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            HexMenuView.Entry entry = new HexMenuView.Entry(Tags.of(names.get(i)), ROUTINE_ICON, ROUTINE_BASE + i, true);
            if (held.get(i)) entry.setBadge(HOLD_BADGE);
            entries.add(entry);
        }
        entries.add(new HexMenuView.Entry(Tags.of("New"), NEW_ICON, NEW_ROUTINE, true));
        routinePage = entries;
        int at = categories.size();
        if (pages.size() > at) {
            pages.set(at, entries);
            grid.set(pages, -1);
        }
    }

    /** La fin de l'animation d'ouverture : le titre se déchiffre, les cases et les onglets arrivent. */
    void intro() {
        final String clear = title.getText().toString();
        final long start = android.os.SystemClock.uptimeMillis();
        final java.util.Random random = new java.util.Random();
        final String noise = "#%&@$*/<>01X";
        final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
        handler.post(new Runnable() {
            @Override
            public void run() {
                float p = Math.min(1, (android.os.SystemClock.uptimeMillis() - start) / (float) INTRO_MS);
                // Les lettres se posent de gauche à droite ; les autres restent brouillées
                int settled = Math.round(clear.length() * p);
                StringBuilder text = new StringBuilder(clear.substring(0, settled));
                for (int i = settled; i < clear.length(); i++) text.append(clear.charAt(i) == '\\' ? '\\' : noise.charAt(random.nextInt(noise.length())));
                title.setText(text);
                if (p < 1) handler.postDelayed(this, Timing.FRAME_MS * 2);
                else title.setText(clear);
            }
        });
        grid.setAlpha(0f);
        grid.animate().alpha(1f).setDuration(INTRO_MS).start();
        tabs.setTranslationY(Ui.dp(activity, TABS_RISE_DP));
        tabs.animate().translationY(0).setDuration(INTRO_MS).start();
        grid.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
    }

    /** Nouvelles nouvelles du PC : LOGS suit. */
    void setAgent(Agent agent) {
        info.show(agent);
    }

    /** trouble : hors ligne ou serveur injoignable, en rouge ; sinon en gris. */
    void setStatus(String agentStatus, boolean trouble) {
        status.setText(agentStatus);
        status.setTextColor(trouble ? Palette.ALERTE_TEXTE : Palette.BRUME);
    }

    void close() {
        if (trip != null) trip.end();
        menu.setVisibility(View.GONE);
    }

    /** Vrai pendant le trajet d'une case : retour attend l'arrivée. */
    boolean traveling() {
        return trip != null;
    }

    /** Revient au menu depuis la page de la carte index : la case principale rejoint sa place. */
    void back(final int index) {
        if (Pixels.calm(activity) || !stage.canTravel()) return;
        // La grille doit être posée (page, défilement, rangée du pavage) pour dire où est la case
        menu.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                menu.getViewTreeObserver().removeOnPreDrawListener(this);
                travel(index, false);
                // La case ajoutée n'est pas encore posée : cette image-là est sautée
                return trip == null;
            }
        });
    }

    /**
     * La case de l'entrée index devient la case principale (opening), ou l'inverse. Pendant le
     * trajet, le fond est celui de la page, au même pavage ; les autres cases s'effacent et les
     * onglets sortent par le bas. Sans animations, ou sans case à montrer : le menu se ferme net.
     */
    private void travel(int index, final boolean opening) {
        if (trip != null || !isOpen()) return;
        HexMenuView.Cell cell = Pixels.calm(activity) || !stage.canTravel() ? null : grid.cell(index);
        if (cell == null) {
            if (opening) close();
            return;
        }
        int[] host = new int[2];
        int[] view = new int[2];
        stage.frame().getLocationInWindow(host);
        grid.getLocationInWindow(view);
        cell.x += view[0] - host[0];
        cell.y += view[1] - host[1];
        title.getLocationInWindow(view);
        final float titleY = view[1];
        stage.label().getLocationInWindow(view);
        final float labelShift = titleY - view[1];
        HexBackdrop main = stage.backdrop();
        final HexTravel hex = new HexTravel(activity, cell, main.mainX(), main.mainY(), stage.iconScale(), opening);
        stage.frame().addView(hex, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        menu.setBackground(null);
        title.setVisibility(View.INVISIBLE);
        grid.setAway(index);

        trip = ValueAnimator.ofFloat(opening ? 0 : 1, opening ? 1 : 0).setDuration(opening ? Timing.MENU_GROW_MS : Timing.MENU_BACK_MS);
        trip.setInterpolator(Timing.IN_OUT);
        trip.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            hex.setProgress(p);
            // À p = 1 la page se poserait toute seule : on la garde en trajet jusqu'à la fin
            stage.travel(Math.min(p, ALMOST), labelShift);
            fade(p);
        });
        trip.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                trip = null;
                stage.frame().removeView(hex);
                stage.travel(1, 0);
                fade(0);
                menu.setBackground(backdrop);
                title.setVisibility(View.VISIBLE);
                grid.setAway(-1);
                if (opening) close();
            }
        });
        // L'état de départ tout de suite : l'image qui vient ne doit montrer ni saut ni page nue
        hex.setProgress(opening ? 0 : 1);
        stage.travel(opening ? 0 : ALMOST, labelShift);
        fade(opening ? 0 : 1);
        trip.start();
    }

    /** Les autres cases et l'en-tête s'effacent, les onglets descendent : fini avant la moitié du trajet. */
    private void fade(float p) {
        float q = Math.min(1, p * FADE_SPEED);
        header.setAlpha(1 - q);
        playing.setAlpha(1 - q);
        grid.setAlpha(1 - q);
        tabs.setTranslationY(Ui.dp(activity, TABS_RISE_DP) * q);
    }

    /** Minuterie d'alimentation : la carte index montre le temps restant, en cyan ; -1 l'efface. */
    void timer(int index, String left) {
        grid.setAccent("timer", index, left);
    }

    /** BLACKOUT : écrans éteints, la carte index montre le temps écoulé, en cyan ; -1 l'efface. */
    void blackout(int index, String elapsed) {
        grid.setAccent("blackout", index, elapsed);
    }

    /** BSOD affiché : la carte index montre le temps écoulé, en cyan ; -1 l'efface. */
    void bsod(int index, String elapsed) {
        grid.setAccent("bsod", index, elapsed);
    }

    /**
     * Les commandes quittées : running (rang de la carte, temps écoulé) au bord cyan, over (rang,
     * échec ou non) avec DONE ou FAILED ; un carré sur l'onglet d'un résultat pas encore ouvert.
     */
    void runs(Map<Integer, String> running, Map<Integer, Boolean> over) {
        grid.setRuns(running, over);
        Map<Integer, Boolean> marks = new HashMap<>();
        for (int p = 0; p < pages.size(); p++) {
            for (HexMenuView.Entry entry : pages.get(p)) {
                Boolean failed = over.get(entry.index());
                if (failed != null) marks.put(p, failed || Boolean.TRUE.equals(marks.get(p)));
            }
        }
        tabs.setMarks(marks);
    }

    /** Vrai si la case de la carte index est sur la page affichée du menu. */
    boolean shows(int index) {
        return isOpen() && grid.cell(index) != null;
    }

    /** Vrai quand le menu montre l'onglet MEDIA : le bandeau a besoin d'être relu. */
    boolean onMedia() {
        return isOpen() && media;
    }

    void nowPlaying(org.json.JSONObject result) {
        playing.set(result);
    }

    boolean isOpen() {
        return menu.getVisibility() == View.VISIBLE;
    }

    /** La page a changé : titre, compteur, onglet et LOGS suivent. */
    private void pageShown(int shown, int total) {
        // Pas encore ouvert : aucune catégorie à montrer
        if (categories.isEmpty()) return;
        boolean onRoutines = shown == categories.size();
        boolean onLogs = shown > categories.size();
        if (onLogs && logs.getVisibility() != View.VISIBLE) info.refreshRecent();
        logs.setVisibility(onLogs ? View.VISIBLE : View.GONE);
        String text = Tags.of(onLogs ? LOGS_LABEL : onRoutines ? ROUTINES_LABEL : categories.get(shown).label);
        if (!text.equals(title.getText().toString())) {
            title.setText(text);
            title.glitch();
        }
        page.setText(String.format(Locale.ROOT, "%d/%d", shown + 1, total));
        media = !onLogs && !onRoutines && MEDIA.equals(categories.get(shown).id);
        playing.setVisibility(media ? View.VISIBLE : View.GONE);
        if (media) listener.mediaShown();
        tabs.setSelected(shown);
    }
}
