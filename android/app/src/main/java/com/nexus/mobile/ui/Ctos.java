package com.nexus.mobile.ui;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * CTOS (0.19) : des programmes factices, sur le téléphone seul. Rien n'est envoyé nulle part
 * (sauf la carte OpenStreetMap de CITY) : appareils, fichiers et adresses sont tirés au sort.
 * Ici : les réglages gardés (domaine, rails) et l'invention des appareils d'un domaine.
 */
final class Ctos {

    private static final String FILE = "ctos";
    static final String DEFAULT_DOMAIN = "example.com";
    /** Durée de l'intrusion : pare-feu faible ou renforcé. */
    static final long WEAK_MS = 30_000;
    static final long HARDENED_MS = 90_000;
    /** Le routeur au centre et quatre appareils autour : la carte tient sans défiler. */
    private static final int DEVICES = 4;
    private static final int STEM_MAX = 7;

    private Ctos() {
    }

    // --- Réglages gardés --------------------------------------------------------------------

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    static String domain(Context context) {
        return prefs(context).getString("domain", DEFAULT_DOMAIN);
    }

    static void setDomain(Context context, String value) {
        prefs(context).edit().putString("domain", value).apply();
    }

    /** Les rails et les champs des pages, gardés d'une ouverture à l'autre. */
    static boolean flag(Context context, String key) {
        return prefs(context).getBoolean(key, false);
    }

    static void setFlag(Context context, String key, boolean on) {
        prefs(context).edit().putBoolean(key, on).apply();
    }

    static String text(Context context, String key, String fallback) {
        return prefs(context).getString(key, fallback);
    }

    static void setText(Context context, String key, String value) {
        prefs(context).edit().putString(key, value).apply();
    }

    // --- Les appareils d'un domaine ---------------------------------------------------------

    /** Un appareil inventé : de quoi remplir sa carte, son menu et ses programmes. */
    static final class Device {
        final String icon;
        final String name;
        final String ip;
        final String os;
        final String user;
        final String folder;
        final String[] facts;
        final String[] files;

        Device(String icon, String name, String ip, String os, String user, String folder, String[] facts, String[] files) {
            this.icon = icon;
            this.name = name;
            this.ip = ip;
            this.os = os;
            this.user = user;
            this.folder = folder;
            this.facts = facts;
            this.files = files;
        }
    }

    /** La dernière intrusion : son domaine, le routeur et les appareils (null avant la première). */
    static String breached;
    static Device router;
    static List<Device> devices;
    /** L'appareil ouvert en dernier, en cyan sur la carte ; -1 aucun. */
    static int opened = -1;

    private static final String[] USERS = {"m.durand", "j.martin", "s.bernard", "l.petit", "a.moreau", "c.laurent", "t.roux", "n.garnier"};
    private static final String[] PCS = {"RECEPTION", "ACCOUNTS", "DIRECTOR", "HR", "DESK"};
    private static final String[] PHONES = {"IPHONE", "PIXEL", "GALAXY"};
    private static final String[] PRINTERS = {"LASERJET", "OFFICEJET", "WORKFORCE"};
    /** Les sortes d'appareils autour du routeur, tirées sans remise. */
    private static final String[] KINDS = {"pc", "pc", "phone", "nas", "printer", "cctv"};

    /** Tire les appareils du domaine : une nouvelle liste à chaque intrusion. */
    static void breach(String domain, Random random) {
        String stem = stem(domain);
        int net = 1 + random.nextInt(250);
        breached = domain;
        opened = -1;
        router = new Device("router", stem + "-RTR-01", "10." + net + ".0.1", "routeros 7", "admin", "/etc/config",
                new String[]{"UPLINK 1 GBPS · FIBRE", (DEVICES + 1) + " LEASES · DHCP", "OPEN 22 · 443"},
                new String[]{"config.backup|84 KB", "dhcp_leases.txt|12 KB", "wifi_keys.txt|2 KB", "syslog.txt|38 MB"});
        List<String> kinds = new ArrayList<>();
        Collections.addAll(kinds, KINDS);
        Collections.shuffle(kinds, random);
        List<Device> list = new ArrayList<>();
        for (int i = 0; i < DEVICES; i++) list.add(device(kinds.get(i), stem, net, i, random));
        devices = list;
    }

    /** « mairie-paris.fr » → « MAIRIE » : le début du domaine, pour nommer les appareils. */
    static String stem(String domain) {
        String first = domain.trim().toUpperCase(Locale.ROOT).split("[.]")[0].replaceAll("[^A-Z0-9-]", "");
        first = first.split("-")[0];
        if (first.isEmpty()) first = "HOST";
        return first.length() > STEM_MAX ? first.substring(0, STEM_MAX) : first;
    }

    private static Device device(String kind, String stem, int net, int index, Random r) {
        String user = USERS[r.nextInt(USERS.length)];
        String ip = "10." + net + "." + (index / 2 + 1) + "." + (2 + r.nextInt(250));
        String owner = user.substring(user.indexOf('.') + 1).toUpperCase(Locale.ROOT);
        switch (kind) {
            case "phone":
                String model = PHONES[r.nextInt(PHONES.length)];
                return new Device("phone", model + "-" + owner, ip, model.equals("IPHONE") ? "ios 18" : "android 15", user, "/DCIM/Camera",
                        new String[]{"OWNER · " + user, "BATTERY " + (20 + r.nextInt(80)) + " % · 5G", "OPEN 62078"},
                        new String[]{"photos/ (" + (800 + r.nextInt(3000)) + ")|1.8 GB", "messages.db|214 MB", "contacts.vcf|1.1 MB", "notes.txt|?"});
            case "nas":
                return new Device("server", stem + "-NAS-0" + (1 + r.nextInt(3)), ip, "dsm 7", "admin", "/volume1/archive",
                        new String[]{"4 DISKS · RAID 5", "USED " + (2 + r.nextInt(9)) + " OF 12 TB", "OPEN 445 · 5000"},
                        new String[]{"backup_2026.tar|1.2 GB", "payroll.xlsx|4.6 MB", "archive_scans.zip|880 MB", "keys.kdbx|?"});
            case "printer":
                return new Device("popup", "HP-" + PRINTERS[r.nextInt(PRINTERS.length)] + "-" + (1 + r.nextInt(4)) + "F", ip, "firmware 4.2", "guest", "/spool",
                        new String[]{"TONER " + (5 + r.nextInt(90)) + " %", "QUEUE " + r.nextInt(6) + " JOBS", "OPEN 9100 · 631"},
                        new String[]{"last_jobs.pdf|18 MB", "scan_0042.pdf|2.4 MB", "address_book.csv|96 KB", "config.xml|?"});
            case "cctv":
                return new Device("webcam", stem + "-DVR-01", ip, "linux 3.10", "admin", "/mnt/records",
                        new String[]{(4 + 4 * r.nextInt(3)) + " CAMERAS · 1080P", "RECORDING 24/7", "OPEN 554 · 8000"},
                        new String[]{"cam01_today.mp4|3.1 GB", "cam02_today.mp4|2.9 GB", "cam_lobby.mp4|1.4 GB", "users.db|?"});
            default:
                return new Device("computer", "PC-" + PCS[r.nextInt(PCS.length)] + "-0" + (1 + r.nextInt(9)), ip, "windows 11", user,
                        "C:\\Users\\" + user + "\\Documents",
                        new String[]{"USER · " + user, "UPTIME " + (1 + r.nextInt(30)) + " D · " + screens(r), "OPEN 3389 · 445"},
                        new String[]{"budget_2027.xlsx|2.1 MB", "council_minutes.docx|8.4 MB", "mails.pst|412 MB", "passwords.txt|?"});
        }
    }

    private static String screens(Random r) {
        int n = 1 + r.nextInt(3);
        return n + (n == 1 ? " SCREEN" : " SCREENS");
    }

    /** Ce qu'on « envoie » à un appareil : toujours la même charge. */
    static final String[] UPLOAD = {"payload.dll|184 KB", "rootkit.sys|6.8 GB", "autorun.inf|92 MB", "readme.txt|1.2 MB"};
}
