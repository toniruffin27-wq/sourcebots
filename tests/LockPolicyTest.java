package com.sourcebots.app;

/** v0.9.0 app lock: PBKDF2 verifier, persisted attempts, exponential lockout, clock rollback guard. */
public class LockPolicyTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }

    public static void main(String[] args) throws Exception {
        eq(LockPolicy.lockoutMs(0), 0L, "no lockout");
        eq(LockPolicy.lockoutMs(1), 30_000L, "first lockout 30 seconds");
        eq(LockPolicy.lockoutMs(2), 60_000L, "second lockout 60 seconds");
        eq(LockPolicy.lockoutMs(3), 120_000L, "third lockout 2 minutes");
        eq(LockPolicy.lockoutMs(20), 30 * 60_000L, "lockout capped at 30 minutes");
        eq(LockPolicy.waitText(30_000L), "30 seconds", "seconds text");
        eq(LockPolicy.waitText(60_000L), "1 min", "minute text");

        long t = 1_800_000_000_000L;
        LockPolicy.State s = new LockPolicy.State();
        for (int i = 1; i <= 4; i++) { ok(!LockPolicy.onWrong(s, t), "not locked at " + i); eq(LockPolicy.triesLeft(s), 5 - i, "tries left " + i); }
        ok(LockPolicy.onWrong(s, t), "fifth wrong locks");
        eq(s.lockouts, 1, "first lockout count");
        eq(s.fails, 0, "fails reset after lockout");
        eq(LockPolicy.lockedFor(s, t), 30_000L, "30 second lock");
        eq(LockPolicy.lockedFor(s, t + 29_000L), 1_000L, "1 second left");
        eq(LockPolicy.lockedFor(s, t + 30_000L), 0L, "open after expiry");
        for (int i = 0; i < 5; i++) LockPolicy.onWrong(s, t + 40_000L);
        eq(s.lockouts, 2, "second lockout count");
        eq(LockPolicy.lockedFor(s, t + 40_000L), 60_000L, "second lockout is 60 seconds");

        LockPolicy.State back = new LockPolicy.State();
        for (int i = 0; i < 5; i++) LockPolicy.onWrong(back, t);
        eq(LockPolicy.lockedFor(back, t - 3_600_000L), 30_000L, "clock moved back restarts a full lockout");
        eq(back.lockedAt, t - 3_600_000L, "clock rollback records new anchor");

        LockPolicy.State r = new LockPolicy.State();
        LockPolicy.onWrong(r, t); LockPolicy.onWrong(r, t);
        LockPolicy.onRight(r);
        eq(r.fails, 0, "right code clears fails");
        eq(r.lockouts, 0, "right code clears lockouts");
        eq(LockPolicy.lockedFor(r, t), 0L, "right code opens lock");

        ok(LockPolicy.validCode("4829"), "valid code");
        ok(!LockPolicy.validCode("1111") && !LockPolicy.validCode("1234") && !LockPolicy.validCode("12a4") && !LockPolicy.validCode("123"), "weak codes refused");
        String h = LockPolicy.hashPin("4829");
        ok(h.startsWith("pbkdf2-sha256$150000$"), "PBKDF2 verifier format");
        ok(!h.contains("4829"), "code not stored in clear");
        ok(LockPolicy.checkPin("4829", h), "right PBKDF2 verifier");
        ok(!LockPolicy.checkPin("4828", h), "wrong PBKDF2 verifier");
        ok(!LockPolicy.hashPin("4829").equals(h), "salted verifier changes");
        System.out.println("LockPolicyTest PASS (" + n + " checks)");
    }
}
