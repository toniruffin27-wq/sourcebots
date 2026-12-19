package com.sourcebots.app;

import android.graphics.Color;

/**
 * v0.8.14: classic Source pastel look restored (baby-blue top band, cream, gold, light-to-deeper peach).
 * Colour palettes. v0.7: every screen and dialog wears Great Source AI's lock-screen background (sky blue to warm amber by day,
 * charcoal by night) with a light-peach bottom stop added to that colour spectrum. Text colours were darkened/checked against it.
 */
public final class Theme {
    public final boolean night;
    // backdrop
    public final int baseTop, baseBottom, hazeA, hazeB, starA, starB, lineRgb;
    /** v0.7: the whole background spectrum (top to bottom) and where each colour sits; baseTop/baseBottom are its two ends. */
    public final int[] sky;
    public final float[] skyPos;
    /** Soft wash over the spectrum behind dialog text, and the navigation bar colour. */
    public final int dialogScrim, navBar;
    public final float geoAlpha, motifAlpha, lockAlpha;
    // chrome
    public final int headerBg, inputBarBg, fieldBg, fieldStroke, fieldText, hint, icon, divider, statusBar;
    public final boolean lightStatusIcons;
    // bubbles
    public final int asstA, asstB, asstStroke, asstText;
    public final int userA, userB, userStroke, userText;
    public final float userStrokeDp;
    public final int sysBg, sysStroke, sysText;
    public final int meta; // badges/links under bubbles
    // dialogs
    public final int dialogBg, dialogText, dialogAccent;
    // logo gradient
    public final int[] logo;
    // chart
    public final int chartPanel, chartAxis, chartText;
    public final int[] chartSeries;

    private Theme(boolean night) {
        this.night = night;
        if (!night) {
            // Great Source AI lock-screen day sky (#7EC8F0 to #FAD6A0) plus a light-peach finish (#FFD8BE to #FFE5D4)
            // v0.8.14 unified medium-pastel matte: matte baby blue top band (~15%) -> soft baby blue -> off-white/cream -> matte pastel gold -> very light peach -> medium peach -> deeper warm matte peach
            sky = new int[]{c("#B8D9F2"), c("#D3E7F7"), c("#F7F3EA"), c("#EFE1BD"), c("#F8DFC9"), c("#F3C4A2"), c("#E8A882")};
            skyPos = new float[]{0f, 0.15f, 0.30f, 0.48f, 0.66f, 0.83f, 1f};
            baseTop = sky[0]; baseBottom = sky[sky.length - 1];
            hazeA = Color.argb(50, 255, 255, 255); hazeB = Color.argb(40, 255, 214, 160);
            dialogScrim = c("#B8FFFDF8"); navBar = c("#E8A882");
            starA = Color.rgb(201, 161, 59); starB = Color.rgb(226, 194, 122);
            lineRgb = 0xA8842A; geoAlpha = 0.11f; motifAlpha = 0.13f; lockAlpha = 0.30f;
            headerBg = c("#F2FFFDF8"); inputBarBg = c("#F2FFFDF8"); fieldBg = c("#FFFFFFFF"); fieldStroke = c("#D4AF37");
            fieldText = c("#2A1A04"); hint = c("#4A3A22"); icon = c("#5C4108"); divider = 0xD4AF37; statusBar = c("#B8D9F2");   // text on the sky: 5.2 to 14 : 1
            lightStatusIcons = true;
            asstA = c("#E6C46A"); asstB = c("#CFA845"); asstStroke = c("#A8842A"); asstText = c("#2A1A04");   // 10.0 / 7.5 : 1
            userA = c("#FBF0D4"); userB = c("#F3E2B3"); userStroke = c("#B8902E"); userText = c("#3B2707");   // 12.5 / 11.1 : 1
            userStrokeDp = 1.5f;
            sysBg = c("#FFF4F0"); sysStroke = c("#C0503A"); sysText = c("#8A2412");                          // 8.3 : 1
            meta = c("#4A3A22");
            dialogBg = c("#FFFDF8"); dialogText = c("#2A1A04"); dialogAccent = c("#5C4108");
            logo = new int[]{c("#E9CF83"), c("#D4AF37"), c("#9A741E"), c("#6E5210")};
            chartPanel = c("#CCFFFDF8"); chartAxis = c("#7A5A12"); chartText = c("#2A1A04");
            chartSeries = new int[]{c("#9A741E"), c("#3B2707"), c("#C9A13B"), c("#6E5210"), c("#B5651D"), c("#5B6B2E")};
        } else {
            // Great Source AI lock-screen night (#1C1C20 to #0A0A0C) with a dim peach glow along the bottom edge (light text stays 5.7 : 1 or better)
            sky = new int[]{c("#1C1C20"), c("#0A0A0C"), c("#3B3330")}; skyPos = new float[]{0f, 0.62f, 1f};
            baseTop = sky[0]; baseBottom = sky[2];
            hazeA = Color.argb(40, 40, 40, 50); hazeB = Color.argb(30, 255, 216, 190);
            dialogScrim = c("#8C000000"); navBar = c("#3B3330");
            starA = Color.WHITE; starB = Color.rgb(200, 215, 255);
            lineRgb = 0xD4AF37; geoAlpha = 0.07f; motifAlpha = 0.09f; lockAlpha = 0.25f;
            headerBg = Color.argb(170, 0, 0, 0); inputBarBg = Color.argb(190, 0, 0, 0); fieldBg = c("#CC0A0F24"); fieldStroke = c("#D4AF37");
            fieldText = Color.WHITE; hint = c("#B0B0B0"); icon = c("#D4AF37"); divider = 0xD4AF37; statusBar = c("#1C1C20");
            lightStatusIcons = false;
            asstA = c("#7A5A12"); asstB = c("#94701E"); asstStroke = c("#D4AF37"); asstText = Color.WHITE;  // 6.4 / 4.6 : 1
            userA = c("#CC0A0F24"); userB = c("#CC0A0F24"); userStroke = c("#D4AF37"); userText = Color.WHITE;
            userStrokeDp = 1f;
            sysBg = c("#CC000000"); sysStroke = c("#FF6B6B"); sysText = c("#FF8A8A");
            meta = c("#D9C48A");
            dialogBg = c("#F00B0B16"); dialogText = Color.WHITE; dialogAccent = c("#D4AF37");
            logo = new int[]{c("#FFF8EC"), c("#FAEBC8"), c("#D4AF37"), c("#9A741E")};
            chartPanel = c("#CC0A0F24"); chartAxis = c("#D9C48A"); chartText = Color.WHITE;
            chartSeries = new int[]{c("#D4AF37"), c("#FFFFFF"), c("#F3D27A"), c("#B8902E"), c("#9FB7FF"), c("#E8A0FF")};
        }
    }

    private static int c(String h) { return Color.parseColor(h); }

    private static Theme light, dark;
    public static Theme get(boolean night) {
        if (night) { if (dark == null) dark = new Theme(true); return dark; }
        if (light == null) light = new Theme(false);
        return light;
    }
}
