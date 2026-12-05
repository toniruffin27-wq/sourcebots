package com.sourcebots.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;

import java.io.File;

/** A bot's round avatar: one of the app's own glyphs on a jewel-colour disc with a gold rim, or her own photo. */
final class Avatar extends Drawable {
    static final String[] GLYPHS = {"star", "sun", "moon", "crown", "quill", "gem", "seed", "hexagram", "flower", "metatron", "yantra", "initial"};
    static final String[] GLYPH_NAMES = {"Star", "Sun", "Moon", "Crown", "Quill", "Gem", "Seed of life", "Hexagram", "Flower of life", "Metatron", "Sri yantra", "First letter"};
    static final String[] COLORS = {"gold", "ivory", "navy", "amethyst", "emerald", "ruby", "bronze", "onyx"};
    static final String[] COLOR_NAMES = {"Gold", "Ivory", "Navy", "Amethyst", "Emerald", "Ruby", "Bronze", "Onyx"};
    private static final int[][] FILLS = {
            {0xFFF3D27A, 0xFFB8902E}, {0xFFFFFDF8, 0xFFF3E2B3}, {0xFF1A2C66, 0xFF060B22}, {0xFF6E2CA0, 0xFF2E0F4A},
            {0xFF2A8A60, 0xFF0F3E2A}, {0xFFA8321C, 0xFF4A1208}, {0xFFB5862E, 0xFF6E5210}, {0xFF2A2A33, 0xFF050508}};

    // v0.6 shapes + free colour
    static final String[] SHAPES = {"circle", "rounded", "hexagon", "diamond", "star", "octagon", "shield", "triangle"};
    static final String[] SHAPE_NAMES = {"Circle", "Rounded square", "Hexagon", "Diamond", "Star", "Octagon", "Shield", "Triangle"};
    static final String[] PRESET_HEX = {"#D4AF37", "#E8C872", "#1A2C66", "#6E2CA0", "#2A8A60", "#A8321C", "#C2185B", "#00838F", "#EF6C00", "#455A64", "#F5F5F5", "#111111"};

    /** "#RRGGBB" (exactly 6 hex digits) or null. */
    static Integer parseHex(String h) {
        if (h == null) return null;
        String t = h.trim();
        if (!t.matches("#?[0-9A-Fa-f]{6}")) return null;
        return 0xFF000000 | Integer.parseInt(t.replace("#", ""), 16);
    }
    static int shade(int c, float f) {
        int r = Math.min(255, Math.max(0, (int) (((c >> 16) & 255) * f))), g = Math.min(255, Math.max(0, (int) (((c >> 8) & 255) * f))), b = Math.min(255, Math.max(0, (int) ((c & 255) * f)));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
    static boolean light(int c) { return (0.299 * ((c >> 16) & 255) + 0.587 * ((c >> 8) & 255) + 0.114 * (c & 255)) > 150; }

    static android.graphics.Path shapePath(String shape, float cx, float cy, float r) {
        android.graphics.Path p = new android.graphics.Path();
        String s = shape == null ? "circle" : shape;
        switch (s) {
            case "rounded": p.addRoundRect(new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r), r * 0.32f, r * 0.32f, android.graphics.Path.Direction.CW); break;
            case "hexagon": poly(p, cx, cy, r, 6, -90); break;
            case "octagon": poly(p, cx, cy, r, 8, -67.5f); break;
            case "diamond": poly(p, cx, cy, r, 4, -90); break;
            case "triangle": poly(p, cx, cy + r * 0.15f, r * 1.1f, 3, -90); break;
            case "star": {
                for (int i = 0; i < 10; i++) { double a = Math.toRadians(-90 + i * 36); float rr = i % 2 == 0 ? r : r * 0.5f; float x = cx + (float) (rr * Math.cos(a)), y = cy + (float) (rr * Math.sin(a)); if (i == 0) p.moveTo(x, y); else p.lineTo(x, y); }
                p.close(); break;
            }
            case "shield": {
                p.moveTo(cx - r * 0.85f, cy - r * 0.85f); p.lineTo(cx + r * 0.85f, cy - r * 0.85f); p.lineTo(cx + r * 0.85f, cy - r * 0.05f);
                p.quadTo(cx + r * 0.8f, cy + r * 0.7f, cx, cy + r); p.quadTo(cx - r * 0.8f, cy + r * 0.7f, cx - r * 0.85f, cy - r * 0.05f); p.close(); break;
            }
            default: p.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
        }
        return p;
    }
    private static void poly(android.graphics.Path p, float cx, float cy, float r, int n, float startDeg) {
        for (int i = 0; i < n; i++) { double a = Math.toRadians(startDeg + i * 360.0 / n); float x = cx + (float) (r * Math.cos(a)), y = cy + (float) (r * Math.sin(a)); if (i == 0) p.moveTo(x, y); else p.lineTo(x, y); }
        p.close();
    }

    static String glyphName(String g) { for (int i = 0; i < GLYPHS.length; i++) if (GLYPHS[i].equals(g)) return GLYPH_NAMES[i]; return "Star"; }
    static String colorName(String c) { for (int i = 0; i < COLORS.length; i++) if (COLORS[i].equals(c)) return COLOR_NAMES[i]; return "Gold"; }
    static int[] fill(String color) { for (int i = 0; i < COLORS.length; i++) if (COLORS[i].equals(color)) return FILLS[i]; return FILLS[0]; }
    /** Gold on dark discs, deep bronze on the light ones. */
    static int ink(String color) { return "gold".equals(color) || "ivory".equals(color) ? 0xFF3B2707 : 0xFFF3D27A; }

    private final String glyph, color, initial;
    private String shape = "circle"; private Integer hexColor = null;
    Avatar withLook(String shape, String hex) { this.shape = shape == null || shape.isEmpty() ? "circle" : shape; this.hexColor = parseHex(hex); return this; }
    private final float density;
    private final Typeface serif;
    private Bitmap photo;

    Avatar(String glyph, String color, String name, File photoFile, float density, Typeface serif) {
        this.glyph = glyph; this.color = color; this.density = density; this.serif = serif;
        this.initial = name == null || name.trim().isEmpty() ? "?" : name.trim().substring(0, 1).toUpperCase();
        if (photoFile != null && photoFile.exists()) photo = BitmapFactory.decodeFile(photoFile.getAbsolutePath());
    }

    static Avatar of(Store.Bot b, Store s, float density, Typeface serif) {
        return new Avatar(b.glyph, b.color, b.name, b.photo == null ? null : s.avatarFile(b.photo), density, serif).withLook(b.shape, b.hex);
    }

    static String describe(Store.Bot b) {
        return b.photo != null ? "Avatar: your photo" : "Avatar: " + glyphName(b.glyph) + " on " + colorName(b.color);
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float size = Math.min(b.width(), b.height()), cx = b.exactCenterX(), cy = b.exactCenterY(), r = size / 2f - density;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        android.graphics.Path sp = shapePath(shape, cx, cy, r);
        if (photo != null) {
            BitmapShader sh = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            android.graphics.Matrix m = new android.graphics.Matrix();
            float sc = (2 * r) / Math.min(photo.getWidth(), photo.getHeight());
            m.setScale(sc, sc);
            m.postTranslate(cx - photo.getWidth() * sc / 2f, cy - photo.getHeight() * sc / 2f);
            sh.setLocalMatrix(m);
            p.setShader(sh);
            c.drawPath(sp, p);
        } else {
            int[] f = hexColor != null ? new int[]{shade(hexColor, 1.25f), shade(hexColor, 0.6f)} : fill(color);
            p.setShader(new LinearGradient(cx - r, cy - r, cx + r, cy + r, f[0], f[1], Shader.TileMode.CLAMP));
            c.drawPath(sp, p);
            p.setShader(null);
            int ink = hexColor != null ? (light(hexColor) ? 0xFF3B2707 : 0xFFF3D27A) : ink(color);
            Rect inner = new Rect((int) (cx - r * 0.78f), (int) (cy - r * 0.78f), (int) (cx + r * 0.78f), (int) (cy + r * 0.78f));
            Sacred.Kind k = null;
            if ("seed".equals(glyph)) k = Sacred.Kind.SEED_OF_LIFE;
            else if ("hexagram".equals(glyph)) k = Sacred.Kind.HEXAGRAM;
            else if ("flower".equals(glyph)) k = Sacred.Kind.FLOWER_OF_LIFE;
            else if ("metatron".equals(glyph)) k = Sacred.Kind.METATRON;
            else if ("yantra".equals(glyph)) k = Sacred.Kind.SRI_YANTRA;
            if (k != null) {
                Sacred.Art a = new Sacred.Art(k, 1f, Sacred.Place.CENTER, 0.95f, density, Math.max(1f, size / (40f * density)), ink & 0xFFFFFF);
                a.setBounds(inner); a.draw(c);
            } else {
                String t;
                switch (glyph) {
                    case "sun": t = "\u2609"; break;
                    case "moon": t = "\u263D"; break;
                    case "crown": t = "\u265B"; break;
                    case "quill": t = "\u270E"; break;
                    case "gem": t = "\u2756"; break;
                    case "initial": t = initial; break;
                    default: t = "\u2726";
                }
                if (!"initial".equals(glyph)) t = t + "\uFE0E";
                Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
                tp.setColor(ink);
                tp.setTextAlign(Paint.Align.CENTER);
                tp.setTypeface("initial".equals(glyph) && serif != null ? serif : Typeface.DEFAULT);
                tp.setTextSize(r * ("initial".equals(glyph) ? 1.15f : 1.05f));
                Paint.FontMetrics fm = tp.getFontMetrics();
                c.drawText(t, cx, cy - (fm.ascent + fm.descent) / 2f, tp);
            }
        }
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, 1.5f * density));
        rim.setColor(0xFFD4AF37);
        c.drawPath(sp, rim);
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter cf) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
