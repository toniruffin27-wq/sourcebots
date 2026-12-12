package com.sourcebots.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.PersistableBundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * v0.7 bot schedules. Jobs are kept in schedules.json. An AlarmManager alarm per job (exact where Android allows, otherwise
 * inexact) wakes {@link SchedReceiver}, which hands the run to a JobScheduler job so a slow brain can finish. Runs ask the
 * bot's own brain, log to Today's report and the Activity log, post into the bot's chat and notify. Email, Post and Do run
 * by themselves (as before); everything else waits for a tap on its card in the chat.
 */
final class Sched {
    private Sched() {}

    static final String FIRE = "com.sourcebots.app.SCHED_FIRE";
    static final String CH = "schedules";
    static final Object LOCK = new Object();
    static final ExecutorService RUN = Executors.newSingleThreadExecutor();
    /** Set by the open app so a run that finishes while a chat is on screen refreshes it. */
    static volatile Runnable onChange = null;

    static final class Job {
        String id = UUID.randomUUID().toString(), botId = "", name = "", prompt = "", action = "";
        String startDate = "", startTime = "09:00", freq = SchedLogic.DAILY, endDate = "", state = SchedLogic.ON;
        int every = 15, weekdays = 0, dom = 1;
        long created = System.currentTimeMillis(), lastRun = 0, nextDue = -1;
        String lastResult = "", waiting = "";

        SchedLogic.Spec spec() {
            SchedLogic.Spec s = new SchedLogic.Spec();
            s.freq = freq; s.every = every; s.weekdays = weekdays; s.dayOfMonth = dom; s.state = state; s.zone = ZoneId.systemDefault();
            try { s.startDate = LocalDate.parse(startDate); } catch (Exception ignored) {}
            try { s.startTime = LocalTime.parse(startTime); } catch (Exception ignored) {}
            try { s.endDate = endDate.isEmpty() ? null : LocalDate.parse(endDate); } catch (Exception ignored) {}
            return s;
        }

        JSONObject json() throws Exception {
            return new JSONObject().put("id", id).put("botId", botId).put("name", name).put("prompt", prompt).put("action", action)
                    .put("startDate", startDate).put("startTime", startTime).put("freq", freq).put("every", every).put("weekdays", weekdays).put("dom", dom)
                    .put("endDate", endDate).put("state", state).put("created", created).put("lastRun", lastRun).put("nextDue", nextDue)
                    .put("lastResult", lastResult).put("waiting", waiting);
        }

        static Job from(JSONObject o) {
            Job j = new Job();
            j.id = o.optString("id", j.id); j.botId = o.optString("botId"); j.name = o.optString("name"); j.prompt = o.optString("prompt"); j.action = o.optString("action");
            j.startDate = o.optString("startDate"); j.startTime = o.optString("startTime", "09:00"); j.freq = o.optString("freq", SchedLogic.DAILY);
            j.every = o.optInt("every", 15); j.weekdays = o.optInt("weekdays", 0); j.dom = o.optInt("dom", 1); j.endDate = o.optString("endDate");
            j.state = o.optString("state", SchedLogic.ON); j.created = o.optLong("created", j.created); j.lastRun = o.optLong("lastRun"); j.nextDue = o.optLong("nextDue", -1);
            j.lastResult = o.optString("lastResult"); j.waiting = o.optString("waiting");
            return j;
        }

        Job copy() { try { return from(json()); } catch (Exception e) { return this; } }
    }

    // ------------------------------------------------------------------ storage

    static List<Job> load(File dir) {
        List<Job> out = new ArrayList<>();
        synchronized (LOCK) {
            try { JSONArray a = new JSONArray(Store.read(new File(dir, "schedules.json"), "[]")); for (int i = 0; i < a.length(); i++) out.add(Job.from(a.getJSONObject(i))); } catch (Exception ignored) {}
        }
        return out;
    }

    static void saveAll(File dir, List<Job> jobs) {
        synchronized (LOCK) {
            try { JSONArray a = new JSONArray(); for (Job j : jobs) a.put(j.json()); Store.write(new File(dir, "schedules.json"), a.toString()); } catch (Exception ignored) {}
        }
    }

    static Job find(File dir, String id) { for (Job j : load(dir)) if (j.id.equals(id)) return j; return null; }

    static List<Job> forBot(File dir, String botId) {
        List<Job> out = new ArrayList<>();
        for (Job j : load(dir)) if (j.botId.equals(botId)) out.add(j);
        return out;
    }

    /** Insert or replace, work out the next run, save. */
    static void put(File dir, Job job) {
        synchronized (LOCK) {
            List<Job> all = load(dir);
            job.nextDue = SchedLogic.nextRun(job.spec(), System.currentTimeMillis());
            boolean done = false;
            for (int i = 0; i < all.size(); i++) if (all.get(i).id.equals(job.id)) { all.set(i, job); done = true; }
            if (!done) all.add(job);
            saveAll(dir, all);
        }
    }

    static void delete(File dir, String id) {
        synchronized (LOCK) {
            List<Job> all = load(dir), keep = new ArrayList<>();
            for (Job j : all) if (!j.id.equals(id)) keep.add(j);
            saveAll(dir, keep);
        }
    }

    static void deleteForBot(Context ctx, String botId) {
        for (Job j : forBot(ctx.getFilesDir(), botId)) { cancelAlarm(ctx, j.id); delete(ctx.getFilesDir(), j.id); }
    }

    static void setState(Context ctx, String id, String state) {
        synchronized (LOCK) {
            List<Job> all = load(ctx.getFilesDir());
            for (Job j : all) if (j.id.equals(id)) { j.state = state; j.nextDue = SchedLogic.nextRun(j.spec(), System.currentTimeMillis()); }
            saveAll(ctx.getFilesDir(), all);
        }
        rescheduleAll(ctx, false);
    }

    static void clearWaiting(File dir, String botId) {
        synchronized (LOCK) {
            List<Job> all = load(dir); boolean ch = false;
            for (Job j : all) if (j.botId.equals(botId) && !j.waiting.isEmpty()) { j.waiting = ""; ch = true; }
            if (ch) saveAll(dir, all);
        }
    }

    // ------------------------------------------------------------------ alarms

    private static PendingIntent alarmIntent(Context ctx, String jobId) {
        Intent i = new Intent(ctx, SchedReceiver.class).setAction(FIRE).setData(Uri.parse("sourcebots-sched://job/" + jobId)).putExtra("id", jobId);
        return PendingIntent.getBroadcast(ctx, jobId.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void cancelAlarm(Context ctx, String jobId) { ((AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE)).cancel(alarmIntent(ctx, jobId)); }

    static boolean canExact(Context ctx) {
        return Build.VERSION.SDK_INT < 31 || ((AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE)).canScheduleExactAlarms();
    }

    private static void setAlarm(Context ctx, String jobId, long when) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = alarmIntent(ctx, jobId);
        try {
            if (canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        } catch (SecurityException e) {   // exact permission taken away between the check and the call
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
        }
    }

    /**
     * (Re)sets one alarm per On job. With catchUp, a run that came due while the tablet was off (within 6 hours) runs once now;
     * older missed runs are skipped. Safe to call often: claiming a due run is atomic.
     */
    static void rescheduleAll(Context ctx, boolean catchUp) {
        Context app = ctx.getApplicationContext();
        File dir = app.getFilesDir();
        long now = System.currentTimeMillis();
        List<String> runNow = new ArrayList<>();
        synchronized (LOCK) {
            List<Job> all = load(dir);
            for (Job j : all) {
                cancelAlarm(app, j.id);
                if (!SchedLogic.ON.equals(j.state)) { j.nextDue = -1; continue; }
                if (catchUp && j.nextDue > 0 && j.nextDue <= now) {
                    if (now - j.nextDue <= SchedLogic.CATCH_UP_MS) runNow.add(j.id);
                    j.nextDue = SchedLogic.nextRun(j.spec(), now);
                } else {
                    j.nextDue = SchedLogic.nextRun(j.spec(), now);
                }
                if (j.nextDue > 0) setAlarm(app, j.id, j.nextDue);
            }
            saveAll(dir, all);
        }
        for (String id : runNow) startRun(app, id);
    }

    /** An alarm fired: if the job is really due, move it to its following run, set that alarm, and start this run. */
    static void onAlarm(Context ctx, String jobId) {
        Context app = ctx.getApplicationContext();
        File dir = app.getFilesDir();
        long now = System.currentTimeMillis();
        boolean run = false;
        synchronized (LOCK) {
            List<Job> all = load(dir);
            for (Job j : all) {
                if (!j.id.equals(jobId)) continue;
                cancelAlarm(app, j.id);
                if (!SchedLogic.ON.equals(j.state)) { j.nextDue = -1; break; }
                if (j.nextDue > now + 5000) { setAlarm(app, j.id, j.nextDue); break; }   // fired early: wait
                run = j.nextDue > 0 && now - j.nextDue <= SchedLogic.CATCH_UP_MS;
                j.nextDue = SchedLogic.nextRun(j.spec(), now);
                if (j.nextDue > 0) setAlarm(app, j.id, j.nextDue);
            }
            saveAll(dir, all);
        }
        if (run) startRun(app, jobId);
    }

    /** Hands a run to JobScheduler (expedited where Android has it) so it can outlive the broadcast. Falls back to a plain thread. */
    static void startRun(Context app, String jobId) {
        try {
            JobScheduler js = (JobScheduler) app.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            PersistableBundle ex = new PersistableBundle(); ex.putString("id", jobId);
            JobInfo.Builder b = new JobInfo.Builder(0x5C0000 + (jobId.hashCode() & 0xFFFF), new ComponentName(app, SchedJobService.class)).setExtras(ex);
            if (Build.VERSION.SDK_INT >= 31) b.setExpedited(true); else b.setOverrideDeadline(0);
            if (js.schedule(b.build()) == JobScheduler.RESULT_SUCCESS) return;
        } catch (Throwable ignored) {}
        RUN.execute(() -> runJob(app, jobId, false));
    }

    // ------------------------------------------------------------------ running a job

    /** Runs one job now, on the calling (background) thread. Returns a one-line result. */
    static String runJob(Context ctx, String jobId, boolean manual) {
        final Context app = ctx.getApplicationContext();
        final File dir = app.getFilesDir();
        final SharedPreferences prefs = app.getSharedPreferences("sourcebots", Context.MODE_PRIVATE);
        Job job = find(dir, jobId);
        if (job == null) return "That schedule was removed.";
        Store store = new Store(dir);
        Store.Bot bot = store.bot(job.botId);
        ConnRun conns = new ConnRun(dir, prefs);
        if (bot == null) return finish(app, dir, job, null, null, "The bot was removed, so nothing ran.", "", manual, store, conns, false);
        if (Brain.knowledge.isEmpty()) loadKnowledge(app);
        String label = job.name.isEmpty() ? "Scheduled job" : job.name;
        String userText = "\u23F0 Scheduled \u201C" + label + "\u201D" + (job.prompt.isEmpty() ? "" : ": " + job.prompt);
        String reply = "", error = null;
        if (!job.prompt.isEmpty()) {
            List<Store.Msg> hist = new ArrayList<>(store.messages(bot.id));
            hist.add(new Store.Msg("user", userText + "\n(This is a scheduled run, not a live chat. Do the job now and keep it short. If an action is needed, write the ACTION line.)"));
            try { reply = Brain.ask(prefs, bot, hist, new Biz(dir).snapshot(), conns.forBrain()); } catch (Exception e) { error = MainActivity.errText(e); }
        }
        if (error != null) return finish(app, dir, job, bot, userText, "Couldn't finish: " + error, "", manual, store, conns, false);
        String clean = SchedLogic.stripActions(reply);
        List<String> lines = new ArrayList<>(Actions.lines(reply));
        if (!job.action.isEmpty()) lines.add(0, SchedLogic.fillAction(job.action, clean));
        StringBuilder status = new StringBuilder(), taps = new StringBuilder(), tapNames = new StringBuilder();
        boolean allOk = true;
        for (String line : lines) {
            String[] f = Actions.fields(line, 7);
            String title = Actions.title(f[0]);
            if (title == null) { status.append("\n\u2717 Skipped an action SourceBots doesn't know: ").append(f[0]); continue; }
            if (SchedLogic.isAuto(f[0])) {
                try { String res = runAuto(conns, f, line); status.append("\n\u2713 ").append(title).append(": ").append(res); }
                catch (Exception e) { allOk = false; String m = MainActivity.errText(e); status.append("\n\u2717 ").append(title).append(" failed: ").append(m); }
            } else {
                taps.append("\nACTION: ").append(line);
                if (tapNames.length() > 0) tapNames.append(", ");
                tapNames.append(title);
            }
        }
        String body = (clean.isEmpty() ? (lines.isEmpty() ? "(no reply)" : "") : clean) + status + (taps.length() > 0 ? "\n\nThis needs your tap before it happens (open this chat and review the card):" + taps : "");
        return finish(app, dir, job, bot, userText, body.trim(), tapNames.toString(), manual, store, conns, allOk);
    }

    private static String firstLine(String s) {
        for (String l : s.split("\n")) if (!l.trim().isEmpty()) return l.trim().length() > 140 ? l.trim().substring(0, 139) + "\u2026" : l.trim();
        return "";
    }

    /** Posts to the chat, logs, updates the job, notifies. Returns the one-line result. */
    private static String finish(Context app, File dir, Job job, Store.Bot bot, String userText, String body, String tapNames, boolean manual, Store store, ConnRun conns, boolean ok) {
        boolean needsTap = !tapNames.isEmpty();
        String label = job.name.isEmpty() ? "Scheduled job" : job.name;
        String result = firstLine(body.replaceAll("(?m)^ACTION:.*$", "").trim());
        if (result.isEmpty()) result = needsTap ? "Needs your tap: " + tapNames : "Done.";
        if (bot != null) {
            synchronized (LOCK) {
                List<Store.Msg> m = store.messages(bot.id);
                if (userText != null) m.add(new Store.Msg("user", userText));
                m.add(new Store.Msg("assistant", body));
                store.saveMessages(bot.id, m);
            }
        }
        boolean good = bot != null && ok && !body.startsWith("Couldn't finish");
        conns.log("SCHEDULE", null, label + (bot == null ? "" : " \u00b7 " + bot.name) + (manual ? " (run now)" : ""), needsTap ? result + " (waiting for your tap: " + tapNames + ")" : result, good);
        synchronized (LOCK) {
            List<Job> all = load(dir);
            for (Job j : all) if (j.id.equals(job.id)) {
                j.lastRun = System.currentTimeMillis();
                j.lastResult = (good ? "" : "\u2717 ") + result;
                j.waiting = needsTap ? tapNames : "";
            }
            saveAll(dir, all);
        }
        if (!manual && bot != null) notifyRun(app, job, bot, needsTap ? "Needs your tap: " + tapNames : result, !good);
        Runnable r = onChange;
        if (r != null) r.run();
        return needsTap ? "Needs your tap: " + tapNames : result;
    }

    static void notifyRun(Context app, Job job, Store.Bot bot, String text, boolean failed) {
        try {
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CH, "Bot schedules", NotificationManager.IMPORTANCE_DEFAULT));
            Intent open = new Intent(app, MainActivity.class).putExtra("schedBot", bot.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(app, job.id.hashCode(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            String title = (job.name.isEmpty() ? "Scheduled job" : job.name) + " \u00b7 " + bot.name + (failed ? " (problem)" : "");
            Notification n = new Notification.Builder(app, CH).setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(title)
                    .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true).build();
            nm.notify(job.id.hashCode(), n);
        } catch (SecurityException ignored) {} catch (Exception ignored) {}
    }

    private static void loadKnowledge(Context app) {
        StringBuilder kb = new StringBuilder();
        for (String kf : new String[]{"00-GSAI-and-Sevz-INDEX.md", "01-GitHub-repos-and-builds.md", "02-Build-guardrails.md"}) {
            try (java.io.InputStream in = app.getAssets().open("knowledge/" + kf)) { java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(); Installer.copy(in, o); kb.append(o.toString("UTF-8")).append("\n"); } catch (Exception ignored) {}
        }
        Brain.knowledge = kb.toString();
    }

    // ------------------------------------------------------------------ Email / Post / Do without a screen (same rules as the cards)

    private static ConnSpec pick(ConnRun conns, String kind, String name) throws Exception {
        if (name != null && !name.isEmpty()) {
            ConnSpec c = conns.find(name);
            if (c != null) return c;
            throw new Exception("No connection named \u201C" + name + "\u201D. Add it in Settings, Connections.");
        }
        ConnSpec c = conns.firstOfKind(kind);
        if (c == null) throw new Exception("No " + kind + " connection yet. Add one in Settings, Connections.");
        return c;
    }

    private static Map<String, String> params(String[] f, int start) {
        StringBuilder b = new StringBuilder();
        for (int i = start; i < f.length; i++) if (f[i] != null && !f[i].isEmpty()) { if (b.length() > 0) b.append("; "); b.append(f[i]); }
        String s = b.toString();
        return s.contains("=") ? ConnSpec.kv(s) : new LinkedHashMap<String, String>();
    }

    static String runAuto(ConnRun conns, String[] f, String line) throws Exception {
        ConnSpec c = null;
        String what = line;
        try {
            Map<String, String> p;
            boolean named = conns.find(f[1]) != null;
            if ("EMAIL".equals(f[0])) {
                c = pick(conns, "email", named ? f[1] : null);
                int i = named ? 2 : 1;
                p = params(f, i);
                if (p.isEmpty()) { if (i < f.length) p.put("to", f[i]); if (i + 1 < f.length) p.put("subject", f[i + 1]); if (i + 2 < f.length) p.put("text", f[i + 2]); }
            } else if ("POST".equals(f[0])) {
                c = pick(conns, "post", named ? f[1] : null);
                p = params(f, named ? 2 : 1);
                if (p.isEmpty()) { StringBuilder t = new StringBuilder(); for (int i = named ? 2 : 1; i < f.length; i++) { if (f[i].isEmpty()) continue; if (t.length() > 0) t.append(" | "); t.append(f[i]); } p.put("text", t.toString()); }
            } else {   // DO
                c = pick(conns, "other", f[1]);
                p = params(f, 2);
            }
            if (!c.vaultRefs().isEmpty()) throw new Exception("The " + c.name + " connection uses a saved login or card, so it waits for your tap. Schedules never use the hand-over panel.");   // v0.7.6
            List<String> miss = conns.missingSecrets(c);
            if (!miss.isEmpty()) throw new Exception("Save the secret " + miss.get(0) + " on the " + c.name + " connection first.");
            ConnRun.Req r = conns.build(c, p);
            what = r.preview;
            String res = conns.send(c, r);
            conns.log(f[0], c, what + "\n(scheduled run)", res, true);
            return res;
        } catch (Exception e) {
            conns.log(f[0], c, what + "\n(scheduled run)", MainActivity.errText(e), false);
            throw e;
        }
    }

    // ------------------------------------------------------------------ chat merge and display helpers

    /** Adds messages a scheduled run saved to disk that the open chat list doesn't have yet. */
    static void mergeFromDisk(Store store, String botId, List<Store.Msg> list) {
        List<Store.Msg> disk = store.messages(botId);
        boolean added = false;
        for (Store.Msg d : disk) {
            boolean have = false;
            for (Store.Msg m : list) if (m.t == d.t && m.role.equals(d.role) && m.text.equals(d.text)) { have = true; break; }
            if (!have) { list.add(d); added = true; }
        }
        if (added) Collections.sort(list, (a, b) -> Long.compare(a.t, b.t));
    }

    static String when(long t) {
        if (t <= 0) return "";
        java.time.ZonedDateTime z = java.time.Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault());
        return z.format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d 'at' h:mm a", Locale.US));
    }

    static String nextText(Job j) {
        SchedLogic.Spec s = j.spec();
        long now = System.currentTimeMillis();
        if (SchedLogic.ON.equals(j.state)) {
            long n = SchedLogic.nextRun(s, now);
            return n < 0 ? "Finished: no more runs" : "Next run: " + when(n);
        }
        long n = SchedLogic.nextOccurrence(s, now);
        String st = SchedLogic.PAUSED.equals(j.state) ? "Paused" : "Off";
        return n < 0 ? st + " (no more runs)" : st + ". Would run next: " + when(n);
    }
}
