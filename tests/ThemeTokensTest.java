package com.sourcebots.app;
import java.nio.file.*;
import java.util.stream.Stream;

/** v0.8.13: Unified Bold Color Grade, Apple-style roundness & metallic gold trim, hexagonal icons, ZERO FLAG_SECURE, ZERO UNTESTED, safety filters intact. */
public class ThemeTokensTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String f(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }

    public static void main(String[] x) throws Exception {
        // Version & zero UNTESTED
        eq(AppVersion.NAME, "0.8.14", "AppVersion.NAME");
        eq(AppVersion.CODE, 34, "AppVersion.CODE");
        ok(!AppVersion.LABEL.toUpperCase().contains("UNTESTED") && !AppVersion.HARDWARE.toUpperCase().contains("UNTESTED"), "zero UNTESTED in AppVersion");
        String gradle = f("app/build.gradle");
        ok(gradle.contains("versionCode 34") && gradle.contains("versionName '0.8.14'"), "build.gradle matches AppVersion 0.8.14 / vc34");

        // Apple-style type & roundness + monospace telemetry font
        eq(SuiteStyle.FONT_TEXT, "sans-serif", "body font");
        eq(SuiteStyle.FONT_MEDIUM, "sans-serif-medium", "title/button font");
        eq(SuiteStyle.FONT_LIGHT, "sans-serif-light", "light font");
        eq(SuiteStyle.FONT_MONO, "monospace", "command-deck monospace font");
        ok(SuiteStyle.LS_TITLE < 0 && SuiteStyle.LS_BUTTON > 0, "SF-like tracking");
        ok(SuiteStyle.RADIUS_BUTTON >= 22 && SuiteStyle.RADIUS_PILL <= 24 && SuiteStyle.RADIUS_PILL >= SuiteStyle.RADIUS_BUTTON, "22-24 dp pills");
        ok(SuiteStyle.RADIUS_CARD >= 18 && SuiteStyle.RADIUS_CARD <= 20 && SuiteStyle.RADIUS_PANEL >= 18, "18-20 dp cards/panels");
        eq(SuiteStyle.RADIUS_INPUT, 16f, "16 dp inputs");
        eq(SuiteStyle.BUTTON_HEIGHT, SuiteStyle.RADIUS_BUTTON * 2, "buttons are true pills");

        // Rich metallic gold trim (#E8B949 / #D49B2A)
        eq(SuiteStyle.GOLD_TRIM.length, 4, "4-stop metallic gold trim");
        int[] want = {0xFFE6CB8A, 0xFFD4AF5A, 0xFFC69D45, 0xFFA8813A};
        for (int i = 0; i < 4; i++) eq(Integer.toHexString(SuiteStyle.GOLD_TRIM[i]), Integer.toHexString(want[i]), "gold stop " + i);
        eq(SuiteStyle.GOLD_TRIM_POS.length, 4, "stop positions");
        eq(SuiteStyle.GOLD_TRIM_POS[0], 0f, "first stop");
        eq(SuiteStyle.GOLD_TRIM_POS[3], 1f, "last stop");
        ok(SuiteStyle.TRIM_DP >= 1.25f && SuiteStyle.TRIM_DP <= 1.5f && SuiteStyle.TRIM_THIN_DP >= 1.25f, "1.25-1.5 dp strokes");
        ok((SuiteStyle.TRIM_HIGHLIGHT >>> 24) > 0 && (SuiteStyle.TRIM_HIGHLIGHT >>> 24) < 0xFF, "subtle inner highlight");
        eq(SuiteStyle.innerRadius(20, 1.5f), 18.5f, "inner radius");
        eq(SuiteStyle.innerRadius(1, 3), 0f, "inner radius floor");

        // v0.8.14 unified medium-pastel matte: baby blue top band -> off-white/cream -> soft gold -> light peach deepening to richer peach; NO dark blue
        String main = f("app/src/main/java/com/sourcebots/app/MainActivity.java");
        String ui = f("app/src/main/java/com/sourcebots/app/SourceSuiteUi.java");
        String gt = f("app/src/main/java/com/sourcebots/app/GoldTrim.java");
        String theme = f("app/src/main/java/com/sourcebots/app/Theme.java");
        String styles = f("app/src/main/res/values/styles.xml");
        ok(gt.contains("ANTI_ALIAS_FLAG") && gt.contains("LinearGradient") && gt.contains("SuiteStyle.GOLD_TRIM"), "gold trim is an anti-aliased gradient stroke");
        ok(main.contains("GoldTrim.pressable(dens, SuiteStyle.GOLD_FILL, SuiteStyle.RADIUS_BUTTON"), "gold buttons are 22 dp pills with trim");
        ok(main.contains("SuiteStyle.RADIUS_INPUT, SuiteStyle.TRIM_THIN_DP"), "inputs 16 dp with trim");
        ok(main.contains("SourceSuiteUi.keepAppleFonts(frame)") && main.contains("keepAppleFonts(d.getWindow().getDecorView())"), "Apple-style type on screens and dialogs");
        ok(ui.contains("new GoldTrim(dens, new int[]{Color.TRANSPARENT}, radiusDp"), "frames use the gold trim");
        ok(styles.contains("<item name=\"android:fontFamily\">sans-serif</item>") && styles.contains("<item name=\"android:textAllCaps\">false</item>"), "app theme font + no all-caps");

        String[] classic = {"#B8D9F2", "#D3E7F7", "#F7F3EA", "#EFE1BD", "#F8DFC9", "#F3C4A2", "#E8A882"};
        int last = -1;
        for (String hex : classic) { int at = theme.indexOf("c(\"" + hex + "\")"); ok(at > last, "Theme day sky has classic stop " + hex + " in order"); last = at; }
        ok(theme.contains("skyPos = new float[]{0f, 0.15f, 0.30f, 0.48f, 0.66f, 0.83f, 1f}"), "baby-blue band ends at ~15-16% of the height");
        String[] darkBlue = {"#0D2B6B", "#1B4FBF", "#14398C", "#12337D", "#204A9E", "#0A2052", "#081A42", "#BEE4FA", "#FFC29E"};
        String bgSky = f("app/src/main/res/drawable/bg_sky.xml"), launchBg = f("app/src/main/res/drawable/ic_launcher_bg.xml"), launchFg = f("app/src/main/res/drawable/ic_launcher_fg.xml");
        for (String hex : darkBlue) {
            ok(!theme.toUpperCase().contains(hex), "no dark blue " + hex + " in Theme");
            ok(!bgSky.toUpperCase().contains(hex), "no dark blue " + hex + " in window background");
            ok(!launchBg.toUpperCase().contains(hex), "no dark blue " + hex + " in launcher background");
            ok(!styles.toUpperCase().contains(hex), "no dark blue " + hex + " in styles");
        }
        for (String hex : classic) { ok(bgSky.contains(hex), "window background has classic stop " + hex); ok(launchBg.contains(hex), "launcher background has classic stop " + hex); }
        ok(launchBg.contains("android:offset=\"0.15\""), "launcher baby-blue band ~15%");
        ok(styles.contains("#B8D9F2") && !styles.contains("#7EC8F0"), "status bar is pastel baby blue");
        ok(launchFg.contains("M54,30 L74.8,66 L33.2,66 Z") && launchFg.contains("M54,78 L33.2,42 L74.8,42 Z"), "launcher keeps the classic gold Star Tetrahedron symbol");
        ok(!launchFg.contains("#0D2B6B"), "launcher foreground has no dark blue");
        eq(Integer.toHexString(SuiteStyle.LOCK_PEACH_BOTTOM), "ffe8a882", "lock bottom is the classic richer peach");
        eq(Integer.toHexString(SuiteStyle.lockPeach(false)), "ffe8a882", "day lock peach opaque");
        ok((SuiteStyle.lockPeach(true) >>> 24) == SuiteStyle.LOCK_PEACH_NIGHT_ALPHA && (SuiteStyle.lockPeach(true) & 0xFFFFFF) == 0xE8A882, "night lock peach is a soft glow");

        // v0.8.14 rotating metallic gold sacred geometry in the background layer
        String bdSrc = f("app/src/main/java/com/sourcebots/app/Backdrop.java");
        ok(bdSrc.contains("drawRotatingGeometry") && bdSrc.contains("drawSriYantra") && bdSrc.contains("drawStarTetrahedron"), "background draws Sri Yantra and Star Tetrahedrons");
        ok(bdSrc.contains("float cw = (sec * 6f)") && bdSrc.contains("float ccw = (-sec * 4.5f)"), "geometry rotates clockwise and counterclockwise");
        ok(bdSrc.contains("scheduleSelf(tick") && bdSrc.contains("SystemClock.uptimeMillis()"), "rotation animates continuously");
        ok(bdSrc.contains("0xFFD4AF5A") && bdSrc.contains("0xFFC69D45"), "geometry is matte gold");
        ok(!bdSrc.contains("Sacred.Kind.FLOWER_OF_LIFE") && !bdSrc.contains("Sacred.Kind.SRI_YANTRA"), "static cached geometry replaced by the live rotating layer");

        // launcher icon uses the unified matte gold
        ok(launchFg.contains("#D4AF5A") || launchFg.contains("#C69D45"), "launcher symbol in matte gold");
        ok(f("app/src/main/res/values/colors.xml").contains("#B8D9F2") && f("app/src/main/res/values/colors.xml").contains("#E8A882"), "color tokens use unified stops");

        // Lock screen, hexagonal icons, confirmed delete, runtime panel
        String bd = f("app/src/main/java/com/sourcebots/app/Backdrop.java"), lockSrc = f("app/src/main/java/com/sourcebots/app/AppLock.java");
        ok(bd.contains("SuiteStyle.lockPeach(t.night)") && bd.contains("kind == Kind.LOCK"), "lock backdrop draws the peach finish");
        ok(lockSrc.contains("R.drawable.ic_suite_emblem") && lockSrc.contains("KEYBOARD_TAP") && lockSrc.contains("ripple_gold"), "lock: vector emblem, one haptic + gold ripple per key");
        ok(main.contains("R.drawable.ic_suite_emblem"), "empty state shows the vector emblem");
        ok(!main.contains("v -> { haptic(v); startCall(); }") && main.contains("v -> startCall()"), "call button: exactly one haptic");
        ok(main.contains("LockSession.manualLock();") && main.contains("R.drawable.ic_lock"), "Lock now wired");
        ok(main.contains("rt.deleteBot(id, true") && main.contains("\"Yes, delete it\""), "delete only after one explicit confirmation");
        ok(main.contains("showRuntimePanel()") && main.contains("RuntimeHost.endpoint()") && main.contains("rt.recentTurns(") && main.contains("rt.wakes()"), "Bot runtime panel wired");
        for (String v : new String[]{"ic_lock", "ic_alert", "ic_suite_emblem", "ic_call", "ic_mic", "ic_bots", "ic_tasks", "ic_store", "ic_gear"}) {
            ok(f("app/src/main/res/drawable/" + v + ".xml").contains("<vector"), v + " is a VectorDrawable");
        }

        // ZERO FLAG_SECURE anywhere in app/src/main/java or app/src/main/res (standing rule)
        for (String dir : new String[]{"app/src/main/java", "app/src/main/res"}) {
            try (Stream<Path> walk = Files.walk(Paths.get(dir))) {
                for (Path p : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                    String content = new String(Files.readAllBytes(p), "UTF-8");
                    ok(!content.contains("FLAG_SECURE"), "ZERO FLAG_SECURE in " + p);
                    ok(!content.contains("setRecentsScreenshotEnabled(false)"), "ZERO screenshot blocking in " + p);
                    ok(!content.toUpperCase().contains("UNTESTED"), "ZERO UNTESTED in " + p);
                }
            }
        }

        // Manifest ecosystem declarations
        String mf = f("app/src/main/AndroidManifest.xml");
        ok(mf.contains("com.sourceai.permission.ECOSYSTEM_AUTH"), "manifest declares ECOSYSTEM_AUTH");
        ok(mf.contains("EcosystemProvider") && mf.contains("EcosystemEventReceiver"), "manifest declares EcosystemProvider & EcosystemEventReceiver");
        ok(mf.contains("com.sourceai.action.ECOSYSTEM_HANDOFF"), "manifest declares ECOSYSTEM_HANDOFF");

        // Safety filters intact
        String clip = f("app/src/main/java/com/sourcebots/app/ClipMaker.java");
        ok(clip.contains("porn") && clip.contains("nsfw") && clip.contains("ADULT_REFUSAL"), "adult/explicit filter intact");
        ok(main.contains("kp=1"), "strict safe search kept");
        System.out.println("ThemeTokensTest OK " + n + " checks");
    }
}
