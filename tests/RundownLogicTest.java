package com.sourcebots.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;

public class RundownLogicTest {
    static int n = 0, bad = 0;
    static void ok(boolean c, String what) { n++; if (!c) { bad++; System.out.println("FAIL: " + what); } }

    static long at(TimeZone tz, int y, int mo, int d, int h, int mi) {
        Calendar c = Calendar.getInstance(tz, Locale.US); c.clear(); c.set(y, mo - 1, d, h, mi, 0); return c.getTimeInMillis();
    }
    static JSONObject act(long t, String type, String conn, String what, String result, boolean ok) throws Exception {
        return new JSONObject().put("t", t).put("type", type).put("conn", conn).put("what", what).put("result", result).put("ok", ok);
    }

    public static void main(String[] args) throws Exception {
        TimeZone ny = TimeZone.getTimeZone("America/New_York");
        long now = at(ny, 2026, 12, 5, 16, 45);
        long start = RundownLogic.dayStart(now, ny);
        ok(start == at(ny, 2026, 12, 5, 0, 0), "day starts at local midnight");
        ok(RundownLogic.sameDay(now, at(ny, 2026, 12, 5, 1, 0), ny) && !RundownLogic.sameDay(now, at(ny, 2026, 12, 4, 23, 59), ny), "sameDay");
        ok(!RundownLogic.sameDay(now, 0, ny), "never pulled is not today");

        // empty
        RundownLogic.Result e = RundownLogic.build("[]", null, now, ny);
        ok(e.empty(), "empty log, no entries");
        ok(RundownLogic.summary(e, true).equals(RundownLogic.EMPTY), "empty says nothing was logged");
        ok(RundownLogic.summary(e, false).startsWith(RundownLogic.EMPTY), "empty without Sev still says nothing was logged");
        ok(RundownLogic.build(null, null, now, ny).empty(), "missing log, no entries");
        ok(RundownLogic.build("not json", "garbage\nmore garbage", now, ny).empty(), "bad input gives nothing, not a guess");
        ok(RundownLogic.build("not json", "garbage\nmore garbage", now, ny).sevNoTime == 2, "untimed Sev lines counted");

        // activity (newest first in the file, like ConnRun.log writes it)
        JSONArray a = new JSONArray();
        a.put(act(now - 5 * 60_000L, "PAY", "Water Co", "Paid $12.50 to Water Co (rule r1)", "done", true));
        a.put(act(at(ny, 2026, 12, 5, 9, 15), "EMAIL", "", "Gmail to sam@example.com: Lunch", "Sent", true));
        a.put(act(at(ny, 2026, 12, 5, 9, 15), "EMAIL", "", "Gmail to sam@example.com: Lunch", "Sent", true));   // exact duplicate
        a.put(act(at(ny, 2026, 12, 5, 8, 0), "TERMUX", "", "sh ~/sev/sev-start", "failed (see Termux screen)", false));
        a.put(act(at(ny, 2026, 12, 4, 22, 0), "POST", "Blog", "Yesterday's post", "201", true));   // yesterday
        a.put(act(now + 3_600_000L, "POST", "Blog", "Future", "201", true));   // clock oddity: in the future
        a.put(act(at(ny, 2026, 12, 5, 10, 0), "WEIRD_TYPE", "", "", "", true));
        a.put("not an object");
        RundownLogic.Result r = RundownLogic.build(a.toString(), null, now, ny);
        ok(r.entries.size() == 4, "today only, dup and future dropped: " + r.entries.size());
        ok(r.duplicates == 1, "one duplicate");
        ok(r.fromApp == 4 && r.fromSev == 0, "counts from app");
        ok(r.entries.get(0).kind.equals("Termux") && !r.entries.get(0).ok, "oldest first, failure kept");
        ok(r.entries.get(1).kind.equals("Email") && r.entries.get(1).text.contains("sam@example.com"), "email entry from the log");
        ok(r.entries.get(2).kind.equals("WEIRD_TYPE") && r.entries.get(2).text.equals("(no details were logged)"), "unknown type kept as logged, empty details said plainly");
        ok(r.entries.get(3).kind.equals("Payment") && r.entries.get(3).text.startsWith("via Water Co. Paid $12.50"), "payment entry");
        for (RundownLogic.Entry x : r.entries) ok(!x.text.contains("Yesterday") && !x.text.contains("Future"), "no other-day entry: " + x.text);
        String s = RundownLogic.summary(r, false);
        ok(s.startsWith("4 entries today: 4 from SourceBots' activity log") && s.contains("Sev's logs weren't pulled today."), "summary: " + s);
        ok(RundownLogic.speech(r.entries.get(0), ny).equals("8:00 AM. Termux, didn't work. sh ~/sev/sev-start. failed (see Termux screen)"), "speech: " + RundownLogic.speech(r.entries.get(0), ny));
        ok(RundownLogic.speech(r.entries.get(3), ny).startsWith("4:40 PM. Payment. via Water Co."), "speech ok entry");
        ok(RundownLogic.line(r.entries.get(1), ny).startsWith("\u2713 9:15 AM \u00b7 Email\n   "), "window line");

        // Sev
        String sev = "== bridge\n"
                + "2026-12-05 07:59:01 bridge started on 127.0.0.1:8770\n"
                + "2026-12-05 12:00:00,123 - ERROR model load failed\n"
                + "  File \"bridge.py\", line 3\n"
                + "2026-12-04 23:00:00 yesterday line\n"
                + "[2026-12-05 13:30:05] asked: what's on my list\n"
                + "2026-12-05T17:00:00Z utc stamped line\n"
                + "2026-13-05 10:00:00 bad month\n"
                + "== screen\n"
                + "2026-12-05 09:00 screen server up | port 8771\n"
                + "2026-12-05 09:05:00 card 4111 1111 1111 1111 code: 123456 key sk-abcdefghijklmnopqrstuvwxyz\n"
                + "== bad name with spaces\n"
                + "2026-12-05 23:59:00 later than now\n";
        RundownLogic.Result r2 = RundownLogic.build(a.toString(), sev, now, ny);
        int sevN = 0; for (RundownLogic.Entry x : r2.entries) if (x.source.startsWith("sev:")) sevN++;
        ok(sevN == 6 && r2.fromSev == 6, "six Sev lines today: " + sevN);
        ok(r2.sevNoTime == 3, "untimed / malformed lines counted: " + r2.sevNoTime);   // File line, bad month, header with spaces
        ok(r2.sevOtherDay == 2, "yesterday and later-than-now left out: " + r2.sevOtherDay);
        ok(r2.entries.get(0).source.equals("sev:bridge") && r2.entries.get(0).text.startsWith("bridge started"), "Sev line sorted first (7:59)");
        RundownLogic.Entry err = null, utc = null, scr = null, card = null;
        for (RundownLogic.Entry x : r2.entries) {
            if (x.text.contains("model load")) err = x;
            if (x.text.contains("utc stamped")) utc = x;
            if (x.text.startsWith("screen server")) scr = x;
            if (x.text.startsWith("card")) card = x;
        }
        ok(err != null && !err.ok && err.text.equals("ERROR model load failed"), "error line marked, separator dropped");
        ok(utc != null && RundownLogic.clock(utc.t, ny).equals("12:00 PM"), "Z time converted to tablet time");
        ok(scr != null && scr.kind.equals("Sev screen") && RundownLogic.clock(scr.t, ny).equals("9:00 AM"), "time without seconds, file header used");
        ok(card != null && !card.text.contains("4111") && card.text.contains("[number hidden]"), "card number hidden: " + (card == null ? "" : card.text));
        ok(card != null && !card.text.contains("123456") && !card.text.contains("abcdefghijklmnop"), "code and key hidden");
        String s2 = RundownLogic.summary(r2, true);
        ok(s2.contains("6 from Sev's logs.") && s2.contains("3 Sev lines had no time and were left out."), "summary with Sev: " + s2);
        for (int i = 1; i < r2.entries.size(); i++) ok(r2.entries.get(i - 1).t <= r2.entries.get(i).t, "sorted " + i);

        // scrub
        ok(RundownLogic.scrub("Paid $1250.00 to X").equals("Paid $1250.00 to X"), "amounts kept");
        ok(RundownLogic.scrub("call 555-123-4567").contains("[number hidden]"), "phone hidden");
        ok(RundownLogic.scrub("your PIN is 4821").equals("your PIN is [hidden]"), "pin hidden");
        ok(RundownLogic.scrub("ok at 12:30, 3 items").equals("ok at 12:30, 3 items"), "short numbers kept");
        StringBuilder lng = new StringBuilder(); for (int i = 0; i < 100; i++) lng.append("word ");
        ok(RundownLogic.scrub(lng.toString()).length() <= RundownLogic.MAX_TEXT && RundownLogic.scrub(lng.toString()).endsWith("\u2026"), "length capped");
        ok(RundownLogic.scrub("a\u0007b\nc").equals("a b c"), "control chars and newlines flattened");

        // cap
        JSONArray big = new JSONArray();
        for (int i = 0; i < 200; i++) big.put(act(start + 60_000L * (i + 1), "DO", "", "step " + i, "done", true));
        RundownLogic.Result r3 = RundownLogic.build(big.toString(), null, now, ny);
        ok(r3.entries.size() == RundownLogic.MAX_ENTRIES && r3.dropped == 80, "capped to newest");
        ok(r3.entries.get(r3.entries.size() - 1).text.equals("step 199. done"), "newest kept");
        ok(RundownLogic.summary(r3, true).contains("80 older entries were left out"), "cap said plainly");

        // command
        String[] tx = UpdateLogic.termuxArgs(RundownLogic.SEV_COMMAND);
        ok(tx != null && tx[1].equals(RundownLogic.SEV_COMMAND), "Sev command is one Termux line");
        ok(!RundownLogic.SEV_COMMAND.matches("(?s).*(\\brm\\b|>|curl|wget|pkg |apt |install|chmod|mv ).*"), "Sev command only reads");
        ok(RundownLogic.SEV_COMMAND.contains("~/sev/logs/") && RundownLogic.SEV_COMMAND.contains("tail -n"), "reads Sev's log folder");

        System.out.println(bad == 0 ? "RundownLogicTest PASS (" + n + " checks)" : "RundownLogicTest FAIL " + bad + "/" + n);
        if (bad != 0) System.exit(1);
    }
}
