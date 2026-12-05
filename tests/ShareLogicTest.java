package com.sourcebots.app;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/ShareLogic.java tests/ShareLogicTest.java && java -cp /tmp/ut com.sourcebots.app.ShareLogicTest */
public class ShareLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    public static void main(String[] x) {
        eq(ShareLogic.isTextShare("android.intent.action.SEND", "text/plain"), true, "text share");
        eq(ShareLogic.isTextShare("android.intent.action.SEND", "text/plain; charset=utf-8"), true, "text share charset");
        eq(ShareLogic.isTextShare("android.intent.action.SEND", "image/png"), false, "image ignored");
        eq(ShareLogic.isTextShare("android.intent.action.SEND", null), false, "no type");
        eq(ShareLogic.isTextShare("android.intent.action.VIEW", "text/plain"), false, "not SEND");
        eq(ShareLogic.clean(null), "", "null");
        eq(ShareLogic.clean("   \n "), "", "blank");
        eq(ShareLogic.clean("  hello \n"), "hello", "trim");
        String act = "ACTION|email|a@b.c|hi";
        eq(ShareLogic.clean(act), act, "ACTION lines stay plain text, unchanged");
        eq(ShareLogic.clean("a\u0000b"), "ab", "nul removed");
        eq(ShareLogic.clean(new String(new char[20000]).replace('\0', 'x')).length(), ShareLogic.MAX_CHARS, "cap");
        System.out.println("ShareLogicTest PASS (" + n + " checks)");
    }
}
