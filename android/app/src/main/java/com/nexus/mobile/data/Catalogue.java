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

    /** Le délai d'une commande que le serveur n'a pas précisé : sa valeur par défaut. */
    public static final long DEFAULT_TIMEOUT_MS = 10_000;
    /** L'icône d'une commande que le catalogue ne connaît pas. */
    public static final String UNKNOWN_ICON = "info_circled";

    /** « Network scan » → « NETWORK_SCAN » : l'étiquette par défaut d'un libellé. */
    public static String tagOf(String label) {
        return label == null ? "" : label.trim().toUpperCase(java.util.Locale.ROOT).replace(' ', '_');
    }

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
        // Les types de paramètres, comme ParameterDefinition côté serveur (types.d.ts)
        public static final String TEXT = "string";
        public static final String HOST = "host";
        public static final String APP = "app";
        public static final String PERCENT = "percent";
        public static final String MINUTES = "minutes";
        public static final String AUDIO_DEVICE = "audio_device";
        public static final String FILE = "file";
        public static final String SCREENS = "screens";
        public static final String PATH = "path";
        public static final String URL = "url";

        public final String name;
        /** L'un des types ci-dessus. */
        public final String type;
        public final String label;
        public final boolean required;
        /** 0 si aucune limite */
        public final int max;
        public final String placeholder;
        public final String hint;
        /** Contenu personnel (presse-papiers) : le serveur n'en garde que la longueur. */
        public final boolean secret;
        /** Posé par l'application, jamais tapé : aucun champ montré (eavesdrop : « save »). */
        public final boolean hidden;

        Parameter(JSONObject json) {
            name = json.optString("name");
            type = json.optString("type", TEXT);
            label = json.optString("label", name);
            required = json.optBoolean("required", false);
            max = json.optInt("max", 0);
            placeholder = json.optString("placeholder", "");
            hint = json.optString("hint", "");
            secret = json.optBoolean("private", false);
            hidden = json.optBoolean("hidden", false);
        }

        public boolean is(String kind) {
            return kind.equals(type);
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
        /** Le fichier du résultat se télécharge à part (GET /commands/:id/file). */
        public final boolean download;
        /** Nom court en majuscules pour l'étiquette « \\NET_SCAN » (calculé si le serveur n'en donne pas). */
        public final String tag;
        /** Peut servir d'étape de routine : rien à lire au retour. */
        public final boolean routine;

        Command(JSONObject json) {
            id = json.optString("cmd_id");
            category = json.optString("category");
            label = json.optString("label", id);
            icon = json.optString("icon");
            timeout = json.optLong("timeout", DEFAULT_TIMEOUT_MS);
            confirm = json.optBoolean("confirm", false);
            planned = json.optBoolean("planned", false);
            hidden = json.optBoolean("hidden", false);
            download = json.optBoolean("download", false);
            routine = json.optBoolean("routine", false);
            String given = json.optString("tag", "");
            tag = given.isEmpty() ? tagOf(label) : given;
            JSONArray list = json.optJSONArray("parameters");
            for (int i = 0; list != null && i < list.length(); i++) parameters.add(new Parameter(list.optJSONObject(i)));
        }

        /** Le premier paramètre de ce type, ou null. */
        public Parameter parameter(String type) {
            for (Parameter parameter : parameters) if (parameter.is(type)) return parameter;
            return null;
        }

        /** TRANSFER vers le PC : un fichier du téléphone part avec la commande. */
        public boolean sendsFile() {
            return parameter(Parameter.FILE) != null;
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
        return command == null ? UNKNOWN_ICON : command.icon;
    }
}
