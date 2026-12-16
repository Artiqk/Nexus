package com.nexus.mobile.data;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ce que l'application sait pendant qu'elle tourne : l'appairage, le catalogue et le
 * dernier état connu des agents. Tout est rechargé au démarrage (BootActivity).
 */
public final class Session {

    private static TokenStore.Pairing pairing;
    private static Api api;
    private static Catalogue catalogue;
    private static final Map<String, Agent> agents = new LinkedHashMap<>();

    private Session() {
    }

    /** Charge l'appairage enregistré. Retourne false si le téléphone n'est pas appairé. */
    public static boolean open(Context context) {
        if (pairing == null) {
            pairing = TokenStore.load(context.getApplicationContext());
            api = pairing == null ? null : new Api(pairing.server, pairing.token);
        }
        return pairing != null;
    }

    public static void start(Context context, TokenStore.Pairing paired) throws Exception {
        TokenStore.save(context.getApplicationContext(), paired);
        Prefs.setAlertCursor(context, -1);
        pairing = paired;
        api = new Api(paired.server, paired.token);
        catalogue = null;
        agents.clear();
    }

    /** Oublie l'appairage sur ce téléphone. La révocation se fait dans le tableau de bord. */
    public static void forget(Context context) {
        TokenStore.clear(context.getApplicationContext());
        Prefs.setAlertCursor(context, -1);
        pairing = null;
        api = null;
        catalogue = null;
        agents.clear();
    }

    /**
     * Affichage choisi : simple (une grande icône à la fois) ou avancé (carte et fiches).
     * Gardé même si l'appairage est oublié.
     */
    public static boolean simpleDisplay(Context context) {
        return context.getSharedPreferences("nexus", Context.MODE_PRIVATE).getBoolean("simple_display", true);
    }

    public static void setSimpleDisplay(Context context, boolean simple) {
        context.getSharedPreferences("nexus", Context.MODE_PRIVATE).edit().putBoolean("simple_display", simple).apply();
    }

    public static Api api() {
        return api;
    }

    public static TokenStore.Pairing pairing() {
        return pairing;
    }

    public static Catalogue catalogue() {
        return catalogue;
    }

    public static void setCatalogue(Catalogue value) {
        catalogue = value;
    }

    public static void setAgents(List<Agent> list) {
        agents.clear();
        for (Agent agent : list) agents.put(agent.id, agent);
    }

    public static void putAgent(Agent agent) {
        agents.put(agent.id, agent);
    }

    /** Les agents dans l'ordre du serveur (date d'appairage). */
    public static List<Agent> agents() {
        return new ArrayList<>(agents.values());
    }

    /** Le dernier état connu d'un agent, ou null. */
    public static Agent agent(String id) {
        return agents.get(id);
    }

    public static String agentName(String id) {
        Agent agent = agents.get(id);
        return agent == null ? id : agent.name;
    }
}
