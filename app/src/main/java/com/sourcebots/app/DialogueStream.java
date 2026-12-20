package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/** v0.7.2: posts an OpenAI-style chat request with stream=true and hands each text piece on as it arrives (no Android classes). */
final class DialogueStream {
    private DialogueStream() {}

    interface Pieces { void piece(String text); }

    /** code[0] gets the HTTP status; gotAny[0] turns true once any text arrived. Stops reading as soon as cancel is set (barge-in). */
    static void post(String url, String key, JSONObject body, Pieces sink, AtomicBoolean cancel, int[] code, boolean[] gotAny, int connectMs) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(connectMs); c.setReadTimeout(90000);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            c.setRequestProperty("Accept", "text/event-stream");
            if (SourceCloudBridge.isBridgeUrl(url)) c.setRequestProperty(SourceCloudBridge.CLIENT_HEADER, SourceCloudBridge.CLIENT_VALUE);   // v0.8.16 zero-paste bridge
            else if (key != null) { c.setRequestProperty("Authorization", "Bearer " + key); c.setRequestProperty("X-Title", "SourceBots"); }
            try (OutputStream o = c.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            code[0] = c.getResponseCode();
            if (code[0] >= 400) return;
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while (!cancel.get() && (line = r.readLine()) != null) {
                    String piece = piece(line);
                    if (piece == null) continue;
                    if (piece.equals(DONE)) break;
                    gotAny[0] = true;
                    sink.piece(piece);
                }
            }
        } finally { c.disconnect(); }
    }

    static final String DONE = "\u0000done";

    /** The text in one stream line, DONE at the end, or null when the line has no text (comments, role-only or empty deltas). */
    static String piece(String line) {
        String d = DialogueLogic.sseData(line);
        if (d == null) return null;
        if (d.isEmpty()) return DONE;
        try {
            JSONArray ch = new JSONObject(d).optJSONArray("choices");
            if (ch == null || ch.length() == 0) return null;
            JSONObject delta = ch.getJSONObject(0).optJSONObject("delta");
            if (delta == null || delta.isNull("content")) return null;
            String p = delta.optString("content", "");
            return p.isEmpty() ? null : p;
        } catch (Exception e) { return null; }
    }
}
