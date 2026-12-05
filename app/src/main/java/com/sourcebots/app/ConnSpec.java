package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A connection she sets up (Settings > Connections): how SourceBots itself sends an email, a post, a purchase, a delete
 * or any other request. Pure Java (no Android), so parsing and templating are unit-tested on the JVM.
 * Secrets are never stored here: templates only reference them as {{secret:NAME}}.
 */
final class ConnSpec {
    static final String[] KINDS = {"email", "post", "buy", "delete", "other"};

    String id = UUID.randomUUID().toString();
    String name = "", kind = "other", label = "", type = "http", policy = "auto";
    String method = "POST", url = "", headers = "", bodyType = "json", body = "";
    String host = "", security = "ssl", user = "", from = "", secret = "";
    int port = 465;

    /** Buy and Delete always need her one confirm; others follow the policy she picks. */
    boolean needsConfirm(String actionType) {
        String a = actionType == null ? "" : actionType.toUpperCase(Locale.US);
        return "BUY".equals(a) || "DELETE".equals(a) || "buy".equals(kind) || "delete".equals(kind) || "confirm".equals(policy);
    }

    String kindLabel() { return "other".equals(kind) && !label.isEmpty() ? label : kind; }

    JSONObject json() throws Exception {
        return new JSONObject().put("id", id).put("name", name).put("kind", kind).put("label", label).put("type", type).put("policy", policy)
                .put("method", method).put("url", url).put("headers", headers).put("bodyType", bodyType).put("body", body)
                .put("host", host).put("port", port).put("security", security).put("user", user).put("from", from).put("secret", secret);
    }

    static ConnSpec from(JSONObject o) {
        ConnSpec c = new ConnSpec();
        c.id = o.optString("id", c.id); c.name = o.optString("name"); c.kind = norm(o.optString("kind", "other"), KINDS, "other");
        c.label = o.optString("label"); c.type = "smtp".equalsIgnoreCase(o.optString("type")) ? "smtp" : "http";
        c.policy = "confirm".equalsIgnoreCase(o.optString("policy")) ? "confirm" : "auto";
        c.method = o.optString("method", "POST").toUpperCase(Locale.US); c.url = o.optString("url");
        Object h = o.opt("headers");
        if (h instanceof JSONObject) { StringBuilder b = new StringBuilder(); JSONObject ho = (JSONObject) h; for (java.util.Iterator<String> it = ho.keys(); it.hasNext(); ) { String k = it.next(); b.append(k).append(": ").append(ho.optString(k)).append('\n'); } c.headers = b.toString().trim(); }
        else c.headers = o.optString("headers");
        Object bd = o.opt("body");
        c.body = bd == null ? "" : bd instanceof String ? (String) bd : bd.toString();
        c.bodyType = norm(o.optString("bodyType", bd == null || c.body.isEmpty() ? "none" : c.body.trim().startsWith("{") || c.body.trim().startsWith("[") ? "json" : "form"), new String[]{"json", "form", "none"}, "json");
        c.host = o.optString("host"); c.port = o.optInt("port", 465); c.security = "starttls".equalsIgnoreCase(o.optString("security")) ? "starttls" : "ssl";
        c.user = o.optString("user", o.optString("username")); c.from = o.optString("from"); c.secret = o.optString("secret");
        return c;
    }

    private static String norm(String v, String[] ok, String def) { v = v == null ? "" : v.trim().toLowerCase(Locale.US); for (String x : ok) if (x.equals(v)) return v; return def; }

    // ---------------------------------------------------------------- placeholders

    static final Pattern PH = Pattern.compile("\\{\\{\\s*([a-zA-Z_:0-9.\\-]+)\\s*\\}\\}");

    /** Placeholders the bot fills (secret:/basic: excluded; num:id shows as id). */
    Set<String> placeholders() {
        Set<String> out = new LinkedHashSet<>();
        if ("smtp".equals(type)) { out.add("to"); out.add("subject"); out.add("text"); return out; }
        Matcher m = PH.matcher(url + "\n" + headers + "\n" + body);
        while (m.find()) { String k = m.group(1); if (k.startsWith("secret:") || k.startsWith("basic:") || k.startsWith("login:") || k.startsWith("card:")) continue; out.add(k.startsWith("num:") ? k.substring(4) : k); }
        return out;
    }

    /** Secret names this connection uses. */
    Set<String> secretNames() {
        Set<String> out = new LinkedHashSet<>();
        if ("smtp".equals(type) && !secret.isEmpty()) out.add(secret);
        Matcher m = PH.matcher(url + "\n" + headers + "\n" + body);
        while (m.find()) { String k = m.group(1); if (k.startsWith("secret:")) out.add(k.substring(7)); if (k.startsWith("basic:")) { String[] p = k.split(":"); if (p.length >= 3) out.add(p[2]); } }
        return out;
    }

    /** v0.7.6: saved logins and cards from the secure hand-over panel ({{login:name.field}}), only in templates she wrote. */
    Set<String> vaultRefs() { return VaultLogic.refsIn(url + "\n" + headers + "\n" + body); }

    interface Secrets {
        String get(String name);
        /** v0.7.6: "login:name.field" -> value from the hand-over panel; null when there isn't one. */
        default String vault(String ref) { return null; }
    }

    enum Enc { URL, JSON, FORM, HEADER }

    /** Fills a template. Values are escaped for where they land; secrets come from the Keystore lookup. */
    static String fill(String tpl, Map<String, String> params, Secrets sec, Enc enc) throws Exception {
        Matcher m = PH.matcher(tpl);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String k = m.group(1), v;
            if (k.startsWith("secret:")) {
                v = sec == null ? null : sec.get(k.substring(7));
                if (v == null) throw new Exception("The secret " + k.substring(7) + " isn't saved yet. Add it in the connection.");
            } else if (k.startsWith("basic:")) {
                String[] p = k.split(":", 3);
                String s = p.length < 3 || sec == null ? null : sec.get(p[2]);
                if (s == null) throw new Exception("The secret for " + k + " isn't saved yet.");
                v = Base64.getEncoder().encodeToString((p[1] + ":" + s).getBytes(StandardCharsets.UTF_8));
                m.appendReplacement(sb, Matcher.quoteReplacement(v));
                continue;
            } else if (k.startsWith("login:") || k.startsWith("card:")) {
                if (k.indexOf('.') < 0) throw new Exception("Use {{" + k + ".field}}, for example {{login:name.password}} or {{card:name.number}}.");
                v = sec == null ? null : sec.vault(k);
                if (v == null) throw new Exception("The secure hand-over panel has no " + k + ". Add it under More \u2192 Secure hand-over.");
            } else if (k.startsWith("num:")) {
                v = params.get(k.substring(4));
                if (v == null || !v.trim().matches("-?\\d+(\\.\\d+)?")) throw new Exception("\"" + k.substring(4) + "\" must be a number.");
                m.appendReplacement(sb, Matcher.quoteReplacement(v.trim()));
                continue;
            } else {
                v = params.get(k);
                if (v == null) v = "";
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(escape(v, enc)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    static String escape(String v, Enc enc) throws Exception {
        switch (enc) {
            case URL: case FORM: return URLEncoder.encode(v, "UTF-8").replace("+", "%20");
            case JSON: { String q = JSONObject.quote(v); return q.substring(1, q.length() - 1); }
            default: return v.replaceAll("[\\r\\n]", " ");
        }
    }

    /** "to=a@b.com; subject=Hi; text=Hello; there" -> map. A ';' only splits when a new key= follows. */
    static Map<String, String> kv(String s) {
        Map<String, String> out = new LinkedHashMap<>();
        if (s == null) return out;
        for (String part : s.split(";\\s*(?=[A-Za-z_][A-Za-z0-9_]*\\s*=)")) {
            int i = part.indexOf('=');
            if (i <= 0) continue;
            String v = part.substring(i + 1).trim();
            if (v.endsWith(";")) v = v.substring(0, v.length() - 1).trim();
            out.put(part.substring(0, i).trim().toLowerCase(Locale.US), v);
        }
        return out;
    }

    /** Replaces every secret value in s with dots (for previews, results and the activity log). */
    static String mask(String s, List<String> secretValues) {
        if (s == null) return "";
        for (String v : secretValues) if (v != null && v.length() >= 3) {
            s = s.replace(v, "\u2022\u2022\u2022\u2022");
            String b = Base64.getEncoder().encodeToString(v.getBytes(StandardCharsets.UTF_8));
            if (b.length() > 4) s = s.replace(b.substring(0, b.length() - 4), "\u2022\u2022\u2022\u2022");
        }
        return s;
    }

    // ---------------------------------------------------------------- paste config (JSON or curl)

    static final class Pasted { ConnSpec conn; Map<String, String> secrets = new LinkedHashMap<>(); }

    static Pasted parsePaste(String text) throws Exception {
        String t = text.trim();
        if (t.startsWith("{")) {
            JSONObject o = new JSONObject(t);
            Pasted p = new Pasted();
            JSONObject sec = o.optJSONObject("secrets");
            o.remove("secrets");
            p.conn = from(o);
            if (sec != null) for (java.util.Iterator<String> it = sec.keys(); it.hasNext(); ) { String k = it.next(); p.secrets.put(safeName(k), sec.optString(k)); }
            pullHeaderSecrets(p);
            if (p.conn.name.isEmpty()) p.conn.name = hostOf(p.conn.url.isEmpty() ? p.conn.host : p.conn.url);
            return p;
        }
        if (t.startsWith("curl")) return parseCurl(t);
        throw new Exception("Paste a JSON block that starts with { or a command that starts with curl.");
    }

    static Pasted parseCurl(String cmd) throws Exception {
        List<String> a = shellSplit(cmd.replace("\\\r\n", " ").replace("\\\n", " "));
        Pasted p = new Pasted();
        ConnSpec c = new ConnSpec();
        c.method = ""; c.bodyType = "none";
        StringBuilder hdr = new StringBuilder();
        for (int i = 1; i < a.size(); i++) {
            String x = a.get(i);
            String next = i + 1 < a.size() ? a.get(i + 1) : "";
            if (x.equals("-X") || x.equals("--request")) { c.method = next.toUpperCase(Locale.US); i++; }
            else if (x.equals("-H") || x.equals("--header")) { hdr.append(next).append('\n'); i++; }
            else if (x.equals("-d") || x.equals("--data") || x.equals("--data-raw") || x.equals("--data-binary") || x.equals("--json") || x.equals("--data-urlencode")) {
                c.body = c.body.isEmpty() ? next : c.body + "&" + next; i++;
                c.bodyType = x.equals("--json") || next.trim().startsWith("{") || next.trim().startsWith("[") ? "json" : "form";
            }
            else if (x.equals("-u") || x.equals("--user")) {
                int k = next.indexOf(':');
                String user = k < 0 ? next : next.substring(0, k), pass = k < 0 ? "" : next.substring(k + 1);
                String sn = safeName(hostOf(c.url.isEmpty() ? "API" : c.url) + "_PASSWORD");
                p.secrets.put(sn, pass);
                hdr.append("Authorization: Basic {{basic:").append(user).append(":").append(sn).append("}}\n");
                i++;
            }
            else if (x.startsWith("http://") || x.startsWith("https://")) c.url = x;
            else if (x.equals("--url")) { c.url = next; i++; }
        }
        if (c.url.isEmpty()) throw new Exception("No URL found in the curl command.");
        if (c.method.isEmpty()) c.method = c.body.isEmpty() ? "GET" : "POST";
        c.headers = hdr.toString().trim();
        c.name = hostOf(c.url);
        p.conn = c;
        pullHeaderSecrets(p);
        // secret-looking query/path tokens are left as typed; she can swap them for {{secret:NAME}} in the editor
        return p;
    }

    /** Moves Authorization / token / key header values into secrets so nothing secret is stored in plain text. */
    static void pullHeaderSecrets(Pasted p) {
        StringBuilder out = new StringBuilder();
        for (String line : p.conn.headers.split("\n")) {
            int i = line.indexOf(':');
            if (i <= 0) { if (!line.trim().isEmpty()) out.append(line).append('\n'); continue; }
            String k = line.substring(0, i).trim(), v = line.substring(i + 1).trim();
            String kl = k.toLowerCase(Locale.US);
            boolean secretish = kl.equals("authorization") || kl.contains("token") || kl.contains("api-key") || kl.contains("apikey") || kl.equals("x-api-key");
            if (secretish && !v.contains("{{")) {
                String prefix = "";
                if (v.toLowerCase(Locale.US).startsWith("bearer ")) { prefix = v.substring(0, 7); v = v.substring(7).trim(); }
                else if (v.toLowerCase(Locale.US).startsWith("basic ")) { prefix = v.substring(0, 6); v = v.substring(6).trim(); }
                String sn = safeName(hostOf(p.conn.url) + "_" + (kl.equals("authorization") ? "TOKEN" : k));
                p.secrets.put(sn, prefix.toLowerCase(Locale.US).startsWith("basic") ? new String(Base64.getDecoder().decode(v), StandardCharsets.UTF_8).replaceFirst("^[^:]*:", "") : v);
                if (prefix.toLowerCase(Locale.US).startsWith("basic")) {
                    String user = new String(Base64.getDecoder().decode(v), StandardCharsets.UTF_8).split(":", 2)[0];
                    out.append(k).append(": Basic {{basic:").append(user).append(":").append(sn).append("}}\n");
                } else out.append(k).append(": ").append(prefix).append("{{secret:").append(sn).append("}}\n");
            } else out.append(k).append(": ").append(v).append('\n');
        }
        p.conn.headers = out.toString().trim();
    }

    static String safeName(String s) { String n = s.toUpperCase(Locale.US).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_+|_+$", ""); return n.isEmpty() ? "SECRET" : n.length() > 40 ? n.substring(0, 40) : n; }

    static String hostOf(String url) { Matcher m = Pattern.compile("^(?:https?://)?([^/:?#]+)").matcher(url == null ? "" : url.trim()); return m.find() ? m.group(1) : "connection"; }

    static List<String> shellSplit(String s) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean in = false; char q = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (q != 0) {
                if (ch == q) q = 0;
                else if (ch == '\\' && q == '"' && i + 1 < s.length()) cur.append(s.charAt(++i));
                else cur.append(ch);
            } else if (ch == '\'' || ch == '"') { q = ch; in = true; }
            else if (ch == '\\' && i + 1 < s.length()) { cur.append(s.charAt(++i)); in = true; }
            else if (Character.isWhitespace(ch)) { if (in) { out.add(cur.toString()); cur.setLength(0); in = false; } }
            else { cur.append(ch); in = true; }
        }
        if (in) out.add(cur.toString());
        return out;
    }

    // ---------------------------------------------------------------- templates

    static final String[] TEMPLATE_NAMES = {"Gmail (SMTP, app password)", "SendGrid email", "Mailgun email", "Resend email",
            "Webhook (Zapier, Make, IFTTT, n8n)", "X post (API v2)", "Telegram message", "Discord webhook post",
            "Shopify: create order", "Shopify: delete product", "Stripe: payment link", "Stripe: refund", "Generic REST"};

    static ConnSpec template(int i) {
        ConnSpec c = new ConnSpec();
        c.name = TEMPLATE_NAMES[i].replaceAll(" \\(.*\\)", "");
        String J = "Content-Type: application/json";
        switch (i) {
            case 0: c.name = "Gmail"; c.kind = "email"; c.type = "smtp"; c.host = "smtp.gmail.com"; c.port = 465; c.security = "ssl"; c.user = "you@gmail.com"; c.secret = "GMAIL_APP_PASSWORD"; break;
            case 1: c.name = "SendGrid"; c.kind = "email"; c.url = "https://api.sendgrid.com/v3/mail/send"; c.headers = "Authorization: Bearer {{secret:SENDGRID_KEY}}\n" + J;
                c.body = "{\"personalizations\":[{\"to\":[{\"email\":\"{{to}}\"}]}],\"from\":{\"email\":\"you@yourdomain.com\"},\"subject\":\"{{subject}}\",\"content\":[{\"type\":\"text/plain\",\"value\":\"{{text}}\"}]}"; break;
            case 2: c.name = "Mailgun"; c.kind = "email"; c.url = "https://api.mailgun.net/v3/YOUR_DOMAIN/messages"; c.headers = "Authorization: Basic {{basic:api:MAILGUN_KEY}}"; c.bodyType = "form";
                c.body = "from=You <you@YOUR_DOMAIN>&to={{to}}&subject={{subject}}&text={{text}}"; break;
            case 3: c.name = "Resend"; c.kind = "email"; c.url = "https://api.resend.com/emails"; c.headers = "Authorization: Bearer {{secret:RESEND_KEY}}\n" + J;
                c.body = "{\"from\":\"you@yourdomain.com\",\"to\":[\"{{to}}\"],\"subject\":\"{{subject}}\",\"text\":\"{{text}}\"}"; break;
            case 4: c.name = "Webhook"; c.kind = "other"; c.label = "Webhook"; c.url = "https://hooks.zapier.com/hooks/catch/YOUR/HOOK/"; c.headers = J; c.body = "{\"text\":\"{{text}}\"}"; break;
            case 5: c.name = "X"; c.kind = "post"; c.url = "https://api.x.com/2/tweets"; c.headers = "Authorization: Bearer {{secret:X_USER_TOKEN}}\n" + J; c.body = "{\"text\":\"{{text}}\"}"; break;
            case 6: c.name = "Telegram"; c.kind = "post"; c.url = "https://api.telegram.org/bot{{secret:TELEGRAM_BOT_TOKEN}}/sendMessage"; c.headers = J; c.body = "{\"chat_id\":\"{{to}}\",\"text\":\"{{text}}\"}"; break;
            case 7: c.name = "Discord"; c.kind = "post"; c.url = "https://discord.com/api/webhooks/{{secret:DISCORD_WEBHOOK_PATH}}"; c.headers = J; c.body = "{\"content\":\"{{text}}\"}"; break;
            case 8: c.name = "Shopify order"; c.kind = "buy"; c.policy = "confirm"; c.url = "https://YOUR_STORE.myshopify.com/admin/api/2024-10/orders.json"; c.headers = "X-Shopify-Access-Token: {{secret:SHOPIFY_TOKEN}}\n" + J;
                c.body = "{\"order\":{\"line_items\":[{\"variant_id\":{{num:id}},\"quantity\":{{num:qty}}}]}}"; break;
            case 9: c.name = "Shopify delete product"; c.kind = "delete"; c.policy = "confirm"; c.method = "DELETE"; c.url = "https://YOUR_STORE.myshopify.com/admin/api/2024-10/products/{{num:id}}.json"; c.headers = "X-Shopify-Access-Token: {{secret:SHOPIFY_TOKEN}}"; c.bodyType = "none"; break;
            case 10: c.name = "Stripe payment link"; c.kind = "other"; c.label = "Payment link"; c.url = "https://api.stripe.com/v1/payment_links"; c.headers = "Authorization: Bearer {{secret:STRIPE_KEY}}"; c.bodyType = "form";
                c.body = "line_items[0][price]={{id}}&line_items[0][quantity]={{qty}}"; break;
            case 11: c.name = "Stripe refund"; c.kind = "other"; c.label = "Refund"; c.policy = "confirm"; c.url = "https://api.stripe.com/v1/refunds"; c.headers = "Authorization: Bearer {{secret:STRIPE_KEY}}"; c.bodyType = "form";
                c.body = "payment_intent={{id}}"; break;
            default: c.name = "My API"; c.kind = "other"; c.label = "API"; c.url = "https://example.com/api"; c.headers = J; c.body = "{\"text\":\"{{text}}\"}";
        }
        return c;
    }

    static JSONArray toArray(List<ConnSpec> l) throws Exception { JSONArray a = new JSONArray(); for (ConnSpec c : l) a.put(c.json()); return a; }
}
