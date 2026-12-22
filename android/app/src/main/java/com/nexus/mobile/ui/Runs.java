package com.nexus.mobile.ui;

import com.nexus.mobile.data.Catalogue;
import com.nexus.mobile.data.Command;
import com.nexus.mobile.data.CommandIds;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Les commandes lancées depuis leur page et pas encore vues finies, tous PC confondus. Quitter la
 * page (ou le PC) ne les arrête pas : le menu montre celles qui tournent (bord cyan) et celles qui
 * ont fini (DONE, FAILED) jusqu'à ce qu'on les ouvre. Gardées tant que l'application vit.
 */
final class Runs {

    /** Un lancement : son suivi tant qu'il tourne, puis sa fin. */
    static final class Entry implements CommandRun.Listener {
        final String agentId;
        /** La carte (Card.key) et son nom, sans les barres. */
        final String key;
        final String name;
        final Catalogue.Command def;
        final JSONObject params;
        /** Le suivi, ou null une fois la commande finie. */
        CommandRun run;
        boolean over;
        Command command;
        String code;
        String message;

        Entry(String agentId, Card card, Catalogue.Command def, JSONObject params) {
            this.agentId = agentId;
            this.key = card.key;
            this.name = card.tag.replace(Tags.PREFIX, "");
            this.def = def;
            this.params = params;
        }

        boolean isFailed() {
            return command == null || command.isFailed();
        }

        @Override
        public void finished(Command command) {
            end(command.errorCode, command.errorMessage, command);
        }

        @Override
        public void failed(String code, String message, Command command) {
            end(code, message, command);
        }

        private void end(String code, String message, Command command) {
            this.code = code;
            this.message = message;
            this.command = command;
            over = true;
            // Le suivi tient l'écran qui l'a lancé : ne pas le garder avec le résultat
            run = null;
            boolean seen = screen != null && screen.agentId().equals(agentId) && screen.ended(this);
            if (isState(command)) remove(this);
            else if (!seen) NexusActivity.notice(name + (isFailed() ? " failed" : " finished"));
        }
    }

    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();
    /** L'écran du PC ouvert en ce moment, ou null. */
    static SimpleActivity screen;

    private Runs() {
    }

    private static String id(String agentId, String key) {
        return agentId + "\n" + key;
    }

    /** Un nouveau lancement remplace le précédent de la même carte. */
    static void put(Entry entry) {
        Entry before = ENTRIES.put(id(entry.agentId, entry.key), entry);
        if (before != null && before.run != null) before.run.cancel();
    }

    static Entry get(String agentId, String key) {
        return ENTRIES.get(id(agentId, key));
    }

    /** La fin a été vue. */
    static void remove(Entry entry) {
        ENTRIES.remove(id(entry.agentId, entry.key), entry);
    }

    static List<Entry> of(String agentId) {
        List<Entry> found = new ArrayList<>();
        for (Entry entry : ENTRIES.values()) if (entry.agentId.equals(agentId)) found.add(entry);
        return found;
    }

    /** Appairage oublié : plus rien à suivre. */
    static void clear() {
        for (Entry entry : ENTRIES.values()) if (entry.run != null) entry.run.cancel();
        ENTRIES.clear();
    }

    /** Blackout, BSOD, minuterie : la case du menu montre déjà l'état du PC, pas de DONE en plus. */
    static boolean isState(Command command) {
        if (command == null || command.isFailed() || !(command.result instanceof JSONObject)) return false;
        return CommandIds.BLACKOUT.equals(command.cmdId) || CommandIds.BSOD.equals(command.cmdId)
                || ((JSONObject) command.result).optJSONObject("timer") != null;
    }
}
