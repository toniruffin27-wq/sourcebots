package com.sourcebots.app;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/BrainCycle.java tests/BrainCycleTest.java && java -cp /tmp/ut com.sourcebots.app.BrainCycleTest */
public class BrainCycleTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    public static void main(String[] x) {
        eq(BrainCycle.next("free"), "tablet", "free -> tablet");
        eq(BrainCycle.next("tablet"), "sevz", "tablet -> sevz");
        eq(BrainCycle.next("sevz"), "paid", "sevz -> paid");
        eq(BrainCycle.next("paid"), "free", "paid -> free");
        eq(BrainCycle.next("bogus"), "free", "unknown -> free");
        eq(BrainCycle.next(null), "free", "null -> free");
        eq(BrainCycle.needsConfirm("sevz", "paid"), true, "paid asks");
        eq(BrainCycle.needsConfirm("free", "tablet"), false, "free modes don't ask");
        eq(BrainCycle.needsConfirm("paid", "paid"), false, "already paid");
        eq(BrainCycle.declined(), "free", "declined -> free");
        String m = "free"; for (int i = 0; i < 4; i++) m = BrainCycle.next(m); eq(m, "free", "full circle");
        System.out.println("BrainCycleTest PASS (" + n + " checks)");
    }
}
