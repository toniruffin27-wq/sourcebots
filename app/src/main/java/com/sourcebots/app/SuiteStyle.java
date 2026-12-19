package com.sourcebots.app;

/**
 * v0.8.13: the shared Source suite look as plain numbers (pure Java, unit-tested on the JVM, tests/ThemeTokensTest).
 * Apple-style humanist sans-serif type, generous rounded corners, and the multi-stop metallic gold trim (drawn by GoldTrim, anti-aliased at full screen density). SourceBots keeps its own background colours (Theme).
 */
public final class SuiteStyle {
    private SuiteStyle() {}

    // ---- Type (Android's system humanist sans-serif families, SF-Pro-like hierarchy) ----
    public static final String FONT_TEXT = "sans-serif", FONT_MEDIUM = "sans-serif-medium", FONT_LIGHT = "sans-serif-light", FONT_MONO = "monospace";
    /** Letter spacing (em): large titles a touch tight, body neutral, buttons and captions slightly open. */
    public static final float LS_TITLE = -0.01f, LS_HEADING = -0.005f, LS_BODY = 0f, LS_BUTTON = 0.01f, LS_CAPTION = 0.02f;
    /** Sizes (sp). */
    public static final float SP_TITLE = 21f, SP_HEADING = 19f, SP_BODY = 15f, SP_BUTTON = 15f, SP_CAPTION = 12f;
    public static final float LINE_SPACING = 1.14f;

    // ---- Corners (dp) ----
    public static final float RADIUS_BUTTON = 22f, RADIUS_PILL = 24f, RADIUS_CARD = 20f, RADIUS_PANEL = 18f, RADIUS_INPUT = 16f;
    public static final float BUTTON_HEIGHT = 44f;   // 2 x RADIUS_BUTTON: buttons are true pills

    // ---- Metallic gold trim ----
    public static final int[] GOLD_TRIM = {0xFFFFF0B8, 0xFFE8B949, 0xFFD49B2A, 0xFF9C6D18};
    public static final float[] GOLD_TRIM_POS = {0f, 0.35f, 0.7f, 1f};
    public static final float TRIM_DP = 1.5f, TRIM_THIN_DP = 1.25f;
    /** Subtle inner highlight just inside the trim. */
    public static final int TRIM_HIGHLIGHT = 0x73FFFFFF;
    public static final float TRIM_HIGHLIGHT_DP = 0.6f;
    /** Gold fill for primary buttons (top to bottom). */
    public static final int[] GOLD_FILL = {0xFFF4CE6A, 0xFFE8B949, 0xFFD49B2A};

    // ---- v0.8.11 Part 9: lock screen finish (Great Source AI lock style, soft light peach at the bottom of the gradient) ----
    /** Soft light peach the lock gradient settles into at the very bottom (same as the day sky's last stop). */
    public static final int LOCK_PEACH_BOTTOM = 0xFFFF945E;
    /** Peach starts this far down the screen (0 = top, 1 = bottom). */
    public static final float LOCK_PEACH_FROM = 0.6f;
    /** By night the peach is a soft glow (alpha out of 255) so the dark lock card and gold keys keep their contrast. */
    public static final int LOCK_PEACH_NIGHT_ALPHA = 0x8C;
    /** The bottom colour of the lock gradient for day or night. */
    public static int lockPeach(boolean night) { return night ? (LOCK_PEACH_NIGHT_ALPHA << 24) | (LOCK_PEACH_BOTTOM & 0xFFFFFF) : LOCK_PEACH_BOTTOM; }
    /** Emblem size on the lock screen and empty states (dp); a VectorDrawable, so sharp at any density. */
    public static final float EMBLEM_LOCK_DP = 88f, EMBLEM_EMPTY_DP = 96f;

    /** Inner radius of a rounded shape inset by a stroke, never below 0. */
    public static float innerRadius(float radius, float inset) { return Math.max(0f, radius - inset); }

    /** Typeface family for a role: titles/buttons/labels medium, body text regular, large numerals light. */
    public static String family(String role) {
        if ("title".equals(role) || "button".equals(role) || "label".equals(role) || "heading".equals(role)) return FONT_MEDIUM;
        if ("display".equals(role)) return FONT_LIGHT;
        return FONT_TEXT;
    }
}
