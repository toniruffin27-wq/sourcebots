package com.sourcebots.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

/** v0.8.18: home-screen widget. Opens SourceBots (lock first). Shows the current bot name, or a locked line. */
public final class SourceBotsWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        SharedPreferences p = ctx.getSharedPreferences("sourcebots", Context.MODE_PRIVATE);
        Store store = new Store(ctx.getFilesDir());
        String botId = p.getString("currentBot", "");
        Store.Bot b = store.bot(botId);
        if (b == null && !store.bots.isEmpty()) b = store.bots.get(0);
        boolean locked = LockSession.lockOnCreate();
        String line = ExtrasLogic.widgetLine(b == null ? "" : b.name, locked);
        Intent open = new Intent(ctx, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(ctx, 8801, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        for (int id : ids) {
            RemoteViews v = new RemoteViews(ctx.getPackageName(), R.layout.widget_sourcebots);
            v.setTextViewText(R.id.widget_title, "SourceBots");
            v.setTextViewText(R.id.widget_line, line);
            v.setOnClickPendingIntent(R.id.widget_root, pi);
            mgr.updateAppWidget(id, v);
        }
    }
}
