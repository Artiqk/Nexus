package com.nexus.mobile.ui;

import android.content.Context;
import android.util.JsonReader;
import android.util.JsonToken;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * La carte de CITY : routes, feux et bâtiments à 500 m, d'OpenStreetMap par l'API Overpass
 * (le seul appel réseau de CTOS). Les points sont en mètres autour du centre (x vers l'est,
 * y vers le sud). Chaque zone chargée est gardée sur le téléphone : sans réseau, la plus
 * proche resservira.
 */
final class CtosMap {

    static final int RADIUS_M = 500;
    /** Une zone gardée resert si on est à moins de ça de son centre. */
    private static final double REUSE_M = 250;
    private static final int KEEP_AREAS = 8;
    private static final int VERSION = 1;
    private static final int TIMEOUT_MS = 30_000;
    private static final double M_PER_DEG_LAT = 110_540;
    private static final double M_PER_DEG_LON = 111_320;
    private static final String[] SERVERS = {
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
    };
    /** Routes : celles qu'on voit sur un plan de ville (pas les chemins ni les escaliers). */
    private static final String ROADS = "^(motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|pedestrian|service)$";
    private static final List<String> MAJOR = Arrays.asList("motorway", "trunk", "primary", "secondary");

    final double lat;
    final double lon;
    /** Chaque route : x0, y0, x1, y1… en mètres. */
    final List<float[]> roads = new ArrayList<>();
    final List<Boolean> major = new ArrayList<>();
    /** Feux : x, y à la suite. */
    float[] signals = new float[0];
    /** Chaque bâtiment : son contour, x0, y0, x1, y1… */
    final List<float[]> buildings = new ArrayList<>();
    /** Distance depuis laquelle la zone a été prise (cache plus loin que REUSE_M), en m. */
    double away;

    CtosMap(double lat, double lon) {
        this.lat = lat;
        this.lon = lon;
    }

    interface Progress {
        void counts(int roads, int signals, int buildings);
    }

    // --- Overpass -------------------------------------------------------------------------

    static String query(double lat, double lon) {
        String around = String.format(Locale.ROOT, "(around:%d,%.6f,%.6f)", RADIUS_M, lat, lon);
        return "[out:json][timeout:25];("
                + "way[\"highway\"~\"" + ROADS + "\"]" + around + ";"
                + "node[\"highway\"=\"traffic_signals\"]" + around + ";"
                + "way[\"building\"]" + around + ";"
                + ");out geom;";
    }

    /** Charge la zone (bloquant : à appeler hors du fil principal), en lisant au fil de l'eau. */
    static CtosMap fetch(double lat, double lon, Progress progress) throws IOException {
        IOException last = null;
        for (String server : SERVERS) {
            HttpURLConnection http = null;
            try {
                http = (HttpURLConnection) new URL(server).openConnection();
                http.setConnectTimeout(TIMEOUT_MS);
                http.setReadTimeout(TIMEOUT_MS);
                http.setRequestMethod("POST");
                http.setDoOutput(true);
                // Un nom de client neutre : rien sur la personne ni le téléphone
                http.setRequestProperty("User-Agent", "Nexus-CTOS/1.0");
                http.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                byte[] body = ("data=" + URLEncoder.encode(query(lat, lon), "UTF-8")).getBytes(StandardCharsets.UTF_8);
                try (OutputStream out = http.getOutputStream()) {
                    out.write(body);
                }
                if (http.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("Overpass answered " + http.getResponseCode());
                try (InputStream in = new BufferedInputStream(http.getInputStream())) {
                    return parse(in, lat, lon, progress);
                }
            } catch (IOException | RuntimeException e) {
                last = e instanceof IOException ? (IOException) e : new IOException(e);
            } finally {
                if (http != null) http.disconnect();
            }
        }
        throw last;
    }

    /** Lit la réponse JSON d'Overpass (« out geom ») sans la garder en mémoire. */
    static CtosMap parse(InputStream in, double lat, double lon, Progress progress) throws IOException {
        CtosMap map = new CtosMap(lat, lon);
        List<Float> lights = new ArrayList<>();
        JsonReader json = new JsonReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        json.beginObject();
        while (json.hasNext()) {
            if (!json.nextName().equals("elements")) {
                json.skipValue();
                continue;
            }
            json.beginArray();
            while (json.hasNext()) {
                map.element(json, lights);
                if (progress != null) progress.counts(map.roads.size(), lights.size() / 2, map.buildings.size());
            }
            json.endArray();
        }
        json.endObject();
        map.signals = new float[lights.size()];
        for (int i = 0; i < lights.size(); i++) map.signals[i] = lights.get(i);
        return map;
    }

    private void element(JsonReader json, List<Float> lights) throws IOException {
        String type = null;
        double nodeLat = Double.NaN;
        double nodeLon = Double.NaN;
        String highway = null;
        boolean building = false;
        List<Float> points = new ArrayList<>();
        json.beginObject();
        while (json.hasNext()) {
            switch (json.nextName()) {
                case "type":
                    type = json.nextString();
                    break;
                case "lat":
                    nodeLat = json.nextDouble();
                    break;
                case "lon":
                    nodeLon = json.nextDouble();
                    break;
                case "tags":
                    json.beginObject();
                    while (json.hasNext()) {
                        String key = json.nextName();
                        if (json.peek() != JsonToken.STRING) {
                            json.skipValue();
                            continue;
                        }
                        String value = json.nextString();
                        if (key.equals("highway")) highway = value;
                        if (key.equals("building")) building = true;
                    }
                    json.endObject();
                    break;
                case "geometry":
                    json.beginArray();
                    while (json.hasNext()) {
                        if (json.peek() != JsonToken.BEGIN_OBJECT) {
                            json.skipValue(); // un point hors de la réponse (null)
                            continue;
                        }
                        double pLat = Double.NaN;
                        double pLon = Double.NaN;
                        json.beginObject();
                        while (json.hasNext()) {
                            String key = json.nextName();
                            if (key.equals("lat")) pLat = json.nextDouble();
                            else if (key.equals("lon")) pLon = json.nextDouble();
                            else json.skipValue();
                        }
                        json.endObject();
                        if (Double.isNaN(pLat) || Double.isNaN(pLon)) continue;
                        points.add(x(pLon));
                        points.add(y(pLat));
                    }
                    json.endArray();
                    break;
                default:
                    json.skipValue();
            }
        }
        json.endObject();
        if ("node".equals(type)) {
            if (!Double.isNaN(nodeLat) && !Double.isNaN(nodeLon)) {
                lights.add(x(nodeLon));
                lights.add(y(nodeLat));
            }
        } else if ("way".equals(type) && points.size() >= 4) {
            float[] line = new float[points.size()];
            for (int i = 0; i < line.length; i++) line[i] = points.get(i);
            if (building) {
                buildings.add(line);
            } else if (highway != null) {
                roads.add(line);
                major.add(MAJOR.contains(highway));
            }
        }
    }

    private float x(double pLon) {
        return (float) ((pLon - lon) * M_PER_DEG_LON * Math.cos(Math.toRadians(lat)));
    }

    private float y(double pLat) {
        return (float) (-(pLat - lat) * M_PER_DEG_LAT);
    }

    // --- Zones gardées ------------------------------------------------------------------------

    private static File folder(Context context) {
        File dir = new File(context.getFilesDir(), "ctos-map");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return dir;
    }

    /** Distance au sol entre deux points, en mètres (assez juste à l'échelle d'une ville). */
    static double distance(double lat1, double lon1, double lat2, double lon2) {
        double dx = (lon2 - lon1) * M_PER_DEG_LON * Math.cos(Math.toRadians((lat1 + lat2) / 2));
        double dy = (lat2 - lat1) * M_PER_DEG_LAT;
        return Math.hypot(dx, dy);
    }

    /**
     * La zone gardée la plus proche : à moins de REUSE_M si anyDistance est faux, sinon
     * n'importe laquelle (pas de réseau). null s'il n'y en a pas.
     */
    static CtosMap cached(Context context, double lat, double lon, boolean anyDistance) {
        File best = null;
        double bestD = Double.MAX_VALUE;
        File[] files = folder(context).listFiles();
        if (files == null) return null;
        for (File f : files) {
            double[] at = centre(f);
            if (at == null) continue;
            double d = distance(lat, lon, at[0], at[1]);
            if (d < bestD) {
                bestD = d;
                best = f;
            }
        }
        if (best == null || (!anyDistance && bestD > REUSE_M)) return null;
        try {
            CtosMap map = read(best);
            map.away = bestD;
            //noinspection ResultOfMethodCallIgnored
            best.setLastModified(System.currentTimeMillis());
            return map;
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            best.delete();
            return null;
        }
    }

    /** « 48.85660_2.35220.bin » → {lat, lon}. */
    private static double[] centre(File f) {
        String name = f.getName();
        if (!name.endsWith(".bin")) return null;
        String[] parts = name.substring(0, name.length() - 4).split("_");
        if (parts.length != 2) return null;
        try {
            return new double[]{Double.parseDouble(parts[0]), Double.parseDouble(parts[1])};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Garde la zone, et seulement les KEEP_AREAS dernières servies. */
    void save(Context context) {
        File dir = folder(context);
        File f = new File(dir, String.format(Locale.ROOT, "%.5f_%.5f.bin", lat, lon));
        File tmp = new File(dir, f.getName() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            out.writeInt(VERSION);
            writeAll(out, roads);
            for (Boolean b : major) out.writeBoolean(b);
            writeArray(out, signals);
            writeAll(out, buildings);
        } catch (IOException e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
        File[] files = dir.listFiles((d, n) -> n.endsWith(".bin"));
        if (files == null || files.length <= KEEP_AREAS) return;
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        //noinspection ResultOfMethodCallIgnored
        for (int i = KEEP_AREAS; i < files.length; i++) files[i].delete();
    }

    private static CtosMap read(File f) throws IOException {
        double[] at = centre(f);
        if (at == null) throw new IOException("bad name");
        CtosMap map = new CtosMap(at[0], at[1]);
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f)))) {
            if (in.readInt() != VERSION) throw new IOException("old cache");
            readAll(in, map.roads);
            for (int i = 0; i < map.roads.size(); i++) map.major.add(in.readBoolean());
            map.signals = readArray(in);
            readAll(in, map.buildings);
        }
        return map;
    }

    private static void writeAll(DataOutputStream out, List<float[]> list) throws IOException {
        out.writeInt(list.size());
        for (float[] a : list) writeArray(out, a);
    }

    private static void writeArray(DataOutputStream out, float[] a) throws IOException {
        out.writeInt(a.length);
        for (float v : a) out.writeFloat(v);
    }

    private static void readAll(DataInputStream in, List<float[]> list) throws IOException {
        int n = in.readInt();
        for (int i = 0; i < n; i++) list.add(readArray(in));
    }

    private static float[] readArray(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > 1_000_000) throw new IOException("bad cache");
        float[] a = new float[n];
        for (int i = 0; i < n; i++) a[i] = in.readFloat();
        return a;
    }
}
