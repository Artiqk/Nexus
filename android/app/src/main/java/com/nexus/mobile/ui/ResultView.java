package com.nexus.mobile.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.nexus.mobile.widget.Palette;

/**
 * Affiche n'importe quel résultat, comme public/js/views/inspector/result.js : les images en
 * image, les listes d'objets en tableau, le reste en fiche. Une nouvelle commande s'affiche
 * donc sans rien changer ici ; ajouter ses champs à LABELS leur donne un libellé lisible.
 */
public final class ResultView {

    private static final float PICTURE_BOTTOM_DP = 12;
    private static final float HEADING_TOP_DP = 14;
    private static final float HEADING_BOTTOM_DP = 4;
    private static final float NOTE_TOP_DP = 12;
    private static final float FACT_PAD_DP = 2;
    private static final float KEY_GAP_DP = 18;

    /** Le repère de l'image d'une capture dans la vue construite (pour l'ouvrir en grand). */
    static final String PICTURE = "picture";


    private static final Map<String, String> LABELS = new HashMap<>();

    static {
        String[] pairs = {
                "reply", "Reply", "host", "Host", "sent", "Sent", "received", "Received", "average_ms", "Average (ms)",
                "hops", "Hops", "hop", "#", "address", "Address", "ms", "ms", "open", "Open ports", "port", "Port",
                "protocol", "Protocol", "process", "Process", "service", "Service", "interface", "Interface", "ipv4", "IPv4",
                "gateway", "Gateway", "dns", "DNS", "hostname", "Hostname", "os", "System", "cpu", "Processor",
                "memory_gb", "Memory (GB)", "memory_used_percent", "Memory used (%)", "user", "User", "locked", "Locked",
                "idle_seconds", "Idle (s)", "muted", "Muted", "volume", "Volume", "text", "Message", "app_id", "Application",
                "screens", "Screens", "width", "Width (px)", "height", "Height (px)",
        };
        for (int i = 0; i < pairs.length; i += 2) LABELS.put(pairs[i], pairs[i + 1]);
    }

    /** Ce que la vue a construit, et la capture d'écran décodée s'il y en a une. */
    public static final class Built {
        public final LinearLayout view;
        public final Bitmap image;
        public final String mime;

        Built(LinearLayout view, Bitmap image, String mime) {
            this.view = view;
            this.image = image;
            this.mime = mime;
        }
    }

    private ResultView() {
    }

    static String label(String key) {
        String known = LABELS.get(key);
        return known != null ? known : key.replace('_', ' ');
    }

    static String scalar(Object value) {
        if (value == null || value == JSONObject.NULL) return "none";
        if (Boolean.TRUE.equals(value)) return "yes";
        if (Boolean.FALSE.equals(value)) return "no";
        return String.valueOf(value);
    }

    public static Built build(Context c, Object result, boolean expired) {
        LinearLayout box = Ui.column(c);
        if (expired) {
            box.addView(Ui.text(c, "This result was temporary (kept 5 minutes in the server's memory) and has been erased.", TextSize.BODY, Palette.BRUME));
            return new Built(box, null, null);
        }
        if (result == null) {
            box.addView(Ui.text(c, "Done, no data returned.", TextSize.BODY, Palette.CRAIE));
            return new Built(box, null, null);
        }
        if (!(result instanceof JSONObject)) {
            box.addView(Ui.mono(c, String.valueOf(result), TextSize.SMALL, Palette.CRAIE));
            return new Built(box, null, null);
        }

        JSONObject json = (JSONObject) result;
        Bitmap image = null;
        String mime = json.optString("mime", "");
        if (("image/png".equals(mime) || "image/jpeg".equals(mime)) && json.opt("data") instanceof String) {
            try {
                byte[] bytes = Base64.decode(json.optString("data"), Base64.DEFAULT);
                image = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            } catch (IllegalArgumentException e) {
                image = null;
            }
            if (image != null) {
                ImageView picture = new ImageView(c);
                picture.setImageBitmap(image);
                picture.setAdjustViewBounds(true);
                picture.setContentDescription("Screenshot of the PC's screen");
                picture.setTag(PICTURE);
                box.addView(picture, Ui.margins(Ui.fill(), c, 0, PICTURE_BOTTOM_DP));
            }
        }

        List<String> lists = new ArrayList<>();
        List<String> values = new ArrayList<>();
        for (Iterator<String> it = json.keys(); it.hasNext(); ) {
            String key = it.next();
            if (key.equals("simulated") || key.equals("mime") || key.equals("data")) continue;
            if (isListOfObjects(json.opt(key))) lists.add(key);
            else values.add(key);
        }

        if (!values.isEmpty()) {
            TableLayout facts = new TableLayout(c);
            facts.setColumnShrinkable(1, true);
            for (String key : values) facts.addView(fact(c, label(key), scalar(json.opt(key))));
            box.addView(facts, Ui.fill());
        }
        for (String key : lists) {
            TextView heading = Ui.text(c, label(key), TextSize.LEAD, Palette.CRAIE);
            heading.setTypeface(Ui.bold(c));
            box.addView(heading, Ui.margins(Ui.fill(), c, HEADING_TOP_DP, HEADING_BOTTOM_DP));
            JSONArray rows = json.optJSONArray(key);
            if (rows == null || rows.length() == 0) box.addView(Ui.text(c, "None", TextSize.BODY, Palette.BRUME));
            else box.addView(table(c, rows));
        }
        if (json.optBoolean("simulated", false)) {
            box.addView(Ui.text(c, "Simulator response: nothing was run on a real PC.", TextSize.NOTE, Palette.BRUME), Ui.margins(Ui.fill(), c, NOTE_TOP_DP, 0));
        }
        return new Built(box, image, mime);
    }

    private static boolean isListOfObjects(Object value) {
        if (!(value instanceof JSONArray)) return false;
        JSONArray array = (JSONArray) value;
        for (int i = 0; i < array.length(); i++) if (!(array.opt(i) instanceof JSONObject)) return false;
        return true;
    }

    private static TableRow fact(Context c, String key, String value) {
        TableRow row = new TableRow(c);
        TextView name = Ui.text(c, key, TextSize.BODY, Palette.BRUME);
        name.setPadding(0, Ui.dp(c, FACT_PAD_DP), Ui.dp(c, KEY_GAP_DP), Ui.dp(c, FACT_PAD_DP));
        TextView text = Ui.mono(c, value, TextSize.NOTE, Palette.CRAIE);
        text.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 2));
        text.setTextIsSelectable(true);
        row.addView(name);
        row.addView(text);
        return row;
    }

    /** Une liste d'objets devient un tableau, défilant de côté s'il est trop large. */
    private static HorizontalScrollView table(Context c, JSONArray rows) {
        Set<String> keys = new LinkedHashSet<>();
        for (int i = 0; i < rows.length(); i++) {
            for (Iterator<String> it = rows.optJSONObject(i).keys(); it.hasNext(); ) keys.add(it.next());
        }
        TableLayout table = new TableLayout(c);
        TableRow head = new TableRow(c);
        for (String key : keys) head.addView(cell(c, label(key), Palette.BRUME, false));
        table.addView(head);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject item = rows.optJSONObject(i);
            TableRow line = new TableRow(c);
            for (String key : keys) line.addView(cell(c, scalar(item.has(key) ? item.opt(key) : null), Palette.CRAIE, true));
            table.addView(line);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(table);
        return scroll;
    }

    private static TextView cell(Context c, String text, int color, boolean mono) {
        TextView view = mono ? Ui.mono(c, text, TextSize.SMALL, color) : Ui.text(c, text, TextSize.NOTE, color);
        view.setPadding(0, Ui.dp(c, FACT_PAD_DP), Ui.dp(c, KEY_GAP_DP), Ui.dp(c, FACT_PAD_DP));
        return view;
    }
}
