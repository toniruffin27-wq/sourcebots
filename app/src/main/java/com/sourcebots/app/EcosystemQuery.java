package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * v0.8.12 Priority 4: what Sevz and Great Source AI can ask SourceBots on demand, as plain tables. Used by EcosystemProvider
 * (content://com.sourcebots.app.ecosystem/..., cert-pinned) and by the token-protected 127.0.0.1 runtime API. Pure Java (tests/EcosystemQueryTest).
 *   status                                  app version, runtime state, counts
 *   bots                                    every bot (id, name, description, idle/busy, last active, created)
 *   transcript/{botId}?after=&limit=        one bot's transcript
 *   transcripts?q=&botId=&limit=            full-text search over every bot's transcript
 *   memory?q=&scope=&kind=&since=&until=&limit=   shared long-term personal memory (full text, across years)
 *   turns?botId=&limit=                     recent turns (kept across restarts)
 *   inflight                                queued / running turns saved on disk
 *   deletions?limit=                        readable deletion audit log
 */
final class EcosystemQuery {
    private EcosystemQuery() {}
    static final class Table {
        final String[] cols; final List<Object[]> rows = new ArrayList<>();
        Table(String... cols) { this.cols = cols; }
        Table add(Object... r) { rows.add(r); return this; }
        JSONArray json() { JSONArray a = new JSONArray(); for (Object[] r : rows) { JSONObject o = new JSONObject(); for (int i = 0; i < cols.length && i < r.length; i++) try { o.put(cols[i], r[i] == null ? JSONObject.NULL : r[i]); } catch (Exception ignored) {} a.put(o); } return a; }
    }

    static long lng(String s) { try { return s == null || s.isEmpty() ? 0 : Long.parseLong(s.trim()); } catch (Exception e) { return 0; } }
    static String str(Map<String, String> m, String k) { String v = m == null ? null : m.get(k); return v == null ? "" : v; }

    static Table query(BotRuntime rt, String path, Map<String, String> qp, TimeZone tz) {
        String p = path == null ? "" : path.replaceAll("^/+|/+$", "");
        String[] seg = p.split("/");
        switch (seg[0]) {
            case "status": {
                Table t = new Table("key", "value");
                int busy = 0; List<BotRuntime.Bot> bs = rt.list(); for (BotRuntime.Bot b : bs) if (BotRuntime.BUSY.equals(b.status)) busy++;
                t.add("app", "SourceBots").add("versionName", AppVersion.NAME).add("versionCode", String.valueOf(AppVersion.CODE))
                 .add("bots", String.valueOf(bs.size())).add("busy", String.valueOf(busy)).add("personalMemories", String.valueOf(rt.longMemory.size()))
                 .add("inflightTurns", String.valueOf(rt.inflight().size())).add("signingCert", EcosystemTrust.SUITE_CERT);
                return t;
            }
            case "bots": {
                Table t = new Table("id", "name", "description", "status", "lastActive", "created");
                for (BotRuntime.Bot b : rt.list()) t.add(b.id, b.name, b.description, b.status, b.lastActive, b.created);
                return t;
            }
            case "transcript": {
                if (seg.length < 2 || seg[1].isEmpty()) throw new IllegalArgumentException("transcript needs a bot id: transcript/{botId}");
                Table t = new Table("seq", "role", "text", "timestamp", "turnId");
                for (BotRuntime.Turn x : rt.transcript(seg[1], lng(str(qp, "after")), (int) lng(str(qp, "limit")))) t.add(x.seq, x.role, x.text, x.timestamp, x.turnId);
                return t;
            }
            case "transcripts": {
                Table t = new Table("botId", "botName", "seq", "role", "text", "timestamp", "score");
                for (JSONObject o : rt.searchTranscripts(str(qp, "q"), str(qp, "botId"), (int) lng(str(qp, "limit"))))
                    t.add(o.optString("botId"), o.optString("botName"), o.optLong("seq"), o.optString("role"), o.optString("text"), o.optLong("timestamp"), o.optInt("score"));
                return t;
            }
            case "memory": {
                Table t = new Table("id", "scope", "kind", "text", "createdAt", "updatedAt", "source", "score");
                String q = str(qp, "q"); List<LongMemory.Record> l = q.trim().isEmpty()
                        ? rt.longMemory.list(str(qp, "scope"), str(qp, "kind"), lng(str(qp, "since")), lng(str(qp, "until")), (int) lng(str(qp, "limit")))
                        : rt.longMemory.search(q, str(qp, "scope"), str(qp, "kind"), lng(str(qp, "since")), lng(str(qp, "until")), (int) lng(str(qp, "limit")));
                for (LongMemory.Record r : l) t.add(r.id, r.scope, r.kind, r.text, r.createdAt, r.updatedAt, r.source, r.score);
                return t;
            }
            case "turns": {
                Table t = new Table("turnId", "botId", "status", "prompt", "reply", "error", "finishedAt");
                for (JSONObject o : rt.recentTurns(str(qp, "botId").isEmpty() ? null : str(qp, "botId"), (int) lng(str(qp, "limit"))))
                    t.add(o.optString("turnId"), o.optString("botId"), o.optString("status"), o.optString("prompt"), o.optString("reply"), o.optString("error"), o.optLong("finishedAt"));
                return t;
            }
            case "inflight": {
                Table t = new Table("turnId", "botId", "state", "prompt", "queuedAt");
                for (JSONObject o : rt.inflight()) t.add(o.optString("turnId"), o.optString("botId"), o.optString("state"), o.optString("prompt"), o.optLong("queuedAt"));
                return t;
            }
            case "deletions": {
                Table t = new Table("timestamp", "when", "target", "confirmation", "result");
                for (DeletionAudit.Row r : DeletionAudit.rows(rt.deletions((int) lng(str(qp, "limit"))), tz)) t.add(r.timestamp, r.when, r.target, r.method, r.result);
                return t;
            }
            default: throw new IllegalArgumentException("Unknown ecosystem path: " + p);
        }
    }

    /** Saves a personal memory written by another Source app (caller = its package). Returns the stored record. */
    static LongMemory.Record remember(BotRuntime rt, String scope, String kind, String text, long createdAt, String caller) {
        return rt.longMemory.put(scope, kind, text, caller == null || caller.isEmpty() ? "ecosystem" : caller, createdAt > 0 ? createdAt : rt.now());
    }
    static boolean forget(BotRuntime rt, String id) { return rt.longMemory.forget(id); }
    /** Sevz's spoken "yes, delete it" (or a tap in Great Source AI) reaches here with confirmed=true; nothing is deleted without it. */
    static JSONObject deleteBot(BotRuntime rt, String botId, boolean confirmed, String method, String caller) {
        String m = DeletionAudit.method(method);
        return rt.deleteBot(botId, confirmed, DeletionAudit.SPOKEN.equals(m) ? m : DeletionAudit.ECOSYSTEM, caller == null ? "" : caller);
    }
}
