package com.sourcebots.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * v0.7.7: PIN-gated recurring payments. Rules live in files/payments.json (no secrets); the payment PIN is only a PBKDF2 hash in prefs.
 * A due rule pays by itself only if PayLogic.check passes. Otherwise, and on any verification (2FA / one-time code) step,
 * it stops, marks the rule waiting and notifies her. A notification follows every payment.
 */
final class PayRun {
    private PayRun() {}
    static final String FIRE = "com.sourcebots.app.PAY_FIRE";
    private static final String CH = "payments";
    private static final Object LOCK = new Object();

    // ------------------------------------------------------------------ PIN

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("sourcebots", Context.MODE_PRIVATE); }
    static boolean hasPin(Context c) { return prefs(c).getString("payPinHash", null) != null; }

    static void setPin(Context c, String pin) throws Exception {
        String why = PayLogic.pinProblem(pin);
        if (why != null) throw new Exception(why);
        prefs(c).edit().putString("payPinHash", PayLogic.hashPin(pin, new SecureRandom())).commit();
    }

    static PayLogic.Guard guard(Context c) {
        SharedPreferences p = prefs(c);
        PayLogic.Guard g = new PayLogic.Guard();
        g.fails = p.getInt("payFails", 0); g.lockedUntil = p.getLong("payLockedUntil", 0); g.lockedAt = p.getLong("payLockedAt", 0);
        return g;
    }

    private static void saveGuard(Context c, PayLogic.Guard g) {
        prefs(c).edit().putInt("payFails", g.fails).putLong("payLockedUntil", g.lockedUntil).putLong("payLockedAt", g.lockedAt).commit();
    }

    /** Minutes still locked, or 0. */
    static long lockedMinutes(Context c) {
        PayLogic.Guard g = guard(c);
        long ms = PayLogic.lockedFor(g, System.currentTimeMillis());
        saveGuard(c, g);
        return ms == 0 ? 0 : Math.max(1, (ms + 59_999) / 60_000);
    }

    /** null when the PIN is right; otherwise what to tell her. Never logs the PIN. */
    static String verify(Context c, String pin) {
        long now = System.currentTimeMillis();
        PayLogic.Guard g = guard(c);
        long ms = PayLogic.lockedFor(g, now);
        if (ms > 0) { saveGuard(c, g); return "Payments are locked after 5 wrong PINs. Try again in " + Math.max(1, (ms + 59_999) / 60_000) + " min."; }
        if (PayLogic.checkPin(pin, prefs(c).getString("payPinHash", null))) { PayLogic.onRight(g); saveGuard(c, g); return null; }
        boolean locked = PayLogic.onWrong(g, now);
        saveGuard(c, g);
        new ConnRun(c.getFilesDir(), prefs(c)).log("PAY", null, "Wrong payment PIN", locked ? "payments locked for 30 minutes" : "wrong PIN", false);
        return locked ? "Wrong PIN. Payments are now locked for 30 minutes." : "Wrong PIN. " + (PayLogic.MAX_FAILS - g.fails) + " tries left before a 30-minute lock.";
    }

    // ------------------------------------------------------------------ rules

    static List<PayLogic.Rule> load(Context c) {
        List<PayLogic.Rule> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Store.read(new File(c.getFilesDir(), "payments.json"), "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                PayLogic.Rule r = new PayLogic.Rule();
                r.id = o.optString("id"); r.merchant = o.optString("merchant"); r.host = o.optString("host"); r.note = o.optString("note");
                r.every = o.optString("every", PayLogic.MONTHLY); r.currency = o.optString("currency", "USD"); r.status = o.optString("status", PayLogic.ACTIVE);
                r.waiting = o.optString("waiting"); r.amountCents = o.optLong("amount"); r.capCents = o.optLong("cap"); r.next = o.optLong("next");
                r.confirmedAt = o.optLong("confirmedAt"); r.day = o.optInt("day", 1); r.hour = o.optInt("hour", 9); r.minute = o.optInt("minute", 0);
                r.confirmed = o.optBoolean("confirmed");
                out.add(r);
            }
        } catch (Exception ignored) {}
        return out;
    }

    static void save(Context c, List<PayLogic.Rule> list) {
        try {
            JSONArray a = new JSONArray();
            for (PayLogic.Rule r : list) a.put(new JSONObject().put("id", r.id).put("merchant", r.merchant).put("host", r.host).put("note", r.note)
                    .put("every", r.every).put("currency", r.currency).put("status", r.status).put("waiting", r.waiting).put("amount", r.amountCents)
                    .put("cap", r.capCents).put("next", r.next).put("confirmedAt", r.confirmedAt).put("day", r.day).put("hour", r.hour).put("minute", r.minute)
                    .put("confirmed", r.confirmed));
            Store.write(new File(c.getFilesDir(), "payments.json"), a.toString());
        } catch (Exception ignored) {}
    }

    static PayLogic.Rule find(List<PayLogic.Rule> list, String id) { for (PayLogic.Rule r : list) if (r.id.equals(id)) return r; return null; }

    /** Saves a rule she has just confirmed with her PIN (the caller checked the PIN). */
    static void confirmNew(Context c, PayLogic.Rule r, ConnSpec merchant) {
        synchronized (LOCK) {
            List<PayLogic.Rule> all = load(c);
            r.id = java.util.UUID.randomUUID().toString();
            r.host = PayLogic.hostOf(merchant.url);
            r.confirmed = true; r.confirmedAt = System.currentTimeMillis(); r.status = PayLogic.ACTIVE; r.waiting = "";
            r.next = PayLogic.next(r, System.currentTimeMillis(), TimeZone.getDefault());
            all.add(r);
            save(c, all);
            setAlarm(c, r);
            new ConnRun(c.getFilesDir(), prefs(c)).log("PAY", merchant, "New payment rule confirmed with your PIN: " + PayLogic.describe(r), "next " + new java.text.SimpleDateFormat("MMM d, h:mm a", java.util.Locale.US).format(new java.util.Date(r.next)), true);
        }
    }

    static void setStatus(Context c, String id, String status, String merchantHostIfReconfirm) {
        synchronized (LOCK) {
            List<PayLogic.Rule> all = load(c);
            PayLogic.Rule r = find(all, id);
            if (r == null) return;
            r.status = status;
            if (!PayLogic.WAITING.equals(status)) r.waiting = "";
            if (merchantHostIfReconfirm != null) { r.host = merchantHostIfReconfirm; r.confirmedAt = System.currentTimeMillis(); }
            if (PayLogic.ACTIVE.equals(status)) { r.next = PayLogic.next(r, System.currentTimeMillis(), TimeZone.getDefault()); save(c, all); setAlarm(c, r); }
            else { save(c, all); cancelAlarm(c, id); }
        }
    }

    static void remove(Context c, String id) {
        synchronized (LOCK) {
            List<PayLogic.Rule> all = load(c);
            PayLogic.Rule r = find(all, id);
            if (r == null) return;
            all.remove(r); save(c, all); cancelAlarm(c, id);
            new ConnRun(c.getFilesDir(), prefs(c)).log("PAY", null, "Payment rule removed: " + PayLogic.describe(r), "removed with your PIN", true);
        }
    }

    // ------------------------------------------------------------------ alarms

    private static PendingIntent alarmIntent(Context c, String id) {
        Intent i = new Intent(c, PayReceiver.class).setAction(FIRE).setData(Uri.parse("sourcebots-pay://rule/" + id)).putExtra("id", id);
        return PendingIntent.getBroadcast(c, ("pay" + id).hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    static void cancelAlarm(Context c, String id) { ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(alarmIntent(c, id)); }

    static void setAlarm(Context c, PayLogic.Rule r) {
        if (!PayLogic.ACTIVE.equals(r.status) || r.next <= 0) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = alarmIntent(c, r.id);
        try {
            if (Sched.canExact(c)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.next, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.next, pi);
        } catch (SecurityException e) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, r.next, pi); }
    }

    /** After a reboot or clock change. A payment that came due while the tablet was off or asleep does not catch up by itself: it waits for her tap. */
    static void rescheduleAll(Context c) {
        synchronized (LOCK) {
            List<PayLogic.Rule> all = load(c);
            long now = System.currentTimeMillis();
            boolean changed = false;
            for (PayLogic.Rule r : all) {
                if (!PayLogic.ACTIVE.equals(r.status)) continue;
                if (r.next > 0 && r.next < now - 10 * 60_000L) {
                    r.status = PayLogic.WAITING; r.waiting = "This payment came due while the tablet was off. It waits for your tap."; changed = true;
                    notify(c, r, "Payment waiting for your tap", PayLogic.describe(r) + "\n" + r.waiting);
                } else setAlarm(c, r);
            }
            if (changed) save(c, all);
        }
    }

    // ------------------------------------------------------------------ running

    static void onAlarm(Context c, String id) {
        String res = run(c, id, false);
        if (res != null) android.util.Log.i("SourceBots", "payment rule run finished");   // no amounts, merchants or values in the system log
    }

    /** Runs one rule now. byTap: she pressed Pay now and entered her PIN (the caller checked it). Returns a plain outcome. */
    static String run(Context c, String id, boolean byTap) {
        synchronized (LOCK) {
            List<PayLogic.Rule> all = load(c);
            PayLogic.Rule r = find(all, id);
            if (r == null) return "That rule isn't there any more.";
            if (!byTap && PayLogic.ACTIVE.equals(r.status) && r.next > System.currentTimeMillis() + 60_000L) { setAlarm(c, r); return "Not due yet."; }
            ConnRun conns = new ConnRun(c.getFilesDir(), prefs(c));
            ConnSpec m = conns.find(r.merchant);
            String stop = m == null ? "The " + r.merchant + " connection isn't there any more."
                    : PayLogic.check(r, m.name, m.kind, PayLogic.hostOf(m.url), r.amountCents, byTap);
            if (stop == null && !conns.missingSecrets(m).isEmpty()) stop = "Save the secret " + conns.missingSecrets(m).get(0) + " on the " + m.name + " connection first.";
            if (stop != null) return waitFor(c, all, r, m, stop);
            Map<String, String> p = new LinkedHashMap<>();
            p.put("amount", PayLogic.plain(r.amountCents)); p.put("amount_cents", String.valueOf(r.amountCents));
            p.put("currency", r.currency); p.put("note", r.note); p.put("merchant", r.merchant);
            String what = PayLogic.describe(r) + (byTap ? " (you tapped Pay now)" : " (payment rule)");
            String result;
            try {
                ConnRun.Req q = conns.build(m, p, true);
                result = conns.send(m, q);
            } catch (Exception e) {
                String msg = MainActivity.errText(e);
                if (PayLogic.needsVerification(msg)) return waitFor(c, all, r, m, "The merchant asked for a verification step (2FA or a one-time code). Finish it with the merchant yourself, then tap Pay now.");
                conns.log("PAY", m, what, msg, false);
                return waitFor(c, all, r, m, "The payment didn't go through: " + msg);
            }
            if (PayLogic.needsVerification(result)) {
                conns.log("PAY", m, what, "stopped: the merchant asked for a verification step", false);
                return waitFor(c, all, r, m, "The merchant asked for a verification step (2FA or a one-time code). Finish it with the merchant yourself, then tap Pay now.");
            }
            r.status = PayLogic.ACTIVE; r.waiting = "";
            r.next = PayLogic.next(r, System.currentTimeMillis(), TimeZone.getDefault());
            save(c, all);
            setAlarm(c, r);
            conns.log("PAY", m, what, result, true);
            String next = new java.text.SimpleDateFormat("EEE MMM d, h:mm a", java.util.Locale.US).format(new java.util.Date(r.next));
            notify(c, r, "Paid " + PayLogic.money(r.amountCents) + " to " + r.merchant, PayLogic.describe(r) + "\nMerchant answered: " + result + "\nNext: " + next);
            return "Paid " + PayLogic.money(r.amountCents) + " to " + r.merchant + ".";
        }
    }

    private static String waitFor(Context c, List<PayLogic.Rule> all, PayLogic.Rule r, ConnSpec m, String why) {
        r.status = PayLogic.WAITING; r.waiting = why;
        save(c, all);
        cancelAlarm(c, r.id);
        new ConnRun(c.getFilesDir(), prefs(c)).log("PAY", m, "Stopped: " + PayLogic.describe(r), why, false);
        notify(c, r, "Payment waiting for your tap", PayLogic.describe(r) + "\n" + why);
        return "Stopped: " + why;
    }

    static void notify(Context c, PayLogic.Rule r, String title, String text) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CH, "Payments", NotificationManager.IMPORTANCE_HIGH));
            Intent open = new Intent(c, MainActivity.class).putExtra("openPayments", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(c, ("payn" + r.id).hashCode(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            Notification.Builder b = new Notification.Builder(c, CH).setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title)
                    .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true);
            if (Build.VERSION.SDK_INT >= 31) b.setVisibility(Notification.VISIBILITY_PRIVATE);
            nm.notify(("payn" + r.id).hashCode(), b.build());
        } catch (Exception ignored) {}
    }
}
