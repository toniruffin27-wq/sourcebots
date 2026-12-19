package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * v0.8.13: Pure-Java core for the single-ecosystem event bus shared by SEVZ, SourceBots, and Great Source AI.
 * Handles event envelope creation, validation, ring-buffer history, and zero-reauth handoff payloads.
 */
public final class EcosystemBusLogic {
    private EcosystemBusLogic() {}

    public static final String ACTION_EVENT = "com.sourceai.action.ECOSYSTEM_EVENT";
    public static final String ACTION_HANDOFF = "com.sourceai.action.ECOSYSTEM_HANDOFF";
    public static final String PERMISSION = EcosystemTrust.PERMISSION;
    public static final String AUTHORITY = "com.sourcebots.app.ecosystem";

    public static final String EVT_MEMORY_WRITTEN = "MEMORY_WRITTEN";
    public static final String EVT_BOT_CREATED = "BOT_CREATED";
    public static final String EVT_BOT_DELETED = "BOT_DELETED";
    public static final String EVT_TURN_COMPLETED = "TURN_COMPLETED";
    public static final String EVT_CI_HEALED = "CI_HEALED";
    public static final String EVT_CI_STATUS = "CI_STATUS";
    public static final String EVT_CONTEXT_HANDOFF = "CONTEXT_HANDOFF";
    public static final String EVT_STATE_SYNC = "STATE_SYNC";

    public static final String[] PEER_PACKAGES = { EcosystemTrust.PKG_SEVZ, EcosystemTrust.PKG_GSAI, EcosystemTrust.PKG_HUB };
    private static final int MAX_EVENTS = 100;
    private static final List<JSONObject> RECENT = new ArrayList<>();

    public static JSONObject envelope(String type, String sourcePkg, JSONObject payload) {
        try {
            JSONObject env = new JSONObject();
            env.put("id", UUID.randomUUID().toString());
            env.put("type", type == null ? EVT_STATE_SYNC : type);
            env.put("source", sourcePkg == null ? EcosystemTrust.PKG_SELF : sourcePkg);
            env.put("version", AppVersion.NAME);
            env.put("ts", System.currentTimeMillis());
            env.put("payload", payload == null ? new JSONObject() : payload);
            return env;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static JSONObject parseEnvelope(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try {
            JSONObject o = new JSONObject(raw);
            String type = o.optString("type", "");
            String src = o.optString("source", "");
            if (type.isEmpty() || src.isEmpty()) return null;
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean isTrustedPeer(String pkg) {
        return EcosystemTrust.PKG_SEVZ.equals(pkg)
                || EcosystemTrust.PKG_GSAI.equals(pkg)
                || EcosystemTrust.PKG_HUB.equals(pkg)
                || EcosystemTrust.PKG_SELF.equals(pkg);
    }

    public static synchronized void record(JSONObject envelope) {
        if (envelope == null) return;
        RECENT.add(envelope);
        while (RECENT.size() > MAX_EVENTS) RECENT.remove(0);
    }

    public static synchronized List<JSONObject> recent(int limit) {
        int n = Math.max(0, Math.min(limit, RECENT.size()));
        List<JSONObject> out = new ArrayList<>(n);
        for (int i = RECENT.size() - n; i < RECENT.size(); i++) out.add(RECENT.get(i));
        return Collections.unmodifiableList(out);
    }

    public static synchronized JSONArray recentJson(int limit) {
        JSONArray a = new JSONArray();
        for (JSONObject o : recent(limit)) a.put(o);
        return a;
    }

    public static synchronized void clearForTest() {
        RECENT.clear();
    }

    public static JSONObject handoffPayload(String targetPkg, String botId, String threadId, String summary) {
        try {
            JSONObject o = new JSONObject();
            o.put("source", EcosystemTrust.PKG_SELF);
            o.put("target", targetPkg == null ? "" : targetPkg);
            o.put("botId", botId == null ? "" : botId);
            o.put("threadId", threadId == null ? "" : threadId);
            o.put("summary", summary == null ? "" : summary);
            o.put("zeroReauth", true);
            o.put("ts", System.currentTimeMillis());
            return o;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
