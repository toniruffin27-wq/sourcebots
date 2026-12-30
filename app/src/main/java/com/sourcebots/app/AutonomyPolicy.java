package com.sourcebots.app;

import java.util.Locale;

/**
 * v0.9.1: rules for acting on the owner's behalf without a tap on every normal step.
 * Normal connected/app steps run alone when she gave the permission or asked for the goal.
 * Spending money and deleting data that is hard to undo always ask first.
 * Pure Java, unit-tested on a plain JVM.
 */
final class AutonomyPolicy {
    private AutonomyPolicy() {}

    static final int MAX_ROUNDS = 4;
    static final int MAX_ACTIONS = 12;

    private static String t(String[] f) {
        return f == null || f.length == 0 || f[0] == null ? "" : f[0].trim().toUpperCase(Locale.US).replace(' ', '_');
    }

    /** Actions that spend money. */
    static boolean isMoney(String[] f) {
        return "BUY".equals(t(f)) || "PAY".equals(t(f));
    }

    /** Deletes that remove saved data or outside data and are not easy to undo. */
    static boolean isHardDelete(String[] f) {
        String k = t(f);
        return "DELETE".equals(k) || "ITEM_REMOVE".equals(k);
    }

    /** True when the app must ask before this one step runs. */
    static boolean requiresConfirmation(String[] f) {
        if (f == null || f.length == 0) return false;
        if (isMoney(f) || isHardDelete(f)) return true;
        if ("HANDS".equals(t(f))) return HandsLogic.requiresFreshConfirmation(f.length > 1 ? f[1] : "");
        return false;
    }

    /** True when a normal step may run without a per-step question. */
    static boolean canRunAlone(String[] f) {
        if (requiresConfirmation(f)) return false;
        switch (t(f)) {
            case "EMAIL": case "POST": case "DO": case "SEV": case "GSAI":
            case "CUSTOMER": case "ITEM_ADD": case "ITEM_UPDATE": case "ORDER": case "ORDER_STATUS":
            case "INVOICE": case "REMIND": case "EXPENSE": case "RESEARCH":
            case "HANDS":
                return true;
            default:
                return false;
        }
    }

    /** Plain words for the action log. Keeps message bodies and secrets out of the log. */
    static String plain(String[] f) {
        if (f == null || f.length == 0) return "Unknown action";
        String k = t(f);
        String title = Actions.title(k);
        String name = title == null ? k : title;
        String extra;
        switch (k) {
            case "EMAIL": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "POST": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "DO": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "BUY": extra = join(f.length > 1 ? f[1] : "", f.length > 2 ? f[2] : "", f.length > 3 ? f[3] : ""); break;
            case "DELETE": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "HANDS": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "CUSTOMER": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "ITEM_ADD": case "ITEM_UPDATE": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "ORDER": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "INVOICE": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "REMIND": extra = safe(f.length > 2 ? f[2] : ""); break;
            case "EXPENSE": extra = safe(f.length > 3 ? f[3] : ""); break;
            case "RESEARCH": extra = safe(f.length > 1 ? f[1] : ""); break;
            case "SEV": case "GSAI": extra = "message"; break;
            default: extra = "";
        }
        return extra.isEmpty() ? name : name + ": " + extra;
    }

    static String safe(String s) {
        if (s == null) return "";
        String x = s.replaceAll("[\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim();
        return x.length() > 120 ? x.substring(0, 119) + "\u2026" : x;
    }

    private static String join(String a, String b, String c) {
        StringBuilder x = new StringBuilder();
        for (String p : new String[]{a, b, c}) {
            String s = safe(p);
            if (s.isEmpty()) continue;
            if (x.length() > 0) x.append(" / ");
            x.append(s);
        }
        return x.toString();
    }
}
