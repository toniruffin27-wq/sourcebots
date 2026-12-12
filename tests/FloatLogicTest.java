package com.sourcebots.app;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/FloatLogic.java tests/FloatLogicTest.java && java -cp /tmp/ut com.sourcebots.app.FloatLogicTest */
public class FloatLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { eq(c, true, m); }
    public static void main(String[] x) {
        int W = 1600, H = 2400, MW = 300, MH = 200, KEEP = 120, TH = 96;
        // placement: inside the area, cascading, wrapping
        FloatLogic.Box a = FloatLogic.place(0, W, H, 900, 1000, 80, MW, MH), b = FloatLogic.place(1, W, H, 900, 1000, 80, MW, MH);
        ok(a.x >= 0 && a.y >= 0 && a.x + a.w <= W && a.y + a.h <= H, "first window inside");
        eq(b.x - a.x, 80, "cascade x"); eq(b.y - a.y, 80, "cascade y");
        FloatLogic.Box w6 = FloatLogic.place(6, W, H, 900, 1000, 80, MW, MH);
        eq(w6.toString(), a.toString(), "wraps after 6");
        for (int i = 0; i < 20; i++) { FloatLogic.Box p = FloatLogic.place(i, W, H, 900, 1000, 80, MW, MH); ok(p.x + p.w <= W && p.y + p.h <= H && p.x >= 0 && p.y >= 0, "always inside " + i); }
        FloatLogic.Box small = FloatLogic.place(0, 500, 400, 900, 1000, 80, MW, MH);
        ok(small.w <= 500 && small.h <= 400 && small.x == 0 && small.y == 0, "bigger than a small screen: cut to fit");
        FloatLogic.Box tiny = FloatLogic.place(0, 200, 150, 900, 1000, 80, MW, MH);
        ok(tiny.w == 200 && tiny.h == 150, "tiny area: never bigger than the area");
        // drag: stays reachable
        FloatLogic.Box s = new FloatLogic.Box(100, 100, 800, 900);
        eq(FloatLogic.drag(s, 50, 60, W, H, MW, MH, KEEP, TH).toString(), "150,160 800x900", "plain drag");
        eq(FloatLogic.drag(s, -5000, 0, W, H, MW, MH, KEEP, TH).x, KEEP - 800, "left: keep part of the title bar visible");
        eq(FloatLogic.drag(s, 5000, 0, W, H, MW, MH, KEEP, TH).x, W - KEEP, "right: keep part visible");
        eq(FloatLogic.drag(s, 0, -5000, W, H, MW, MH, KEEP, TH).y, 0, "title bar never above the top");
        eq(FloatLogic.drag(s, 0, 5000, W, H, MW, MH, KEEP, TH).y, H - TH, "title bar stays above the bottom");
        // resize
        eq(FloatLogic.resize(s, 100, 50, W, H, MW, MH).toString(), "100,100 900x950", "plain resize");
        eq(FloatLogic.resize(s, -5000, -5000, W, H, MW, MH).toString(), "100,100 300x200", "never below minimum");
        eq(FloatLogic.resize(s, 5000, 5000, W, H, MW, MH).toString(), "100,100 1500x2300", "never past right/bottom");
        FloatLogic.Box off = new FloatLogic.Box(-500, 50, 800, 900);
        ok(FloatLogic.resize(off, 5000, 0, W, H, MW, MH).w <= W, "partly off the left: width at most the area");
        // clamp after the screen turns (rotation)
        FloatLogic.Box big = new FloatLogic.Box(1200, 2000, 900, 1000);
        FloatLogic.Box r = FloatLogic.clamp(big, 2400, 1500, MW, MH, KEEP, TH);
        ok(r.h <= 1500 && r.y <= 1500 - TH && r.x <= 2400 - KEEP, "rotate: still reachable");
        // maximize
        eq(FloatLogic.maximized(W, H, 16).toString(), "16,16 1568x2368", "maximize");
        // stack
        FloatLogic.Stack st = new FloatLogic.Stack(3);
        eq(st.open("a"), "null", "open a"); st.open("b"); st.open("c");
        eq(st.top(), "c", "newest on top");
        eq(st.open("d"), "a", "4th closes the oldest");
        eq(st.size(), 3, "max 3");
        ok(st.front("b"), "bring b to front"); eq(st.top(), "b", "b on top"); eq(st.depth("b"), 0, "depth 0"); eq(st.depth("c"), 2, "c at the back");
        eq(st.front("zzz"), false, "unknown id");
        ok(st.close("b"), "close b"); eq(st.top(), "d", "next on top");
        eq(st.clear().size(), 2, "close all"); eq(st.top(), "null", "empty");
        eq(FloatLogic.MAX_WINDOWS, 8, "max windows");
        // titles and pictures
        eq(FloatLogic.title("Reply", "**Hello** there\nmore", 40), "Reply: Hello there", "title from first line");
        eq(FloatLogic.title("Reply", "   ", 40), "Reply", "empty title");
        eq(FloatLogic.title("Note", "abcdefghijklmnop", 8), "Note: abcdefg\u2026", "long title cut");
        eq(FloatLogic.sampleSize(4000, 3000, 2048), 2, "sample 2");
        eq(FloatLogic.sampleSize(9000, 3000, 2048), 8, "sample 8");
        eq(FloatLogic.sampleSize(1000, 800, 2048), 1, "no sampling");
        eq(FloatLogic.UHD, 3840, "v0.8.3: 4K picture windows");
        eq(FloatLogic.sampleKeepAtLeast(8000, 6000, 3840), 2, "4K: 8000 -> 4000, then scaled to 3840");
        eq(FloatLogic.sampleKeepAtLeast(16000, 9000, 3840), 4, "4K: 16000 -> 4000");
        eq(FloatLogic.sampleKeepAtLeast(3000, 2000, 3840), 1, "4K: smaller picture not sampled");
        eq(FloatLogic.sampleKeepAtLeast(7679, 100, 3840), 1, "4K: never below 3840 after sampling");
        System.out.println("FloatLogicTest PASS (" + n + " checks)");
    }
}
