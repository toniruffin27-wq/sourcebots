package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * v0.6 on-device fallback brain: Sev's llama-server in Termux on this tablet (OpenAI-compatible, http://127.0.0.1:8081).
 * Free and unlimited but slower, with a much smaller context than cloud models. Start it with: sh ~/sev/sev-start
 */
final class LocalLlm {
    private LocalLlm() {}
    static final String URL_BASE = "http://127.0.0.1:8081/v1";
    static final String LABEL = "On-device Sev (free, slower)";

    static String chat(JSONArray messages, int maxTokens) throws Exception {
        JSONObject body = new JSONObject().put("model", "local").put("messages", messages).put("temperature", 0.3).put("max_tokens", maxTokens).put("stream", false);
        HttpURLConnection c;
        try {
            c = (HttpURLConnection) new URL(URL_BASE + "/chat/completions").openConnection();
            c.setConnectTimeout(3000); c.setReadTimeout(600000);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        } catch (java.io.IOException e) {
            throw new Exception("The on-device Sev brain isn't running. In Termux run: sh ~/sev/sev-start  (or use Termux \u2192 Start Sev in SourceBots).");
        }
        int code = c.getResponseCode();
        String text = GitHub.read(code >= 400 ? c.getErrorStream() : c.getInputStream());
        c.disconnect();
        if (code >= 400) throw new Exception("The on-device Sev brain answered with an error (HTTP " + code + "). Its context is small; try a shorter request.");
        JSONArray ch = new JSONObject(text).optJSONArray("choices");
        String out = ch == null || ch.length() == 0 || ch.getJSONObject(0).optJSONObject("message") == null ? "" : ch.getJSONObject(0).getJSONObject("message").optString("content", "");
        if (out.trim().isEmpty()) throw new Exception("The on-device Sev brain sent back an empty answer.");
        return out.trim();
    }

    static JSONArray msgs(String system, String user) throws Exception {
        return new JSONArray().put(new JSONObject().put("role", "system").put("content", system)).put(new JSONObject().put("role", "user").put("content", user));
    }
}
