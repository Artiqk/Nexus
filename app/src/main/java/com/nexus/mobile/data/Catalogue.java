package com.nexus.mobile.data;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Le catalogue du serveur (GET /api/v1/catalogue) : de quoi construire les menus sans rien
 * écrire en dur. Une commande ajoutée côté serveur apparaît donc ici toute seule.
 */
public final class Catalogue {

    public static final class Category {
        public final String id;
        public final String label;
        public final String icon;

        Category(JSONObject json) {
            id = json.optString("id");
            label = json.optString("label", id);
            icon = json.optString("icon");
        }
    }

    public static final class Parameter {
        public final String name;
        /** « string », « host » ou « app » */
        public final String type;
        public final String label;
        public final boolean required;
        /** 0 si aucune limite */
        public final int max;
        public final String placeholder;
        public final String hint;

        Parameter(JSONObject json) {
            name = json.optString("name");
            type = json.optString("type", "string");
            label = json.optString("label", name);
            required = json.optBoolean("required", false);
            max = json.optInt("max", 0);
            placeholder = json.optString("placeholder", "");
            hint = json.optString("hint", "");
        }
    }

    public static final class Command {
        public final String id;
        public final String category;
        public final String label;
        public final String icon;
        /** Délai maximal en millisecondes, compté par le serveur dès la création. */
        public final long timeout;
        public final List<Parameter> parameters = new ArrayList<>();
        /** Demander confirmation avant l'envoi. */
        public final boolean confirm;
        /** Affichée, pas encore utilisable. */
        public final boolean planned;
        /** Utilisable, mais jamais montrée comme une commande dans les menus (live_stats). */
        public final boolean hidden;

        Command(JSONObject json) {
            id = json.optString("cmd_id");
            category = json.optString("category");
            label = json.optString("label", id);
            icon = json.optString("icon");
            timeout = json.optLong("timeout", 10_000);
            confirm = json.optBoolean("confirm", false);
            planned = json.optBoolean("planned", false);
            hidden = json.optBoolean("hidden", false);
            JSONArray list = json.optJSONArray("parameters");
            for (int i = 0; list != null && i < list.length(); i++) parameters.add(new Parameter(list.optJSONObject(i)));
        }
    }

    public final List<Category> categories = new ArrayList<>();
    /** Dans l'ordre du serveur. */
    public final Map<String, Command> commands = new LinkedHashMap<>();

    public Catalogue(JSONObject json) {
        JSONArray list = json.optJSONArray("categories");
        for (int i = 0; list != null && i < list.length(); i++) categories.add(new Category(list.optJSONObject(i)));
        list = json.optJSONArray("commands");
        for (int i = 0; list != null && i < list.length(); i++) {
            Command command = new Command(list.optJSONObject(i));
            commands.put(command.id, command);
        }
    }

    public List<Command> in(String categoryId) {
        List<Command> found = new ArrayList<>();
        for (Command command : commands.values()) if (command.category.equals(categoryId) && !command.hidden) found.add(command);
        return found;
    }

    /** Une commande du catalogue, ou null. */
    public Command command(String cmdId) {
        return commands.get(cmdId);
    }

    /** Le libellé d'une commande, ou son identifiant si le catalogue ne la connaît pas. */
    public String label(String cmdId) {
        Command command = commands.get(cmdId);
        return command == null ? cmdId : command.label;
    }

    public String icon(String cmdId) {
        Command command = commands.get(cmdId);
        return command == null ? "info_circled" : command.icon;
    }
}
