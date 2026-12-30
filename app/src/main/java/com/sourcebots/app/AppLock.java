package com.sourcebots.app;

import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * Full-screen code pad. Out of the box the code is the owner's chosen default; only its salted SHA-256 hash ships here.
 * Settings > Change code replaces it with a new salted hash. 5 wrong tries = 30 s wait (kept across restarts).
 */
final class AppLock extends FrameLayout {
    interface Done { void unlocked(); }

    static final long LOCKOUT_MS = 30_000L;
    /** Default code, stored only as SHA-256(DEFAULT_SALT + code). */
    static final String DEFAULT_SALT = "sb-lock-v1-7f3c9a2e";
    static final String DEFAULT_HASH = "211568db86682e365357babf05acd1263c454b57dc581b55a484de5a3d80857c";
    private final SharedPreferences p;
    private final float dens;
    private final Done done;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final TextView title, dots, status;
    private final LinearLayout pad;
    private final StringBuilder entry = new StringBuilder();
    private String firstPin = null;   // change code: first entry of the new code
    private boolean newCode = false;  // change code: now typing the new code
    private Runnable verifyOverride = null;

    static String hash(String salt, String pin) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest((salt + pin).getBytes("UTF-8"));
            StringBuilder b = new StringBuilder(); for (byte x : h) b.append(String.format("%02x", x)); return b.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    static boolean check(SharedPreferences p, String pin) {
        // v0.9.0: new codes use a PBKDF2 verifier encrypted with Android Keystore. Legacy salted SHA-256 stays readable so existing locks still open.
        if (p.contains("sec:lockVerifier")) {
            String verifier = KeyBox.getSecret(p, "lockVerifier");
            return verifier != null && LockPolicy.checkPin(pin, verifier);
        }
        String salt = p.getString("lockSalt", DEFAULT_SALT), h = p.getString("lockHash", DEFAULT_HASH);
        return MessageDigest.isEqual(hash(salt, pin).getBytes(StandardCharsets.UTF_8), h.getBytes(StandardCharsets.UTF_8));
    }

    static boolean setPin(SharedPreferences p, String pin) {
        try {
            String verifier = LockPolicy.hashPin(pin);
            KeyBox.putSecret(p, "lockVerifier", verifier);
            p.edit().remove("lockSalt").remove("lockHash")
                    .putInt("lockFails", 0).putInt("lockLockouts", 0).putLong("lockUntil", 0).putLong("lockLockedAt", 0).commit();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static LockPolicy.State readGuard(SharedPreferences p) {
        LockPolicy.State s = new LockPolicy.State();
        s.fails = p.getInt("lockFails", 0);
        s.lockouts = p.getInt("lockLockouts", 0);
        s.lockedUntil = p.getLong("lockUntil", 0);
        s.lockedAt = p.getLong("lockLockedAt", 0);
        if (s.lockedUntil > s.lockedAt && s.lockouts <= 0) s.lockouts = 1;
        return s;
    }

    private static void writeGuard(SharedPreferences p, LockPolicy.State s) {
        p.edit().putInt("lockFails", s.fails).putInt("lockLockouts", s.lockouts)
                .putLong("lockUntil", s.lockedUntil).putLong("lockLockedAt", s.lockedAt).commit();
    }

    private LockPolicy.State loadGuard() { return readGuard(p); }

    private void saveGuard(LockPolicy.State s) { writeGuard(p, s); }

    private void clearGuard() {
        LockPolicy.State s = loadGuard();
        LockPolicy.onRight(s);
        saveGuard(s);
    }

    /** Re-authentication before a delete or key read. Returns null on success, otherwise a plain reason. Updates the same persisted lockout as the lock screen. */
    static String verifyForSensitive(SharedPreferences p, String pin) {
        long now = System.currentTimeMillis();
        LockPolicy.State s = readGuard(p);
        long locked = LockPolicy.lockedFor(s, now);
        writeGuard(p, s);
        if (locked > 0) return "Too many wrong codes. Wait " + LockPolicy.waitText(locked) + ".";
        if (check(p, pin)) {
            LockPolicy.onRight(s);
            writeGuard(p, s);
            return null;
        }
        boolean hit = LockPolicy.onWrong(s, now);
        writeGuard(p, s);
        if (hit) return "Wrong code. Too many tries. Wait " + LockPolicy.waitText(LockPolicy.lockoutMs(s.lockouts)) + ".";
        int left = LockPolicy.triesLeft(s);
        return "Wrong code. " + left + (left == 1 ? " try" : " tries") + " left.";
    }

    AppLock(Context ctx, SharedPreferences prefs, float density, Typeface serif, Typeface script, Done done) {
        super(ctx);
        p = prefs; dens = density; this.done = done;
        final boolean day = !"night".equals(prefs.getString("theme", "light"));
        setBackground(new Backdrop(Theme.get(!day), Backdrop.Kind.LOCK, density, null));   // v0.7: Great Source AI's lock background (same on every screen)
        setClickable(true);
        setFocusable(true);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        // v0.8.11 Part 9: SourceSuite vector emblem above the name (VectorDrawable, crisp on the Tab S11)
        android.widget.ImageView emblem = new android.widget.ImageView(ctx);
        emblem.setImageResource(R.drawable.ic_suite_emblem);
        emblem.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        emblem.setElevation(dp(4));
        LinearLayout.LayoutParams emLp = new LinearLayout.LayoutParams(dp(SuiteStyle.EMBLEM_LOCK_DP), dp(SuiteStyle.EMBLEM_LOCK_DP));
        emLp.bottomMargin = dp(4);
        col.addView(emblem, emLp);
        TextView logo = new TextView(ctx);
        logo.setText("SourceBots");
        logo.setTypeface(script);
        logo.setTextSize(48);
        logo.setTextColor(Color.parseColor(day ? "#C69D45" : "#D4AF5A"));
        logo.setShadowLayer(12f, 0, 0, day ? Color.argb(200, 255, 255, 255) : Color.argb(190, 212, 175, 55));
        logo.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        col.addView(logo);
        // v0.6: Great Source AI lock-screen card (framed gradient card, rounded, gold rim, soft shadow). Code logic unchanged.
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.parseColor("#D90E1F19"), Color.parseColor("#E607120E")});
        cardBg.setCornerRadius(dp(24));
        cardBg.setStroke(dp(1), Color.parseColor("#80C9824B"));
        card.setBackground(cardBg);
        card.setElevation(dp(6));
        card.setPadding(dp(20), dp(18), dp(20), dp(18));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.topMargin = dp(14);
        col.addView(card, cardLp);
        LinearLayout outer = col;
        col = card;
        title = new TextView(ctx);
        title.setTextColor(Color.parseColor("#E6CB8A"));
        title.setTextSize(18);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(serif);
        title.setPadding(dp(16), dp(4), dp(16), dp(10));
        title.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        col.addView(title);
        dots = new TextView(ctx);
        dots.setTextColor(Color.parseColor("#D4AF5A"));
        dots.setTextSize(30);
        dots.setGravity(Gravity.CENTER);
        dots.setLetterSpacing(0.4f);
        col.addView(dots, new LinearLayout.LayoutParams(dp(260), dp(48)));
        status = new TextView(ctx);
        status.setTextColor(Color.parseColor("#FF8A8A"));
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(4), 0, dp(10));
        status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
        col.addView(status);
        pad = new LinearLayout(ctx);
        pad.setOrientation(LinearLayout.VERTICAL);
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "C", "0", "<"};
        for (int r = 0; r < 4; r++) {
            LinearLayout row = new LinearLayout(ctx);
            for (int c = 0; c < 3; c++) {
                final String k = keys[r * 3 + c];
                TextView b = new TextView(ctx);
                b.setText("<".equals(k) ? "\u232B" : "C".equals(k) ? "Clear" : k);
                b.setTextSize("C".equals(k) ? 16 : 26);
                b.setTextColor("C".equals(k) || "<".equals(k) ? Color.parseColor("#FAF7F2") : Color.BLACK);
                b.setGravity(Gravity.CENTER);
                GradientDrawable g;
                if ("C".equals(k) || "<".equals(k)) { g = new GradientDrawable(); g.setColor(Color.parseColor("#99000000")); }
                else g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.parseColor("#E0C07A"), Color.parseColor("#D4AF5A"), Color.parseColor("#C69D45")});
                g.setShape(GradientDrawable.OVAL);
                g.setStroke(dp(SuiteStyle.TRIM_THIN_DP), SuiteStyle.GOLD_TRIM[0]);   // v0.8.11: champagne-gold trim
                b.setBackground(g);
                b.setForeground(ctx.getDrawable(R.drawable.ripple_gold));   // v0.8.11: gold ripple on every key
                b.setContentDescription("<".equals(k) ? "Delete last digit" : "C".equals(k) ? "Clear" : k);
                b.setOnClickListener(v -> { v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP); key(k); });   // v0.8.11: one crisp tap per key
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(72), dp(72));
                lp.setMargins(dp(9), dp(7), dp(9), dp(7));
                row.addView(b, lp);
            }
            pad.addView(row);
        }
        col.addView(pad);
        if (canBiometric(ctx)) {
            TextView bio = new TextView(ctx);
            bio.setText("Use fingerprint or face");
            bio.setTextColor(Color.parseColor("#D4AF5A"));
            bio.setTextSize(16);
            bio.setGravity(Gravity.CENTER);
            bio.setPadding(0, dp(12), 0, dp(4));
            bio.setContentDescription("Unlock with fingerprint or face, in addition to your code");
            bio.setOnClickListener(v -> tryBiometric());
            col.addView(bio);
        }
        TextView foot = new TextView(ctx);
        foot.setText("Private \u00B7 on this device");
        foot.setTextColor(Color.parseColor(day ? "#4A3A22" : "#B3E3EEE9"));
        foot.setTextSize(12);
        foot.setLetterSpacing(0.08f);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(16), 0, 0);
        outer.addView(foot);
        col = outer;
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        addView(col, cl);
        reset();
    }

    private int dp(float v) { return (int) (v * dens + 0.5f); }

    static boolean canBiometric(Context ctx) {
        try {
            BiometricManager bm = ctx.getSystemService(BiometricManager.class);
            if (bm == null) return false;
            int r = Build.VERSION.SDK_INT >= 30
                    ? bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                    : bm.canAuthenticate();
            return r == BiometricManager.BIOMETRIC_SUCCESS;
        } catch (Exception e) { return false; }
    }

    /** Fingerprint or face beside the code. Does not replace the code or the lock flow. */
    void tryBiometric() {
        if (newCode || verifyOverride != null) return;
        if (lockedOut()) return;
        try {
            BiometricPrompt prompt = new BiometricPrompt.Builder(getContext())
                    .setTitle("Unlock SourceBots")
                    .setSubtitle("Your code still works. This does not replace it.")
                    .setNegativeButton("Use code", getContext().getMainExecutor(), (d, w) -> {})
                    .build();
            prompt.authenticate(new CancellationSignal(), getContext().getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                    clearGuard();
                    entry.setLength(0); render(); status.setText("");
                    done.unlocked();
                }
                @Override public void onAuthenticationError(int errorCode, CharSequence errString) {
                    if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED || errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) return;
                    status.setText(errString == null ? "Couldn't use fingerprint or face." : errString.toString());
                }
            });
        } catch (Exception e) { status.setText("Couldn't use fingerprint or face."); }
    }

    /** Show the pad fresh (set-up mode if no PIN yet). */
    void reset() {
        entry.setLength(0);
        firstPin = null;
        newCode = false;
        verifyOverride = null;
        title.setText("Enter your code");
        status.setText("");
        render();
        tickLockout();
    }

    private void render() {
        StringBuilder d = new StringBuilder();
        for (int i = 0; i < entry.length(); i++) d.append('\u25CF');
        if (entry.length() == 0) d.append(' ');
        dots.setText(d);
        dots.setContentDescription(entry.length() + (entry.length() == 1 ? " digit entered" : " digits entered"));
    }

    private boolean lockedOut() {
        LockPolicy.State s = loadGuard();
        long left = LockPolicy.lockedFor(s, System.currentTimeMillis());
        saveGuard(s);
        return left > 0;
    }

    private void tickLockout() {
        LockPolicy.State s = loadGuard();
        long left = LockPolicy.lockedFor(s, System.currentTimeMillis());
        saveGuard(s);
        if (left <= 0) {
            setPadEnabled(true);
            return;
        }
        setPadEnabled(false);
        status.setText("Too many wrong tries. Wait " + LockPolicy.waitText(left) + ".");
        ui.postDelayed(() -> {
            LockPolicy.State now = loadGuard();
            if (LockPolicy.lockedFor(now, System.currentTimeMillis()) > 0) tickLockout();
            else { status.setText(""); setPadEnabled(true); announceForAccessibility("You can try again now"); }
        }, 1000);
    }

    private void setPadEnabled(boolean on) {
        for (int r = 0; r < pad.getChildCount(); r++) { ViewGroup row = (ViewGroup) pad.getChildAt(r); for (int c = 0; c < row.getChildCount(); c++) { row.getChildAt(c).setEnabled(on); row.getChildAt(c).setAlpha(on ? 1f : 0.4f); } }
    }

    private void key(String k) {
        if (lockedOut()) return;
        if ("<".equals(k)) { if (entry.length() > 0) entry.setLength(entry.length() - 1); render(); return; }
        if ("C".equals(k)) { entry.setLength(0); render(); return; }
        if (entry.length() >= 8) return;
        entry.append(k);
        render();
        if (newCode) {
            if (entry.length() < 4) return;
            // new code: 4-8 digits, accepted after a short pause
            final int len = entry.length();
            ui.removeCallbacksAndMessages("setup");
            ui.postAtTime(() -> { if (entry.length() == len) setupStep(); }, "setup", android.os.SystemClock.uptimeMillis() + 1200);
            return;
        }
        int want = p.getInt("lockLen", 4);
        if (entry.length() < want) return;
        if (check(p, entry.toString())) {
            clearGuard();
            entry.setLength(0); render(); status.setText("");
            Runnable o = verifyOverride; verifyOverride = null;
            if (o != null) o.run(); else done.unlocked();
        } else wrong();
    }

    private void setupStep() {
        String pin = entry.toString();
        if (firstPin == null) {
            firstPin = pin;
            entry.setLength(0); render();
            title.setText("Enter the new code again to confirm");
            announceForAccessibility("Enter the new code again to confirm");
            return;
        }
        if (firstPin.equals(pin)) {
            if (!setPin(p, pin)) {
                firstPin = null; newCode = false;
                shakeAndClear("Couldn't save the new code securely. The old code still works.");
                return;
            }
            p.edit().putInt("lockLen", pin.length()).apply();
            firstPin = null; newCode = false;
            entry.setLength(0); render();
            announceForAccessibility("Code changed");
            Runnable c = cancelHook; cancelHook = null;
            if (c != null) c.run();
        } else {
            firstPin = null;
            shakeAndClear("The two codes didn't match. Type the new code again.");
            title.setText("Type your new code (4 to 8 digits)");
        }
    }

    private void wrong() {
        LockPolicy.State s = loadGuard();
        boolean locked = LockPolicy.onWrong(s, System.currentTimeMillis());
        saveGuard(s);
        if (locked) {
            shakeAndClear("Wrong code. Too many tries. Wait " + LockPolicy.waitText(LockPolicy.lockoutMs(s.lockouts)) + ".");
            tickLockout();
        } else {
            int left = LockPolicy.triesLeft(s);
            shakeAndClear("Wrong code. " + left + (left == 1 ? " try" : " tries") + " left.");
        }
    }

    private void shakeAndClear(String msg) {
        entry.setLength(0); render();
        status.setText(msg);
        announceForAccessibility(msg);
        ObjectAnimator.ofFloat(dots, "translationX", 0, dp(16), -dp(16), dp(10), -dp(10), dp(4), 0).setDuration(380).start();
    }

    Runnable cancelHook = null;

    /** Settings > Change code: current code first, then the new code twice. The old code stays until the new one is confirmed. */
    void changeCode(final Runnable finished) {
        reset();
        title.setText("Enter your current code");
        cancelHook = finished;
        verifyOverride = () -> { newCode = true; firstPin = null; title.setText("Type your new code (4 to 8 digits)"); announceForAccessibility("Type your new code"); };
    }

    /** Back pressed while changing the code: nothing changes. */
    boolean cancelChange() {
        if (cancelHook == null) return false;
        Runnable c = cancelHook; cancelHook = null; verifyOverride = null; newCode = false; firstPin = null;
        c.run();
        return true;
    }
}
