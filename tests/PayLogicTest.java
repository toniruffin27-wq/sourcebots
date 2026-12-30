package com.sourcebots.app;
import java.security.SecureRandom;
import java.util.*;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/PayLogic.java tests/PayLogicTest.java && java -cp /tmp/ut com.sourcebots.app.PayLogicTest */
public class PayLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }
    public static void main(String[] x) throws Exception {
        // RFC 7914 / well-known PBKDF2-HMAC-SHA256 vectors
        eq(hex(PayLogic.pbkdf2("password".toCharArray(), "salt".getBytes("UTF-8"), 1, 256)), "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", "pbkdf2 c=1");
        eq(hex(PayLogic.pbkdf2("password".toCharArray(), "salt".getBytes("UTF-8"), 4096, 256)), "c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a", "pbkdf2 c=4096");
        ok(PayLogic.pinProblem("4829") == null && PayLogic.pinProblem("40917263") == null, "good pins");
        ok(PayLogic.pinProblem("123") != null && PayLogic.pinProblem("123456789") != null && PayLogic.pinProblem("12a4") != null, "length and digits");
        ok(PayLogic.pinProblem("1111") != null && PayLogic.pinProblem("1234") != null && PayLogic.pinProblem("4321") != null, "weak pins");
        String h = PayLogic.hashPin("4829", new SecureRandom());
        ok(h.startsWith("pbkdf2-sha256$150000$"), "format");
        ok(!h.contains("4829"), "pin not in the stored text");
        ok(PayLogic.checkPin("4829", h), "right pin");
        ok(!PayLogic.checkPin("4828", h), "wrong pin");
        ok(!PayLogic.checkPin("4829", PayLogic.hashPin("4829", new SecureRandom()).replace("150000", "1")), "too few iterations refused");
        ok(!h.equals(PayLogic.hashPin("4829", new SecureRandom())), "salted: same pin, different hash");
        ok(!PayLogic.checkPin("4829", "garbage") && !PayLogic.checkPin(null, h), "bad input");
        // lockout
        PayLogic.Guard g = new PayLogic.Guard(); long t = 1_000_000_000L;
        for (int i = 1; i <= 4; i++) ok(!PayLogic.onWrong(g, t), "not locked after " + i);
        ok(PayLogic.onWrong(g, t), "5th wrong locks");
        eq(PayLogic.lockedFor(g, t), PayLogic.LOCK_MS, "30 minutes");
        eq(PayLogic.lockedFor(g, t + 29 * 60_000L), 60_000L, "1 minute left");
        eq(PayLogic.lockedFor(g, t + 30 * 60_000L), 0L, "open again");
        PayLogic.Guard g2 = new PayLogic.Guard(); for (int i = 0; i < 5; i++) PayLogic.onWrong(g2, t);
        eq(PayLogic.lockedFor(g2, t - 3_600_000L), PayLogic.LOCK_MS, "clock moved back: full lock again");
        PayLogic.Guard g3 = new PayLogic.Guard(); PayLogic.onWrong(g3, t); PayLogic.onWrong(g3, t); PayLogic.onRight(g3); eq(g3.fails, 0, "right pin resets");
        // money
        eq(PayLogic.cents("$12.50"), 1250L, "cents"); eq(PayLogic.cents("12.5"), 1250L, "one decimal"); eq(PayLogic.cents("7"), 700L, "whole");
        eq(PayLogic.cents("1,200.00"), 120000L, "comma"); eq(PayLogic.cents("-5"), -1L, "negative"); eq(PayLogic.cents("1.234"), -1L, "3 decimals"); eq(PayLogic.cents("abc"), -1L, "junk");
        eq(PayLogic.money(1250), "$12.50", "money"); eq(PayLogic.plain(5), "0.05", "plain");
        // rules
        PayLogic.Rule r = new PayLogic.Rule(); r.merchant = "Gym"; r.amountCents = 3000; r.capCents = 3500; r.every = PayLogic.MONTHLY; r.day = 1; r.hour = 9;
        eq(PayLogic.validate(r), null, "valid rule");
        r.amountCents = 4000; ok(PayLogic.validate(r) != null, "amount over cap refused"); r.amountCents = 3000;
        r.day = 31; ok(PayLogic.validate(r) != null, "monthly day 1..28"); r.day = 1;
        eq(PayLogic.hostOf("https://Pay.Example.com/v1/charge?x={{amount}}"), "https://pay.example.com", "host");
        r.host = "https://pay.example.com";
        // v0.9.0: every payment needs a fresh confirmation of amount, merchant, and source
        ok(PayLogic.check(r, "Gym", "buy", r.host, 3000, false).contains("fresh") || PayLogic.check(r, "Gym", "buy", r.host, 3000, false).contains("Confirm"), "scheduled run stops for fresh confirmation");
        ok(PayLogic.freshConfirmationText(r, "Gym", r.host).contains("$30.00")
                && PayLogic.freshConfirmationText(r, "Gym", r.host).contains("Gym")
                && PayLogic.freshConfirmationText(r, "Gym", r.host).contains(r.host), "confirmation names amount, merchant, source");
        ok(PayLogic.notes(r, "Gym", "buy", r.host).contains("not PIN-confirmed"), "unconfirmed is still noted");
        r.confirmed = true;
        ok(PayLogic.check(r, "Gym", "buy", r.host, 3000, false) != null, "approved rule still cannot auto-pay");
        eq(PayLogic.notes(r, "Gym", "buy", r.host), "", "nothing to note");
        eq(PayLogic.check(r, "Gym", "buy", r.host, 3000, true), null, "fresh PIN confirmation allows the run");
        eq(PayLogic.check(r, "gym", "buy", r.host, 3500, true), null, "case-insensitive merchant and at cap is fine");
        ok(PayLogic.check(r, "Shop", "buy", r.host, 3000, true).contains("merchant"), "wrong merchant refused even with tap");
        ok(PayLogic.check(r, "Gym", "buy", "https://other.example", 3000, true).contains("address"), "changed source refused even with tap");
        ok(PayLogic.notes(r, "Gym", "buy", "https://other.example").contains("address changed"), "changed address noted");
        ok(PayLogic.check(r, "Gym", "other", r.host, 3000, true).contains("Buy"), "non-Buy connection refused");
        r.status = PayLogic.WAITING; ok(PayLogic.check(r, "Gym", "buy", r.host, 3000, false) != null, "waiting rule still waits without a fresh tap");
        eq(PayLogic.check(r, "Gym", "buy", r.host, 3000, true), null, "her tap can run a waiting rule");
        r.status = PayLogic.PAUSED; ok(PayLogic.check(r, "Gym", "buy", r.host, 3000, false).contains("paused"), "a rule she paused herself stays paused");
        ok(PayLogic.check(r, "Gym", "buy", r.host, 3000, true).contains("paused"), "paused stays paused even with a tap"); r.status = PayLogic.ACTIVE;
        ok(PayLogic.check(r, "Gym", "buy", r.host, 4000, true).contains("cap"), "over-cap run refused");
        ok(PayLogic.check(r, "Gym", "buy", r.host, 0, false) != null, "zero is not an amount");
        ok(PayLogic.check(null, "Gym", "buy", r.host, 1, false) != null, "no rule, no payment");
        // verification detection
        for (String s : new String[]{"Enter the one-time code we sent", "requires_action", "authentication_required", "3D Secure check", "Two-factor authentication needed", "OTP sent to your phone", "status: challenge", "Verify it's you", "SCA required", "MFA"})
            ok(PayLogic.needsVerification(s), "verify: " + s);
        for (String s : new String[]{"OK 200: {\"status\":\"paid\"}", "Payment complete", "receipt sent to you", "scale order", null})
            ok(!PayLogic.needsVerification(s), "not verify: " + s);
        // next run times (New York, DST)
        TimeZone ny = TimeZone.getTimeZone("America/New_York");
        Calendar c = Calendar.getInstance(ny); c.clear(); c.set(2026, Calendar.DECEMBER, 5, 16, 0);
        long now = c.getTimeInMillis();
        Calendar o = Calendar.getInstance(ny); o.setTimeInMillis(PayLogic.next(r, now, ny));
        eq(o.get(Calendar.YEAR) + "-" + (o.get(Calendar.MONTH) + 1) + "-" + o.get(Calendar.DAY_OF_MONTH) + " " + o.get(Calendar.HOUR_OF_DAY), "2027-1-1 9", "monthly next");
        PayLogic.Rule w = new PayLogic.Rule(); w.every = PayLogic.WEEKLY; w.day = Calendar.SATURDAY; w.hour = 17; w.minute = 30;
        o.setTimeInMillis(PayLogic.next(w, now, ny));
        eq(o.get(Calendar.DAY_OF_MONTH) + " " + o.get(Calendar.HOUR_OF_DAY) + ":" + o.get(Calendar.MINUTE), "5 17:30", "weekly later today");
        w.hour = 9; o.setTimeInMillis(PayLogic.next(w, now, ny));
        eq(o.get(Calendar.DAY_OF_MONTH) + " " + o.get(Calendar.HOUR_OF_DAY), "12 9", "weekly next week");
        Calendar m = Calendar.getInstance(ny); m.clear(); m.set(2027, Calendar.MARCH, 1, 12, 0);
        PayLogic.Rule d = new PayLogic.Rule(); d.every = PayLogic.WEEKLY; d.day = Calendar.SUNDAY; d.hour = 9;
        o.setTimeInMillis(PayLogic.next(d, m.getTimeInMillis(), ny));
        eq(o.get(Calendar.DAY_OF_MONTH) + " " + o.get(Calendar.HOUR_OF_DAY), "7 9", "weekly across a week");
        o.setTimeInMillis(PayLogic.next(d, o.getTimeInMillis(), ny));
        eq(o.get(Calendar.DAY_OF_MONTH) + " " + o.get(Calendar.HOUR_OF_DAY), "14 9", "9 AM kept across the DST change");
        ok(PayLogic.next(r, PayLogic.next(r, now, ny), ny) > PayLogic.next(r, now, ny), "strictly after");
        ok(PayLogic.DISCLAIMER.startsWith("This is not a certified payment system."), "plain disclaimer");
        ok(PayLogic.describe(r).contains("$30.00 to Gym") && PayLogic.describe(r).contains("cap $35.00"), "describe");
        System.out.println("PayLogicTest PASS (" + n + " checks)");
    }
}
