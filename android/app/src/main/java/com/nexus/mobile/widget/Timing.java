package com.nexus.mobile.widget;

import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

/**
 * Toutes les durées de l'application, en millisecondes, au même endroit : échanges avec le
 * serveur, gestes, animations. Une durée se règle ici, et seulement ici. Les deux allures des
 * animations y sont aussi.
 */
public final class Timing {

    // --- Échanges avec le serveur ---

    /** Lecture d'une commande en cours : le protocole conseille 300 à 500 ms. */
    public static final long POLL_MS = 400;
    /** Après une coupure, on relit deux fois moins souvent. */
    public static final long POLL_RETRY_MS = 2 * POLL_MS;
    /** Marge au-delà du délai de la commande avant d'abandonner son suivi. */
    public static final long FOLLOW_GRACE_MS = 15_000;
    /** La liste des PC (carte, affichage avancé). */
    public static final long AGENTS_REFRESH_MS = 3000;
    /** L'état d'un seul PC (écran HACK, affichage simple). */
    public static final long AGENT_REFRESH_MS = 4000;
    /** Les logs, tant qu'ils sont affichés. */
    public static final long LOGS_REFRESH_MS = 5000;
    /** Les jauges en direct du PROFILER. */
    public static final long LIVE_STATS_MS = 1000;
    /** Jamais deux relevés en direct plus rapprochés que ça. */
    public static final long LIVE_STATS_MIN_MS = 200;
    /** Le nombre d'écrans d'un PC est relu au plus une fois par minute. */
    public static final long SCREEN_COUNT_FRESH_MS = 60_000;
    /** Alertes : première relance après une coupure, puis doublée jusqu'au plafond. */
    public static final long ALERTS_FIRST_RETRY_MS = 5_000;
    public static final long ALERTS_MAX_RETRY_MS = 60_000;

    // --- Page d'une commande (affichage simple) ---

    /** Au-delà, l'attente se voit : le chargeur remplace l'icône. */
    public static final long LOADER_AFTER_MS = 400;
    /** Page d'une commande : d'abord un triangle pâle derrière l'icône, le chargeur après 1 s. */
    public static final long COMMAND_LOADER_AFTER_MS = 1000;
    /** Commande réussie : la case cyan et sa coche restent ce temps-là. */
    public static final long DONE_FLASH_MS = 400;
    /** Le temps écoulé, le compte à rebours : un dixième de seconde. */
    public static final long CLOCK_TICK_MS = 100;
    /** AUTO DETAILS : le résultat complet s'ouvre un instant après la fin. */
    public static final long AUTO_DETAILS_MS = 350;
    /** Après un résultat, l'état du PC est relu (il a pu changer). */
    public static final long AFTER_RESULT_REFRESH_MS = 300;
    /** L'icône glisse en place quand on change de commande. */
    public static final long COMMAND_SWAP_MS = 140;
    /** L'icône bat comme un voyant pendant l'attente. */
    public static final long PULSE_MS = 260;
    /** Échec : l'icône rouge clignote. Premier clignement, puis les suivants. */
    public static final long FAILURE_BLINK_FIRST_MS = 120;
    public static final long FAILURE_BLINK_MS = 110;
    /** Un message d'erreur passager (« at least one screen »). */
    public static final long NOTICE_MS = 1500;
    /** \\ROUTINES : la case choisie reste remplie, le temps que son écran s'ouvre. */
    public static final long MENU_PICKED_MS = 180;
    /** Menu vers commande : la case touchée reste blanche un instant, puis grandit jusqu'à la case principale. */
    public static final long MENU_FLASH_MS = 60;
    public static final long MENU_GROW_MS = 180;
    /** Commande vers menu : la case principale rejoint sa place dans la grille. */
    public static final long MENU_BACK_MS = 160;

    // --- D'une page à l'autre ---

    /** Départ et arrivée en douceur : ce qui voyage d'une place à une autre. */
    public static final Interpolator IN_OUT = new PathInterpolator(0.65f, 0f, 0.35f, 1f);
    /** Arrivée en douceur : ce qui entre à l'écran. */
    public static final Interpolator OUT = new DecelerateInterpolator(1.5f);
    /** Départ de plus en plus vite : ce qui quitte l'écran. */
    public static final Interpolator IN = new AccelerateInterpolator();
    /** L'hexagone qui ouvre une page, et celui du retour (HexZoom). */
    public static final long PAGE_OPEN_MS = 300;
    public static final long PAGE_BACK_MS = 200;

    // --- Listes, images, jauges ---

    /** FILES : l'ancien dossier sort d'un côté, le nouveau entre de l'autre. */
    public static final long FOLDER_MS = 160;
    /** PROCESSES : une ligne rejoint son nouveau rang. */
    public static final long ROW_MOVE_MS = 220;
    /** FILES : l'hexagone d'actions grandit et la liste raccourcit, puis l'inverse. */
    public static final long ACTIONS_OPEN_MS = 220;
    public static final long ACTIONS_CLOSE_MS = 160;
    /** Une image grandit depuis sa place jusqu'au plein écran, puis y retourne. */
    public static final long PICTURE_OPEN_MS = 180;
    public static final long PICTURE_BACK_MS = 160;
    /** DISCOVER : la liste se replie et la carte s'étale, ou l'inverse. */
    public static final long LIST_FOLD_MS = 220;
    /** DISCOVER : le paquet va du routeur à ce PC. */
    public static final long MAP_PACKET_MS = 1800;
    /** Une jauge en direct glisse jusqu'à la nouvelle mesure. */
    public static final long METER_MS = 300;

    // --- Démarrage, appairage ---

    /** Le terminal de démarrage s'arrête un instant sur sa dernière ligne avant l'écran suivant. */
    public static final long BOOT_DONE_PAUSE_MS = 380;
    public static final long BOOT_NO_PAIRING_PAUSE_MS = 450;

    // --- Volet du bas, messages ---

    /** La montée du volet du bas. */
    /** Bascule du rail : le bloc s'étire puis se rattrape (conventions, feuille 5). */
    public static final long RAIL_SWITCH_MS = 160;
    public static final long SLIDE_MS = 160;
    /** Un long résultat se construit une fois le volet monté, un peu après. */
    public static final long AFTER_SLIDE_MS = SLIDE_MS + 20;
    /** Un message court reste affiché. */
    public static final long TOAST_MS = 3200;
    /** Il monte en place, puis redescend. */
    public static final long TOAST_IN_MS = 140;
    public static final long TOAST_OUT_MS = 120;

    // --- HACK, appuis maintenus ---

    /** Un appui maintenu (KILL) : le temps de remplir l'hexagone. HACK le remplit seul, dans le même temps. */
    public static final long HOLD_MS = 500;
    /** Une image : l'appui maintenu se dessine à chaque image de l'écran. */
    public static final long FRAME_MS = 16;
    /** HACK : l'hexagone plein se montre avant la coche, sinon son dernier triangle ne se voit pas. */
    public static final long FULL_HEX_MS = 150;
    /** La coche cyan reste affichée avant d'entrer. */
    public static final long GRANTED_CHECK_MS = 750;
    /** La case cyan d'une commande qui laisse un état (BSOD, minuterie, écrans), avant cet état. */
    public static final long GRANTED_MS = 900;

    // --- Animations des composants ---

    /** Un pas du chargeur en hexagone (et du losange HACK). */
    public static final long LOADER_STEP_MS = 80;
    /** Un pas du remplissage d'une case à cocher. */
    public static final long CHECK_STEP_MS = 30;
    /** Un brouillage de titre. */
    public static final long GLITCH_MS = 260;
    /** Un brouillage d'icône. */
    public static final long ICON_GLITCH_MS = 220;
    /** Entre deux brouillages spontanés : au moins le premier, plus jusqu'au second. */
    public static final long IDLE_GLITCH_MIN_MS = 2500;
    public static final long IDLE_GLITCH_SPREAD_MS = 5000;
    /** Une onde autour d'un appareil de la carte du réseau. */
    public static final long PACKET_PULSE_MS = 420;
    /** La vague de carrés qui part de la case principale à l'envoi, jusqu'à sa portée. */
    public static final long WAVE_MS = 750;
    /** La traînée de carrés qu'elle laisse derrière elle, avant de s'effacer. */
    public static final long WAVE_TRAIL_MS = 500;
    /** Pendant l'attente, une nouvelle vague tous les deux tours du chargeur. */
    public static final long WAVE_BEAT_MS = 2 * 6 * LOADER_STEP_MS;
    /** Le curseur du terminal, et le point des jauges en direct. */
    public static final long CURSOR_BLINK_MS = 600;
    /** Deux lettres du terminal qui s'écrivent. */
    public static final long TYPE_MS = 18;

    private Timing() {
    }
}
