package com.sourcebots.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Termux sends the result of a RUN_COMMAND here; it is kept on this tablet and shown on the Termux screen. */
public class TermuxResultReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent i) {
        Bundle r = i.getBundleExtra("result");
        String cmd = i.getStringExtra("cmd");
        String out;
        boolean ok;
        if (r == null) { out = "Termux sent no result."; ok = false; }
        else {
            int exit = r.getInt("exitCode", -1);
            String err = r.getString("errmsg", "");
            ok = exit == 0 && (err == null || err.isEmpty());
            out = "exit " + exit + (err == null || err.isEmpty() ? "" : " \u00b7 " + err) + "\n" + trim(r.getString("stdout", "")) + (r.getString("stderr", "").isEmpty() ? "" : "\n[stderr]\n" + trim(r.getString("stderr", "")));
        }
        ctx.getSharedPreferences("sourcebots", Context.MODE_PRIVATE).edit().putString("termuxLast", "$ " + cmd + "\n" + out).apply();
        if (RundownLogic.SEV_PURPOSE.equals(i.getStringExtra("purpose"))) {
            // v0.7.8: Sev's log lines for the Rundown, kept in this app's private storage only; replaced on each pull.
            String so = r == null ? "" : r.getString("stdout", "");
            if (so == null) so = "";
            if (so.length() > 60000) so = so.substring(so.length() - 60000);
            ctx.getSharedPreferences("sourcebots", Context.MODE_PRIVATE).edit()
                    .putString("rundownSev", ok ? so : "").putLong("rundownSevAt", ok ? System.currentTimeMillis() : 0L)
                    .putString("rundownSevErr", ok ? "" : out.length() > 300 ? out.substring(0, 300) : out).apply();
            Runnable cb = RundownUi.onSevPulled;
            if (cb != null) cb.run();
        }
        new ConnRun(ctx.getFilesDir(), ctx.getSharedPreferences("sourcebots", Context.MODE_PRIVATE)).log("TERMUX", null, String.valueOf(cmd), ok ? "done" : "failed (see Termux screen)", ok);
    }
    private static String trim(String s) { return s == null ? "" : s.length() > 4000 ? s.substring(0, 4000) + "\u2026" : s; }
}
