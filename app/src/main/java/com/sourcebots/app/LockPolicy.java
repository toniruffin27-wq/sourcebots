package com.sourcebots.app;

import java.security.SecureRandom;

/**
 * v0.9.0 app-lock rules. Pure Java, persisted by AppLock in SharedPreferences (never reset by process restart).
 * New codes use salted PBKDF2-HMAC-SHA256. Lockout grows: 30 s, 60 s, 2 min ... capped at 30 min.
 */
public final class LockPolicy {
    private LockPolicy() {}

    public static final int MAX_FAILS = 5;
    public static final long BASE_LOCK_MS = 30_000L;
    public static final long MAX_LOCK_MS = 30 * 60_000L;

    public static final class State {
        public int fails;
        public int lockouts;
        public long lockedUntil;
        public long lockedAt;
    }

    public static long lockoutMs(int lockouts) {
        if (lockouts <= 0) return 0;
        long ms = BASE_LOCK_MS;
        for (int i = 1; i < lockouts && ms < MAX_LOCK_MS; i++) ms *= 2;
        return Math.min(ms, MAX_LOCK_MS);
    }

    /** Milliseconds still locked; 0 when open. Clock rollback cannot shorten a lockout. */
    public static long lockedFor(State s, long now) {
        if (s == null || s.lockedUntil <= 0) return 0;
        if (s.lockouts <= 0) s.lockouts = 1;
        if (now < s.lockedAt || s.lockedAt <= 0) {
            s.lockedAt = now;
            s.lockedUntil = now + lockoutMs(s.lockouts);
            return s.lockedUntil - now;
        }
        return Math.max(0, s.lockedUntil - now);
    }

    /** Records one wrong code. Returns true when this attempt starts a lockout. */
    public static boolean onWrong(State s, long now) {
        if (s == null) return false;
        s.fails++;
        if (s.fails >= MAX_FAILS) {
            s.fails = 0;
            s.lockouts = Math.max(1, s.lockouts + 1);
            s.lockedAt = now;
            s.lockedUntil = now + lockoutMs(s.lockouts);
            return true;
        }
        return false;
    }

    public static void onRight(State s) {
        if (s == null) return;
        s.fails = 0;
        s.lockouts = 0;
        s.lockedUntil = 0;
        s.lockedAt = 0;
    }

    public static int triesLeft(State s) {
        return s == null ? MAX_FAILS : Math.max(0, MAX_FAILS - s.fails);
    }

    public static String waitText(long ms) {
        long sec = Math.max(1, (ms + 999) / 1000);
        return sec < 60 ? sec + " seconds" : Math.max(1, (sec + 59) / 60) + " min";
    }

    public static boolean validCode(String code) {
        return code != null && code.matches("\\d{4,8}") && code.chars().distinct().count() > 1
                && !"0123456789".contains(code) && !"9876543210".contains(code);
    }

    public static String hashPin(String pin) {
        try { return PayLogic.hashPin(pin, new SecureRandom()); }
        catch (Exception e) { throw new RuntimeException("Could not hash the app lock code", e); }
    }

    public static boolean checkPin(String pin, String stored) { return PayLogic.checkPin(pin, stored); }
}
