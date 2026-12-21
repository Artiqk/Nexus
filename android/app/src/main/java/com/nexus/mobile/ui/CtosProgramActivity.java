package com.nexus.mobile.ui;

import android.os.Bundle;

/**
 * Un programme d'un appareil piraté (TRANSFER, TRACE, DESTRUCT) : sa page, faite comme une
 * page de commande, puis son plein écran. Retour : le menu de l'appareil.
 */
public class CtosProgramActivity extends CtosBase {

    static final String EXTRA_PROGRAM = "program";
    private static final int TRANSFER = 0;
    private static final int TRACE = 1;

    private CtosPage page;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        final Ctos.Device device = CtosDeviceActivity.device(getIntent().getIntExtra(CtosDeviceActivity.EXTRA_INDEX, -1));
        final int program = getIntent().getIntExtra(EXTRA_PROGRAM, TRANSFER);
        if (device == null) {
            finish();
            return;
        }
        page = new CtosPage(this, "CTOS", "phone only · no PC", CtosDeviceActivity.ICONS[program]);
        page.counter.setText("0" + (program + 1) + "/0" + CtosDeviceActivity.PROGRAMS.length);
        page.tag.setText(CtosPage.path(device.name, CtosDeviceActivity.PROGRAMS[program]));
        if (program == TRANSFER) {
            page.rail("Direction", "DIRECTION", "↓ DOWNLOAD", "↑ UPLOAD", "upload");
            page.field("Folder", "folder:" + device.name, device.folder);
            page.ready("\\\\READY", "tap to launch full screen");
            page.onTap(() -> showFull(new CtosTransferView(this, device, Ctos.flag(this, "upload"), this::back)));
        } else if (program == TRACE) {
            page.rail("Trace", "TRACE", "OWNER", "LOCATION", "trace_location");
            final android.widget.EditText reveal = page.field("Reveal · shown at the end", "reveal", "YOUR KITCHEN");
            page.ready("\\\\READY", "tap to launch full screen");
            page.onTap(() -> showFull(new CtosTraceView(this, device, Ctos.flag(this, "trace_location"),
                    CtosPage.value(reveal, "YOUR KITCHEN"), this::back)));
        } else {
            page.rail("Countdown", "COUNTDOWN", "10 S", "30 S", "destruct_30");
            page.rail("At zero", "AT ZERO", "CRACKED", "JUST KIDDING", "just_kidding");
            page.ready("\\\\READY", "hold to arm");
            page.onHold(() -> showFull(new CtosDestructView(this, device.name, Ctos.flag(this, "destruct_30") ? 30 : 10,
                    !Ctos.flag(this, "just_kidding"), finished -> {
                        // La fin de DESTRUCT ramène au menu de l'appareil
                        if (finished) finish();
                        else back(false);
                    })));
        }
        setPage(page.root);
    }

    private void back(boolean finished) {
        closeFull();
        page.reset(finished);
    }

    @Override
    protected void onPause() {
        if (page != null) page.cancelHold();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (page != null) page.destroy();
        super.onDestroy();
    }
}
