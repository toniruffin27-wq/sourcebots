package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * v0.7.8 Rundown (pure, no Android): today's entries built only from what was really logged, from this app's
 * activity log (files/activity.json) and Sev's log lines that she pulled through a confirmed Termux command.
 * Nothing is made up: a line without a time is left out (and counted), and an empty day says so.
 */
final class RundownLogic {
    private RundownLogic() {}

    static final String EMPTY = "Nothing was logged today.";
    static final int MAX_ENTRIES = 120;
    static final int MAX_TEXT = 240;
    static final int SEV_TAIL = 150;
    /** The one Termux line she confirms: the last lines of each Sev log, each file under a "== name" header. Reads only. */
    static final String SEV_COMMAND = "for f in ~/sev/logs/*.log; do [ -f \"$f\" ] && echo \"== $(basename \"$f\" .log)\" && tail -n " + SEV_TAIL + " \"$f\"; done; true";
    static final String SEV_PURPOSE = "rundown";

    static final class Entry {
        final long t; final String source, kind, text; final boolean ok;
        Entry(long t, String source, String kind, String text, boolean ok) { this.t = t; this.source = source; this.kind = kind; this.text = text; this.ok = ok; }
    }

    static final class Result {
        final List<Entry> entries = new ArrayList<>();
        int fromApp, fromSev, sevNoTime, sevOtherDay, dropped, duplicates;
        boolean empty() { return entries.isEmpty(); }
    }

    /** Local midnight at the start of the day that holds now. */
    static long dayStart(long now, TimeZone tz) {
        Calendar c = Calendar.getInstance(tz, Locale.US);
        c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static boolean sameDay(long a, long b, TimeZone tz) { return a > 0 && b > 0 && dayStart(a, tz) == dayStart(b, tz); }

    // ---------------------------------------------------------------- the app's own activity log

    /** Words for the logged types; an unknown type is said as it was logged. */
    static String kindName(String type) {
        switch (type == null ? "" : type) {
            case "EMAIL": return "Email";
            case "POST": return "Post";
            case "BUY": return "Buy";
            case "DELETE": return "Delete";
            case "DO": return "Do";
            case "HANDS": return "Hands";
            case "TERMUX": return "Termux";
            case "PAY": return "Payment";
            case "HANDOVER": return "Hand-over";
            case "SCHEDULE": return "Schedule";
            case "APP": case "APP_CHANGE": case "APP_BUILD": case "APP_CREATE": return "App change";
            case "DRIVE": return "Google Drive";
            case "GMAIL": return "Gmail";
            case "CLIP": return "Video clip";
            default: return type == null || type.trim().isEmpty() ? "Entry" : type.trim();
        }
    }

    /** Entries from activity.json that fall on [start, end). Bad JSON gives none (never a guess). */
    static List<Entry> fromActivity(String json, long start, long end) {
        List<Entry> out = new ArrayList<>();
        if (json == null) return out;
        try {
            JSONArray a = new JSONArray(json);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                long t = o.optLong("t", 0);
                if (t < start || t >= end) continue;
                String conn = o.optString("conn", "").trim(), what = o.optString("what", "").trim(), res = o.optString("result", "").trim();
                StringBuilder b = new StringBuilder();
                if (!conn.isEmpty()) b.append("via ").append(conn).append(". ");
                if (!what.isEmpty()) b.append(what);
                if (!res.isEmpty()) { if (b.length() > 0 && !endsSentence(b)) b.append(". "); else if (b.length() > 0) b.append(' '); b.append(res); }
                String text = scrub(b.toString());
                if (text.isEmpty()) text = "(no details were logged)";
                out.add(new Entry(t, "app", kindName(o.optString("type", "")), text, o.optBoolean("ok", false)));
            }
        } catch (Exception e) { return new ArrayList<>(); }
        return out;
    }

    private static boolean endsSentence(StringBuilder b) { char c = b.charAt(b.length() - 1); return c == '.' || c == '!' || c == '?' || c == ':'; }

    // ---------------------------------------------------------------- Sev's logs (stdout of SEV_COMMAND)

    private static final Pattern STAMP = Pattern.compile(
            "^\\[?(\\d{4})-(\\d{2})-(\\d{2})[ T](\\d{2}):(\\d{2})(?::(\\d{2}))?(?:[.,]\\d{1,6})?(Z|[+-]\\d{2}:?\\d{2})?\\]?\\s*(?:[-|:]\\s+)?(.*)$");
    private static final Pattern HEADER = Pattern.compile("^== ([A-Za-z0-9._-]{1,40})\\s*$");

    /** Lines of SEV_COMMAND output that carry a time on [start, end). Times without a zone are the tablet's zone. */
    static List<Entry> parseSev(String stdout, long start, long end, TimeZone tz, Result counts) {
        List<Entry> out = new ArrayList<>();
        if (stdout == null) return out;
        String file = "log";
        for (String raw : stdout.split("\r?\n")) {
            String line = raw.replace("\t", " ").trim();
            if (line.isEmpty()) continue;
            Matcher h = HEADER.matcher(line);
            if (h.matches()) { file = h.group(1); continue; }
            Matcher m = STAMP.matcher(line);
            if (!m.matches()) { if (counts != null) counts.sevNoTime++; continue; }
            long t = time(m, tz);
            if (t < 0) { if (counts != null) counts.sevNoTime++; continue; }
            if (t < start || t >= end) { if (counts != null) counts.sevOtherDay++; continue; }
            String msg = scrub(m.group(8));
            if (msg.isEmpty()) { if (counts != null) counts.sevNoTime++; continue; }
            boolean bad = msg.matches("(?is).*\\b(error|failed|failure|exception|traceback|crash(ed)?|refused|timed? ?out)\\b.*");
            out.add(new Entry(t, "sev:" + file, "Sev " + file, msg, !bad));
        }
        return out;
    }

    private static long time(Matcher m, TimeZone tz) {
        try {
            int y = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2)), d = Integer.parseInt(m.group(3));
            int hh = Integer.parseInt(m.group(4)), mm = Integer.parseInt(m.group(5)), ss = m.group(6) == null ? 0 : Integer.parseInt(m.group(6));
            if (mo < 1 || mo > 12 || d < 1 || d > 31 || hh > 23 || mm > 59 || ss > 59) return -1;
            String z = m.group(7);
            TimeZone zone = tz;
            if (z != null) zone = "Z".equals(z) ? TimeZone.getTimeZone("UTC") : TimeZone.getTimeZone("GMT" + (z.contains(":") ? z : z.substring(0, 3) + ":" + z.substring(3)));
            Calendar c = Calendar.getInstance(zone, Locale.US);
            c.setLenient(false);
            c.clear();
            c.set(y, mo - 1, d, hh, mm, ss);
            return c.getTimeInMillis();
        } catch (Exception e) { return -1; }
    }

    // ---------------------------------------------------------------- one list

    /** Today's rundown, oldest first, duplicates dropped, newest MAX_ENTRIES kept. */
    static Result build(String activityJson, String sevStdout, long now, TimeZone tz) {
        Result r = new Result();
        long start = dayStart(now, tz), end = now + 60_000L;   // a minute of slack for a clock that just ticked
        List<Entry> all = new ArrayList<>();
        List<Entry> app = fromActivity(activityJson, start, end);
        List<Entry> sev = parseSev(sevStdout, start, end, tz, r);
        all.addAll(app); all.addAll(sev);
        Collections.sort(all, (x, y) -> x.t != y.t ? Long.compare(x.t, y.t) : x.source.compareTo(y.source));
        Set<String> seen = new HashSet<>();
        List<Entry> uniq = new ArrayList<>();
        for (Entry e : all) {
            String k = e.source + "\u0000" + (e.t / 1000) + "\u0000" + e.kind + "\u0000" + e.text;
            if (!seen.add(k)) { r.duplicates++; continue; }
            uniq.add(e);
        }
        int from = Math.max(0, uniq.size() - MAX_ENTRIES);
        r.dropped = from;
        for (int i = from; i < uniq.size(); i++) { Entry e = uniq.get(i); r.entries.add(e); if (e.source.equals("app")) r.fromApp++; else r.fromSev++; }
        return r;
    }

    /** One line for the window. */
    static String line(Entry e, TimeZone tz) {
        return (e.ok ? "\u2713 " : "\u2717 ") + clock(e.t, tz) + " \u00b7 " + e.kind + "\n   " + e.text;
    }

    /** What is spoken for one entry: the time, the kind, whether it worked, and the logged words. */
    static String speech(Entry e, TimeZone tz) {
        String t = e.text.replace("\u00b7", ",").replace("\u2192", " to ").replace("\u2026", "").replaceAll("[\\u2713\\u2717\\u26A0]", "");
        t = t.replaceAll("https?://([^/\\s]+)\\S*", "$1").replaceAll("\\s+", " ").trim();
        return clock(e.t, tz) + ". " + e.kind + (e.ok ? ". " : ", didn't work. ") + t;
    }

    static String clock(long t, TimeZone tz) {
        SimpleDateFormat f = new SimpleDateFormat("h:mm a", Locale.US);
        f.setTimeZone(tz);
        return f.format(new Date(t));
    }

    /** The heading line: how many entries came from where. Never claims more than was read. */
    static String summary(Result r, boolean sevPulledToday) {
        if (r.empty()) return EMPTY + (sevPulledToday ? "" : " (Sev's logs weren't pulled today.)");
        StringBuilder b = new StringBuilder();
        b.append(r.entries.size()).append(r.entries.size() == 1 ? " entry today: " : " entries today: ")
                .append(r.fromApp).append(" from SourceBots' activity log, ");
        if (sevPulledToday) b.append(r.fromSev).append(" from Sev's logs.");
        else b.append("Sev's logs weren't pulled today.");
        if (r.sevNoTime > 0) b.append(' ').append(r.sevNoTime).append(r.sevNoTime == 1 ? " Sev line had" : " Sev lines had").append(" no time and were left out.");
        if (r.dropped > 0) b.append(' ').append(r.dropped).append(" older entries were left out (newest ").append(MAX_ENTRIES).append(" kept).");
        return b.toString();
    }

    private static final Pattern LONG_DIGITS = Pattern.compile("(?<![\\d.,$])\\d(?:[ -]?\\d){6,}(?![\\d])");
    private static final Pattern KEYISH = Pattern.compile("(?i)\\b(?:sk|pk|rk|ghp|gho|github_pat|xox[abp]|AIza)[-_A-Za-z0-9]{12,}|\\b[A-Za-z0-9+/_-]{32,}\\b");

    /** Long digit runs (card, phone, one-time codes) and key-like strings are hidden; length is capped. */
    static String scrub(String s) {
        if (s == null) return "";
        String t = s.replaceAll("[\\p{Cntrl}&&[^\n]]", " ").replace('\n', ' ').replaceAll("\\s+", " ").trim();
        t = LONG_DIGITS.matcher(t).replaceAll("[number hidden]");
        t = KEYISH.matcher(t).replaceAll("[hidden]");
        t = t.replaceAll("(?i)\\b(code|otp|pin|passcode)(\\s*(?:is|:|=)\\s*)\\d{3,8}\\b", "$1$2[hidden]");
        if (t.length() > MAX_TEXT) t = t.substring(0, MAX_TEXT - 1).trim() + "\u2026";
        return t;
    }
}
