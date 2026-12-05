package com.sourcebots.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses "ACTION: TYPE | a | b" lines from a bot reply into cards. */
final class Actions {
    private Actions() {}

    static List<String> lines(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = Pattern.compile("(?im)^\\s*(?:[-*\\u2022]\\s*)?\\**ACTION\\**\\s*:\\s*(.+?)\\s*$").matcher(text);
        while (m.find() && out.size() < 12) out.add(m.group(1).replaceAll("\\*+$", "").trim());
        return out;
    }

    /** f[0] is the upper-case type; missing fields come back as "". */
    static String[] fields(String line, int n) {
        String[] raw = line.split("\\s*\\|\\s*");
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
            case "POST": return "Post";
            case "BUY": return "Buy";
            case "DELETE": return "Delete";
            case "DO": return "Do";
            default: return null;
        }
    }

    static double num(String s) {
        try { return Double.parseDouble(s.replaceAll("[^0-9.\\-]", "")); } catch (Exception e) { return Double.NaN; }
    }
}
