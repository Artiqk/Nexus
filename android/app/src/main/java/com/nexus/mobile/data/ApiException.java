package com.nexus.mobile.data;

/**
 * Une erreur du serveur ou du réseau. Se fier à {@link #code}, le texte peut changer
 * (docs/PROTOCOLE.md, « Erreurs »).
 */
public class ApiException extends Exception {

    /** Le serveur est injoignable : pas de réseau, mauvaise adresse, serveur arrêté. */
    public static final String NETWORK = "NETWORK";
    /** La réponse n'est pas du JSON Nexus : souvent un proxy ou une mauvaise adresse. */
    public static final String BAD_RESPONSE = "BAD_RESPONSE";
    /** Adresse http:// hors du réseau local : rien n'a été envoyé. */
    public static final String EXPOSED = "EXPOSED";

    /** Le défi est arrivé trop longtemps après l'empreinte : la clé ne signe plus. */
    public static final String TOO_SLOW = "TOO_SLOW";

    public final String code;
    /** Code HTTP, ou 0 si la requête n'a pas abouti. */
    public final int http;

    public ApiException(String code, String message, int http) {
        super(message);
        this.code = code;
        this.http = http;
    }

    /** Le PC s'est reverrouillé pour ce téléphone (5 min sans commande, ou serveur redémarré) : repasser par HACK. */
    public boolean isLocked() {
        return "LOCKED".equals(code);
    }

    /** Le jeton n'est plus valable : appareil révoqué depuis le tableau de bord. */
    public boolean isUnauthorized() {
        return "UNAUTHORIZED".equals(code);
    }
}
