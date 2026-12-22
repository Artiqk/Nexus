package com.nexus.mobile.data;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cherche le serveur sur le réseau local : une question en UDP à tout le réseau, et chaque
 * serveur répond son nom et son adresse (server/docs/PROTOCOLE.md, § 1). N'importe quelle
 * machine peut répondre : rien de secret ne part, et l'écran montre l'adresse avant l'appairage.
 */
public final class Discovery {

    /** Un serveur qui a répondu. */
    public static final class Server {
        public final String name;
        public final String url;

        Server(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    public interface Done {
        /** Appelé une fois, sur le fil principal, si l'écran est encore ouvert. */
        void found(List<Server> servers);
    }

    private static final byte[] QUESTION = "NEXUS?1".getBytes(StandardCharsets.US_ASCII);
    private static final int PORT = 3000;
    private static final int PORT_MAX = 65535;
    private static final int SEARCH_MS = 2000;
    /** L'UDP peut se perdre : la question repart plusieurs fois. */
    private static final int ASK_EVERY_MS = 500;
    /** Une fois un serveur trouvé, le temps qu'un autre réponde. */
    private static final int AFTER_FIRST_MS = 600;
    private static final int ANSWER_BYTES_MAX = 1024;
    private static final int NAME_MAX = 40;
    private static final int SERVERS_MAX = 5;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Discovery() {
    }

    public static void search(Activity owner, Done done) {
        new Thread(() -> {
            Map<String, Server> found = new LinkedHashMap<>();
            try {
                listen(found);
            } catch (IOException e) {
                // Pas de réseau : la liste reste vide, l'adresse peut se taper
            }
            MAIN.post(() -> {
                if (!Api.gone(owner)) done.found(new ArrayList<>(found.values()));
            });
        }, "nexus-discovery").start();
    }

    private static void listen(Map<String, Server> found) throws IOException {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            Set<InetAddress> targets = targets();
            byte[] buffer = new byte[ANSWER_BYTES_MAX];
            long now = SystemClock.elapsedRealtime();
            long end = now + SEARCH_MS;
            long ask = now;
            while (now < end && found.size() < SERVERS_MAX) {
                if (now >= ask) {
                    ask(socket, targets);
                    ask = now + ASK_EVERY_MS;
                }
                socket.setSoTimeout((int) Math.max(1, Math.min(end, ask) - now));
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                    Server server = parse(new String(buffer, 0, packet.getLength(), StandardCharsets.UTF_8), packet.getAddress().getHostAddress());
                    if (server != null) {
                        if (found.isEmpty()) end = Math.min(end, SystemClock.elapsedRealtime() + AFTER_FIRST_MS);
                        found.put(server.url, server);
                    }
                } catch (SocketTimeoutException e) {
                    // Personne pour l'instant
                }
                now = SystemClock.elapsedRealtime();
            }
        }
    }

    private static void ask(DatagramSocket socket, Set<InetAddress> targets) {
        for (InetAddress target : targets) {
            try {
                socket.send(new DatagramPacket(QUESTION, QUESTION.length, target, PORT));
            } catch (IOException e) {
                // Un réseau qui refuse la diffusion n'empêche pas d'essayer les autres
            }
        }
    }

    /** 255.255.255.255, et l'adresse de diffusion de chaque réseau (avec un VPN, la première part ailleurs). */
    private static Set<InetAddress> targets() throws IOException {
        Set<InetAddress> targets = new LinkedHashSet<>();
        targets.add(InetAddress.getByName("255.255.255.255"));
        for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!network.isUp() || network.isLoopback()) continue;
            for (InterfaceAddress address : network.getInterfaceAddresses()) {
                if (address.getBroadcast() != null) targets.add(address.getBroadcast());
            }
        }
        return targets;
    }

    /** La réponse vient de n'importe qui : tout est vérifié et borné. null si ce n'est pas Nexus. */
    static Server parse(String text, String from) {
        try {
            JSONObject json = new JSONObject(text);
            int port = json.optInt("port");
            if (json.optInt("nexus") != 1 || port < 1 || port > PORT_MAX) return null;
            String url = json.isNull("url") ? "" : Api.normalizeServer(json.optString("url"));
            if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://" + from + ":" + port;
            String name = json.optString("name").replaceAll("\\p{Cntrl}", "").trim();
            if (name.isEmpty()) name = from;
            return new Server(name.length() > NAME_MAX ? name.substring(0, NAME_MAX) : name, url);
        } catch (JSONException e) {
            return null;
        }
    }
}
