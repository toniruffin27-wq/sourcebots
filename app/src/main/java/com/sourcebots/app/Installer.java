package com.sourcebots.app;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * v0.5 updates for SourceBots, Great Source AI and Sevz. Downloads an APK, checks package + signer, and hands it to
 * Android's own installer (PackageInstaller), which shows its own confirm. Only ever started from Kate's Install tap.
 * SourceBots never changes or loads code while running.
 */
final class Installer {
    private Installer() {}

    static File dir(Context c) { File d = new File(c.getCacheDir(), "updates"); d.mkdirs(); return d; }
    static File apkFile(Context c, String pkg) { return new File(dir(c), pkg + ".apk"); }

    /** Drive API when Drive is connected (works for her private files), otherwise the public download link. */
    static void download(Context c, SharedPreferences p, String id, File dest) throws Exception {
        File tmp = new File(dest.getPath() + ".part");
        if (Google.connected(p)) {
            Google.F f = new Google.F(); f.id = id; f.mime = "application/vnd.android.package-archive";
            Google.download(p, f, tmp);
        } else {
            URL u = new URL(UpdateLogic.publicUrl(id));
            for (int hop = 0; hop < 6; hop++) {
                HttpURLConnection h = (HttpURLConnection) u.openConnection();
                h.setInstanceFollowRedirects(false); h.setConnectTimeout(15000); h.setReadTimeout(60000);
                int code = h.getResponseCode();
                if (code / 100 == 3) { u = new URL(u, h.getHeaderField("Location")); h.disconnect(); continue; }
                if (code != 200) throw new Exception("Drive answered " + code + ". If the file isn't shared by link, connect Google Drive in SourceBots first.");
                try (InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(tmp)) { copy(in, o); }
                break;
            }
        }
        byte[] head = new byte[4];
        try (InputStream in = new FileInputStream(tmp)) { if (in.read(head) < 4) head = null; }
        if (!UpdateLogic.isZipHeader(head)) { tmp.delete(); throw new Exception("Drive sent a web page, not an APK. Share the file by link or connect Google Drive in SourceBots."); }
        if (dest.exists()) dest.delete();
        if (!tmp.renameTo(dest)) throw new Exception("Couldn't save the download.");
    }

    static final class Info { String pkg, cert, versionName; long vc; }

    @SuppressWarnings("deprecation")
    static Info inspect(PackageManager pm, File apk) {
        Info i = new Info();
        PackageInfo pi = pm.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (pi == null) return i;
        i.pkg = pi.packageName; i.vc = pi.getLongVersionCode(); i.versionName = pi.versionName;
        Signature[] s = pi.signingInfo != null ? pi.signingInfo.getApkContentsSigners() : null;
        if (s == null || s.length == 0) { PackageInfo old = pm.getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES); if (old != null) s = old.signatures; }
        i.cert = sha(s);
        return i;
    }

    /** Installed signer + version, or null when not installed. */
    static Info installed(PackageManager pm, String pkg) {
        try {
            PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
            Info i = new Info(); i.pkg = pkg; i.vc = pi.getLongVersionCode(); i.versionName = pi.versionName;
            i.cert = sha(pi.signingInfo == null ? null : pi.signingInfo.getApkContentsSigners());
            return i;
        } catch (Exception e) { return null; }
    }

    private static String sha(Signature[] s) {
        if (s == null || s.length == 0) return null;
        try { return UpdateLogic.hex(MessageDigest.getInstance("SHA-256").digest(s[0].toByteArray())); } catch (Exception e) { return null; }
    }

    /** Hands the file to Android's installer. Android then shows its own Install / Cancel screen. */
    static void install(Context c, File apk, String pkg) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(pkg);
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (OutputStream o = s.openWrite("base.apk", 0, apk.length()); InputStream in = new FileInputStream(apk)) { copy(in, o); s.fsync(o); }
            Intent cb = new Intent(c, InstallReceiver.class).putExtra("pkg", pkg);
            PendingIntent p = PendingIntent.getBroadcast(c, id, cb, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            s.commit(p.getIntentSender());
        }
    }

    static void copy(InputStream in, OutputStream o) throws Exception { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) o.write(b, 0, n); }
}
