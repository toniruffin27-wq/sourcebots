package com.sourcebots.app;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;

/**
 * v0.8.6: Apple-style rounded shape with a crisp metallic gold trim. The trim is a real multi-stop gradient stroke
 * (#F4F8F6 -> #FFF0B8 -> #A9B8B2 -> #7E8C87) drawn with an anti-aliased Paint at the screen's full density (vector, so it
 * stays sharp on the Tab S11's high-DPI display and on 4K captures), plus a thin inner highlight. Fill may be one colour
 * or a top-to-bottom gradient; a transparent fill gives a trim-only frame.
 */
public final class GoldTrim extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint trim = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint hi = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] fillColors;
    private final float radius, stroke, hiStroke;
    private final RectF r = new RectF();
    private int alpha = 255;

    public GoldTrim(float density, int[] fillColors, float radiusDp, float strokeDp) {
        this.fillColors = fillColors == null || fillColors.length == 0 ? new int[]{0} : fillColors.clone();
        this.radius = radiusDp * density;
        this.stroke = Math.max(1f, strokeDp * density);
        this.hiStroke = Math.max(0.75f, SuiteStyle.TRIM_HIGHLIGHT_DP * density);
        fill.setStyle(Paint.Style.FILL);
        trim.setStyle(Paint.Style.STROKE); trim.setStrokeWidth(stroke); trim.setStrokeJoin(Paint.Join.ROUND);
        hi.setStyle(Paint.Style.STROKE); hi.setStrokeWidth(hiStroke); hi.setColor(SuiteStyle.TRIM_HIGHLIGHT);
    }

    public static GoldTrim of(float density, int fill, float radiusDp) { return new GoldTrim(density, new int[]{fill}, radiusDp, SuiteStyle.TRIM_DP); }

    /** A gold-trimmed background with a soft gold touch ripple (buttons, pills, rows). */
    public static Drawable pressable(float density, int[] fillColors, float radiusDp, float strokeDp) {
        return new RippleDrawable(ColorStateList.valueOf(0x40F4F8F6), new GoldTrim(density, fillColors, radiusDp, strokeDp), null);
    }

    @Override protected void onBoundsChange(Rect b) {
        super.onBoundsChange(b);
        trim.setShader(new LinearGradient(b.left, b.top, b.right * 0.15f + b.left * 0.85f, b.bottom, SuiteStyle.GOLD_TRIM, SuiteStyle.GOLD_TRIM_POS, Shader.TileMode.CLAMP));
        if (fillColors.length > 1) fill.setShader(new LinearGradient(0, b.top, 0, b.bottom, fillColors, null, Shader.TileMode.CLAMP));
        else { fill.setShader(null); fill.setColor(fillColors[0]); }
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        float maxR = Math.min(b.width(), b.height()) / 2f;
        float h = stroke / 2f;
        r.set(b.left + h, b.top + h, b.right - h, b.bottom - h);
        float rr = Math.min(radius, maxR) - h;
        if (fillColors.length > 1 || (fillColors[0] >>> 24) != 0) { fill.setAlpha(fillColors.length > 1 ? alpha : ((fillColors[0] >>> 24) * alpha) / 255); c.drawRoundRect(r, Math.max(0, rr), Math.max(0, rr), fill); }
        trim.setAlpha(alpha);
        c.drawRoundRect(r, Math.max(0, rr), Math.max(0, rr), trim);
        float ih = stroke + hiStroke / 2f;
        r.set(b.left + ih, b.top + ih, b.right - ih, b.bottom - ih);
        float ir = SuiteStyle.innerRadius(Math.min(radius, maxR), ih);
        hi.setAlpha((0x73 * alpha) / 255);
        if (r.width() > 0 && r.height() > 0) c.drawRoundRect(r, ir, ir, hi);
    }

    @Override public void getOutline(Outline o) { Rect b = getBounds(); o.setRoundRect(b, Math.min(radius, Math.min(b.width(), b.height()) / 2f)); o.setAlpha(1f); }
    @Override public void setAlpha(int a) { alpha = a; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter cf) { fill.setColorFilter(cf); trim.setColorFilter(cf); invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
