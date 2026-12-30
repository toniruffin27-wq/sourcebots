package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.9.0 durable local IssueEvent outbox. Pure Java (org.json + java.io) so retry and dedupe logic is unit-tested.
 * Retry delays are 1m, 5m, 15m, then 1h. The bot never drops an event on network failure.
 */
public final class EcoIssueOutbox {
    private final File file;
    private final File dir;
    private JSONArray rows;

    public static final long[] BACKOFF_MS = {60_000L, 5 * 60_000L, 15 * 60_000L, 60 * 60_000L};

    public EcoIssueOutbox(File dir) {
        this.dir = dir;
        this.file = new File(dir, "issue-outbox.json");
        load();
    }

    private void load() {
        try {
            if (file.exists()) {
                rows = new JSONArray(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
                if (rows == null) rows = new JSONArray();
            } else rows = new JSONArray();
        } catch (Exception e) { rows = new JSONArray(); }
    }

    private void save() {
        try {
            if (dir != null && !dir.exists()) dir.mkdirs();
            Files.write(file.toPath(), rows.toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { /* the in-memory queue still holds the event for this run */ }
    }

    /** Adds a new event. Duplicate fingerprint or dedupe key is ignored. Returns true when added. */
    public boolean enqueue(JSONObject event) {
        List<String> errors = EcoIssueEvent.validate(event);
        if (!errors.isEmpty()) throw new IllegalArgumentException("Invalid IssueEvent: " + EcosystemProtocol.errorsText(errors));
        String fp = event.optString("fingerprint"), key = event.optString("dedupe_key");
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            JSONObject old = row == null ? null : row.optJSONObject("event");
            if (old == null) continue;
            if (fp.equals(old.optString("fingerprint")) || key.equals(old.optString("dedupe_key"))) return false;
        }
        try {
            rows.put(new JSONObject().put("event", new JSONObject(event.toString())).put("attempts", 0).put("next_at", 0L));
            save();
            return true;
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public int size() {
        int n = 0;
        for (int i = 0; i < rows.length(); i++) if (rows.optJSONObject(i) != null) n++;
        return n;
    }

    public int pendingCount(long nowMs) { return pending(nowMs).size(); }

    /** Events whose retry time has arrived, in queue order. */
    public List<JSONObject> pending(long nowMs) {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            if (row.optLong("next_at", 0) <= nowMs && row.optJSONObject("event") != null)
                try { out.add(new JSONObject(row.getJSONObject("event").toString())); } catch (Exception ignored) {}
        }
        return out;
    }

    public List<JSONObject> all() {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            JSONObject e = row == null ? null : row.optJSONObject("event");
            if (e != null) try { out.add(new JSONObject(e.toString())); } catch (Exception ignored) {}
        }
        return out;
    }

    public int attempts(String fingerprint) {
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            JSONObject e = row == null ? null : row.optJSONObject("event");
            if (e != null && fingerprint.equals(e.optString("fingerprint"))) return row.optInt("attempts", 0);
        }
        return 0;
    }

    public long nextAttemptAt(String fingerprint) {
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            JSONObject e = row == null ? null : row.optJSONObject("event");
            if (e != null && fingerprint.equals(e.optString("fingerprint"))) return row.optLong("next_at", 0);
        }
        return 0;
    }

    /** Records a failed flush and schedules the next retry. Returns the next attempt timestamp. */
    public long recordFailure(String fingerprint, long nowMs) {
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            JSONObject e = row == null ? null : row.optJSONObject("event");
            if (e == null || !fingerprint.equals(e.optString("fingerprint"))) continue;
            try {
                int tries = row.optInt("attempts", 0) + 1;
                long delay = BACKOFF_MS[Math.min(tries - 1, BACKOFF_MS.length - 1)];
                row.put("attempts", tries).put("next_at", nowMs + delay);
                save();
                return nowMs + delay;
            } catch (Exception e1) { return nowMs + BACKOFF_MS[BACKOFF_MS.length - 1]; }
        }
        return nowMs;
    }

    /** Removes the event after a successful POST. */
    public boolean markReported(String fingerprint) {
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.optJSONObject(i);
            JSONObject e = row == null ? null : row.optJSONObject("event");
            if (e != null && fingerprint.equals(e.optString("fingerprint"))) {
                rows.remove(i);
                save();
                return true;
            }
        }
        return false;
    }

    /** Test helper: replaces the persisted queue. */
    public void clear() { rows = new JSONArray(); save(); }
}
