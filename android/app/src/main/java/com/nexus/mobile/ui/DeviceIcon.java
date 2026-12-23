package com.nexus.mobile.ui;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** L'icône d'un appareil du réseau, devinée d'après son nom ; un écran d'ordinateur sinon. */
final class DeviceIcon {

    static final String COMPUTER = "computer";
    static final String ROUTER = "router";

    /** L'icône, puis ce qui la désigne n'importe où dans le nom. L'ordre compte : « android-tv » est une télé. */
    private static final String[][] PARTS = {
            {"tv", "chromecast", "bravia", "roku", "androidtv", "smarttv", "appletv", "googletv", "firetv"},
            {"phone", "phone", "ipad", "android", "galaxy", "pixel", "redmi", "xiaomi", "oneplus", "huawei", "tablet"},
            {"printer", "printer", "imprimante", "epson", "canon", "laserjet", "officejet", "deskjet"},
            {"webcam", "webcam", "camera", "ipcam"},
            {"server", "server", "raspberry", "synology", "diskstation", "qnap", "proxmox"},
            {ROUTER, "router", "gateway", "livebox", "freebox", "bbox", "fritz", "repeater", "unifi"},
    };
    /** Trop courts pour être cherchés dans un mot : le mot entier seulement. */
    private static final String[][] WORDS = {{"tv", "tv"}, {"webcam", "cam"}, {"server", "nas"}, {"server", "pi"}};

    private DeviceIcon() {
    }

    static String of(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        List<String> words = Arrays.asList(low.split("[^a-z]+"));
        for (String[] word : WORDS) if (words.contains(word[1])) return word[0];
        for (String[] group : PARTS) {
            for (int i = 1; i < group.length; i++) if (low.contains(group[i])) return group[0];
        }
        return COMPUTER;
    }
}
