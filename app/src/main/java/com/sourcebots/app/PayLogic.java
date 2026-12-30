package com.sourcebots.app;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;
import java.util.regex.Pattern;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * v0.7.7: rules for recurring payments. Pure Java so it can be unit-tested.
 * v0.9.0: every payment needs a fresh confirmation of amount, merchant, and source (connection host), even when a rule was approved before.
 * The payment PIN is kept only as a salted PBKDF2 hash. Five wrong PINs lock payments for 30 minutes.
 * A scheduled rule stops and waits for the operator's tap; no rule pays by itself. A verification step also waits for her.
 */
final class PayLogic {
    private PayLogic() {}

    static final String DISCLAIMER = "This is not a certified payment system. SourceBots is not a bank, a card company or a payment processor, "
            + "and it is not PCI-certified. It only sends the request your merchant connection describes, at the times you set, for the amount you set, "
            + "never over the cap. Check your bank or card statement yourself.";
    static final int ITERATIONS = 150_000, KEY_BITS = 256, SALT_BYTES = 16, MAX_FAILS = 5;
    static final long LOCK_MS = 30 * 60_000L;
    static final String WEEKLY = "weekly", MONTHLY = "monthly";
    static final String ACTIVE = "active", WAITING = "waiting", PAUSED = "paused";

    // ------------------------------------------------------------------ PIN

    static byte[] pbkdf2(char[] pin, byte[] salt, int iterations, int bits) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(pin, salt, iterations, bits);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    /** null when the PIN can be used, else why not. */
    static String pinProblem(String pin) {
        if (pin == null || !pin.matches("\\d{4,8}")) return "The payment PIN must be 4 to 8 digits.";
        if (pin.chars().distinct().count() == 1) return "Use a PIN that isn't one digit repeated.";
        if ("0123456789".contains(pin) || "9876543210".contains(pin)) return "Use a PIN that isn't a simple run of digits.";
        return null;
    }

    /** "pbkdf2-sha256$iterations$salt$hash" (Base64). */
    static String hashPin(String pin, SecureRandom rnd) throws Exception {
        byte[] salt = new byte[SALT_BYTES];
        rnd.nextBytes(salt);
        return encode(pin, salt, ITERATIONS);
    }

    static String encode(String pin, byte[] salt, int iterations) throws Exception {
        byte[] h = pbkdf2(pin.toCharArray(), salt, iterations, KEY_BITS);
        return "pbkdf2-sha256$" + iterations + "$" + Base64.getEncoder().encodeToString(salt) + "$" + Base64.getEncoder().encodeToString(h);
    }

    static boolean checkPin(String pin, String stored) {
        if (pin == null || stored == null) return false;
        try {
            String[] p = stored.split("\\$");
            if (p.length != 4 || !"pbkdf2-sha256".equals(p[0])) return false;
            int it = Integer.parseInt(p[1]);
            if (it < 10_000) return false;
            byte[] salt = Base64.getDecoder().decode(p[2]), want = Base64.getDecoder().decode(p[3]);
            byte[] got = pbkdf2(pin.toCharArray(), salt, it, want.length * 8);
            return MessageDigest.isEqual(got, want);
        } catch (Exception e) { return false; }
    }

    /** Wrong-PIN counter. Persisted by the app. */
    static final class Guard { int fails; long lockedUntil, lockedAt; }

    /** Milliseconds still locked (0 when open). If the clock was moved back past the lock, it locks for a full 30 minutes again. */
    static long lockedFor(Guard g, long now) {
        if (g.lockedUntil <= 0) return 0;
        if (now < g.lockedAt) { g.lockedAt = now; g.lockedUntil = now + LOCK_MS; return LOCK_MS; }
        return Math.max(0, g.lockedUntil - now);
    }

    /** Records a wrong PIN. Returns true when this one locked it. */
    static boolean onWrong(Guard g, long now) {
        g.fails++;
        if (g.fails >= MAX_FAILS) { g.fails = 0; g.lockedAt = now; g.lockedUntil = now + LOCK_MS; return true; }
        return false;
    }

    static void onRight(Guard g) { g.fails = 0; g.lockedUntil = 0; g.lockedAt = 0; }

    // ------------------------------------------------------------------ rules

    static final class Rule {
        String id = "", merchant = "", host = "", note = "", every = MONTHLY, currency = "USD", status = ACTIVE, waiting = "";
        long amountCents, capCents, next, confirmedAt;
        int day = 1, hour = 9, minute = 0;   // weekly: 1 = Sunday .. 7 = Saturday; monthly: 1..28
        boolean confirmed;
    }

    /** "$12.50", "12.5", "12" -> cents; -1 when it isn't a plain amount. */
    static long cents(String s) {
        if (s == null) return -1;
        String t = s.trim().replace("$", "").replace(",", "");
        if (!t.matches("\\d{1,7}(\\.\\d{1,2})?")) return -1;
        String[] p = t.split("\\.");
        long c = Long.parseLong(p[0]) * 100;
        if (p.length > 1) c += Long.parseLong(p[1].length() == 1 ? p[1] + "0" : p[1]);
        return c;
    }

    static String money(long c) { return String.format(Locale.US, "$%d.%02d", c / 100, Math.abs(c % 100)); }

    static String plain(long c) { return String.format(Locale.US, "%d.%02d", c / 100, Math.abs(c % 100)); }

    /** null when the rule can be confirmed, else a plain reason. */
    static String validate(Rule r) {
        if (r.merchant == null || r.merchant.trim().isEmpty()) return "Pick the merchant connection.";
        if (r.amountCents <= 0) return "Enter the amount, like 12.50.";
        if (r.capCents <= 0) return "Enter the cap, like 15.00.";
        if (r.amountCents > r.capCents) return "The amount is over the cap.";
        if (!WEEKLY.equals(r.every) && !MONTHLY.equals(r.every)) return "Pick weekly or monthly.";
        if (WEEKLY.equals(r.every) && (r.day < 1 || r.day > 7)) return "Pick a day of the week.";
        if (MONTHLY.equals(r.every) && (r.day < 1 || r.day > 28)) return "Pick a day from 1 to 28.";
        if (r.hour < 0 || r.hour > 23 || r.minute < 0 || r.minute > 59) return "Pick a time.";
        return null;
    }

    /** The merchant's address as written in the connection, up to the first slash after the scheme. */
    static String hostOf(String url) {
        if (url == null) return "";
        String u = url.trim().toLowerCase(Locale.US);
        int s = u.indexOf("://");
        if (s < 0) return u;
        int e = u.indexOf('/', s + 3);
        return e < 0 ? u : u.substring(0, e);
    }

    /** Plain confirmation text shown before the payment PIN is asked. Always names amount, merchant, and source. */
    static String freshConfirmationText(Rule r, String merchant, String sourceHost) {
        long amount = r == null ? 0 : r.amountCents;
        return "Confirm this payment before it runs:\nAmount: " + money(amount)
                + "\nMerchant: " + (merchant == null ? "" : merchant)
                + "\nSource: " + (sourceHost == null || sourceHost.isEmpty() ? "unknown" : sourceHost)
                + "\nRule: " + (r == null ? "" : describe(r));
    }

    /** null when this confirmed run may go ahead; otherwise why it stops and waits for her tap. byTap: she entered the payment PIN after seeing the fresh confirmation. */
    static String check(Rule r, String merchant, String kind, String host, long amountCents, boolean byTap) {
        if (r == null) return "There is no payment rule for this.";
        if (PAUSED.equals(r.status)) return "This rule is paused.";
        if (amountCents <= 0) return "The amount isn't valid.";
        if (r.capCents > 0 && amountCents > r.capCents) return "The amount is over the rule's cap.";
        if (!byTap) return freshConfirmationText(r, merchant, host) + "\n\nA scheduled payment never runs by itself. Tap Pay now and enter the payment PIN.";
        if (merchant == null || merchant.trim().isEmpty() || !merchant.equalsIgnoreCase(r.merchant))
            return "The merchant no longer matches this rule. Review the rule before paying.";
        if (host == null || host.trim().isEmpty() || !host.equalsIgnoreCase(r.host))
            return "The connection address changed. Review and confirm a new rule before paying.";
        if (kind != null && !"buy".equals(kind)) return "This connection is not a Buy connection.";
        return null;
    }

    /** v0.8.2: things that used to stop a payment and are now only noted in the activity log. Empty when nothing changed. */
    static String notes(Rule r, String merchant, String kind, String host) {
        if (r == null) return "";
        StringBuilder b = new StringBuilder();
        if (!r.confirmed) b.append("rule not PIN-confirmed; ");
        if (merchant == null || !merchant.equalsIgnoreCase(r.merchant)) b.append("different merchant; ");
        if (!"buy".equals(kind)) b.append("not a Buy connection; ");
        if (host == null || !host.equals(r.host)) b.append("connection address changed; ");
        return b.toString().trim();
    }

    private static final Pattern VERIFY = Pattern.compile("(?i)(\\botp\\b|one[- ]?time (pass)?code|one[- ]?time password|\\b2fa\\b|two[- ]?factor|multi[- ]?factor|\\bmfa\\b|verification code|verify (it'?s )?you|confirm (it'?s )?you|"
            + "3-?d ?secure|\\b3ds2?\\b|authentication[_ ]required|requires[_ ]action|requires[_ ]authentication|\\bchallenge\\b|\\bsca\\b|strong customer authentication|step[- ]?up|security code sent|enter the code|passcode)");

    /** True when the merchant's answer asks for a verification step (2FA, a one-time code, 3-D Secure). Always stops for her tap. */
    static boolean needsVerification(String text) { return text != null && VERIFY.matcher(text).find(); }

    /** Next run strictly after 'after', in the given time zone. */
    static long next(Rule r, long after, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz, Locale.US);
        c.setTimeInMillis(after);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        c.set(Calendar.HOUR_OF_DAY, r.hour); c.set(Calendar.MINUTE, r.minute);
        if (WEEKLY.equals(r.every)) {
            int diff = (r.day - c.get(Calendar.DAY_OF_WEEK) + 7) % 7;
            c.add(Calendar.DAY_OF_MONTH, diff);
            c.set(Calendar.HOUR_OF_DAY, r.hour); c.set(Calendar.MINUTE, r.minute);
            if (c.getTimeInMillis() <= after) { c.add(Calendar.DAY_OF_MONTH, 7); c.set(Calendar.HOUR_OF_DAY, r.hour); c.set(Calendar.MINUTE, r.minute); }
        } else {
            c.set(Calendar.DAY_OF_MONTH, r.day);
            c.set(Calendar.HOUR_OF_DAY, r.hour); c.set(Calendar.MINUTE, r.minute);
            if (c.getTimeInMillis() <= after) { c.add(Calendar.MONTH, 1); c.set(Calendar.DAY_OF_MONTH, r.day); c.set(Calendar.HOUR_OF_DAY, r.hour); c.set(Calendar.MINUTE, r.minute); }
        }
        return c.getTimeInMillis();
    }

    static String describe(Rule r) {
        String[] days = {"", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
        String when = WEEKLY.equals(r.every) ? "every " + days[Math.max(1, Math.min(7, r.day))] : "on day " + r.day + " of every month";
        return money(r.amountCents) + " to " + r.merchant + " " + when + String.format(Locale.US, " at %02d:%02d", r.hour, r.minute)
                + " (cap " + money(r.capCents) + ")" + (r.note.isEmpty() ? "" : " \u00b7 " + r.note);
    }
}
