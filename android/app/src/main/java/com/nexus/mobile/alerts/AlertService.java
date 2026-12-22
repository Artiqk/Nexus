package com.nexus.mobile.alerts;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import com.nexus.mobile.R;
import com.nexus.mobile.data.Api;
import com.nexus.mobile.data.ApiException;
import com.nexus.mobile.data.Prefs;
import com.nexus.mobile.data.TokenStore;
import com.nexus.mobile.ui.BootActivity;
import com.nexus.mobile.widget.Palette;
import com.nexus.mobile.widget.Timing;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Date;
import java.util.concurrent.TimeUnit;

/**
 * Écoute les alertes du serveur (GET /api/v1/alerts, requête longue) et les affiche en
 * notifications : un PC passe en ligne ou hors ligne, quelqu'un ouvre ou déverrouille une
 * session sur un PC appairé, un nouvel appareil est appairé.
 *
 * Pas de service de notification extérieur : un service au premier plan garde la requête
 * ouverte, avec une notification discrète permanente, comme Android l'exige. Quand le
 * téléphone dort profondément, Android peut retarder les alertes jusqu'à son prochain réveil.
 */
public class AlertService extends Service {

    private static final String CHANNEL_WATCH = "watch";
    private static final String CHANNEL_PRESENCE = "presence";
    private static final String CHANNEL_INTRUSION = "intrusion";
    private static final int WATCH_ID = 1;
    private static final int WAIT_SECONDS = 25;
    /** Le serveur garde la requête ouverte WAIT_SECONDS secondes ; on lui laisse une marge. */
    private static final int READ_MARGIN_SECONDS = 10;
    private static final int READ_TIMEOUT = (int) TimeUnit.SECONDS.toMillis(WAIT_SECONDS + READ_MARGIN_SECONDS);
    /** Les identifiants d'alertes commencent après ceux réservés (WATCH_ID…). */
    private static final int FIRST_ALERT_ID = 100;

    private volatile boolean running;
    private Thread worker;
    private int nextId = FIRST_ALERT_ID;

    /** Alertes activées, et notifications permises : sans elles, rien ne s'afficherait. */
    public static boolean enabled(Context context) {
        return Prefs.alerts(context) && canNotify(context);
    }

    public static boolean canNotify(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    /** Démarre l'écoute si elle est activée dans les réglages et que le téléphone est appairé. */
    public static void sync(Context context) {
        Intent intent = new Intent(context, AlertService.class);
        if (enabled(context) && TokenStore.load(context) != null) {
            try {
                context.startForegroundService(intent);
            } catch (RuntimeException e) {
                // Démarrage refusé en arrière-plan (Android 12+) : il repartira à l'ouverture de l'application
            }
        } else {
            context.stopService(intent);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        channels();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification watch = builder(CHANNEL_WATCH)
                .setSmallIcon(R.drawable.px_spying)
                .setContentTitle("\\\\NEXUS is watching")
                .setContentText("Alerts for your paired PCs")
                .setOngoing(true)
                .build();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(WATCH_ID, watch, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(WATCH_ID, watch);
        }
        if (!running) {
            running = true;
            worker = new Thread(this::listen, "nexus-alerts");
            worker.start();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (worker != null) worker.interrupt();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void listen() {
        long retry = Timing.ALERTS_FIRST_RETRY_MS;
        while (running) {
            TokenStore.Pairing pairing = TokenStore.load(this);
            if (pairing == null || !Prefs.alerts(this)) break;
            Api api = new Api(pairing.server, pairing.token);
            try {
                long cursor = Prefs.alertCursor(this);
                if (cursor < 0) {
                    // Première écoute : à partir de maintenant, pas d'historique
                    cursor = api.request("GET", "/api/v1/alerts", null).optLong("cursor", 0);
                    Prefs.setAlertCursor(this, cursor);
                }
                JSONObject body = api.request("GET", "/api/v1/alerts?after=" + cursor + "&wait=" + WAIT_SECONDS, null, READ_TIMEOUT);
                JSONArray alerts = body.optJSONArray("alerts");
                for (int i = 0; alerts != null && i < alerts.length(); i++) show(alerts.optJSONObject(i));
                Prefs.setAlertCursor(this, body.optLong("cursor", cursor));
                retry = Timing.ALERTS_FIRST_RETRY_MS;
            } catch (ApiException e) {
                if (e.isUnauthorized() || ApiException.EXPOSED.equals(e.code)) break; // révoqué ou refusé : inutile d'insister
                if ("INVALID_PARAMETER".equals(e.code)) Prefs.setAlertCursor(this, -1);
                try {
                    Thread.sleep(retry);
                } catch (InterruptedException interrupted) {
                    break;
                }
                retry = Math.min(retry * 2, Timing.ALERTS_MAX_RETRY_MS);
            }
        }
        running = false;
        stopSelf();
    }

    private void show(JSONObject alert) {
        if (alert == null) return;
        String kind = alert.optString("kind");
        String pc = alert.optString("agent_name", alert.optString("agent_id"));
        String time = DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(alert.optLong("at", System.currentTimeMillis())));
        Notification.Builder note;
        if ("online".equals(kind)) {
            note = builder(CHANNEL_PRESENCE).setSmallIcon(R.drawable.px_computer)
                    .setContentTitle(pc + " is online").setContentText("Connected at " + time);
        } else if ("offline".equals(kind)) {
            note = builder(CHANNEL_PRESENCE).setSmallIcon(R.drawable.px_computer_off)
                    .setContentTitle(pc + " went offline").setContentText("Lost at " + time);
        } else if ("session".equals(kind)) {
            JSONObject detail = alert.optJSONObject("detail");
            String event = detail == null ? "" : detail.optString("event");
            String user = detail == null || detail.isNull("user") ? "someone" : detail.optString("user");
            String what;
            switch (event) {
                case "logon":
                    what = "signed in";
                    break;
                case "unlock":
                    what = "unlocked the session";
                    break;
                case "remote_connect":
                    what = "connected remotely";
                    break;
                default:
                    return; // verrouillage, déconnexion : rien d'inquiétant, seulement dans le journal
            }
            note = builder(CHANNEL_INTRUSION).setSmallIcon(R.drawable.px_spying)
                    .setContentTitle("Intrusion alert · " + pc)
                    .setContentText(user + " " + what + " at " + time)
                    .setCategory(Notification.CATEGORY_ALARM);
        } else if ("paired".equals(kind)) {
            JSONObject detail = alert.optJSONObject("detail");
            boolean phone = detail != null && "application".equals(detail.optString("type"));
            String text = (phone ? "It can control all your PCs. " : "") + "Paired at " + time + ". Not you? Revoke it in the dashboard.";
            note = builder(CHANNEL_INTRUSION).setSmallIcon(phone ? R.drawable.px_phone : R.drawable.px_computer)
                    .setContentTitle((phone ? "New phone paired · " : "New PC paired · ") + pc)
                    .setContentText(text)
                    .setStyle(new Notification.BigTextStyle().bigText(text));
        } else {
            return;
        }
        Intent open = new Intent(this, BootActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        note.setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setAutoCancel(true)
                .setWhen(alert.optLong("at", System.currentTimeMillis()))
                .setShowWhen(true);
        if (!canNotify(this)) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.notify(nextId++, note.build());
    }

    private Notification.Builder builder(String channel) {
        return new Notification.Builder(this, channel).setColor(Palette.ALERTE);
    }

    private void channels() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) return;
        NotificationChannel watch = new NotificationChannel(CHANNEL_WATCH, "Background watch", NotificationManager.IMPORTANCE_MIN);
        watch.setDescription("Shown while \\\\NEXUS listens for alerts");
        NotificationChannel presence = new NotificationChannel(CHANNEL_PRESENCE, "PC online / offline", NotificationManager.IMPORTANCE_DEFAULT);
        NotificationChannel intrusion = new NotificationChannel(CHANNEL_INTRUSION, "Intrusion alerts", NotificationManager.IMPORTANCE_HIGH);
        intrusion.setDescription("Someone signs in or unlocks one of your PCs, or pairs a new device");
        manager.createNotificationChannel(watch);
        manager.createNotificationChannel(presence);
        manager.createNotificationChannel(intrusion);
    }
}
