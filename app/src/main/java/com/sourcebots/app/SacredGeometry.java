package com.sourcebots.app;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * v0.8.15: crisp STATIC fine-line engraved gold sacred geometry for the v7 background (no rotation, no animation).
 * Six symbols, laid out like Kate's approved v7 preview:
 *   Flower of Life (19 circles, upper-left), Seed of Life (top-centre), Metatron's Cube (upper-right),
 *   Sri Yantra centrepiece (9 interlocking triangles, 16- and 8-petal lotus, bindu),
 *   3D Star Tetrahedron / Merkaba (lower-left), 3D Icosahedron (lower-right), plus a small Seed of Life at the bottom.
 * Engraved look: a fine deep-gold line (#7D5512) offset down-right, the main gold line (#A47620),
 * and a bright highlight (#E2BE62) offset up-left, all anti-aliased.
 */
final class SacredGeometry {
    private SacredGeometry() { density = 1f; night = false; }

    static final int DEEP = 0x7D5512, MAIN = 0xA47620, BRIGHT = 0xE2BE62;

    private final float density;
    private final boolean night;
    private final Paint deep = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint main = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint hi = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    SacredGeometry(float density, boolean night) {
        this.density = density;
        this.night = night;
        for (Paint p : new Paint[]{deep, main, hi}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        deep.setStrokeWidth(1.15f * density);
        main.setStrokeWidth(1.05f * density);
        hi.setStrokeWidth(0.7f * density);
        deep.setColor(((night ? 0xB0 : 0x78) << 24) | DEEP);
        main.setColor(((night ? 0xE6 : 0xC8) << 24) | MAIN);
        hi.setColor(((night ? 0xD0 : 0xA8) << 24) | BRIGHT);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(((night ? 0xF0 : 0xE0) << 24) | DEEP);
    }

    /** Draws all six static symbols over a background of size w x h. */
    void drawAll(Canvas c, float w, float h) {
        float m = Math.min(w, h);
        boolean wide = w > h * 1.15f;
        if (!wide) {
            flowerOfLife(c, w * 0.20f, h * 0.185f, m * 0.135f);
            seedOfLife(c, w * 0.50f, h * 0.105f, m * 0.058f);
            metatron(c, w * 0.80f, h * 0.195f, m * 0.105f);
            sriYantra(c, w * 0.50f, h * 0.47f, m * 0.31f);
            merkaba(c, w * 0.20f, h * 0.775f, m * 0.135f);
            icosahedron(c, w * 0.785f, h * 0.775f, m * 0.125f);
            seedOfLife(c, w * 0.50f, h * 0.905f, m * 0.05f);
        } else {
            flowerOfLife(c, w * 0.12f, h * 0.24f, m * 0.15f);
            seedOfLife(c, w * 0.36f, h * 0.13f, m * 0.065f);
            metatron(c, w * 0.88f, h * 0.25f, m * 0.12f);
            sriYantra(c, w * 0.50f, h * 0.50f, m * 0.36f);
            merkaba(c, w * 0.13f, h * 0.76f, m * 0.15f);
            icosahedron(c, w * 0.87f, h * 0.76f, m * 0.14f);
            seedOfLife(c, w * 0.62f, h * 0.88f, m * 0.055f);
        }
    }

    // ---------- engraved stroke helpers (shadow, main, highlight) ----------
    private void line(Canvas c, float x1, float y1, float x2, float y2) {
        float o = 0.55f * density;
        c.drawLine(x1 + o, y1 + o, x2 + o, y2 + o, deep);
        c.drawLine(x1, y1, x2, y2, main);
        c.drawLine(x1 - o * 0.6f, y1 - o * 0.6f, x2 - o * 0.6f, y2 - o * 0.6f, hi);
    }

    private void circle(Canvas c, float cx, float cy, float r) {
        float o = 0.55f * density;
        c.drawCircle(cx + o, cy + o, r, deep);
        c.drawCircle(cx, cy, r, main);
        c.drawCircle(cx - o * 0.6f, cy - o * 0.6f, r, hi);
    }

    private void drawPath(Canvas c, Path p) {
        float o = 0.55f * density;
        c.save(); c.translate(o, o); c.drawPath(p, deep); c.restore();
        c.drawPath(p, main);
        c.save(); c.translate(-o * 0.6f, -o * 0.6f); c.drawPath(p, hi); c.restore();
    }

    // ---------- symbols ----------
    /** 19 circles: centre, ring of 6, ring of 12, enclosed by one outer circle. */
    void flowerOfLife(Canvas c, float cx, float cy, float R) {
        float r = R / 3f;
        circle(c, cx, cy, r);
        for (int k = 0; k < 6; k++) {
            double a = Math.toRadians(60 * k);
            circle(c, cx + (float) (r * Math.cos(a)), cy + (float) (r * Math.sin(a)), r);
        }
        for (int k = 0; k < 6; k++) {
            double a = Math.toRadians(60 * k);
            circle(c, cx + (float) (2 * r * Math.cos(a)), cy + (float) (2 * r * Math.sin(a)), r);
            double a2 = Math.toRadians(60 * k + 30);
            circle(c, cx + (float) (Math.sqrt(3) * r * Math.cos(a2)), cy + (float) (Math.sqrt(3) * r * Math.sin(a2)), r);
        }
        circle(c, cx, cy, R);
        circle(c, cx, cy, R * 1.06f);
    }

    /** 7 circles: centre + 6 around it, inside an outer circle. */
    void seedOfLife(Canvas c, float cx, float cy, float R) {
        float r = R / 2f;
        circle(c, cx, cy, r);
        for (int k = 0; k < 6; k++) {
            double a = Math.toRadians(60 * k - 90);
            circle(c, cx + (float) (r * Math.cos(a)), cy + (float) (r * Math.sin(a)), r);
        }
        circle(c, cx, cy, R * 1.04f);
    }

    /** Metatron's Cube: 13 circles (Fruit of Life) with every centre joined, inside two hexagons. */
    void metatron(Canvas c, float cx, float cy, float R) {
        float s = R * 0.36f;          // spacing between neighbouring centres
        float cr = s * 0.30f;         // small circle radius
        float[] xs = new float[13], ys = new float[13];
        xs[0] = cx; ys[0] = cy;
        for (int k = 0; k < 6; k++) {
            double a = Math.toRadians(60 * k - 90);
            xs[1 + k] = cx + (float) (s * Math.cos(a)); ys[1 + k] = cy + (float) (s * Math.sin(a));
            xs[7 + k] = cx + (float) (2 * s * Math.cos(a)); ys[7 + k] = cy + (float) (2 * s * Math.sin(a));
        }
        for (int i = 0; i < 13; i++) for (int j = i + 1; j < 13; j++) line(c, xs[i], ys[i], xs[j], ys[j]);
        for (int i = 0; i < 13; i++) circle(c, xs[i], ys[i], cr);
        hexagon(c, cx, cy, 2 * s + cr * 1.4f, -90);
        hexagon(c, cx, cy, 2 * s + cr * 2.4f, -90);
    }

    private void hexagon(Canvas c, float cx, float cy, float r, float startDeg) {
        path.reset();
        for (int k = 0; k < 6; k++) {
            double a = Math.toRadians(startDeg + 60 * k);
            float x = cx + (float) (r * Math.cos(a)), y = cy + (float) (r * Math.sin(a));
            if (k == 0) path.moveTo(x, y); else path.lineTo(x, y);
        }
        path.close();
        drawPath(c, path);
    }

    /**
     * Sri Yantra centrepiece: 4 upward + 5 downward interlocking triangles around the bindu,
     * inner circle, 8-petal and 16-petal lotus rings, outer rings.
     */
    void sriYantra(Canvas c, float cx, float cy, float S) {
        float R = S / 2.25f;
        // {base offset, apex offset, half-width factor}; downward triangles have the base above the apex
        float[][] down = {{-0.80f, 0.98f, 1f}, {-0.60f, 0.74f, 0.92f}, {-0.36f, 0.56f, 0.80f}, {-0.16f, 0.40f, 0.66f}, {0.02f, 0.24f, 0.36f}};
        float[][] up = {{0.80f, -0.98f, 1f}, {0.58f, -0.72f, 0.92f}, {0.40f, -0.50f, 0.80f}, {0.22f, -0.30f, 0.62f}};
        for (float[][] set : new float[][][]{down, up}) {
            for (float[] t : set) {
                float by = cy + t[0] * R, ay = cy + t[1] * R;
                float hw = (float) Math.sqrt(Math.max(0, 1 - t[0] * t[0])) * t[2] * R;
                path.reset();
                path.moveTo(cx - hw, by); path.lineTo(cx + hw, by); path.lineTo(cx, ay); path.close();
                drawPath(c, path);
            }
        }
        float o = 0.55f * density;
        c.drawCircle(cx + o, cy + o, Math.max(1.6f * density, R * 0.035f), fill);
        c.drawCircle(cx, cy, Math.max(1.6f * density, R * 0.035f), fill);
        // rings and lotus
        circle(c, cx, cy, R * 1.08f);
        petals(c, cx, cy, R * 1.08f, R * 1.30f, 8);
        circle(c, cx, cy, R * 1.30f);
        petals(c, cx, cy, R * 1.30f, R * 1.52f, 16);
        circle(c, cx, cy, R * 1.52f);
        circle(c, cx, cy, R * 1.62f);
        circle(c, cx, cy, R * 1.72f);
    }

    /** Lotus petals as pointed arcs between radius r0 and r1. */
    private void petals(Canvas c, float cx, float cy, float r0, float r1, int n) {
        double step = 2 * Math.PI / n;
        for (int k = 0; k < n; k++) {
            double a0 = k * step - Math.PI / 2, a1 = a0 + step, am = (a0 + a1) / 2;
            float x0 = cx + (float) (r0 * Math.cos(a0)), y0 = cy + (float) (r0 * Math.sin(a0));
            float x1 = cx + (float) (r0 * Math.cos(a1)), y1 = cy + (float) (r0 * Math.sin(a1));
            float tx = cx + (float) (r1 * Math.cos(am)), ty = cy + (float) (r1 * Math.sin(am));
            // rounded lotus petal: controls lie beside the tip along the tangent, so the tip is a soft scallop
            double tang = am + Math.PI / 2;
            float wdt = (r1 - r0) * 0.9f;
            float c1x = tx + (float) (wdt * Math.cos(tang + Math.PI)), c1y = ty + (float) (wdt * Math.sin(tang + Math.PI));
            float c2x = tx + (float) (wdt * Math.cos(tang)), c2y = ty + (float) (wdt * Math.sin(tang));
            path.reset();
            path.moveTo(x0, y0);
            path.quadTo(c1x, c1y, tx, ty);
            path.quadTo(c2x, c2y, x1, y1);
            drawPath(c, path);
        }
    }

    /** 3D Star Tetrahedron (Merkaba): upward + downward tetrahedron drawn in perspective with apex struts. */
    void merkaba(Canvas c, float cx, float cy, float R) {
        tetra(c, cx, cy, R, true);
        tetra(c, cx, cy, R * 0.96f, false);
        circle(c, cx, cy, R * 1.12f);
    }

    private void tetra(Canvas c, float cx, float cy, float R, boolean up) {
        // front face triangle + back apex, giving a 3D tetrahedron
        float sgn = up ? 1f : -1f;
        float ax = cx, ay = cy - sgn * R;                          // top (or bottom) apex
        float bx = cx - R * 0.86f, by = cy + sgn * R * 0.50f;      // left base
        float dx = cx + R * 0.86f, dy = cy + sgn * R * 0.50f;      // right base
        float kx = cx + R * 0.10f, ky = cy + sgn * R * 0.02f;      // back vertex
        line(c, ax, ay, bx, by); line(c, bx, by, dx, dy); line(c, dx, dy, ax, ay);
        line(c, ax, ay, kx, ky); line(c, bx, by, kx, ky); line(c, dx, dy, kx, ky);
    }

    /** 3D Icosahedron in projection: outer hexagon, inner triangles, vertex-to-vertex chords and a surrounding circle. */
    void icosahedron(Canvas c, float cx, float cy, float R) {
        float[] xs = new float[6], ys = new float[6];
        for (int k = 0; k < 6; k++) {
            double a = Math.toRadians(60 * k - 90);
            xs[k] = cx + (float) (R * Math.cos(a)); ys[k] = cy + (float) (R * Math.sin(a));
        }
        for (int k = 0; k < 6; k++) line(c, xs[k], ys[k], xs[(k + 1) % 6], ys[(k + 1) % 6]);
        // inner triangle (front face) and inner inverted triangle (back face)
        for (int t = 0; t < 2; t++) {
            path.reset();
            for (int k = 0; k < 3; k++) {
                double a = Math.toRadians(120 * k + (t == 0 ? -90 : 90));
                float rr = R * 0.56f;
                float x = cx + (float) (rr * Math.cos(a)), y = cy + (float) (rr * Math.sin(a));
                if (k == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
            drawPath(c, path);
        }
        // chords from outer vertices to the inner triangles' vertices (icosahedron edges)
        for (int k = 0; k < 6; k++) {
            int t = k % 2;
            for (int j = 0; j < 3; j++) {
                double a = Math.toRadians(120 * j + (t == 0 ? -90 : 90));
                float rr = R * 0.56f;
                float ix = cx + (float) (rr * Math.cos(a)), iy = cy + (float) (rr * Math.sin(a));
                if (Math.hypot(ix - xs[k], iy - ys[k]) < R * 0.95f) line(c, xs[k], ys[k], ix, iy);
            }
        }
        circle(c, cx, cy, R * 1.14f);
    }
}
