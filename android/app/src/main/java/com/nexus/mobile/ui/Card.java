package com.nexus.mobile.ui;

import com.nexus.mobile.data.Agent;
import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.CommandIds;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Une commande prête à envoyer depuis l'affichage simple. Chaque application déclarée par
 * l'agent devient sa propre carte (launch_app avec son app_id déjà rempli).
 */
final class Card {

    /** Clé des cartes d'application : « app:firefox ». */
    private static final String APP_KEY = "app:";

    /**
     * Une carte à deux sens (CLIPBOARD, TRANSFER) : la commande de la tuile part du téléphone
     * vers le PC, l'autre fait le chemin inverse.
     */
    static final class TwoWay {
        final String toPhone;

        TwoWay(String toPhone) {
            this.toPhone = toPhone;
        }
    }

    final Catalogue.Command def;
    final String icon;
    final String label;
    /** L'étiquette « \\NAME » : nom court du catalogue, ou nom de l'application. */
    final String tag;
    final String category;
    final String categoryId;
    final JSONObject preset;
    /** Identifie la carte : brouillons, fichiers choisis, AUTO DETAILS. */
    final String key;
    /** Null si la carte n'a qu'un sens. */
    final TwoWay twoWay;

    private Card(Catalogue.Command def, String label, Catalogue.Category category, JSONObject preset, String key, TwoWay twoWay) {
        this.def = def;
        this.icon = def.icon;
        this.label = label;
        this.tag = Tags.of(label.equals(def.label) ? def.tag : Catalogue.tagOf(label));
        this.category = category.label;
        this.categoryId = category.id;
        this.preset = preset;
        this.key = key;
        this.twoWay = twoWay;
    }

    /** Les commandes utilisables sur ce PC, dans l'ordre du catalogue. */
    static List<Card> build(Catalogue catalogue, Agent agent) {
        List<Card> cards = new ArrayList<>();
        if (agent == null || catalogue == null) return cards;
        for (Catalogue.Category category : catalogue.categories) {
            for (Catalogue.Command def : catalogue.in(category.id)) {
                if (def.planned || !agent.commands.contains(def.id)) continue;
                if (CommandIds.LAUNCH_APP.equals(def.id)) {
                    for (Agent.App app : agent.apps) {
                        cards.add(new Card(def, app.name, category, preset(def, app.id), APP_KEY + app.id, null));
                    }
                } else {
                    cards.add(new Card(def, def.label, category, new JSONObject(), def.id, twoWay(def.id, agent)));
                }
            }
        }
        return cards;
    }

    private static TwoWay twoWay(String cmdId, Agent agent) {
        String reverse = reverse(cmdId, agent);
        return reverse == null ? null : new TwoWay(reverse);
    }

    /**
     * La commande du sens inverse d'une tuile (du PC vers le téléphone), si ce PC l'accepte
     * aussi, ou null : CLIPBOARD lit le presse-papiers du PC, TRANSFER ouvre son navigateur.
     */
    static String reverse(String cmdId, Agent agent) {
        String reverse = CommandIds.CLIPBOARD_SET.equals(cmdId) ? CommandIds.CLIPBOARD_GET
                : CommandIds.DROP_FILE.equals(cmdId) ? CommandIds.FILE_LIST
                : null;
        return reverse != null && agent.commands.contains(reverse) ? reverse : null;
    }

    private static JSONObject preset(Catalogue.Command def, String appId) {
        JSONObject preset = new JSONObject();
        Catalogue.Parameter app = def.parameter(Catalogue.Parameter.APP);
        try {
            preset.put(app == null ? "app_id" : app.name, appId);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        return preset;
    }

    /**
     * Le paramètre à saisir sur la page (obligatoire ou non), ou null. Un fichier (TRANSFER) et
     * un dossier (FILES, qui part toujours du dossier de l'utilisateur) ne se tapent pas ; le
     * visage de SCREAMER a son rail.
     */
    Catalogue.Parameter input() {
        if (def.sendsFile()) return null;
        for (Catalogue.Parameter p : def.parameters) {
            if (!preset.has(p.name) && !p.is(Catalogue.Parameter.PATH) && !p.is(Catalogue.Parameter.FACE)) return p;
        }
        return null;
    }

    boolean is(String cmdId) {
        return def.id.equals(cmdId);
    }

    /** CLIPBOARD : le texte part du presse-papiers du téléphone, il ne se tape pas. */
    boolean sendsClipboard() {
        return is(CommandIds.CLIPBOARD_SET);
    }
}
