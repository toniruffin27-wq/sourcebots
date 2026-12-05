package com.sourcebots.app;
import java.util.*;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/VaultLogic.java tests/VaultLogicTest.java && java -cp /tmp/ut com.sourcebots.app.VaultLogicTest */
public class VaultLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static VaultLogic.Entry login(String name, String user, String pw) { VaultLogic.Entry e = new VaultLogic.Entry(); e.kind = "login"; e.name = name; e.f.put("site", "example.com"); e.f.put("user", user); e.f.put("password", pw); return e; }
    static VaultLogic.Entry card(String name, String num) { VaultLogic.Entry e = new VaultLogic.Entry(); e.kind = "card"; e.name = name; e.f.put("holder", "K Test"); e.f.put("number", num); e.f.put("expiry", "08/29"); e.f.put("zip", "20001"); return e; }
    public static void main(String[] x) {
        eq(VaultLogic.cleanName("  My Netflix! "), "my-netflix", "clean name");
        eq(VaultLogic.cleanName(null), "", "null name");
        ok(VaultLogic.luhn("4111111111111111"), "luhn visa test number");
        ok(!VaultLogic.luhn("4111111111111112"), "luhn bad");
        ok(!VaultLogic.luhn("1234"), "too short");
        ok(VaultLogic.expiryOk("08/29") && VaultLogic.expiryOk("8/2029") && !VaultLogic.expiryOk("13/29") && !VaultLogic.expiryOk("0829"), "expiry");
        List<VaultLogic.Entry> list = new ArrayList<>();
        VaultLogic.Entry a = login("netflix", "kate@example.com", "Sup3r-Secret!");
        eq(VaultLogic.validate(a, list), null, "login ok");
        list.add(a);
        VaultLogic.Entry dup = login("netflix", "x", "y1234");
        ok(VaultLogic.validate(dup, list) != null, "duplicate refused");
        VaultLogic.Entry nopw = login("bank2", "u", "");
        ok(VaultLogic.validate(nopw, list) != null, "login needs password");
        VaultLogic.Entry badName = login("Net Flix", "u", "p12345");
        ok(VaultLogic.validate(badName, list) != null, "name must be clean");
        VaultLogic.Entry c = card("visa", "4111 1111 1111 1111");
        eq(VaultLogic.validate(c, list), null, "card ok");
        list.add(c);
        VaultLogic.Entry badCard = card("visa2", "4111 1111 1111 1112");
        ok(VaultLogic.validate(badCard, list) != null, "bad card refused");
        VaultLogic.Entry cvc = card("visa3", "4111111111111111"); cvc.f.put("cvc", "123");
        ok(VaultLogic.validate(cvc, list) != null, "no CVC field allowed");
        // masks
        eq(VaultLogic.mask("login", "password", "Sup3r-Secret!"), "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022", "password masked");
        eq(VaultLogic.mask("card", "number", "4111 1111 1111 1111"), "\u2022\u2022\u2022\u2022 1111", "last four only");
        eq(VaultLogic.mask("login", "user", "kate@example.com"), "k\u2022\u2022\u2022@example.com", "user masked");
        // brain view: placeholders only
        String fb = VaultLogic.forBrain(list);
        ok(fb.contains("{{login:netflix}}") && fb.contains("{{card:visa}}"), "placeholders listed");
        ok(!fb.contains("Sup3r") && !fb.contains("4111") && !fb.contains("kate@"), "no values to the brain");
        eq(VaultLogic.forBrain(new ArrayList<>()), "", "empty panel says nothing");
        // resolve
        eq(VaultLogic.resolve(list, "login:netflix.password"), "Sup3r-Secret!", "resolve password");
        eq(VaultLogic.resolve(list, "{{card:visa.number}}"), "4111 1111 1111 1111", "resolve number braces");
        eq(VaultLogic.resolve(list, "login:netflix"), null, "field required");
        eq(VaultLogic.resolve(list, "login:nope.password"), null, "unknown entry");
        eq(VaultLogic.resolve(list, "card:visa.cvc"), null, "no cvc");
        eq(VaultLogic.handoverTarget("login:netflix"), "login:netflix", "handover target");
        eq(VaultLogic.handoverTarget("{{card:visa}}"), "card:visa", "handover braces");
        eq(VaultLogic.handoverTarget("Sup3r-Secret!"), null, "handover junk");
        eq(VaultLogic.refsIn("{\"u\":\"{{login:netflix.user}}\",\"p\":\"{{ login:netflix.password }}\",\"t\":\"{{text}}\"}").toString(), "[login:netflix.user, login:netflix.password]", "refs in template");
        // redaction
        List<String[]> pairs = VaultLogic.guardPairs(list);
        eq(pairs.size(), 3, "guarded: user, password, number");
        String r = VaultLogic.redact("my pw is Sup3r-Secret! and card 4111-1111-1111-1111 or 4111111111111111, mail kate@example.com", pairs);
        ok(!r.contains("Sup3r") && !r.contains("4111") && !r.contains("kate@example.com"), "redacted: " + r);
        ok(r.contains("{{login:netflix.password}}") && r.contains("{{card:visa.number}}") && r.contains("{{login:netflix.user}}"), "placeholders in: " + r);
        eq(VaultLogic.redact("nothing here 20001 08/29", pairs), "nothing here 20001 08/29", "zip and expiry are not hidden");
        eq(VaultLogic.redact(null, pairs), null, "null text");
        eq(VaultLogic.redact("a 94111111111111111 b", pairs), "a 94111111111111111 b", "longer digit run is not a match");
        VaultLogic.Entry shortPw = login("tiny", "ab", "abc");
        ok(VaultLogic.guardPairs(Collections.singletonList(shortPw)).isEmpty(), "values under 4 chars not guarded (would hide ordinary words)");
        System.out.println("VaultLogicTest PASS (" + n + " checks)");
    }
}
