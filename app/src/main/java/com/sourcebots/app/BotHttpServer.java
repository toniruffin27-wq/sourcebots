package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * v0.8.9 local HTTP API for BotRuntime, bound to 127.0.0.1 only (never 0.0.0.0). Every request except GET /health needs
 * "Authorization: Bearer <token>" because other apps on the tablet can reach loopback too. The six endpoints:
 * POST /bots, GET /bots, POST /bots/{id}/prompts, GET /bots/{id}/transcript, GET /bots/{id}/status (+ GET /turns/{turnId}),
 * POST /bots/{id}/schedule. Extras: GET /bots/{id}/memory?q=, GET /reports. DELETE /bots/{id}?confirmed=true deletes cleanly; without confirmation it answers 409.
 */
final class BotHttpServer {
    static final int DEFAULT_PORT = 8097;
    private static final int MAX_BODY = 1024 * 1024;
    private final BotRuntime rt; private final String token; private ServerSocket server; private final ExecutorService workers = Executors.newFixedThreadPool(8);

    BotHttpServer(BotRuntime rt, String token) { this.rt = rt; this.token = token == null ? "" : token; }

    int start(int port) throws Exception {
        server = new ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"));
        Thread t = new Thread(() -> { while (!server.isClosed()) { try { final Socket s = server.accept(); workers.execute(() -> handle(s)); } catch (Exception ignored) {} } }, "bot-http");
        t.setDaemon(true); t.start(); return server.getLocalPort();
    }
    String boundAddress() { return server == null ? "" : server.getInetAddress().getHostAddress(); }
    void stop() { try { server.close(); } catch (Exception ignored) {} workers.shutdownNow(); }

    private void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(30_000);
            InputStream in = sock.getInputStream();
            String head = readHead(in); String[] lines = head.split("\r\n"); String[] rl = lines[0].split(" ");
            if (rl.length < 2) { send(sock, 400, err("Bad request")); return; }
            Map<String, String> h = new HashMap<>();
            for (int i = 1; i < lines.length; i++) { int c = lines[i].indexOf(':'); if (c > 0) h.put(lines[i].substring(0, c).trim().toLowerCase(Locale.ROOT), lines[i].substring(c + 1).trim()); }
            int len = 0;
            if (h.containsKey("content-length")) {
                try { len = Integer.parseInt(h.get("content-length")); } catch (Exception e) { send(sock, 400, err("Bad Content-Length")); return; }
            }
            if (len < 0) { send(sock, 400, err("Bad Content-Length")); return; }
            if (len > MAX_BODY) { send(sock, 413, err("Body too large")); return; }
            byte[] body = new byte[len]; int o = 0, n; while (o < len && (n = in.read(body, o, len - o)) > 0) o += n;
            Object[] r = route(rl[0].toUpperCase(Locale.ROOT), rl[1], h, new String(body, 0, o, StandardCharsets.UTF_8));
            send(sock, (Integer) r[0], (JSONObject) r[1]);
        } catch (Exception ignored) {}
    }

    /** Pure routing, so it can be tested with and without sockets. Returns {status, json}. */
    Object[] route(String method, String target, Map<String, String> headers, String body) {
        try {
            String path = target, query = ""; int q = target.indexOf('?'); if (q >= 0) { path = target.substring(0, q); query = target.substring(q + 1); }
            Map<String, String> qp = new HashMap<>();
            for (String kv : query.split("&")) { if (kv.isEmpty()) continue; int e = kv.indexOf('='); qp.put(dec(e < 0 ? kv : kv.substring(0, e)), e < 0 ? "" : dec(kv.substring(e + 1))); }
            String[] p = path.replaceAll("/+$", "").split("/");
            if ("GET".equals(method) && "/health".equals(path)) return ok(200, new JSONObject().put("ok", true));
            String auth = headers.get("authorization");
            if (!bearerOk(auth)) return ok(401, err("Missing or wrong token."));
            JSONObject in = body == null || body.trim().isEmpty() ? new JSONObject() : new JSONObject(body);
            if (p.length == 2 && "bots".equals(p[1])) {
                if ("POST".equals(method)) return ok(201, rt.create(in.optString("name"), in.optString("description")).json());
                if ("GET".equals(method)) { JSONArray a = new JSONArray(); for (BotRuntime.Bot b : rt.list()) a.put(pub(b)); return ok(200, new JSONObject().put("bots", a)); }
            }
            if (p.length == 3 && "bots".equals(p[1]) && "DELETE".equals(method)) {   // v0.8.10: confirmed delete only
                boolean conf = "true".equals(qp.get("confirmed")) || in.optBoolean("confirmed", false);
                if (!conf) return ok(409, err("Delete refused: add confirmed=true to delete this bot."));
                return ok(200, rt.deleteBot(p[2], true, qp.containsKey("method") ? qp.get("method") : DeletionAudit.API, qp.containsKey("via") ? qp.get("via") : "runtime API"));   // v0.8.12: confirmation method audited
            }
            if (p.length == 4 && "bots".equals(p[1])) {
                String id = p[2], what = p[3];
                if ("POST".equals(method) && "prompts".equals(what)) {
                    List<String> files = new ArrayList<>(); JSONArray fa = in.optJSONArray("attachments"); if (fa != null) for (int i = 0; i < fa.length(); i++) files.add(fa.optString(i));
                    BotRuntime.BusyPolicy pol; try { pol = BotRuntime.BusyPolicy.parse(in.optString("policy")); } catch (IllegalArgumentException e) { return ok(400, err("policy must be supersede, reject or queue.")); }
                    BotRuntime.TurnHandle th = rt.send(id, in.optString("text"), pol, files);
                    if (in.optBoolean("async", true)) return ok(202, th.json());
                    rt.await(th.turnId, in.optLong("timeoutMs", 120_000L)); return ok(200, th.json());
                }
                if ("GET".equals(method) && "transcript".equals(what)) {
                    JSONArray a = new JSONArray(); for (BotRuntime.Turn t : rt.transcript(id, lng(qp.get("after")), (int) lng(qp.get("limit")))) a.put(t.json());
                    return ok(200, new JSONObject().put("botId", id).put("turns", a));
                }
                if ("GET".equals(method) && "status".equals(what)) {
                    JSONObject st = rt.status(id); if (qp.containsKey("turn")) { BotRuntime.TurnHandle th = rt.turn(qp.get("turn")); st.put("turn", th == null ? JSONObject.NULL : th.json()); }
                    return ok(200, st);
                }
                if ("POST".equals(method) && "schedule".equals(what)) {
                    List<String> tasks = new ArrayList<>(); JSONArray ta = in.optJSONArray("tasks"); if (ta != null) for (int i = 0; i < ta.length(); i++) tasks.add(ta.optString(i));
                    long start = in.has("startAt") ? in.optLong("startAt") : rt.now() + in.optLong("delayMs", 0);
                    return ok(201, rt.schedule(id, in.optString("kind", "once"), start, in.optLong("intervalMs"), tasks).json());
                }
                if ("GET".equals(method) && "memory".equals(what)) {
                    JSONArray a = new JSONArray(); for (BotRuntime.Memory.Entry e : rt.recall(id, qp.get("q"), (int) Math.max(1, lng(qp.get("k")) == 0 ? 5 : lng(qp.get("k")))))
                        a.put(new JSONObject().put("fromSeq", e.fromSeq).put("toSeq", e.toSeq).put("summary", e.summary).put("text", e.text));
                    return ok(200, new JSONObject().put("results", a));
                }
            }
            if (p.length == 3 && "turns".equals(p[1]) && "GET".equals(method)) {
                long wait = lng(qp.get("waitMs")); BotRuntime.TurnHandle th = wait > 0 ? rt.await(p[2], Math.min(wait, 120_000L)) : rt.turn(p[2]);
                if (th != null) return ok(200, th.json());
                JSONObject saved = rt.turnSummary(p[2]);   // v0.8.11: finished turns from before a restart
                return saved == null ? ok(404, err("No turn " + p[2] + ".")) : ok(200, saved);
            }
            if (p.length == 2 && "turns".equals(p[1]) && "GET".equals(method)) { JSONArray a = new JSONArray(); for (JSONObject r : rt.recentTurns(qp.get("botId"), (int) lng(qp.get("limit")))) a.put(r); return ok(200, new JSONObject().put("turns", a)); }
            if (p.length == 2 && "reports".equals(p[1]) && "GET".equals(method)) { JSONArray a = new JSONArray(); for (JSONObject r : rt.reports((int) lng(qp.get("limit")))) a.put(r); return ok(200, new JSONObject().put("reports", a)); }
            // v0.8.12: shared long-term personal memory, cross-bot transcript search, in-flight turns, readable deletion audit, ecosystem status
            if (p.length == 2 && "memory".equals(p[1]) && "POST".equals(method)) {
                LongMemory.Record r = EcosystemQuery.remember(rt, in.optString("scope", LongMemory.SHARED), in.optString("kind", "note"), in.optString("text"), in.optLong("createdAt"), in.optString("source", "runtime-api"));
                return ok(201, r.json());
            }
            if (p.length == 3 && "memory".equals(p[1]) && "DELETE".equals(method)) return EcosystemQuery.forget(rt, p[2]) ? ok(200, new JSONObject().put("forgotten", p[2])) : ok(404, err("No memory " + p[2] + "."));
            String[][] tables = {{"memory", "memory"}, {"transcripts", "transcripts"}, {"inflight", "inflight"}, {"deletions", "deletions"}, {"ecosystem", "status"}};
            if ("GET".equals(method) && p.length == 2) for (String[] t : tables) if (t[0].equals(p[1]))
                return ok(200, new JSONObject().put(t[0], EcosystemQuery.query(rt, t[1], qp, java.util.TimeZone.getDefault()).json()));
            return ok(404, err("Unknown endpoint " + method + " " + path));
        } catch (BotRuntime.RuntimeError e) { return ok(e.http, err(e.getMessage())); }
        catch (Exception e) { return ok(400, err(String.valueOf(e.getMessage()))); }
    }

    private static JSONObject pub(BotRuntime.Bot b) throws Exception { return new JSONObject().put("id", b.id).put("name", b.name).put("description", b.description).put("status", b.status).put("lastActive", b.lastActive); }
    private static long lng(String s) { try { return s == null || s.isEmpty() ? 0 : Long.parseLong(s); } catch (Exception e) { return 0; } }
    private static String dec(String s) { try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; } }
    /** Constant-time Bearer check. An empty server token refuses every authenticated route (health stays open). */
    private boolean bearerOk(String auth) {
        if (token == null || token.isEmpty()) return false;
        byte[] want = ("Bearer " + token).getBytes(StandardCharsets.UTF_8);
        byte[] got = (auth == null ? "" : auth).getBytes(StandardCharsets.UTF_8);
        if (want.length != got.length) { MessageDigest.isEqual(want, want); return false; }
        return MessageDigest.isEqual(want, got);
    }
    private static Object[] ok(int code, JSONObject o) { return new Object[]{code, o}; }
    private static JSONObject err(String m) { try { return new JSONObject().put("error", m); } catch (Exception e) { return new JSONObject(); } }
    private static String readHead(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream(); int c, st = 0;
        while ((c = in.read()) >= 0) { b.write(c); st = (c == '\r' && (st == 0 || st == 2)) ? st + 1 : (c == '\n' && (st == 1 || st == 3)) ? st + 1 : 0; if (st == 4 || b.size() > 65536) break; }
        return b.toString("UTF-8");
    }
    private static void send(Socket s, int code, JSONObject o) throws Exception {
        byte[] b = o.toString().getBytes(StandardCharsets.UTF_8); OutputStream out = s.getOutputStream();
        out.write(("HTTP/1.1 " + code + " X\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(b); out.flush();
    }
}
