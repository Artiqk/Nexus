package com.nexus.mobile.ui;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Limits;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.data.UnlockKey;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
import com.nexus.mobile.widget.ScanLine;
import com.nexus.mobile.widget.Scanlines;
import com.nexus.mobile.widget.Timing;

/**
 * Base de tous les écrans : bords à bords, lignes de balayage, messages courts, volet du
 * bas, et retour à l'appairage si le serveur ne reconnaît plus ce téléphone.
 */
public abstract class NexusActivity extends Activity {

    /** L'écart des lignes de balayage, par-dessus tout l'écran. */
    private static final float SCANLINE_DP = 3;
    private static final float TOAST_STEP_DP = 3;
    private static final float TOAST_PAD_X_DP = 16;
    private static final float TOAST_PAD_Y_DP = 10;
    private static final float TOAST_BOTTOM_DP = 24;
    private static final float TOAST_SIDE_DP = 20;
    /** Un message monte d'autant en paraissant, et redescend. */
    private static final float TOAST_RISE_DP = 24;

    /** L'identifiant du PC, passé d'un écran à l'autre. */
    public static final String EXTRA_AGENT = "agent_id";

    /** L'image de la page qu'on vient de quitter, le temps que la suivante paraisse, et le sens du passage. */
    private static android.graphics.Bitmap leaving;
    private static boolean opening;

    protected FrameLayout root;
    /** Vrai tant que cette page est devant : seule la page affichée peut être quittée. */
    private boolean front;
    /** La page affichée, ou null quand l'application est derrière. */
    private static NexusActivity shown;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView toast;
    private CommandSheet sheet;
    private Viewer viewer;
    /** À faire une fois la permission accordée (enregistrer une capture avant Android 10). */
    private Runnable pendingPermission;
    private Runnable refusedPermission;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        root = new FrameLayout(this);
        root.setBackgroundColor(Palette.NOIR);
        root.setForeground(new Scanlines(Pixels.dp(this, SCANLINE_DP)));
        // Android 15 dessine sous les barres système : on garde leur place.
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        setContentView(root);
    }

    /** Pose le contenu de l'écran, sous le volet et les messages. */
    protected void setPage(View page) {
        root.addView(page, 0, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    // --- D'une page à l'autre : le même balayage partout ---------------------------------------

    /** Garde l'image de cette page : la suivante la découvre derrière la ligne cyan (ScanLine). */
    private void leave(boolean toNewPage) {
        if (!front || leaving != null || root.getWidth() == 0 || Pixels.calm(this)) return;
        // Sans les lignes de balayage : la page suivante a déjà les siennes, par-dessus
        android.graphics.drawable.Drawable lines = root.getForeground();
        root.setForeground(null);
        leaving = Ui.snapshot(root);
        root.setForeground(lines);
        opening = toNewPage;
    }

    /** Tous les startActivity passent par ici. Un écran d'Android (fichiers, réglages) garde sa propre transition. */
    @Override
    public void startActivityForResult(Intent intent, int request, Bundle options) {
        boolean ours = intent.getComponent() != null;
        // De HACK au menu : l'animation d'ouverture remplace le balayage
        if (ours && !intent.getBooleanExtra(SimpleActivity.EXTRA_INTRO, false)) leave(true);
        super.startActivityForResult(intent, request, options);
        if (!ours) return;
        overridePendingTransition(0, 0);
        front = false;
    }

    @Override
    public void finish() {
        if (!isFinishing() && !isTaskRoot()) leave(false);
        super.finish();
        if (leaving != null) overridePendingTransition(0, 0);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing()) return;
        front = true;
        shown = this;
        if (leaving == null) return;
        ScanLine.play(root, leaving, opening);
        leaving = null;
    }

    @Override
    protected void onPause() {
        front = false;
        if (shown == this) shown = null;
        super.onPause();
    }

    /** Le volet du bas, créé à la demande. */
    protected CommandSheet sheet() {
        if (sheet == null) sheet = new CommandSheet(this, root);
        return sheet;
    }

    /** Une image en plein écran, par-dessus tout le reste ; info : la ligne sous le titre ; savable ajoute le losange SAVE ; from : la vignette d'où l'image grandit, ou null. */
    void showImage(android.graphics.Bitmap image, String mime, String title, String info, boolean savable, android.widget.ImageView from) {
        if (viewer == null) viewer = new Viewer(this, root);
        viewer.show(image, mime, title, info, savable, from);
    }

    public boolean imageOpen() {
        return viewer != null && viewer.isOpen();
    }

    /** Vrai si la capture en grand ou le volet du bas est ouvert : retour les ferme d'abord. */
    boolean overlayOpen() {
        return imageOpen() || (sheet != null && sheet.isOpen());
    }

    /** Ce qu'on fait du fichier choisi (DROP). */
    interface FilePicked {
        void picked(Upload.Picked file);
    }

    private static final int PICK_FILE = 42;
    private FilePicked filePicked;

    /** Ouvre le sélecteur de fichiers d'Android (aucune permission nécessaire). */
    void pickFile(FilePicked then) {
        filePicked = then;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, PICK_FILE);
        } catch (android.content.ActivityNotFoundException e) {
            toast("No file picker on this phone.");
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == CONFIRM_OWNER && ownerConfirmed != null) {
            Runnable then = result == RESULT_OK ? ownerConfirmed : ownerRefused;
            ownerConfirmed = null;
            then.run();
            return;
        }
        if (request != PICK_FILE || filePicked == null) return;
        FilePicked then = filePicked;
        filePicked = null;
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Upload.Picked file = Upload.describe(getContentResolver(), data.getData());
        if (file.size > Limits.FILE_BYTES) {
            toast(file.name + " is " + Format.bytes(file.size) + ". Files are limited to " + Format.limit(Limits.FILE_BYTES) + ".");
            return;
        }
        then.picked(file);
    }

    // --- L'empreinte ou le code du téléphone, puis le défi du serveur ---------------------------

    private static final int CONFIRM_OWNER = 8;
    private Runnable ownerConfirmed;
    private Runnable ownerRefused;

    /** Android demande l'empreinte ou le code du téléphone, à sa façon. */
    void confirmOwner(String title, String why, Runnable confirmed, Runnable refused) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // L'écran de code d'Android, qui propose aussi l'empreinte
            Intent confirm = getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent(title, why);
            if (confirm == null) {
                refused.run();
                return;
            }
            ownerConfirmed = confirmed;
            ownerRefused = refused;
            startActivityForResult(confirm, CONFIRM_OWNER);
            return;
        }
        new BiometricPrompt.Builder(this)
                .setTitle(title)
                .setSubtitle(why)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
                .authenticate(new CancellationSignal(), getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        confirmed.run();
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence message) {
                        refused.run();
                    }
                });
    }

    /** La réponse au défi du serveur, prête à lui être envoyée. */
    interface Signed {
        void signed(String signature);

        void failed(ApiException error);
    }

    /** Demande un défi et le signe pour action (UnlockKey). À appeler juste après l'empreinte : la clé n'est utilisable que quelques secondes. */
    void signChallenge(String action, String agentId, Signed then) {
        Session.api().post(this, "/api/v1/unlock/challenge", Api.body("agent_id", agentId), new Api.Callback() {
            @Override
            public void done(org.json.JSONObject body) {
                String signature;
                try {
                    signature = UnlockKey.sign(action, Session.pairing().deviceId, agentId, body.optString("challenge"));
                } catch (android.security.keystore.UserNotAuthenticatedException e) {
                    // Le serveur a mis trop longtemps à répondre
                    then.failed(new ApiException(ApiException.TOO_SLOW, "Too slow. Try again.", 0));
                    return;
                } catch (Exception e) {
                    // La clé est perdue : le verrouillage du téléphone a été retiré puis remis
                    pairAgain();
                    return;
                }
                then.signed(signature);
            }

            @Override
            public void failed(ApiException error) {
                then.failed(error);
            }
        });
    }

    void afterPermission(Runnable action) {
        afterPermission(action, () -> toast("Saving needs access to your pictures."));
    }

    void afterPermission(Runnable granted, Runnable refused) {
        pendingPermission = granted;
        refusedPermission = refused;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        Runnable action = pendingPermission;
        pendingPermission = null;
        if (action == null) return;
        if (results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) action.run();
        else refusedPermission.run();
    }

    /** Un message court, inversé, en bas de l'écran. */
    public void toast(String message) {
        if (toast == null) {
            toast = Ui.text(this, "", TextSize.BODY, Palette.NOIR);
            toast.setBackground(new CoinDrawable(Palette.CRAIE, Ui.dp(this, TOAST_STEP_DP)));
            toast.setPadding(Ui.dp(this, TOAST_PAD_X_DP), Ui.dp(this, TOAST_PAD_Y_DP), Ui.dp(this, TOAST_PAD_X_DP), Ui.dp(this, TOAST_PAD_Y_DP));
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            params.bottomMargin = Ui.dp(this, TOAST_BOTTOM_DP);
            params.leftMargin = Ui.dp(this, TOAST_SIDE_DP);
            params.rightMargin = Ui.dp(this, TOAST_SIDE_DP);
            // Caché : le premier message monte comme les autres
            toast.setVisibility(View.GONE);
            root.addView(toast, params);
        }
        toast.bringToFront();
        toast.setText(message);
        boolean calm = Pixels.calm(this);
        if (toast.getVisibility() != View.VISIBLE) {
            toast.setVisibility(View.VISIBLE);
            toast.setTranslationY(Ui.dp(this, TOAST_RISE_DP));
            toast.setAlpha(0f);
        }
        toast.animate().translationY(0).alpha(1f).setDuration(calm ? 0 : Timing.TOAST_IN_MS).setInterpolator(Timing.OUT).start();
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> toast.animate().translationY(Ui.dp(this, TOAST_RISE_DP)).alpha(0f).setDuration(calm ? 0 : Timing.TOAST_OUT_MS)
                .withEndAction(() -> toast.setVisibility(View.GONE)).start(), Timing.TOAST_MS);
    }

    /** Un message court sur la page affichée, quelle qu'elle soit. */
    static void notice(String message) {
        if (shown != null) shown.toast(message);
    }

    /**
     * Le serveur ne reconnaît plus le jeton (appareil révoqué) : on l'oublie et on revient à
     * l'appairage. Retourne vrai si l'erreur a été traitée ainsi. PC reverrouillé : l'écran HACK
     * s'ouvre par-dessus, et la page dessous montre l'échec, prête à recommencer.
     */
    public boolean handleRevoked(ApiException error) {
        if (error.isLocked()) {
            String agentId = getIntent().getStringExtra(EXTRA_AGENT);
            if (front && agentId != null) {
                startActivity(new Intent(this, TargetActivity.class).putExtra(EXTRA_AGENT, agentId).putExtra(TargetActivity.EXTRA_EXPIRED, true));
            }
            return false;
        }
        if (!error.isUnauthorized()) return false;
        toPairing("The server no longer accepts this phone (revoked from the dashboard). Pair it again with a new code.");
        return true;
    }

    /** La clé de déverrouillage manque ou ne vaut plus rien : le téléphone rend son accès, puis se réappaire. */
    void pairAgain() {
        Session.api().delete(null, "/api/v1/me", new Api.Callback() {
            @Override
            public void done(org.json.JSONObject body) {
            }

            @Override
            public void failed(ApiException error) {
                // Serveur injoignable : l'ancien accès reste dans le tableau de bord, à révoquer là-bas
            }
        });
        toPairing("UNLOCK now asks for your fingerprint or PIN, with a key made at pairing. Pair this phone again with a new code.");
    }

    private void toPairing(String notice) {
        Session.forget(this);
        com.nexus.mobile.alerts.AlertService.sync(this);
        Intent intent = new Intent(this, PairingActivity.class);
        intent.putExtra(PairingActivity.EXTRA_NOTICE, notice);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    /** Appelé quand une commande envoyée depuis le volet se termine. */
    public void onCommandFinished(com.nexus.mobile.data.Command command) {
    }

    @Override
    public void onBackPressed() {
        if (imageOpen()) {
            viewer.close();
            return;
        }
        if (sheet != null && sheet.isOpen()) {
            sheet.close();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (sheet != null) sheet.close();
        super.onDestroy();
    }
}
