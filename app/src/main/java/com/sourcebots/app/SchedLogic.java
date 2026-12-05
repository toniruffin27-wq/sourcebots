package com.sourcebots.app;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;

/**
 * v0.7 bot schedules: pure logic (no Android classes) so it can be unit tested on a computer.
 * Next-run rules: a run is at or after the start date and time, never after the end date (that whole day counts),
 * and only while the job is On. Times of day are wall-clock times in the job's zone, so "Daily at 9:00 AM" stays at
 * 9:00 AM on the clock across daylight saving changes. "Every N minutes/hours" counts real elapsed time from the start.
 */
final class SchedLogic {
    private SchedLogic() {}

    static final String ONCE = "once", MINUTES = "minutes", HOURS = "hours", DAILY = "daily", WEEKDAYS = "weekdays", WEEKLY = "weekly", MONTHLY = "monthly";
    static final String[] FREQS = {ONCE, MINUTES, HOURS, DAILY, WEEKDAYS, WEEKLY, MONTHLY};
    static final String[] FREQ_NAMES = {"Once", "Every N minutes", "Every N hours", "Daily", "Chosen weekdays", "Weekly", "Monthly on a day"};
    static final String ON = "on", PAUSED = "paused", OFF = "off";
    static final int MIN_MINUTES = 15, MAX_MINUTES = 60 * 24 * 7, MAX_HOURS = 24 * 30;
    static final String[] DAY_SHORT = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
    /** A run that is later than this when the app notices it (phone was off) is skipped, not run. */
    static final long CATCH_UP_MS = 6L * 3600_000L;

    static final class Spec {
        String freq = ONCE;
        int every = 15;          // minutes or hours, for MINUTES / HOURS
        int weekdays = 0;        // bit 0 = Monday ... bit 6 = Sunday, for WEEKDAYS
        int dayOfMonth = 1;      // 1..31, for MONTHLY (a short month uses its last day)
        LocalDate startDate;
        LocalTime startTime;
        LocalDate endDate;       // optional, inclusive
        String state = ON;
        ZoneId zone = ZoneId.systemDefault();
    }

    static long startMillis(Spec s) { return ZonedDateTime.of(s.startDate, s.startTime, s.zone).toInstant().toEpochMilli(); }

    /** The next run strictly after afterMs, or -1 when the job is Paused/Off or has no more runs. */
    static long nextRun(Spec s, long afterMs) {
        if (!ON.equals(s.state)) return -1;
        return nextOccurrence(s, afterMs);
    }

    /** Same as nextRun but ignores On/Paused/Off (used to show what would run once resumed). */
    static long nextOccurrence(Spec s, long afterMs) {
        if (s.startDate == null || s.startTime == null || s.zone == null) return -1;
        long start = startMillis(s);
        long occ = -1;
        switch (s.freq) {
            case ONCE: occ = start > afterMs ? start : -1; break;
            case MINUTES: occ = stepped(start, afterMs, Math.max(MIN_MINUTES, s.every) * 60_000L); break;
            case HOURS: occ = stepped(start, afterMs, Math.max(1, s.every) * 3_600_000L); break;
            case DAILY: case WEEKDAYS: case WEEKLY: case MONTHLY: occ = byDate(s, start, afterMs); break;
            default: return -1;
        }
        if (occ < 0) return -1;
        if (s.endDate != null && java.time.Instant.ofEpochMilli(occ).atZone(s.zone).toLocalDate().isAfter(s.endDate)) return -1;
        return occ;
    }

    private static long stepped(long start, long after, long step) {
        if (after < start) return start;
        return start + ((after - start) / step + 1) * step;
    }

    private static boolean matches(Spec s, LocalDate d) {
        switch (s.freq) {
            case DAILY: return true;
            case WEEKDAYS: return (s.weekdays & (1 << (d.getDayOfWeek().getValue() - 1))) != 0;
            case WEEKLY: return d.getDayOfWeek() == s.startDate.getDayOfWeek();
            case MONTHLY: return d.getDayOfMonth() == Math.min(Math.max(1, Math.min(31, s.dayOfMonth)), d.lengthOfMonth());
            default: return false;
        }
    }

    private static long byDate(Spec s, long start, long after) {
        if (WEEKDAYS.equals(s.freq) && (s.weekdays & 0x7F) == 0) return -1;
        LocalDate d = java.time.Instant.ofEpochMilli(Math.max(after, start - 1)).atZone(s.zone).toLocalDate().minusDays(1);
        if (d.isBefore(s.startDate)) d = s.startDate;
        for (int i = 0; i < 800; i++, d = d.plusDays(1)) {
            if (s.endDate != null && d.isAfter(s.endDate)) return -1;
            if (!matches(s, d)) continue;
            // ZonedDateTime.of moves a time that does not exist (spring forward) to the same date later, and uses the earlier offset for a repeated time (fall back).
            long occ = ZonedDateTime.of(d, s.startTime, s.zone).toInstant().toEpochMilli();
            if (occ > after && occ >= start) return occ;
        }
        return -1;
    }

    /** null when the schedule is fine, otherwise a plain-words reason. */
    static String validate(Spec s) {
        if (s.startDate == null) return "Pick a start date.";
        if (s.startTime == null) return "Pick a start time.";
        switch (s.freq) {
            case MINUTES: if (s.every < MIN_MINUTES) return "Every N minutes must be " + MIN_MINUTES + " or more."; if (s.every > MAX_MINUTES) return "Every N minutes can be at most " + MAX_MINUTES + "."; break;
            case HOURS: if (s.every < 1) return "Every N hours must be 1 or more."; if (s.every > MAX_HOURS) return "Every N hours can be at most " + MAX_HOURS + "."; break;
            case WEEKDAYS: if ((s.weekdays & 0x7F) == 0) return "Choose at least one weekday."; break;
            case MONTHLY: if (s.dayOfMonth < 1 || s.dayOfMonth > 31) return "Pick a day of the month from 1 to 31."; break;
            case ONCE: case DAILY: case WEEKLY: break;
            default: return "Pick how often it runs.";
        }
        if (s.endDate != null && s.endDate.isBefore(s.startDate)) return "The end date is before the start date.";
        return null;
    }

    static boolean isAuto(String actionType) { return "EMAIL".equals(actionType) || "POST".equals(actionType) || "DO".equals(actionType); }

    /** Fields in an ACTION line are separated by " | ", so a reply put into one must not hold pipes or line breaks. */
    static String sanitizeField(String s, int max) {
        String t = s == null ? "" : s.replace('|', '/').replaceAll("\\s+", " ").trim();
        return t.length() > max ? t.substring(0, max - 1) + "\u2026" : t;
    }

    /** {reply} in a job's action is replaced with the bot's answer (without its ACTION lines). */
    static String fillAction(String template, String reply) {
        return template.replace("{reply}", sanitizeField(reply, 1500));
    }

    static String stripActions(String text) {
        return text == null ? "" : text.replaceAll("(?im)^\\s*(?:[-*\\u2022]\\s*)?\\**ACTION\\**\\s*:.*$\\n?", "").trim();
    }

    static String weekdayNames(int mask) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((mask & (1 << i)) != 0) { if (b.length() > 0) b.append(", "); b.append(DAY_SHORT[i]); }
        return b.length() == 0 ? "no days" : b.toString();
    }

    static String ordinal(int n) {
        int m = n % 100;
        String suf = (m >= 11 && m <= 13) ? "th" : n % 10 == 1 ? "st" : n % 10 == 2 ? "nd" : n % 10 == 3 ? "rd" : "th";
        return n + suf;
    }

    /** "Daily at 9:00 AM", "Every 30 minutes", "Mon, Wed at 8:00 AM"... */
    static String freqText(Spec s) {
        String at = s.startTime == null ? "" : " at " + time12(s.startTime);
        switch (s.freq) {
            case ONCE: return "Once" + (s.startDate == null ? "" : " on " + s.startDate) + at;
            case MINUTES: return "Every " + Math.max(MIN_MINUTES, s.every) + " minutes";
            case HOURS: return s.every == 1 ? "Every hour" : "Every " + s.every + " hours";
            case DAILY: return "Daily" + at;
            case WEEKDAYS: return weekdayNames(s.weekdays) + at;
            case WEEKLY: return "Weekly on " + (s.startDate == null ? "?" : s.startDate.getDayOfWeek().getDisplayName(java.time.format.TextStyle.FULL, Locale.US)) + at;
            case MONTHLY: return "Monthly on the " + ordinal(s.dayOfMonth) + at + (s.dayOfMonth > 28 ? " (last day in short months)" : "");
            default: return s.freq;
        }
    }

    static String time12(LocalTime t) {
        int h = t.getHour() % 12 == 0 ? 12 : t.getHour() % 12;
        return h + ":" + (t.getMinute() < 10 ? "0" : "") + t.getMinute() + (t.getHour() < 12 ? " AM" : " PM");
    }

    static DayOfWeek dow(int bit) { return DayOfWeek.of(bit + 1); }
}
