package com.sourcebots.app;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Stores connections, fills them, sends them (HTTPS or SMTP) and keeps the Activity log. */
final class ConnRun {
    final File dir;
    final SharedPreferences prefs;
    final List<ConnSpec> list = new ArrayList<>();

    ConnRun(File filesDir, SharedPreferences prefs) {
        this.dir = filesDir; this.prefs = prefs;
        try { JSONArray a = new JSONArray(Store.read(new File(dir, "connections.json"), "[]")); for (int i = 0; i < a.length(); i++) list.add(ConnSpec.from(a.getJSONObject(i))); } catch (Exception ignored) {}
    }

    void save() { try { Store.write(new File(dir, "connections.json"), ConnSpec.toArray(list).toString()); } catch (Exception ignored) {} }

    ConnSpec find(String name) {
        if (name == null) return null;
        String n = name.trim();
        for (ConnSpec c : list) if (c.name.equalsIgnoreCase(n)) return c;
        return null;
    }

    ConnSpec firstOfKind(String kind) { for (ConnSpec c : list) if (c.kind.equalsIgnoreCase(kind)) return c; return null; }

    /** What the brain may know: names, kinds and placeholders only. No URLs, headers, hosts, users or secrets. */
    String forBrain() {
        if (list.isEmpty()) { String v = VaultStore.forBrain(prefs); return "Connections: none set up yet. If she asks you to email, post, buy, delete or call a service, still write the ACTION line; the app will tell her a connection is needed." + (v.isEmpty() ? "" : "\n" + v); }
        StringBuilder b = new StringBuilder("Connections she has set up (use the exact name):\n");
        for (ConnSpec c : list) b.append("- ").append(c.name).append(" (").append(c.kindLabel()).append("): ").append(String.join(", ", c.placeholders())).append('\n');
        String v = VaultStore.forBrain(prefs);   // v0.7.6: placeholders only
        return (b.toString().trim() + (v.isEmpty() ? "" : "\n" + v)).trim();
    }

    List<String> secretValues(ConnSpec c) {
        List<String> v = new ArrayList<>();
        for (String n : c.secretNames()) { String s = KeyBox.getSecret(prefs, n); if (s != null) v.add(s); }
        if (!c.vaultRefs().isEmpty()) { List<VaultLogic.Entry> vl = VaultStore.load(prefs); for (String r : c.vaultRefs()) { String s = VaultLogic.resolve(vl, r); if (s != null && s.length() >= 3) v.add(s); } }
        List<String> all = new ArrayList<>(v);   // v0.7.6: also mask the escaped forms that land in a URL, JSON body or form
        for (String s : v) {
            try { String q = JSONObject.quote(s); all.add(q.substring(1, q.length() - 1)); } catch (Exception ignored) {}
            try { all.add(java.net.URLEncoder.encode(s, "UTF-8")); all.add(java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")); } catch (Exception ignored) {}
            String d = VaultLogic.digits(s); if (d.length() >= 12) all.add(d);
        }
        java.util.Collections.sort(all, (a, b) -> b.length() - a.length());
        return all;
    }

    List<String> missingSecrets(ConnSpec c) {
        List<String> m = new ArrayList<>();
        for (String n : c.secretNames()) if (!KeyBox.hasSecret(prefs, n)) m.add(n);
        return m;
    }

    /** A filled request, ready to send. preview is masked and safe to show. */
    static final class Req { String method, url, body, contentType, preview; List<String[]> headers = new ArrayList<>(); Map<String, String> params; }

    Req build(ConnSpec c, Map<String, String> params) throws Exception { return build(c, params, false); }

    /** pinRule: a payment rule she confirmed with her payment PIN (v0.7.7) counts as her confirm for this run. */
    Req build(ConnSpec c, Map<String, String> params, boolean pinRule) throws Exception {
        if (!c.vaultRefs().isEmpty() && !pinRule && !c.needsConfirm(null))
            throw new Exception("The " + c.name + " connection uses a saved login or card, so it must ask you first. Edit it and choose Ask me first.");
        ConnSpec.Secrets sec = new ConnSpec.Secrets() {
            @Override public String get(String n) { return KeyBox.getSecret(prefs, n); }
            @Override public String vault(String ref) { return VaultStore.resolve(prefs, ref); }
        };
        Req r = new Req();
        r.params = params;
        if ("smtp".equals(c.type)) {
            r.method = "SMTP"; r.url = c.host + ":" + c.port;
            r.preview = "SMTP " + c.host + ":" + c.port + " (" + c.security + ") as " + c.user + "\nTo: " + params.getOrDefault("to", "") + "\nSubject: " + params.getOrDefault("subject", "") + "\n\n" + params.getOrDefault("text", "");
            return r;
        }
        r.method = c.method;
        r.url = ConnSpec.fill(c.url, params, sec, ConnSpec.Enc.URL);
        if (!r.url.toLowerCase(Locale.US).startsWith("https://")) throw new Exception("Only https:// addresses are allowed.");
        for (String line : c.headers.split("\n")) {
            int i = line.indexOf(':');
            if (i <= 0) continue;
            r.headers.add(new String[]{line.substring(0, i).trim(), ConnSpec.fill(line.substring(i + 1).trim(), params, sec, ConnSpec.Enc.HEADER)});
        }
        if (!"none".equals(c.bodyType) && !c.body.isEmpty() && !"GET".equals(r.method)) {
            r.body = ConnSpec.fill(c.body, params, sec, "form".equals(c.bodyType) ? ConnSpec.Enc.FORM : ConnSpec.Enc.JSON);
            r.contentType = "form".equals(c.bodyType) ? "application/x-www-form-urlencoded" : "application/json";
        }
        StringBuilder p = new StringBuilder(r.method).append(' ').append(r.url).append('\n');
        for (String[] h : r.headers) p.append(h[0]).append(": ").append(h[1]).append('\n');
        if (r.body != null) p.append('\n').append(r.body);
        r.preview = ConnSpec.mask(p.toString().trim(), secretValues(c));
        return r;
    }

    /** Sends it. Returns "OK 200: short response" or throws with a readable reason. Result text is masked. Runs off the UI thread. */
    String send(ConnSpec c, Req r) throws Exception {
        List<String> masks = secretValues(c);
        if ("smtp".equals(c.type)) {
            String pass = KeyBox.getSecret(prefs, c.secret);
            if (pass == null) throw new Exception("The password secret " + c.secret + " isn't saved yet.");
            try {
                return Smtp.send(c.host, c.port, "ssl".equals(c.security), c.user, pass, c.from.isEmpty() ? c.user : c.from,
                        r.params.getOrDefault("to", ""), r.params.getOrDefault("subject", ""), r.params.getOrDefault("text", ""));
            } catch (Exception e) { throw new Exception(ConnSpec.mask(String.valueOf(e.getMessage()), masks)); }
        }
        HttpURLConnection h = (HttpURLConnection) new URL(r.url).openConnection();
        try {
            h.setConnectTimeout(15000); h.setReadTimeout(30000); h.setInstanceFollowRedirects(false);
            h.setRequestMethod(r.method);
            for (String[] x : r.headers) h.setRequestProperty(x[0], x[1]);
            if (r.body != null) {
                h.setDoOutput(true);
                boolean hasCt = false; for (String[] x : r.headers) if (x[0].equalsIgnoreCase("Content-Type")) hasCt = true;
                if (!hasCt) h.setRequestProperty("Content-Type", r.contentType);
                byte[] b = r.body.getBytes(StandardCharsets.UTF_8);
                h.setFixedLengthStreamingMode(b.length);
                try (OutputStream o = h.getOutputStream()) { o.write(b); }
            }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            String body = "";
            if (in != null) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] buf = new byte[4096]; int n;
                while ((n = in.read(buf)) > 0 && bo.size() < 4000) bo.write(buf, 0, n);
                in.close(); body = bo.toString("UTF-8");
            }
            body = ConnSpec.mask(body.replaceAll("\\s+", " ").trim(), masks);
            if (body.length() > 300) body = body.substring(0, 300) + "\u2026";
            String res = code + (body.isEmpty() ? "" : ": " + body);
            if (code < 200 || code >= 300) throw new Exception("Failed " + res);
            return "OK " + res;
        } catch (Exception e) {
            throw new Exception(ConnSpec.mask(String.valueOf(e.getMessage()), masks));
        } finally { h.disconnect(); }
    }

    // ---------------------------------------------------------------- Activity log (masked; secrets never written)

    void log(String type, ConnSpec c, String what, String result, boolean ok) {
        try {
            File f = new File(dir, "activity.json");
            JSONArray a = new JSONArray(Store.read(f, "[]"));
            JSONObject o = new JSONObject().put("t", System.currentTimeMillis()).put("type", type).put("conn", c == null ? "" : c.name)
                    .put("what", c == null ? what : ConnSpec.mask(what, secretValues(c))).put("result", result).put("ok", ok);
            JSONArray b = new JSONArray(); b.put(o);
            for (int i = 0; i < a.length() && b.length() < 300; i++) b.put(a.get(i));
            Store.write(f, b.toString());
        } catch (Exception ignored) {}
    }

    String activityText() {
        try {
            JSONArray a = new JSONArray(Store.read(new File(dir, "activity.json"), "[]"));
            if (a.length() == 0) return "Nothing has run yet.";
            SimpleDateFormat df = new SimpleDateFormat("MMM d, h:mm a", Locale.US);
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                b.append(o.optBoolean("ok") ? "\u2713 " : "\u2717 ").append(df.format(new Date(o.optLong("t")))).append(" \u00b7 ").append(o.optString("type"))
                        .append(o.optString("conn").isEmpty() ? "" : " via " + o.optString("conn")).append('\n')
                        .append("   ").append(o.optString("what")).append('\n').append("   ").append(o.optString("result")).append("\n\n");
            }
            return b.toString().trim();
        } catch (Exception e) { return "Couldn't read the log."; }
    }

    /** Today's report: only what the activity log recorded on this tablet today. */
    static String todayReport(File dir, boolean full) {
        try {
            JSONArray a = new JSONArray(Store.read(new File(dir, "activity.json"), "[]"));
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0); cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0);
            long start = cal.getTimeInMillis();
            java.util.TreeMap<String, int[]> by = new java.util.TreeMap<>();
            int ok = 0, bad = 0;
            SimpleDateFormat df = new SimpleDateFormat("h:mm a", Locale.US);
            StringBuilder lines = new StringBuilder();
            for (int i = a.length() - 1; i >= 0; i--) {
                JSONObject o = a.getJSONObject(i);
                if (o.optLong("t") < start) continue;
                int[] c = by.get(o.optString("type")); if (c == null) { c = new int[2]; by.put(o.optString("type"), c); }
                if (o.optBoolean("ok")) { c[0]++; ok++; } else { c[1]++; bad++; }
                lines.append(o.optBoolean("ok") ? "\u2713 " : "\u2717 ").append(df.format(new Date(o.optLong("t")))).append(" \u00b7 ").append(o.optString("type"))
                        .append(" \u00b7 ").append(o.optString("what")).append(" \u2192 ").append(o.optString("result")).append('\n');
            }
            if (ok + bad == 0) return "Nothing was logged today.";
            StringBuilder b = new StringBuilder();
            b.append(ok + bad).append(" logged today: ").append(ok).append(" done, ").append(bad).append(" failed.\n");
            for (java.util.Map.Entry<String, int[]> e : by.entrySet()) b.append("\u2022 ").append(e.getKey()).append(": ").append(e.getValue()[0]).append(" done").append(e.getValue()[1] > 0 ? ", " + e.getValue()[1] + " failed" : "").append('\n');
            if (full) b.append("\nStart to finish:\n").append(lines);
            return b.toString().trim();
        } catch (Exception e) { return "Couldn't read the log."; }
    }
}
