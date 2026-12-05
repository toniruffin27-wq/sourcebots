package com.sourcebots.app;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * v0.7.6: the secure hand-over panel's storage. The whole list is one AES-GCM blob, encrypted with its own Android Keystore key
 * (the key never leaves Keystore). Values are never logged, never exported and never put in a brain prompt.
 */
final class VaultStore {
    private VaultStore() {}
    private static final String ALIAS = "sourcebots_vault_key";
    private static final String PREF = "vaultEnc";
    private static volatile List<String[]> guardCache = null;

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
        return g.generateKey();
    }

    static boolean has(SharedPreferences p) { return p.getString(PREF, null) != null; }

    static List<VaultLogic.Entry> load(SharedPreferences p) {
        List<VaultLogic.Entry> out = new ArrayList<>();
        String s = p.getString(PREF, null);
        if (s == null || !s.contains(":")) return out;
        try {
            String[] parts = s.split(":", 2);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            JSONArray a = new JSONArray(new String(c.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                VaultLogic.Entry e = new VaultLogic.Entry();
                e.kind = o.optString("kind", VaultLogic.LOGIN); e.name = o.optString("name"); e.updated = o.optLong("updated");
                JSONObject f = o.optJSONObject("f");
                if (f != null) for (Iterator<String> it = f.keys(); it.hasNext(); ) { String k = it.next(); if (VaultLogic.knownField(e.kind, k)) e.f.put(k, f.optString(k)); }
                out.add(e);
            }
        } catch (Exception ignored) { /* unreadable: show an empty panel; nothing is guessed */ }
        return out;
    }

    static void save(SharedPreferences p, List<VaultLogic.Entry> list) throws Exception {
        JSONArray a = new JSONArray();
        for (VaultLogic.Entry e : list) {
            JSONObject f = new JSONObject();
            for (String k : e.f.keySet()) if (!e.f.get(k).isEmpty()) f.put(k, e.f.get(k));
            a.put(new JSONObject().put("kind", e.kind).put("name", e.name).put("updated", e.updated).put("f", f));
        }
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] ct = c.doFinal(a.toString().getBytes(StandardCharsets.UTF_8));
        p.edit().putString(PREF, Base64.encodeToString(c.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(ct, Base64.NO_WRAP)).commit();
        guardCache = VaultLogic.guardPairs(list);
    }

    /** Hides any saved user name, password or card number that shows up in text bound for a brain. */
    static String guard(SharedPreferences p, String text) {
        if (text == null || text.isEmpty() || p == null) return text;
        List<String[]> g = guardCache;
        if (g == null) { g = has(p) ? VaultLogic.guardPairs(load(p)) : new ArrayList<>(); guardCache = g; }
        return VaultLogic.redact(text, g);
    }

    static String forBrain(SharedPreferences p) { return has(p) ? VaultLogic.forBrain(load(p)) : ""; }

    static String resolve(SharedPreferences p, String ref) { return VaultLogic.resolve(load(p), ref); }
}
