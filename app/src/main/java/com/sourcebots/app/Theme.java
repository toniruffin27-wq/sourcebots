package com.sourcebots.app;

import android.graphics.Color;

/** Colour palettes. LIGHT (white-and-gold) is the default; NIGHT is the original dark starry black-and-gold. */
public final class Theme {
    public final boolean night;
    // backdrop
    public final int baseTop, baseBottom, hazeA, hazeB, starA, starB, lineRgb;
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
            baseTop = c("#FBF7EE"); baseBottom = c("#F3E9D2");
            hazeA = Color.argb(70, 230, 196, 106); hazeB = Color.argb(90, 255, 255, 255);
            starA = Color.rgb(201, 161, 59); starB = Color.rgb(226, 194, 122);
            lineRgb = 0xA8842A; geoAlpha = 0.11f; motifAlpha = 0.13f; lockAlpha = 0.30f;
            headerBg = c("#F2FFFDF8"); inputBarBg = c("#F2FFFDF8"); fieldBg = c("#FFFFFFFF"); fieldStroke = c("#D4AF37");
            fieldText = c("#2A1A04"); hint = c("#6B5838"); icon = c("#7A5A12"); divider = 0xD4AF37; statusBar = c("#FFFDF8");
            lightStatusIcons = true;
            asstA = c("#E6C46A"); asstB = c("#CFA845"); asstStroke = c("#A8842A"); asstText = c("#2A1A04");   // 10.0 / 7.5 : 1
            userA = c("#FBF0D4"); userB = c("#F3E2B3"); userStroke = c("#B8902E"); userText = c("#3B2707");   // 12.5 / 11.1 : 1
            userStrokeDp = 1.5f;
            sysBg = c("#FFF4F0"); sysStroke = c("#C0503A"); sysText = c("#8A2412");                          // 8.3 : 1
            meta = c("#6B5838");
            dialogBg = c("#FFFDF8"); dialogText = c("#2A1A04"); dialogAccent = c("#7A5A12");
            logo = new int[]{c("#E9CF83"), c("#D4AF37"), c("#9A741E"), c("#6E5210")};
            chartPanel = c("#CCFFFDF8"); chartAxis = c("#7A5A12"); chartText = c("#2A1A04");
            chartSeries = new int[]{c("#9A741E"), c("#3B2707"), c("#C9A13B"), c("#6E5210"), c("#B5651D"), c("#5B6B2E")};
        } else {
            baseTop = c("#0B1A40"); baseBottom = c("#010208");   // v4.5: deep navy-to-black night sky
            hazeA = Color.argb(70, 90, 30, 140); hazeB = Color.argb(60, 20, 50, 140);
            starA = Color.WHITE; starB = Color.rgb(200, 215, 255);
            lineRgb = 0xD4AF37; geoAlpha = 0.07f; motifAlpha = 0.09f; lockAlpha = 0.25f;
            headerBg = Color.argb(170, 0, 0, 0); inputBarBg = Color.argb(190, 0, 0, 0); fieldBg = c("#CC0A0F24"); fieldStroke = c("#D4AF37");
            fieldText = Color.WHITE; hint = c("#B0B0B0"); icon = c("#D4AF37"); divider = 0xD4AF37; statusBar = c("#D4AF37");
            lightStatusIcons = true;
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
