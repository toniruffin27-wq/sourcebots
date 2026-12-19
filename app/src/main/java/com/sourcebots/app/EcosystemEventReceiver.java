package com.sourcebots.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

import org.json.JSONObject;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * v0.8.13: Receives real-time ECOSYSTEM_EVENT broadcasts from SEVZ and Great Source AI,
 * verifies the sender package signing certificate against EcosystemTrust, and syncs shared state / LongMemory.
 */
public class EcosystemEventReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!EcosystemBusLogic.ACTION_EVENT.equals(intent.getAction())) return;
        String raw = intent.getStringExtra("envelope");
        JSONObject env = EcosystemBusLogic.parseEnvelope(raw);
        if (env == null) return;
        String src = env.optString("source", "");
        if (EcosystemTrust.PKG_SELF.equals(src)) return;
        if (!verifyPackage(context, src)) return;

        EcosystemBusLogic.record(env);
        String type = env.optString("type", "");
        JSONObject payload = env.optJSONObject("payload");

        // Sync shared long-term memory writes from SEVZ / Great Source AI directly into SourceBots LongMemory
        if (EcosystemBusLogic.EVT_MEMORY_WRITTEN.equals(type) && payload != null) {
            BotRuntime rt = RuntimeHost.runtime;
            if (rt != null && rt.longMemory != null) {
                String text = payload.optString("text", "");
                String kind = payload.optString("kind", "fact");
                String scope = payload.optString("scope", LongMemory.SHARED);
                if (!text.trim().isEmpty()) {
                    try { EcosystemQuery.remember(rt, scope, kind, text, System.currentTimeMillis(), src); } catch (Throwable ignored) {}
                }
            }
        }
        EcosystemBus.notifyLocal(env);
    }

    static boolean verifyPackage(Context ctx, String pkg) {
        if (!EcosystemBusLogic.isTrustedPeer(pkg)) return false;
        try {
            PackageManager pm = ctx.getPackageManager();
            List<String> certs = certSha256s(pm, pkg);
            return EcosystemTrust.trusted(pkg, certs);
        } catch (Throwable e) {
            return false;
        }
    }

    static List<String> certSha256s(PackageManager pm, String pkg) throws Exception {
        List<String> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 28) {
            PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES);
            if (pi.signingInfo != null) {
                Signature[] sigs = pi.signingInfo.hasMultipleSigners()
                        ? pi.signingInfo.getApkContentsSigners()
                        : pi.signingInfo.getSigningCertificateHistory();
                if (sigs != null) for (Signature s : sigs) out.add(sha256(s.toByteArray()));
            }
        } else {
            @SuppressWarnings("deprecation")
            PackageInfo pi = pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES);
            if (pi.signatures != null) for (Signature s : pi.signatures) out.add(sha256(s.toByteArray()));
        }
        return out;
    }

    private static String sha256(byte[] data) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
        StringBuilder sb = new StringBuilder(64);
        for (byte b : d) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}
