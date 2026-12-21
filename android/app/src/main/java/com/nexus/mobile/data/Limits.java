package com.nexus.mobile.data;

/**
 * Les limites partagées avec le serveur et l'agent (mêmes valeurs des deux côtés), au même
 * endroit. Une limite se règle ici, et seulement ici.
 */
public final class Limits {

    public static final long KB = 1024;
    public static final long MB = 1024 * KB;
    public static final long GB = 1024 * MB;
    /** Un fichier envoyé du téléphone vers le PC (DROP). */
    public static final long FILE_BYTES = 25 * MB;
    /** Un fichier reçu du PC (FILES · TRANSFER). */
    public static final long DOWNLOAD_BYTES = 100 * MB;
    /** Une image ouverte sur le téléphone (FILES · OPEN). */
    public static final long IMAGE_PREVIEW_BYTES = 10 * MB;
    /** Le début d'un fichier texte ouvert sur le téléphone (FILES · OPEN). */
    public static final long TEXT_PREVIEW_BYTES = MB;

    private Limits() {
    }
}
