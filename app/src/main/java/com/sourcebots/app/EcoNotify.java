package com.sourcebots.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

/**
 * v0.9.0 one place for Source ecosystem notification channels and Android 13+ permission handling.
 * Channels: source_status (default), ecosystem_issues (high), playback (low). Never put secrets in notification text.
 */
public final class EcoNotify {
    private EcoNotify() {}

    public static final String CH_STATUS = "source_status";
    public static final String CH_ISSUES = "ecosystem_issues";
    public static final String CH_PLAYBACK = "playback";
    public static final int AUTONOMY_ID = 0x5B07;

    public static int importance(String channel) {
        if (CH_ISSUES.equals(channel)) return NotificationManager.IMPORTANCE_HIGH;
        if (CH_PLAYBACK.equals(channel)) return NotificationManager.IMPORTANCE_LOW;
        return NotificationManager.IMPORTANCE_DEFAULT;
    }

    public static String channelName(String channel) {
        if (CH_ISSUES.equals(channel)) return "Ecosystem issues";
        if (CH_PLAYBACK.equals(channel)) return "Playback";
        return "Source status";
    }

    public static boolean allowed(Context c) {
        if (c == null) return false;
        if (Build.VERSION.SDK_INT >= 33
                && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return false;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            return nm != null && (Build.VERSION.SDK_INT < 24 || nm.areNotificationsEnabled());
        } catch (Exception e) { return false; }
    }

    public static void ensureChannels(Context c) {
        if (c == null) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        for (String id : new String[]{CH_STATUS, CH_ISSUES, CH_PLAYBACK}) {
            if (nm.getNotificationChannel(id) != null) continue;
            NotificationChannel ch = new NotificationChannel(id, channelName(id), importance(id));
            ch.setDescription(channelName(id));
            if (CH_ISSUES.equals(id)) ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
    }

    public static void notify(Context c, String channel, int id, String title, String text) {
        notify(c, channel, id, title, text, null);
    }

    public static void notify(Context c, String channel, int id, String title, String text, Intent customOpen) {
        if (!allowed(c)) return;
        ensureChannels(c);
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Intent open = customOpen != null ? customOpen : new Intent(c, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = new Notification.Builder(c, channel)
                    .setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(safe(title))
                    .setContentText(safe(text))
                    .setStyle(new Notification.BigTextStyle().bigText(safe(text)))
                    .setContentIntent(pi)
                    .setAutoCancel(true);
            if (Build.VERSION.SDK_INT >= 31) b.setVisibility(Notification.VISIBILITY_PRIVATE);
            nm.notify(id, b.build());
        } catch (SecurityException ignored) { /* permission was refused; core features keep working */ }
        catch (Exception ignored) {}
    }

    public static void status(Context c, int id, String title, String text) {
        notify(c, CH_STATUS, id, title, text);
    }

    /** v0.9.1: ongoing notification while a bot acts alone, with a Stop action that works from any app. */
    public static void ongoingWithStop(Context c, int id, String title, String text) {
        if (!allowed(c)) return;
        ensureChannels(c);
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Intent open = new Intent(c, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Intent stop = new Intent(c, AutonomyStopReceiver.class).setAction(AutonomyStopReceiver.ACTION_STOP);
            PendingIntent stopPi = PendingIntent.getBroadcast(c, id + 1, stop, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = new Notification.Builder(c, CH_STATUS)
                    .setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle(safe(title))
                    .setContentText(safe(text))
                    .setStyle(new Notification.BigTextStyle().bigText(safe(text)))
                    .setContentIntent(pi)
                    .setOngoing(true)
                    .setAutoCancel(false)
                    .addAction(new Notification.Action.Builder(R.drawable.ic_notify, "Stop", stopPi).build());
            if (Build.VERSION.SDK_INT >= 31) b.setVisibility(Notification.VISIBILITY_PRIVATE);
            nm.notify(id, b.build());
        } catch (SecurityException ignored) { /* permission was refused; the in-app Stop button still works */ }
        catch (Exception ignored) {}
    }

    public static void cancel(Context c, int id) {
        if (c == null) return;
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(id);
        } catch (Exception ignored) {}
    }

    public static void status(Context c, int id, String title, String text, Intent open) {
        notify(c, CH_STATUS, id, title, text, open);
    }

    public static void issue(Context c, int id, String title, String text) {
        notify(c, CH_ISSUES, id, title, text);
    }

    public static void issue(Context c, int id, String title, String text, Intent open) {
        notify(c, CH_ISSUES, id, title, text, open);
    }

    private static String safe(String s) { return s == null ? "" : s; }
}
