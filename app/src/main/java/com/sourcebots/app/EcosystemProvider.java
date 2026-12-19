package com.sourcebots.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

/**
 * v0.8.13: Cert-pinned ContentProvider exposing SourceBots transcripts, shared LongMemory,
 * bots, turns, deletion audit log, and ecosystem status to SEVZ and Great Source AI.
 * Every call verifies the Binder calling UID's package signing certificate against EcosystemTrust.
 */
public class EcosystemProvider extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    private String verifyCaller() {
        Context ctx = getContext();
        if (ctx == null) throw new SecurityException("No context");
        int uid = Binder.getCallingUid();
        if (uid == android.os.Process.myUid()) return EcosystemTrust.PKG_SELF;
        PackageManager pm = ctx.getPackageManager();
        String[] pkgs = pm.getPackagesForUid(uid);
        Map<String, List<String>> certsByPkg = new LinkedHashMap<>();
        if (pkgs != null) {
            for (String pkg : pkgs) {
                try { certsByPkg.put(pkg, EcosystemEventReceiver.certSha256s(pm, pkg)); } catch (Throwable ignored) {}
            }
        }
        String ok = EcosystemTrust.trustedCaller(pkgs, certsByPkg);
        if (ok == null) throw new SecurityException(EcosystemTrust.refusal(pkgs, certsByPkg));
        return ok;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        verifyCaller();
        BotRuntime rt = RuntimeHost.runtime;
        String path = uri == null || uri.getPath() == null ? "status" : uri.getPath();
        Map<String, String> qp = new LinkedHashMap<>();
        if (uri != null) {
            for (String k : uri.getQueryParameterNames()) {
                String v = uri.getQueryParameter(k);
                if (v != null) qp.put(k, v);
            }
        }
        if (rt == null) {
            MatrixCursor mc = new MatrixCursor(new String[]{"ready", "version", "versionCode"});
            mc.addRow(new Object[]{0, AppVersion.NAME, AppVersion.CODE});
            return mc;
        }
        EcosystemQuery.Table t = EcosystemQuery.query(rt, path, qp, TimeZone.getDefault());
        MatrixCursor mc = new MatrixCursor(t.cols);
        for (Object[] row : t.rows) mc.addRow(row);
        return mc;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        String caller = verifyCaller();
        Bundle out = new Bundle();
        BotRuntime rt = RuntimeHost.runtime;
        if ("ping".equals(method)) {
            out.putBoolean("ok", true);
            out.putString("version", AppVersion.NAME);
            out.putInt("versionCode", AppVersion.CODE);
            out.putString("events", EcosystemBusLogic.recentJson(20).toString());
            return out;
        }
        if (rt == null) { out.putBoolean("ok", false); out.putString("error", "Runtime not started"); return out; }
        if ("remember".equals(method) && extras != null) {
            String text = extras.getString("text", "");
            String kind = extras.getString("kind", "fact");
            String scope = extras.getString("scope", LongMemory.SHARED);
            LongMemory.Record rec = EcosystemQuery.remember(rt, scope, kind, text, System.currentTimeMillis(), caller);
            out.putBoolean("ok", rec != null);
            if (rec != null) out.putString("id", rec.id);
            return out;
        }
        if ("forget".equals(method) && arg != null) {
            out.putBoolean("ok", EcosystemQuery.forget(rt, arg));
            return out;
        }
        if ("deleteBot".equals(method) && extras != null) {
            JSONObject r = EcosystemQuery.deleteBot(rt, extras.getString("botId", ""), extras.getBoolean("confirmed", false),
                    extras.getString("method", DeletionAudit.ECOSYSTEM), caller);
            out.putBoolean("ok", r != null);
            if (r != null) out.putString("result", r.toString());
            return out;
        }
        out.putBoolean("ok", false);
        return out;
    }

    @Override public String getType(Uri uri) { return "vnd.android.cursor.dir/vnd.sourcebots.ecosystem"; }
    @Override public Uri insert(Uri uri, ContentValues values) { verifyCaller(); return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { verifyCaller(); return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) { verifyCaller(); return 0; }
}
