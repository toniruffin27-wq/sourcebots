package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;

/** v0.8.9: all six runtime endpoints over real 127.0.0.1 sockets, plus token, confirmed-only delete and turn polling. */
public class BotHttpServerTest {
    static int n = 0; static int port; static final String TOKEN = "t0ken";
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    static Object[] call(String method, String path, String body, String token) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + port + path).openConnection(); c.setRequestMethod(method);
        if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) { c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json"); c.getOutputStream().write(body.getBytes("UTF-8")); }
        int code = c.getResponseCode(); InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
        ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int k; while ((k = in.read(buf)) > 0) b.write(buf, 0, k);
        return new Object[]{code, new JSONObject(b.toString("UTF-8"))};
    }
    static JSONObject j(Object[] r) { return (JSONObject) r[1]; }

    public static void main(String[] x) throws Exception {
        BotRuntime rt = new BotRuntime(Files.createTempDirectory("bhs").toFile(), (sys, ctx) -> "hi " + ctx.get(ctx.size() - 1).text, null);
        BotHttpServer s = new BotHttpServer(rt, TOKEN); port = s.start(0);
        eq(s.boundAddress(), "127.0.0.1", "loopback only");
        eq(call("GET", "/health", null, null)[0], 200, "health open");
        eq(call("GET", "/bots", null, null)[0], 401, "token required"); eq(call("GET", "/bots", null, "bad")[0], 401, "wrong token");
        Object[] cr = call("POST", "/bots", "{\"name\":\"Max (Manager)\",\"description\":\"Manager\"}", TOKEN);
        eq(cr[0], 201, "1 create bot"); String id = j(cr).getString("id"); eq(j(cr).getString("status"), "idle", "created idle");
        eq(call("POST", "/bots", "{\"name\":\"\"}", TOKEN)[0], 400, "create needs name");
        Object[] ls = call("GET", "/bots", null, TOKEN); eq(ls[0], 200, "2 list bots"); JSONObject b0 = j(ls).getJSONArray("bots").getJSONObject(0);
        eq(b0.getString("name"), "Max (Manager)", "list name"); eq(b0.has("lastActive") && b0.has("status") && b0.has("description"), true, "list fields");
        eq(call("DELETE", "/bots/" + id, null, TOKEN)[0], 409, "unconfirmed delete refused");
        eq(call("DELETE", "/bots/" + id + "?confirmed=false", null, TOKEN)[0], 409, "confirmed=false refused");
        Object[] tmp = call("POST", "/bots", "{\"name\":\"Temp\"}", TOKEN); String tid = j(tmp).getString("id");
        eq(call("DELETE", "/bots/" + tid + "?confirmed=true", null, TOKEN)[0], 200, "confirmed delete");
        eq(j(call("GET", "/bots", null, TOKEN)).getJSONArray("bots").length(), 1, "deleted bot gone");
        Object[] sp = call("POST", "/bots/" + id + "/prompts", "{\"text\":\"there\"}", TOKEN); eq(sp[0], 202, "3 send prompt async");
        String turn = j(sp).getString("turnId");
        Object[] tp = call("GET", "/turns/" + turn + "?waitMs=5000", null, TOKEN); eq(j(tp).getString("status"), "completed", "poll turn"); eq(j(tp).getString("reply"), "hi there", "turn reply");
        Object[] rtl = call("GET", "/turns?limit=5", null, TOKEN); eq(rtl[0], 200, "v0.8.11 recent turns"); eq(j(rtl).getJSONArray("turns").length() >= 1, true, "v0.8.11 recent turns listed");
        Object[] sy = call("POST", "/bots/" + id + "/prompts", "{\"text\":\"sync\",\"async\":false,\"policy\":\"queue\"}", TOKEN); eq(sy[0], 200, "sync prompt"); eq(j(sy).getString("reply"), "hi sync", "sync reply");
        eq(call("POST", "/bots/" + id + "/prompts", "{\"text\":\"x\",\"policy\":\"bogus\"}", TOKEN)[0], 400, "bad policy");
        eq(call("POST", "/bots/" + id + "/prompts", "{\"text\":\"x\",\"attachments\":[\"../../etc/passwd\"]}", TOKEN)[0], 400, "attachment outside workspace");
        Object[] tr = call("GET", "/bots/" + id + "/transcript", null, TOKEN); eq(tr[0], 200, "4 transcript"); JSONArray turns = j(tr).getJSONArray("turns");
        eq(turns.length(), 4, "four turns"); eq(turns.getJSONObject(0).getInt("seq"), 1, "seq"); eq(turns.getJSONObject(1).getString("role"), "assistant", "role");
        eq(j(call("GET", "/bots/" + id + "/transcript?after=2&limit=1", null, TOKEN)).getJSONArray("turns").getJSONObject(0).getInt("seq"), 3, "transcript cursor");
        Object[] st = call("GET", "/bots/" + id + "/status?turn=" + turn, null, TOKEN); eq(st[0], 200, "5 status"); eq(j(st).getString("status"), "idle", "idle");
        eq(j(st).getJSONObject("turn").getString("status"), "completed", "status with turn handle");
        Object[] sc = call("POST", "/bots/" + id + "/schedule", "{\"kind\":\"daily\",\"delayMs\":0,\"tasks\":[\"report\"]}", TOKEN); eq(sc[0], 201, "6 schedule wake");
        eq(j(sc).getString("kind"), "daily", "wake kind"); eq(j(sc).getLong("intervalMs"), 86400000L, "daily interval");
        eq(call("POST", "/bots/" + id + "/schedule", "{\"kind\":\"weekly\"}", TOKEN)[0], 400, "bad kind");
        eq(rt.tick(5000), 1, "wake runs"); eq(j(call("GET", "/reports", null, TOKEN)).getJSONArray("reports").length(), 1, "report log over HTTP");
        eq(call("GET", "/bots/nope/status", null, TOKEN)[0], 404, "unknown bot"); eq(call("GET", "/nothing", null, TOKEN)[0], 404, "unknown endpoint");
        eq(call("GET", "/bots/" + id + "/memory?q=hi", null, TOKEN)[0], 200, "memory search endpoint");
        s.stop(); rt.shutdown();
        System.out.println("BotHttpServerTest: " + n + " checks passed"); System.exit(0);
    }
}
