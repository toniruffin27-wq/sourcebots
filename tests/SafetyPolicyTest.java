package com.sourcebots.app;
import java.nio.file.*;
/** v0.8.18: every declined FeatureList item is a real refusal in this build. */
public class SafetyPolicyTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String f(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }
    public static void main(String[] x) throws Exception {
        eq(SafetyPolicy.autoGrantAllowed(), false, "never auto-grant permissions");
        eq(SafetyPolicy.canReadPasswordFields(), false, "never read password fields");
        eq(SafetyPolicy.canOcrThroughHelperOrHands(), false, "no OCR via Helper/Hands");
        eq(SafetyPolicy.canStoreCvc("cvc"), false, "never store CVC");
        eq(SafetyPolicy.isCvcField("CVV"), true, "cvv is a cvc field");
        eq(SafetyPolicy.canAnswer2fa(), false, "never answer 2FA");
        eq(SafetyPolicy.canAutoInstall(), false, "never auto-install");
        eq(SafetyPolicy.canPayWithoutRule(), false, "no pay without a rule");
        eq(SafetyPolicy.canMakeUpRundown(), false, "no made-up rundown");
        eq(SafetyPolicy.canBuildOnTablet(), false, "no on-tablet builds");
        eq(SafetyPolicy.canWakeWordFromSleep(), false, "no sleep wake-word");
        eq(SafetyPolicy.canBeDeviceOwner(), false, "not a device owner");
        eq(SafetyPolicy.canUseRoot(), false, "no root");
        eq(SafetyPolicy.canReadSmsOrCallLog(), false, "no SMS/call-log research");
        eq(SafetyPolicy.canTrackBackgroundLocation(), false, "no background location");
        eq(SafetyPolicy.canWriteSecureSettings(), false, "no WRITE_SECURE_SETTINGS");
        eq(SafetyPolicy.canManageTeamAccounts(), false, "one person on this tablet");
        eq(SafetyPolicy.canBypassLock(false), false, "ordinary callers cannot skip the lock");
        eq(SafetyPolicy.canBypassLock(true), true, "only a verified sister app may hand work in");
        eq(SafetyPolicy.scheduleMayRunAlone("EMAIL"), true, "email may run from a schedule");
        eq(SafetyPolicy.scheduleMayRunAlone("POST"), true, "post may run from a schedule");
        eq(SafetyPolicy.scheduleMayRunAlone("DO"), true, "do may run from a schedule");
        eq(SafetyPolicy.scheduleNeedsTap("BUY"), true, "buy waits for a tap");
        eq(SafetyPolicy.scheduleNeedsTap("DELETE"), true, "delete waits for a tap");
        eq(SafetyPolicy.scheduleNeedsTap("HANDS"), true, "hands waits for a tap");
        eq(SafetyPolicy.scheduleNeedsTap("APP_INSTALL"), true, "install waits for a tap");
        eq(SafetyPolicy.refuseHandsBank("com.paypal.android.p2pmobile") != null, true, "Hands refuses PayPal");
        eq(SafetyPolicy.refuseHandsBank("com.android.chrome"), null, "Hands may use Chrome if allowed");
        eq(SafetyPolicy.passwordManagerPackage("com.bitwarden.app"), true, "bitwarden is a password app");
        eq(SafetyPolicy.refuseNotice("com.lastpass.lpandroid", "Login", "hello") != null, true, "password manager notices refused");
        eq(SafetyPolicy.refuseNotice("com.android.chrome", "Code", "Your verification code is 441122") != null, true, "OTP notice refused");
        eq(SafetyPolicy.refuseNotice("com.whatsapp", "Ana", "See you at 5") == null, true, "ordinary notice allowed");
        eq(SafetyPolicy.forbiddenPermission("android.permission.READ_SMS"), true, "READ_SMS forbidden");
        eq(SafetyPolicy.forbiddenPermission("android.permission.ACCESS_BACKGROUND_LOCATION"), true, "bg location forbidden");
        eq(SafetyPolicy.forbiddenPermission("android.permission.INTERNET"), false, "INTERNET is allowed");
        String mf = f("app/src/main/AndroidManifest.xml");
        for (String line : mf.split("\n")) ok(!SafetyPolicy.manifestLineForbidden(line), "manifest must not request " + line.trim());
        ok(!mf.contains("READ_SMS") && !mf.contains("READ_CALL_LOG") && !mf.contains("ACCESS_BACKGROUND_LOCATION"), "manifest has none of the declined research permissions");
        ok(!mf.contains("WRITE_SECURE_SETTINGS") && !mf.contains("BIND_DEVICE_ADMIN"), "manifest is not a device owner");
        ok(mf.contains("BIND_NOTIFICATION_LISTENER_SERVICE"), "notification listener is declared (OTP still refused in code)");
        ok(HelperLogic.CANT_READ.equals(SafetyPolicy.CANT_READ), "same can't-read words");
        ok(VaultLogic.fields("card").length == 4, "card fields: holder number expiry zip, never CVC");
        for (String k : VaultLogic.fields("card")) ok(!SafetyPolicy.isCvcField(k), "vault card field is not CVC: " + k);
        System.out.println("SafetyPolicyTest PASS (" + n + " checks)");
    }
}
