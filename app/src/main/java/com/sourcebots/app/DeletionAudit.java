package com.sourcebots.app;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * v0.8.12 Priority 5: the deletion audit log (runtime/deletions.log) as readable rows for the Deletion audit log screen
 * (Settings, Bot runtime panel, More) and for Sevz through the ecosystem provider. Pure Java (tests/DeletionAuditTest).
 * Each row: when (local date and time with zone), what was deleted (bot name and id), how it was confirmed (tap, spoken, local API,
 * or Sevz/Great Source AI) and the result (what was removed).
 */
public final class DeletionAudit {
    private DeletionAudit() {}
    public static final String TAP = "tap", SPOKEN = "spoken", API = "api", ECOSYSTEM = "ecosystem";

    public static final class Row { public String when, target, method, result; public long timestamp; }

    /** Normalised confirmation method; unknown or missing (records from v0.8.10/v0.8.11) = tap, the only way those builds could confirm in the app. */
    public static String method(String m) {
        if (m == null) return TAP;
        String s = m.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("spoken") || s.equals("voice")) return SPOKEN;
        if (s.equals(API) || s.equals("http")) return API;
        if (s.startsWith(ECOSYSTEM) || s.equals("sevz") || s.equals("gsai")) return ECOSYSTEM;
        return TAP;
    }
    public static String methodLabel(String m, String via) {
        switch (method(m)) {
            case SPOKEN: return "Spoken \u201Cyes, delete it\u201D" + (via == null || via.isEmpty() ? "" : " (" + via + ")");
            case API: return "Local runtime API (confirmed=true)";
            case ECOSYSTEM: return "Confirmed in " + (via == null || via.isEmpty() ? "a Source app" : via);
            default: return "Tapped \u201CYes, delete it\u201D";
        }
    }
    public static String when(long ts, TimeZone tz) {
        SimpleDateFormat f = new SimpleDateFormat("EEE MMM d, yyyy  h:mm a z", Locale.US); f.setTimeZone(tz == null ? TimeZone.getDefault() : tz); return f.format(new Date(ts));
    }
    public static Row row(JSONObject r, TimeZone tz) {
        Row w = new Row(); w.timestamp = r.optLong("timestamp");
        w.when = w.timestamp > 0 ? when(w.timestamp, tz) : "time not recorded";
        String name = r.optString("name"), id = r.optString("botId");
        w.target = (name.isEmpty() ? "Bot" : "Bot \u201C" + name + "\u201D") + (id.isEmpty() ? "" : "  \u00B7  id " + (id.length() > 8 ? id.substring(0, 8) + "\u2026" : id));
        w.method = methodLabel(r.has("method") ? r.optString("method") : null, r.optString("via"));
        String res = r.optString("result", "");
        if (res.isEmpty()) res = r.optBoolean("confirmed", true) ? "Deleted" : "Refused";
        StringBuilder rm = new StringBuilder();
        if (r.has("removed")) { JSONObject x = r.optJSONObject("removed"); if (x != null) for (java.util.Iterator<String> it = x.keys(); it.hasNext(); ) { String k = it.next(); if (rm.length() > 0) rm.append(", "); rm.append(x.optInt(k)).append(' ').append(k); } }
        else rm.append("chat, transcript, memory, files, wake-ups and saved turns");
        w.result = res + " \u2014 removed " + rm;
        return w;
    }
    public static List<Row> rows(List<JSONObject> recs, TimeZone tz) { List<Row> out = new ArrayList<>(); for (JSONObject r : recs) out.add(row(r, tz)); return out; }
    /** Plain text for Copy / Sevz: one block per deletion. */
    public static String text(List<Row> rows) {
        if (rows.isEmpty()) return "No bots have been deleted.";
        StringBuilder s = new StringBuilder();
        for (Row r : rows) s.append(r.when).append('\n').append(r.target).append("\nConfirmation: ").append(r.method).append("\nResult: ").append(r.result).append("\n\n");
        return s.toString().trim();
    }
}
