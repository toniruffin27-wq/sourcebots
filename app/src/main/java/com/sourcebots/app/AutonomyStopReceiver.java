package com.sourcebots.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** v0.9.1: Stop action from the running notification, and from other apps that use an explicit stop broadcast. */
public class AutonomyStopReceiver extends BroadcastReceiver {
    public static final String ACTION_STOP = "com.sourcebots.app.AUTONOMY_STOP";
    public static final String EXTRA_WHY = "why";

    @Override public void onReceive(Context c, Intent i) {
        String why = i == null ? "" : i.getStringExtra(EXTRA_WHY);
        if (why == null || why.trim().isEmpty()) why = "Stopped by you";
        boolean wasRunning = AutonomyEngine.running() || HandsRun.running();
        AutonomyEngine.stopAll(why);
        HandsRun.stopAll(why);
        if (c != null) {
            EcoNotify.cancel(c, EcoNotify.AUTONOMY_ID);
            if (wasRunning) new ConnRun(c.getFilesDir(), c.getSharedPreferences("sourcebots", Context.MODE_PRIVATE))
                    .log("AUTONOMY", null, "Stop", why, true);
        }
    }
}
