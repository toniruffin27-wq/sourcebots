package com.sourcebots.app;
import java.nio.file.*;
/** v0.8.6 Apple-style type, rounded corners and gold trim tokens; background colours unchanged; safety filters intact. Run from the repo root. */
public class ThemeTokensTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    static String f(String p) throws Exception { return new String(Files.readAllBytes(Paths.get(p)), "UTF-8"); }
    public static void main(String[] x) throws Exception {
        eq(SuiteStyle.FONT_TEXT, "sans-serif", "body font"); eq(SuiteStyle.FONT_MEDIUM, "sans-serif-medium", "title/button font"); eq(SuiteStyle.FONT_LIGHT, "sans-serif-light", "light font");
        eq(SuiteStyle.family("button"), "sans-serif-medium", "buttons medium"); eq(SuiteStyle.family("body"), "sans-serif", "body regular"); eq(SuiteStyle.family("display"), "sans-serif-light", "display light");
        ok(SuiteStyle.LS_TITLE < 0 && SuiteStyle.LS_BUTTON > 0, "SF-like tracking");
        ok(SuiteStyle.RADIUS_BUTTON >= 22 && SuiteStyle.RADIUS_PILL <= 24 && SuiteStyle.RADIUS_PILL >= SuiteStyle.RADIUS_BUTTON, "22-24 dp pills");
        ok(SuiteStyle.RADIUS_CARD >= 18 && SuiteStyle.RADIUS_CARD <= 20 && SuiteStyle.RADIUS_PANEL >= 18, "18-20 dp cards/panels");
        eq(SuiteStyle.RADIUS_INPUT, 16f, "16 dp inputs"); eq(SuiteStyle.BUTTON_HEIGHT, SuiteStyle.RADIUS_BUTTON * 2, "buttons are true pills");
        eq(SuiteStyle.GOLD_TRIM.length, 4, "4-stop gold trim");
        int[] want = {0xFFFFF2B2, 0xFFE6BE68, 0xFFC89B3C, 0xFF8F6B24};
        for (int i = 0; i < 4; i++) eq(Integer.toHexString(SuiteStyle.GOLD_TRIM[i]), Integer.toHexString(want[i]), "gold stop " + i);
        eq(SuiteStyle.GOLD_TRIM_POS.length, 4, "stop positions"); eq(SuiteStyle.GOLD_TRIM_POS[0], 0f, "first stop"); eq(SuiteStyle.GOLD_TRIM_POS[3], 1f, "last stop");
        ok(SuiteStyle.TRIM_DP >= 1.25f && SuiteStyle.TRIM_DP <= 1.5f && SuiteStyle.TRIM_THIN_DP >= 1.25f, "1.25-1.5 dp strokes");
        ok((SuiteStyle.TRIM_HIGHLIGHT >>> 24) > 0 && (SuiteStyle.TRIM_HIGHLIGHT >>> 24) < 0xFF, "subtle inner highlight");
        eq(SuiteStyle.innerRadius(20, 1.5f), 18.5f, "inner radius"); eq(SuiteStyle.innerRadius(1, 3), 0f, "inner radius floor");

        String main = f("app/src/main/java/com/sourcebots/app/MainActivity.java"), ui = f("app/src/main/java/com/sourcebots/app/SourceSuiteUi.java");
        String gt = f("app/src/main/java/com/sourcebots/app/GoldTrim.java"), theme = f("app/src/main/java/com/sourcebots/app/Theme.java"), styles = f("app/src/main/res/values/styles.xml");
        ok(gt.contains("ANTI_ALIAS_FLAG") && gt.contains("LinearGradient") && gt.contains("SuiteStyle.GOLD_TRIM"), "gold trim is an anti-aliased gradient stroke");
        ok(main.contains("GoldTrim.pressable(dens, SuiteStyle.GOLD_FILL, SuiteStyle.RADIUS_BUTTON"), "gold buttons are 22 dp pills with trim");
        ok(main.contains("SuiteStyle.RADIUS_INPUT, SuiteStyle.TRIM_THIN_DP"), "inputs 16 dp with trim");
        ok(main.contains("SourceSuiteUi.keepAppleFonts(frame)") && main.contains("keepAppleFonts(d.getWindow().getDecorView())"), "Apple-style type on screens and dialogs");
        ok(ui.contains("new GoldTrim(dens, new int[]{Color.TRANSPARENT}, radiusDp"), "frames use the gold trim");
        ok(styles.contains("<item name=\"android:fontFamily\">sans-serif</item>") && styles.contains("<item name=\"android:textAllCaps\">false</item>"), "app theme font + no all-caps");
        ok(!main.replaceAll("logoView[\\s\\S]*?return l;", "").matches("(?s).*\\w+\\.setTypeface\\(serifSC\\);.*"), "no serif text outside the logo");
        // background colours stay as they were (Kate: colour change was for Sevz only)
        ok(theme.contains("sky = new int[]{c(\"#7EC8F0\"), c(\"#FAD6A0\"), c(\"#FFD8BE\"), c(\"#FFE5D4\")}"), "day background unchanged");
        ok(theme.contains("sky = new int[]{c(\"#1C1C20\"), c(\"#0A0A0C\"), c(\"#3B3330\")}"), "night background unchanged");
        ok(styles.contains("<item name=\"android:statusBarColor\">#7EC8F0</item>") && f("app/src/main/res/drawable/bg_sky.xml").contains("#7EC8F0"), "window background unchanged");
        // safety filters intact
        String clip = f("app/src/main/java/com/sourcebots/app/ClipMaker.java");
        ok(clip.contains("porn") && clip.contains("nsfw") && clip.contains("ADULT_REFUSAL"), "adult/explicit filter intact");
        ok(main.contains("kp=1"), "strict safe search kept");
        System.out.println("ThemeTokensTest OK " + n + " checks");
    }
}
