package com.sourcebots.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

/**
 * v0.8.4: SourceSuiteUi, one self-contained layout module shared by SourceBots, Great Source AI and Sevz.
 * Only plain Android framework calls, no app classes, so the same file drops into any of the three apps.
 * It drives: the undarkened shared wallpaper wash, the detailed luminous border, the full-screen window helper,
 * the bottom past-messages bar plus an overlay with a close (✕) button, the Search header above Settings,
 * and non-blocking action pop-ups (Save, Delete, Download, Copy, Open...).
 * v0.8.6: Apple-style finish for the whole suite: humanist sans-serif type (appleFonts walks any view tree), pill buttons
 * (22 dp), 18-20 dp cards/panels, and the anti-aliased multi-stop metallic gold trim (GoldTrim) on every border.
 */
public final class SourceSuiteUi {
    private SourceSuiteUi() {}

    /** 4K: pictures decode up to 3840 px on the long side. */
    public static final int MAX_IMAGE_PX = 3840;
    public static final int GOLD = Color.argb(235, 212, 175, 55);
    public static final int GOLD_SOFT = Color.argb(150, 255, 223, 150);
    public static final int PEACH = Color.argb(200, 255, 205, 178);

    static int dp(float dens, float v) { return Math.round(v * dens); }

    /** Never darken the shared wallpaper: overlays are fully transparent (alpha 0). */
    public static int wallpaperWash() { return Color.TRANSPARENT; }

    /**
     * Detailed luminous border: v0.8.6 metallic gold trim (multi-stop gradient stroke with inner highlight), soft glow band,
     * inner peach hairline. Stroke-only and anti-aliased at full density.
     */
    public static Drawable border(float dens, float radiusDp) {
        Drawable outer = new GoldTrim(dens, new int[]{Color.TRANSPARENT}, radiusDp, SuiteStyle.TRIM_DP);
        GradientDrawable glow = new GradientDrawable();
        glow.setColor(Color.TRANSPARENT); glow.setCornerRadius(dp(dens, Math.max(0, radiusDp - 2))); glow.setStroke(Math.max(2, dp(dens, 2.5f)), Color.argb(70, 255, 236, 190));
        GradientDrawable inner = new GradientDrawable();
        inner.setColor(Color.TRANSPARENT); inner.setCornerRadius(dp(dens, Math.max(0, radiusDp - 4))); inner.setStroke(Math.max(1, dp(dens, 0.8f)), PEACH);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{glow, outer, inner});
        ld.setLayerInset(0, dp(dens, 2), dp(dens, 2), dp(dens, 2), dp(dens, 2));
        ld.setLayerInset(1, dp(dens, 1), dp(dens, 1), dp(dens, 1), dp(dens, 1));
        ld.setLayerInset(2, dp(dens, 5), dp(dens, 5), dp(dens, 5), dp(dens, 5));
        return ld;
    }

    /** Frame a view with the detailed border drawn on top (FrameLayout foreground). */
    public static void frame(FrameLayout f, float dens) { if (f != null) f.setForeground(border(dens, 14)); }

    /** Every window opens full screen (MATCH_PARENT x MATCH_PARENT). Call after show(). */
    public static void fullScreen(Dialog d) {
        if (d == null) return;
        Window w = d.getWindow();
        if (w != null) w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    static TextView pill(Context c, float dens, String text, int color) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(15);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(SuiteStyle.FONT_MEDIUM, Typeface.NORMAL));
        t.setLetterSpacing(SuiteStyle.LS_BUTTON);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(dens, 18), dp(dens, 9), dp(dens, 18), dp(dens, 9));
        t.setBackground(GoldTrim.pressable(dens, new int[]{Color.argb(170, 255, 255, 255)}, SuiteStyle.RADIUS_BUTTON, SuiteStyle.TRIM_THIN_DP));   // v0.8.6 pill + gold trim
        t.setClickable(true); t.setFocusable(true);
        return t;
    }

    /** The bottom bar with the past-messages / history button. */
    public static LinearLayout historyBar(Context c, float dens, String label, int textColor, View.OnClickListener open) {
        LinearLayout bar = new LinearLayout(c);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(dens, 8), dp(dens, 4), dp(dens, 8), dp(dens, 6));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Color.TRANSPARENT, Color.argb(60, 255, 223, 150)});
        bar.setBackground(g);
        TextView b = pill(c, dens, label, textColor);
        b.setContentDescription(label);
        b.setOnClickListener(open);
        bar.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return bar;
    }

    /** A close (✕) button for the past-messages overlay; tapping it returns to the full-screen chat. */
    public static TextView closeButton(Context c, float dens, int color, Runnable onClose) {
        TextView x = pill(c, dens, "\u2715", color);
        x.setContentDescription("Close past messages and return to full screen");
        x.setOnClickListener(v -> { if (onClose != null) onClose.run(); });
        return x;
    }

    /** "Search" section header placed above the Settings content. */
    public static TextView searchHeader(Context c, float dens, int color) {
        TextView t = new TextView(c);
        t.setText("\uD83D\uDD0E  Search");
        t.setTextSize(17);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(SuiteStyle.FONT_MEDIUM, Typeface.NORMAL));
        t.setLetterSpacing(SuiteStyle.LS_HEADING);
        t.setPadding(0, dp(dens, 10), 0, dp(dens, 2));
        t.setAccessibilityHeading(true);
        return t;
    }

    /**
     * Action pop-up: a small card near the bottom with the action's result and quick buttons. It never blocks:
     * the action already ran (Buy and Delete still run right away); it dismisses itself after 5 seconds.
     */
    public static void actionPopup(Activity a, float dens, String message, String[] labels, Runnable[] actions) {
        if (a == null || a.isFinishing()) return;
        View anchor = a.getWindow() == null ? null : a.getWindow().getDecorView();
        if (anchor == null || anchor.getWindowToken() == null) return;
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(dens, 16), dp(dens, 10), dp(dens, 10), dp(dens, 10));
        card.setBackground(new GoldTrim(dens, new int[]{Color.argb(245, 255, 250, 240), Color.argb(245, 255, 226, 206)}, SuiteStyle.RADIUS_CARD, SuiteStyle.TRIM_DP));   // v0.8.6
        card.setElevation(dp(dens, 8));
        TextView m = new TextView(a);
        m.setText(message);
        m.setTextSize(15);
        m.setTypeface(Typeface.create(SuiteStyle.FONT_TEXT, Typeface.NORMAL));
        m.setTextColor(Color.rgb(60, 40, 30));
        card.addView(m, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final PopupWindow pw = new PopupWindow(card, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, false);
        pw.setOutsideTouchable(true);
        if (labels != null) for (int i = 0; i < labels.length; i++) {
            final Runnable r = actions != null && i < actions.length ? actions[i] : null;
            TextView b = pill(a, dens, labels[i], Color.rgb(140, 95, 20));
            b.setTextSize(14);
            b.setOnClickListener(v -> { pw.dismiss(); if (r != null) r.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(dens, 8);
            card.addView(b, lp);
        }
        TextView x = pill(a, dens, "\u2715", Color.rgb(140, 95, 20));
        x.setTextSize(13);
        x.setContentDescription("Dismiss");
        x.setOnClickListener(v -> pw.dismiss());
        LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        xl.leftMargin = dp(dens, 8);
        card.addView(x, xl);
        try { pw.showAtLocation(anchor, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, dp(dens, 96)); } catch (RuntimeException e) { return; }
        new Handler(Looper.getMainLooper()).postDelayed(() -> { try { if (pw.isShowing()) pw.dismiss(); } catch (RuntimeException ignored) {} }, 5000);
    }

    /**
     * v0.8.6 Apple-style type for a whole view tree: every TextView/Button/EditText still on the plain system face moves to
     * the humanist sans-serif (bold becomes the medium weight, the way SF Pro uses Semibold rather than heavy bold).
     * Brand faces (the script logo, glyph initials) are left alone. Cheap and idempotent, so it can run on every layout pass.
     */
    public static void appleFonts(View v) {
        if (v == null) return;
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            Typeface tf = t.getTypeface();
            if (tf == null || tf == Typeface.DEFAULT || tf == Typeface.SANS_SERIF) t.setTypeface(TEXT);
            else if (tf == Typeface.DEFAULT_BOLD) t.setTypeface(MEDIUM);
            else if (tf == Typeface.SERIF && !(v instanceof android.widget.EditText)) t.setTypeface(MEDIUM);
        }
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) appleFonts(g.getChildAt(i)); }
    }

    public static final Typeface TEXT = Typeface.create(SuiteStyle.FONT_TEXT, Typeface.NORMAL);
    public static final Typeface MEDIUM = Typeface.create(SuiteStyle.FONT_MEDIUM, Typeface.NORMAL);
    public static final Typeface LIGHT = Typeface.create(SuiteStyle.FONT_LIGHT, Typeface.NORMAL);

    /** Keeps a window's views on the Apple-style faces as they are added (dialogs, the main screen, floating windows). */
    public static void keepAppleFonts(final View root) {
        if (root == null) return;
        appleFonts(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> appleFonts(root));
    }
}
