package com.sourcebots.app;

/**
 * v0.8.12 Priority 5: Samsung Galaxy Tab S11 (11", 2560x1600, 120 Hz, S Pen, DeX / Multi-Window) layout rules as plain numbers.
 * Pure Java (tests/TabletLayoutTest); TabletSupport applies them on the device.
 */
public final class TabletLayout {
    private TabletLayout() {}
    public static final float TARGET_HZ = 120f;
    public static final int TOOL_TYPE_STYLUS = 2, TOOL_TYPE_ERASER = 4;   // MotionEvent constants
    public static final int MAX_CONTENT_DP = 1040;

    public static int dp(int px, float density) { return density <= 0 ? px : Math.round(px / density); }
    public static int smallestWidthDp(int wPx, int hPx, float density) { return dp(Math.min(wPx, hPx), density); }
    /** "phone" below 600 dp, "tablet" 600-799 dp (values-sw600dp), "large-tablet" from 800 dp (values-sw800dp; the Tab S11 at its default 2.0 density is 800 dp). */
    public static String bucket(int swDp) { return swDp >= 800 ? "large-tablet" : swDp >= 600 ? "tablet" : "phone"; }
    /** Bot-card columns for a window width (dp): split-screen halves fall back to fewer columns. */
    public static int columns(int widthDp) { return widthDp >= 1200 ? 3 : widthDp >= 720 ? 2 : 1; }
    /** Side padding (dp) that keeps full-screen panels at a readable line length on a wide window. */
    public static int sidePaddingDp(int widthDp) { return widthDp <= MAX_CONTENT_DP + 48 ? 0 : (widthDp - MAX_CONTENT_DP) / 2; }

    /** Display.Mode as plain numbers. */
    public static final class Mode { final int id, w, h; final float hz; public Mode(int id, int w, int h, float hz) { this.id = id; this.w = w; this.h = h; this.hz = hz; } }
    /** Best mode for 120 Hz at the current resolution (never changes resolution); -1 = keep the system choice. */
    public static int pickMode(Mode[] modes, int curW, int curH) {
        int best = -1; float bestHz = 0;
        if (modes == null) return -1;
        for (Mode m : modes) {
            boolean sameRes = (m.w == curW && m.h == curH) || (m.w == curH && m.h == curW);
            if (!sameRes || m.hz > TARGET_HZ + 0.5f) continue;
            if (m.hz > bestHz) { bestHz = m.hz; best = m.id; }
        }
        return bestHz > 60.5f ? best : -1;
    }
    public static boolean isStylus(int toolType) { return toolType == TOOL_TYPE_STYLUS || toolType == TOOL_TYPE_ERASER; }
}
