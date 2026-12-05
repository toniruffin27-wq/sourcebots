package com.sourcebots.app;
import java.util.*;
/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/HelperLogic.java tests/HelperLogicTest.java && java -cp /tmp/ut com.sourcebots.app.HelperLogicTest */
public class HelperLogicTest {
    static int n = 0;
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got [" + a + "] want [" + b + "]"); }
    static HelperLogic.Read read(String text, String... pkgs) { HelperLogic.Read r = new HelperLogic.Read(); r.text = text; r.packages = Arrays.asList(pkgs); return r; }
    static final String OWN = "com.sourcebots.app";
    public static void main(String[] x) {
        // packages
        for (String p : new String[]{"com.google.android.apps.walletnfcrel", "com.samsung.android.spay", "com.paypal.android.p2pmobile", "com.venmo", "com.squareup.cash", "com.chase.sig.android", "com.wf.wellsfargomobile", "com.coinbase.android", "com.robinhood.android", "com.revolut.revolut"})
            eq(HelperLogic.blockedPackage(p), true, "listed money app " + p);
        for (String p : new String[]{"com.example.mybank", "de.sparkasse.banking", "com.acme.wallet", "com.shop.checkoutpay", "com.bitcoin.wallet", "org.creditunion.app", "com.foo.invest"})
            eq(HelperLogic.blockedPackage(p), true, "money word in package " + p);
        for (String p : new String[]{"com.android.chrome", "com.google.android.gm", "com.whatsapp", "com.spotify.music", "com.android.settings", "com.google.android.youtube", "com.unfiltered.chat"})
            eq(HelperLogic.blockedPackage(p), false, "ordinary app " + p);
        eq(HelperLogic.blockedPackage(null), true, "unknown package blocked");
        eq(HelperLogic.skipPackage(OWN, OWN), true, "own app skipped");
        eq(HelperLogic.skipPackage("com.samsung.android.honeyboard.inputmethod", OWN), true, "keyboard skipped");
        eq(HelperLogic.skipPackage("com.android.systemui", OWN), true, "system bar skipped");
        // screens
        for (String t : new String[]{"Enter card number", "CVV", "Security code", "Expiration date MM/YY", "Routing number", "Your account balance", "Checkout", "Pay now", "Enter your PIN", "Password", "One-time code", "Verification code", "Seed phrase", "Billing address", "IBAN"})
            eq(HelperLogic.blockedScreen("Some page\n" + t + "\nmore"), true, "money/secret screen: " + t);
        for (String t : new String[]{"Inbox 3 new messages", "Weather today sunny", "Settings Wi-Fi Bluetooth", "Recipe: pancakes", "The river bank was quiet"})
            eq(HelperLogic.blockedScreen(t), false, "ordinary screen: " + t);
        // refuse
        eq(HelperLogic.refuse(read("Inbox 3 new", "com.google.android.gm"), OWN), "null", "ordinary app readable");
        eq(HelperLogic.refuse(read("Inbox", "com.google.android.gm", "com.chase.sig.android"), OWN) != null, true, "split screen with a bank app: refuse all");
        HelperLogic.Read pw = read("Sign in", "com.android.chrome"); pw.passwordField = true;
        eq(HelperLogic.refuse(pw, OWN) != null, true, "password field: refuse");
        HelperLogic.Read sec = read("Hello", "com.android.chrome"); sec.secureWindow = true;
        eq(HelperLogic.refuse(sec, OWN) != null, true, "secure window: refuse");
        HelperLogic.Read lk = read("Hello", "com.android.chrome"); lk.deviceLocked = true;
        eq(HelperLogic.refuse(lk, OWN) != null, true, "tablet locked: refuse");
        eq(HelperLogic.refuse(read("Checkout total $20 Pay now", "com.android.chrome"), OWN) != null, true, "payment page in a browser: refuse");
        eq(HelperLogic.refuse(read("chat", OWN), OWN) != null, true, "only our own app: nothing to read");
        eq(HelperLogic.refuse(read("  ", "com.android.chrome"), OWN) != null, true, "no text");
        eq(HelperLogic.refuse(read("x"), OWN) != null, true, "no package");
        eq(HelperLogic.refuse(null, OWN) != null, true, "null read");
        eq(HelperLogic.CANT_READ, "I can't read this screen.", "the words she hears");
        // scrub
        eq(HelperLogic.scrub("Order 1234 5678 9012 ok"), "Order [number] ok", "long numbers hidden");
        eq(HelperLogic.scrub("Room 42"), "Room 42", "short numbers kept");
        eq(HelperLogic.scrub("code: 884213"), "code: [hidden]", "codes hidden");
        eq(HelperLogic.scrub("a".repeat(5000)).length(), HelperLogic.MAX_SCREEN_CHARS + 1, "capped");
        // keep helping
        String s1 = HelperLogic.signature("com.a", "Hello 12:01"), s2 = HelperLogic.signature("com.a", "Hello 12:02"), s3 = HelperLogic.signature("com.a", "Other page");
        eq(s1, s2, "clock change is not a new screen");
        eq(s1.equals(s3), false, "new text is a new screen");
        long t0 = 1_000_000;
        eq(HelperLogic.keepHelpingShouldSpeak(s1, s3, t0, t0 + 9000, t0), true, "new screen after the gap");
        eq(HelperLogic.keepHelpingShouldSpeak(s1, s3, t0, t0 + 3000, t0), false, "too soon");
        eq(HelperLogic.keepHelpingShouldSpeak(s1, s1, t0, t0 + 90000, t0), false, "same screen");
        eq(HelperLogic.keepHelpingShouldSpeak(s1, s3, t0, t0 + 31 * 60_000L, t0), false, "ran out after 30 minutes");
        eq(HelperLogic.keepHelpingExpired(t0, t0 + 31 * 60_000L), true, "expired");
        // prompt
        String up = HelperLogic.userPrompt("com.android.chrome", "Card 4111 1111 1111 1111", null);
        eq(up.contains("4111"), false, "numbers never reach the brain");
        eq(up.contains("what should I do next"), true, "default question");
        eq(HelperLogic.SYSTEM.contains("cannot see pictures") && HelperLogic.SYSTEM.contains("Never ask for"), true, "system prompt");
        eq((HelperLogic.SYSTEM + HelperLogic.KEEP_HELPING_Q).toLowerCase().contains("grok"), false, "no outside assistant names");
        System.out.println("HelperLogicTest PASS (" + n + " checks)");
    }
}
