package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.9.0 persistent autonomous conversation threads. Pure Java (org.json + java.io).
 * Each session keeps ordered turns, a rolling summary, an optional pending question, and a handoff object.
 */
public final class ConversationThreads {
    private final File file;
    private final File dir;
    private JSONArray sessions;
    private static final int MAX_TURNS = 200;
    private static final int SUMMARY_MAX = 1200;

    public ConversationThreads(File dir) {
        this.dir = dir;
        this.file = new File(dir, "ecosystem-threads.json");
        load();
    }

    private void load() {
        try {
            if (file.exists()) sessions = new JSONArray(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            else sessions = new JSONArray();
            if (sessions == null) sessions = new JSONArray();
        } catch (Exception e) { sessions = new JSONArray(); }
    }

    private void save() {
        try {
            if (dir != null && !dir.exists()) dir.mkdirs();
            Files.write(file.toPath(), sessions.toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    private int find(String sessionId) {
        for (int i = 0; i < sessions.length(); i++) {
            JSONObject s = sessions.optJSONObject(i);
            if (s != null && sessionId.equals(s.optString("session_id"))) return i;
        }
        return -1;
    }

    public synchronized JSONObject open(String sessionId) {
        String id = EcosystemProtocol.isUuid(sessionId) ? sessionId : EcosystemProtocol.newId();
        int i = find(id);
        if (i >= 0) return sessions.optJSONObject(i);
        try {
            JSONObject s = new JSONObject().put("session_id", id).put("created_at", EcosystemProtocol.isoNow())
                    .put("updated_at", EcosystemProtocol.isoNow()).put("summary", "")
                    .put("pending_question", JSONObject.NULL).put("handoff", JSONObject.NULL).put("turns", new JSONArray());
            sessions.put(s);
            save();
            return s;
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    /** Appends a turn and updates the rolling summary. role is user, assistant, or system. */
    public synchronized JSONObject addTurn(String sessionId, String role, String text, long nowMs,
                                           String nextStep, String question) {
        JSONObject s = open(sessionId);
        try {
            JSONArray turns = s.optJSONArray("turns");
            if (turns == null) { turns = new JSONArray(); s.put("turns", turns); }
            JSONObject t = new JSONObject();
            t.put("turn_id", EcosystemProtocol.newId());
            t.put("role", role == null ? "user" : role);
            t.put("text", text == null ? "" : text);
            t.put("created_at", EcosystemProtocol.iso(nowMs <= 0 ? System.currentTimeMillis() : nowMs));
            t.put("next_step", nextStep == null ? "" : nextStep);
            t.put("question", question == null || question.trim().isEmpty() ? JSONObject.NULL : question.trim());
            turns.put(t);
            while (turns.length() > MAX_TURNS) turns.remove(0);
            String old = s.optString("summary", "");
            String add = (role == null ? "user" : role) + ": " + oneLine(text, 240);
            String sum = old.isEmpty() ? add : old + "\n" + add;
            if (sum.length() > SUMMARY_MAX) sum = sum.substring(sum.length() - SUMMARY_MAX);
            s.put("summary", sum);
            s.put("updated_at", EcosystemProtocol.iso(nowMs <= 0 ? System.currentTimeMillis() : nowMs));
            if (question != null && !question.trim().isEmpty()) s.put("pending_question", question.trim());
            else if ("user".equals(role)) s.put("pending_question", JSONObject.NULL);
            save();
            return t;
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public synchronized List<JSONObject> turns(String sessionId) {
        int i = find(sessionId);
        List<JSONObject> out = new ArrayList<>();
        if (i < 0) return out;
        JSONArray a = sessions.optJSONObject(i).optJSONArray("turns");
        if (a != null) for (int k = 0; k < a.length(); k++) {
            JSONObject t = a.optJSONObject(k);
            if (t != null) out.add(t);
        }
        return out;
    }

    public synchronized String summary(String sessionId) {
        int i = find(sessionId);
        return i < 0 ? "" : sessions.optJSONObject(i).optString("summary", "");
    }

    public synchronized String pendingQuestion(String sessionId) {
        int i = find(sessionId);
        if (i < 0) return "";
        JSONObject s = sessions.optJSONObject(i);
        return s == null || s.isNull("pending_question") ? "" : s.optString("pending_question", "");
    }

    public synchronized void setHandoff(String sessionId, String type, JSONObject payload) {
        JSONObject s = open(sessionId);
        try {
            s.put("handoff", EcosystemProtocol.handoff(type, payload));
            save();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public synchronized JSONObject handoff(String sessionId) {
        int i = find(sessionId);
        if (i < 0) return null;
        return sessions.optJSONObject(i).optJSONObject("handoff");
    }

    public synchronized List<JSONObject> sessions() {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < sessions.length(); i++) {
            JSONObject s = sessions.optJSONObject(i);
            if (s != null) out.add(s);
        }
        return out;
    }

    private static String oneLine(String text, int max) {
        String s = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        return s.length() <= max ? s : s.substring(0, max - 1) + "\u2026";
    }
}
