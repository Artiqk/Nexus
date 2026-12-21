package com.nexus.mobile.ui;

import android.view.KeyEvent;
import android.widget.FrameLayout;

/**
 * Base des écrans CTOS : un plein écran (CtosFull) peut se poser par-dessus la page. Volume
 * bas le fait avancer au prochain temps fort ; retour le ferme comme le coin haut gauche.
 */
abstract class CtosBase extends NexusActivity {

    private CtosFull full;

    void showFull(CtosFull view) {
        closeFull();
        full = view;
        root.addView(view, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    void closeFull() {
        if (full == null) return;
        root.removeView(full);
        full = null;
    }

    boolean fullOpen() {
        return full != null;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && full != null) {
            full.skip();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        if (full != null) {
            full.finish(false);
            return;
        }
        super.onBackPressed();
    }
}
