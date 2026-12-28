package com.sourcebots.app;
import java.nio.file.*;
/** v0.8.18: declined items enforced; former doable items wired into the build. */
public class V0818ExtrasTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String f(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }
    public static void main(String[] x) throws Exception {
        eq(AppVersion.NAME, "0.8.18", "version");
        eq(FeatureList.VERSION, "0.8.18", "feature list version");
        eq(FeatureList.count(FeatureList.DOABLE), 0, "former doable items moved to built");
        ok(FeatureList.count(FeatureList.DECLINED) >= 15, "declined safety list kept");
        ok(FeatureList.headingNote(FeatureList.DECLINED).contains("Enforced in this build"), "declined heading says enforced");
        boolean attach = false, stream = false, widget = false, bio = false, dial = false, weather = false;
        for (FeatureList.Item it : FeatureList.ALL) {
            if (!FeatureList.BUILT.equals(it.status)) continue;
            String blob = (it.name + " " + it.note + " " + it.api).toLowerCase();
            if (blob.contains("attach") && blob.contains("open_document")) attach = true;
            if (blob.contains("streaming") && blob.contains("typed")) stream = true;
            if (blob.contains("appwidgetprovider")) widget = true;
            if (blob.contains("biometricprompt")) bio = true;
            if (blob.contains("action_dial")) dial = true;
            if (blob.contains("wttr.in") || blob.contains("weather")) weather = true;
        }
        ok(attach && stream && widget && bio && dial && weather, "doable items are built " + attach + stream + widget + bio + dial + weather);
        String mf = f("app/src/main/AndroidManifest.xml");
        ok(mf.contains("SourceBotsWidget"), "widget registered");
        ok(mf.contains("QuickTile"), "qs tile registered");
        ok(mf.contains("NoticeListener"), "notification listener registered");
        ok(mf.contains("android.intent.action.ASSIST"), "assistant intent");
        ok(mf.contains("USE_BIOMETRIC"), "biometric permission");
        ok(mf.contains("android.permission.CAMERA"), "camera permission");
        ok(!mf.contains("READ_SMS") && !mf.contains("ACCESS_BACKGROUND_LOCATION"), "declined permissions stay out");
        String main = f("app/src/main/java/com/sourcebots/app/MainActivity.java");
        ok(main.contains("REQ_ATTACH") && main.contains("pickAttach"), "chat attach wired");
        ok(main.contains("Brain.ask(prefs, bot, snapshot, records, connections, piece"), "typed chat streams");
        ok(main.contains("tryBiometric") && main.contains("notifyTask"), "biometric and task notify");
        ok(main.contains("ACTION_DIAL") && main.contains("extraWeather"), "dial and weather");
        String lock = f("app/src/main/java/com/sourcebots/app/AppLock.java");
        ok(lock.contains("BiometricPrompt") && lock.contains("Use fingerprint or face"), "lock pad has biometric beside the code");
        String hands = f("app/src/main/java/com/sourcebots/app/HandsLogic.java");
        ok(hands.contains("banking, payment or wallet"), "Hands refuses money apps");
        String run = f("tests/run.sh");
        ok(run.contains("SafetyPolicyTest") && run.contains("ExtrasLogicTest") && run.contains("V0818ExtrasTest"), "new tests in the runner");
        System.out.println("V0818ExtrasTest PASS (" + n + " checks)");
    }
}
