package com.sourcebots.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** v0.7: wakes for a schedule alarm, and re-sets all alarms when the clock, time zone or exact-alarm permission changes. */
public class SchedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent i) {
        String a = i.getAction();
        if (Sched.FIRE.equals(a)) {
            String id = i.getStringExtra("id");
            if (id != null) Sched.onAlarm(ctx, id);
        } else if (Intent.ACTION_TIME_CHANGED.equals(a) || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
            Sched.rescheduleAll(ctx, false);
            try { PayRun.rescheduleAll(ctx); } catch (Exception ignored) {}
        } else if ("android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(a)) {
            Sched.rescheduleAll(ctx, false);
        }
    }
}
