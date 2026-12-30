package com.sourcebots.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

/** Fires saved reminders as notifications. A message reminder's notification opens the prefilled draft; she still presses send. */
public class ReminderReceiver extends BroadcastReceiver {
    static final String CH = "reminders";

    @Override
    public void onReceive(Context ctx, Intent i) {
        Biz biz = new Biz(ctx.getFilesDir());
        if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || "android.intent.action.MY_PACKAGE_REPLACED".equals(i.getAction())) { scheduleAll(ctx, biz); try { PayRun.rescheduleAll(ctx); } catch (Exception ignored) {} return; }
        if (DAILY.equals(i.getAction())) { daily(ctx); scheduleDaily(ctx); return; }
        String id = i.getStringExtra("id");
        for (JSONObject r : Biz.list(biz.reminders)) if (r.optString("id").equals(id) && !r.optBoolean("done")) notify(ctx, biz, r);
    }

    static void notify(Context ctx, Biz biz, JSONObject r) {
        // Always lands on SourceBots' lock first; the draft opens only after the right code.
        Intent open = new Intent(ctx, MainActivity.class).putExtra("reminder", r.optString("id"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        String body = r.optString("text").isEmpty() ? "Tap to open SourceBots" : "Tap, enter your code, and the draft opens: " + r.optString("text");
        EcoNotify.notify(ctx, EcoNotify.CH_ISSUES, r.optString("id").hashCode(), r.optString("title"), body, open);
    }

    static void schedule(Context ctx, JSONObject r) {
        if (r.optBoolean("done")) return;
        long when = r.optLong("when");
        if (when <= System.currentTimeMillis()) return;
        Intent i = new Intent(ctx, ReminderReceiver.class).putExtra("id", r.optString("id"));
        PendingIntent pi = PendingIntent.getBroadcast(ctx, r.optString("id").hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        ((AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE)).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
    }

    static void cancel(Context ctx, JSONObject r) {
        Intent i = new Intent(ctx, ReminderReceiver.class).putExtra("id", r.optString("id"));
        PendingIntent pi = PendingIntent.getBroadcast(ctx, r.optString("id").hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        ((AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE)).cancel(pi);
    }

    static void scheduleAll(Context ctx, Biz biz) {
        try { for (JSONObject r : Biz.list(biz.reminders)) schedule(ctx, r); } catch (Exception ignored) {}
        try { scheduleDaily(ctx); } catch (Exception ignored) {}
        try { Sched.rescheduleAll(ctx, true); } catch (Exception ignored) {}   // v0.7: bot schedules come back after a reboot or an update
    }

    static final String DAILY = "com.sourcebots.app.DAILY_REPORT";

    /** One inexact alarm a day at 9 PM: a count-only summary (no names or addresses on the lock screen). */
    static void scheduleDaily(Context ctx) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.set(java.util.Calendar.HOUR_OF_DAY, 21); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0);
        if (c.getTimeInMillis() <= System.currentTimeMillis() + 60000) c.add(java.util.Calendar.DAY_OF_MONTH, 1);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 4242, new Intent(ctx, ReminderReceiver.class).setAction(DAILY), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        ((AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE)).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, c.getTimeInMillis(), pi);
    }

    static void daily(Context ctx) {
        if (!ctx.getSharedPreferences("sourcebots", Context.MODE_PRIVATE).getBoolean("dailyReport", true)) return;
        String r = ConnRun.todayReport(ctx.getFilesDir(), false);
        Intent open = new Intent(ctx, MainActivity.class).putExtra("report", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        String first = r.split("\n")[0];
        EcoNotify.notify(ctx, EcoNotify.CH_STATUS, 4243, "SourceBots today", first, open);
    }
}
