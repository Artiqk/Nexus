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
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;
import com.nexus.mobile.data.Limits;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.LevelSlider;
import com.nexus.mobile.widget.GlitchTextView;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.RailSwitch;
import com.nexus.mobile.widget.ScreenPicker;
import com.nexus.mobile.widget.Terminal;
import com.nexus.mobile.widget.Timing;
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

    private static final int MESSAGE_LINES = 3;
    private static final int PERCENT = 100;
    private static final int OPAQUE = 255;
    private static final float APP_GAP_DP = 4;
    /** Le début d'un request_id suffit à le reconnaître. */
    private static final int SHORT_ID_CHARS = 8;

    // Tailles du volet, en dp
    private static final float SLIDE_FROM_DP = 60;
    private static final float CORNER_DP = 4;
    private static final float STEP_DP = 3;
    private static final float SIDE_DP = 20;
    private static final float TOP_DP = 10;
    private static final float BOTTOM_DP = 12;
    private static final float HEAD_ICON_DP = 24;
    private static final float HEAD_GAP_DP = 12;
    private static final float HEAD_BOTTOM_DP = 10;
    /** Hauteur minimale de l'en-tête, qu'on peut tirer avec la barre. */
    private static final float TOUCH_DP = 44;
    /** La barre à tirer pour fermer. */
    private static final float BAR_WIDTH_DP = 44;
    private static final float BAR_HEIGHT_DP = 4;
    private static final float BAR_BOTTOM_DP = 8;
    /** Fermé si tiré plus bas que cette part du volet, ou lancé plus vite que FLING_DP_PER_S. */
    private static final float CLOSE_AT = 0.25f;
    private static final float FLING_DP_PER_S = 900;
    private static final int VELOCITY_UNITS_MS = 1000;
    private static final float BODY_BOTTOM_DP = 8;
    private static final float BUTTON_GAP_DP = 20;
    private static final float ACTIONS_TOP_DP = 20;
    private static final float NOTE_TOP_DP = 6;
    private static final float LABEL_TOP_DP = 16;
    private static final float LABEL_BOTTOM_DP = 4;
    private static final float FIELD_TOP_DP = 4;
    private static final float PICK_PAD_DP = 12;
    private static final float APP_PAD_DP = 10;
    private static final float APP_ICON_DP = 20;
    private static final float UPLINK_BOTTOM_DP = 10;
    private static final float RESULT_TOP_DP = 14;
    private static final float FINISH_TOP_DP = 18;
    /** Le volet ne monte pas plus haut que cette part de l'écran. */
    private static final float MAX_HEIGHT = 0.86f;
    /** Un bouton qui n'a rien à envoyer (presse-papiers vide). */
    private static final float DISABLED_ALPHA = 0.5f;
    /** Un argument plus long est coupé dans la ligne de commande affichée. */
    private static final int ARGUMENT_CHARS = 40;
    private static final String CLIPBOARD_TEXT = "text";
    /** Le paramètre de SHELL : une ligne de commande, en police à chasse fixe. */
    private static final String SHELL_PARAMETER = "command";


    private final NexusActivity activity;
    private final FrameLayout host;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private FrameLayout overlay;
    /** Le volet redescend : encore visible, mais déjà fermé pour la page. */
    private boolean closing;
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
        return overlay != null && overlay.getVisibility() == View.VISIBLE && !closing;
    }

    /** Le volet redescend d'où il est (tiré ou non) et son voile s'efface ; il compte comme fermé tout de suite. */
    void close() {
        generation++;
        handler.removeCallbacksAndMessages(null);
        if (!isOpen()) return;
        final View panel = overlay.getChildAt(0);
        if (Pixels.calm(activity) || activity.isDestroyed()) {
            overlay.setVisibility(View.GONE);
            return;
        }
        closing = true;
        panel.animate().translationY(panel.getHeight()).setDuration(Timing.SLIDE_MS).setInterpolator(Timing.IN)
                .setUpdateListener(a -> overlay.getBackground().setAlpha(Math.round(OPAQUE * (1 - a.getAnimatedFraction()))))
                .withEndAction(() -> {
                    closing = false;
                    overlay.setVisibility(View.GONE);
                }).start();
    }

    /**
     * Le haut du volet suit le doigt vers le bas. Relâché assez bas (ou lancé vers le bas),
     * le volet glisse hors de l'écran et se ferme ; sinon il remonte à sa place.
     */
    private final class DragToClose implements View.OnTouchListener {
        private final View panel;
        private float downY;
        private android.view.VelocityTracker velocity;

        DragToClose(View panel) {
            this.panel = panel;
        }

        @Override
        public boolean onTouch(View v, android.view.MotionEvent event) {
            // Déjà en train de redescendre : on ne le rattrape pas
            if (closing) return true;
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    downY = event.getRawY();
                    panel.animate().cancel();
                    velocity = android.view.VelocityTracker.obtain();
                    velocity.addMovement(event);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (velocity != null) velocity.addMovement(event);
                    panel.setTranslationY(Math.max(0, event.getRawY() - downY));
                    return true;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    float dragged = panel.getTranslationY();
                    float speed = 0;
                    if (velocity != null) {
                        velocity.addMovement(event);
                        velocity.computeCurrentVelocity(VELOCITY_UNITS_MS);
                        speed = velocity.getYVelocity();
                        velocity.recycle();
                        velocity = null;
                    }
                    boolean fling = speed > Ui.dp(activity, FLING_DP_PER_S);
                    if (event.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            && (dragged > panel.getHeight() * CLOSE_AT || (fling && dragged > 0))) {
                        close();
                    } else {
                        panel.animate().translationY(0).setDuration(Timing.SLIDE_MS).setInterpolator(Timing.OUT).start();
                    }
                    return true;
                default:
                    return true;
            }
        }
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
        if (!isOpen()) {
            View panel = overlay.getChildAt(0);
            // Rouvert pendant qu'il descendait : la descente s'arrête là
            panel.animate().setUpdateListener(null).cancel();
            closing = false;
            panel.setTranslationY(0);
            overlay.getBackground().setAlpha(OPAQUE);
            overlay.setVisibility(View.VISIBLE);
            if (!Pixels.calm(activity)) {
                panel.setTranslationY(Ui.dp(activity, SLIDE_FROM_DP));
                panel.setAlpha(0f);
                panel.animate().translationY(0).alpha(1f).setDuration(Timing.SLIDE_MS).setInterpolator(Timing.OUT).start();
            }
        }
        headTitle.glitch();
        return body;
    }

    int scrolled() {
        return scroll.getScrollY();
    }

    /** Après open() : remet le défilement, une fois le contenu mesuré. */
    void scrollTo(int y) {
        scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void build() {
        overlay = new FrameLayout(activity);
        overlay.setBackgroundColor(Palette.VOILE_VOLET);
        overlay.setOnClickListener(v -> close());

        LinearLayout panel = new LinearLayout(activity) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int max = (int) (View.MeasureSpec.getSize(heightSpec) * MAX_HEIGHT);
                super.onMeasure(widthSpec, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST));
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(new CoinDrawable(Palette.NOIR, Ui.dp(activity, CORNER_DP)));
        panel.setClickable(true);
        int side = Ui.dp(activity, SIDE_DP);
        panel.setPadding(side, Ui.dp(activity, TOP_DP), side, Ui.dp(activity, BOTTOM_DP));

        LinearLayout header = Ui.row(activity);
        headIcon = Pixels.icon(activity, "info_circled", HEAD_ICON_DP);
        header.addView(headIcon);
        headTitle = new GlitchTextView(activity);
        headTitle.setIdle(false);
        headTitle.setTypeface(Ui.pixel(activity));
        headTitle.setTextSize(TextSize.HEADING);
        headTitle.setTextColor(Palette.CRAIE);
        headTitle.setSingleLine(true);
        headTitle.setIncludeFontPadding(false);
        LinearLayout.LayoutParams titleParams = Ui.weight(1);
        titleParams.leftMargin = Ui.dp(activity, HEAD_GAP_DP);
        header.addView(headTitle, titleParams);
        header.setMinimumHeight(Ui.dp(activity, TOUCH_DP));
        header.setGravity(Gravity.CENTER_VERTICAL);

        // Pas de croix : une barre en haut, qu'on tire vers le bas pour fermer (comme les
        // volets d'Android). Toucher le voile ou le geste retour ferment aussi.
        LinearLayout top = Ui.column(activity);
        View bar = new View(activity);
        bar.setBackground(new CoinDrawable(Palette.BRUME, Ui.dp(activity, BAR_HEIGHT_DP) / 2));
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(Ui.dp(activity, BAR_WIDTH_DP), Ui.dp(activity, BAR_HEIGHT_DP));
        barParams.gravity = Gravity.CENTER_HORIZONTAL;
        barParams.bottomMargin = Ui.dp(activity, BAR_BOTTOM_DP);
        top.addView(bar, barParams);
        top.addView(header, Ui.fill());
        top.setContentDescription("Drag down to close");
        top.setOnTouchListener(new DragToClose(panel));
        panel.addView(top, Ui.margins(Ui.fill(), activity, 0, HEAD_BOTTOM_DP));

        scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        body = Ui.column(activity);
        body.setPadding(0, 0, 0, Ui.dp(activity, BODY_BOTTOM_DP));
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
            if (i > 0) params.leftMargin = Ui.dp(activity, BUTTON_GAP_DP);
            row.addView(buttons[i], params);
        }
        return row;
    }

    // --- Avant l'envoi ------------------------------------------------------------

    /** SCREAMER : la valeur de « face » quand le rail est sur SMILER. */
    static final String SMILER = "smiler";

    /** Point d'entrée d'une tuile : formulaire, confirmation, ou envoi direct. */
    void ask(Agent agent, Catalogue.Command def) {
        String reverse = Card.reverse(def.id, agent);
        Catalogue catalogue = Session.catalogue();
        Catalogue.Command back = reverse == null || catalogue == null ? null : catalogue.command(reverse);
        // CLIPBOARD, TRANSFER : un bouton par sens
        if (back != null) {
            exchange(agent, def, back);
            return;
        }
        // SCREENSHOT sur un PC à un seul écran : rien à choisir, la capture part tout de suite
        boolean onlyScreens = def.parameters.size() == 1 && Catalogue.Parameter.SCREENS.equals(def.parameters.get(0).type);
        if (onlyScreens && Prefs.screenCount(activity, agent.id) == 1) run(agent, def, new JSONObject());
        else if (typed(def)) form(agent, def);
        else if (Prefs.holdToRun(activity, def)) confirm(agent, def);
        else run(agent, def, new JSONObject());
    }

    /** Vrai si la commande a un paramètre à remplir (FILES part toujours du dossier de l'utilisateur). */
    private static boolean typed(Catalogue.Command def) {
        for (Catalogue.Parameter param : def.parameters) if (!param.is(Catalogue.Parameter.PATH)) return true;
        return false;
    }

    /**
     * CLIPBOARD et TRANSFER : deux boutons, Phone > PC et PC > phone. Vers le PC, le
     * presse-papiers du téléphone (montré avant) ou un fichier choisi ; vers le téléphone,
     * le presse-papiers du PC, ou son navigateur de fichiers pour en choisir un.
     */
    private void exchange(final Agent agent, final Catalogue.Command def, final Catalogue.Command back) {
        LinearLayout box = open(def.icon, def.label);
        box.addView(Ui.text(activity, "On " + agent.name, TextSize.BODY, Palette.BRUME));
        final boolean clipboard = CommandIds.CLIPBOARD_SET.equals(def.id);
        final String text = clipboard ? PhoneClipboard.read(activity) : null;
        String what = !clipboard ? "Send a file to the PC, or get one from your user folder. Up to " + Format.limit(Limits.FILE_BYTES) + "."
                : text == null ? "Your phone's clipboard is empty. You can still copy the PC's."
                : "Your phone's clipboard: " + PhoneClipboard.preview(text);
        box.addView(Ui.text(activity, what, TextSize.BODY, Palette.CRAIE), Ui.margins(Ui.fill(), activity, FIELD_TOP_DP, 0));

        TextView toPc = Ui.button(activity, "Phone > PC", Ui.Kind.PRIMARY);
        toPc.setOnClickListener(v -> {
            if (!clipboard) {
                activity.pickFile(file -> runFile(agent, def, file));
                return;
            }
            Catalogue.Parameter field = def.parameter(Catalogue.Parameter.TEXT);
            if (text == null || field == null) {
                activity.toast("Your phone's clipboard is empty.");
            } else if (field.max > 0 && text.length() > field.max) {
                activity.toast("Too long: " + field.max + " characters at most.");
            } else {
                JSONObject params = new JSONObject();
                put(params, field.name, text);
                run(agent, def, params);
            }
        });
        if (clipboard && text == null) toPc.setAlpha(DISABLED_ALPHA);
        TextView toPhone = Ui.button(activity, "PC > phone", Ui.Kind.PRIMARY);
        toPhone.setOnClickListener(v -> run(agent, back, new JSONObject(), clipboard ? null : FilesActivity.MODE_GET));
        box.addView(actions(toPc, toPhone), Ui.margins(Ui.fill(), activity, ACTIONS_TOP_DP, 0));
    }

    /**
     * HOLD TO RUN en mode avancé : le bouton rouge ne réagit qu'à un maintien de 0,5 s ; son
     * libellé compte le pourcentage. Lâcher ou sortir du bouton avant annule ; au bout, son clic part.
     */
    private void holdToClick(final TextView button) {
        final CharSequence label = button.getText();
        final long[] start = {-1};
        final Sfx.Playing[] sound = {null};
        final Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (start[0] < 0) return;
                float p = Math.min(1, (android.os.SystemClock.uptimeMillis() - start[0]) / (float) Timing.HOLD_MS);
                button.setText(String.format(Locale.ROOT, "%s · %d %%", label, Math.round(p * PERCENT)));
                if (p < 1) {
                    button.postDelayed(this, Timing.FRAME_MS);
                    return;
                }
                start[0] = -1;
                button.setText(label);
                button.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                button.callOnClick();
            }
        };
        button.setContentDescription(label + ", hold to run");
        button.setOnTouchListener((v, event) -> {
            switch (event.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    start[0] = android.os.SystemClock.uptimeMillis();
                    v.setPressed(true);
                    sound[0] = Sfx.hold(activity);
                    v.post(tick);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (event.getX() >= 0 && event.getX() < v.getWidth() && event.getY() >= 0 && event.getY() < v.getHeight()) return true;
                    // Sorti du bouton : annulé, comme un doigt levé
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    if (start[0] >= 0) {
                        start[0] = -1;
                        v.removeCallbacks(tick);
                        if (sound[0] != null) sound[0].stop();
                        button.setText(label);
                        activity.toast("Hold " + Format.tenths(Timing.HOLD_MS) + " to " + label.toString().toLowerCase(Locale.ROOT));
                    }
                    return true;
                default:
                    return true;
            }
        });
    }

    private void confirm(final Agent agent, final Catalogue.Command def) {
        LinearLayout box = open(def.icon, def.label);
        box.addView(Ui.text(activity, def.label + " on " + agent.name + " now?", TextSize.STRONG, Palette.CRAIE));
        if (CommandIds.POWER_CATEGORY.equals(def.category) && !CommandIds.BSOD.equals(def.id) && !CommandIds.SCREAMER.equals(def.id)) {
            box.addView(Ui.text(activity, agent.name + " will stop answering until it is back on and its agent reconnects.", TextSize.BODY, Palette.BRUME), Ui.margins(Ui.fill(), activity, NOTE_TOP_DP, 0));
        }
        TextView go = Ui.button(activity, def.label, Ui.Kind.DANGER);
        go.setOnClickListener(v -> run(agent, def, new JSONObject()));
        holdToClick(go);
        TextView cancel = Ui.button(activity, "Cancel", Ui.Kind.LINK);
        cancel.setOnClickListener(v -> close());
        box.addView(actions(go, cancel), Ui.margins(Ui.fill(), activity, ACTIONS_TOP_DP, 0));
    }

    private void form(final Agent agent, final Catalogue.Command def) {
        LinearLayout box = open(def.icon, def.label);
        box.addView(Ui.text(activity, "On " + agent.name, TextSize.BODY, Palette.BRUME));

        final Map<Catalogue.Parameter, EditText> fields = new LinkedHashMap<>();
        final Map<Catalogue.Parameter, TextView> errors = new LinkedHashMap<>();
        final String[] chosenApp = {null};
        final Upload.Picked[] chosenFile = {null};
        final LevelSlider[] slider = {null};
        final ScreenPicker[] picker = {null};
        boolean sendsFile = false;
        for (Catalogue.Parameter param : def.parameters) if (Catalogue.Parameter.FILE.equals(param.type)) sendsFile = true;
        EditText first = null;

        for (Catalogue.Parameter param : def.parameters) {
            // DROP : le nom vient du fichier choisi, il ne se tape pas
            if (sendsFile && !Catalogue.Parameter.FILE.equals(param.type)) continue;
            // Les écrans ont leur propre légende (SCREENS) sous les hexagones, le rail la sienne (FACE)
            if (!Catalogue.Parameter.SCREENS.equals(param.type) && !param.is(Catalogue.Parameter.FACE)) {
                box.addView(Ui.text(activity, param.label + (param.required ? "" : " (optional)"), TextSize.NOTE, Palette.BRUME), Ui.margins(Ui.fill(), activity, LABEL_TOP_DP, LABEL_BOTTOM_DP));
            }
            if (Catalogue.Parameter.SCREENS.equals(param.type)) {
                picker[0] = new ScreenPicker(activity, Ui.pixel(activity));
                final Catalogue.Parameter screensParam = param;
                ScreenChoice.attach(activity, agent, picker[0], () -> {
                    TextView error = errors.get(screensParam);
                    error.setText("At least one screen.");
                    error.setVisibility(View.VISIBLE);
                });
                box.addView(picker[0], Ui.margins(Ui.fill(), activity, LABEL_TOP_DP, 0));
            } else if (param.is(Catalogue.Parameter.FACE)) {
                RailSwitch face = CommandStage.faceRail(activity);
                face.setRight(Prefs.screamerSmiler(activity));
                face.setListener(smiler -> Prefs.setScreamerSmiler(activity, smiler));
                box.addView(face, Ui.margins(Ui.wrap(), activity, LABEL_TOP_DP, 0));
            } else if (Catalogue.Parameter.APP.equals(param.type)) {
                box.addView(appPicker(agent, chosenApp));
            } else if (Catalogue.Parameter.PERCENT.equals(param.type)) {
                slider[0] = new LevelSlider(activity, Ui.pixel(activity), Ui.mono(activity));
                box.addView(slider[0], Ui.fill());
                readVolume(agent, slider[0]);
            } else if (Catalogue.Parameter.FILE.equals(param.type)) {
                final TextView row = Ui.mono(activity, "tap to choose a file (up to " + Format.limit(Limits.FILE_BYTES) + ")", TextSize.BODY, Palette.BRUME);
                row.setBackgroundColor(Palette.ACIER);
                int pickPad = Ui.dp(activity, PICK_PAD_DP);
                row.setPadding(pickPad, pickPad, pickPad, pickPad);
                row.setOnClickListener(v -> activity.pickFile(file -> {
                    chosenFile[0] = file;
                    row.setText(file.describe());
                    row.setTextColor(Palette.CRAIE);
                }));
                box.addView(row, Ui.fill());
            } else {
                EditText field = Ui.field(activity, param.placeholder, param.max);
                if (Catalogue.Parameter.HOST.equals(param.type)) {
                    field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    field.setTypeface(Ui.text(activity));
                } else if (Catalogue.Parameter.MINUTES.equals(param.type)) {
                    // Minuterie d'alimentation : des minutes, vide pour tout de suite
                    field.setInputType(InputType.TYPE_CLASS_NUMBER);
                    field.setTypeface(Ui.mono(activity));
                } else if (SHELL_PARAMETER.equals(param.name)) {
                    field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    field.setTypeface(Ui.mono(activity));
                    field.setMinLines(2);
                } else {
                    field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
                    field.setTypeface(Ui.text(activity));
                    field.setMinLines(MESSAGE_LINES);
                    field.setGravity(Gravity.TOP);
                }
                box.addView(field, Ui.fill());
                fields.put(param, field);
                if (first == null) first = field;
            }
            if (!param.hint.isEmpty() && !param.is(Catalogue.Parameter.FACE)) box.addView(Ui.text(activity, param.hint, TextSize.NOTE, Palette.BRUME), Ui.margins(Ui.fill(), activity, FIELD_TOP_DP, 0));
            TextView error = Ui.text(activity, "", TextSize.NOTE, Palette.ALERTE_TEXTE);
            error.setVisibility(View.GONE);
            box.addView(error, Ui.margins(Ui.fill(), activity, FIELD_TOP_DP, 0));
            errors.put(param, error);
        }

        final boolean hold = Prefs.holdToRun(activity, def);
        TextView send = Ui.button(activity, hold ? def.label : "Send", hold ? Ui.Kind.DANGER : Ui.Kind.PRIMARY);
        TextView cancel = Ui.button(activity, "Cancel", Ui.Kind.LINK);
        cancel.setOnClickListener(v -> close());
        box.addView(actions(send, cancel), Ui.margins(Ui.fill(), activity, ACTIONS_TOP_DP, 0));

        final boolean file = sendsFile;
        send.setOnClickListener(v -> {
            if (file) {
                Catalogue.Parameter param = null;
                for (Catalogue.Parameter p : def.parameters) if (Catalogue.Parameter.FILE.equals(p.type)) param = p;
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
                if (Catalogue.Parameter.APP.equals(param.type)) value = chosenApp[0] == null ? "" : chosenApp[0];
                else if (Catalogue.Parameter.PERCENT.equals(param.type)) value = String.valueOf(slider[0].level());
                else if (Catalogue.Parameter.SCREENS.equals(param.type)) value = ScreenChoice.value(picker[0]);
                else if (param.is(Catalogue.Parameter.FACE)) value = Prefs.screamerSmiler(activity) ? SMILER : "";
                else value = fields.get(param).getText().toString().trim();
                TextView error = errors.get(param);
                if (param.required && value.isEmpty()) {
                    error.setText(Catalogue.Parameter.APP.equals(param.type) ? "Choose an application." : "Required.");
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
        if (hold) holdToClick(send);

        if (first != null) {
            final EditText focus = first;
            focus.requestFocus();
        }
    }

    /** Les applications déclarées par l'agent : une seule sélectionnable, inversée. */
    private View appPicker(Agent agent, final String[] chosen) {
        final LinearLayout list = Ui.column(activity);
        if (agent.apps.isEmpty()) {
            list.addView(Ui.text(activity, "No application is configured on this PC. Add them in the agent's local configuration file.", TextSize.BODY, Palette.ALERTE_TEXTE));
            return list;
        }
        for (final Agent.App app : agent.apps) {
            final LinearLayout row = Ui.row(activity);
            int appPad = Ui.dp(activity, APP_PAD_DP);
            row.setPadding(appPad, appPad, appPad, appPad);
            row.setBackground(CoinDrawable.pressable(Palette.ACIER, Palette.CRAIE, Ui.dp(activity, STEP_DP)));
            final ImageView icon = Pixels.icon(activity, "provisoires/apps", APP_ICON_DP);
            row.addView(icon);
            final TextView name = Ui.text(activity, app.name, TextSize.LEAD, Palette.CRAIE);
            LinearLayout.LayoutParams params = Ui.weight(1);
            params.leftMargin = Ui.dp(activity, HEAD_GAP_DP);
            row.addView(name, params);
            row.setClickable(true);
            row.setOnClickListener(v -> {
                chosen[0] = app.id;
                for (int i = 0; i < list.getChildCount(); i++) {
                    LinearLayout other = (LinearLayout) list.getChildAt(i);
                    boolean on = other == row;
                    other.setSelected(on);
                    ((ImageView) other.getChildAt(0)).setColorFilter(on ? Pixels.ON_LIGHT : null);
                    ((TextView) other.getChildAt(1)).setTextColor(on ? Palette.NOIR : Palette.CRAIE);
                }
            });
            list.addView(row, Ui.margins(Ui.fill(), activity, 0, APP_GAP_DP));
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
        /** L'usage de l'écran qui s'ouvre à la fin (TRANSFER vers le téléphone), ou null. */
        String screenMode;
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
                box.addView(uplink, Ui.margins(Ui.fill(), activity, 0, UPLINK_BOTTOM_DP));
            } else {
                uplink = null;
            }
            Terminal terminal = new Terminal(activity, Ui.mono(activity));
            terminal.print(commandLine, Palette.CRAIE);
            status = terminal.print("  sending…", Palette.BRUME);
            box.addView(terminal, Ui.fill());
            result = Ui.column(activity);
            box.addView(result, Ui.margins(Ui.fill(), activity, RESULT_TOP_DP, 0));
        }

        boolean stale() {
            return owner != generation;
        }
    }

    void run(final Agent agent, final Catalogue.Command def, final JSONObject params) {
        run(agent, def, params, null);
    }

    /** screenMode : l'usage de l'écran qui s'ouvre ensuite (FilesActivity.MODE_GET), ou null. */
    private void run(final Agent agent, final Catalogue.Command def, final JSONObject params, String screenMode) {
        open(def.icon, def.label);
        final Run run = new Run(agent, def, params, true, "> " + def.id + describe(def, params) + "  @" + agent.name);
        run.screenMode = screenMode;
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
                run.deadline = SystemClock.elapsedRealtime() + def.timeout + Timing.FOLLOW_GRACE_MS;
                follow(run, command);
            }

            @Override
            public void failed(ApiException error) {
                if (run.stale() || activity.handleRevoked(error)) return;
                // Refusée par le serveur (PC hors ligne, commande non acceptée…) : la réponse
                // revient du serveur seulement. Réseau coupé : rien n'est revenu du tout.
                Sfx.failure(activity);
                if (error.http > 0) run.uplink.finished(true, true);
                else if (run.uplink != null) run.uplink.setServerDown(true);
                run.status.setText("  refused · " + error.code);
                run.status.setTextColor(Palette.ALERTE_TEXTE);
                problem(run, error.getMessage());
                finishActions(run, null);
            }
        };
    }

    /** VOLUME : place le repère sur le niveau actuel du PC, et le curseur avec. */
    private void readVolume(Agent agent, final LevelSlider slider) {
        if (!agent.commands.contains(CommandIds.VOLUME_GET)) return;
        com.nexus.mobile.data.Runner.run(activity, agent.id, CommandIds.VOLUME_GET, null, (command, error) -> {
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
                "> " + command.cmdId + describe(def, command.parameters) + "  @" + Session.agentName(command.agentId));
        run.requestId = command.requestId;
        run.deadline = SystemClock.elapsedRealtime() + (def == null ? Catalogue.DEFAULT_TIMEOUT_MS : def.timeout) + Timing.FOLLOW_GRACE_MS;
        // Déjà finie : le résultat est là, sans le redemander. Il se construit une fois le volet
        // monté : une longue liste (port scan) prendrait sinon le temps de l'animation.
        if (command.isFinished()) {
            if (sliding) handler.postDelayed(() -> {
                if (!run.stale()) follow(run, command);
            }, Timing.AFTER_SLIDE_MS);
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
                if (run.stale()) return;
                if (run.uplink != null) run.uplink.setServerDown(false);
                follow(run, new Command(json));
            }

            @Override
            public void failed(ApiException error) {
                if (run.stale() || activity.handleRevoked(error)) return;
                if (error.http == 0 && run.uplink != null) run.uplink.setServerDown(true);
                if (SystemClock.elapsedRealtime() > run.deadline || error.isLocked() || "COMMAND_NOT_FOUND".equals(error.code)) {
                    run.status.setText("  lost · " + error.code);
                    run.status.setTextColor(Palette.ALERTE_TEXTE);
                    problem(run, error.getMessage());
                    finishActions(run, null);
                    return;
                }
                run.status.setText("  connection lost, retrying… (" + error.code + ")");
                handler.postDelayed(() -> poll(run), Timing.POLL_RETRY_MS);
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
            run.status.setText("  " + shortId(command.requestId) + " · " + command.status + " · " + Format.tenths(Math.max(0, elapsed)));
            if (SystemClock.elapsedRealtime() > run.deadline) {
                run.status.setText("  no final answer yet · " + command.status);
                problem(run, "The server has not concluded yet. Check Logs in a moment.");
                finishActions(run, null);
                return;
            }
            handler.postDelayed(() -> poll(run), Timing.POLL_MS);
            return;
        }

        if (live) {
            run.uplink.finished(command.isFailed(), command.endedOnServer());
            if (command.isFailed()) Sfx.failure(activity);
            else Sfx.success(activity);
        }
        // PROFILER, NETWORK SCAN : le volet a servi d'attente, leur écran s'ouvre déjà rempli
        boolean page = run.screenMode != null || Prefs.openPage(activity, command.cmdId);
        if (live && !command.isFailed() && run.agent != null && Screens.has(command.cmdId) && page) {
            close();
            Screens.open(activity, run.agent, command, run.screenMode);
            activity.onCommandFinished(command);
            return;
        }
        headTitle.glitch();
        String took = command.took() > 0 ? " · " + Format.duration(command.took()) : "";
        if (command.isFailed()) {
            run.status.setText("  FAILED · " + command.errorCode + took + (live ? "" : when(command)));
            run.status.setTextColor(Palette.ALERTE_TEXTE);
            problem(run, command.errorMessage);
            finishActions(run, null);
        } else {
            run.status.setText("  done" + took + (live ? "" : when(command)));
            run.status.setTextColor(Palette.CRAIE);
            // CLIPBOARD vers le téléphone : le texte du PC part dans le presse-papiers du téléphone
            if (live && CommandIds.CLIPBOARD_GET.equals(command.cmdId) && command.result instanceof JSONObject) {
                String text = ((JSONObject) command.result).optString(CLIPBOARD_TEXT, "");
                PhoneClipboard.write(activity, text);
                run.result.addView(Ui.text(activity, "Copied to your phone's clipboard · " + Format.plural(text.length(), "character") + ".", TextSize.BODY, Palette.CRAIE),
                        Ui.margins(Ui.fill(), activity, 0, FIELD_TOP_DP));
            }
            ResultView.Built built = ResultView.build(activity, command.result, command.resultExpired);
            run.result.addView(built.view, Ui.fill());
            View picture = built.view.findViewWithTag(ResultView.PICTURE);
            if (picture != null) {
                // Toucher la capture l'ouvre en plein écran
                final Bitmap image = built.image;
                final String mime = built.mime;
                final String info = Viewer.shotInfo(((JSONObject) command.result).optString("screens", ""), image);
                picture.setOnClickListener(v -> activity.showImage(image, mime, "Screenshot", info, true, (ImageView) v));
            }
            finishActions(run, built);
        }
        activity.onCommandFinished(command);
    }

    private void problem(Run run, String message) {
        if (message == null || message.isEmpty()) return;
        run.result.addView(Ui.text(activity, message, TextSize.BODY, Palette.ALERTE_TEXTE), Ui.fill());
    }

    private void finishActions(final Run run, final ResultView.Built built) {
        LinearLayout row = Ui.row(activity);
        if (built != null && built.image != null) {
            TextView save = Ui.button(activity, "Save", Ui.Kind.LINK);
            save.setOnClickListener(v -> Gallery.save(activity, built.image, built.mime));
            row.addView(save, Ui.wrap());
        }
        // Plus de lien Close : la barre du haut, le voile et le geste retour ferment le volet
        if (row.getChildCount() > 0) run.result.addView(row, Ui.margins(Ui.fill(), activity, FINISH_TOP_DP, 0));
    }

    // --- Petits outils ---------------------------------------------------------------

    /** Un ancien lancement (LAST RUN, journal) : « · 21:52:10 · 2 h ago ». */
    private static String when(Command command) {
        long at = command.finishedAt > 0 ? command.finishedAt : command.createdAt;
        return at > 0 ? " · " + Format.clock(at) + " · " + Format.ago(at) : "";
    }

    /**
     * « --host 1.1.1.1 », tronqué si c'est un long message. Un paramètre privé (le texte de
     * CLIPBOARD) n'est montré que par sa longueur, comme dans l'historique du serveur.
     */
    private static String describe(Catalogue.Command def, JSONObject params) {
        StringBuilder text = new StringBuilder();
        for (Iterator<String> it = params.keys(); it.hasNext(); ) {
            String key = it.next();
            String value = params.optString(key);
            if (secret(def, key)) value = Format.plural(value.length(), "character");
            if (value.length() > ARGUMENT_CHARS) value = value.substring(0, ARGUMENT_CHARS - 1) + "…";
            text.append(" --").append(key).append(' ').append(value.contains(" ") ? "\"" + value + "\"" : value);
        }
        return text.toString();
    }

    private static boolean secret(Catalogue.Command def, String name) {
        if (def == null) return false;
        for (Catalogue.Parameter param : def.parameters) if (param.name.equals(name)) return param.secret;
        return false;
    }

    private static String shortId(String requestId) {
        return requestId == null ? "?" : requestId.length() > SHORT_ID_CHARS ? requestId.substring(0, SHORT_ID_CHARS) : requestId;
    }

    private static void put(JSONObject json, String key, Object value) {
        try {
            json.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
