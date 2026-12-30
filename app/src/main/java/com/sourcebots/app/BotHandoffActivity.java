package com.sourcebots.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.widget.Toast;

import org.json.JSONObject;

import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * v0.7.8: Great Source -> named bot ("send that to my bot Robert"). Action com.sourcebots.action.SEND_TO_BOT with
 * extras bot_name, text, source=great_source, start=true. This screen only checks who sent it and passes it to
 * MainActivity in memory (never through extras another app could fake); the app lock still comes first there.
 */
public class BotHandoffActivity extends Activity {
    static final class Pending {
        final String token, botName, text, ideaBrief; final HandoffLogic.Verdict verdict;
        Pending(String token, String botName, String text, HandoffLogic.Verdict v, String ideaBrief) {
            this.token = token; this.botName = botName; this.text = text; this.verdict = v; this.ideaBrief = ideaBrief;
        }
    }
    static volatile Pending pending;
    static final String X_TOKEN = "sbHandoffToken";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        handle(getIntent());
        finish();
    }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handle(i); finish(); }

    private void handle(Intent in) {
        try {
            if (in == null || !HandoffLogic.ACTION.equals(in.getAction())) return;
            String text = ShareLogic.clean(in.getCharSequenceExtra(HandoffLogic.X_TEXT));
            if (text.isEmpty()) text = ShareLogic.clean(in.getStringExtra(HandoffLogic.X_TEXT));
            if (text.isEmpty()) { Toast.makeText(this, "Great Source sent no text.", Toast.LENGTH_LONG).show(); return; }
            String name = HandoffLogic.cleanName(in.getStringExtra(HandoffLogic.X_BOT));
            Bundle ex = in.getExtras();
            boolean start = HandoffLogic.truthy(ex == null ? null : ex.get(HandoffLogic.X_START));
            String source = in.getStringExtra(HandoffLogic.X_SOURCE);
            boolean trusted = start && callerIsApp(in, HandoffLogic.SOURCE_SEVZ.equals(source) ? HandoffLogic.SEVZ_PKG : HandoffLogic.GS_PKG);   // only checked when start is asked for
            boolean allowed = getSharedPreferences("sourcebots", MODE_PRIVATE).getBoolean(HandoffLogic.PREF_ALLOW, true);
            HandoffLogic.Verdict v = HandoffLogic.decide(trusted, source, start, allowed);
            // Only a caller Android confirmed and whose certificate matches may supply an IdeaBrief.
            String brief = null;
            if (trusted) {
                String raw = in.getStringExtra(HandoffLogic.X_BRIEF);
                if (raw != null && raw.length() <= 32768) {
                    try {
                        JSONObject o = new JSONObject(raw);
                        if (EcosystemProtocol.validateIdeaBrief(o).isEmpty()) brief = o.toString();
                    } catch (Exception ignored) {}
                }
            }
            String token = UUID.randomUUID().toString();
            pending = new Pending(token, name, text, v, brief);
            startActivity(new Intent(this, MainActivity.class).putExtra(X_TOKEN, token)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        } catch (Exception e) {
            Toast.makeText(this, "SourceBots couldn't take that hand-off.", Toast.LENGTH_LONG).show();
        }
    }

    /** Android's own view of the caller, then the installed Great Source app's signing certificate. */
    private boolean callerIsApp(Intent in, String appPkg) {
        String calling = getCallingPackage();
        String launchedFrom = null;
        int launchedUid = -1;
        if (Build.VERSION.SDK_INT >= 34) {
            try { launchedFrom = getLaunchedFromPackage(); launchedUid = getLaunchedFromUid(); } catch (Throwable ignored) {}
        }
        boolean refExtra = in.hasExtra(Intent.EXTRA_REFERRER) || in.hasExtra(Intent.EXTRA_REFERRER_NAME);
        String refPkg = null;
        if (!refExtra) {
            Uri ref = getReferrer();
            if (ref != null && "android-app".equals(ref.getScheme())) refPkg = ref.getHost();
        }
        List<String> certs = new ArrayList<>();
        boolean uidOk = true;
        try {
            PackageManager pm = getPackageManager();
            PackageInfo pi = pm.getPackageInfo(appPkg, PackageManager.GET_SIGNING_CERTIFICATES);
            if (pi.signingInfo != null) {
                Signature[] s = pi.signingInfo.hasMultipleSigners() ? pi.signingInfo.getApkContentsSigners() : pi.signingInfo.getSigningCertificateHistory();
                if (s != null && s.length > 0) {
                    if (pi.signingInfo.hasMultipleSigners()) for (Signature x : s) certs.add(sha(x));
                    else certs.add(sha(s[s.length - 1]));   // the current certificate
                }
            }
            if (launchedUid >= 0 && pi.applicationInfo != null && launchedUid != pi.applicationInfo.uid && appPkg.equals(launchedFrom)) uidOk = false;
        } catch (Exception e) { return false; }
        return HandoffLogic.callerIs(appPkg, calling, launchedFrom, refPkg, refExtra, certs, uidOk);
    }

    private static String sha(Signature s) throws Exception { return UpdateLogic.hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray())); }
}
