package com.sourcebots.app;
/** v0.8.18: former doable items have real rules. */
public class ExtrasLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static void ok(boolean c, String m) { n++; if (!c) throw new AssertionError(m); }
    public static void main(String[] x) {
        eq(ExtrasLogic.kindOf("image/jpeg", "x.jpg"), "image", "jpeg");
        eq(ExtrasLogic.kindOf("application/pdf", "inv.pdf"), "pdf", "pdf");
        eq(ExtrasLogic.kindOf("text/plain", "n.txt"), "text", "text");
        eq(ExtrasLogic.kindOf("application/zip", "a.zip"), "file", "other");
        ok(ExtrasLogic.attachPrompt(new ExtrasLogic.Attach("shot.png", "image/png"), "what is this").contains("Look at this photo"), "describe prompt");
        ok(ExtrasLogic.ocrPrompt("shot.png").contains("Read all the text"), "ocr prompt");
        ok(ExtrasLogic.weatherUrl("New York").startsWith("https://wttr.in/"), "weather https");
        ok(ExtrasLogic.weatherUrl("New York").contains("New+York"), "weather encodes spaces");
        eq(ExtrasLogic.geoUri("40.7, -74.0").startsWith("geo:"), true, "geo coords");
        ok(ExtrasLogic.geoUri("coffee near me").contains("geo:0,0?q="), "geo search");
        eq(ExtrasLogic.dialNumber("+1 (202) 555-0100"), "+12025550100", "dial digits");
        eq(ExtrasLogic.refuseDial("12") != null, true, "short number refused");
        eq(ExtrasLogic.refuseDial("2025550100"), null, "real number ok");
        ok(ExtrasLogic.translatePrompt("hola", "English").contains("hola"), "translate keeps text");
        eq(ExtrasLogic.clipboardSafe("verification code 441122"), false, "otp clipboard blocked");
        eq(ExtrasLogic.clipboardSafe("buy milk"), true, "ordinary clipboard ok");
        ok(ExtrasLogic.clipboardPrompt("Card number 4111 1111 1111 1111").contains("was not sent"), "payment clipboard blocked");
        eq(ExtrasLogic.widgetLine(null, false), ExtrasLogic.WIDGET_EMPTY, "empty widget");
        ok(ExtrasLogic.widgetLine("Robert", true).contains("locked"), "locked widget");
        ok(ExtrasLogic.widgetLine("Robert", false).contains("Robert"), "named widget");
        ok(ExtrasLogic.taskNotifyBody("Call Ana", "Robert", "To do").contains("Call Ana"), "task notify");
        eq(ExtrasLogic.researchLine("check the invoice", "drive:Q1"), "check the invoice [drive:Q1]", "research note");
        ok(ExtrasLogic.pictureCard("a gold tablet").contains("Picture connection"), "picture card");
        ok(ExtrasLogic.videoCard("a walk through the garden").contains("Video connection"), "video card");
        ok(ExtrasLogic.printLabel("invoice", "INV-12").contains("INV-12"), "print label");
        ok(ExtrasLogic.assistantUtterance("open Robert").contains("open Robert"), "assist utterance");
        ok(ExtrasLogic.WAKE_NOTE.contains("127.0.0.1:8097"), "jobs from this tablet use the runtime API");
        ok(ExtrasLogic.extraActionTypes().contains("DIAL") && ExtrasLogic.extraActionTypes().contains("WEATHER"), "extra actions listed");
        eq(ExtrasLogic.firstPhone("call me at 202-555-0100 tonight"), "2025550100", "phone from prose");
        System.out.println("ExtrasLogicTest PASS (" + n + " checks)");
    }
}
