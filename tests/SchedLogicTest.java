package com.sourcebots.app;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Run: javac -d /tmp/ut app/src/main/java/com/sourcebots/app/SchedLogic.java tests/SchedLogicTest.java && java -cp /tmp/ut com.sourcebots.app.SchedLogicTest */
public class SchedLogicTest {
    static int n = 0;
    static final ZoneId NY = ZoneId.of("America/New_York");
    static void eq(Object a, Object b, String m) { n++; if (!String.valueOf(a).equals(String.valueOf(b))) throw new AssertionError(m + ": got " + a + " want " + b); }

    static long ms(String local) { return ZonedDateTime.of(java.time.LocalDateTime.parse(local), NY).toInstant().toEpochMilli(); }
    /** Local New York wall time + offset, so DST shifts are visible. */
    static String show(long t) { return t < 0 ? "none" : Instant.ofEpochMilli(t).atZone(NY).toString().replace("[America/New_York]", ""); }

    static SchedLogic.Spec spec(String freq, String date, String time) {
        SchedLogic.Spec s = new SchedLogic.Spec();
        s.freq = freq; s.zone = NY; s.startDate = LocalDate.parse(date); s.startTime = LocalTime.parse(time);
        return s;
    }

    public static void main(String[] x) {
        // ---- Once
        SchedLogic.Spec once = spec(SchedLogic.ONCE, "2026-12-10", "09:30");
        eq(show(SchedLogic.nextRun(once, ms("2026-12-05T08:00"))), "2026-12-10T09:30-05:00", "once before start");
        eq(SchedLogic.nextRun(once, ms("2026-12-10T09:30")), -1L, "once at start is already past");
        eq(SchedLogic.nextRun(once, ms("2026-12-11T00:00")), -1L, "once after start has no more runs");

        // ---- Every N minutes (15 minimum) and hours
        SchedLogic.Spec min = spec(SchedLogic.MINUTES, "2026-12-05", "10:00"); min.every = 20;
        eq(show(SchedLogic.nextRun(min, ms("2026-12-05T09:00"))), "2026-12-05T10:00-05:00", "minutes before start");
        eq(show(SchedLogic.nextRun(min, ms("2026-12-05T10:00"))), "2026-12-05T10:20-05:00", "minutes strictly after");
        eq(show(SchedLogic.nextRun(min, ms("2026-12-05T10:19"))), "2026-12-05T10:20-05:00", "minutes mid step");
        eq(show(SchedLogic.nextRun(min, ms("2026-12-05T10:41"))), "2026-12-05T11:00-05:00", "minutes later step");
        min.every = 5;   // below the minimum: treated as 15
        eq(show(SchedLogic.nextRun(min, ms("2026-12-05T10:01"))), "2026-12-05T10:15-05:00", "minutes clamp to 15");
        eq(SchedLogic.validate(min), "Every N minutes must be 15 or more.", "validate minutes < 15");
        min.every = 15; eq(SchedLogic.validate(min), null, "validate minutes = 15");
        SchedLogic.Spec hrs = spec(SchedLogic.HOURS, "2026-12-05", "06:00"); hrs.every = 6;
        eq(show(SchedLogic.nextRun(hrs, ms("2026-12-05T06:00"))), "2026-12-05T12:00-05:00", "hours");
        eq(show(SchedLogic.nextRun(hrs, ms("2026-12-05T23:00"))), "2026-12-06T00:00-05:00", "hours across midnight");
        // elapsed-time stepping across spring forward: 24 hours really is 24 hours, so the clock reads 1 hour later
        SchedLogic.Spec h24 = spec(SchedLogic.HOURS, "2026-03-07", "09:00"); h24.every = 24;
        eq(show(SchedLogic.nextRun(h24, ms("2026-03-07T09:00"))), "2026-03-08T10:00-04:00", "every 24 hours over spring forward");

        // ---- Daily, and DST in America/New_York (spring forward 2026-03-08, fall back 2026-11-01)
        SchedLogic.Spec d9 = spec(SchedLogic.DAILY, "2026-03-01", "09:00");
        eq(show(SchedLogic.nextRun(d9, ms("2026-03-07T09:00"))), "2026-03-08T09:00-04:00", "daily 9 AM stays 9 AM after spring forward");
        eq(SchedLogic.nextRun(d9, ms("2026-03-07T09:00")) - ms("2026-03-07T09:00"), 23L * 3600_000L, "that day is 23 hours long");
        eq(show(SchedLogic.nextRun(d9, ms("2026-10-31T09:00"))), "2026-11-01T09:00-05:00", "daily 9 AM stays 9 AM after fall back");
        eq(SchedLogic.nextRun(d9, ms("2026-10-31T09:00")) - ms("2026-10-31T09:00"), 25L * 3600_000L, "that day is 25 hours long");
        SchedLogic.Spec gap = spec(SchedLogic.DAILY, "2026-03-01", "02:30");   // 2:30 AM does not exist on Mar 8
        eq(show(SchedLogic.nextRun(gap, ms("2026-03-07T02:30"))), "2026-03-08T03:30-04:00", "nonexistent time moves forward, same date");
        eq(show(SchedLogic.nextRun(gap, SchedLogic.nextRun(gap, ms("2026-03-07T02:30")))), "2026-03-09T02:30-04:00", "next day back to 2:30");
        SchedLogic.Spec rep = spec(SchedLogic.DAILY, "2026-10-25", "01:30");   // 1:30 AM happens twice on Nov 1
        eq(show(SchedLogic.nextRun(rep, ms("2026-10-31T01:30"))), "2026-11-01T01:30-04:00", "repeated time runs once, the first time");
        eq(show(SchedLogic.nextRun(rep, SchedLogic.nextRun(rep, ms("2026-10-31T01:30")))), "2026-11-02T01:30-05:00", "and not again an hour later");
        // starting on a later date
        SchedLogic.Spec dl = spec(SchedLogic.DAILY, "2026-12-20", "07:15");
        eq(show(SchedLogic.nextRun(dl, ms("2026-12-05T12:00"))), "2026-12-20T07:15-05:00", "daily waits for the start date");
        SchedLogic.Spec dToday = spec(SchedLogic.DAILY, "2026-12-05", "18:00");
        eq(show(SchedLogic.nextRun(dToday, ms("2026-12-05T17:00"))), "2026-12-05T18:00-05:00", "daily later today");
        eq(show(SchedLogic.nextRun(dToday, ms("2026-12-05T18:00"))), "2026-12-06T18:00-05:00", "daily already passed today");
        // start time later than the first day's occurrence is never before the start moment
        eq(show(SchedLogic.nextRun(dToday, ms("2026-12-05T06:00"))), "2026-12-05T18:00-05:00", "first run is at the start");

        // ---- Chosen weekdays (Mon Wed Fri 08:00)
        SchedLogic.Spec wd = spec(SchedLogic.WEEKDAYS, "2026-12-01", "08:00"); wd.weekdays = 1 | 4 | 16;
        eq(show(SchedLogic.nextRun(wd, ms("2026-12-05T10:00"))), "2026-12-07T08:00-05:00", "Sat -> Mon");
        eq(show(SchedLogic.nextRun(wd, ms("2026-12-07T08:00"))), "2026-12-09T08:00-05:00", "Mon -> Wed");
        eq(show(SchedLogic.nextRun(wd, ms("2026-12-09T08:00"))), "2026-12-11T08:00-05:00", "Wed -> Fri");
        eq(show(SchedLogic.nextRun(wd, ms("2026-12-11T08:00"))), "2026-12-14T08:00-05:00", "Fri -> Mon");
        eq(show(SchedLogic.nextRun(wd, ms("2026-12-07T07:59"))), "2026-12-07T08:00-05:00", "same day before time");
        wd.weekdays = 0; eq(SchedLogic.nextRun(wd, 0), -1L, "no weekdays chosen"); eq(SchedLogic.validate(wd), "Choose at least one weekday.", "validate weekdays");
        wd.weekdays = 32 | 64;   // Sat Sun
        eq(show(SchedLogic.nextRun(wd, ms("2026-12-05T08:00"))), "2026-12-06T08:00-05:00", "weekend days");
        eq(SchedLogic.weekdayNames(1 | 4 | 16), "Mon, Wed, Fri", "weekday names");
        // weekdays across the spring forward week: Sunday Mar 8 8:00 is 8:00 EDT
        SchedLogic.Spec wdd = spec(SchedLogic.WEEKDAYS, "2026-03-01", "08:00"); wdd.weekdays = 64;
        eq(show(SchedLogic.nextRun(wdd, ms("2026-03-01T08:00"))), "2026-03-08T08:00-04:00", "Sunday after spring forward");

        // ---- Weekly (the weekday of the start date)
        SchedLogic.Spec wk = spec(SchedLogic.WEEKLY, "2026-12-05", "10:00");   // a Saturday
        eq(show(SchedLogic.nextRun(wk, ms("2026-12-05T09:00"))), "2026-12-05T10:00-05:00", "weekly first");
        eq(show(SchedLogic.nextRun(wk, ms("2026-12-05T10:00"))), "2026-12-12T10:00-05:00", "weekly next Saturday");
        eq(show(SchedLogic.nextRun(wk, ms("2026-12-26T10:00"))), "2027-01-02T10:00-05:00", "weekly over new year");

        // ---- Monthly, including end of month
        SchedLogic.Spec m31 = spec(SchedLogic.MONTHLY, "2026-01-01", "09:00"); m31.dayOfMonth = 31;
        eq(show(SchedLogic.nextRun(m31, ms("2026-01-01T00:00"))), "2026-01-31T09:00-05:00", "Jan 31");
        eq(show(SchedLogic.nextRun(m31, ms("2026-01-31T09:00"))), "2026-02-28T09:00-05:00", "day 31 in February is Feb 28");
        eq(show(SchedLogic.nextRun(m31, ms("2026-02-28T09:00"))), "2026-03-31T09:00-04:00", "March 31");
        eq(show(SchedLogic.nextRun(m31, ms("2026-03-31T09:00"))), "2026-04-30T09:00-04:00", "day 31 in April is Apr 30");
        eq(show(SchedLogic.nextRun(m31, ms("2028-01-31T09:00"))), "2028-02-29T09:00-05:00", "day 31 in a leap February is Feb 29");
        SchedLogic.Spec m30 = spec(SchedLogic.MONTHLY, "2026-01-15", "09:00"); m30.dayOfMonth = 30;
        eq(show(SchedLogic.nextRun(m30, ms("2026-01-15T00:00"))), "2026-01-30T09:00-05:00", "day 30 in January");
        eq(show(SchedLogic.nextRun(m30, ms("2026-01-30T09:00"))), "2026-02-28T09:00-05:00", "day 30 in February is Feb 28");
        SchedLogic.Spec m1 = spec(SchedLogic.MONTHLY, "2026-12-05", "09:00"); m1.dayOfMonth = 1;
        eq(show(SchedLogic.nextRun(m1, ms("2026-12-05T00:00"))), "2027-01-01T09:00-05:00", "monthly on the 1st starts next month");
        SchedLogic.Spec m15 = spec(SchedLogic.MONTHLY, "2026-12-05", "09:00"); m15.dayOfMonth = 15;
        eq(show(SchedLogic.nextRun(m15, ms("2026-12-05T00:00"))), "2026-12-15T09:00-05:00", "monthly on the 15th");
        m15.dayOfMonth = 40; eq(SchedLogic.validate(m15), "Pick a day of the month from 1 to 31.", "validate day 40");

        // ---- End date (inclusive, whole day)
        SchedLogic.Spec e = spec(SchedLogic.DAILY, "2026-12-05", "09:00"); e.endDate = LocalDate.parse("2026-12-07");
        eq(show(SchedLogic.nextRun(e, ms("2026-12-06T09:00"))), "2026-12-07T09:00-05:00", "last day still runs");
        eq(SchedLogic.nextRun(e, ms("2026-12-07T09:00")), -1L, "nothing after the end date");
        SchedLogic.Spec em = spec(SchedLogic.MINUTES, "2026-12-07", "23:00"); em.every = 30; em.endDate = LocalDate.parse("2026-12-07");
        eq(show(SchedLogic.nextRun(em, ms("2026-12-07T23:20"))), "2026-12-07T23:30-05:00", "minutes up to the end of the end date");
        eq(SchedLogic.nextRun(em, ms("2026-12-07T23:30")), -1L, "minutes stop at midnight after the end date");
        SchedLogic.Spec eo = spec(SchedLogic.ONCE, "2026-12-10", "09:00"); eo.endDate = LocalDate.parse("2026-12-09");
        eq(SchedLogic.validate(eo), "The end date is before the start date.", "validate end before start");
        eo.endDate = LocalDate.parse("2026-12-10"); eq(show(SchedLogic.nextRun(eo, ms("2026-12-05T00:00"))), "2026-12-10T09:00-05:00", "once on its end date");
        SchedLogic.Spec ew = spec(SchedLogic.WEEKLY, "2026-12-05", "09:00"); ew.endDate = LocalDate.parse("2026-12-18");
        eq(show(SchedLogic.nextRun(ew, ms("2026-12-05T09:00"))), "2026-12-12T09:00-05:00", "weekly before end");
        eq(SchedLogic.nextRun(ew, ms("2026-12-12T09:00")), -1L, "weekly next would be Dec 19, past the end");

        // ---- Pause and Off
        SchedLogic.Spec p = spec(SchedLogic.DAILY, "2026-12-05", "09:00"); p.state = SchedLogic.PAUSED;
        eq(SchedLogic.nextRun(p, ms("2026-12-05T00:00")), -1L, "paused has no next run");
        eq(show(SchedLogic.nextOccurrence(p, ms("2026-12-05T00:00"))), "2026-12-05T09:00-05:00", "paused still knows when it would run");
        p.state = SchedLogic.OFF; eq(SchedLogic.nextRun(p, ms("2026-12-05T00:00")), -1L, "off has no next run");
        p.state = SchedLogic.ON; eq(show(SchedLogic.nextRun(p, ms("2026-12-05T00:00"))), "2026-12-05T09:00-05:00", "back on");
        // resuming after a long pause never replays the missed days
        eq(show(SchedLogic.nextRun(p, ms("2026-12-20T12:00"))), "2026-12-21T09:00-05:00", "resume skips missed runs");

        // ---- Validation, text, helpers
        SchedLogic.Spec v = spec(SchedLogic.HOURS, "2026-12-05", "09:00"); v.every = 0;
        eq(SchedLogic.validate(v), "Every N hours must be 1 or more.", "validate hours");
        v.startDate = null; eq(SchedLogic.validate(v), "Pick a start date.", "validate date");
        eq(SchedLogic.freqText(d9), "Daily at 9:00 AM", "text daily");
        eq(SchedLogic.freqText(spec(SchedLogic.DAILY, "2026-12-05", "00:05")), "Daily at 12:05 AM", "text midnight");
        eq(SchedLogic.freqText(wk), "Weekly on Saturday at 10:00 AM", "text weekly");
        eq(SchedLogic.freqText(m31), "Monthly on the 31st at 9:00 AM (last day in short months)", "text monthly");
        eq(SchedLogic.ordinal(22) + SchedLogic.ordinal(11) + SchedLogic.ordinal(3), "22nd11th3rd", "ordinals");
        eq(SchedLogic.isAuto("EMAIL") && SchedLogic.isAuto("POST") && SchedLogic.isAuto("DO"), true, "auto types");
        eq(SchedLogic.isAuto("BUY") || SchedLogic.isAuto("DELETE") || SchedLogic.isAuto("HANDS") || SchedLogic.isAuto("APP_BUILD") || SchedLogic.isAuto("APP_INSTALL") || SchedLogic.isAuto("TERMUX"), false, "tap types");
        eq(SchedLogic.fillAction("EMAIL | a@b.c | Hi | {reply}", "Line one | two\nthree"), "EMAIL | a@b.c | Hi | Line one / two three", "reply placed in action safely");
        eq(SchedLogic.stripActions("Hello\nACTION: BUY | x | y\nbye"), "Hello\nbye", "strip action lines");
        System.out.println("SchedLogicTest PASS " + n + " checks");
    }
}
