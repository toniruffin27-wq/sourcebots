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
import android.graphics.drawable.Drawable;

import java.util.Random;

/**
 * v0.8.15: Kate-approved v7 background. Velvety matte gold at the top fading through champagne-gold and
 * light-to-dark matte peach (zero blue), haze, a fine gold starfield, and the six CRISP STATIC fine-line
 * engraved gold sacred-geometry symbols (Flower of Life, Seed of Life, Metatron's Cube, Sri Yantra,
 * 3D Star Tetrahedron, 3D Icosahedron). Everything is rendered ONCE into a bitmap per size: no rotation,
 * no per-frame animation.
 */
public class Backdrop extends Drawable {
    public enum Kind { PLAIN, CHAT, LOCK }

    private final Theme t;
    private final Kind kind;
    private final float density;
    private final MotifSet motifs;
    private Bitmap cache;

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
        int stars = (int) (w * (long) h / ((t.night ? 520 : 900) * density * density));
        for (int i = 0; i < stars; i++) {
            float x = rnd.nextFloat() * w, y = rnd.nextFloat() * h;
            float size = (rnd.nextFloat() < 0.9f ? 0.5f + rnd.nextFloat() * 0.7f : 1.2f + rnd.nextFloat()) * density;
            if (t.night && rnd.nextFloat() < 0.04f) {   // a few brighter stars with a soft warm gold glow
                Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.setShader(new RadialGradient(x, y, size * 5f, 0x55E2BE62, 0x00000000, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, size * 5f, g);
            }
            int alpha = t.night ? 60 + rnd.nextInt(196) : 40 + rnd.nextInt(110);
            int base = rnd.nextFloat() < (t.night ? 0.25f : 0.5f) ? t.starB : t.starA;
            p.setColor((alpha << 24) | (base & 0xFFFFFF));
            c.drawCircle(x, y, size, p);
        }
        if (kind == Kind.CHAT) {
            if (motifs != null) motifs.drawChat(c, w, h, stroke(t.motifAlpha), density);
        } else if (kind == Kind.LOCK) {
            // soft peach finish at the bottom of the lock gradient, matching the v7 bottom stop
            float top = h * SuiteStyle.LOCK_PEACH_FROM; int peach = SuiteStyle.lockPeach(t.night);
            Paint pe = new Paint(Paint.ANTI_ALIAS_FLAG);
            pe.setShader(new LinearGradient(0, top, 0, h, new int[]{peach & 0x00FFFFFF, peach}, null, Shader.TileMode.CLAMP));
            c.drawRect(0, top, w, h, pe);
            if (motifs != null) motifs.drawLock(c, w, h, stroke(t.motifAlpha * 1.4f), density);
        }
        // v0.8.15: the six crisp static engraved gold symbols, baked into the cache (drawn on top, never rotated)
        new SacredGeometry(density, t.night).drawAll(c, w, h);
    }

    private Paint stroke(float alpha) {
        Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeWidth(0.9f * density);
        s.setColor(((int) (Math.min(1f, alpha) * 255) << 24) | t.lineRgb);
        return s;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        if (b.width() <= 0 || b.height() <= 0) return;
        if (cache == null || cache.getWidth() != b.width() || cache.getHeight() != b.height()) render(b.width(), b.height());
        canvas.drawBitmap(cache, b.left, b.top, null);
    }

    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.OPAQUE; }
}
