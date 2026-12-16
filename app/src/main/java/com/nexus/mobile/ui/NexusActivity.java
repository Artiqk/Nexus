package com.nexus.mobile.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Limits;
import com.nexus.mobile.data.Session;
import com.nexus.mobile.widget.CoinDrawable;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Pixels;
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

    /** L'identifiant du PC, passé d'un écran à l'autre. */
    public static final String EXTRA_AGENT = "agent_id";

    protected FrameLayout root;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView toast;
    private CommandSheet sheet;
    private Viewer viewer;
    /** À faire une fois la permission accordée (enregistrer une capture avant Android 10). */
    private Runnable pendingPermission;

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
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
    }

    /** Pose le contenu de l'écran, sous le volet et les messages. */
    protected void setPage(View page) {
        root.addView(page, 0, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    /** Le volet du bas, créé à la demande. */
    protected CommandSheet sheet() {
        if (sheet == null) sheet = new CommandSheet(this, root);
        return sheet;
    }

    /** La capture en plein écran (zoom, enregistrer), par-dessus tout le reste. */
    void showImage(android.graphics.Bitmap image, String mime) {
        showImage(image, mime, "Screenshot", true);
    }

    /** Une image en plein écran ; savable ajoute le bouton Save. */
    void showImage(android.graphics.Bitmap image, String mime, String title, boolean savable) {
        if (viewer == null) viewer = new Viewer(this, root);
        viewer.show(image, mime, title, savable);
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

    void afterPermission(Runnable action) {
        pendingPermission = action;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        Runnable action = pendingPermission;
        pendingPermission = null;
        if (action == null) return;
        if (results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) action.run();
        else toast("Saving needs access to your pictures.");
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
            root.addView(toast, params);
        }
        toast.bringToFront();
        toast.setText(message);
        toast.setVisibility(View.VISIBLE);
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(() -> toast.setVisibility(View.GONE), Timing.TOAST_MS);
    }

    /**
     * Le serveur ne reconnaît plus le jeton (appareil révoqué) : on l'oublie et on revient à
     * l'appairage. Retourne vrai si l'erreur a été traitée ainsi.
     */
    public boolean handleRevoked(ApiException error) {
        if (!error.isUnauthorized()) return false;
        Session.forget(this);
        Intent intent = new Intent(this, PairingActivity.class);
        intent.putExtra(PairingActivity.EXTRA_NOTICE, "The server no longer accepts this phone (revoked from the dashboard). Pair it again with a new code.");
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
        return true;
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
