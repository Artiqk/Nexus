package com.nexus.mobile.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Garde l'appairage de ce téléphone. Le jeton est chiffré en AES-GCM avec une clé du
 * Keystore Android, qui ne quitte jamais le téléphone (docs/PROTOCOLE.md, § 1).
 */
public final class TokenStore {

    /** AES-GCM : clé de 256 bits, étiquette d'authentification de 128 bits. */
    private static final int KEY_BITS = 256;
    private static final int TAG_BITS = 128;

    private static final String PREFS = "nexus";
    private static final String KEY_ALIAS = "nexus_token_key";
    private static final String KEYSTORE = "AndroidKeyStore";

    /** Ce qui est enregistré après un appairage réussi. */
    public static final class Pairing {
        public final String server;
        public final String token;
        public final String deviceId;
        public final String name;

        public Pairing(String server, String token, String deviceId, String name) {
            this.server = server;
            this.token = token;
            this.deviceId = deviceId;
            this.name = name;
        }
    }

    private TokenStore() {
    }

    public static void save(Context context, Pairing pairing) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] secret = cipher.doFinal(pairing.token.getBytes(StandardCharsets.UTF_8));
        prefs(context).edit()
                .putString("server", pairing.server)
                .putString("device_id", pairing.deviceId)
                .putString("name", pairing.name)
                .putString("token_iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
                .putString("token", Base64.encodeToString(secret, Base64.NO_WRAP))
                .apply();
    }

    /** null si le téléphone n'est pas appairé, ou si la clé a disparu (réinitialisation). */
    public static Pairing load(Context context) {
        SharedPreferences prefs = prefs(context);
        String iv = prefs.getString("token_iv", null);
        String secret = prefs.getString("token", null);
        if (iv == null || secret == null) return null;
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(TAG_BITS, Base64.decode(iv, Base64.NO_WRAP)));
            String token = new String(cipher.doFinal(Base64.decode(secret, Base64.NO_WRAP)), StandardCharsets.UTF_8);
            return new Pairing(prefs.getString("server", ""), token, prefs.getString("device_id", ""), prefs.getString("name", ""));
        } catch (Exception e) {
            clear(context);
            return null;
        }
    }

    /** Oublie le jeton. L'adresse du serveur reste, pour le prochain appairage. */
    public static void clear(Context context) {
        prefs(context).edit().remove("token").remove("token_iv").remove("device_id").remove("name").apply();
    }

    /** Dernière adresse utilisée, pour préremplir l'écran d'appairage. */
    public static String lastServer(Context context) {
        return prefs(context).getString("server", "");
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        if (store.containsAlias(KEY_ALIAS)) return ((KeyStore.SecretKeyEntry) store.getEntry(KEY_ALIAS, null)).getSecretKey();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .build());
        return generator.generateKey();
    }
}
