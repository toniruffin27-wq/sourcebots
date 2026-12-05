package com.sourcebots.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Result of an install Kate started. PENDING_USER_ACTION opens Android's own confirm screen. */
public class InstallReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context ctx, Intent i) {
        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String pkg = i.getStringExtra("pkg");
        if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) { confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); ctx.startActivity(confirm); }
            return;
        }
        boolean ok = st == PackageInstaller.STATUS_SUCCESS;
        String msg = ok ? "Installed " + pkg : "Not installed: " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        new ConnRun(ctx.getFilesDir(), ctx.getSharedPreferences("sourcebots", Context.MODE_PRIVATE)).log("INSTALL", null, String.valueOf(pkg), msg, ok);
        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show();
    }
}
