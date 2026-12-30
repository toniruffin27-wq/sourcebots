package com.sourcebots.app;

import java.util.List;
import java.util.Locale;

/**
 * v0.7.8 (pure): the Great Source -> named bot hand-off contract and its trust check.
 * Great Source sends an explicit intent to com.sourcebots.app with action SEND_TO_BOT and extras bot_name, text,
 * source=great_source, start=true. The text starts the bot only when the caller is really Great Source (package seen
 * by Android, not a self-reported extra, and its signing certificate matches) AND she switched on "Let Great Source
 * start your bots". Otherwise it is a draft that waits for her SEND.
 */
final class HandoffLogic {
    private HandoffLogic() {}

    static final String ACTION = "com.sourcebots.action.SEND_TO_BOT";
    static final String X_BOT = "bot_name", X_TEXT = "text", X_SOURCE = "source", X_START = "start";
    /** v0.9.0: validated IdeaBrief from Great Source AI, carried in memory with the hand-off. */
    static final String X_BRIEF = "idea_brief";
    static final String SOURCE_GS = "great_source", SOURCE_SEVZ = "sevz";
    static final String SEVZ_PKG = "com.sourceai.sevz";
    static final String GS_PKG = "com.unfiltered.chat";
    static final String GS_CERT = UpdateLogic.CERT_GSAI_SEVZ;
    static final String PREF_ALLOW = "gsStartBots", PREF_ASKED = "gsStartAsked";

    enum Decision { START, DRAFT }

    static final class Verdict {
        final Decision decision; final boolean callerTrusted; final String reason;
        Verdict(Decision d, boolean t, String r) { decision = d; callerTrusted = t; reason = r; }
    }

    /** Hex SHA-256, any case, with or without colons. */
    static String normCert(String c) { return c == null ? "" : c.replace(":", "").replace(" ", "").toLowerCase(Locale.ROOT); }

    /**
     * The caller is Great Source only if a package name that Android itself reports (getCallingPackage, the launched-from
     * package, or the referrer when the intent carries no self-set referrer extra) is com.unfiltered.chat, and every
     * current signing certificate of that installed package is the Great Source certificate.
     */
    static boolean callerIsGreatSource(String callingPkg, String launchedFromPkg, String referrerPkg, boolean referrerFromExtra, List<String> gsCerts, boolean gsUidMatches) {
        return callerIs(GS_PKG, callingPkg, launchedFromPkg, referrerPkg, referrerFromExtra, gsCerts, gsUidMatches);
    }

    /** v0.8.0: the same check for Sevz (com.sourceai.sevz, signed with the same certificate as Great Source). */
    static boolean callerIsSevz(String callingPkg, String launchedFromPkg, String referrerPkg, boolean referrerFromExtra, List<String> certs, boolean uidMatches) {
        return callerIs(SEVZ_PKG, callingPkg, launchedFromPkg, referrerPkg, referrerFromExtra, certs, uidMatches);
    }

    static boolean callerIs(String pkg, String callingPkg, String launchedFromPkg, String referrerPkg, boolean referrerFromExtra, List<String> gsCerts, boolean gsUidMatches) {
        boolean seen = pkg.equals(callingPkg) || pkg.equals(launchedFromPkg) || (!referrerFromExtra && pkg.equals(referrerPkg));
        if (!seen || !gsUidMatches) return false;
        if (gsCerts == null || gsCerts.isEmpty()) return false;
        for (String c : gsCerts) if (!normCert(GS_CERT).equals(normCert(c))) return false;
        return true;
    }

    static Verdict decide(boolean callerTrusted, String source, boolean startAsked, boolean allowed) {
        if (!startAsked) return new Verdict(Decision.DRAFT, callerTrusted, "start wasn't asked for");
        if (!SOURCE_GS.equals(source) && !SOURCE_SEVZ.equals(source)) return new Verdict(Decision.DRAFT, callerTrusted, "it didn't say it came from Great Source or Sevz");
        if (!callerTrusted) return new Verdict(Decision.DRAFT, false, "Android couldn't confirm it came from the real Great Source app");
        if (!allowed) return new Verdict(Decision.DRAFT, true, "Let Great Source start your bots is off");
        return new Verdict(Decision.START, true, "from " + (SOURCE_SEVZ.equals(source) ? "Sevz" : "Great Source") + ", allowed");
    }

    /** "true"/"1"/"yes" in a string extra, or a boolean extra. */
    static boolean truthy(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v == null) return false;
        String s = v.toString().trim().toLowerCase(Locale.ROOT);
        return s.equals("true") || s.equals("1") || s.equals("yes");
    }

    /** The bot name as spoken, trimmed and capped. */
    static String cleanName(String s) {
        if (s == null) return "";
        String t = s.replaceAll("[\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
        return t.length() > 80 ? t.substring(0, 80) : t;
    }
}
