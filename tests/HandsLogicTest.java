package com.sourcebots.app;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/HandsLogic.java tests/HandsLogicTest.java && java -cp /tmp/ut com.sourcebots.app.HandsLogicTest */
public class HandsLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }
    public static void main(String[] x) {
        eq(HandsLogic.parse("TAP 3"), "TAP 3", "tap");
        eq(HandsLogic.parse("Sure.\nTAP #12\n"), "TAP 12", "tap with prose and #");
        eq(HandsLogic.parse("TYPE 4 | hello world"), "TYPE 4 | hello world", "type");
        eq(HandsLogic.parse("`SCROLL up`"), "SCROLL | up", "scroll up");
        eq(HandsLogic.parse("scroll"), "SCROLL | down", "scroll default");
        eq(HandsLogic.parse("OPEN com.android.chrome"), "OPEN | com.android.chrome", "open");
        eq(HandsLogic.parse("DONE | searched and opened the page"), "DONE | searched and opened the page", "done");
        eq(HandsLogic.parse("ASK | which size?"), "ASK | which size?", "ask");
        eq(HandsLogic.parse("BACK"), "BACK", "back");
        eq(HandsLogic.parse("I think we should tap it"), null, "no command");
        eq(HandsLogic.parse("TAP the button"), null, "tap without index");
        eq(HandsLogic.parse("TYPE hello"), null, "type without index");
        eq(HandsLogic.refuseType("4111 1111 1111 1111") != null, true, "card refused");
        eq(HandsLogic.refuseType("4111111111111111") != null, true, "card digits refused");
        eq(HandsLogic.refuseType("pizza near me"), null, "normal text ok");
        eq(HandsLogic.refusePackage("com.android.settings", true) != null, true, "settings refused");
        eq(HandsLogic.refusePackage("com.google.android.packageinstaller", true) != null, true, "installer refused");
        eq(HandsLogic.refusePackage("com.android.chrome", false) != null, true, "not allowed");
        eq(HandsLogic.refusePackage("com.android.chrome", true), null, "allowed");
        eq(HandsLogic.refusePackage("com.paypal.android.p2pmobile", true) != null, true, "Hands refuses PayPal even if allowed");
        System.out.println("HandsLogicTest PASS " + n + " checks");
    }
}
