package com.nexus.mobile.data;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;

/**
 * La clé qui déverrouille les PC (HACK). Elle naît dans le Keystore à l'appairage et n'en sort
 * jamais ; Android ne la laisse signer que juste après l'empreinte ou le code du téléphone.
 * Le serveur garde la clé publique (server/docs/PROTOCOLE.md, « Déverrouillage »).
 */
public final class UnlockKey {

    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "nexus_unlock_key";
    /** Après l'empreinte : le temps de demander le défi au serveur et de le signer. */
    private static final int USABLE_SECONDS = 10;

    private UnlockKey() {
    }

    /** Sans verrouillage d'écran, Android n'a rien à vérifier : ni clé, ni HACK. */
    public static boolean phoneIsSecure(Context context) {
        return context.getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    /** Crée la clé (l'ancienne est remplacée). Retourne la clé publique, SPKI en base64. */
    public static String create() throws Exception {
        KeyGenParameterSpec.Builder spec = new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(true);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            spec.setUserAuthenticationParameters(USABLE_SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG | KeyProperties.AUTH_DEVICE_CREDENTIAL);
        } else {
            spec.setUserAuthenticationValidityDurationSeconds(USABLE_SECONDS);
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE);
        generator.initialize(spec.build());
        return Base64.encodeToString(generator.generateKeyPair().getPublic().getEncoded(), Base64.NO_WRAP);
    }

    /** Faux après une mise à jour depuis une version sans verrou, ou si Android a effacé la clé. */
    public static boolean exists() {
        try {
            return store().containsAlias(ALIAS);
        } catch (Exception e) {
            // Keystore en panne passagère : ne pas faire oublier l'appairage pour ça
            return true;
        }
    }

    /** Ce que la signature autorise : ouvrir le PC, ou couper son verrou. */
    public static final String UNLOCK = "nexus-unlock";
    public static final String LOCK_OFF = "nexus-lock-off";

    /** Signe le défi du serveur pour ce PC et cette action. Échoue si l'empreinte ou le code datent de trop. */
    public static String sign(String action, String deviceId, String agentId, String challenge) throws Exception {
        PrivateKey key = (PrivateKey) store().getKey(ALIAS, null);
        if (key == null) throw new KeyStoreException("The unlock key is gone.");
        Signature signature = Signature.getInstance("SHA256withECDSA");
        signature.initSign(key);
        signature.update((action + ":1:" + deviceId + ":" + agentId + ":" + challenge).getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(signature.sign(), Base64.NO_WRAP);
    }

    static void delete() {
        try {
            store().deleteEntry(ALIAS);
        } catch (Exception e) {
            // Rien à faire : la clé ne sert à rien sans appairage, et le prochain la remplace
        }
    }

    private static KeyStore store() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        return store;
    }
}
