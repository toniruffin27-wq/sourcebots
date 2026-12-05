package com.sourcebots.app;
import java.util.Map;
public class ConnSpecTest {
    static void eq(Object a, Object b, String n) { if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(n + ": got " + a + " want " + b); }
    public static void main(String[] a) throws Exception {
        Map<String,String> m = ConnSpec.kv("to=a@b.com; subject=Hi; text=Hello; there");
        eq(m.get("to"), "a@b.com", "to");
        eq(m.get("text"), "Hello; there", "text with semi");
        ConnSpec.Pasted p = ConnSpec.parsePaste("curl -X POST https://example.com/api -H 'Authorization: Bearer tok_abc123' -H 'Content-Type: application/json' -d '{\"text\":\"hi\"}'");
        eq(p.conn.method, "POST", "method");
        eq(p.conn.url, "https://example.com/api", "url");
        if (!p.conn.headers.contains("{{secret:")) throw new AssertionError("bearer not extracted: " + p.conn.headers);
        if (p.secrets.isEmpty()) throw new AssertionError("no secret");
        ConnSpec g = ConnSpec.template(0);
        eq(g.kind, "email", "gmail kind");
        eq(g.type, "smtp", "gmail smtp");
        eq(g.host, "smtp.gmail.com", "host");
        eq(g.secret, "GMAIL_APP_PASSWORD", "secret name");
        System.out.println("connspec PASS");
    }
}
