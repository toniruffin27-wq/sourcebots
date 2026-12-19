package com.sourcebots.app;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import java.util.Random;

/**
 * Themed background (base gradient, haze, seeded starfield, sacred geometry, motifs) rendered ONCE into a
 * bitmap per size and drawn from that cache afterwards.
 */
public class Backdrop extends Drawable {
    public enum Kind { PLAIN, CHAT, LOCK }

    private final Theme t;
    private final Kind kind;
    private final float density;
    private final MotifSet motifs;
    private Bitmap cache;
    /** v0.8.14: counter-rotating metallic gold Sri Yantra + Star Tetrahedrons drawn live over the cached gradient. */
    private final long startMs = SystemClock.uptimeMillis();
    private final Path tri = new Path();
    private final Runnable tick = this::invalidateSelf;
    private boolean animating = true;

    public Backdrop(Theme t, Kind kind, float density, MotifSet motifs) {
        this.t = t; this.kind = kind; this.density = density; this.motifs = motifs;
    }

    @Override protected void onBoundsChange(Rect b) { super.onBoundsChange(b); }

    private void render(int w, int h) {
        if (cache != null) cache.recycle();
        cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(cache);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, h, t.sky, t.skyPos, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        float r = Math.max(w, h);
        p.setShader(new RadialGradient(w * 0.15f, h * 0.2f, r * 0.6f, t.hazeA, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(new RadialGradient(w * 0.9f, h * 0.75f, r * 0.55f, t.hazeB, 0x00000000, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);
        p.setShader(null);
        Random rnd = new Random(20261114L);
        int stars = (int) (w * (long) h / ((t.night ? 520 : 900) * density * density));   // v4.5: denser night sky
        for (int i = 0; i < stars; i++) {
            float x = rnd.nextFloat() * w, y = rnd.nextFloat() * h;
            float size = (rnd.nextFloat() < 0.9f ? 0.5f + rnd.nextFloat() * 0.7f : 1.2f + rnd.nextFloat()) * density;
            if (t.night && rnd.nextFloat() < 0.04f) {   // a few brighter stars with a soft glow
                Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.setShader(new RadialGradient(x, y, size * 5f, 0x55FFFFFF & 0x55FFFFFF | 0x00E6CB8A, 0x00000000, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, size * 5f, g);
            }
            int alpha = t.night ? 60 + rnd.nextInt(196) : 50 + rnd.nextInt(150);
            int base = rnd.nextFloat() < (t.night ? 0.25f : 0.5f) ? t.starB : t.starA;
            p.setColor((alpha << 24) | (base & 0xFFFFFF));
            c.drawCircle(x, y, size, p);
        }
        Rect full = new Rect(0, 0, w, h);
        if (kind == Kind.CHAT) {
            if (motifs != null) motifs.drawChat(c, w, h, stroke(t.motifAlpha), density);
        } else if (kind == Kind.LOCK) {
            // v0.8.11 Part 9: soft light peach at the bottom of the lock gradient (Great Source AI lock style)
            float top = h * SuiteStyle.LOCK_PEACH_FROM; int peach = SuiteStyle.lockPeach(t.night);
            Paint pe = new Paint(Paint.ANTI_ALIAS_FLAG);
            pe.setShader(new LinearGradient(0, top, 0, h, new int[]{peach & 0x00FFFFFF, peach}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, top, w, h, pe);
            if (motifs != null) motifs.drawLock(c, w, h, stroke(t.motifAlpha * 1.4f), density);
        }
    }

    private Paint stroke(float alpha) {
        Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeWidth(0.9f * density);
        s.setColor(((int) (Math.min(1f, alpha) * 255) << 24) | t.lineRgb);
        return s;
    }

    private static void draw(Canvas c, Rect b, Drawable d) { d.setBounds(b); d.draw(c); }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        if (cache == null || cache.getWidth() != b.width() || cache.getHeight() != b.height()) render(b.width(), b.height());
        canvas.drawBitmap(cache, b.left, b.top, null);
        drawRotatingGeometry(canvas, b);
        if (animating && isVisible()) {
            unscheduleSelf(tick);
            scheduleSelf(tick, SystemClock.uptimeMillis() + 8);   // ~120 Hz on Tab S11 (60 Hz panels fall back smoothly)
        }
    }

    @Override public boolean setVisible(boolean visible, boolean restart) {
        boolean changed = super.setVisible(visible, restart);
        if (!visible) unscheduleSelf(tick); else if (animating) { unscheduleSelf(tick); scheduleSelf(tick, SystemClock.uptimeMillis() + 8); }
        return changed;
    }

    /** Turns the background rotation on or off (e.g. when the system disables animations). */
    public void setAnimating(boolean on) { animating = on; if (!on) unscheduleSelf(tick); invalidateSelf(); }

    private void drawRotatingGeometry(Canvas canvas, Rect b) {
        float w = b.width(), h = b.height(), m = Math.min(w, h);
        float sec = (SystemClock.uptimeMillis() - startMs) / 1000f;
        float cw = (sec * 6f) % 360f;        // clockwise
        float ccw = (-sec * 4.5f) % 360f;    // counterclockwise
        int alpha = t.night ? 80 : 70;       // subtle gleam: foreground cards and text stay crisp
        int alphaThin = t.night ? 60 : 52;

        Paint gold = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        gold.setStyle(Paint.Style.STROKE);
        gold.setStrokeWidth(1.6f * density);
        gold.setStrokeJoin(Paint.Join.ROUND);
        gold.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[]{0xFFE6CB8A, 0xFFD4AF5A, 0xFFC69D45, 0xFFE6CB8A, 0xFFC69D45}, null, Shader.TileMode.MIRROR));
        gold.setAlpha(alpha);
        Paint thin = new Paint(gold);
        thin.setStrokeWidth(1.0f * density);
        thin.setAlpha(alphaThin);

        // 1. Sri Yantra, upper-right: outer rings + lotus spokes clockwise, interlocking triangles counterclockwise
        drawSriYantra(canvas, b.left + w * 0.74f, b.top + h * (kind == Kind.LOCK ? 0.30f : 0.33f), m * 0.25f, cw, ccw, gold, thin);
        // 2. Star Tetrahedron (Merkaba), lower-left: one tetrahedron clockwise, the other counterclockwise
        drawStarTetrahedron(canvas, b.left + w * 0.22f, b.top + h * 0.74f, m * 0.17f, ccw * 1.15f, cw * 0.9f, gold, thin);
        // 3. Smaller tetrahedron, lower-right accent
        drawStarTetrahedron(canvas, b.left + w * 0.88f, b.top + h * 0.84f, m * 0.085f, cw * 1.4f, ccw * 1.3f, gold, thin);
        // 4. Small tetrahedron, upper-left accent
        drawStarTetrahedron(canvas, b.left + w * 0.14f, b.top + h * 0.20f, m * 0.07f, ccw * 1.6f, cw * 1.2f, gold, thin);
    }

    private void drawSriYantra(Canvas c, float cx, float cy, float r, float cwDeg, float ccwDeg, Paint gold, Paint thin) {
        c.save();
        c.translate(cx, cy);
        c.rotate(cwDeg);
        c.drawCircle(0, 0, r, gold);
        c.drawCircle(0, 0, r * 0.88f, thin);
        for (int i = 0; i < 16; i++) {
            double a = Math.toRadians(i * 22.5);
            c.drawLine((float) (Math.cos(a) * r * 0.88f), (float) (Math.sin(a) * r * 0.88f), (float) (Math.cos(a) * r), (float) (Math.sin(a) * r), thin);
        }
        c.drawCircle(0, 0, r * 0.80f, thin);
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45 + 22.5);
            c.drawLine((float) (Math.cos(a) * r * 0.80f), (float) (Math.sin(a) * r * 0.80f), (float) (Math.cos(a) * r * 0.88f), (float) (Math.sin(a) * r * 0.88f), thin);
        }
        c.restore();

        c.save();
        c.translate(cx, cy);
        c.rotate(ccwDeg);
        for (float s : new float[]{0.74f, 0.58f, 0.42f, 0.26f}) triangle(c, r * s, true, gold);
        c.restore();

        c.save();
        c.translate(cx, cy);
        c.rotate(cwDeg * 0.8f);
        for (float s : new float[]{0.72f, 0.56f, 0.40f, 0.25f, 0.13f}) triangle(c, r * s, false, thin);
        Paint dot = new Paint(gold); dot.setStyle(Paint.Style.FILL);
        c.drawCircle(0, 0, Math.max(2f * density, r * 0.025f), dot);
        c.restore();
    }

    private void drawStarTetrahedron(Canvas c, float cx, float cy, float r, float degA, float degB, Paint gold, Paint thin) {
        c.save();
        c.translate(cx, cy);
        c.rotate(degA);
        triangle(c, r, true, gold);
        for (int i = 0; i < 3; i++) {   // 3D tetrahedron struts from the centre to each vertex
            double a = Math.toRadians(-90 + i * 120);
            c.drawLine(0, 0, (float) (Math.cos(a) * r), (float) (Math.sin(a) * r), thin);
        }
        c.restore();

        c.save();
        c.translate(cx, cy);
        c.rotate(degB);
        triangle(c, r, false, gold);
        c.drawCircle(0, 0, r * 0.5f, thin);
        c.restore();
    }

    private void triangle(Canvas c, float r, boolean up, Paint p) {
        tri.reset();
        float start = up ? -90f : 90f;
        for (int i = 0; i < 3; i++) {
            double a = Math.toRadians(start + i * 120f);
            float x = (float) (Math.cos(a) * r), y = (float) (Math.sin(a) * r);
            if (i == 0) tri.moveTo(x, y); else tri.lineTo(x, y);
        }
        tri.close();
        c.drawPath(tri, p);
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
