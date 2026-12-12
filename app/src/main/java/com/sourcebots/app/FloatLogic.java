package com.sourcebots.app;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.7.3 floating windows: pure geometry and stacking rules (no Android classes, unit-tested on a computer).
 * All sizes are pixels inside the app's own window area. Windows never leave the app (no drawing over other apps).
 */
final class FloatLogic {
    private FloatLogic() {}

    static final int MAX_WINDOWS = 8;

    static final class Box {
        int x, y, w, h;
        Box(int x, int y, int w, int h) { this.x = x; this.y = y; this.w = w; this.h = h; }
        Box copy() { return new Box(x, y, w, h); }
        @Override public String toString() { return x + "," + y + " " + w + "x" + h; }
    }

    /** Where window number n (0 = first open one) goes: a cascade from the top-left, wrapping back when it would run off. */
    static Box place(int n, int areaW, int areaH, int prefW, int prefH, int step, int minW, int minH) {
        int w = Math.max(Math.min(prefW, areaW), Math.min(minW, areaW));
        int h = Math.max(Math.min(prefH, areaH), Math.min(minH, areaH));
        int roomX = Math.max(0, areaW - w), roomY = Math.max(0, areaH - h);
        int slots = step <= 0 ? 1 : Math.max(1, Math.min(6, Math.min(roomX / step + 1, roomY / step + 1)));
        int k = Math.floorMod(n, slots);
        int span = (slots - 1) * Math.max(0, step);
        int x0 = Math.max(0, (roomX - span) / 2), y0 = Math.max(0, Math.min(roomY / 4, roomY - span));
        return new Box(Math.min(roomX, x0 + step * k), Math.min(roomY, y0 + step * k), w, h);
    }

    /**
     * Keeps a window reachable: at least `keep` pixels of its title bar stay inside the area on the left and right,
     * the title bar never goes above the top, and the title bar stays above the bottom edge. Size is cut to the area.
     */
    static Box clamp(Box b, int areaW, int areaH, int minW, int minH, int keep, int titleH) {
        Box r = b.copy();
        r.w = Math.max(Math.min(minW, areaW), Math.min(r.w, areaW));
        r.h = Math.max(Math.min(minH, areaH), Math.min(r.h, areaH));
        int k = Math.min(keep, r.w);
        r.x = Math.max(k - r.w, Math.min(r.x, areaW - k));
        r.y = Math.max(0, Math.min(r.y, Math.max(0, areaH - titleH)));
        return r;
    }

    /** Dragging by the title bar. */
    static Box drag(Box start, int dx, int dy, int areaW, int areaH, int minW, int minH, int keep, int titleH) {
        return clamp(new Box(start.x + dx, start.y + dy, start.w, start.h), areaW, areaH, minW, minH, keep, titleH);
    }

    /** Dragging the bottom-right corner. Never smaller than the minimum, never past the area's right or bottom edge. */
    static Box resize(Box start, int dw, int dh, int areaW, int areaH, int minW, int minH) {
        Box r = start.copy();
        int maxW = Math.max(Math.min(minW, areaW), areaW - Math.max(0, r.x));
        int maxH = Math.max(Math.min(minH, areaH), areaH - Math.max(0, r.y));
        r.w = Math.max(Math.min(minW, maxW), Math.min(start.w + dw, maxW));
        r.h = Math.max(Math.min(minH, maxH), Math.min(start.h + dh, maxH));
        return r;
    }

    /** Double-tap on the title bar: fill the area (with a margin). */
    static Box maximized(int areaW, int areaH, int margin) {
        int m = Math.max(0, Math.min(margin, Math.min(areaW, areaH) / 4));
        return new Box(m, m, Math.max(1, areaW - 2 * m), Math.max(1, areaH - 2 * m));
    }

    /** Front-to-back order of open windows by id. The last item is on top. */
    static final class Stack {
        final List<String> ids = new ArrayList<>();
        private final int max;
        Stack(int max) { this.max = Math.max(1, max); }

        /** Opens a new window on top. Returns the id of the oldest window that had to close to make room, or null. */
        String open(String id) {
            ids.remove(id);
            ids.add(id);
            if (ids.size() > max) return ids.remove(0);
            return null;
        }
        boolean front(String id) { if (!ids.remove(id)) return false; ids.add(id); return true; }
        boolean close(String id) { return ids.remove(id); }
        String top() { return ids.isEmpty() ? null : ids.get(ids.size() - 1); }
        int size() { return ids.size(); }
        int depth(String id) { int i = ids.indexOf(id); return i < 0 ? -1 : ids.size() - 1 - i; }   // 0 = on top
        List<String> clear() { List<String> all = new ArrayList<>(ids); ids.clear(); return all; }
    }

    /** A short title for a window made from some text: the first line, trimmed. */
    static String title(String kind, String text, int max) {
        String t = text == null ? "" : text.trim();
        int nl = t.indexOf('\n');
        if (nl >= 0) t = t.substring(0, nl);
        t = t.replaceAll("[*#`>_]+", "").replaceAll("\\s+", " ").trim();
        if (t.length() > max) t = t.substring(0, Math.max(1, max - 1)).trim() + "\u2026";
        return t.isEmpty() ? kind : kind + ": " + t;
    }

    /** Picture windows: the sample size so a decoded picture is at most maxSide on its longest side (power of two, as Android wants). */
    static int sampleSize(int w, int h, int maxSide) {
        int s = 1;
        while (Math.max(w, h) / s > maxSide) s *= 2;
        return s;
    }

    /** v0.8.3: 4K finish. The largest power-of-two sample that still keeps the picture at or above maxSide, so it can be scaled down to exactly maxSide (no detail lost to a too-big sample). */
    static int sampleKeepAtLeast(int w, int h, int maxSide) {
        int s = 1;
        while (Math.max(w, h) / (s * 2) >= maxSide) s *= 2;
        return s;
    }

    /** v0.8.3: 4K pictures: the longest side used for picture windows (3840 px). */
    static final int UHD = 3840;
}
