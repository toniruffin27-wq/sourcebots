package com.sourcebots.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses "ACTION: TYPE | a | b" lines from a bot reply into cards. */
final class Actions {
    private Actions() {}

    private static final Pattern LINE = Pattern.compile("(?i)^\\s*(?:[-*\\u2022]\\s*)?\\**ACTION\\**\\s*:\\s*(.+?)\\s*$");
    /** v0.8.5: an ACTION glued onto the end of a sentence ("Sure, building it now.ACTION: APP_CREATE | name | what"). Needs a known type and a ' | ' field, or the bare type, so prose that merely mentions ACTION is left alone. */
    private static final Pattern GLUED = Pattern.compile("(?<![A-Za-z0-9])\\**ACTION\\**\\s*:\\s*([A-Z][A-Z_]{2,})\\b(.*)$");

    static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        for (String line : text.split("\\r?\\n")) {
            if (out.size() >= 12) break;
            Matcher m = LINE.matcher(line);
            if (m.find()) { out.add(m.group(1).replaceAll("\\*+$", "").trim()); continue; }
            Matcher g = GLUED.matcher(line);
            if (g.find() && title(g.group(1)) != null) {
                String rest = g.group(2).replaceAll("\\*+$", "").trim();
                if (rest.isEmpty() || rest.startsWith("|")) out.add((g.group(1) + (rest.isEmpty() ? "" : " " + rest)).trim());
            }
        }
        return out;
    }

    /** f[0] is the upper-case type; missing fields come back as "". */
    static String[] fields(String line, int n) {
        String t0 = line.split("\\s*\\|\\s*", 2)[0].trim().toUpperCase(Locale.US).replace(' ', '_');
        int whole = "APP_CHANGE".equals(t0) || "APP_CREATE".equals(t0) ? 3 : "TERMUX".equals(t0) || "HANDS".equals(t0) ? 2 : 0;   // v0.8.7: the last field keeps any '|'
        String[] raw = whole > 0 ? line.split("\\s*\\|\\s*", whole) : line.split("\\s*\\|\\s*");
        String[] f = new String[Math.max(n, raw.length)];
        for (int i = 0; i < f.length; i++) f[i] = i < raw.length ? raw[i].trim() : "";
        f[0] = f[0].toUpperCase(Locale.US).replace(' ', '_');
        return f;
    }

    static String title(String type) {
        switch (type) {
            case "SCHEDULE": return "Schedule";
            case "MESSAGE": return "Message a customer";
            case "CUSTOMER": return "Save a customer";
            case "ITEM_ADD": return "Add to inventory";
            case "ITEM_UPDATE": return "Update inventory";
            case "ITEM_REMOVE": return "Remove from inventory";
            case "ORDER": return "New order";
            case "ORDER_STATUS": return "Order status";
            case "INVOICE": return "Make an invoice";
            case "REMIND": return "Reminder and draft";
            case "EXPENSE": return "Money entry";
            case "SUMMARY": return "Daily summary";
            case "EMAIL": return "Send email";
            case "SEV": return "Send to Sevz";
            case "GSAI": return "Send to Great Source AI";
            case "POST": return "Post";
            case "BUY": return "Buy";
            case "DELETE": return "Delete";
            case "DO": return "Do";
            case "APP_CHANGE": return "Change an app";
            case "APP_CREATE": return "Create a new app";
            case "APP_BUILD": return "Build an app";
            case "APP_INSTALL": return "Install newest build";
            case "APP_REVERT": return "Revert last app change";
            case "PLAY_UPLOAD": return "Send to Play Store";
            case "TERMUX": return "Run in Termux";
            case "DRIVE": return "Google Drive";
            case "GMAIL": return "Gmail";
            case "CLIP": return "Picture \u2192 video clip";
            case "KNOWLEDGE": return "GSAI and Sevz notes";
            case "HANDS": return "Use the tablet (Hands)";
            case "HANDOVER": return "Hand over a saved login or card";
            case "DIAL": return "Place a call";
            case "CONTACT": return "Look up a contact";
            case "MAP": return "Open a map";
            case "WEATHER": return "Weather";
            case "TRANSLATE": return "Translate";
            case "CLIPBOARD": return "Clipboard";
            case "PHOTO": return "Photo";
            case "PRINT": return "Print";
            case "RESEARCH": return "Research note";
            case "PICTURE": return "Make a picture";
            case "VIDEO": return "Make a video";
            default: return null;
        }
    }

    /** v0.6 tool actions: they open a SourceBots screen that has its own confirm. */
    static boolean isTool(String t) {
        switch (t) { case "APP_CHANGE": case "APP_CREATE": case "APP_BUILD": case "APP_INSTALL": case "APP_REVERT": case "PLAY_UPLOAD": case "TERMUX": case "DRIVE": case "GMAIL": case "CLIP": case "KNOWLEDGE": case "HANDS": case "HANDOVER": case "PHOTO": case "CONTACT": case "PRINT": return true; default: return false; }
    }

    static double num(String s) {
        try { return Double.parseDouble(s.replaceAll("[^0-9.\\-]", "")); } catch (Exception e) { return Double.NaN; }
    }
}
