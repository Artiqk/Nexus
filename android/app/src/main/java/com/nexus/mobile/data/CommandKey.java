package com.nexus.mobile.data;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.util.UUID;

/**
 * La clé qui signe chaque commande (server/docs/PROTOCOLE.md, « Commandes signées »). Le PC
 * n'obéit qu'aux clés approuvées sur place, donc le serveur ne peut rien envoyer lui-même.
 * Elle naît dans le Keystore à la première commande et n'en sort jamais. Elle ne demande pas
 * d'empreinte : UnlockKey s'en charge, une fois par déverrouillage.
 */
public final class CommandKey {

    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "nexus_command_key";
    private static final String CONTEXT = "nexus-command:1:";
    private static final String SHA256 = "SHA-256";
    /** Ni 0, ni O, ni 1, ni I : rien ne se confond en comparant deux écrans. */
    private static final String CODE_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int CODE_CHARS = 16;
    private static final int CODE_GROUP = 4;
    private static final int CODE_BITS = 5;

    private CommandKey() {
    }

    /** Le corps de POST /commands pour cette commande. parameters : un objet JSON. */
    static byte[] body(String agentId, String cmdId, String parameters) throws ApiException {
        return body(agentId, cmdId, parameters, new byte[0], "");
    }

    /**
     * Le même, avec les paramètres en trois morceaux : before, data puis after. data est du
     * base64, qui passe tel quel dans un texte JSON : un fichier de 25 Mo n'est copié qu'une fois.
     */
    public static byte[] body(String agentId, String cmdId, String before, byte[] data, String after) throws ApiException {
        String head = "{\"agent_id\":" + JSONObject.quote(agentId) + ",\"cmd_id\":" + JSONObject.quote(cmdId)
                + ",\"at\":" + System.currentTimeMillis() + ",\"nonce\":\"" + UUID.randomUUID() + "\",\"parameters\":" + before;
        String tail = after + "}";
        try {
            KeyStore.PrivateKeyEntry entry = entry();
            // Condensé ici, puis signé : le Keystore serait très lent à lire un fichier entier
            MessageDigest digest = MessageDigest.getInstance(SHA256);
            digest.update(bytes(CONTEXT + head));
            digest.update(data);
            digest.update(bytes(tail));
            String signature = sign(entry.getPrivateKey(), digest.digest());

            byte[] start = bytes("{\"payload\":\"" + escaped(head));
            byte[] end = bytes(escaped(tail) + "\",\"signature\":\"" + signature + "\",\"key\":\"" + encode(publicKey(entry)) + "\"}");
            ByteArrayOutputStream body = new ByteArrayOutputStream(start.length + data.length + end.length);
            body.write(start, 0, start.length);
            body.write(data, 0, data.length);
            body.write(end, 0, end.length);
            return body.toByteArray();
        } catch (Exception e) {
            throw new ApiException("PHONE_KEY", "This phone could not sign the command: " + e.getMessage(), 0);
        }
    }

    /** Le code de ce téléphone, à comparer avec la fenêtre du PC : « K7QF 2M9X 4TDR 8WNC ». */
    public static String code() throws Exception {
        return codeOf(publicKey(entry()));
    }

    /** Les 80 premiers bits du SHA-256 de la clé, 5 par caractère. Même calcul que l'agent (SignedCommands.CodeOf). */
    static String codeOf(byte[] key) throws Exception {
        byte[] hash = MessageDigest.getInstance(SHA256).digest(key);
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < CODE_CHARS; i++) {
            if (i > 0 && i % CODE_GROUP == 0) code.append(' ');
            int value = 0;
            for (int bit = i * CODE_BITS; bit < (i + 1) * CODE_BITS; bit++) {
                value = value << 1 | hash[bit / Byte.SIZE] >> (Byte.SIZE - 1 - bit % Byte.SIZE) & 1;
            }
            code.append(CODE_ALPHABET.charAt(value));
        }
        return code.toString();
    }

    static synchronized void delete() {
        try {
            store().deleteEntry(ALIAS);
        } catch (Exception e) {
            // Rien à faire : sans appairage, le serveur ne transmet plus rien
        }
    }

    /** Un condensé déjà calculé : la même signature que SHA256withECDSA sur le texte entier. */
    private static String sign(PrivateKey key, byte[] digest) throws Exception {
        Signature signature = Signature.getInstance("NONEwithECDSA");
        signature.initSign(key);
        signature.update(digest);
        return encode(signature.sign());
    }

    /** La clé, créée si elle manque : un téléphone déjà appairé n'a pas à recommencer. */
    private static synchronized KeyStore.PrivateKeyEntry entry() throws Exception {
        KeyStore store = store();
        if (!store.containsAlias(ALIAS)) {
            KeyPairGenerator generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE);
            generator.initialize(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_NONE)
                    .build());
            generator.generateKeyPair();
        }
        return (KeyStore.PrivateKeyEntry) store.getEntry(ALIAS, null);
    }

    private static byte[] publicKey(KeyStore.PrivateKeyEntry entry) {
        return entry.getCertificate().getPublicKey().getEncoded();
    }

    private static KeyStore store() throws Exception {
        KeyStore store = KeyStore.getInstance(KEYSTORE);
        store.load(null);
        return store;
    }

    /** text tel qu'il s'écrit entre les guillemets d'un texte JSON. */
    private static String escaped(String text) {
        String quoted = JSONObject.quote(text);
        return quoted.substring(1, quoted.length() - 1);
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String encode(byte[] value) {
        return Base64.encodeToString(value, Base64.NO_WRAP);
    }
}
