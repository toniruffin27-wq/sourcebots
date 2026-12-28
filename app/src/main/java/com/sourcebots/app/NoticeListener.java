package com.sourcebots.app;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;

/**
 * v0.8.18: other apps' notifications, only if she turns this on in Android Settings.
 * One-time codes, password managers, banking/payment/wallet apps and secret screens stay off limits.
 */
public final class NoticeListener extends NotificationListenerService {
    static volatile NoticeListener on;
    static volatile String lastSafe = "";

    @Override public void onListenerConnected() { on = this; }
    @Override public void onListenerDisconnected() { if (on == this) on = null; }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        String line = line(sbn);
        if (line != null) lastSafe = line;
    }

    static String line(StatusBarNotification sbn) {
        if (sbn == null) return null;
        String pkg = sbn.getPackageName();
        Notification n = sbn.getNotification();
        CharSequence title = n.extras == null ? null : n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = n.extras == null ? null : n.extras.getCharSequence(Notification.EXTRA_TEXT);
        String t = title == null ? "" : title.toString();
        String b = text == null ? "" : text.toString();
        if (SafetyPolicy.refuseNotice(pkg, t, b) != null) return null;
        String s = (t + " " + b).trim();
        return s.isEmpty() ? null : pkg + ": " + HelperLogic.scrub(s);
    }

    static List<String> snapshot() {
        List<String> out = new ArrayList<>();
        NoticeListener l = on;
        if (l == null) return out;
        try {
            StatusBarNotification[] all = l.getActiveNotifications();
            if (all == null) return out;
            for (StatusBarNotification s : all) {
                String line = line(s);
                if (line != null && out.size() < 20) out.add(line);
            }
        } catch (SecurityException ignored) {}
        return out;
    }

    static String forBrain() {
        List<String> s = snapshot();
        if (s.isEmpty()) return lastSafe.isEmpty() ? "No other-app notifications are available (turn on the listener in Android Settings, or none are safe to read)." : lastSafe;
        StringBuilder b = new StringBuilder();
        for (String x : s) b.append("\u2022 ").append(x).append('\n');
        return b.toString().trim();
    }
}
