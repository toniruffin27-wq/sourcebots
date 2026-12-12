package com.sourcebots.app;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** v0.6: the live list of OpenRouter models that cost nothing (id ends in ":free", price 0), cached for the picker. No key needed. */
final class FreeModels {
    private FreeModels() {}
    static final String LIST_URL = "https://openrouter.ai/api/v1/models";
    static final String FALLBACK = "google/gemma-4-31b-it:free";

    static List<String> fetch(SharedPreferences p) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(LIST_URL).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(30000);
        if (c.getResponseCode() != 200) throw new Exception("Couldn't load the model list (HTTP " + c.getResponseCode() + ").");
        JSONArray a = new JSONObject(GitHub.read(c.getInputStream())).getJSONArray("data");
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject m = a.getJSONObject(i);
            JSONObject pr = m.optJSONObject("pricing");
            boolean zero = pr != null && "0".equals(pr.optString("prompt", "x")) && "0".equals(pr.optString("completion", "x"));
            String id = m.getString("id");
            if (BuildLogic.isFreeId(id) && zero && BuildLogic.refuseModel(id, false) == null) ids.add(id);
        }
        p.edit().putString("freeModels", new JSONArray(ids).toString()).putLong("freeModelsAt", System.currentTimeMillis()).apply();
        return ids;
    }

    static List<String> cached(SharedPreferences p) {
        List<String> out = new ArrayList<>();
        try { JSONArray a = new JSONArray(p.getString("freeModels", "[]")); for (int i = 0; i < a.length(); i++) out.add(a.getString(i)); } catch (Exception ignored) {}
        return out;
    }

    /** v0.8.5: the cached free list (refreshed daily), used to cycle to another free model when one is rate-limited. May be empty offline. */
    static List<String> pool(SharedPreferences p) {
        List<String> ids = cached(p);
        if (ids.isEmpty() || System.currentTimeMillis() - p.getLong("freeModelsAt", 0) > 86_400_000L) { try { ids = fetch(p); } catch (Exception ignored) {} }
        return ids;
    }

    /** The model to use: Kate's pick, else the best free one from the (refreshed daily) list. */
    static String resolve(SharedPreferences p, String saved, boolean forCode) {
        if (saved != null && !saved.trim().isEmpty() && !"openrouter/auto".equals(saved.trim())) return saved.trim();   // v0.5 default counts as blank
        List<String> ids = pool(p);
        String best = BuildLogic.pickFree(ids, forCode);
        return best == null ? FALLBACK : best;
    }
}
