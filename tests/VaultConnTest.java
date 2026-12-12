package com.sourcebots.app;
import java.util.*;
/** Run (needs org.json): javac -d /tmp/ut -cp json.jar ConnSpec.java VaultLogic.java tests/VaultConnTest.java && java -cp /tmp/ut:json.jar com.sourcebots.app.VaultConnTest */
public class VaultConnTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    public static void main(String[] x) throws Exception {
        final Map<String, String> vault = new HashMap<>();
        vault.put("login:shop.user", "kate@example.com"); vault.put("login:shop.password", "p\"w&1 2");
        ConnSpec.Secrets sec = new ConnSpec.Secrets() {
            public String get(String name) { return "TOKEN".equals(name) ? "tok" : null; }
            public String vault(String ref) { return vault.get(ref); }
        };
        ConnSpec c = new ConnSpec();
        c.name = "Shop"; c.kind = "buy"; c.url = "https://shop.example/api"; c.headers = "Authorization: Bearer {{secret:TOKEN}}";
        c.body = "{\"user\":\"{{login:shop.user}}\",\"pass\":\"{{login:shop.password}}\",\"note\":\"{{note}}\"}";
        eq(c.vaultRefs().toString(), "[login:shop.user, login:shop.password]", "refs found");
        eq(c.placeholders().toString(), "[note]", "the bot only fills note");
        Map<String, String> p = new HashMap<>();
        p.put("note", "{{login:shop.password}}");   // a bot trying to pull the password into a field it controls
        String body = ConnSpec.fill(c.body, p, sec, ConnSpec.Enc.JSON);
        ok(body.contains("\"pass\":\"p\\\"w&1 2\""), "password filled and JSON-escaped: " + body);
        ok(body.contains("\"note\":\"{{login:shop.password}}\""), "bot text stays literal, never expanded: " + body);
        eq(ConnSpec.fill("{{login:shop.user}}", p, sec, ConnSpec.Enc.URL), "kate%40example.com", "url-escaped");
        try { ConnSpec.fill("{{login:shop}}", p, sec, ConnSpec.Enc.JSON); ok(false, "bare ref must fail"); } catch (Exception e) { ok(e.getMessage().contains(".field"), "needs a field"); }
        try { ConnSpec.fill("{{login:nope.password}}", p, sec, ConnSpec.Enc.JSON); ok(false, "missing must fail"); } catch (Exception e) { ok(e.getMessage().contains("hand-over"), "missing entry message"); }
        ConnSpec.Secrets plain = name -> null;   // old-style lambda still works and has no vault
        try { ConnSpec.fill("{{card:visa.number}}", p, plain, ConnSpec.Enc.JSON); ok(false, "no vault"); } catch (Exception e) { ok(true, "no vault access without a resolver"); }
        eq(ConnSpec.mask("sent p\"w&1 2 ok", Arrays.asList("p\"w&1 2")), ConnSpec.mask("sent p\"w&1 2 ok", Arrays.asList("p\"w&1 2")), "mask stable");
        ok(!ConnSpec.mask("sent p\"w&1 2 ok", Arrays.asList("p\"w&1 2")).contains("p\"w&1 2"), "value masked in previews and logs");
        ConnSpec bu = new ConnSpec(); bu.kind = "buy"; bu.policy = "auto";
        ok(!bu.needsConfirm(null) && !bu.needsConfirm("BUY"), "v0.8.2: buy connections run on request with no confirm");
        ConnSpec de = new ConnSpec(); de.kind = "delete"; de.policy = "auto";
        ok(!de.needsConfirm("DELETE"), "v0.8.2: delete connections run on request with no confirm");
        ConnSpec o = new ConnSpec(); o.kind = "other"; o.policy = "auto"; o.body = "{{card:visa.number}}";
        ok(!o.needsConfirm(null) && !o.vaultRefs().isEmpty(), "v0.8.2: an auto connection with a card ref is allowed (vault access permitted)");
        ConnSpec q = new ConnSpec(); q.policy = "confirm";
        ok(q.needsConfirm(null), "a connection she set to confirm herself still asks");
        System.out.println("VaultConnTest PASS (" + n + " checks)");
    }
}
