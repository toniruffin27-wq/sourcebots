package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** v0.8.5: one chat-completions POST (OpenRouter-compatible) shared by the bots' brain, Hands and the code AI. */
final class AiHttp {
    private AiHttp() {}

    static ModelCycle.Reply post(String url, String key, JSONObject body, int readMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(20000); c.setReadTimeout(readMs);
        c.setRequestMethod("POST"); c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        if (SourceCloudBridge.isBridgeUrl(url)) c.setRequestProperty(SourceCloudBridge.CLIENT_HEADER, SourceCloudBridge.CLIENT_VALUE);   // v0.8.16 zero-paste bridge
        else { c.setRequestProperty("Authorization", "Bearer " + key); c.setRequestProperty("X-Title", "SourceBots"); }
        try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = c.getResponseCode();
        String text = GitHub.read(code >= 400 ? c.getErrorStream() : c.getInputStream());
        c.disconnect();
        return new ModelCycle.Reply(code, text);
    }

    /** choices[0].message.content, or "" when missing. */
    static String content(String json) {
        try {
            JSONArray ch = new JSONObject(json).optJSONArray("choices");
            JSONObject m = ch == null || ch.length() == 0 ? null : ch.getJSONObject(0).optJSONObject("message");
            return m == null ? "" : m.optString("content", "");
        } catch (Exception e) { return ""; }
    }

    /** choices[0].finish_reason ("stop", "length", ...), or "". */
    static String finish(String json) {
        try {
            JSONArray ch = new JSONObject(json).optJSONArray("choices");
            return ch == null || ch.length() == 0 ? "" : ch.getJSONObject(0).optString("finish_reason", "");
        } catch (Exception e) { return ""; }
    }

    /** A 200 with no text counts as "try the next free model". */
    static ModelCycle.Reply checked(ModelCycle.Reply r) { return r.code == 200 && content(r.text).trim().isEmpty() ? new ModelCycle.Reply(200, r.text, true) : r; }
}
