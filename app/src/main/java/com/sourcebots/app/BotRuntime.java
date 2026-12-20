package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.8.9 bot runtime (pure Java + org.json, unit tested off-device). Kate's 10 sections:
 * 1 registry of persistent bots (id, name, description, idle/busy, lastActive); the brain is whatever Llm is plugged in.
 * 2 create, list, and confirmed-only delete (v0.8.10). 3 append-only transcripts (seq, role, text, timestamp).
 * 4 async turns with a turnId handle run on a worker pool of workerPoolSize. 5 busy policies SUPERSEDE (default), REJECT, QUEUE.
 * 6 short-term transcript capped at tokenBudget, older turns summarized into a keyword-indexed long-term store.
 * 7 file attachments read from the workspace, size capped and injected. 8 bots ask other bots by name, nested, depth limited.
 * 9 scheduled wakes run the bot's task list and write a status report to a shared log. 10 SDK facade (this class) + BotHttpServer.
 */
final class BotRuntime {
    static final String IDLE = "idle", BUSY = "busy", USER = "user", ASSISTANT = "assistant";
    static final String PENDING = "pending", RUNNING = "running", COMPLETED = "completed", SUPERSEDED = "superseded", FAILED = "failed";
    static final long HARD_MAX_FILE_BYTES = 25L * 1024 * 1024;

    enum BusyPolicy { SUPERSEDE, REJECT, QUEUE;
        static BusyPolicy parse(String s) { if (s == null || s.trim().isEmpty()) return SUPERSEDE; return valueOf(s.trim().toUpperCase(Locale.ROOT)); } }

    interface Llm { String complete(String system, List<Turn> context) throws Exception; }
    interface Clock { long now(); }

    static final class Config {
        int workerPoolSize = 4, tokenBudget = 4000, maxDelegationDepth = 4, maxFiles = 8, recallK = 3, maxDelegationsPerTurn = 3;
        long maxFileBytes = 1024L * 1024;
        Clock clock = System::currentTimeMillis;
    }

    static class RuntimeError extends RuntimeException { final int http; RuntimeError(int http, String m) { super(m); this.http = http; } }
    static final class BusyError extends RuntimeError { BusyError(String m) { super(409, m); } }
    static final class DepthLimitError extends RuntimeError { DepthLimitError(String m) { super(508, m); } }

    static final class Bot {
        String id, name, description = "", status = IDLE; long created, lastActive, summarizedThrough;
        final List<String> tasks = new ArrayList<>();
        JSONObject json() { try { JSONArray t = new JSONArray(); for (String x : tasks) t.put(x);
            return new JSONObject().put("id", id).put("name", name).put("description", description).put("status", status)
                .put("created", created).put("lastActive", lastActive).put("summarizedThrough", summarizedThrough).put("tasks", t); } catch (Exception e) { throw new RuntimeException(e); } }
        static Bot from(JSONObject o) { Bot b = new Bot(); b.id = o.optString("id"); b.name = o.optString("name"); b.description = o.optString("description");
            b.created = o.optLong("created"); b.lastActive = o.optLong("lastActive"); b.summarizedThrough = o.optLong("summarizedThrough");
            JSONArray t = o.optJSONArray("tasks"); if (t != null) for (int i = 0; i < t.length(); i++) b.tasks.add(t.optString(i)); return b; }
        Bot copy() { Bot b = from(json()); b.status = status; return b; }
    }

    static final class Turn {
        long seq, timestamp; String role, text, turnId = "", fromBot = "", delegatedTo = "";
        Turn(long seq, String role, String text, long ts) { this.seq = seq; this.role = role; this.text = text; this.timestamp = ts; }
        JSONObject json() { try { JSONObject o = new JSONObject().put("seq", seq).put("role", role).put("text", text).put("timestamp", timestamp);
            if (!turnId.isEmpty()) o.put("turnId", turnId); if (!fromBot.isEmpty()) o.put("fromBot", fromBot); if (!delegatedTo.isEmpty()) o.put("delegatedTo", delegatedTo); return o; } catch (Exception e) { throw new RuntimeException(e); } }
        static Turn from(JSONObject o) { Turn t = new Turn(o.optLong("seq"), o.optString("role"), o.optString("text"), o.optLong("timestamp"));
            t.turnId = o.optString("turnId"); t.fromBot = o.optString("fromBot"); t.delegatedTo = o.optString("delegatedTo"); return t; }
    }

    static final class TurnHandle {
        final String turnId, botId, prompt; final List<Attachment> attachments; final int depth; final String fromBot;
        volatile String status = PENDING, reply, error; volatile long finishedAt; volatile boolean persisted; Future<?> future; final CountDownLatch done = new CountDownLatch(1);
        List<String> attachmentPaths = Collections.emptyList(); String policy = "SUPERSEDE"; boolean resumed; long queuedAt;   // v0.8.12: kept on disk while pending/running
        TurnHandle(String botId, String prompt, List<Attachment> a, int depth, String fromBot) { this("turn-" + UUID.randomUUID(), botId, prompt, a, depth, fromBot); }
        TurnHandle(String turnId, String botId, String prompt, List<Attachment> a, int depth, String fromBot) { this.turnId = turnId; this.botId = botId; this.prompt = prompt; attachments = a; this.depth = depth; this.fromBot = fromBot; }
        boolean finished() { return done.getCount() == 0; }
        JSONObject json() { try { JSONObject o = new JSONObject().put("turnId", turnId).put("botId", botId).put("status", status);
            if (reply != null) o.put("reply", reply); if (error != null) o.put("error", error); if (resumed) o.put("resumed", true); return o; } catch (Exception e) { throw new RuntimeException(e); } }
    }

    static final class Attachment { String path; long bytes; String text, meta; }
    static final class Wake { String id, botId, kind; long intervalMs, nextAt, lastRun; boolean active = true; int runs; final List<String> tasks = new ArrayList<>();
        JSONObject json() { try { JSONArray t = new JSONArray(); for (String x : tasks) t.put(x);
            return new JSONObject().put("id", id).put("botId", botId).put("kind", kind).put("intervalMs", intervalMs).put("nextAt", nextAt)
                .put("lastRun", lastRun).put("active", active).put("runs", runs).put("tasks", t); } catch (Exception e) { throw new RuntimeException(e); } }
        static Wake from(JSONObject o) { Wake w = new Wake(); w.id = o.optString("id"); w.botId = o.optString("botId"); w.kind = o.optString("kind");
            w.intervalMs = o.optLong("intervalMs"); w.nextAt = o.optLong("nextAt"); w.lastRun = o.optLong("lastRun"); w.active = o.optBoolean("active", true); w.runs = o.optInt("runs");
            JSONArray t = o.optJSONArray("tasks"); if (t != null) for (int i = 0; i < t.length(); i++) w.tasks.add(t.optString(i)); return w; } }

    private static final class Lane { TurnHandle running; final ArrayDeque<TurnHandle> queue = new ArrayDeque<>(); int nested; }

    final Config cfg; final File dir, workspace; private final Llm llm; private final ExecutorService pool;
    private final Object lock = new Object();
    private final LinkedHashMap<String, Bot> bots = new LinkedHashMap<>();
    private final Map<String, List<Turn>> transcripts = new HashMap<>();
    private final Map<String, Lane> lanes = new HashMap<>();
    private final Map<String, TurnHandle> handles = new ConcurrentHashMap<>();
    private final List<Wake> wakes = new ArrayList<>();
    final Memory memory;
    /** v0.8.12: shared long-term personal memory (all bots + Sevz / Great Source AI through EcosystemProvider). */
    final LongMemory longMemory;
    /** v0.8.12: top-level turns that are pending or running, mirrored to inflight.json so a killed app resumes them. */
    private final LinkedHashMap<String, JSONObject> inflight = new LinkedHashMap<>();
    private final List<JSONObject> restored = new ArrayList<>();
    interface EventSink { void onEvent(String type, JSONObject payload); }
    private volatile EventSink eventSink;
    void setEventSink(EventSink s) { this.eventSink = s; }
    private void emitEvent(String type, JSONObject payload) {
        EventSink s = this.eventSink;
        if (s != null) { try { s.onEvent(type, payload); } catch (Throwable ignored) {} }
    }
    /** v0.8.13: Runs an app-build or install task through the autonomous Self-Healing CI loop and broadcasts status. */
    SelfHealingCi.LoopResult selfHealCi(String repoName, SelfHealingCi.BuildRunner runner, SelfHealingCi.Fixer fixer, int maxAttempts) throws Exception {
        SelfHealingCi.LoopResult res = SelfHealingCi.runLoop(runner, fixer, maxAttempts);
        try {
            JSONObject p = new JSONObject().put("repo", repoName == null ? "" : repoName)
                    .put("passed", res.passed).put("attempts", res.attemptsUsed).put("message", res.finalMessage);
            emitEvent(res.passed && res.attemptsUsed > 1 ? EcosystemBusLogic.EVT_CI_HEALED : EcosystemBusLogic.EVT_CI_STATUS, p);
        } catch (Exception ignored) {}
        return res;
    }
    private ScheduledExecutorService ticker;

    BotRuntime(File dir, Llm llm, Config cfg) {
        this.dir = dir; this.llm = llm; this.cfg = cfg == null ? new Config() : cfg;
        if (this.cfg.maxFileBytes > HARD_MAX_FILE_BYTES) this.cfg.maxFileBytes = HARD_MAX_FILE_BYTES;
        new File(dir, "transcripts").mkdirs(); new File(dir, "memory").mkdirs(); workspace = new File(dir, "workspace"); workspace.mkdirs();
        pool = Executors.newFixedThreadPool(Math.max(1, this.cfg.workerPoolSize));
        memory = new Memory(new File(dir, "memory"));
        longMemory = new LongMemory(new File(dir, "longmemory"));
        try { JSONArray a = new JSONArray(read(inflightFile(), "[]")); for (int i = 0; i < a.length(); i++) restored.add(a.getJSONObject(i)); } catch (Exception ignored) {}
        try { JSONArray a = new JSONArray(read(new File(dir, "registry.json"), "[]")); for (int i = 0; i < a.length(); i++) { Bot b = Bot.from(a.getJSONObject(i)); bots.put(b.id, b); } } catch (Exception ignored) {}
        try { JSONArray a = new JSONArray(read(new File(dir, "schedule.json"), "[]")); for (int i = 0; i < a.length(); i++) wakes.add(Wake.from(a.getJSONObject(i))); } catch (Exception ignored) {}
    }

    long now() { return cfg.clock.now(); }

    // ---------- 1 + 2: registry, create, list, no delete
    Bot create(String name, String description) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) throw new RuntimeError(400, "A bot needs a name.");
        if (n.length() > 80) throw new RuntimeError(400, "Bot names are at most 80 characters.");
        synchronized (lock) {
            if (byNameLocked(n) != null) throw new RuntimeError(409, "A bot named " + n + " already exists. Names must be unique so bots can ask each other by name.");
            Bot b = new Bot(); b.id = UUID.randomUUID().toString(); b.name = n; b.description = description == null ? "" : description.trim();
            b.created = now(); b.lastActive = b.created; bots.put(b.id, b); saveRegistry(); return b.copy();
        }
    }
    /** Keeps the app's existing bots in the registry with their own ids. Never removes anything. */
    Bot importBot(String id, String name, String description) {
        synchronized (lock) {
            Bot b = bots.get(id);
            if (b == null) { b = new Bot(); b.id = id; b.created = now(); b.lastActive = b.created; bots.put(id, b); }
            b.name = name == null ? "" : name.trim(); b.description = description == null ? "" : description.trim(); saveRegistry(); return b.copy();
        }
    }
    List<Bot> list() { synchronized (lock) { List<Bot> out = new ArrayList<>(); for (Bot b : bots.values()) out.add(b.copy()); return out; } }
    Bot bot(String id) { synchronized (lock) { Bot b = bots.get(id); return b == null ? null : b.copy(); } }
    Bot byName(String name) { synchronized (lock) { Bot b = byNameLocked(name); return b == null ? null : b.copy(); } }
    private Bot byNameLocked(String name) { for (Bot b : bots.values()) if (b.name.equalsIgnoreCase(name.trim())) return b; return null; }
    private Bot need(String id) { Bot b = bots.get(id); if (b == null) throw new RuntimeError(404, "No bot with id " + id + "."); return b; }
    /** v0.8.10 Kate's override: a bot can be deleted, but only with explicit confirmation, so nothing ever auto-deletes. */
    void delete(String id) { deleteBot(id, false); }
    /** Confirmed delete removes registry entry, transcript file, long-term memory, workspace/{id} files, scheduled wakes and turn handles, then appends to deletions.log. */
    JSONObject deleteBot(String id, boolean confirmed) { return deleteBot(id, confirmed, DeletionAudit.TAP, ""); }
    /** v0.8.12: the audit record also says how it was confirmed (tap, spoken, api, ecosystem), from which app, and what was removed. */
    JSONObject deleteBot(String id, boolean confirmed, String method, String via) {
        if (!confirmed) throw new RuntimeError(409, "Delete refused: confirmation required (confirmed=true).");
        synchronized (lock) {
            Bot b = need(id); String name = b.name;
            int nTurns = tx(id).size(), nMem = memory.all(id).size(), nWakes = 0; for (Wake w : wakes) if (id.equals(w.botId)) nWakes++;
            int nFiles = countFiles(new File(workspace, id)), nQueued = 0; for (JSONObject q : inflight.values()) if (id.equals(q.optString("botId"))) nQueued++;
            bots.remove(id); transcripts.remove(id); lanes.remove(id);
            for (Iterator<TurnHandle> it = handles.values().iterator(); it.hasNext(); ) { TurnHandle h = it.next(); if (id.equals(h.botId)) { if (PENDING.equals(h.status) || RUNNING.equals(h.status)) { h.status = FAILED; h.error = "Bot deleted."; } it.remove(); } }
            wakes.removeIf(w -> id.equals(w.botId));
            memory.remove(id);
            int nLong = longMemory.forgetScope(id);
            for (Iterator<JSONObject> it = inflight.values().iterator(); it.hasNext(); ) if (id.equals(it.next().optString("botId"))) it.remove();
            restored.removeIf(q -> id.equals(q.optString("botId"))); saveInflight();
            new File(dir, "transcripts/" + id + ".jsonl").delete();
            deleteTree(new File(workspace, id));
            purgeTurnLog(id);   // v0.8.11: no persisted turn summaries left behind
            saveRegistry(); saveWakes();
            JSONObject rec = new JSONObject();
            try { rec.put("botId", id).put("name", name).put("timestamp", now()).put("confirmed", true).put("method", DeletionAudit.method(method)).put("via", via == null ? "" : via).put("result", "Deleted")
                    .put("removed", new JSONObject().put("transcript turns", nTurns).put("memory summaries", nMem).put("personal memories", nLong).put("files", nFiles).put("wake-ups", nWakes).put("queued turns", nQueued)); } catch (Exception ignored) {}
            try (FileOutputStream o = new FileOutputStream(new File(dir, "deletions.log"), true)) { o.write((rec.toString() + "\n").getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) {}
            return rec;
        }
    }
    static int countFiles(File f) { if (f.isFile()) return 1; int n = 0; File[] k = f.listFiles(); if (k != null) for (File c : k) n += countFiles(c); return n; }
    static void deleteTree(File f) { File[] k = f.listFiles(); if (k != null) for (File c : k) deleteTree(c); f.delete(); }
    void setTasks(String id, List<String> tasks) { synchronized (lock) { Bot b = need(id); b.tasks.clear(); for (String t : tasks) if (t != null && !t.trim().isEmpty()) b.tasks.add(t.trim()); saveRegistry(); } }

    // ---------- 3: transcripts
    private List<Turn> tx(String id) {
        List<Turn> l = transcripts.get(id);
        if (l == null) { l = new ArrayList<>(); for (String line : read(new File(dir, "transcripts/" + id + ".jsonl"), "").split("\n"))
            if (!line.trim().isEmpty()) try { l.add(Turn.from(new JSONObject(line))); } catch (Exception ignored) {}
            transcripts.put(id, l); }
        return l;
    }
    private Turn append(String botId, String role, String text, String turnId, String fromBot, String delegatedTo) {
        List<Turn> l = tx(botId); Turn t = new Turn(l.size() + 1, role, text, now()); t.turnId = turnId == null ? "" : turnId;
        t.fromBot = fromBot == null ? "" : fromBot; t.delegatedTo = delegatedTo == null ? "" : delegatedTo; l.add(t);
        try (FileOutputStream o = new FileOutputStream(new File(dir, "transcripts/" + botId + ".jsonl"), true)) { o.write((t.json().toString() + "\n").getBytes(StandardCharsets.UTF_8)); } catch (Exception ignored) {}
        Bot b = bots.get(botId); if (b != null) b.lastActive = t.timestamp; return t;
    }
    /** Turns with seq greater than after (0 = from the start), at most limit (0 = all). */
    List<Turn> transcript(String botId, long after, int limit) {
        synchronized (lock) { need(botId); List<Turn> out = new ArrayList<>(); for (Turn t : tx(botId)) if (t.seq > after) { out.add(t); if (limit > 0 && out.size() >= limit) break; } return out; }
    }

    /** v0.8.12: full-text search over every bot's transcript (or one bot's), best match first, newest wins ties. */
    List<JSONObject> searchTranscripts(String query, String botId, int limit) {
        List<String> q = LongMemory.words(query); int lim = limit <= 0 ? 20 : limit; List<Object[]> hits = new ArrayList<>();
        synchronized (lock) {
            for (Bot b : bots.values()) { if (botId != null && !botId.isEmpty() && !botId.equals(b.id)) continue;
                for (Turn t : tx(b.id)) { List<String> w = LongMemory.words(t.text); if (w.isEmpty()) continue; int sc = 0;
                    if (q.isEmpty()) sc = 1; else for (String x : q) for (String y : w) if (y.equals(x) || (x.length() >= 4 && y.startsWith(x))) { sc++; break; }
                    if (sc > 0) hits.add(new Object[]{sc, b, t}); } }
        }
        Collections.sort(hits, (a, c) -> (Integer) a[0] != (int) (Integer) c[0] ? (Integer) c[0] - (Integer) a[0] : Long.compare(((Turn) c[2]).timestamp, ((Turn) a[2]).timestamp));
        List<JSONObject> out = new ArrayList<>();
        for (Object[] h : hits) { if (out.size() >= lim) break; Bot b = (Bot) h[1]; Turn t = (Turn) h[2];
            try { out.add(new JSONObject().put("botId", b.id).put("botName", b.name).put("seq", t.seq).put("role", t.role).put("text", t.text).put("timestamp", t.timestamp).put("score", (Integer) h[0])); } catch (Exception ignored) {} }
        return out;
    }

    // ---------- 3 + 4 + 5: sending, async handles, busy policies
    TurnHandle send(String botId, String text, BusyPolicy policy, List<String> attachmentPaths) { return send(botId, text, policy, attachmentPaths, null, false); }
    private TurnHandle send(String botId, String text, BusyPolicy policy, List<String> attachmentPaths, String turnId, boolean resumed) {
        if (text == null || text.trim().isEmpty()) throw new RuntimeError(400, "The prompt is empty.");
        if (policy == null) policy = BusyPolicy.SUPERSEDE;
        String botName; synchronized (lock) { botName = need(botId).name; }
        List<Attachment> atts = resolveAttachments(attachmentPaths, text);
        if (!resumed) for (String[] f : LongMemory.extract(text)) try { longMemory.put(LongMemory.SHARED, f[0], f[1], "sourcebots:" + botName, now()); } catch (Exception ignored) {}   // v0.8.12 personal facts
        synchronized (lock) {
            Bot b = need(botId); Lane lane = lane(botId);
            TurnHandle h = turnId == null ? new TurnHandle(botId, text, atts, 0, null) : new TurnHandle(turnId, botId, text, atts, 0, null);
            h.resumed = resumed; h.policy = policy.name(); h.queuedAt = now();
            List<String> paths = new ArrayList<>(); if (attachmentPaths != null) for (String x : attachmentPaths) if (x != null && !x.trim().isEmpty()) paths.add(x.trim()); h.attachmentPaths = paths;
            if (lane.running != null || lane.nested > 0) {
                if (policy == BusyPolicy.REJECT) throw new BusyError(b.name + " is busy; the prompt was rejected (REJECT policy).");
                if (policy == BusyPolicy.QUEUE && (lane.running != null || !lane.queue.isEmpty())) { handles.put(h.turnId, h); lane.queue.add(h); track(h, PENDING); return h; }
                if (policy == BusyPolicy.SUPERSEDE && lane.running != null) {
                    TurnHandle old = lane.running; old.status = SUPERSEDED; old.error = "Superseded by " + h.turnId + "."; old.finishedAt = now(); persistTurn(old); untrack(old); old.done.countDown();
                    if (old.future != null) old.future.cancel(true); lane.running = null;
                }
            }
            handles.put(h.turnId, h); track(h, RUNNING); start(b, lane, h); return h;
        }
    }

    // ---------- v0.8.12: queued and in-flight turns survive the app being killed or restarted
    private File inflightFile() { return new File(dir, "inflight.json"); }
    private void track(TurnHandle h, String state) {
        if (h.depth > 0) return;
        try { JSONArray a = new JSONArray(); for (String p : h.attachmentPaths) a.put(p);
            inflight.put(h.turnId, new JSONObject().put("turnId", h.turnId).put("botId", h.botId).put("prompt", h.prompt).put("attachments", a)
                    .put("policy", h.policy).put("queuedAt", h.queuedAt).put("state", state)); } catch (Exception ignored) {}
        saveInflight();
    }
    private void untrack(TurnHandle h) { if (h != null && inflight.remove(h.turnId) != null) saveInflight(); }
    private void saveInflight() { try { JSONArray a = new JSONArray(); for (JSONObject o : restored) a.put(o); for (JSONObject o : inflight.values()) a.put(o); write(inflightFile(), a.toString()); } catch (Exception ignored) {} }
    /** Pending or running turns saved on disk (including ones waiting to be resumed after a restart). */
    List<JSONObject> inflight() { synchronized (lock) { List<JSONObject> out = new ArrayList<>(restored); out.addAll(inflight.values()); return out; } }
    /** Turns that were queued or running when the app was killed; run them again, in order, with their original turn ids. */
    int resumeInFlight() {
        List<JSONObject> todo; synchronized (lock) { todo = new ArrayList<>(restored); }
        int n = 0;
        for (JSONObject o : todo) {
            String id = o.optString("turnId"), botId = o.optString("botId");
            synchronized (lock) { restored.remove(o); }
            if (bot(botId) == null) continue;
            List<String> paths = new ArrayList<>(); JSONArray a = o.optJSONArray("attachments"); if (a != null) for (int i = 0; i < a.length(); i++) paths.add(a.optString(i));
            try { send(botId, o.optString("prompt"), BusyPolicy.QUEUE, paths, id.isEmpty() ? null : id, true); n++; }
            catch (Exception e) {
                synchronized (lock) { TurnHandle f = new TurnHandle(id.isEmpty() ? "turn-" + UUID.randomUUID() : id, botId, o.optString("prompt"), Collections.<Attachment>emptyList(), 0, null);
                    f.status = FAILED; f.resumed = true; f.error = "Could not resume after restart: " + e.getMessage(); f.finishedAt = now(); persistTurn(f); f.done.countDown(); }
            }
        }
        synchronized (lock) { saveInflight(); }
        return n;
    }
    /** Blocking convenience: send and wait for the reply. */
    String prompt(String botId, String text) throws Exception {
        TurnHandle h = send(botId, text, BusyPolicy.QUEUE, null); await(h.turnId, 600_000);
        if (!COMPLETED.equals(h.status)) throw new Exception(h.error == null ? "Turn " + h.status : h.error); return h.reply;
    }
    TurnHandle turn(String turnId) { return handles.get(turnId); }

    // ---------- v0.8.11: terminal turn summaries persist in turns.jsonl, so recent turn status survives restarts
    static final int MAX_TURN_LOG = 500;
    private File turnLog() { return new File(dir, "turns.jsonl"); }
    private void persistTurn(TurnHandle h) {
        if (h == null || h.persisted) return; h.persisted = true;
        try {
            JSONObject o = h.json(); o.put("finishedAt", h.finishedAt);
            String pr = h.prompt == null ? "" : h.prompt; o.put("prompt", pr.length() > 300 ? pr.substring(0, 300) : pr);
            if (h.reply != null && h.reply.length() > 2000) o.put("reply", h.reply.substring(0, 2000));
            try (FileOutputStream out = new FileOutputStream(turnLog(), true)) { out.write((o.toString() + "\n").getBytes(StandardCharsets.UTF_8)); }
            String[] lines = read(turnLog(), "").split("\n");
            if (lines.length > MAX_TURN_LOG * 2) { StringBuilder b = new StringBuilder(); for (int i = lines.length - MAX_TURN_LOG; i < lines.length; i++) if (!lines[i].trim().isEmpty()) b.append(lines[i]).append('\n'); write(turnLog(), b.toString()); }
        } catch (Exception ignored) {}
    }
    private void purgeTurnLog(String botId) {
        try { StringBuilder b = new StringBuilder(); for (String l : read(turnLog(), "").split("\n")) { if (l.trim().isEmpty()) continue; try { if (botId.equals(new JSONObject(l).optString("botId"))) continue; } catch (Exception e) { continue; } b.append(l).append('\n'); }
            if (turnLog().exists()) write(turnLog(), b.toString()); } catch (Exception ignored) {}
    }
    /** Newest first; botId null = every bot. Live handles first, then summaries saved on disk (they survive restarts). */
    List<JSONObject> recentTurns(String botId, int limit) {
        int lim = limit <= 0 ? 20 : limit; List<JSONObject> out = new ArrayList<>(); Set<String> seen = new HashSet<>();
        synchronized (lock) {
            String[] lines = read(turnLog(), "").split("\n");
            for (int i = lines.length - 1; i >= 0 && out.size() < lim; i--) { if (lines[i].trim().isEmpty()) continue;
                try { JSONObject o = new JSONObject(lines[i]); if (botId != null && !botId.equals(o.optString("botId"))) continue; if (seen.add(o.optString("turnId"))) out.add(o); } catch (Exception ignored) {} }
            for (TurnHandle h : handles.values()) if (!h.persisted && (botId == null || botId.equals(h.botId)) && seen.add(h.turnId)) out.add(0, h.json());
        }
        return out.size() > lim ? new ArrayList<>(out.subList(0, lim)) : out;
    }
    /** A live handle, or the saved summary of a finished turn from before a restart; null when unknown. */
    JSONObject turnSummary(String turnId) {
        TurnHandle h = handles.get(turnId); if (h != null) return h.json();
        String[] lines = read(turnLog(), "").split("\n");
        for (int i = lines.length - 1; i >= 0; i--) { if (lines[i].trim().isEmpty()) continue; try { JSONObject o = new JSONObject(lines[i]); if (turnId.equals(o.optString("turnId"))) return o; } catch (Exception ignored) {} }
        return null;
    }
    /** True when a confirmed delete removed this bot id (deletions.log), so app start-up never re-imports it. */
    boolean wasDeleted(String id) { return id != null && !id.isEmpty() && read(new File(dir, "deletions.log"), "").contains("\"botId\":\"" + id + "\""); }
    /** Last deletion audit records, newest first. */
    List<JSONObject> deletions(int limit) {
        List<JSONObject> out = new ArrayList<>(); String[] lines = read(new File(dir, "deletions.log"), "").split("\n");
        for (int i = lines.length - 1; i >= 0 && out.size() < (limit <= 0 ? 20 : limit); i--) { if (lines[i].trim().isEmpty()) continue; try { out.add(new JSONObject(lines[i])); } catch (Exception ignored) {} }
        return out;
    }
    TurnHandle await(String turnId, long ms) throws InterruptedException { TurnHandle h = handles.get(turnId); if (h != null) h.done.await(ms, TimeUnit.MILLISECONDS); return h; }

    private Lane lane(String id) { Lane l = lanes.get(id); if (l == null) { l = new Lane(); lanes.put(id, l); } return l; }
    private void start(Bot b, Lane lane, TurnHandle h) {
        lane.running = h; b.status = BUSY;
        boolean already = false; if (h.resumed) for (Turn t : tx(b.id)) if (h.turnId.equals(t.turnId) && USER.equals(t.role)) { already = true; break; }
        if (!already) append(b.id, USER, h.prompt + attachNote(h.attachments), h.turnId, null, null);
        if (inflight.containsKey(h.turnId)) track(h, RUNNING);
        saveRegistry();
        h.future = pool.submit(() -> run(h));
    }
    private void run(TurnHandle h) {
        synchronized (lock) { if (!PENDING.equals(h.status)) return; h.status = RUNNING; }
        try {
            String reply = execute(h);
            synchronized (lock) { if (RUNNING.equals(h.status)) { append(h.botId, ASSISTANT, reply, h.turnId, null, null); h.reply = reply; h.status = COMPLETED; } }
        } catch (Throwable e) {
            synchronized (lock) { if (RUNNING.equals(h.status)) { h.status = FAILED; h.error = e.getMessage() == null ? e.toString() : e.getMessage(); } }
        } finally {
            synchronized (lock) {
                h.finishedAt = now(); persistTurn(h); untrack(h); h.done.countDown(); Lane lane = lane(h.botId); Bot b = bots.get(h.botId);
                if (lane.running == h) { lane.running = null; TurnHandle next = lane.queue.poll(); if (next != null) start(b, lane, next); }
                refresh(b, lane);
            }
        }
    }
    private void refresh(Bot b, Lane lane) { if (b == null) return; String s = lane.running != null || lane.nested > 0 ? BUSY : IDLE; if (!s.equals(b.status)) { b.status = s; b.lastActive = Math.max(b.lastActive, now()); saveRegistry(); } }

    private static final Pattern ASK = Pattern.compile("(?m)^\\s*\\[\\[ask:([^\\]]+)\\]\\]\\s*(.+)$");
    /** One bot turn: budgeted context + description as system prompt + injected files, then any delegations. */
    private String execute(TurnHandle h) throws Exception {
        String system; List<Turn> ctx;
        synchronized (lock) { Bot b = need(h.botId); ctx = budget(b); system = systemPrompt(b, h); }
        if (!h.attachments.isEmpty() && !ctx.isEmpty()) { Turn last = ctx.get(ctx.size() - 1); Turn c = new Turn(last.seq, last.role, last.text + inject(h.attachments), last.timestamp); ctx.set(ctx.size() - 1, c); }
        String reply = llm.complete(system, ctx);
        Matcher m = ASK.matcher(reply == null ? "" : reply); int n = 0; boolean asked = false;
        while (m.find() && n++ < cfg.maxDelegationsPerTurn) { asked = true; try { delegate(h.botId, m.group(1).trim(), m.group(2).trim(), h.depth + 1); } catch (RuntimeError e) {
            synchronized (lock) { append(h.botId, USER, "Delegation to " + m.group(1).trim() + " failed: " + e.getMessage(), h.turnId, null, null); } } }
        if (asked) { synchronized (lock) { Bot b = need(h.botId); ctx = budget(b); system = systemPrompt(b, h) + "\nYou already delegated. Give your final answer now; do not write [[ask:]] lines."; }
            reply = llm.complete(system, ctx); }
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException("cancelled");
        return reply == null ? "" : reply.trim();
    }

    private String systemPrompt(Bot b, TurnHandle h) {
        StringBuilder s = new StringBuilder(b.description.isEmpty() ? "You are " + b.name + "." : b.description);
        s.append("\nYour name is ").append(b.name).append('.');
        List<Memory.Entry> rel = memory.search(b.id, h.prompt, cfg.recallK);
        if (!rel.isEmpty()) { s.append("\nRelevant earlier conversations (long-term memory):"); for (Memory.Entry e : rel) s.append("\n- [turns ").append(e.fromSeq).append('-').append(e.toSeq).append("] ").append(e.summary); }
        try { List<LongMemory.Record> pm = longMemory.search(h.prompt, LongMemory.SHARED + "," + b.id, null, 0, 0, Math.max(3, cfg.recallK + 2));
            if (!pm.isEmpty()) { s.append("\nLong-term personal memory (what Kate told you or other bots before, with dates):");
                for (LongMemory.Record r : pm) s.append("\n- [").append(new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(r.createdAt))).append(", ").append(r.kind).append("] ").append(r.text); } } catch (Exception ignored) {}
        if (h.fromBot != null) { Bot f = bots.get(h.fromBot); s.append("\nThis request comes from the bot ").append(f == null ? h.fromBot : f.name).append('.'); }
        if (h.depth < cfg.maxDelegationDepth && bots.size() > 1) { s.append("\nTo ask another bot, write a line: [[ask:Bot Name]] your request. Bots:");
            for (Bot o : bots.values()) if (!o.id.equals(b.id)) s.append(' ').append(o.name).append(';'); }
        s.append(ConversationStyle.FLOW);   // v0.8.16 natural conversational flow
        return s.toString();
    }

    // ---------- 6: token budget, overflow summaries, long-term recall
    static int tokens(String s) { return s == null ? 0 : (s.length() + 3) / 4 + 4; }
    private List<Turn> budget(Bot b) {
        List<Turn> active = new ArrayList<>(); for (Turn t : tx(b.id)) if (t.seq > b.summarizedThrough) active.add(t);
        int total = 0; for (Turn t : active) total += tokens(t.text);
        if (total <= cfg.tokenBudget || active.size() <= 1) return active;
        int keepFrom = active.size() - 1, used = tokens(active.get(keepFrom).text);
        while (keepFrom > 0 && used + tokens(active.get(keepFrom - 1).text) <= cfg.tokenBudget) { keepFrom--; used += tokens(active.get(keepFrom).text); }
        List<Turn> older = new ArrayList<>(active.subList(0, keepFrom));
        memory.add(b.id, older, now()); b.summarizedThrough = older.get(older.size() - 1).seq; saveRegistry();
        try { longMemory.put(b.id, "conversation", "Conversation with " + b.name + " (turns " + older.get(0).seq + "-" + older.get(older.size() - 1).seq + "): " + Memory.summarize(older), "sourcebots", older.get(older.size() - 1).timestamp); } catch (Exception ignored) {}
        return new ArrayList<>(active.subList(keepFrom, active.size()));
    }
    List<Memory.Entry> recall(String botId, String query, int k) { synchronized (lock) { need(botId); } return memory.search(botId, query, k); }

    /** Long-term store: one JSON file per bot plus an inverted keyword index rebuilt on load. */
    static final class Memory {
        static final class Entry { long fromSeq, toSeq, time; String summary, text; }
        private final File dir; private final Map<String, List<Entry>> entries = new HashMap<>(); private final Map<String, Map<String, Set<Integer>>> index = new HashMap<>();
        private static final Set<String> STOP = new HashSet<>(Arrays.asList("the", "and", "for", "you", "that", "this", "with", "are", "was", "what", "have", "but", "not", "your", "from", "can", "about"));
        Memory(File dir) { this.dir = dir; }
        static List<String> words(String s) { List<String> w = new ArrayList<>(); for (String x : (s == null ? "" : s.toLowerCase(Locale.ROOT)).split("[^\\p{L}\\p{N}]+")) if (x.length() >= 3 && !STOP.contains(x)) w.add(x); return w; }
        static String summarize(List<Turn> older) {
            StringBuilder s = new StringBuilder();
            for (Turn t : older) { String x = t.text.replaceAll("\\s+", " ").trim(); if (x.length() > 160) x = x.substring(0, 160) + "..."; s.append(t.role).append(": ").append(x).append(" | "); if (s.length() > 1200) break; }
            return s.length() > 1200 ? s.substring(0, 1200) : s.toString();
        }
        synchronized void add(String botId, List<Turn> older, long now) {
            List<Entry> l = load(botId); Entry e = new Entry(); e.fromSeq = older.get(0).seq; e.toSeq = older.get(older.size() - 1).seq; e.time = now; e.summary = summarize(older);
            StringBuilder full = new StringBuilder(); for (Turn t : older) full.append(t.role).append(": ").append(t.text).append('\n'); e.text = full.toString();
            l.add(e); indexEntry(botId, l.size() - 1, e);
            try { JSONArray a = new JSONArray(); for (Entry x : l) a.put(new JSONObject().put("fromSeq", x.fromSeq).put("toSeq", x.toSeq).put("time", x.time).put("summary", x.summary).put("text", x.text));
                write(new File(dir, botId + ".json"), a.toString()); } catch (Exception ignored) {}
        }
        private void indexEntry(String botId, int i, Entry e) { Map<String, Set<Integer>> ix = index.get(botId); if (ix == null) { ix = new HashMap<>(); index.put(botId, ix); }
            for (String w : words(e.text)) { Set<Integer> s = ix.get(w); if (s == null) { s = new HashSet<>(); ix.put(w, s); } s.add(i); } }
        private List<Entry> load(String botId) {
            List<Entry> l = entries.get(botId); if (l != null) return l; l = new ArrayList<>(); entries.put(botId, l);
            try { JSONArray a = new JSONArray(read(new File(dir, botId + ".json"), "[]")); for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Entry e = new Entry();
                e.fromSeq = o.optLong("fromSeq"); e.toSeq = o.optLong("toSeq"); e.time = o.optLong("time"); e.summary = o.optString("summary"); e.text = o.optString("text"); l.add(e); indexEntry(botId, i, e); } } catch (Exception ignored) {}
            return l;
        }
        synchronized void remove(String botId) { entries.remove(botId); index.remove(botId); new File(dir, botId + ".json").delete(); }
        synchronized List<Entry> all(String botId) { return new ArrayList<>(load(botId)); }
        synchronized List<Entry> search(String botId, String query, int k) {
            final List<Entry> l = load(botId); Map<String, Set<Integer>> ix = index.get(botId); final Map<Integer, Integer> score = new HashMap<>();
            if (ix != null) for (String w : new LinkedHashSet<>(words(query))) { Set<Integer> s = ix.get(w); if (s != null) for (Integer i : s) score.put(i, score.containsKey(i) ? score.get(i) + 1 : 1); }
            List<Integer> ids = new ArrayList<>(score.keySet()); Collections.sort(ids, (a, b) -> score.get(b).equals(score.get(a)) ? b - a : score.get(b) - score.get(a));
            List<Entry> out = new ArrayList<>(); for (Integer i : ids) { if (out.size() >= k) break; out.add(l.get(i)); } return out;
        }
    }

    // ---------- 7: attachments
    /** v0.8.12: Android's PdfRenderer page count when the PDF's own page objects can't be read (set by RuntimeHost; null on the JVM). */
    interface PageCounter { int count(File pdf) throws Exception; }
    static volatile PageCounter pdfPages;
    private static final Pattern FILE_REF = Pattern.compile("\\[\\[file:([^\\]]+)\\]\\]");
    List<Attachment> resolveAttachments(List<String> paths, String text) {
        LinkedHashSet<String> all = new LinkedHashSet<>();
        if (paths != null) for (String p : paths) if (p != null && !p.trim().isEmpty()) all.add(p.trim());
        Matcher m = FILE_REF.matcher(text == null ? "" : text); while (m.find()) all.add(m.group(1).trim());
        if (all.size() > cfg.maxFiles) throw new RuntimeError(400, "At most " + cfg.maxFiles + " files per prompt (got " + all.size() + ").");
        List<Attachment> out = new ArrayList<>();
        try {
            String root = workspace.getCanonicalPath();
            for (String p : all) {
                File f = new File(p).isAbsolute() ? new File(p) : new File(workspace, p);
                String c = f.getCanonicalPath();
                if (!c.startsWith(root + File.separator)) throw new RuntimeError(400, "File " + p + " is outside the workspace.");
                String rel = c.substring(root.length() + 1);
                File cf = new File(c);
                if (!cf.isFile() || !cf.canRead()) throw new RuntimeError(400, "File " + rel + " was not found or can't be read.");
                long len = cf.length();
                if (len == 0) throw new RuntimeError(400, "File " + rel + " is empty.");
                if (len > cfg.maxFileBytes) throw new RuntimeError(413, "File " + rel + " is " + len + " bytes, over the cap of " + cfg.maxFileBytes + " bytes.");
                byte[] b = Files.readAllBytes(cf.toPath()); Attachment a = new Attachment(); a.path = rel; a.bytes = len;
                if (PdfText.isPdf(b) || "pdf".equals(typeOf(rel))) {   // v0.8.12: the PDF's text, not just its name
                    PdfText.Result pr = PdfText.extract(b);
                    if (pr.pages == 0 && pdfPages != null) try { pr.pages = pdfPages.count(cf); } catch (Throwable ignored) {}
                    a.text = pr.describe(rel, len); out.add(a); continue;
                }
                String txt = textOf(b);
                if (txt != null) a.text = txt; else a.meta = "binary file, " + len + " bytes, type " + typeOf(rel) + ", sha-256 " + sha256(b);
                out.add(a);
            }
        } catch (RuntimeError e) { throw e; } catch (Exception e) { throw new RuntimeError(400, "Could not read an attachment: " + e.getMessage()); }
        return out;
    }
    static String textOf(byte[] b) {
        for (int i = 0; i < Math.min(b.length, 8192); i++) if (b[i] == 0) return null;
        try { return StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(b)).toString(); } catch (Exception e) { return null; }
    }
    static String typeOf(String p) { int d = p.lastIndexOf('.'); return d < 0 ? "unknown" : p.substring(d + 1).toLowerCase(Locale.ROOT); }
    static String sha256(byte[] b) { try { StringBuilder s = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x)); return s.toString(); } catch (Exception e) { return "?"; } }
    private static String attachNote(List<Attachment> a) { if (a.isEmpty()) return ""; StringBuilder s = new StringBuilder("\n[attachments:"); for (Attachment x : a) s.append(' ').append(x.path); return s.append(']').toString(); }
    static String inject(List<Attachment> a) {
        StringBuilder s = new StringBuilder();
        for (Attachment x : a) s.append("\n\n--- Attached file ").append(x.path).append(" (").append(x.bytes).append(" bytes) ---\n").append(x.text != null ? x.text : x.meta).append("\n--- end of ").append(x.path).append(" ---");
        return s.toString();
    }

    // ---------- 8: inter-bot orchestration
    /** Bot fromId asks the bot named toName; runs nested inside the caller's turn. depth 1 = first hop. Returns the reply. */
    String delegate(String fromId, String toName, String request, int depth) throws Exception {
        Bot from, to; Lane tl; TurnHandle nh;
        synchronized (lock) {
            from = need(fromId);
            if (depth > cfg.maxDelegationDepth) throw new DepthLimitError("Delegation depth limit (" + cfg.maxDelegationDepth + ") reached: " + from.name + " could not ask " + toName + ".");
            to = byNameLocked(toName); if (to == null) throw new RuntimeError(404, "No bot named " + toName + ".");
            append(from.id, ASSISTANT, "Delegated to " + to.name + ": " + request, null, null, to.id);
            nh = new TurnHandle(to.id, request, Collections.<Attachment>emptyList(), depth, from.id); nh.status = RUNNING; handles.put(nh.turnId, nh);
            append(to.id, USER, "Request from " + from.name + ": " + request, nh.turnId, from.id, null);
            tl = lane(to.id); tl.nested++; to.status = BUSY;
        }
        try {
            String reply = execute(nh);
            synchronized (lock) { append(to.id, ASSISTANT, reply, nh.turnId, null, null); nh.reply = reply; nh.status = COMPLETED;
                append(from.id, USER, "Reply from " + to.name + ": " + reply, null, to.id, null); }
            return reply;
        } catch (Exception e) { synchronized (lock) { nh.status = FAILED; nh.error = e.getMessage(); } throw e; }
        finally { synchronized (lock) { nh.finishedAt = now(); nh.done.countDown(); tl.nested--; refresh(to, tl); } }
    }

    // ---------- 9: scheduler and heartbeats
    Wake schedule(String botId, String kind, long startAt, long intervalMs, List<String> tasks) {
        String k = kind == null ? "once" : kind.trim().toLowerCase(Locale.ROOT);
        long iv;
        switch (k) { case "once": iv = 0; break; case "hourly": iv = 3_600_000L; break; case "daily": iv = 86_400_000L; break;
            case "interval": if (intervalMs < 60_000L) throw new RuntimeError(400, "intervalMs must be at least 60000."); iv = intervalMs; break;
            default: throw new RuntimeError(400, "kind must be once, hourly, daily or interval."); }
        synchronized (lock) {
            need(botId); Wake w = new Wake(); w.id = "wake-" + UUID.randomUUID(); w.botId = botId; w.kind = k; w.intervalMs = iv; w.nextAt = startAt <= 0 ? now() : startAt;
            if (tasks != null) for (String t : tasks) if (t != null && !t.trim().isEmpty()) w.tasks.add(t.trim());
            wakes.add(w); saveWakes(); return w;
        }
    }
    List<Wake> wakes() { synchronized (lock) { List<Wake> out = new ArrayList<>(); for (Wake w : wakes) out.add(Wake.from(w.json())); return out; } }
    /** Runs every due wake now (the background ticker calls this every 30 s). Returns how many ran. */
    int tick(long waitMs) {
        List<Wake> due = new ArrayList<>(); long t = now();
        synchronized (lock) { for (Wake w : wakes) if (w.active && w.nextAt <= t) { due.add(w); w.lastRun = t; w.runs++;
            if (w.intervalMs <= 0) w.active = false; else { while (w.nextAt <= t) w.nextAt += w.intervalMs; } } if (!due.isEmpty()) saveWakes(); }
        for (Wake w : due) runWake(w, waitMs);
        return due.size();
    }
    private void runWake(Wake w, long waitMs) {
        Bot b = bot(w.botId); List<String> list = new ArrayList<>(w.tasks); if (b != null) for (String x : b.tasks) if (!list.contains(x)) list.add(x);
        StringBuilder p = new StringBuilder("Scheduled wake-up (" + w.kind + "). Your task list:");
        if (list.isEmpty()) p.append("\n(no tasks)"); for (int i = 0; i < list.size(); i++) p.append('\n').append(i + 1).append(". ").append(list.get(i));
        p.append("\nWork through each task, then write a short status report: for each task say done, in progress or blocked, and why. Be exact.");
        String status, report, turnId = "";
        try { TurnHandle h = send(w.botId, p.toString(), BusyPolicy.QUEUE, null); turnId = h.turnId; h.done.await(waitMs, TimeUnit.MILLISECONDS);
            status = h.finished() ? h.status : "timeout"; report = COMPLETED.equals(h.status) ? h.reply : (h.error == null ? "Turn " + status : h.error); }
        catch (Exception e) { status = FAILED; report = e.getMessage(); }
        try { JSONObject o = new JSONObject().put("time", now()).put("botId", w.botId).put("botName", b == null ? "" : b.name).put("wakeId", w.id).put("turnId", turnId).put("status", status).put("report", report == null ? "" : report);
            synchronized (lock) { try (FileOutputStream f = new FileOutputStream(new File(dir, "reports.jsonl"), true)) { f.write((o.toString() + "\n").getBytes(StandardCharsets.UTF_8)); } } } catch (Exception ignored) {}
    }
    /** Shared status-report log, newest last. */
    List<JSONObject> reports(int limit) {
        List<JSONObject> out = new ArrayList<>(); String[] lines; synchronized (lock) { lines = read(new File(dir, "reports.jsonl"), "").split("\n"); }
        for (String l : lines) if (!l.trim().isEmpty()) try { out.add(new JSONObject(l)); } catch (Exception ignored) {}
        return limit > 0 && out.size() > limit ? new ArrayList<>(out.subList(out.size() - limit, out.size())) : out;
    }
    void startScheduler() { synchronized (lock) { if (ticker != null) return; ticker = Executors.newSingleThreadScheduledExecutor(); }
        ticker.scheduleWithFixedDelay(() -> { try { tick(600_000L); } catch (Throwable ignored) {} }, 5, 30, TimeUnit.SECONDS); }
    void shutdown() { if (ticker != null) ticker.shutdownNow(); pool.shutdownNow(); }

    // ---------- status (10)
    JSONObject status(String botId) {
        synchronized (lock) { Bot b = need(botId); Lane l = lane(botId);
            try { return b.json().put("runningTurn", l.running == null ? JSONObject.NULL : l.running.turnId).put("queued", l.queue.size()).put("nested", l.nested); } catch (Exception e) { throw new RuntimeException(e); } }
    }

    private void saveRegistry() { try { JSONArray a = new JSONArray(); for (Bot b : bots.values()) a.put(b.json()); write(new File(dir, "registry.json"), a.toString()); } catch (Exception ignored) {} }
    private void saveWakes() { try { JSONArray a = new JSONArray(); for (Wake w : wakes) a.put(w.json()); write(new File(dir, "schedule.json"), a.toString()); } catch (Exception ignored) {} }
    static String read(File f, String def) { try { return f.exists() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : def; } catch (Exception e) { return def; } }
    static void write(File f, String s) throws Exception { File t = new File(f.getPath() + ".tmp"); Files.write(t.toPath(), s.getBytes(StandardCharsets.UTF_8)); if (!t.renameTo(f)) throw new Exception("save failed"); }
}
