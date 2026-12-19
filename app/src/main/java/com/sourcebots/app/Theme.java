package com.sourcebots.app;

import android.graphics.Color;

/**
 * v0.8.13 Unified Bold Color Grade shared across SEVZ, SourceBots, and Great Source AI:
 * Deep blue (#0D2B6B -> #1B4FBF) -> luminous sky (#4B8DF0 -> #8EC0FA) -> off-white (#FAF7F2)
 * -> bold warm peach (#FFAD7A -> #FF945E), woven with rich metallic gold (#E8B949 / #D49B2A).
 * SourceBots stays unmistakably distinct through its geometric/monospace bento command-deck layout and hexagonal icons.
 */
public final class Theme {
    public final boolean night;
    // backdrop
    public final int baseTop, baseBottom, hazeA, hazeB, starA, starB, lineRgb;
    public final int[] sky;
    public final float[] skyPos;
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
    public final int meta;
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
            // Bold unified gradient: deep blue -> luminous sky -> off-white -> bold warm peach
            sky = new int[]{c("#1B4FBF"), c("#4B8DF0"), c("#8EC0FA"), c("#FAF7F2"), c("#FFAD7A"), c("#FF945E")};
            skyPos = new float[]{0f, 0.22f, 0.44f, 0.64f, 0.84f, 1f};
            baseTop = sky[0]; baseBottom = sky[sky.length - 1];
            hazeA = Color.argb(46, 250, 247, 242); hazeB = Color.argb(58, 255, 173, 122);
            dialogScrim = c("#B80D2B6B"); navBar = c("#FF945E");
            starA = Color.rgb(232, 185, 73); starB = Color.rgb(255, 240, 184);
            lineRgb = 0xD49B2A; geoAlpha = 0.14f; motifAlpha = 0.16f; lockAlpha = 0.34f;
            headerBg = c("#E80D2B6B"); inputBarBg = c("#F2FAF7F2"); fieldBg = c("#FFFAF7F2"); fieldStroke = c("#D49B2A");
            fieldText = c("#0D1E45"); hint = c("#354F7E"); icon = c("#E8B949"); divider = 0xD49B2A; statusBar = c("#0D2B6B");
            lightStatusIcons = false;
            asstA = c("#F4FAF7F2"); asstB = c("#EBF2FC"); asstStroke = c("#D49B2A"); asstText = c("#0D1E45");
            userA = c("#FFFAF7F2"); userB = c("#FFE3CE"); userStroke = c("#E8B949"); userText = c("#0D1E45");
            userStrokeDp = 1.5f;
            sysBg = c("#FFF1E6"); sysStroke = c("#D95338"); sysText = c("#8A2412");
            meta = c("#1E3B70");
            dialogBg = c("#FAF7F2"); dialogText = c("#0D1E45"); dialogAccent = c("#B57E16");
            logo = new int[]{c("#FFF0B8"), c("#E8B949"), c("#D49B2A"), c("#9C6D18")};
            chartPanel = c("#E0FAF7F2"); chartAxis = c("#0D2B6B"); chartText = c("#0D1E45");
            chartSeries = new int[]{c("#1B4FBF"), c("#D49B2A"), c("#FF945E"), c("#4B8DF0"), c("#0D2B6B"), c("#E8B949")};
        } else {
            // Night mode on the same bold deep-blue -> luminous-blue -> warm peach-ember spectrum
            sky = new int[]{c("#0D2B6B"), c("#14398C"), c("#1B4FBF"), c("#5E3528")};
            skyPos = new float[]{0f, 0.34f, 0.72f, 1f};
            baseTop = sky[0]; baseBottom = sky[sky.length - 1];
            hazeA = Color.argb(40, 75, 141, 240); hazeB = Color.argb(48, 255, 148, 94);
            dialogScrim = c("#A6081A42"); navBar = c("#5E3528");
            starA = Color.rgb(255, 240, 184); starB = Color.rgb(142, 192, 250);
            lineRgb = 0xE8B949; geoAlpha = 0.10f; motifAlpha = 0.12f; lockAlpha = 0.28f;
            headerBg = c("#D90D2B6B"); inputBarBg = c("#E60A2052"); fieldBg = c("#CC0D2B6B"); fieldStroke = c("#E8B949");
            fieldText = c("#FAF7F2"); hint = c("#B8D2F8"); icon = c("#E8B949"); divider = 0xE8B949; statusBar = c("#0D2B6B");
            lightStatusIcons = false;
            asstA = c("#D912337D"); asstB = c("#D90D2B6B"); asstStroke = c("#E8B949"); asstText = c("#FAF7F2");
            userA = c("#D9204A9E"); userB = c("#D91B4FBF"); userStroke = c("#FFAD7A"); userText = c("#FAF7F2");
            userStrokeDp = 1.5f;
            sysBg = c("#CC2A1412"); sysStroke = c("#FF7A66"); sysText = c("#FFD2C9");
            meta = c("#8EC0FA");
            dialogBg = c("#F20D2B6B"); dialogText = c("#FAF7F2"); dialogAccent = c("#E8B949");
            logo = new int[]{c("#FAF7F2"), c("#FFF0B8"), c("#E8B949"), c("#D49B2A")};
            chartPanel = c("#CC0D2B6B"); chartAxis = c("#8EC0FA"); chartText = c("#FAF7F2");
            chartSeries = new int[]{c("#E8B949"), c("#8EC0FA"), c("#FFAD7A"), c("#FAF7F2"), c("#4B8DF0"), c("#FF945E")};
        }
    }

    private static int c(String h) { return Color.parseColor(h); }

    private static Theme light, dark;
    public static Theme get(boolean night) {
        if (night) { if (dark == null) dark = new Theme(true); return dark; }
        if (light == null) light = new Theme(false); return light;
    }
}
