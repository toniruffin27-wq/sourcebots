package com.sourcebots.app;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * v0.7.4 helper bubble: the hard lines, as pure rules (no Android classes, unit-tested on a computer).
 * The helper only ever gets accessibility TEXT (no pictures, no OCR, no vision). It refuses banking, payment and wallet
 * apps and screens, password fields and secure (FLAG_SECURE) windows, and says "I can't read this screen" instead.
 */
final class HelperLogic {
    private HelperLogic() {}

    static final String CANT_READ = "I can't read this screen.";
    static final int MAX_SCREEN_CHARS = 4000;
    static final long KEEP_HELPING_GAP_MS = 8000;          // at most one "keep helping" note every 8 seconds
    static final long KEEP_HELPING_MAX_MS = 30 * 60_000L;   // keep helping turns itself off after 30 minutes
    static final long SETTLE_MS = 1500;                     // wait for a new screen to finish drawing

    /** Banking, payment, wallet, money-transfer, card and trading apps (exact package names). */
    static final String[] BLOCKED_PACKAGES = {
            "com.google.android.apps.walletnfcrel", "com.google.android.apps.nbu.paisa.user", "com.samsung.android.spay", "com.samsung.android.spaylite",
            "com.samsung.android.samsungpay.gear", "com.samsung.android.wallet", "com.paypal.android.p2pmobile", "com.paypal.here", "com.venmo",
            "com.squareup.cash", "com.zellepay.zelle", "com.chase.sig.android", "com.infonow.bofa", "com.bankofamerica.cashpromobile",
            "com.wf.wellsfargomobile", "com.citi.citimobile", "com.usaa.mobile.android.usaa", "com.konylabs.capitalone", "com.capitalone.mobile",
            "com.americanexpress.android.acctsvcs.us", "com.discoverfinancial.mobile", "com.pnc.ecommerce.mobile", "com.usbank.mobilebanking",
            "com.tdbank", "com.ally.mobilebanking", "com.sofi.mobile", "com.onedebit.chime", "com.coinbase.android", "com.robinhood.android",
            "com.revolut.revolut", "com.transferwise.android", "com.klarna.android", "com.affirm.central", "com.afterpaymobile", "com.navyfederal.android",
            "com.fidelity.android", "com.schwab.mobile", "com.vanguard", "com.etrade.mobilepro.activity", "com.mint", "com.intuit.mint",
            "com.creditkarma.mobile", "com.westernunion.android.mtapp", "com.moneygram.android", "com.remitly.androidapp", "com.starlingbank.android",
            "com.monzo.android", "uk.co.hsbc.hsbcukmobilebanking", "com.barclays.android.barclaysmobilebanking", "com.lloydsbank.businessmobile",
            "com.android.vending.billing", "com.google.android.gms.wallet"
    };

    /** Words in a package name that mean money: any part of the name containing one of these is blocked too. */
    private static final Pattern MONEY_PART = Pattern.compile("bank|banking|wallet|pay|payment|credit|card|finance|financial|cash|money|venmo|zelle|crypto|coin|invest|trading|broker|loan|mortgage|insurance");

    /** Screens that are about money, cards or secrets, in any app or browser page. */
    private static final Pattern MONEY_SCREEN = Pattern.compile(
            "(?i)\\b(card number|credit card|debit card|name on card|cvv|cvc|cvv2|security code|expiry date|expiration date|exp\\.? date|mm ?/ ?yy|"
            + "routing number|account number|sort code|iban|swift|bic code|available balance|account balance|current balance|online banking|"
            + "transfer money|send money|wire transfer|pay now|confirm payment|payment method|billing address|checkout|place order|add card|"
            + "one[- ]time (pass)?code|verification code|passcode|password|pin code|enter (your )?pin|seed phrase|recovery phrase|private key|social security|ssn)\\b");

    /** Never read: our own app (it has its own chat), the system bar and keyboards, and the tablet's lock screen. */
    static boolean skipPackage(String pkg, String own) {
        if (pkg == null || pkg.isEmpty()) return true;
        return pkg.equals(own) || pkg.equals("com.android.systemui") || pkg.contains("inputmethod") || pkg.contains(".keyboard") || pkg.equals("com.android.keyguard");
    }

    /** True for a banking, payment, wallet or other money app (exact list, or a money word in its package name). */
    static boolean blockedPackage(String pkg) {
        if (pkg == null) return true;
        String p = pkg.toLowerCase(Locale.US);
        for (String b : BLOCKED_PACKAGES) if (p.equals(b) || p.startsWith(b + ".")) return true;
        for (String part : p.split("[._]")) if (MONEY_PART.matcher(part).find()) return true;
        return false;
    }

    /** True when the screen text is about payment, cards, bank accounts or secrets. */
    static boolean blockedScreen(String text) { return text != null && MONEY_SCREEN.matcher(text).find(); }

    /** One read of the screen, as gathered from the accessibility tree by the service. */
    static final class Read {
        List<String> packages;     // every visible app window's package (split screen has more than one)
        String text = "";          // visible text and descriptions (password fields are never included)
        boolean passwordField;     // any password field on screen
        boolean secureWindow;      // a FLAG_SECURE window is on screen (or it couldn't be checked)
        boolean deviceLocked;      // the tablet's own lock screen is up
    }

    /** Null when the helper may read the screen, else the reason it may not (the helper only ever says CANT_READ). */
    static String refuse(Read r, String own) {
        if (r == null) return "nothing to read";
        if (r.deviceLocked) return "the tablet is locked";
        if (r.secureWindow) return "a secure window is on screen";
        if (r.packages == null || r.packages.isEmpty()) return "no app on screen";
        boolean any = false;
        for (String p : r.packages) {
            if (blockedPackage(p)) return "a banking, payment or wallet app is on screen";
            if (!skipPackage(p, own)) any = true;
        }
        if (!any) return "no other app on screen";
        if (r.passwordField) return "a password field is on screen";
        if (blockedScreen(r.text)) return "the screen is about payment, cards, accounts or secrets";
        if (r.text == null || r.text.trim().isEmpty()) return "no text on screen";
        return null;
    }

    /** Hides long numbers and anything that looks like a code, before the text goes to a brain. */
    static String scrub(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\b\\d(?:[ -]?\\d){5,}\\b", "[number]")
                .replaceAll("(?i)\\b(password|passcode|pin|otp|code)\\b\\s*[:=]\\s*\\S+", "$1: [hidden]");
        if (t.length() > MAX_SCREEN_CHARS) t = t.substring(0, MAX_SCREEN_CHARS) + "\u2026";
        return t;
    }

    /** A short fingerprint of a screen, so Keep helping only speaks when the screen really changed. */
    static String signature(String pkg, String text) {
        String t = text == null ? "" : text.replaceAll("\\d+", "#").replaceAll("\\s+", " ").trim();
        if (t.length() > 600) t = t.substring(0, 600);
        return (pkg == null ? "" : pkg) + "|" + t.hashCode();
    }

    /** Keep helping speaks for a new screen only when it changed, enough time passed, and the mode hasn't run out. */
    static boolean keepHelpingShouldSpeak(String lastSig, String sig, long lastAt, long now, long startedAt) {
        if (now - startedAt > KEEP_HELPING_MAX_MS) return false;
        if (sig.equals(lastSig)) return false;
        return now - lastAt >= KEEP_HELPING_GAP_MS;
    }

    static boolean keepHelpingExpired(long startedAt, long now) { return now - startedAt > KEEP_HELPING_MAX_MS; }

    static final String SYSTEM =
            "You are the SourceBots helper bubble. You are given only the TEXT of the app on the owner's screen (from Android's accessibility text; "
            + "you cannot see pictures). Answer out loud in one to three short, plain sentences: what the screen is and the most useful next step, "
            + "or the answer to her question. You cannot tap, type or change anything; you only explain. If the text isn't enough to know, say so. "
            + "Never ask for, repeat or guess passwords, PINs, codes, card or account numbers. No lists, markdown or links.";

    static String userPrompt(String pkg, String screenText, String question) {
        String q = question == null || question.trim().isEmpty() ? "What is this screen, and what should I do next?" : question.trim();
        return "App: " + (pkg == null ? "unknown" : pkg) + "\nScreen text:\n" + scrub(screenText) + "\n\nQuestion: " + q;
    }

    static final String KEEP_HELPING_Q = "I just opened this screen. In one short sentence, what is it and what can I do here?";
}
