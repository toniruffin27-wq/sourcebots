package com.sourcebots.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** v0.7.7: wakes for a payment rule's alarm and runs it off the main thread. */
public class PayReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent i) {
        if (!PayRun.FIRE.equals(i.getAction())) return;
        final String id = i.getStringExtra("id");
        if (id == null) return;
        final PendingResult pr = goAsync();
        final Context app = ctx.getApplicationContext();
        new Thread(() -> { try { PayRun.onAlarm(app, id); } finally { pr.finish(); } }).start();
    }
}
