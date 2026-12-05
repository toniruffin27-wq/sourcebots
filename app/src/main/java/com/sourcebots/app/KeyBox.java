package com.sourcebots.app;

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

/** The brain key and connection secrets she types in Settings, encrypted with an AES-GCM key that lives in Android Keystore. The app ships with no key. */
final class KeyBox {
    private KeyBox() {}
    private static final String ALIAS = "sourcebots_brain_key";
    private static final String PREF = "brainKeyEnc";

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }

    static void put(SharedPreferences p, String plain) throws Exception { putAt(p, PREF, plain); }

    private static void putAt(SharedPreferences p, String pref, String plain) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        p.edit().putString(pref, Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)).apply();
    }

    static String get(SharedPreferences p) { return getAt(p, PREF); }

    private static String getAt(SharedPreferences p, String pref) {
        String s = p.getString(pref, null);
        if (s == null || !s.contains(":")) return null;
        try {
            String[] parts = s.split(":", 2);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            return new String(c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) { return null; }
    }

    static boolean has(SharedPreferences p) { return p.getString(PREF, null) != null; }

    static void clear(SharedPreferences p) { p.edit().remove(PREF).apply(); }

    // Connection secrets: same Keystore key, one pref per name ("sec:NAME"). Never shown again, logged, exported or sent to the brain.
    static void putSecret(SharedPreferences p, String name, String plain) throws Exception { putAt(p, "sec:" + name, plain); }
    static String getSecret(SharedPreferences p, String name) { return getAt(p, "sec:" + name); }
    static boolean hasSecret(SharedPreferences p, String name) { return p.getString("sec:" + name, null) != null; }
    static void removeSecret(SharedPreferences p, String name) { p.edit().remove("sec:" + name).apply(); }
}
