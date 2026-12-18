package com.nexus.mobile.ui;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Le type d'un fichier du PC, en mots (« JPEG image », « Text document »), d'après son nom. */
final class FileTypes {

    /** Les sortes de file_list : dossier, texte, image ou autre. */
    static final String FOLDER = "folder";
    static final String TEXT = "text";
    static final String IMAGE = "image";

    private static final Map<String, String> NAMES = new HashMap<>();

    static {
        NAMES.put("txt", "Text document");
        NAMES.put("md", "Markdown text");
        NAMES.put("log", "Log file");
        NAMES.put("csv", "CSV table");
        NAMES.put("json", "JSON data");
        NAMES.put("pdf", "PDF document");
        NAMES.put("doc", "Word document");
        NAMES.put("docx", "Word document");
        NAMES.put("xls", "Excel sheet");
        NAMES.put("xlsx", "Excel sheet");
        NAMES.put("ppt", "PowerPoint deck");
        NAMES.put("pptx", "PowerPoint deck");
        NAMES.put("zip", "ZIP archive");
        NAMES.put("rar", "RAR archive");
        NAMES.put("7z", "7-Zip archive");
        NAMES.put("exe", "Program");
        NAMES.put("msi", "Installer");
        NAMES.put("jpg", "JPEG image");
        NAMES.put("jpeg", "JPEG image");
        NAMES.put("mp3", "MP3 audio");
        NAMES.put("wav", "WAV audio");
        NAMES.put("mp4", "MP4 video");
        NAMES.put("mkv", "MKV video");
    }

    private FileTypes() {
    }

    static String describe(String name, String kind) {
        if (FOLDER.equals(kind)) return "Folder";
        int dot = name.lastIndexOf('.');
        String extension = dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        String known = NAMES.get(extension);
        if (known != null) return known;
        String upper = extension.toUpperCase(Locale.ROOT);
        if (IMAGE.equals(kind)) return upper + " image";
        if (TEXT.equals(kind)) return upper.isEmpty() ? "Text" : upper + " text";
        return upper.isEmpty() ? "File" : upper + " file";
    }
}
