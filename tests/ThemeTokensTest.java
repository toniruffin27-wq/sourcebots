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
        // v0.8.11 Part 9: soft light peach at the bottom of the lock gradient, emblem on lock + empty state, single haptic, Lock now, confirmed delete UI
        eq(Integer.toHexString(SuiteStyle.LOCK_PEACH_BOTTOM), "ffffe5d4", "lock bottom is soft light peach (same as the day sky's last stop)");
        ok(theme.contains("c(\"#FFE5D4\")"), "peach matches the day sky");
        eq(Integer.toHexString(SuiteStyle.lockPeach(false)), "ffffe5d4", "day lock peach opaque");
        ok((SuiteStyle.lockPeach(true) >>> 24) == SuiteStyle.LOCK_PEACH_NIGHT_ALPHA && (SuiteStyle.lockPeach(true) & 0xFFFFFF) == 0xFFE5D4, "night lock peach is a soft glow");
        ok(SuiteStyle.LOCK_PEACH_NIGHT_ALPHA > 0x40 && SuiteStyle.LOCK_PEACH_NIGHT_ALPHA < 0xFF, "night peach visible but soft");
        ok(SuiteStyle.LOCK_PEACH_FROM >= 0.5f && SuiteStyle.LOCK_PEACH_FROM <= 0.8f, "peach sits in the lower part of the screen");
        String bd = f("app/src/main/java/com/sourcebots/app/Backdrop.java"), lockSrc = f("app/src/main/java/com/sourcebots/app/AppLock.java");
        ok(bd.contains("SuiteStyle.lockPeach(t.night)") && bd.contains("kind == Kind.LOCK"), "lock backdrop draws the peach finish");
        ok(lockSrc.contains("R.drawable.ic_suite_emblem") && lockSrc.contains("KEYBOARD_TAP") && lockSrc.contains("ripple_gold"), "lock: vector emblem, one haptic + gold ripple per key");
        ok(main.contains("R.drawable.ic_suite_emblem"), "empty state shows the vector emblem");
        ok(!main.contains("v -> { haptic(v); startCall(); }") && main.contains("v -> startCall()"), "call button: exactly one haptic (from barButton)");
        ok(main.contains("LockSession.manualLock();") && main.contains("R.drawable.ic_lock"), "Lock now wired");
        ok(main.contains("rt.deleteBot(id, true)") && main.contains("\"Yes, delete it\""), "delete only after one explicit confirmation");
        ok(main.contains("showRuntimePanel()") && main.contains("RuntimeHost.endpoint()") && main.contains("rt.recentTurns(") && main.contains("rt.wakes()"), "Bot runtime panel wired");
        for (String v : new String[]{"ic_lock", "ic_alert", "ic_suite_emblem", "ic_call", "ic_mic"}) ok(f("app/src/main/res/drawable/" + v + ".xml").contains("<vector"), v + " is a VectorDrawable");
        // safety filters intact
        String clip = f("app/src/main/java/com/sourcebots/app/ClipMaker.java");
        ok(clip.contains("porn") && clip.contains("nsfw") && clip.contains("ADULT_REFUSAL"), "adult/explicit filter intact");
        ok(main.contains("kp=1"), "strict safe search kept");
        System.out.println("ThemeTokensTest OK " + n + " checks");
    }
}
