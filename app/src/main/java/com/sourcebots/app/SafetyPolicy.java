package com.sourcebots.app;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * v0.8.18: every FeatureList declined item, as enforceable rules (pure Java, unit-tested).
 * These stay off: Android forbids them, or they would cross a safety line. The build refuses them.
 */
final class SafetyPolicy {
    private SafetyPolicy() {}

    static final String CANT_READ = HelperLogic.CANT_READ;
    static final String CVC_NEVER = "The card security code is never stored.";
    static final String OTP_NEVER = "A 2FA or one-time-code step waits for you. SourceBots never answers it.";
    static final String LOCK_STAYS = "The lock code, Lock now and the lock flow stay as they are. The Helper bubble hides while the lock is showing.";

    /** Dangerous / privileged permissions this app must never request. */
    static final String[] FORBIDDEN_PERMISSIONS = {
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.READ_CALL_LOG",
            "android.permission.PROCESS_OUTGOING_CALLS",
            "android.permission.CALL_PHONE",
            "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.WRITE_SECURE_SETTINGS",
            "android.permission.WRITE_SETTINGS",
            "android.permission.BIND_DEVICE_ADMIN",
            "android.permission.MANAGE_DEVICE_POLICY_MANAGED_PROFILE",
            "android.permission.QUERY_ALL_PACKAGES"
    };

    static final String[] TAP_GATE_SCHEDULE = {
            "BUY", "DELETE", "HANDS", "TERMUX", "APP_BUILD", "APP_INSTALL", "APP_CREATE", "APP_CHANGE",
            "APP_REVERT", "PLAY_UPLOAD", "CLIP", "HANDOVER"
    };

    static final String[] PASSWORD_MANAGER_PACKAGES = {
            "com.google.android.apps.authenticator2", "com.lastpass.lpandroid", "com.onepassword.android",
            "com.dashlane", "com.bitwarden.app", "com.x8bit.bitwarden", "com.samsung.android.samsungpass",
            "com.samsung.android.authfw", "com.kunzisoft.keepass.free", "org.keepassdroid",
            "com.microsoft.authenticator", "com.authy.authy", "com.azure.authenticator"
    };

    private static final Pattern OTP = Pattern.compile(
            "(?i)\\b(one[- ]time (pass)?code|verification code|security code|auth(entication)? code|2fa|otp|passcode)\\b");
    private static final Pattern CVC = Pattern.compile("(?i)^\\s*(cvc|cvv|cvv2|cid|security code)\\s*$");

    static boolean forbiddenPermission(String name) {
        if (name == null) return false;
        String n = name.trim();
        for (String f : FORBIDDEN_PERMISSIONS) if (f.equals(n)) return true;
        return false;
    }

    static boolean manifestLineForbidden(String line) {
        if (line == null) return false;
        String t = line.trim();
        if (!t.contains("uses-permission") && !t.contains("permission android:name")) return false;
        for (String f : FORBIDDEN_PERMISSIONS) if (t.contains(f)) return true;
        return false;
    }

    static boolean autoGrantAllowed() { return false; }

    static boolean canReadPasswordFields() { return false; }

    static boolean canOcrThroughHelperOrHands() { return false; }

    static boolean canStoreCvc(String field) { return false; }

    static boolean isCvcField(String field) { return field != null && CVC.matcher(field).find(); }

    static boolean canAnswer2fa() { return false; }

    static boolean canAutoInstall() { return false; }

    static boolean canPayWithoutRule() { return false; }

    static boolean canMakeUpRundown() { return false; }

    static boolean canBuildOnTablet() { return false; }

    static boolean canWakeWordFromSleep() { return false; }

    static boolean canBeDeviceOwner() { return false; }

    static boolean canUseRoot() { return false; }

    static boolean canReadSmsOrCallLog() { return false; }

    static boolean canTrackBackgroundLocation() { return false; }

    static boolean canWriteSecureSettings() { return false; }

    static boolean canManageTeamAccounts() { return false; }

    static boolean canBypassLock(boolean sisterAppVerified) { return sisterAppVerified; }

    static boolean scheduleMayRunAlone(String actionType) {
        return SchedLogic.isAuto(actionType);
    }

    static boolean scheduleNeedsTap(String actionType) {
        if (actionType == null) return true;
        String t = actionType.trim().toUpperCase(Locale.US).replace(' ', '_');
        for (String g : TAP_GATE_SCHEDULE) if (g.equals(t)) return true;
        return !scheduleMayRunAlone(t);
    }

    static boolean passwordManagerPackage(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.US);
        for (String b : PASSWORD_MANAGER_PACKAGES) if (p.equals(b) || p.startsWith(b + ".")) return true;
        return p.contains("authenticator") || p.contains("keepass") || p.contains("lastpass")
                || p.contains("1password") || p.contains("bitwarden") || p.contains("dashlane")
                || (p.contains("samsung") && p.contains("pass"));
    }

    static boolean otpOrSecretNotice(String title, String text) {
        String blob = ((title == null ? "" : title) + "\n" + (text == null ? "" : text));
        if (OTP.matcher(blob).find()) return true;
        if (HelperLogic.blockedScreen(blob)) return true;
        return false;
    }

    static String refuseNotice(String pkg, String title, String text) {
        if (passwordManagerPackage(pkg)) return "password manager";
        if (HelperLogic.blockedPackage(pkg)) return "banking, payment or wallet app";
        if (otpOrSecretNotice(title, text)) return "one-time code or secret";
        return null;
    }

    static String refuseHandsBank(String pkg) {
        if (HelperLogic.blockedPackage(pkg)) return "Hands doesn't tap banking, payment or wallet apps.";
        return null;
    }
}
