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
        eq(AppVersion.NAME, "0.8.17", "AppVersion.NAME");
        eq(AppVersion.CODE, 37, "AppVersion.CODE");
        ok(!AppVersion.LABEL.toUpperCase().contains("UNTESTED") && !AppVersion.HARDWARE.toUpperCase().contains("UNTESTED"), "zero UNTESTED in AppVersion");
        String gradle = f("app/build.gradle");
        ok(gradle.contains("versionCode 37") && gradle.contains("versionName '0.8.17'"), "build.gradle matches AppVersion 0.8.17 / vc37");
        ok(f("app/src/main/java/com/sourcebots/app/FeatureList.java").contains("VERSION = \"0.8.17\""), "FeatureList version matches AppVersion");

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

        // v0.8.15 Kate-approved v7: ZERO BLUE, exact velvety matte gold -> light-to-dark matte peach stops
        String[] v7 = {"#D6B874", "#DFC68E", "#E7BF9C", "#DC9E74", "#C97B50", "#AE5B35"};
        String[] v7off = {"0.00", "0.22", "0.42", "0.62", "0.82", "1.00"};
        int last = -1;
        for (String hex : v7) { int at = theme.indexOf("c(\"" + hex + "\")"); ok(at > last, "Theme day sky has v7 stop " + hex + " in order"); last = at; }
        ok(theme.contains("skyPos = new float[]{0f, 0.22f, 0.42f, 0.62f, 0.82f, 1f}"), "v7 stop positions 0, 0.22, 0.42, 0.62, 0.82, 1");
        String[] darkBlue = {"#0D2B6B", "#1B4FBF", "#14398C", "#12337D", "#204A9E", "#0A2052", "#081A42", "#BEE4FA", "#FFC29E", "#B8D9F2", "#D3E7F7", "#7EC8F0"};
        String bgSky = f("app/src/main/res/drawable/bg_sky.xml"), launchBg = f("app/src/main/res/drawable/ic_launcher_bg.xml"), launchFg = f("app/src/main/res/drawable/ic_launcher_fg.xml");
        String colors = f("app/src/main/res/values/colors.xml"), popup = f("app/src/main/res/drawable/bg_popup.xml");
        for (String hex : darkBlue) {
            ok(!theme.toUpperCase().contains(hex), "no blue " + hex + " in Theme");
            ok(!bgSky.toUpperCase().contains(hex), "no blue " + hex + " in window background");
            ok(!launchBg.toUpperCase().contains(hex), "no blue " + hex + " in launcher background");
            ok(!launchFg.toUpperCase().contains(hex), "no blue " + hex + " in launcher foreground");
            ok(!styles.toUpperCase().contains(hex), "no blue " + hex + " in styles");
            ok(!colors.toUpperCase().contains(hex), "no blue " + hex + " in colors");
        }
        for (int i = 0; i < v7.length; i++) {
            String item = "android:offset=\"" + v7off[i] + "\" android:color=\"" + v7[i] + "\"";
            ok(bgSky.contains(item), "window background v7 " + item);
            ok(launchBg.contains(item), "launcher background v7 " + item);
        }
        ok(styles.contains("#D6B874") && styles.contains("#AE5B35"), "status bar v7 gold, navigation bar v7 dark peach");
        ok(colors.contains("#D6B874") && colors.contains("#AE5B35") && colors.contains("#7D5512") && colors.contains("#A47620") && colors.contains("#E2BE62"), "color tokens are the v7 stops and engraved gold");
        ok(popup.contains("#D6B874") && popup.contains("#AE5B35"), "popup background uses v7 stops");
        // launcher emblem: engraved gold Sri Yantra
        ok(launchFg.contains("Sri Yantra") && launchFg.contains("#7D5512") && launchFg.contains("#A47620") && launchFg.contains("#E2BE62"), "launcher foreground is the engraved gold Sri Yantra");
        ok(launchFg.contains(" Q"), "launcher Sri Yantra has lotus petals");
        int tris = 0, at = 0; while ((at = launchFg.indexOf(" Z", at)) >= 0) { tris++; at += 2; }
        ok(tris >= 9 * 3, "launcher Sri Yantra draws the 9 interlocking triangles (engraved in 3 passes)");
        eq(Integer.toHexString(SuiteStyle.LOCK_PEACH_BOTTOM), "ffae5b35", "lock bottom is the v7 rich dark matte peach");
        eq(Integer.toHexString(SuiteStyle.lockPeach(false)), "ffae5b35", "day lock peach opaque");
        ok((SuiteStyle.lockPeach(true) >>> 24) == SuiteStyle.LOCK_PEACH_NIGHT_ALPHA && (SuiteStyle.lockPeach(true) & 0xFFFFFF) == 0xAE5B35, "night lock peach is a soft glow");

        // v0.8.15: six crisp STATIC fine-line engraved gold symbols, no rotation
        String bdSrc = f("app/src/main/java/com/sourcebots/app/Backdrop.java");
        String geo = f("app/src/main/java/com/sourcebots/app/SacredGeometry.java");
        ok(bdSrc.contains("new SacredGeometry(density, t.night).drawAll(c, w, h)"), "background bakes the static sacred geometry into its cache");
        for (String banned : new String[]{"drawRotatingGeometry", "scheduleSelf", "SystemClock", "rotate(", "postInvalidate", "animating"})
            ok(!bdSrc.contains(banned) && !geo.contains(banned), "no rotation or animation: " + banned);
        for (String sym : new String[]{"flowerOfLife(", "seedOfLife(", "metatron(", "sriYantra(", "merkaba(", "icosahedron("})
            ok(geo.contains("void " + sym), "symbol defined: " + sym);
        String all = geo.substring(geo.indexOf("void drawAll"));
        all = all.substring(0, all.indexOf("// ---------- engraved"));
        for (String sym : new String[]{"flowerOfLife(c", "seedOfLife(c", "metatron(c", "sriYantra(c", "merkaba(c", "icosahedron(c"})
            ok(all.contains(sym), "background draws " + sym);
        ok(geo.contains("int DEEP = 0x7D5512, MAIN = 0xA47620, BRIGHT = 0xE2BE62"), "engraved gold #7D5512 / #A47620 / #E2BE62");
        ok(geo.contains("ANTI_ALIAS_FLAG"), "geometry is anti-aliased");
        ok(geo.contains("petals(c, cx, cy, R * 1.08f, R * 1.30f, 8)") && geo.contains("petals(c, cx, cy, R * 1.30f, R * 1.52f, 16)"), "Sri Yantra has the 8-petal and 16-petal lotus");
        ok(geo.contains("fill"), "Sri Yantra has the bindu");
        ok(geo.contains("for (float[] t : set)") && geo.contains("float[][] down") && geo.contains("float[][] up"), "Sri Yantra has 5 downward + 4 upward triangles");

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
